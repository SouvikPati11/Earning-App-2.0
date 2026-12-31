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

export function extractSubmissionIdFromCustomData(customData: string): string {
  // Supported format for task claim binding: "tc|<submissionId>|<nonce>" or "tc__<submissionId>__<nonce>"
  const pipeParts = String(customData ?? "").split("|");
  if (pipeParts.length >= 2 && pipeParts[0] === "tc") {
    return sanitizeKey(pipeParts[1], 120);
  }
  const underParts = String(customData ?? "").split("__");
  if (underParts.length >= 3 && underParts[0] === "tc") {
    return sanitizeKey(underParts[1], 120);
  }
  return "";
}

export function isNetworkVerifiedForTaskClaim(
  adNetworkRaw: string,
  ssvAvailability?: AdSsvAvailability
): boolean {
  const net = String(adNetworkRaw ?? "").trim().toUpperCase();
  if (VERIFIED_TASK_AD_NETWORKS.has(net)) return true;
  if (net === "UNITY") return Boolean(ssvAvailability?.unityS2sEnabled);
  return false;
}

export function parseUnityS2sSid(
  sidRaw: string
):
  | { ok: true; userId: string; claimKey: string; submissionId: string }
  | { ok: false; message: string } {
  const sid = String(sidRaw ?? "").trim();
  if (!sid || sid.length > 260) {
    return { ok: false, message: "Invalid or oversized Unity S2S sid parameter." };
  }
  const sepIdx = sid.indexOf("__");
  if (sepIdx <= 0 || sepIdx + 2 >= sid.length) {
    return { ok: false, message: "Unity S2S sid must bind both userId and claimKey (<uid>__<claimKey>)." };
  }
  const userIdRaw = sid.slice(0, sepIdx);
  const claimRaw = sid.slice(sepIdx + 2);
  const userId = sanitizeKey(userIdRaw, 128);
  const claimKey = sanitizeKey(claimRaw, 120);
  if (!userId || !claimKey) {
    return { ok: false, message: "Unity S2S sid contains empty userId or claimKey after sanitization." };
  }
  const submissionId = extractSubmissionIdFromCustomData(claimRaw);
  return { ok: true, userId, claimKey, submissionId };
}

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
  rule: WithdrawalRuleConfig,
  enforceRuleBounds = true
): { ok: true; breakdown: WithdrawalBreakdownResult } | { ok: false; message: string } {
  const safeBcp = Math.floor(amountBcp);
  if (!Number.isFinite(amountBcp) || safeBcp <= 0) {
    return { ok: false, message: "Withdrawal amount must be a positive integer." };
  }
  if (!rule.enabled) {
    return { ok: false, message: "Selected withdrawal method is currently disabled." };
  }
  if (enforceRuleBounds) {
    if (safeBcp < rule.minBcp) {
      return { ok: false, message: `Minimum withdrawal is ${rule.minBcp} BCP.` };
    }
    if (rule.maxBcp > 0 && safeBcp > rule.maxBcp) {
      return { ok: false, message: `Maximum withdrawal is ${rule.maxBcp} BCP.` };
    }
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

export interface AdSsvAvailability {
  unityS2sEnabled?: boolean;
  metaSsvEnabled?: boolean;
}

/**
 * Policy gate for rewarded-ad claims: AdMob always uses SSV when withdrawable;
 * Unity Ads and Meta Audience Network run in CLIENT_CALLBACK mode when their
 * backend verification secrets are unset and automatically upgrade to SSV when configured.
 * Note: Under the All-BCP Withdrawal Policy, both eligibleBalance and nonCashableBalance
 * are included in the withdrawable totalBalance.
 */
export function validateAdNetworkForRewardPolicy(
  adNetworkRaw: string,
  withdrawableEligible: boolean,
  ssvAvailability?: AdSsvAvailability
): { ok: true; network: "ADMOB" | "UNITY" | "META"; requiresSsv: boolean } | { ok: false; status: number; message: string } {
  const net = (adNetworkRaw || "ADMOB").trim().toUpperCase();
  if (net !== "ADMOB" && net !== "UNITY" && net !== "META") {
    return { ok: false, status: 400, message: `Unsupported ad network: ${net}` };
  }
  const hasServerVerification =
    VERIFIED_TASK_AD_NETWORKS.has(net) ||
    (net === "UNITY" && Boolean(ssvAvailability?.unityS2sEnabled)) ||
    (net === "META" && Boolean(ssvAvailability?.metaSsvEnabled));
  return {
    ok: true,
    network: net,
    requiresSsv: withdrawableEligible && hasServerVerification,
  };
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

export function timingSafeEqualString(a: string, b: string): boolean {
  const enc = new TextEncoder();
  const ab = enc.encode(a);
  const bb = enc.encode(b);
  if (ab.length !== bb.length || ab.length === 0) return false;
  let diff = 0;
  for (let i = 0; i < ab.length; i++) {
    diff |= ab[i] ^ bb[i];
  }
  return diff === 0;
}

function bytesToHex(bytes: Uint8Array): string {
  let out = "";
  for (let i = 0; i < bytes.length; i++) {
    out += bytes[i].toString(16).padStart(2, "0");
  }
  return out;
}

// Pure RFC 1321 MD5 for legacy Unity Ads S2S HMAC-MD5 callbacks (WebCrypto does not include MD5).
function md5Bytes(input: Uint8Array): Uint8Array {
  const origBitLen = input.length * 8;
  const withOne = input.length + 1;
  const paddedLen = Math.ceil((withOne + 8) / 64) * 64;
  const buf = new Uint8Array(paddedLen);
  buf.set(input, 0);
  buf[input.length] = 0x80;
  const dv = new DataView(buf.buffer);
  dv.setUint32(paddedLen - 8, origBitLen >>> 0, true);
  dv.setUint32(paddedLen - 4, Math.floor(origBitLen / 0x100000000) >>> 0, true);

  const s = [
    7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22,
    5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20,
    4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23,
    6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21,
  ];
  const k = new Uint32Array(64);
  for (let i = 0; i < 64; i++) {
    k[i] = Math.floor(Math.abs(Math.sin(i + 1)) * 0x100000000) >>> 0;
  }

  let a0 = 0x67452301;
  let b0 = 0xefcdab89;
  let c0 = 0x98badcfe;
  let d0 = 0x10325476;

  for (let offset = 0; offset < buf.length; offset += 64) {
    const m = new Uint32Array(16);
    for (let j = 0; j < 16; j++) {
      m[j] = dv.getUint32(offset + j * 4, true);
    }
    let a = a0, b = b0, c = c0, d = d0;
    for (let i = 0; i < 64; i++) {
      let f = 0, g = 0;
      if (i < 16) {
        f = (b & c) | (~b & d);
        g = i;
      } else if (i < 32) {
        f = (d & b) | (~d & c);
        g = (5 * i + 1) % 16;
      } else if (i < 48) {
        f = b ^ c ^ d;
        g = (3 * i + 5) % 16;
      } else {
        f = c ^ (b | ~d);
        g = (7 * i) % 16;
      }
      f = (f + a + k[i] + m[g]) >>> 0;
      a = d;
      d = c;
      c = b;
      b = (b + ((f << s[i]) | (f >>> (32 - s[i])))) >>> 0;
    }
    a0 = (a0 + a) >>> 0;
    b0 = (b0 + b) >>> 0;
    c0 = (c0 + c) >>> 0;
    d0 = (d0 + d) >>> 0;
  }

  const out = new Uint8Array(16);
  const odv = new DataView(out.buffer);
  odv.setUint32(0, a0, true);
  odv.setUint32(4, b0, true);
  odv.setUint32(8, c0, true);
  odv.setUint32(12, d0, true);
  return out;
}

export function hmacMd5Hex(secret: string, message: string): string {
  const enc = new TextEncoder();
  const blockSize = 64;
  let keyBytes = enc.encode(secret);
  if (keyBytes.length > blockSize) keyBytes = md5Bytes(keyBytes);
  const kPad = new Uint8Array(blockSize);
  kPad.set(keyBytes, 0);
  const ipad = new Uint8Array(blockSize);
  const opad = new Uint8Array(blockSize);
  for (let i = 0; i < blockSize; i++) {
    ipad[i] = kPad[i] ^ 0x36;
    opad[i] = kPad[i] ^ 0x5c;
  }
  const msgBytes = enc.encode(message);
  const inner = new Uint8Array(blockSize + msgBytes.length);
  inner.set(ipad, 0);
  inner.set(msgBytes, blockSize);
  const innerHash = md5Bytes(inner);
  const outer = new Uint8Array(blockSize + innerHash.length);
  outer.set(opad, 0);
  outer.set(innerHash, blockSize);
  return bytesToHex(md5Bytes(outer));
}

export async function hmacSha256Hex(secret: string, message: string): Promise<string> {
  const enc = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    enc.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sig = await crypto.subtle.sign("HMAC", key, enc.encode(message));
  return bytesToHex(new Uint8Array(sig));
}

export function buildUnityS2sCanonicalString(searchParams: URLSearchParams): string {
  const entries: Array<[string, string]> = [];
  for (const [k, v] of searchParams.entries()) {
    if (k.toLowerCase() === "hmac") continue;
    entries.push([k, v]);
  }
  entries.sort((a, b) => (a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : 0));
  return entries.map(([k, v]) => `${k}=${v}`).join(",");
}

export async function verifyUnityS2sSignature(
  search: string,
  secret: string,
  algorithm: "sha256" | "md5" = "sha256"
): Promise<{ valid: boolean; reason?: string }> {
  const cleanSecret = (secret ?? "").trim();
  if (!cleanSecret) {
    return { valid: false, reason: "UNITY_S2S_SECRET is not configured" };
  }
  const params = new URLSearchParams(search.startsWith("?") ? search.slice(1) : search);
  const providedHmac = (params.get("hmac") ?? "").trim().toLowerCase();
  if (!providedHmac) {
    return { valid: false, reason: "Missing hmac parameter" };
  }
  const canonical = buildUnityS2sCanonicalString(params);
  if (!canonical) {
    return { valid: false, reason: "No signed parameters present" };
  }
  const expected = algorithm === "md5"
    ? hmacMd5Hex(cleanSecret, canonical)
    : await hmacSha256Hex(cleanSecret, canonical);
  if (!timingSafeEqualString(expected, providedHmac)) {
    return { valid: false, reason: "HMAC signature mismatch" };
  }
  return { valid: true };
}

export function verifyMetaSsvToken(
  providedToken: string,
  expectedSecret: string
): { valid: boolean; reason?: string } {
  const cleanSecret = (expectedSecret ?? "").trim();
  const cleanProvided = (providedToken ?? "").trim();
  if (!cleanSecret) {
    return { valid: false, reason: "META_SSV_TOKEN is not configured" };
  }
  if (!cleanProvided) {
    return { valid: false, reason: "Missing token parameter" };
  }
  if (!timingSafeEqualString(cleanSecret, cleanProvided)) {
    return { valid: false, reason: "Invalid Meta SSV token" };
  }
  return { valid: true };
}

export function requireVerifiedSsvForRewardedAd(
  adNetworkRaw: string,
  allowUnverifiedFlag?: string,
  ssvAvailability?: AdSsvAvailability
):
  | { ok: true; network: "ADMOB" | "UNITY" | "META"; requireSsv: true }
  | { ok: true; network: "ADMOB" | "UNITY" | "META"; requireSsv: false }
  | { ok: false; status: number; message: string } {
  const net = (adNetworkRaw || "ADMOB").trim().toUpperCase();
  if (net !== "ADMOB" && net !== "UNITY" && net !== "META") {
    return { ok: false, status: 400, message: `Unsupported ad network: ${net}` };
  }
  const allowUnverified = String(allowUnverifiedFlag ?? "").toLowerCase() === "true";
  if (allowUnverified) {
    return { ok: true, network: net, requireSsv: false };
  }
  if (net === "ADMOB") {
    return { ok: true, network: "ADMOB", requireSsv: true };
  }
  if (net === "UNITY") {
    return ssvAvailability?.unityS2sEnabled
      ? { ok: true, network: "UNITY", requireSsv: true }
      : { ok: true, network: "UNITY", requireSsv: false };
  }
  if (net === "META") {
    return ssvAvailability?.metaSsvEnabled
      ? { ok: true, network: "META", requireSsv: true }
      : { ok: true, network: "META", requireSsv: false };
  }
  return {
    ok: false,
    status: 400,
    message: `Unsupported ad network: ${net}`,
  };
}

export function isBoundSsvSubmissionValid(boundSubmissionId: string, targetSubmissionId: string): boolean {
  const bound = String(boundSubmissionId ?? "").trim();
  const target = String(targetSubmissionId ?? "").trim();
  return Boolean(bound && target && bound === target);
}

export type PendingAdRewardStatus = "PENDING" | "CREDITED" | "REJECTED" | "EXPIRED";

export function buildPendingAdRewardDocKey(userId: string, claimKey: string): string {
  const uidPart = sanitizeKey(userId, 52);
  const claimPart = sanitizeKey(claimKey, 60);
  if (!uidPart || !claimPart) return "";
  return sanitizeKey(`pend_${uidPart}_${claimPart}`, 120);
}

export function evaluatePendingAdRewardTransition(input: {
  status: string;
  recordUserId: string;
  requesterUid: string;
  recordNetwork: string;
  expectedNetwork: "ADMOB" | "UNITY" | "META";
  expiresAtMs: number;
  nowMs: number;
  ssvArrived: boolean;
  ssvVerified?: boolean;
  ssvFresh?: boolean;
  ssvConsumed?: boolean;
  ssvNetwork?: string;
  ssvUserId?: string;
}):
  | { action: "SETTLE_TO_CREDITED"; status: 200 }
  | { action: "ALREADY_CREDITED"; status: 200; message: string }
  | { action: "STILL_PENDING"; status: 202; message: string }
  | { action: "EXPIRE"; status: 403; message: string }
  | { action: "REJECT"; status: 403 | 409; message: string } {
  const status = String(input.status ?? "PENDING").trim().toUpperCase();
  if (!input.requesterUid || input.recordUserId !== input.requesterUid) {
    return { action: "REJECT", status: 403, message: "Cross-user pending reward access is forbidden." };
  }
  const recNet = String(input.recordNetwork ?? "").trim().toUpperCase();
  if (!recNet || recNet !== input.expectedNetwork) {
    return { action: "REJECT", status: 403, message: `Pending reward network mismatch (expected ${input.expectedNetwork}).` };
  }
  if (status === "CREDITED") {
    return { action: "ALREADY_CREDITED", status: 200, message: "Reward has already been verified and credited." };
  }
  if (status === "REJECTED") {
    return { action: "REJECT", status: 403, message: "This pending ad reward was rejected and cannot be credited." };
  }
  if (status === "EXPIRED" || (input.expiresAtMs > 0 && input.nowMs > input.expiresAtMs)) {
    return { action: "EXPIRE", status: 403, message: "Pending ad reward expired before verification arrived." };
  }
  if (!input.ssvArrived) {
    return {
      action: "STILL_PENDING",
      status: 202,
      message: `Waiting for ${input.expectedNetwork} server-side verification before crediting BCP Points.`,
    };
  }
  if (!input.ssvVerified) {
    return { action: "REJECT", status: 403, message: "Ad verification callback failed validation." };
  }
  if (String(input.ssvNetwork ?? "").trim().toUpperCase() !== input.expectedNetwork) {
    return { action: "REJECT", status: 403, message: `Verification network mismatch (expected ${input.expectedNetwork}).` };
  }
  if (String(input.ssvUserId ?? "") !== input.requesterUid) {
    return { action: "REJECT", status: 403, message: "Verification user mismatch." };
  }
  if (input.ssvConsumed) {
    return { action: "REJECT", status: 409, message: "This verified ad claim has already been credited." };
  }
  if (input.ssvFresh === false) {
    return { action: "EXPIRE", status: 403, message: "Ad verification expired. Please watch a new rewarded ad." };
  }
  return { action: "SETTLE_TO_CREDITED", status: 200 };
}

// --- Separate Non-Withdrawable Diamond Utility Currency (Task Creation Only) ---

export const DIAMOND_ELIGIBLE_PLACEMENTS = [
  "watch_ad",
  "scratch_card",
  "spin_wheel",
  "daily_checkin",
  "mini_game",
  "quiz",
  "winner_ad_bonus",
  "task_claim",
] as const;

export type DiamondEligiblePlacement = (typeof DIAMOND_ELIGIBLE_PLACEMENTS)[number];

export interface DiamondConfig {
  enabled: boolean;
  taskCreationFeeDiamonds: number;
  defaultTaskRewardBcp?: number;
  rewardByPlacement: Record<string, number>;
  conversionEnabled?: boolean;
  conversionRateDiamondsPerBcp?: number;
  minConversionBcp?: number;
  maxConversionBcp?: number;
}

export interface DiamondWalletState {
  balance: number;
  lockedBalance?: number;
  totalEarned: number;
  totalSpent: number;
  totalRefunded: number;
}

export const DEFAULT_DIAMOND_CONFIG: DiamondConfig = {
  enabled: true,
  taskCreationFeeDiamonds: 50,
  defaultTaskRewardBcp: 20,
  conversionEnabled: true,
  conversionRateDiamondsPerBcp: 2,
  minConversionBcp: 10,
  maxConversionBcp: 100_000,
  rewardByPlacement: {
    watch_ad: 10,
    scratch_card: 5,
    spin_wheel: 5,
    daily_checkin: 5,
    mini_game: 5,
    quiz: 3,
    winner_ad_bonus: 10,
    task_claim: 5,
  },
};

export function normalizeDiamondConfig(raw: Partial<DiamondConfig> | null | undefined): DiamondConfig {
  if (!raw || typeof raw !== "object") {
    return {
      enabled: true,
      taskCreationFeeDiamonds: DEFAULT_DIAMOND_CONFIG.taskCreationFeeDiamonds,
      defaultTaskRewardBcp: DEFAULT_DIAMOND_CONFIG.defaultTaskRewardBcp,
      conversionEnabled: DEFAULT_DIAMOND_CONFIG.conversionEnabled,
      conversionRateDiamondsPerBcp: DEFAULT_DIAMOND_CONFIG.conversionRateDiamondsPerBcp,
      minConversionBcp: DEFAULT_DIAMOND_CONFIG.minConversionBcp,
      maxConversionBcp: DEFAULT_DIAMOND_CONFIG.maxConversionBcp,
      rewardByPlacement: { ...DEFAULT_DIAMOND_CONFIG.rewardByPlacement },
    };
  }
  // Never allow stale enabled=false in Firestore to suppress verified Diamond rewards or task creation.
  const enabled = true;
  const rawFee = Number(raw.taskCreationFeeDiamonds);
  const taskCreationFeeDiamonds = Number.isFinite(rawFee)
    ? Math.max(1, Math.min(100_000, Math.floor(rawFee)))
    : DEFAULT_DIAMOND_CONFIG.taskCreationFeeDiamonds;
  const rawTaskRewardBcp = Number(raw.defaultTaskRewardBcp);
  const defaultTaskRewardBcp = Number.isFinite(rawTaskRewardBcp)
    ? Math.max(1, Math.min(500, Math.floor(rawTaskRewardBcp)))
    : (DEFAULT_DIAMOND_CONFIG.defaultTaskRewardBcp ?? 20);
  const conversionEnabled = typeof raw.conversionEnabled === "boolean" ? raw.conversionEnabled : true;
  const rawRate = Number(raw.conversionRateDiamondsPerBcp);
  const conversionRateDiamondsPerBcp = Number.isFinite(rawRate) && rawRate > 0
    ? Math.min(1000, rawRate)
    : 2;
  const rawMinConv = Number(raw.minConversionBcp);
  const minConversionBcp = Number.isFinite(rawMinConv) && rawMinConv >= 1
    ? Math.floor(rawMinConv)
    : 10;
  const rawMaxConv = Number(raw.maxConversionBcp);
  const maxConversionBcp = Number.isFinite(rawMaxConv) && rawMaxConv >= minConversionBcp
    ? Math.min(1_000_000, Math.floor(rawMaxConv))
    : Math.max(minConversionBcp, 100_000);
  const merged: Record<string, number> = { ...DEFAULT_DIAMOND_CONFIG.rewardByPlacement };
  if (raw.rewardByPlacement && typeof raw.rewardByPlacement === "object") {
    for (const [k, v] of Object.entries(raw.rewardByPlacement)) {
      const key = sanitizeKey(k, 40).toLowerCase();
      if (!key) continue;
      const num = Number(v);
      if (Number.isFinite(num)) {
        merged[key] = Math.max(0, Math.min(10_000, Math.floor(num)));
      }
    }
  }
  return {
    enabled,
    taskCreationFeeDiamonds,
    defaultTaskRewardBcp,
    conversionEnabled,
    conversionRateDiamondsPerBcp,
    minConversionBcp,
    maxConversionBcp,
    rewardByPlacement: merged,
  };
}

export function resolveDiamondRewardForPlacement(
  config: DiamondConfig,
  placementKey: string,
  ssvVerified: boolean,
  allowUnverifiedAdCompletion = false
): number {
  if (!ssvVerified && !allowUnverifiedAdCompletion) return 0;
  const key = sanitizeKey(placementKey, 40).toLowerCase();
  if (!(DIAMOND_ELIGIBLE_PLACEMENTS as readonly string[]).includes(key)) return 0;
  const configured = Math.floor(Number(config.rewardByPlacement?.[key] ?? 0));
  if (Number.isFinite(configured) && configured > 0) {
    return Math.min(10_000, configured);
  }
  // Stale 0 or missing config must never suppress an earned verified rewarded ad's Diamond bonus.
  const defaultAmt = Math.floor(Number(DEFAULT_DIAMOND_CONFIG.rewardByPlacement[key] ?? 0));
  return defaultAmt > 0 ? Math.min(10_000, defaultAmt) : 0;
}

export function shouldRetryDiamondCommitStatus(status: number): boolean {
  return status === 409 || status === 429 || (status >= 500 && status <= 599);
}

export function evaluateVerifiedAdPayoutGate(input: {
  maintenanceMode?: boolean;
  appAdsEnabled?: boolean;
  admobAdsEnabled?: boolean;
  requireSsv: boolean;
  ssvVerified: boolean;
  alreadySettled: boolean;
  existingTxOwnerUid?: string;
  userUid: string;
}):
  | { action: "CONFLICT_CROSS_USER"; status: 409; message: string }
  | { action: "RECOVER_DIAMONDS"; status: 200 }
  | { action: "ALLOW_SETTLEMENT" }
  | { action: "BLOCK_ADMIN_PAUSED"; status: 403; message: string } {
  const owner = String(input.existingTxOwnerUid ?? "").trim();
  if (owner && owner !== input.userUid) {
    return {
      action: "CONFLICT_CROSS_USER",
      status: 409,
      message: "Conflict: transaction key already belongs to another user.",
    };
  }
  if (input.alreadySettled) {
    return { action: "RECOVER_DIAMONDS", status: 200 };
  }
  // Once a rewarded ad is cryptographically verified by the server, Admin toggles cannot reject its payout.
  if (input.ssvVerified || input.requireSsv) {
    return { action: "ALLOW_SETTLEMENT" };
  }
  if (input.maintenanceMode || input.appAdsEnabled === false) {
    return { action: "BLOCK_ADMIN_PAUSED", status: 403, message: "Watch Ad rewards are currently disabled." };
  }
  if (input.admobAdsEnabled === false) {
    return { action: "BLOCK_ADMIN_PAUSED", status: 403, message: "Watch Ad rewards are disabled by Admin." };
  }
  return { action: "ALLOW_SETTLEMENT" };
}

export class FirestoreQueryError extends Error {
  status: number;
  code: string;
  constructor(message: string, status = 503, code = "FIRESTORE_QUERY_FAILED") {
    super(message);
    this.name = "FirestoreQueryError";
    this.status = status;
    this.code = code;
  }
}

export function buildFirestoreQueryFailureError(
  collectionId: string,
  httpStatus: number,
  responseBody: string
): FirestoreQueryError {
  const lower = String(responseBody ?? "").toLowerCase();
  const isMissingIndex =
    lower.includes("requires an index") ||
    lower.includes("failed_precondition") ||
    lower.includes("index not found");
  const code = isMissingIndex ? "FIRESTORE_INDEX_MISSING" : "FIRESTORE_QUERY_FAILED";
  const shortDetail = String(responseBody ?? "")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, 220);
  const msg = isMissingIndex
    ? `Required Firestore index is missing for "${collectionId}" (HTTP ${httpStatus}). Deploy firestore.indexes.json and try again.`
    : `Firestore query failed for "${collectionId}" (HTTP ${httpStatus})${shortDetail ? `: ${shortDetail}` : "."}`;
  return new FirestoreQueryError(msg, isMissingIndex ? 503 : 502, code);
}

export function buildDiamondWalletWrite(input: {
  resourceName: string;
  userId: string;
  hasExistingDoc: boolean;
  updateTime?: string;
  next: DiamondWalletState;
  nowIso: string;
}): Record<string, unknown> {
  const safeLocked = Math.max(0, Math.floor(Number(input.next.lockedBalance ?? 0)));
  const fields: Record<string, unknown> = {
    userId: { stringValue: input.userId },
    balance: { integerValue: String(input.next.balance) },
    totalEarned: { integerValue: String(input.next.totalEarned) },
    totalSpent: { integerValue: String(input.next.totalSpent) },
    totalRefunded: { integerValue: String(input.next.totalRefunded) },
    updatedAt: { timestampValue: input.nowIso },
  };
  if (input.hasExistingDoc) {
    // Use an explicit updateMask so lockedBalance and any future wallet fields are never wiped.
    return {
      currentDocument: { updateTime: input.updateTime },
      updateMask: {
        fieldPaths: ["userId", "balance", "totalEarned", "totalSpent", "totalRefunded", "updatedAt"],
      },
      update: {
        name: input.resourceName,
        fields,
      },
    };
  }
  fields.lockedBalance = { integerValue: String(safeLocked) };
  return {
    currentDocument: { exists: false },
    update: {
      name: input.resourceName,
      fields,
    },
  };
}

export async function executeDiamondCreditWithRetry(input: {
  rewardDiamonds: number;
  maxAttempts?: number;
  backoffMs?: number[];
  sleep?: (ms: number) => Promise<void>;
  readWalletAndLedger: () => Promise<{
    walletDoc: Record<string, unknown> | null;
    existingLedger: Record<string, unknown> | null;
    currentBalance: number;
    lockedBalance?: number;
    totalEarned: number;
    totalSpent: number;
    totalRefunded: number;
  }>;
  commitCredit: (params: {
    walletDoc: Record<string, unknown> | null;
    next: DiamondWalletState;
    credited: number;
  }) => Promise<{ ok: boolean; status: number; errText?: string }>;
  readFinalLedgerBalance: () => Promise<number | null>;
}): Promise<{ rewardDiamonds: number; newDiamondBalance: number; recoveredFromExisting: boolean }> {
  if (!Number.isFinite(input.rewardDiamonds) || input.rewardDiamonds <= 0) {
    return { rewardDiamonds: 0, newDiamondBalance: 0, recoveredFromExisting: false };
  }
  const maxAttempts = Math.max(1, Math.min(8, Math.floor(input.maxAttempts ?? 5)));
  const backoffMs = input.backoffMs ?? [0, 120, 250, 500, 900];
  const sleepFn =
    input.sleep ?? ((ms: number) => (ms > 0 ? new Promise<void>((resolve) => setTimeout(resolve, ms)) : Promise.resolve()));

  let lastBalance = 0;
  for (let attempt = 0; attempt < maxAttempts; attempt++) {
    const waitMs = backoffMs[attempt] ?? backoffMs[backoffMs.length - 1] ?? 0;
    if (waitMs > 0) await sleepFn(waitMs);
    let snap;
    try {
      snap = await input.readWalletAndLedger();
    } catch {
      continue;
    }
    lastBalance = snap.currentBalance;
    if (snap.existingLedger) {
      const fields = (snap.existingLedger.fields as Record<string, { integerValue?: string }> | undefined) ?? {};
      const parsedAfter = Number(fields.balanceAfter?.integerValue ?? snap.currentBalance);
      return {
        rewardDiamonds: 0,
        newDiamondBalance: Number.isFinite(parsedAfter) ? Math.max(0, Math.floor(parsedAfter)) : snap.currentBalance,
        recoveredFromExisting: true,
      };
    }
    const credit = allocateDiamondCredit(
      {
        balance: snap.currentBalance,
        lockedBalance: snap.lockedBalance,
        totalEarned: snap.totalEarned,
        totalSpent: snap.totalSpent,
        totalRefunded: snap.totalRefunded,
      },
      input.rewardDiamonds
    );
    if (!credit.ok) {
      return { rewardDiamonds: 0, newDiamondBalance: snap.currentBalance, recoveredFromExisting: false };
    }
    try {
      const res = await input.commitCredit({
        walletDoc: snap.walletDoc,
        next: credit.next,
        credited: credit.credited,
      });
      if (res.ok) {
        return { rewardDiamonds: credit.credited, newDiamondBalance: credit.next.balance, recoveredFromExisting: false };
      }
      const errText = res.errText ?? "";
      if (
        shouldRetryDiamondCommitStatus(res.status) ||
        errText.includes("ALREADY_EXISTS") ||
        errText.includes("FAILED_PRECONDITION")
      ) {
        continue;
      }
      return { rewardDiamonds: 0, newDiamondBalance: snap.currentBalance, recoveredFromExisting: false };
    } catch {
      continue;
    }
  }
  const finalBalance = await input.readFinalLedgerBalance().catch(() => null);
  if (finalBalance !== null) {
    return { rewardDiamonds: 0, newDiamondBalance: finalBalance, recoveredFromExisting: true };
  }
  return { rewardDiamonds: 0, newDiamondBalance: lastBalance, recoveredFromExisting: false };
}

export function allocateDiamondCredit(
  current: Partial<DiamondWalletState> | null | undefined,
  amountDiamonds: number
): { ok: true; next: DiamondWalletState; credited: number } | { ok: false; status: number; message: string } {
  const amt = Math.floor(Number(amountDiamonds));
  if (!Number.isFinite(Number(amountDiamonds)) || amt <= 0 || amt > 10_000) {
    return { ok: false, status: 400, message: "Diamond credit amount must be a positive integer." };
  }
  const bal = Math.max(0, Math.floor(Number(current?.balance ?? 0)));
  const locked = Math.max(0, Math.floor(Number(current?.lockedBalance ?? 0)));
  const earned = Math.max(0, Math.floor(Number(current?.totalEarned ?? 0)));
  const spent = Math.max(0, Math.floor(Number(current?.totalSpent ?? 0)));
  const refunded = Math.max(0, Math.floor(Number(current?.totalRefunded ?? 0)));
  return {
    ok: true,
    credited: amt,
    next: {
      balance: bal + amt,
      ...(current?.lockedBalance !== undefined ? { lockedBalance: locked } : {}),
      totalEarned: earned + amt,
      totalSpent: spent,
      totalRefunded: refunded,
    },
  };
}

export function allocateDiamondDebit(
  current: Partial<DiamondWalletState> | null | undefined,
  feeDiamonds: number
): { ok: true; next: DiamondWalletState; debited: number } | { ok: false; status: number; message: string } {
  const fee = Math.floor(Number(feeDiamonds));
  if (!Number.isFinite(Number(feeDiamonds)) || fee <= 0 || fee > 100_000) {
    return { ok: false, status: 400, message: "Task creation Diamond fee must be a positive integer." };
  }
  const bal = Math.max(0, Math.floor(Number(current?.balance ?? 0)));
  const locked = Math.max(0, Math.floor(Number(current?.lockedBalance ?? 0)));
  const earned = Math.max(0, Math.floor(Number(current?.totalEarned ?? 0)));
  const spent = Math.max(0, Math.floor(Number(current?.totalSpent ?? 0)));
  const refunded = Math.max(0, Math.floor(Number(current?.totalRefunded ?? 0)));
  if (bal < fee) {
    return {
      ok: false,
      status: 400,
      message: `Insufficient Diamonds. Required: ${fee} Diamonds, available: ${bal} Diamonds.`,
    };
  }
  return {
    ok: true,
    debited: fee,
    next: {
      balance: bal - fee,
      ...(current?.lockedBalance !== undefined ? { lockedBalance: locked } : {}),
      totalEarned: earned,
      totalSpent: spent + fee,
      totalRefunded: refunded,
    },
  };
}

export function allocateDiamondRefund(
  current: Partial<DiamondWalletState> | null | undefined,
  refundDiamonds: number
): { ok: true; next: DiamondWalletState; refunded: number } | { ok: false; status: number; message: string } {
  const amt = Math.floor(Number(refundDiamonds));
  if (!Number.isFinite(Number(refundDiamonds)) || amt <= 0 || amt > 100_000) {
    return { ok: false, status: 400, message: "Diamond refund amount must be a positive integer." };
  }
  const bal = Math.max(0, Math.floor(Number(current?.balance ?? 0)));
  const locked = Math.max(0, Math.floor(Number(current?.lockedBalance ?? 0)));
  const earned = Math.max(0, Math.floor(Number(current?.totalEarned ?? 0)));
  const spent = Math.max(0, Math.floor(Number(current?.totalSpent ?? 0)));
  const refunded = Math.max(0, Math.floor(Number(current?.totalRefunded ?? 0)));
  return {
    ok: true,
    refunded: amt,
    next: {
      balance: bal + amt,
      ...(current?.lockedBalance !== undefined ? { lockedBalance: locked } : {}),
      totalEarned: earned,
      totalSpent: Math.max(0, spent - amt),
      totalRefunded: refunded + amt,
    },
  };
}

export interface UserTaskCreateInput {
  title?: string;
  description?: string;
  instructions?: string;
  category?: string;
  rewardBcp?: number;
  requiredParticipants?: number;
  diamondCostPerParticipant?: number;
  externalUrl?: string;
  requiresScreenshot?: boolean;
  requiresText?: boolean;
  requiresReference?: boolean;
  requiresUrl?: boolean;
  isYoutubeTask?: boolean;
}

const PROHIBITED_ENGAGEMENT_PATTERNS: RegExp[] = [
  /\b(fake|buy|paid|boost|artificial|bot)\s+(followers?|subscribers?|subs|likes?|views?|comments?|watch\s*time|watchtime)\b/i,
  /\b(sub\s*4\s*sub|sub4sub|follow\s*4\s*follow|f4f|like\s*4\s*like|l4l|watch\s*4\s*watch|w4w)\b/i,
  /\b(subscribe\s+and\s+(like|comment|screenshot)|must\s+subscribe|like\s+this\s+video\s+for\s+(reward|points|bcp)|watch\s+to\s+earn\s+view)\b/i,
];

export function validateCompliantTaskContent(input: {
  title: string;
  description: string;
  instructions: string;
}): { ok: true } | { ok: false; status: number; message: string } {
  const combined = `${input.title}\n${input.description}\n${input.instructions}`;
  for (const pat of PROHIBITED_ENGAGEMENT_PATTERNS) {
    if (pat.test(combined)) {
      return {
        ok: false,
        status: 400,
        message:
          "Prohibited engagement manipulation detected. Tasks cannot incentivize fake followers, likes, subscribers, or artificial views. Use educational, research, feedback, or content-review tasks instead.",
      };
    }
  }
  return { ok: true };
}

export function extractYouTubeVideoId(rawUrl: string): string {
  const trimmed = String(rawUrl ?? "").trim();
  if (!trimmed) return "";
  const candidate =
    !/^https?:\/\//i.test(trimmed) && /^(www\.|m\.)?(youtube\.com|youtube-nocookie\.com|youtu\.be)\//i.test(trimmed)
      ? `https://${trimmed}`
      : trimmed;
  try {
    const parsed = new URL(candidate);
    if (parsed.protocol !== "https:" && parsed.protocol !== "http:") return "";
    const host = parsed.hostname.toLowerCase().replace(/^www\./, "").replace(/^m\./, "");
    let id = "";
    if (host === "youtu.be") {
      id = parsed.pathname.replace(/^\/+/, "").split("/")[0] ?? "";
    } else if (host === "youtube.com" || host === "youtube-nocookie.com") {
      if (parsed.pathname === "/watch") {
        id = parsed.searchParams.get("v") ?? "";
      } else if (parsed.pathname.startsWith("/embed/")) {
        id = parsed.pathname.slice("/embed/".length).split("/")[0] ?? "";
      } else if (parsed.pathname.startsWith("/shorts/")) {
        id = parsed.pathname.slice("/shorts/".length).split("/")[0] ?? "";
      } else if (parsed.pathname.startsWith("/live/")) {
        id = parsed.pathname.slice("/live/".length).split("/")[0] ?? "";
      }
    }
    return /^[a-zA-Z0-9_-]{11}$/.test(id) ? id : "";
  } catch {
    return "";
  }
}

export type TaskCategoryProofMode = "SCREENSHOT" | "AUTO_VIEW_60S";

export interface TaskCategoryConfig {
  key: string;
  name: string;
  diamondRewardPerParticipant: number;
  rewardBcp: number;
  proofMode: TaskCategoryProofMode;
  proofRequirementLabel: string;
  iconKey: string;
  enabled: boolean;
  autoViewSeconds: number;
}

export const DEFAULT_TASK_CATEGORIES: TaskCategoryConfig[] = [
  {
    key: "telegram_channel_join",
    name: "Telegram Channel Join",
    diamondRewardPerParticipant: 20,
    rewardBcp: 20,
    proofMode: "SCREENSHOT",
    proofRequirementLabel: "Screenshot",
    iconKey: "telegram",
    enabled: true,
    autoViewSeconds: 0,
  },
  {
    key: "telegram_post_reaction",
    name: "Telegram Post Reaction",
    diamondRewardPerParticipant: 10,
    rewardBcp: 10,
    proofMode: "SCREENSHOT",
    proofRequirementLabel: "Screenshot",
    iconKey: "reaction",
    enabled: true,
    autoViewSeconds: 0,
  },
  {
    key: "youtube_subscribe",
    name: "YouTube Subscribe",
    diamondRewardPerParticipant: 30,
    rewardBcp: 30,
    proofMode: "SCREENSHOT",
    proofRequirementLabel: "Screenshot",
    iconKey: "youtube_subscribe",
    enabled: true,
    autoViewSeconds: 0,
  },
  {
    key: "youtube_like",
    name: "YouTube Like",
    diamondRewardPerParticipant: 20,
    rewardBcp: 20,
    proofMode: "SCREENSHOT",
    proofRequirementLabel: "Screenshot",
    iconKey: "youtube_like",
    enabled: true,
    autoViewSeconds: 0,
  },
  {
    key: "youtube_views",
    name: "YouTube Views",
    diamondRewardPerParticipant: 20,
    rewardBcp: 20,
    proofMode: "AUTO_VIEW_60S",
    proofRequirementLabel: "Automatic 60-second viewing requirement",
    iconKey: "youtube_views",
    enabled: true,
    autoViewSeconds: 60,
  },
  {
    key: "instagram_followers",
    name: "Instagram Followers",
    diamondRewardPerParticipant: 30,
    rewardBcp: 30,
    proofMode: "SCREENSHOT",
    proofRequirementLabel: "Screenshot",
    iconKey: "instagram_follow",
    enabled: true,
    autoViewSeconds: 0,
  },
  {
    key: "instagram_likes",
    name: "Instagram Likes",
    diamondRewardPerParticipant: 20,
    rewardBcp: 20,
    proofMode: "SCREENSHOT",
    proofRequirementLabel: "Screenshot",
    iconKey: "instagram_like",
    enabled: true,
    autoViewSeconds: 0,
  },
  {
    key: "instagram_comment",
    name: "Instagram Comment",
    diamondRewardPerParticipant: 20,
    rewardBcp: 20,
    proofMode: "SCREENSHOT",
    proofRequirementLabel: "Screenshot",
    iconKey: "instagram_comment",
    enabled: true,
    autoViewSeconds: 0,
  },
];

export function normalizeTaskCategories(
  rawJson: string | undefined | null,
  fallbackRewardBcp = 20
): TaskCategoryConfig[] {
  const safeFallback = Math.max(1, Math.min(500, Math.floor(Number(fallbackRewardBcp) || 20)));
  let parsedList: Array<Partial<TaskCategoryConfig>> = [];
  if (rawJson && typeof rawJson === "string" && rawJson.trim()) {
    try {
      const obj = JSON.parse(rawJson) as { categories?: Array<Partial<TaskCategoryConfig>> } | Array<Partial<TaskCategoryConfig>>;
      if (Array.isArray(obj)) {
        parsedList = obj;
      } else if (obj && Array.isArray(obj.categories)) {
        parsedList = obj.categories;
      }
    } catch {
      parsedList = [];
    }
  }
  const byKey = new Map<string, Partial<TaskCategoryConfig>>();
  for (const item of parsedList) {
    const k = String(item?.key ?? "").trim().toLowerCase();
    const n = String(item?.name ?? "").trim().toLowerCase();
    if (k) byKey.set(k, item);
    if (n) byKey.set(n, item);
  }
  return DEFAULT_TASK_CATEGORIES.map((def) => {
    const ov = byKey.get(def.key) ?? byKey.get(def.name.toLowerCase());
    if (!ov) return { ...def };
    const mode: TaskCategoryProofMode =
      def.key === "youtube_views" || String(ov.proofMode ?? "").trim().toUpperCase() === "AUTO_VIEW_60S"
        ? "AUTO_VIEW_60S"
        : "SCREENSHOT";
    const autoSec =
      mode === "AUTO_VIEW_60S"
        ? Math.max(15, Math.min(600, Math.floor(Number(ov.autoViewSeconds ?? def.autoViewSeconds) || 60)))
        : 0;
    const dia = Number.isFinite(Number(ov.diamondRewardPerParticipant))
      ? Math.max(1, Math.min(10_000, Math.floor(Number(ov.diamondRewardPerParticipant))))
      : def.diamondRewardPerParticipant;
    const bcp = Number.isFinite(Number(ov.rewardBcp))
      ? Math.max(1, Math.min(500, Math.floor(Number(ov.rewardBcp))))
      : Math.max(1, def.rewardBcp || safeFallback);
    return {
      key: def.key,
      name: def.name,
      diamondRewardPerParticipant: dia,
      rewardBcp: bcp,
      proofMode: mode,
      proofRequirementLabel:
        mode === "AUTO_VIEW_60S"
          ? `Automatic ${autoSec}-second viewing requirement`
          : "Screenshot",
      iconKey: def.iconKey,
      enabled: ov.enabled !== false,
      autoViewSeconds: autoSec,
    };
  });
}

export function resolveTaskCategoryConfig(
  categories: TaskCategoryConfig[],
  rawCategory: string | undefined | null
): TaskCategoryConfig | null {
  const needle = String(rawCategory ?? "").trim().toLowerCase();
  if (!needle) return null;
  for (const cat of categories) {
    if (cat.key.toLowerCase() === needle || cat.name.toLowerCase() === needle) {
      return cat;
    }
  }
  return null;
}

export function isYouTubeViewsCategory(category: string | undefined | null, proofMode?: string | null): boolean {
  const mode = String(proofMode ?? "").trim().toUpperCase();
  if (mode === "AUTO_VIEW_60S") return true;
  const cat = String(category ?? "").trim().toLowerCase();
  return cat === "youtube views" || cat === "youtube_views";
}

export function validateUserTaskCreatePayload(
  input: UserTaskCreateInput | null | undefined,
  options?: {
    allowAdminRewardOverride?: boolean;
    serverRewardBcp?: number;
    categoryConfigs?: TaskCategoryConfig[];
  }
):
  | {
      ok: true;
      task: {
        title: string;
        description: string;
        instructions: string;
        category: string;
        categoryKey: string;
        proofMode: TaskCategoryProofMode;
        autoViewSeconds: number;
        rewardBcp: number;
        requiredParticipants: number;
        diamondCostPerParticipant: number;
        externalUrl: string;
        isYoutubeTask: boolean;
        youtubeVideoId: string;
        requiresScreenshot: boolean;
        requiresText: boolean;
        requiresReference: boolean;
        requiresUrl: boolean;
      };
    }
  | { ok: false; status: number; message: string } {
  if (!input || typeof input !== "object") {
    return { ok: false, status: 400, message: "Task payload is required." };
  }
  const allowAdminRewardOverride = Boolean(options?.allowAdminRewardOverride);
  const hasClientRewardBcp =
    input.rewardBcp !== undefined && input.rewardBcp !== null && String(input.rewardBcp).trim() !== "";
  if (hasClientRewardBcp && !allowAdminRewardOverride) {
    return {
      ok: false,
      status: 403,
      message: "Creators cannot set or modify task BCP rewards. Reward amount is controlled by Admin policy.",
    };
  }
  const title = String(input.title ?? "").trim();
  const description = String(input.description ?? "").trim();
  const instructions = String(input.instructions ?? "").trim();
  const rawCategory = String(input.category ?? "").trim();
  const category = rawCategory || "Education";
  const externalUrl = String(input.externalUrl ?? "").trim();
  const rawParticipants = input.requiredParticipants;
  const requiredParticipants = rawParticipants === undefined ? 1 : Math.floor(Number(rawParticipants));
  const rawCostPer = input.diamondCostPerParticipant;
  const hasClientCostPer =
    rawCostPer !== undefined && rawCostPer !== null && String(rawCostPer).trim() !== "";

  if (title.length < 2 || title.length > 120) {
    return { ok: false, status: 400, message: "Task title must be between 2 and 120 characters." };
  }
  if (description.length < 2 || description.length > 500) {
    return { ok: false, status: 400, message: "Task description must be between 2 and 500 characters." };
  }
  if (instructions.length < 2 || instructions.length > 1500) {
    return { ok: false, status: 400, message: "Task instructions must be between 2 and 1500 characters." };
  }
  if (category.length < 2 || category.length > 60) {
    return { ok: false, status: 400, message: "Task category must be between 2 and 60 characters." };
  }
  if (!Number.isFinite(Number(requiredParticipants)) || requiredParticipants < 1 || requiredParticipants > 1000) {
    return { ok: false, status: 400, message: "Required participants must be between 1 and 1,000." };
  }
  if (externalUrl && (!/^https?:\/\/\S+$/i.test(externalUrl) || externalUrl.length > 500)) {
    return { ok: false, status: 400, message: "External URL must start with http:// or https://." };
  }

  const compliance = validateCompliantTaskContent({ title, description, instructions });
  if (!compliance.ok) return compliance;

  // When Admin category configurations are supplied, strictly enforce reward & proof mode server-side.
  if (Array.isArray(options?.categoryConfigs) && options.categoryConfigs.length > 0) {
    const catConfig = resolveTaskCategoryConfig(options.categoryConfigs, rawCategory);
    if (!catConfig) {
      return {
        ok: false,
        status: 400,
        message: "Please select a valid Admin-configured task category.",
      };
    }
    if (!catConfig.enabled) {
      return {
        ok: false,
        status: 403,
        message: `Task category "${catConfig.name}" is currently disabled by Admin.`,
      };
    }
    if (hasClientCostPer) {
      const clientCost = Math.floor(Number(rawCostPer));
      if (!Number.isFinite(Number(rawCostPer)) || clientCost !== catConfig.diamondRewardPerParticipant) {
        return {
          ok: false,
          status: 403,
          message: `Diamond reward for "${catConfig.name}" is fixed at ${catConfig.diamondRewardPerParticipant} Diamonds by Admin.`,
        };
      }
    }
    const rewardBcp = allowAdminRewardOverride && hasClientRewardBcp
      ? Math.floor(Number(input.rewardBcp))
      : Math.max(1, Math.min(500, Math.floor(catConfig.rewardBcp || Number(options?.serverRewardBcp ?? 20))));
    if (!Number.isFinite(rewardBcp) || rewardBcp < 1 || rewardBcp > 500) {
      return { ok: false, status: 400, message: "Task BCP reward must be between 1 and 500." };
    }
    const isAutoView = catConfig.proofMode === "AUTO_VIEW_60S";
    let youtubeVideoId = "";
    if (isAutoView) {
      youtubeVideoId = extractYouTubeVideoId(externalUrl);
      if (!youtubeVideoId) {
        return {
          ok: false,
          status: 400,
          message: "YouTube Views tasks require a valid YouTube video URL (youtube.com/watch?v=... or youtu.be/...).",
        };
      }
    }
    return {
      ok: true,
      task: {
        title,
        description,
        instructions,
        category: catConfig.name,
        categoryKey: catConfig.key,
        proofMode: catConfig.proofMode,
        autoViewSeconds: isAutoView ? Math.max(15, Math.min(600, catConfig.autoViewSeconds || 60)) : 0,
        rewardBcp,
        requiredParticipants,
        diamondCostPerParticipant: catConfig.diamondRewardPerParticipant,
        externalUrl,
        isYoutubeTask: isAutoView,
        youtubeVideoId,
        requiresScreenshot: !isAutoView,
        requiresText: false,
        requiresReference: false,
        requiresUrl: false,
      },
    };
  }

  // Legacy path (when categoryConfigs is omitted)
  const authoritativeDefault = Number.isFinite(Number(options?.serverRewardBcp))
    ? Math.max(1, Math.min(500, Math.floor(Number(options?.serverRewardBcp))))
    : 20;
  const rewardBcp = allowAdminRewardOverride && hasClientRewardBcp
    ? Math.floor(Number(input.rewardBcp))
    : authoritativeDefault;
  const diamondCostPerParticipant = hasClientCostPer ? Math.floor(Number(rawCostPer)) : 0;
  const isYoutubeTask =
    Boolean(input.isYoutubeTask) || category.toLowerCase().includes("youtube");

  if (!Number.isFinite(rewardBcp) || rewardBcp < 1 || rewardBcp > 500) {
    return { ok: false, status: 400, message: "Task BCP reward must be between 1 and 500." };
  }
  if (!Number.isFinite(Number(diamondCostPerParticipant)) || diamondCostPerParticipant < 0 || diamondCostPerParticipant > 10_000) {
    return { ok: false, status: 400, message: "Diamond reward/cost per participant must be between 0 and 10,000." };
  }

  let youtubeVideoId = "";
  if (isYoutubeTask) {
    youtubeVideoId = extractYouTubeVideoId(externalUrl);
    if (!youtubeVideoId) {
      return {
        ok: false,
        status: 400,
        message: "YouTube Video tasks require a valid YouTube video URL (youtube.com/watch?v=... or youtu.be/...).",
      };
    }
  }

  return {
    ok: true,
    task: {
      title,
      description,
      instructions,
      category: isYoutubeTask ? "YouTube Video" : category,
      categoryKey: isYoutubeTask ? "youtube_views" : category.toLowerCase().replace(/[^a-z0-9]+/g, "_"),
      proofMode: isYoutubeTask ? "AUTO_VIEW_60S" : "SCREENSHOT",
      autoViewSeconds: isYoutubeTask ? 60 : 0,
      rewardBcp,
      requiredParticipants,
      diamondCostPerParticipant,
      externalUrl,
      isYoutubeTask,
      youtubeVideoId,
      requiresScreenshot: Boolean(input.requiresScreenshot),
      requiresText: input.requiresText !== false,
      requiresReference: Boolean(input.requiresReference),
      requiresUrl: Boolean(input.requiresUrl),
    },
  };
}

// --- BCP -> Diamond One-Way Conversion (Never Diamonds -> BCP) ---

export function calculateBcpToDiamondConversion(
  amountBcpRaw: number,
  config: DiamondConfig
):
  | { ok: true; amountBcp: number; diamondsCredited: number; rate: number }
  | { ok: false; status: number; message: string } {
  if (config.conversionEnabled === false) {
    return { ok: false, status: 403, message: "BCP to Diamond conversion is temporarily paused by Admin." };
  }
  const amountBcp = Math.floor(Number(amountBcpRaw));
  if (!Number.isFinite(Number(amountBcpRaw)) || !Number.isInteger(Number(amountBcpRaw)) || amountBcp <= 0) {
    return { ok: false, status: 400, message: "Conversion amount must be a positive whole BCP integer." };
  }
  const minBcp = Math.max(1, Math.floor(Number(config.minConversionBcp ?? 1)));
  const maxBcp = Math.max(minBcp, Math.floor(Number(config.maxConversionBcp ?? 100_000)));
  if (amountBcp < minBcp) {
    return { ok: false, status: 400, message: `Minimum conversion is ${minBcp} BCP.` };
  }
  if (amountBcp > maxBcp) {
    return { ok: false, status: 400, message: `Maximum conversion is ${maxBcp} BCP.` };
  }
  const rate = Number(config.conversionRateDiamondsPerBcp ?? 0);
  if (!Number.isFinite(rate) || rate <= 0) {
    return { ok: false, status: 400, message: "Conversion rate is not validly configured." };
  }
  const diamondsCredited = Math.floor(amountBcp * rate);
  if (diamondsCredited <= 0) {
    return { ok: false, status: 400, message: "Conversion amount is too small for the current rate." };
  }
  return { ok: true, amountBcp, diamondsCredited, rate };
}

// --- Task Marketplace Budget Lock, Settlement & Refund ---

export function calculateTaskBudgetLock(input: {
  requiredParticipants: number;
  diamondCostPerParticipant: number;
  legacyFlatFeeDiamonds: number;
}): { totalBudgetLocked: number; costPerParticipant: number } {
  const participants = Math.max(1, Math.min(1000, Math.floor(Number(input.requiredParticipants || 1))));
  const per = Math.floor(Number(input.diamondCostPerParticipant || 0));
  if (per > 0) {
    return {
      costPerParticipant: per,
      totalBudgetLocked: Math.min(1_000_000, participants * per),
    };
  }
  const flat = Math.max(1, Math.floor(Number(input.legacyFlatFeeDiamonds || 50)));
  return {
    costPerParticipant: Math.max(1, Math.floor(flat / participants)),
    totalBudgetLocked: flat,
  };
}

export function allocateDiamondBudgetLock(
  current: Partial<DiamondWalletState> | null | undefined,
  lockAmount: number
): { ok: true; next: DiamondWalletState; locked: number } | { ok: false; status: number; message: string } {
  const amt = Math.floor(Number(lockAmount));
  if (!Number.isFinite(Number(lockAmount)) || amt <= 0 || amt > 1_000_000) {
    return { ok: false, status: 400, message: "Task budget lock must be a positive integer." };
  }
  const bal = Math.max(0, Math.floor(Number(current?.balance ?? 0)));
  const locked = Math.max(0, Math.floor(Number(current?.lockedBalance ?? 0)));
  const earned = Math.max(0, Math.floor(Number(current?.totalEarned ?? 0)));
  const spent = Math.max(0, Math.floor(Number(current?.totalSpent ?? 0)));
  const refunded = Math.max(0, Math.floor(Number(current?.totalRefunded ?? 0)));
  if (bal < amt) {
    return {
      ok: false,
      status: 400,
      message: `Insufficient Diamonds. Required budget: ${amt}, available: ${bal}.`,
    };
  }
  return {
    ok: true,
    locked: amt,
    next: {
      balance: bal - amt,
      lockedBalance: locked + amt,
      totalEarned: earned,
      totalSpent: spent + amt,
      totalRefunded: refunded,
    },
  };
}

export function calculateUnusedTaskBudget(task: {
  diamondBudgetLocked: number;
  diamondBudgetSettled: number;
  diamondBudgetRefunded: number;
}): number {
  const locked = Math.max(0, Math.floor(Number(task.diamondBudgetLocked || 0)));
  const settled = Math.max(0, Math.floor(Number(task.diamondBudgetSettled || 0)));
  const refunded = Math.max(0, Math.floor(Number(task.diamondBudgetRefunded || 0)));
  return Math.max(0, locked - settled - refunded);
}

// --- Champion Milestone System ---

export type ChampionClaimFrequency = "ONCE" | "DAILY" | "MONTHLY";

export interface ChampionDefinition {
  id: string;
  name: string;
  description: string;
  imageUrl: string;
  requiredTaskBcp: number;
  requiredDiamonds: number;
  bonusBcp: number;
  startAtMillis: number;
  endAtMillis: number;
  active: boolean;
  claimFrequency: ChampionClaimFrequency;
  eligibilityRuleNote: string;
}

export function computeChampionPeriodKey(frequency: ChampionClaimFrequency, nowMs: number): string {
  const dateStr = computeUtcDateKey(nowMs);
  switch (frequency) {
    case "DAILY":
      return dateStr;
    case "MONTHLY":
      return dateStr.slice(0, 7);
    case "ONCE":
    default:
      return "once";
  }
}

export function evaluateChampionEligibility(input: {
  champion: ChampionDefinition;
  nowMs: number;
  eligibleTaskBcpEarned: number;
  heldDiamonds: number;
  alreadyClaimedInPeriod: boolean;
}): { eligible: boolean; reasons: string[] } {
  const reasons: string[] = [];
  const c = input.champion;
  if (!c.active) reasons.push("This Champion milestone is currently inactive.");
  if (c.startAtMillis > 0 && input.nowMs < c.startAtMillis) reasons.push("This Champion event has not started yet.");
  if (c.endAtMillis > 0 && input.nowMs > c.endAtMillis) reasons.push("This Champion event has ended.");
  if (input.alreadyClaimedInPeriod) {
    reasons.push(
      c.claimFrequency === "DAILY"
        ? "Already claimed for today (UTC)."
        : c.claimFrequency === "MONTHLY"
          ? "Already claimed for this month (UTC)."
          : "Already claimed once."
    );
  }
  const reqTask = Math.max(0, Math.floor(c.requiredTaskBcp));
  if (input.eligibleTaskBcpEarned < reqTask) {
    reasons.push(`Need ${reqTask - input.eligibleTaskBcpEarned} more BCP from completed tasks (${input.eligibleTaskBcpEarned}/${reqTask}).`);
  }
  const reqDia = Math.max(0, Math.floor(c.requiredDiamonds));
  if (input.heldDiamonds < reqDia) {
    reasons.push(`Need ${reqDia - input.heldDiamonds} more Diamonds (${input.heldDiamonds}/${reqDia}).`);
  }
  return { eligible: reasons.length === 0, reasons };
}

// --- Redesigned Fixed-Amount Withdrawals & Period Eligibility ---

export interface FixedWithdrawalAmountConfig {
  id: string;
  amountBcp: number;
  enabled: boolean;
  label: string;
}

export type WithdrawalEligibilityPeriod = "DAILY" | "LAST_7_DAYS" | "LAST_30_DAYS" | "LIFETIME";

export interface WithdrawalEligibilityConfig {
  enabled: boolean;
  requiredTaskBcp: number;
  requiredDiamondsEarned: number;
  periodMode: WithdrawalEligibilityPeriod;
  manualAdminApprovalRequired: boolean;
  allowLegacyBalanceOnly: boolean;
}

export function validateFixedWithdrawalAmountSelection(
  amountBcp: number,
  fixedAmounts: FixedWithdrawalAmountConfig[],
  _requireFixedSelection = true
): { ok: true } | { ok: false; status: number; message: string } {
  const enabled = (fixedAmounts ?? []).filter((a) => a && a.enabled && Number.isFinite(Number(a.amountBcp)) && Math.floor(Number(a.amountBcp)) > 0);
  if (enabled.length === 0) {
    return { ok: false, status: 403, message: "Withdrawal temporarily unavailable" };
  }
  const match = enabled.find((a) => Math.floor(Number(a.amountBcp)) === Math.floor(amountBcp));
  if (!match) {
    const allowed = enabled.map((a) => Math.floor(Number(a.amountBcp))).sort((a, b) => a - b).join(", ");
    return {
      ok: false,
      status: 400,
      message: `Please select one of the enabled withdrawal amounts: ${allowed} BCP.`,
    };
  }
  return { ok: true };
}

export function computeEligibilityWindowStartMs(periodMode: WithdrawalEligibilityPeriod, nowMs: number): number {
  const dateStr = computeUtcDateKey(nowMs);
  const startOfUtcDayMs = Date.parse(`${dateStr}T00:00:00.000Z`);
  switch (periodMode) {
    case "DAILY":
      return startOfUtcDayMs;
    case "LAST_7_DAYS":
      return startOfUtcDayMs - 6 * 24 * 60 * 60 * 1000;
    case "LAST_30_DAYS":
      return startOfUtcDayMs - 29 * 24 * 60 * 60 * 1000;
    case "LIFETIME":
    default:
      return 0;
  }
}

export function evaluateWithdrawalCriteria(input: {
  rules: WithdrawalEligibilityConfig;
  taskBcpEarnedInPeriod: number;
  bonusEarnedInPeriod: number;
  platformBudgetRemainingBcp: number; // -1 = unlimited
  requestedAmountBcp: number;
}): { eligible: boolean; lockReasons: string[] } {
  const lockReasons: string[] = [];
  if (input.platformBudgetRemainingBcp >= 0 && input.requestedAmountBcp > input.platformBudgetRemainingBcp) {
    lockReasons.push(
      `Daily platform withdrawal budget exceeded. Remaining today: ${input.platformBudgetRemainingBcp} BCP.`
    );
  }
  if (!input.rules.enabled) {
    return { eligible: lockReasons.length === 0, lockReasons };
  }
  const reqTask = Math.max(0, Math.floor(input.rules.requiredTaskBcp));
  if (reqTask > 0 && input.taskBcpEarnedInPeriod < reqTask) {
    lockReasons.push(
      `Earn ${reqTask - input.taskBcpEarnedInPeriod} more BCP from completed tasks in the ${input.rules.periodMode.replace(/_/g, " ")} window (${input.taskBcpEarnedInPeriod}/${reqTask}).`
    );
  }
  const reqBonus = Math.max(0, Math.floor(input.rules.requiredDiamondsEarned));
  if (reqBonus > 0 && input.bonusEarnedInPeriod < reqBonus) {
    lockReasons.push(
      `Earn ${reqBonus - input.bonusEarnedInPeriod} more Diamonds in the ${input.rules.periodMode.replace(/_/g, " ")} window (${input.bonusEarnedInPeriod}/${reqBonus}).`
    );
  }
  return { eligible: lockReasons.length === 0, lockReasons };
}

// --- Admin Role-Based Access Control ---

export type AdminPermissionArea =
  | "DASHBOARD"
  | "USERS"
  | "ADS"
  | "REWARDS"
  | "CONVERSION"
  | "TASKS"
  | "YOUTUBE"
  | "CHAMPIONS"
  | "WITHDRAW_RULES"
  | "WITHDRAW_PAYOUTS"
  | "AUDIT_LOGS"
  | "RBAC";

export function canAdminRolePerform(roleRaw: string, area: AdminPermissionArea): boolean {
  const role = String(roleRaw ?? "").trim().toUpperCase();
  if (role === "SUPER_ADMIN") return true;
  if (role === "MODERATOR") {
    return area === "DASHBOARD" || area === "USERS" || area === "TASKS" || area === "YOUTUBE" || area === "AUDIT_LOGS";
  }
  if (role === "FINANCE_ADMIN") {
    return (
      area === "DASHBOARD" ||
      area === "USERS" ||
      area === "CONVERSION" ||
      area === "CHAMPIONS" ||
      area === "WITHDRAW_RULES" ||
      area === "WITHDRAW_PAYOUTS" ||
      area === "AUDIT_LOGS"
    );
  }
  return false;
}

// --- Production-Readiness Audit Helpers ---

/**
 * Builds a deterministic Champion claim document ID containing the FULL user UID
 * (never truncating userId to 16 chars) while respecting Firestore's 128-char ID limit.
 */
export function buildChampionClaimId(
  championIdRaw: string,
  userIdRaw: string,
  periodKeyRaw: string
): string {
  const periodKey = sanitizeKey(periodKeyRaw, 16) || "once";
  const fullUid = sanitizeKey(userIdRaw, 128);
  const fullChamp = sanitizeKey(championIdRaw, 80);
  const full = `chc_${fullChamp}_${fullUid}_${periodKey}`;
  if (full.length <= 128) return full;
  // Shrink championId prefix first so the full user UID and periodKey are always preserved.
  const reserved = "chc_".length + 1 + fullUid.length + 1 + periodKey.length;
  const maxChampLen = Math.max(1, 128 - reserved);
  const trimmedChamp = fullChamp.slice(0, maxChampLen);
  return `chc_${trimmedChamp}_${fullUid}_${periodKey}`.slice(0, 128);
}

/**
 * Legacy pre-fix Champion claim ID format (truncated UID to 16 chars), checked read-only
 * so users who claimed before the full-UID upgrade cannot double-claim.
 */
export function buildLegacyChampionClaimId(
  championIdRaw: string,
  userIdRaw: string,
  periodKeyRaw: string
): string {
  return sanitizeKey(`chc_${championIdRaw}_${String(userIdRaw ?? "").slice(0, 16)}_${periodKeyRaw}`, 120);
}

export function filterActiveChampionsForUser<T extends { active: boolean }>(champions: T[]): T[] {
  return champions.filter((c) => c.active === true);
}

/**
 * Re-validates both the task submission and its parent task moderationStatus at claim time.
 */
export function evaluateTaskEligibilityForClaim(input: {
  submissionStatus: string;
  parentTaskExists: boolean;
  parentTaskModerationStatus: string;
  parentTaskPaidWithDiamonds: boolean;
}): { ok: true } | { ok: false; status: number; message: string } {
  const subStatus = String(input.submissionStatus ?? "").trim().toUpperCase();
  if (subStatus !== "APPROVED") {
    return { ok: false, status: 409, message: "Only APPROVED tasks can be claimed." };
  }
  if (!input.parentTaskExists) {
    return { ok: false, status: 404, message: "Parent task is no longer available for reward claims." };
  }
  const modStatus = String(input.parentTaskModerationStatus ?? "").trim().toUpperCase();
  if (input.parentTaskPaidWithDiamonds) {
    if (modStatus !== "APPROVED") {
      return {
        ok: false,
        status: 409,
        message: "Parent task is not APPROVED for reward claims. Contact Admin if this appears incorrect.",
      };
    }
  } else if (modStatus && modStatus !== "APPROVED") {
    return {
      ok: false,
      status: 409,
      message: `Parent task is currently ${modStatus} and cannot be claimed right now.`,
    };
  }
  return { ok: true };
}

/**
 * Counts a TASK_REWARD transaction toward withdrawal & Champion eligibility only if it is
 * genuinely COMPLETED, withdrawable-eligible, BCP bucket (never GAME_POINTS), and verified.
 */
export function isEligibleVerifiedTaskRewardTx(input: {
  status: string;
  withdrawableEligible: boolean;
  currencyBucket?: string;
  ssvVerified?: boolean;
  verificationMode?: string;
}): boolean {
  if (String(input.status ?? "").trim().toUpperCase() !== "COMPLETED") return false;
  if (!input.withdrawableEligible) return false;
  if (String(input.currencyBucket ?? "BCP").trim().toUpperCase() !== "BCP") return false;
  const mode = String(input.verificationMode ?? "").trim().toUpperCase();
  // Reject explicit unverified client-callback task rewards while accepting SSV and legacy server-approved records.
  if (mode === "CLIENT_CALLBACK" && input.ssvVerified !== true) return false;
  return true;
}

// --- Auto-Credit Submission Review, Withdrawal Eligibility & Leaderboards ---

export function evaluateAdminSubmissionReviewTransition(input: {
  currentStatus: string;
  approve: boolean;
}):
  | { ok: true; alreadyCredited: boolean; legacyReconciliation: boolean; nextStatus: "CLAIMED" | "REJECTED" }
  | { ok: false; status: number; message: string } {
  const status = String(input.currentStatus ?? "").trim().toUpperCase();
  if (!input.approve) {
    if (status === "CLAIMED") {
      return { ok: false, status: 409, message: "Submission is already credited and cannot be rejected." };
    }
    if (status === "REJECTED") {
      return { ok: false, status: 409, message: "Submission is already rejected." };
    }
    return { ok: true, alreadyCredited: false, legacyReconciliation: false, nextStatus: "REJECTED" };
  }
  if (status === "CLAIMED") {
    return { ok: true, alreadyCredited: true, legacyReconciliation: false, nextStatus: "CLAIMED" };
  }
  if (status === "PENDING") {
    return { ok: true, alreadyCredited: false, legacyReconciliation: false, nextStatus: "CLAIMED" };
  }
  if (status === "APPROVED") {
    // Reconcile/retry legacy APPROVED submissions that were not yet credited.
    return { ok: true, alreadyCredited: false, legacyReconciliation: true, nextStatus: "CLAIMED" };
  }
  return { ok: false, status: 409, message: `Submission in status "${status || "UNKNOWN"}" cannot be approved.` };
}

/**
 * Excludes Referral BCP and Fixed BCP earning sources from withdrawal eligibility
 * and Today High Earning BCP leaderboard (does NOT affect fixed withdrawal amount boxes).
 */
export function isExcludedFromWithdrawalEligibilitySource(sourceRaw: string): boolean {
  const src = String(sourceRaw ?? "").trim().toUpperCase();
  if (!src) return false;
  if (src.startsWith("REFERRAL")) return true;
  if (
    src.startsWith("FIXED_") ||
    src === "FIXED" ||
    src === "FIXED_BCP" ||
    src === "FIXED_REWARD" ||
    src === "FIXED_BONUS"
  ) {
    return true;
  }
  return false;
}

export const DEFAULT_QUIZ_REWARD_BCP = 10;

export interface ResolvedQuizRewardRule {
  ok: boolean;
  status: number;
  message: string;
  enabled: boolean;
  rewardBcp: number;
  rewardedAdEnabled: boolean;
  dailyLimit: number;
}

/**
 * Strictly parses the Admin-configured quiz entry from `app_settings/mini_games` payloadJson.
 * - Matches `gameKey` case-insensitively (`quiz`).
 * - Falls back to DEFAULT_QUIZ_REWARD_BCP only when no config or field is omitted/null.
 * - Rejects malformed JSON, non-numeric rewardBcp, disabled quiz, or explicit rewardBcp <= 0
 *   so the backend never silently returns `{ success: true, rewardBcp: 0 }`.
 */
export function resolveQuizRewardRule(rawMiniPayloadJson: string): ResolvedQuizRewardRule {
  let enabled = true;
  let rewardBcp = DEFAULT_QUIZ_REWARD_BCP;
  let rewardedAdEnabled = true;
  let dailyLimit = 0;

  const trimmed = String(rawMiniPayloadJson ?? "").trim();
  if (trimmed) {
    let parsed: {
      games?: Array<{
        gameKey?: string;
        enabled?: boolean;
        rewardBcp?: unknown;
        reward_bcp?: unknown;
        rewardedAdEnabled?: boolean;
        dailyRewardLimit?: unknown;
        dailyLimit?: unknown;
      }>;
    };
    try {
      parsed = JSON.parse(trimmed) as typeof parsed;
    } catch {
      return {
        ok: false,
        status: 500,
        message: "Quiz reward configuration is invalid. Please contact Admin.",
        enabled: false,
        rewardBcp: 0,
        rewardedAdEnabled: true,
        dailyLimit: 0,
      };
    }

    const quizRule = (parsed.games ?? []).find(
      (g) => String(g?.gameKey ?? "").trim().toLowerCase() === "quiz"
    );
    if (quizRule) {
      enabled = quizRule.enabled !== false;
      rewardedAdEnabled = quizRule.rewardedAdEnabled !== false;

      const rawReward =
        quizRule.rewardBcp !== undefined && quizRule.rewardBcp !== null
          ? quizRule.rewardBcp
          : quizRule.reward_bcp;
      if (rawReward !== undefined && rawReward !== null) {
        if (typeof rawReward === "string" && rawReward.trim() === "") {
          return {
            ok: false,
            status: 500,
            message: "Quiz reward amount is missing or invalid in Admin settings.",
            enabled,
            rewardBcp: 0,
            rewardedAdEnabled,
            dailyLimit: 0,
          };
        }
        const numeric = Number(rawReward);
        if (!Number.isFinite(numeric)) {
          return {
            ok: false,
            status: 500,
            message: "Quiz reward amount is invalid in Admin settings.",
            enabled,
            rewardBcp: 0,
            rewardedAdEnabled,
            dailyLimit: 0,
          };
        }
        rewardBcp = Math.min(1000, Math.floor(numeric));
      }

      const rawDaily =
        quizRule.dailyRewardLimit !== undefined && quizRule.dailyRewardLimit !== null
          ? Number(quizRule.dailyRewardLimit)
          : quizRule.dailyLimit !== undefined && quizRule.dailyLimit !== null
          ? Number(quizRule.dailyLimit)
          : 0;
      dailyLimit = Number.isFinite(rawDaily) && rawDaily > 0 ? Math.floor(rawDaily) : 0;
    }
  }

  if (!enabled) {
    return {
      ok: false,
      status: 403,
      message: "Quiz is currently disabled by Admin.",
      enabled: false,
      rewardBcp: 0,
      rewardedAdEnabled,
      dailyLimit,
    };
  }
  if (!Number.isFinite(rewardBcp) || rewardBcp <= 0) {
    return {
      ok: false,
      status: 400,
      message: "Quiz reward is currently set to 0 BCP by Admin. Reward cannot be credited.",
      enabled: true,
      rewardBcp: 0,
      rewardedAdEnabled,
      dailyLimit,
    };
  }

  return {
    ok: true,
    status: 200,
    message: "",
    enabled: true,
    rewardBcp,
    rewardedAdEnabled,
    dailyLimit,
  };
}

/**
 * Explicit allowlist of verified BCP earning sources that count toward
 * withdrawal eligibility requirements and the Today Most Earning ranking.
 * Referral BCP (`REFERRAL*`), Fixed BCP (`FIXED*`), withdrawals, conversions,
 * and unknown/unclassified sources are strictly excluded.
 */
export const ELIGIBLE_WITHDRAWAL_EARNING_SOURCES: ReadonlySet<string> = new Set([
  "SCRATCH_CARD",
  "SPIN_WHEEL",
  "DAILY_CHECKIN",
  "TASK_REWARD",
  "QUIZ_REWARD",
  "ADMOB_REWARD",
  "UNITY_AD_REWARD",
  "META_AD_REWARD",
  "MINI_GAME_REWARD",
  "WINNER_AD_BONUS",
  "LUDO_MATCH",
  "CHAMPION_BONUS",
  "GAME_POINTS_BONUS",
  "CAMPAIGN",
  "ADMIN_ADJUSTMENT",
]);

/**
 * Canonical rule for eligible verified BCP earning credits counted toward
 * withdrawal eligibility requirements and the Today Most Earning ranking.
 * Counts valid COMPLETED BCP credit transactions from ELIGIBLE_WITHDRAWAL_EARNING_SOURCES
 * (including historical transactions whose bucket flag `withdrawableEligible` was false
 * due to non-cashable bucket policies), while strictly excluding REFERRAL*, FIXED*,
 * non-BCP buckets, non-CREDIT/incomplete/reversed transactions, and unverified CLIENT_CALLBACK.
 */
export function isEligibleWithdrawalEarningTx(input: {
  type?: string;
  source?: string;
  status?: string;
  withdrawableEligible?: boolean;
  currencyBucket?: string;
  ssvVerified?: boolean;
  verificationMode?: string;
}): boolean {
  if (input.type !== undefined && String(input.type).trim().toUpperCase() !== "CREDIT") return false;
  if (String(input.status ?? "").trim().toUpperCase() !== "COMPLETED") return false;
  if (String(input.currencyBucket ?? "BCP").trim().toUpperCase() !== "BCP") return false;
  const src = String(input.source ?? "").trim().toUpperCase();
  if (!src) return false;
  if (isExcludedFromWithdrawalEligibilitySource(src)) return false;
  if (!ELIGIBLE_WITHDRAWAL_EARNING_SOURCES.has(src)) return false;
  const mode = String(input.verificationMode ?? "").trim().toUpperCase();
  if (mode === "CLIENT_CALLBACK" && input.ssvVerified !== true) return false;
  return true;
}

export type LeaderboardType = "HIGH_BCP" | "MOST_REFER" | "TODAY_EARNING";

export interface PublicLeaderboardUserProfile {
  userId: string;
  displayName?: string;
  photoUrl?: string;
}

export interface LeaderboardEntry {
  rank: number;
  userId: string;
  displayName: string;
  photoUrl: string;
  score: number;
  metricLabel: string;
}

export function sanitizePublicPhotoUrl(raw: string | undefined | null): string {
  const trimmed = String(raw ?? "").trim();
  if (!trimmed || trimmed.length > 500) return "";
  try {
    const parsed = new URL(trimmed);
    return parsed.protocol === "https:" ? parsed.toString() : "";
  } catch {
    return "";
  }
}

export function sanitizePublicDisplayName(raw: string | undefined | null, fallback = "BCP Player"): string {
  const trimmed = String(raw ?? "").trim().replace(/\s+/g, " ");
  if (!trimmed) return fallback;
  // Never leak raw email addresses or phone numbers in public leaderboards.
  if (trimmed.includes("@")) {
    const local = trimmed.split("@")[0]?.trim() ?? "";
    const safeLocal = local.slice(0, 12).replace(/[^a-zA-Z0-9._-]/g, "");
    return safeLocal ? `${safeLocal}***` : fallback;
  }
  if (/^\+?\d[\d\s\-()]{6,}$/.test(trimmed)) {
    return fallback;
  }
  return trimmed.slice(0, 48);
}

export function paginateLeaderboardEntries(
  sorted: Array<{ userId: string; displayName: string; photoUrl: string; score: number; metricLabel: string }>,
  pageRaw: number,
  limitRaw: number,
  currentUserId: string
): {
  entries: LeaderboardEntry[];
  currentUserEntry: LeaderboardEntry | null;
  totalCount: number;
  page: number;
  limit: number;
  hasMore: boolean;
} {
  const page = Number.isFinite(pageRaw) ? Math.max(1, Math.floor(pageRaw)) : 1;
  const limit = Number.isFinite(limitRaw) ? Math.max(1, Math.min(50, Math.floor(limitRaw))) : 20;
  const ranked: LeaderboardEntry[] = sorted.map((item, idx) => ({
    rank: idx + 1,
    userId: item.userId,
    displayName: item.displayName,
    photoUrl: item.photoUrl,
    score: item.score,
    metricLabel: item.metricLabel,
  }));
  const start = (page - 1) * limit;
  const entries = ranked.slice(start, start + limit);
  const currentUserEntry = ranked.find((e) => e.userId === currentUserId) ?? null;
  return {
    entries,
    currentUserEntry,
    totalCount: ranked.length,
    page,
    limit,
    hasMore: start + limit < ranked.length,
  };
}

export function buildHighBcpLeaderboard(
  wallets: Array<{ userId: string; totalBalance: number }>,
  profiles: Map<string, PublicLeaderboardUserProfile>
): Array<{ userId: string; displayName: string; photoUrl: string; score: number; metricLabel: string }> {
  const sorted = wallets
    .map((w) => ({
      userId: String(w.userId ?? "").trim(),
      score: Math.max(0, Math.floor(Number(w.totalBalance ?? 0))),
    }))
    .filter((w) => w.userId && w.score > 0)
    .sort((a, b) => (b.score !== a.score ? b.score - a.score : a.userId.localeCompare(b.userId)));

  return sorted.map((w) => {
    const p = profiles.get(w.userId);
    return {
      userId: w.userId,
      displayName: sanitizePublicDisplayName(p?.displayName),
      photoUrl: sanitizePublicPhotoUrl(p?.photoUrl),
      score: w.score,
      metricLabel: `${w.score} BCP`,
    };
  });
}

export function buildMostReferLeaderboard(
  referrals: Array<{ referrerUserId: string; referredUserId: string; status: string }>,
  profiles: Map<string, PublicLeaderboardUserProfile>
): Array<{ userId: string; displayName: string; photoUrl: string; score: number; metricLabel: string }> {
  const counts = new Map<string, number>();
  for (const r of referrals) {
    const referrer = String(r.referrerUserId ?? "").trim();
    const referred = String(r.referredUserId ?? "").trim();
    const status = String(r.status ?? "").trim().toUpperCase();
    if (!referrer || !referred || referrer === referred) continue;
    if (status !== "CREDITED") continue;
    counts.set(referrer, (counts.get(referrer) ?? 0) + 1);
  }
  const sorted = Array.from(counts.entries())
    .map(([userId, score]) => ({ userId, score }))
    .filter((x) => x.score > 0)
    .sort((a, b) => (b.score !== a.score ? b.score - a.score : a.userId.localeCompare(b.userId)));

  return sorted.map((x) => {
    const p = profiles.get(x.userId);
    return {
      userId: x.userId,
      displayName: sanitizePublicDisplayName(p?.displayName),
      photoUrl: sanitizePublicPhotoUrl(p?.photoUrl),
      score: x.score,
      metricLabel: `${x.score} Referrals`,
    };
  });
}

export function buildTodayEarningLeaderboard(
  txs: Array<{
    userId: string;
    type?: string;
    source?: string;
    status?: string;
    withdrawableEligible?: boolean;
    currencyBucket?: string;
    ssvVerified?: boolean;
    verificationMode?: string;
    amount: number;
    createdAtMs: number;
  }>,
  startOfUtcDayMs: number,
  nowMs: number,
  profiles: Map<string, PublicLeaderboardUserProfile>
): Array<{ userId: string; displayName: string; photoUrl: string; score: number; metricLabel: string }> {
  const sums = new Map<string, number>();
  for (const tx of txs) {
    const uid = String(tx.userId ?? "").trim();
    if (!uid) continue;
    if (!tx.createdAtMs || tx.createdAtMs < startOfUtcDayMs || tx.createdAtMs > nowMs + 60_000) continue;
    if (!isEligibleWithdrawalEarningTx(tx)) continue;
    const amt = Math.max(0, Math.floor(Number(tx.amount ?? 0)));
    if (amt <= 0) continue;
    sums.set(uid, (sums.get(uid) ?? 0) + amt);
  }
  const sorted = Array.from(sums.entries())
    .map(([userId, score]) => ({ userId, score }))
    .filter((x) => x.score > 0)
    .sort((a, b) => (b.score !== a.score ? b.score - a.score : a.userId.localeCompare(b.userId)));

  return sorted.map((x) => {
    const p = profiles.get(x.userId);
    return {
      userId: x.userId,
      displayName: sanitizePublicDisplayName(p?.displayName),
      photoUrl: sanitizePublicPhotoUrl(p?.photoUrl),
      score: x.score,
      metricLabel: `${x.score} BCP`,
    };
  });
}

export interface EligibleEarningTxRecord {
  id?: string;
  idempotencyKey?: string;
  referenceId?: string;
  userId?: string;
  type?: string;
  source?: string;
  status?: string;
  withdrawableEligible?: boolean;
  currencyBucket?: string;
  ssvVerified?: boolean;
  verificationMode?: string;
  amount: number;
  createdAtMs: number;
}

/**
 * Aggregates genuinely credited, deduplicated, non-reversed eligible BCP earnings
 * for a single user or window. Reversals referencing an earlier transaction
 * (`type === "REVERSAL"` or `status === "REVERSED"`) exclude that transaction so
 * reversed or duplicate records can never inflate withdrawal eligibility or Admin rankings.
 */
export function aggregateEligibleBcpEarnings(
  txs: EligibleEarningTxRecord[],
  windowStartMs = 0
): { totalBcp: number; txCount: number } {
  const reversedRefs = new Set<string>();
  for (const tx of txs) {
    const type = String(tx.type ?? "").trim().toUpperCase();
    const status = String(tx.status ?? "").trim().toUpperCase();
    if (type === "REVERSAL" || status === "REVERSED") {
      const refId = String(tx.referenceId ?? "").trim();
      const idem = String(tx.idempotencyKey ?? "").trim();
      const id = String(tx.id ?? "").trim();
      if (refId) reversedRefs.add(refId);
      if (idem) reversedRefs.add(idem);
      if (id && status === "REVERSED") reversedRefs.add(id);
    }
  }

  const seenKeys = new Set<string>();
  let totalBcp = 0;
  let txCount = 0;

  for (const tx of txs) {
    if (!isEligibleWithdrawalEarningTx(tx)) continue;
    const id = String(tx.id ?? "").trim();
    const idem = String(tx.idempotencyKey ?? "").trim();
    const refId = String(tx.referenceId ?? "").trim();
    if (
      (id && reversedRefs.has(id)) ||
      (idem && reversedRefs.has(idem)) ||
      (refId && reversedRefs.has(refId))
    ) {
      continue;
    }
    const dedupKey = idem ? `idem:${idem}` : id ? `id:${id}` : "";
    if (dedupKey) {
      if (seenKeys.has(dedupKey)) continue;
      seenKeys.add(dedupKey);
    }
    if (windowStartMs > 0 && (!tx.createdAtMs || tx.createdAtMs < windowStartMs)) continue;
    const amt = Math.max(0, Math.floor(Number(tx.amount ?? 0)));
    if (amt <= 0) continue;
    totalBcp += amt;
    txCount += 1;
  }

  return { totalBcp, txCount };
}

export interface AdminUserProfileRecord {
  userId: string;
  displayName?: string;
  email?: string;
  accountStatus?: string;
  walletBalance?: number;
}

export interface AdminUserEarningEntry {
  userId: string;
  displayName: string;
  email: string;
  accountStatus: string;
  eligibleBcpEarned: number;
  txCount: number;
  walletBalance: number;
}

/**
 * Computes Admin-only user ranking sorted strictly by total eligible BCP earnings
 * (descending) aggregated from genuine COMPLETED CREDIT BCP transactions — never by
 * wallet balance alone. Deduplicates duplicate transaction records and removes reversed ones.
 */
export function buildAdminUserEarningsList(
  users: AdminUserProfileRecord[],
  txs: EligibleEarningTxRecord[],
  opts: { search?: string; page?: number; limit?: number } = {}
): {
  entries: AdminUserEarningEntry[];
  totalCount: number;
  page: number;
  limit: number;
  hasMore: boolean;
} {
  const byUser = new Map<string, EligibleEarningTxRecord[]>();
  for (const tx of txs) {
    const uid = String(tx.userId ?? "").trim();
    if (!uid) continue;
    let bucket = byUser.get(uid);
    if (!bucket) {
      bucket = [];
      byUser.set(uid, bucket);
    }
    bucket.push(tx);
  }

  const query = String(opts.search ?? "").trim().toLowerCase();
  const rows: AdminUserEarningEntry[] = [];
  for (const u of users) {
    const uid = String(u.userId ?? "").trim();
    if (!uid) continue;
    const displayName = String(u.displayName ?? "").trim() || "Unnamed";
    const email = String(u.email ?? "").trim();
    if (query) {
      const matched =
        displayName.toLowerCase().includes(query) ||
        email.toLowerCase().includes(query) ||
        uid.toLowerCase().includes(query);
      if (!matched) continue;
    }
    const agg = aggregateEligibleBcpEarnings(byUser.get(uid) ?? []);
    rows.push({
      userId: uid,
      displayName,
      email,
      accountStatus: String(u.accountStatus ?? "ACTIVE").trim().toUpperCase() || "ACTIVE",
      eligibleBcpEarned: agg.totalBcp,
      txCount: agg.txCount,
      walletBalance: Math.max(0, Math.floor(Number(u.walletBalance ?? 0))),
    });
  }

  rows.sort((a, b) => {
    if (b.eligibleBcpEarned !== a.eligibleBcpEarned) return b.eligibleBcpEarned - a.eligibleBcpEarned;
    if (b.txCount !== a.txCount) return b.txCount - a.txCount;
    return a.userId.localeCompare(b.userId);
  });

  const safeLimit = Math.max(1, Math.min(100, Math.floor(Number(opts.limit ?? 20)) || 20));
  const safePage = Math.max(1, Math.floor(Number(opts.page ?? 1)) || 1);
  const start = (safePage - 1) * safeLimit;
  const entries = rows.slice(start, start + safeLimit);
  return {
    entries,
    totalCount: rows.length,
    page: safePage,
    limit: safeLimit,
    hasMore: start + safeLimit < rows.length,
  };
}

// --- Server-Authoritative YouTube Watch Session (NO AD) ---

export const YOUTUBE_WATCH_HEARTBEAT_MAX_MS = 15_000;
export const YOUTUBE_WATCH_SESSION_TTL_MS = 30 * 60 * 1000;

export interface YouTubeWatchSessionState {
  status: string;
  startedAtMs: number;
  lastHeartbeatAtMs: number;
  lastPlaying: boolean;
  accumulatedPlayedMs: number;
  requiredSeconds: number;
  expiresAtMs: number;
  lastPlayerTimeSeconds?: number;
}

export interface YouTubeWatchAdvanceResult {
  ok: boolean;
  status: number;
  message: string;
  nextAccumulatedPlayedMs: number;
  nextLastPlaying: boolean;
  nextLastHeartbeatAtMs: number;
  deltaCreditedMs: number;
  remainingSeconds: number;
  readyToComplete: boolean;
}

/**
 * Advances active playback time strictly using server wall-clock elapsed time since the
 * previous heartbeat — ONLY when the previous heartbeat confirmed active playback
 * (`lastPlaying === true`) and the session is still ACTIVE & unexpired.
 * Each heartbeat delta is clamped to YOUTUBE_WATCH_HEARTBEAT_MAX_MS so clients cannot
 * skip ahead, fake timers, or credit backgrounded/paused/buffering intervals.
 */
export function advanceYouTubeWatchSession(
  session: YouTubeWatchSessionState,
  input: { isPlaying: boolean; nowMs: number; playerTimeSeconds?: number }
): YouTubeWatchAdvanceResult {
  const statusUpper = String(session.status ?? "").trim().toUpperCase();
  const requiredMs = Math.max(15, Math.floor(Number(session.requiredSeconds ?? 60))) * 1000;
  if (statusUpper !== "ACTIVE") {
    return {
      ok: false,
      status: statusUpper === "REWARDED" ? 409 : 400,
      message:
        statusUpper === "REWARDED"
          ? "This watch session has already been rewarded."
          : "This watch session is no longer active.",
      nextAccumulatedPlayedMs: Math.max(0, Math.floor(session.accumulatedPlayedMs)),
      nextLastPlaying: false,
      nextLastHeartbeatAtMs: input.nowMs,
      deltaCreditedMs: 0,
      remainingSeconds: Math.max(0, Math.ceil((requiredMs - session.accumulatedPlayedMs) / 1000)),
      readyToComplete: statusUpper === "REWARDED",
    };
  }
  if (!session.expiresAtMs || input.nowMs > session.expiresAtMs) {
    return {
      ok: false,
      status: 410,
      message: "Watch session expired. Please reopen the task to start again.",
      nextAccumulatedPlayedMs: Math.max(0, Math.floor(session.accumulatedPlayedMs)),
      nextLastPlaying: false,
      nextLastHeartbeatAtMs: input.nowMs,
      deltaCreditedMs: 0,
      remainingSeconds: Math.max(0, Math.ceil((requiredMs - session.accumulatedPlayedMs) / 1000)),
      readyToComplete: false,
    };
  }

  const prevAccum = Math.max(0, Math.floor(Number(session.accumulatedPlayedMs ?? 0)));
  const elapsedServerMs = Math.max(0, Math.floor(input.nowMs - Number(session.lastHeartbeatAtMs ?? input.nowMs)));
  let deltaCreditedMs = 0;

  if (session.lastPlaying && elapsedServerMs > 0) {
    deltaCreditedMs = Math.min(elapsedServerMs, YOUTUBE_WATCH_HEARTBEAT_MAX_MS);
    if (
      typeof input.playerTimeSeconds === "number" &&
      Number.isFinite(input.playerTimeSeconds) &&
      typeof session.lastPlayerTimeSeconds === "number" &&
      Number.isFinite(session.lastPlayerTimeSeconds)
    ) {
      const playerDeltaSec = input.playerTimeSeconds - session.lastPlayerTimeSeconds;
      if (playerDeltaSec < -0.5) {
        deltaCreditedMs = Math.min(deltaCreditedMs, 1000);
      }
    }
  }

  const nextAccum = Math.min(requiredMs, prevAccum + deltaCreditedMs);
  const remainingMs = Math.max(0, requiredMs - nextAccum);
  return {
    ok: true,
    status: 200,
    message: "",
    nextAccumulatedPlayedMs: nextAccum,
    nextLastPlaying: Boolean(input.isPlaying),
    nextLastHeartbeatAtMs: input.nowMs,
    deltaCreditedMs,
    remainingSeconds: Math.ceil(remainingMs / 1000),
    readyToComplete: nextAccum >= requiredMs,
  };
}

export function evaluateYouTubeWatchCompletion(
  session: YouTubeWatchSessionState,
  nowMs: number
): { ok: boolean; status: number; message: string; remainingSeconds: number } {
  const statusUpper = String(session.status ?? "").trim().toUpperCase();
  const requiredMs = Math.max(15, Math.floor(Number(session.requiredSeconds ?? 60))) * 1000;
  if (statusUpper === "REWARDED") {
    return { ok: false, status: 409, message: "Reward already credited for this watch session.", remainingSeconds: 0 };
  }
  if (statusUpper !== "ACTIVE") {
    return { ok: false, status: 400, message: "Watch session is no longer active.", remainingSeconds: Math.ceil(requiredMs / 1000) };
  }
  if (!session.expiresAtMs || nowMs > session.expiresAtMs) {
    return { ok: false, status: 410, message: "Watch session expired. Please reopen the task to restart.", remainingSeconds: Math.ceil(requiredMs / 1000) };
  }

  const accum = Math.max(0, Math.floor(Number(session.accumulatedPlayedMs ?? 0)));
  const trailingMs = session.lastPlaying
    ? Math.min(Math.max(0, Math.floor(nowMs - Number(session.lastHeartbeatAtMs ?? nowMs))), YOUTUBE_WATCH_HEARTBEAT_MAX_MS)
    : 0;
  const effectivePlayedMs = accum + trailingMs;
  const wallElapsedMs = Math.max(0, Math.floor(nowMs - Number(session.startedAtMs ?? nowMs)));

  if (wallElapsedMs < requiredMs - 1000 || effectivePlayedMs < requiredMs - 1000) {
    const remainingMs = Math.max(requiredMs - effectivePlayedMs, requiredMs - wallElapsedMs, 1000);
    return {
      ok: false,
      status: 400,
      message: `Please actively watch the video for ${Math.ceil(remainingMs / 1000)} more second(s).`,
      remainingSeconds: Math.ceil(remainingMs / 1000),
    };
  }
  return { ok: true, status: 200, message: "", remainingSeconds: 0 };
}



