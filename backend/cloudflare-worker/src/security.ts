/**
 * Pure security, cryptographic verification, financial calculation, quota, and notification
 * helpers shared by the BCP Reward Cloudflare Worker and Node automated tests.
 */

export const SUPPORTED_WITHDRAWAL_METHODS = [
  "UPI",
  "IMPS",
  "BINANCE",
  "USDT",
  "GIFT_CARD",
] as const;

export type SupportedWithdrawalMethod = (typeof SUPPORTED_WITHDRAWAL_METHODS)[number];

export interface WithdrawalRuleConfig {
  enabled: boolean;
  minBcp: number;
  maxBcp: number;
  feePercent: number;
  fixedFeeBcp: number;
  exchangeRatePerBcp: number;
  currencyCode: string;
  dailyLimitCount: number;
  dailyLimitBcp: number;
}

export interface WithdrawalBreakdownResult {
  amountBcp: number;
  feeBcp: number;
  netBcp: number;
  exchangeRatePerBcp: number;
  currencyCode: string;
  grossValue: number;
  feeValue: number;
  finalPayable: number;
}

export interface WithdrawalAllocationResult {
  fromEligible: number;
  fromNonCashable: number;
  newEligible: number;
  newNonCashable: number;
  newTotal: number;
}

export interface DailyCounterState {
  count: number;
  totalBcp: number;
  methodCounts: Record<string, number>;
  methodBcp: Record<string, number>;
}

export interface AdMobVerifierKey {
  keyId: number | string;
  pem: string;
  base64?: string;
}

export const DEFAULT_WITHDRAWAL_RULES: Record<SupportedWithdrawalMethod, WithdrawalRuleConfig> = {
  UPI: {
    enabled: true,
    minBcp: 10,
    maxBcp: 1000,
    feePercent: 0,
    fixedFeeBcp: 1,
    exchangeRatePerBcp: 0.1,
    currencyCode: "INR",
    dailyLimitCount: 0,
    dailyLimitBcp: 0,
  },
  IMPS: {
    enabled: true,
    minBcp: 100,
    maxBcp: 50000,
    feePercent: 0,
    fixedFeeBcp: 0,
    exchangeRatePerBcp: 0.1,
    currencyCode: "INR",
    dailyLimitCount: 0,
    dailyLimitBcp: 0,
  },
  BINANCE: {
    enabled: true,
    minBcp: 10000, // $1.00 USD at 10,000 Points = $1
    maxBcp: 500000,
    feePercent: 0,
    fixedFeeBcp: 500, // $0.05 USD flat fee
    exchangeRatePerBcp: 0.0001,
    currencyCode: "USD",
    dailyLimitCount: 0,
    dailyLimitBcp: 0,
  },
  USDT: {
    enabled: true,
    minBcp: 10000,
    maxBcp: 500000,
    feePercent: 0,
    fixedFeeBcp: 500,
    exchangeRatePerBcp: 0.0001,
    currencyCode: "USDT",
    dailyLimitCount: 0,
    dailyLimitBcp: 0,
  },
  GIFT_CARD: {
    enabled: true,
    minBcp: 100,
    maxBcp: 50000,
    feePercent: 0,
    fixedFeeBcp: 0,
    exchangeRatePerBcp: 0.1,
    currencyCode: "INR",
    dailyLimitCount: 0,
    dailyLimitBcp: 0,
  },
};

/**
 * Explicitly verified server-side ad verification networks.
 * Unity Ads and Meta Audience Network require provider-side dashboard secrets / S2S config
 * and are NOT yet cryptographically verified here, so task cash-reward claims reject them.
 */
export const VERIFIED_TASK_AD_NETWORKS = new Set(["ADMOB"]);

export function sanitizeKey(raw: string, maxLen = 100): string {
  return String(raw ?? "")
    .trim()
    .replace(/[^a-zA-Z0-9_-]/g, "_")
    .slice(0, maxLen);
}

export function isSupportedWithdrawalMethod(method: string): method is SupportedWithdrawalMethod {
  return (SUPPORTED_WITHDRAWAL_METHODS as readonly string[]).includes(method);
}

export function base64ToBytes(input: string): Uint8Array {
  const normalized = input.replace(/-/g, "+").replace(/_/g, "/").replace(/\s+/g, "");
  const padded = normalized + "=".repeat((4 - (normalized.length % 4)) % 4);
  const bin = atob(padded);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) {
    bytes[i] = bin.charCodeAt(i);
  }
  return bytes;
}

export function pemToSpkiBytes(pem: string): Uint8Array {
  const clean = pem
    .replace(/\\n/g, "\n")
    .replace(/-----BEGIN PUBLIC KEY-----/g, "")
    .replace(/-----END PUBLIC KEY-----/g, "")
    .replace(/\s+/g, "");
  return base64ToBytes(clean);
}

/**
 * Converts an ASN.1 DER-encoded ECDSA P-256 signature (as emitted by Google AdMob SSV)
 * into the fixed 64-byte IEEE P1363 raw (r || s) format expected by WebCrypto.
 */
export function derToP1363(der: Uint8Array, coordinateBytes = 32): Uint8Array {
  if (der.length < 8 || der[0] !== 0x30) {
    throw new Error("Invalid DER signature header");
  }
  let offset = 1;
  let seqLen = der[offset++];
  if ((seqLen & 0x80) !== 0) {
    const lenBytes = seqLen & 0x7f;
    if (lenBytes === 0 || lenBytes > 2 || offset + lenBytes > der.length) {
      throw new Error("Invalid DER sequence length");
    }
    seqLen = 0;
    for (let i = 0; i < lenBytes; i++) {
      seqLen = (seqLen << 8) | der[offset++];
    }
  }
  if (offset + seqLen !== der.length) {
    throw new Error("Malformed DER signature length");
  }

  const readInt = (): Uint8Array => {
    if (offset >= der.length || der[offset++] !== 0x02) {
      throw new Error("Expected DER integer tag");
    }
    if (offset >= der.length) throw new Error("Missing DER integer length");
    const intLen = der[offset++];
    if (intLen <= 0 || offset + intLen > der.length) {
      throw new Error("Invalid DER integer length");
    }
    let slice = der.slice(offset, offset + intLen);
    offset += intLen;
    // Strip a single leading 0x00 used only for positive ASN.1 sign padding
    if (slice.length === coordinateBytes + 1 && slice[0] === 0x00) {
      slice = slice.slice(1);
    }
    if (slice.length > coordinateBytes) {
      throw new Error("ECDSA integer exceeds curve coordinate size");
    }
    const out = new Uint8Array(coordinateBytes);
    out.set(slice, coordinateBytes - slice.length);
    return out;
  };

  const r = readInt();
  const s = readInt();
  if (offset !== der.length) {
    throw new Error("Unexpected trailing bytes in DER signature");
  }
  const raw = new Uint8Array(coordinateBytes * 2);
  raw.set(r, 0);
  raw.set(s, coordinateBytes);
  return raw;
}

/**
 * Extracts the exact signed query substring per Google AdMob SSV spec:
 * everything strictly before "&signature=".
 */
export function extractAdMobSsvMessage(rawSearch: string): string {
  const query = rawSearch.startsWith("?") ? rawSearch.slice(1) : rawSearch;
  const sigMarker = "&signature=";
  const idx = query.indexOf(sigMarker);
  if (idx <= 0) {
    throw new Error("Missing or misplaced &signature= parameter in AdMob SSV callback");
  }
  return query.slice(0, idx);
}

/**
 * Cryptographically verifies a Google AdMob SSV callback URL against a provided list
 * of official AdMob verifier keys (ECDSA P-256 + SHA-256).
 */
export async function verifyAdMobSsvSignature(
  rawSearch: string,
  signatureBase64Url: string,
  keyId: string,
  verifierKeys: AdMobVerifierKey[]
): Promise<{ valid: boolean; reason?: string }> {
  if (!signatureBase64Url || !keyId) {
    return { valid: false, reason: "Missing signature or key_id" };
  }
  const matching = verifierKeys.find((k) => String(k.keyId) === String(keyId));
  if (!matching) {
    return { valid: false, reason: `Unknown AdMob verifier key_id: ${keyId}` };
  }

  let messageToVerify: string;
  let sigRaw: Uint8Array;
  let spkiBytes: Uint8Array;
  try {
    messageToVerify = extractAdMobSsvMessage(rawSearch);
    const sigBytes = base64ToBytes(signatureBase64Url);
    sigRaw = sigBytes.length === 64 ? sigBytes : derToP1363(sigBytes, 32);
    spkiBytes = matching.pem ? pemToSpkiBytes(matching.pem) : base64ToBytes(matching.base64 ?? "");
  } catch (err) {
    return { valid: false, reason: err instanceof Error ? err.message : "Malformed signature payload" };
  }

  try {
    const publicKey = await crypto.subtle.importKey(
      "spki",
      spkiBytes as BufferSource,
      { name: "ECDSA", namedCurve: "P-256" },
      false,
      ["verify"]
    );
    const ok = await crypto.subtle.verify(
      { name: "ECDSA", hash: "SHA-256" },
      publicKey,
      sigRaw as BufferSource,
      new TextEncoder().encode(messageToVerify)
    );
    return ok ? { valid: true } : { valid: false, reason: "ECDSA signature mismatch" };
  } catch (err) {
    return { valid: false, reason: err instanceof Error ? err.message : "Signature verification error" };
  }
}

export function isSsvTimestampFresh(
  timestampRaw: string | number | null | undefined,
  nowMs: number,
  maxAgeMs = 24 * 60 * 60 * 1000,
  maxFutureSkewMs = 5 * 60 * 1000
): boolean {
  if (timestampRaw === null || timestampRaw === undefined || timestampRaw === "") {
    return false;
  }
  const n = Number(timestampRaw);
  if (!Number.isFinite(n) || n <= 0) return false;
  // AdMob sends milliseconds since epoch; support seconds defensively only if < 1e12
  const tsMs = n < 1e12 ? n * 1000 : n;
  return tsMs >= nowMs - maxAgeMs && tsMs <= nowMs + maxFutureSkewMs;
}

/**
 * Single authoritative withdrawal breakdown matching Android RewardDomainLogic.calculateBreakdown:
 * - Percent fee truncates toward zero (Math.floor on non-negative integer BCP amounts).
 * - Total fee = percentFeeBcp + fixedFeeBcp.
 * - Rejects zero/negative netBcp or zero/negative finalPayable instead of silently clamping.
 */
export function calculateWithdrawalBreakdown(
  amountBcp: number,
  rule: WithdrawalRuleConfig
): { ok: true; breakdown: WithdrawalBreakdownResult } | { ok: false; message: string } {
  const safeBcp = Math.floor(amountBcp);
  if (!Number.isFinite(amountBcp) || safeBcp <= 0) {
    return { ok: false, message: "Withdrawal amount must be a positive integer." };
  }
  if (!rule.enabled) {
    return { ok: false, message: "Selected withdrawal method is currently disabled." };
  }
  if (safeBcp < rule.minBcp) {
    return { ok: false, message: `Minimum withdrawal is ${rule.minBcp} BCP.` };
  }
  if (rule.maxBcp > 0 && safeBcp > rule.maxBcp) {
    return { ok: false, message: `Maximum withdrawal is ${rule.maxBcp} BCP.` };
  }
  const safeRate = Number(rule.exchangeRatePerBcp);
  if (!Number.isFinite(safeRate) || safeRate <= 0) {
    return { ok: false, message: "Invalid withdrawal exchange rate configuration." };
  }

  const safeFeePct = Math.max(0, Math.min(50, Number(rule.feePercent) || 0));
  const safeFixedFee = Math.max(0, Math.floor(Number(rule.fixedFeeBcp) || 0));
  // Matches Kotlin: if (safeBcp <= 1L) 0L else ((safeBcp * safeFeePct) / 100.0).toLong()
  const percentFeeBcp = safeBcp <= 1 ? 0 : Math.floor((safeBcp * safeFeePct) / 100);
  const feeBcp = percentFeeBcp + safeFixedFee;
  const netBcp = safeBcp - feeBcp;
  if (netBcp <= 0) {
    return { ok: false, message: `Withdrawal amount must exceed fee (${feeBcp} BCP).` };
  }
  const grossValue = roundCurrency(safeBcp * safeRate, 6);
  const feeValue = roundCurrency(feeBcp * safeRate, 6);
  const finalPayable = roundCurrency(netBcp * safeRate, 6);
  if (finalPayable <= 0) {
    return { ok: false, message: "Calculated payout must be greater than zero." };
  }

  return {
    ok: true,
    breakdown: {
      amountBcp: safeBcp,
      feeBcp,
      netBcp,
      exchangeRatePerBcp: safeRate,
      currencyCode: rule.currencyCode || "INR",
      grossValue,
      feeValue,
      finalPayable,
    },
  };
}

function roundCurrency(value: number, decimals = 6): number {
  const factor = Math.pow(10, decimals);
  return Math.round((value + Number.EPSILON) * factor) / factor;
}

/**
 * All-BCP Withdrawal Policy allocation: draws from eligibleBalance first,
 * then nonCashableBalance, preserving totalBalance = eligibleBalance + nonCashableBalance.
 */
export function allocateAllBcpWithdrawal(
  eligibleBalance: number,
  nonCashableBalance: number,
  amountBcp: number
): { ok: true; allocation: WithdrawalAllocationResult } | { ok: false; message: string } {
  const elig = Math.max(0, Math.floor(eligibleBalance));
  const nonCash = Math.max(0, Math.floor(nonCashableBalance));
  const amount = Math.floor(amountBcp);
  const available = elig + nonCash;
  if (amount <= 0) {
    return { ok: false, message: "Withdrawal amount must be positive." };
  }
  if (available < amount) {
    return { ok: false, message: `Insufficient BCP balance. Available: ${available} BCP.` };
  }
  const fromEligible = Math.min(elig, amount);
  const fromNonCashable = amount - fromEligible;
  const newEligible = elig - fromEligible;
  const newNonCashable = nonCash - fromNonCashable;
  return {
    ok: true,
    allocation: {
      fromEligible,
      fromNonCashable,
      newEligible,
      newNonCashable,
      newTotal: newEligible + newNonCashable,
    },
  };
}

/**
 * Enforces global daily caps against global counters and per-method daily caps
 * strictly against that method's independent counter (preventing UPI <-> Binance bleed).
 */
export function evaluateAndIncrementDailyQuota(
  current: DailyCounterState,
  methodKey: SupportedWithdrawalMethod,
  amountBcp: number,
  options: {
    dailyEligibilityEnabled: boolean;
    globalDailyLimitCount: number;
    globalDailyLimitBcp: number;
    methodDailyLimitCount: number;
    methodDailyLimitBcp: number;
  }
): { ok: true; next: DailyCounterState } | { ok: false; status: number; message: string } {
  if (!options.dailyEligibilityEnabled) {
    return { ok: false, status: 403, message: "Daily withdrawals are temporarily paused by admin." };
  }
  const methodCountUsed = Math.max(0, Math.floor(current.methodCounts[methodKey] ?? 0));
  const methodBcpUsed = Math.max(0, Math.floor(current.methodBcp[methodKey] ?? 0));
  const globalCountUsed = Math.max(0, Math.floor(current.count ?? 0));
  const globalBcpUsed = Math.max(0, Math.floor(current.totalBcp ?? 0));

  if (options.globalDailyLimitCount > 0 && globalCountUsed + 1 > options.globalDailyLimitCount) {
    return {
      ok: false,
      status: 429,
      message: `Daily withdrawal count limit (${options.globalDailyLimitCount}) reached.`,
    };
  }
  if (options.globalDailyLimitBcp > 0 && globalBcpUsed + amountBcp > options.globalDailyLimitBcp) {
    return {
      ok: false,
      status: 429,
      message: `Daily withdrawal BCP limit (${options.globalDailyLimitBcp}) exceeded.`,
    };
  }
  if (options.methodDailyLimitCount > 0 && methodCountUsed + 1 > options.methodDailyLimitCount) {
    return {
      ok: false,
      status: 429,
      message: `Daily ${methodKey} withdrawal count limit (${options.methodDailyLimitCount}) reached.`,
    };
  }
  if (options.methodDailyLimitBcp > 0 && methodBcpUsed + amountBcp > options.methodDailyLimitBcp) {
    return {
      ok: false,
      status: 429,
      message: `Daily ${methodKey} withdrawal BCP limit (${options.methodDailyLimitBcp}) exceeded.`,
    };
  }

  return {
    ok: true,
    next: {
      count: globalCountUsed + 1,
      totalBcp: globalBcpUsed + amountBcp,
      methodCounts: { ...current.methodCounts, [methodKey]: methodCountUsed + 1 },
      methodBcp: { ...current.methodBcp, [methodKey]: methodBcpUsed + amountBcp },
    },
  };
}

/**
 * Cancellation Quota Policy:
 * Restores global and per-method quota ONLY when cancelling a withdrawal created on the same
 * UTC dateKey as today (server clock). Never reduces today's quota for older cancellations.
 */
export function decrementDailyQuotaForCancellation(
  current: DailyCounterState,
  methodKey: string,
  amountBcp: number,
  withdrawalUtcDateKey: string,
  todayUtcDateKey: string
): { restored: boolean; next: DailyCounterState } {
  if (!withdrawalUtcDateKey || withdrawalUtcDateKey !== todayUtcDateKey) {
    return { restored: false, next: current };
  }
  const cleanMethod = methodKey.trim().toUpperCase();
  const prevMethodCount = Math.max(0, Math.floor(current.methodCounts[cleanMethod] ?? 0));
  const prevMethodBcp = Math.max(0, Math.floor(current.methodBcp[cleanMethod] ?? 0));
  return {
    restored: true,
    next: {
      count: Math.max(0, Math.floor(current.count) - 1),
      totalBcp: Math.max(0, Math.floor(current.totalBcp) - Math.max(0, Math.floor(amountBcp))),
      methodCounts: { ...current.methodCounts, [cleanMethod]: Math.max(0, prevMethodCount - 1) },
      methodBcp: { ...current.methodBcp, [cleanMethod]: Math.max(0, prevMethodBcp - Math.max(0, Math.floor(amountBcp))) },
    },
  };
}

export function resolveNotificationChannelId(category: string, deepLink: string): string {
  const cat = (category || "").trim().toUpperCase();
  const route = (deepLink || "").trim().toLowerCase();
  if (cat.startsWith("WITHDRAWAL") || route === "withdraw") return "bcp_withdrawals";
  if (cat.startsWith("TASK") || cat === "NEW_TASK" || route === "tasks") return "bcp_tasks";
  if (cat.startsWith("SUPPORT") || route === "support") return "bcp_support";
  if (cat.startsWith("REFERRAL") || route === "referral") return "bcp_referrals";
  if (cat.startsWith("REWARD") || cat.startsWith("WALLET") || route === "wallet") return "bcp_wallet";
  return "bcp_announcements";
}

const ALLOWED_DEEP_LINKS = new Set([
  "home",
  "tasks",
  "withdraw",
  "support",
  "referral",
  "wallet",
  "notifications",
  "games",
  "ludo",
]);

export function allowlistDeepLink(rawRoute: string | undefined, category: string | undefined): string {
  const route = (rawRoute || "").trim().toLowerCase();
  if (ALLOWED_DEEP_LINKS.has(route)) return route;
  const cat = (category || "").trim().toUpperCase();
  if (cat.startsWith("WITHDRAWAL")) return "withdraw";
  if (cat.startsWith("TASK") || cat === "NEW_TASK") return "tasks";
  if (cat.startsWith("SUPPORT")) return "support";
  if (cat.startsWith("REFERRAL")) return "referral";
  if (cat.startsWith("REWARD") || cat.startsWith("WALLET")) return "wallet";
  return "notifications";
}

export function sanitizeNotificationCopy(raw: string, fallback: string): string {
  const trimmed = (raw || "").trim();
  if (!trimmed) return fallback;
  const emailRegex = /[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/;
  const longDigitsRegex = /\b\d{10,}\b/;
  const cryptoRegex = /\b(0x[a-fA-F0-9]{16,}|T[A-Za-z1-9]{25,})\b/;
  if (emailRegex.test(trimmed) || longDigitsRegex.test(trimmed) || cryptoRegex.test(trimmed)) {
    return fallback;
  }
  return trimmed.slice(0, 220);
}

/**
 * Builds a data-only FCM v1 payload so BcpFirebaseMessagingService.onMessageReceived()
 * always executes sanitization, deduplication, channel selection, and deep-link allowlisting
 * across foreground, background, and terminated app states.
 */
export function buildDataOnlyFcmMessage(input: {
  token: string;
  title: string;
  body: string;
  category: string;
  deepLinkRoute?: string;
  eventId: string;
}): Record<string, unknown> {
  const category = (input.category || "SYSTEM").trim().toUpperCase();
  const deepLink = allowlistDeepLink(input.deepLinkRoute, category);
  const channelId = resolveNotificationChannelId(category, deepLink);
  const safeTitle = sanitizeNotificationCopy(input.title, "BCP Reward").slice(0, 80);
  const safeBody = sanitizeNotificationCopy(input.body, "Open BCP Reward to view this update.");
  return {
    message: {
      token: input.token,
      android: {
        priority: "HIGH",
        ttl: "86400s",
      },
      data: {
        event_id: sanitizeKey(input.eventId),
        title: safeTitle,
        body: safeBody,
        channel_id: channelId,
        deep_link_route: deepLink,
        category,
      },
    },
  };
}

/**
 * Authoritative server UTC date key (YYYY-MM-DD). Never derived from client device clock.
 */
export function computeUtcDateKey(epochMillis: number): string {
  return new Date(epochMillis).toISOString().slice(0, 10);
}

/**
 * Sources that are strictly non-withdrawable (credited only to nonCashableBalance)
 * regardless of caller flags.
 */
export function isNonWithdrawableSource(source: string): boolean {
  return (
    source === "ADMOB_REWARD" ||
    source === "UNITY_AD_REWARD" ||
    source === "META_AD_REWARD" ||
    source === "WINNER_AD_BONUS" ||
    source === "LUDO_MATCH" ||
    source === "GAME_POINTS_BONUS" ||
    source === "MINI_GAME_REWARD" ||
    source === "QUIZ_REWARD"
  );
}

/**
 * Explicit Withdrawal Daily Quota Counting Policy:
 * - REQUESTED, PENDING, UNDER_REVIEW, APPROVED, PAID all count toward the UTC daily limit.
 * - REJECTED and FAILED remain counted so users cannot bypass daily limits by triggering failures/rejections.
 * - CANCELLED restores the count ONLY when cancelled on the same server UTC dateKey and never twice.
 */
export function withdrawalStatusCountsTowardDailyLimit(status: string): boolean {
  const normalized = (status || "").trim().toUpperCase();
  if (!normalized || normalized === "CANCELLED") return false;
  return (
    normalized === "REQUESTED" ||
    normalized === "PENDING" ||
    normalized === "UNDER_REVIEW" ||
    normalized === "APPROVED" ||
    normalized === "PAID" ||
    normalized === "REJECTED" ||
    normalized === "FAILED"
  );
}

export function canRestoreQuotaOnCancel(input: {
  status: string;
  alreadyQuotaRestored: boolean;
  withdrawalUtcDateKey: string;
  todayUtcDateKey: string;
}): boolean {
  if (input.alreadyQuotaRestored) return false;
  const st = (input.status || "").trim().toUpperCase();
  if (st !== "REQUESTED" && st !== "PENDING") return false;
  if (!input.withdrawalUtcDateKey || input.withdrawalUtcDateKey !== input.todayUtcDateKey) return false;
  return true;
}

export function computeCheckinStreakAndReward(input: {
  previousStreakDay: number;
  baseRewardBcp: number;
  streakBonusBcp: number;
  dailyBudgetBcp: number;
  dailyRewards?: number[];
}): { streakDay: number; rewardBcp: number } {
  const prev = Math.max(0, Math.floor(input.previousStreakDay));
  const streakDay = (prev % 7) + 1;
  const base = Math.max(1, Math.min(500, Math.floor(input.baseRewardBcp)));
  const bonus = Math.max(0, Math.min(100, Math.floor(input.streakBonusBcp)));
  const budgetCap = Math.max(base, Math.min(1000, Math.floor(input.dailyBudgetBcp)));
  let rewardBcp = Math.min(budgetCap, base + (streakDay - 1) * bonus);
  if (Array.isArray(input.dailyRewards) && input.dailyRewards.length === 7) {
    const dayVal = Number(input.dailyRewards[streakDay - 1]);
    if (Number.isFinite(dayVal) && dayVal > 0) {
      rewardBcp = Math.min(1000, Math.max(1, Math.floor(dayVal)));
    }
  }
  return { streakDay, rewardBcp };
}

export interface SpinSegmentConfig {
  label: string;
  rewardBcp: number;
  probabilityPercent: number;
  enabled: boolean;
}

/**
 * Strictly server-side weighted spin segment selection using a server CSPRNG roll in [0, 1).
 * Client-provided segment indices or reward values are never accepted.
 */
export function selectWeightedSpinSegment(
  segments: SpinSegmentConfig[],
  unitRoll: number
): { index: number; segment: SpinSegmentConfig } {
  const enabled = segments.filter((s) => s.enabled !== false && Number(s.probabilityPercent) > 0);
  const pool =
    enabled.length > 0
      ? enabled
      : [{ label: "5 BCP", rewardBcp: 5, probabilityPercent: 100, enabled: true }];
  const clampedRoll = Math.max(0, Math.min(0.999999999, Number.isFinite(unitRoll) ? unitRoll : 0));
  const totalWeight = pool.reduce((acc, s) => acc + Math.max(0.01, Number(s.probabilityPercent)), 0);
  let cursor = clampedRoll * totalWeight;
  for (let i = 0; i < pool.length; i++) {
    cursor -= Math.max(0.01, Number(pool[i].probabilityPercent));
    if (cursor < 0) {
      return { index: i, segment: pool[i] };
    }
  }
  return { index: pool.length - 1, segment: pool[pool.length - 1] };
}

export interface WeightedScratchPrize {
  rewardBcp?: number;
  probabilityPercent?: number;
  enabled?: boolean;
}

/**
 * Strictly server-side scratch card prize selection using a server CSPRNG roll in [0, 1).
 */
export function selectScratchPrize(
  options: { prizes?: number[]; weightedPrizes?: WeightedScratchPrize[] } | number[] | null | undefined,
  unitRoll: number,
  fallbackReward = 10
): number {
  const clampedRoll = Math.max(0, Math.min(0.999999999, Number.isFinite(unitRoll) ? unitRoll : 0));
  if (Array.isArray(options) && options.length > 0) {
    const valid = options.map(Number).filter((n) => Number.isFinite(n) && n >= 0);
    if (valid.length > 0) {
      const idx = Math.min(valid.length - 1, Math.floor(clampedRoll * valid.length));
      return Math.max(0, Math.min(1000, Math.floor(valid[idx])));
    }
  } else if (options && typeof options === "object" && !Array.isArray(options)) {
    const weighted = (options.weightedPrizes ?? []).filter(
      (w: WeightedScratchPrize) => w.enabled !== false && Number(w.probabilityPercent ?? 0) > 0
    );
    if (weighted.length > 0) {
      const totalW = weighted.reduce((acc: number, s: WeightedScratchPrize) => acc + Number(s.probabilityPercent ?? 0), 0);
      let cursor = clampedRoll * totalW;
      for (const item of weighted) {
        cursor -= Number(item.probabilityPercent ?? 0);
        if (cursor < 0) {
          return Math.max(0, Math.min(1000, Math.floor(Number(item.rewardBcp ?? fallbackReward))));
        }
      }
      const last = weighted[weighted.length - 1];
      return Math.max(0, Math.min(1000, Math.floor(Number(last.rewardBcp ?? fallbackReward))));
    }
    if (Array.isArray(options.prizes) && options.prizes.length > 0) {
      const valid = options.prizes.map(Number).filter((n: number) => Number.isFinite(n) && n >= 0);
      if (valid.length > 0) {
        const idx = Math.min(valid.length - 1, Math.floor(clampedRoll * valid.length));
        return Math.max(0, Math.min(1000, Math.floor(valid[idx])));
      }
    }
  }
  return Math.max(0, Math.min(1000, Math.floor(fallbackReward)));
}

/**
 * Policy gate for rewarded-ad claims: cash-convertible (withdrawable) rewards
 * MUST use a network with cryptographic server-side verification (AdMob SSV only).
 */
export function validateAdNetworkForRewardPolicy(
  adNetworkRaw: string,
  withdrawableEligible: boolean
): { ok: true; network: "ADMOB" | "UNITY" | "META"; requiresSsv: boolean } | { ok: false; status: number; message: string } {
  const net = (adNetworkRaw || "ADMOB").trim().toUpperCase();
  if (net !== "ADMOB" && net !== "UNITY" && net !== "META") {
    return { ok: false, status: 400, message: `Unsupported ad network: ${net}` };
  }
  if (withdrawableEligible && !VERIFIED_TASK_AD_NETWORKS.has(net)) {
    return {
      ok: false,
      status: 403,
      message: `${net} does not have server-side reward verification enabled for cash-convertible rewards. Use AdMob verified ads.`,
    };
  }
  return { ok: true, network: net, requiresSsv: withdrawableEligible };
}

export function validateReferralEligibility(input: {
  enabled: boolean;
  requesterUid: string;
  referrerUid: string;
  referrerStatus: string;
  existingReferredBy: string;
  referrerReferredBy: string;
  referrerChain: string[];
  referrerReferralCount: number;
  maxReferralsPerUser: number;
}): { ok: true; fullChain: string[] } | { ok: false; status: number; message: string } {
  if (!input.enabled) {
    return { ok: false, status: 403, message: "Referral program is currently paused." };
  }
  if (!input.referrerUid || input.referrerUid === input.requesterUid) {
    return { ok: false, status: 400, message: "Self-referral is blocked." };
  }
  if (input.existingReferredBy) {
    return { ok: false, status: 409, message: "A referral code has already been applied." };
  }
  if ((input.referrerStatus || "ACTIVE").toUpperCase() !== "ACTIVE") {
    return { ok: false, status: 403, message: "This referral code is no longer active." };
  }
  if (input.maxReferralsPerUser > 0 && input.referrerReferralCount >= input.maxReferralsPerUser) {
    return { ok: false, status: 429, message: "Referrer invite limit reached." };
  }
  if (
    input.referrerReferredBy === input.requesterUid ||
    input.referrerChain.includes(input.requesterUid)
  ) {
    return { ok: false, status: 400, message: "Circular referral chains are blocked." };
  }
  const fullChain = [input.referrerUid, ...input.referrerChain]
    .filter((uid) => uid && uid !== input.requesterUid)
    .slice(0, 10);
  return { ok: true, fullChain };
}

export interface DebitAllocationResult {
  fromNonCashable: number;
  fromEligible: number;
  newNonCashable: number;
  newEligible: number;
  newTotal: number;
}

/**
 * Atomic BCP debit allocation for game contest entry fees.
 * Consumes nonCashableBalance first, then eligibleBalance, preserving
 * totalBalance = eligibleBalance + nonCashableBalance and rejecting negative balances.
 */
export function allocateBcpDebit(
  eligibleBalance: number,
  nonCashableBalance: number,
  amountBcp: number
): { ok: true; allocation: DebitAllocationResult } | { ok: false; status: number; message: string } {
  const elig = Math.max(0, Math.floor(eligibleBalance));
  const nonCash = Math.max(0, Math.floor(nonCashableBalance));
  const amount = Math.floor(amountBcp);
  if (!Number.isFinite(amountBcp) || amount <= 0) {
    return { ok: false, status: 400, message: "Debit amount must be a positive integer." };
  }
  const available = elig + nonCash;
  if (available < amount) {
    return {
      ok: false,
      status: 400,
      message: `Insufficient BCP balance. Required: ${amount} BCP, available: ${available} BCP.`,
    };
  }
  const fromNonCashable = Math.min(nonCash, amount);
  const fromEligible = amount - fromNonCashable;
  const newNonCashable = nonCash - fromNonCashable;
  const newEligible = elig - fromEligible;
  return {
    ok: true,
    allocation: {
      fromNonCashable,
      fromEligible,
      newNonCashable,
      newEligible,
      newTotal: newEligible + newNonCashable,
    },
  };
}

/**
 * Validates an AUTOMATIC-mode task solely from server-stored task fields.
 */
export function validateAutoTaskSubmission(task: {
  exists: boolean;
  active: boolean;
  verificationMode: string;
  rewardBcp: number;
  withdrawableEligible: boolean;
  title: string;
}):
  | { ok: true; rewardBcp: number; withdrawableEligible: boolean; title: string }
  | { ok: false; status: number; message: string } {
  if (!task.exists) {
    return { ok: false, status: 404, message: "Task not found." };
  }
  if (!task.active) {
    return { ok: false, status: 403, message: "This task is no longer active." };
  }
  if ((task.verificationMode || "").trim().toUpperCase() !== "AUTOMATIC") {
    return { ok: false, status: 403, message: "This task requires manual admin review." };
  }
  const rewardBcp = Math.floor(Number(task.rewardBcp));
  if (!Number.isFinite(task.rewardBcp) || rewardBcp <= 0 || rewardBcp > 1_000_000) {
    return { ok: false, status: 400, message: "Task reward configuration is invalid." };
  }
  return {
    ok: true,
    rewardBcp,
    withdrawableEligible: Boolean(task.withdrawableEligible),
    title: String(task.title || "Auto Task").trim().slice(0, 120),
  };
}

export interface ServerContestRule {
  id: string;
  title: string;
  enabled: boolean;
  entryFeeBcp: number;
  winningPrizeBcp: number;
  winnerAdBonusBcp: number;
}

/**
 * Resolves authoritative contest entry fee and prize strictly from server config.
 */
export function resolveContestRule(
  contests: Array<{
    id?: string;
    title?: string;
    enabled?: boolean;
    entryFeeBcp?: number;
    winningPrizeBcp?: number;
    winnerAdBonusBcp?: number;
  }>,
  contestId: string
): ServerContestRule | null {
  const target = String(contestId ?? "").trim();
  if (!target) return null;
  const found = contests.find((c) => String(c.id ?? "").trim() === target && c.enabled !== false);
  if (!found) return null;
  return {
    id: String(found.id ?? target).trim(),
    title: String(found.title ?? "Game Contest").trim().slice(0, 80),
    enabled: found.enabled !== false,
    entryFeeBcp: Math.max(0, Math.min(100_000, Math.floor(Number(found.entryFeeBcp ?? 0)))),
    winningPrizeBcp: Math.max(0, Math.min(500, Math.floor(Number(found.winningPrizeBcp ?? 0)))),
    winnerAdBonusBcp: Math.max(0, Math.min(500, Math.floor(Number(found.winnerAdBonusBcp ?? 0)))),
  };
}

/**
 * Validates an online Ludo room win reward claim strictly from server room state.
 */
export function validateOnlineLudoWin(room: {
  exists: boolean;
  status: string;
  winnerUserId: string;
  rewardBcp: number;
  requesterUid: string;
  playerCount?: number;
  serverContestRewardBcp?: number | null;
}): { ok: true; rewardBcp: number } | { ok: false; status: number; message: string } {
  if (!room.exists) {
    return { ok: false, status: 404, message: "Match room not found." };
  }
  if ((room.status || "").trim().toUpperCase() !== "FINISHED") {
    return { ok: false, status: 409, message: "Match is not finished yet." };
  }
  if (room.playerCount !== undefined && room.playerCount < 2) {
    return { ok: false, status: 403, message: "Online match must have at least 2 players." };
  }
  if (!room.requesterUid || room.winnerUserId !== room.requesterUid) {
    return { ok: false, status: 403, message: "Only the match winner can claim this victory reward." };
  }
  const rawReward =
    room.serverContestRewardBcp !== undefined && room.serverContestRewardBcp !== null
      ? room.serverContestRewardBcp
      : room.rewardBcp;
  const rewardBcp = Math.floor(Number(rawReward));
  if (!Number.isFinite(Number(rawReward)) || rewardBcp <= 0 || rewardBcp > 400_000) {
    return { ok: false, status: 400, message: "No valid victory reward configured for this room." };
  }
  return { ok: true, rewardBcp };
}

/**
 * Checks whether an HTTP Origin header is explicitly allowed by ALLOWED_CORS_ORIGINS.
 * Native mobile clients do not send Origin and do not require CORS headers.
 */
export function isCorsOriginAllowed(origin: string | null | undefined, allowedOriginsCsv?: string): string | null {
  const reqOrigin = (origin ?? "").trim();
  if (!reqOrigin || !allowedOriginsCsv) return null;
  const allowlist = allowedOriginsCsv
    .split(",")
    .map((s) => s.trim())
    .filter(Boolean);
  if (allowlist.includes(reqOrigin)) return reqOrigin;
  return null;
}

/**
 * Canonical remaining withdrawal count matching Android WalletWithdrawScreen display:
 * -1 indicates unlimited (globalLimitCount <= 0).
 */
export function evaluateRemainingQuotaCount(globalLimitCount: number, globalUsedCount: number): number {
  const limit = Math.max(0, Math.floor(globalLimitCount));
  const used = Math.max(0, Math.floor(globalUsedCount));
  if (limit <= 0) return -1;
  return Math.max(0, limit - used);
}

export function ludoModePlayerCount(mode: string): number {
  switch ((mode || "").trim().toUpperCase()) {
    case "THREE_PLAYER":
      return 3;
    case "FOUR_PLAYER":
      return 4;
    default:
      return 2;
  }
}

export function validateRoomJoinEligibility(room: {
  exists: boolean;
  status: string;
  mode: string;
  playerUids: string[];
  requesterUid: string;
}):
  | { ok: true; alreadyJoined: boolean; nextStatus: "WAITING" | "ACTIVE"; maxPlayers: number }
  | { ok: false; status: number; message: string } {
  if (!room.exists) {
    return { ok: false, status: 404, message: "Match room not found." };
  }
  if (!room.requesterUid) {
    return { ok: false, status: 401, message: "Authentication required." };
  }
  const maxPlayers = ludoModePlayerCount(room.mode);
  if (room.playerUids.includes(room.requesterUid)) {
    return {
      ok: true,
      alreadyJoined: true,
      nextStatus: room.status === "ACTIVE" ? "ACTIVE" : "WAITING",
      maxPlayers,
    };
  }
  if ((room.status || "").trim().toUpperCase() !== "WAITING") {
    return { ok: false, status: 409, message: "Room is no longer accepting new entries." };
  }
  if (room.playerUids.length >= maxPlayers) {
    return { ok: false, status: 409, message: "Room is already full." };
  }
  const nextCount = room.playerUids.length + 1;
  return {
    ok: true,
    alreadyJoined: false,
    nextStatus: nextCount >= maxPlayers ? "ACTIVE" : "WAITING",
    maxPlayers,
  };
}

export function validateRoomCancelRefund(room: {
  exists: boolean;
  status: string;
  hostUserId: string;
  requesterUid: string;
  isAdmin: boolean;
  freePlay: boolean;
  entryFeeBcp: number;
  playerUids: string[];
}):
  | { ok: true; refundTargets: string[]; entryFeeBcp: number }
  | { ok: false; status: number; message: string } {
  if (!room.exists) {
    return { ok: false, status: 404, message: "Match room not found." };
  }
  if (!room.isAdmin && room.hostUserId !== room.requesterUid) {
    return { ok: false, status: 403, message: "Only the room host or an admin can cancel this room." };
  }
  if ((room.status || "").trim().toUpperCase() !== "WAITING") {
    return { ok: false, status: 409, message: "Only WAITING rooms can be cancelled for entry-fee refund." };
  }
  const fee = room.freePlay ? 0 : Math.max(0, Math.floor(Number(room.entryFeeBcp ?? 0)));
  const refundTargets = fee > 0 ? Array.from(new Set(room.playerUids.filter(Boolean))) : [];
  return { ok: true, refundTargets, entryFeeBcp: fee };
}

export function requireVerifiedSsvForRewardedAd(
  adNetworkRaw: string,
  allowUnverifiedFlag?: string
): { ok: true; network: "ADMOB"; requireSsv: true } | { ok: true; network: "ADMOB" | "UNITY" | "META"; requireSsv: false } | { ok: false; status: number; message: string } {
  const net = (adNetworkRaw || "ADMOB").trim().toUpperCase();
  if (net !== "ADMOB" && net !== "UNITY" && net !== "META") {
    return { ok: false, status: 400, message: `Unsupported ad network: ${net}` };
  }
  const allowUnverified = String(allowUnverifiedFlag ?? "").toLowerCase() === "true";
  if ((net === "UNITY" || net === "META") && !allowUnverified) {
    return {
      ok: false,
      status: 403,
      message: `${net} server-side reward verification is not enabled. Use AdMob verified ads.`,
    };
  }
  if (net === "ADMOB" && !allowUnverified) {
    return { ok: true, network: "ADMOB", requireSsv: true };
  }
  return { ok: true, network: net, requireSsv: false };
}

export function isBoundSsvSubmissionValid(boundSubmissionId: string, targetSubmissionId: string): boolean {
  const bound = String(boundSubmissionId ?? "").trim();
  const target = String(targetSubmissionId ?? "").trim();
  return Boolean(bound && target && bound === target);
}



