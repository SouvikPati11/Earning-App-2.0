/**
 * BCP Arena Trusted Server-Side Worker (Cloudflare Workers Free Tier)
 *
 * - Verifies Firebase Auth ID Tokens (RS256 against Google public JWKs).
 * - Signs short-lived Google OAuth2 Service Account assertions via WebCrypto for Firestore REST & FCM v1.
 * - Executes atomic commits for Check-in, Scratch, Spin (exact weighted index), Watch Ad (AdMob + Unity),
 *   Tiered Ad Cooldowns (server clock enforced), Multi-level Referrals, Ludo Winner Ad Bonus, and Withdrawals.
 * - Enforces AdMob / Unity / Winner Ad Bonus / Ludo non-withdrawable compliance (withdrawableEligible = false ALWAYS).
 */

export interface Env {
  FIREBASE_PROJECT_ID: string;
  FIRESTORE_DATABASE_ID: string;
  BOOTSTRAP_ADMIN_EMAIL: string;
  GOOGLE_CLIENT_EMAIL: string;
  GOOGLE_PRIVATE_KEY: string;
}

interface VerifiedFirebaseUser {
  uid: string;
  email: string;
  emailVerified: boolean;
}

interface JwkKey {
  kid: string;
  kty: string;
  alg: string;
  n: string;
  e: string;
}

interface AppConfig {
  maintenanceMode?: boolean;
  checkinEnabled?: boolean;
  scratchEnabled?: boolean;
  spinEnabled?: boolean;
  adsEnabled?: boolean;
}

interface CooldownTier {
  id?: string;
  startAdNumber: number;
  endAdNumber: number;
  rewardBcp?: number;
  cooldownSeconds: number;
  enabled?: boolean;
}

interface AdCooldownConfig {
  scratchCooldownEnabled?: boolean;
  scratchTiers?: CooldownTier[];
  spinCooldownEnabled?: boolean;
  spinTiers?: CooldownTier[];
  watchAdCooldownEnabled?: boolean;
  watchAdTiers?: CooldownTier[];
}

const JWK_ENDPOINT =
  "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders() });
    }

    const url = new URL(request.url);
    if (request.method === "GET" && url.pathname === "/health") {
      return jsonResponse({ status: "ok", service: "bcp-arena-worker", serverTimeMillis: Date.now() });
    }

    if (request.method === "GET" && url.pathname === "/api/time") {
      const now = Date.now();
      return jsonResponse({ serverTimeMillis: now, dateKey: new Date(now).toISOString().slice(0, 10) });
    }

    if (request.method === "GET" && url.pathname === "/api/admob/ssv") {
      return await handleAdMobSsvCallback(url, env);
    }

    try {
      const user = await verifyFirebaseBearerToken(request, env.FIREBASE_PROJECT_ID);
      const accessToken = await getGoogleAccessToken(env);

      switch (`${request.method} ${url.pathname}`) {
        case "POST /api/rewards/checkin":
          return await handleDailyCheckin(request, env, accessToken, user);
        case "POST /api/rewards/scratch":
          return await handleScratchCard(request, env, accessToken, user);
        case "POST /api/rewards/spin":
          return await handleSpinWheel(request, env, accessToken, user);
        case "POST /api/rewards/admob":
          return await handleAdMobReward(request, env, accessToken, user);
        case "POST /api/rewards/winner-ad-bonus":
          return await handleWinnerAdBonus(request, env, accessToken, user);
        case "POST /api/referrals/claim":
          return await handleMultiLevelReferralClaim(request, env, accessToken, user);
        case "POST /api/withdrawals/request":
          return await handleWithdrawalRequest(request, env, accessToken, user);
        case "POST /api/admin/notify":
          return await handleAdminNotify(request, env, accessToken, user);
        default:
          return jsonResponse({ success: false, message: "Route not found" }, 404);
      }
    } catch (err) {
      const message = err instanceof Error ? err.message : "Unauthorized or internal error";
      const status = message.toLowerCase().includes("token") || message.toLowerCase().includes("admin") ? 403 : 400;
      return jsonResponse({ success: false, message }, status);
    }
  },
};

function corsHeaders(): Record<string, string> {
  return {
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Authorization",
  };
}

function jsonResponse(payload: unknown, status = 200): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { "Content-Type": "application/json", ...corsHeaders() },
  });
}

function sanitizeKey(raw: string): string {
  return raw.replace(/[^a-zA-Z0-9_-]/g, "_").slice(0, 100);
}

function base64UrlDecode(input: string): Uint8Array {
  const padded = input.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (input.length % 4)) % 4);
  const bin = atob(padded);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
  return bytes;
}

function base64UrlEncode(bytes: Uint8Array): string {
  let bin = "";
  for (const b of bytes) bin += String.fromCharCode(b);
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

async function verifyFirebaseBearerToken(request: Request, projectId: string): Promise<VerifiedFirebaseUser> {
  const authHeader = request.headers.get("Authorization") ?? "";
  if (!authHeader.startsWith("Bearer ")) {
    throw new Error("Missing Bearer ID token");
  }
  const jwt = authHeader.slice("Bearer ".length).trim();
  const parts = jwt.split(".");
  if (parts.length !== 3) throw new Error("Malformed Firebase ID token");

  const header = JSON.parse(new TextDecoder().decode(base64UrlDecode(parts[0]))) as { kid?: string; alg?: string };
  const payload = JSON.parse(new TextDecoder().decode(base64UrlDecode(parts[1]))) as Record<string, unknown>;

  if (header.alg !== "RS256" || !header.kid) throw new Error("Unsupported token algorithm");
  const nowSec = Math.floor(Date.now() / 1000);
  if (Number(payload.exp ?? 0) <= nowSec) throw new Error("Expired Firebase ID token");
  if (payload.aud !== projectId || payload.iss !== `https://securetoken.google.com/${projectId}`) {
    throw new Error("Invalid Firebase token audience or issuer");
  }
  const uid = String(payload.sub ?? "");
  if (!uid) throw new Error("Invalid token subject");

  const jwkRes = await fetch(JWK_ENDPOINT, { cf: { cacheTtl: 3600, cacheEverything: true } });
  const jwkBody = (await jwkRes.json()) as { keys: JwkKey[] };
  const matchingKey = jwkBody.keys.find((k) => k.kid === header.kid);
  if (!matchingKey) throw new Error("Signing JWK not found");

  const cryptoKey = await crypto.subtle.importKey(
    "jwk",
    matchingKey,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["verify"]
  );
  const sigValid = await crypto.subtle.verify(
    "RSASSA-PKCS1-v1_5",
    cryptoKey,
    base64UrlDecode(parts[2]),
    new TextEncoder().encode(`${parts[0]}.${parts[1]}`)
  );
  if (!sigValid) throw new Error("Firebase token signature verification failed");

  return {
    uid,
    email: String(payload.email ?? ""),
    emailVerified: Boolean(payload.email_verified),
  };
}

async function getGoogleAccessToken(env: Env): Promise<string> {
  if (!env.GOOGLE_CLIENT_EMAIL || !env.GOOGLE_PRIVATE_KEY) {
    throw new Error("Worker service account secrets are not configured");
  }
  const now = Math.floor(Date.now() / 1000);
  const header = base64UrlEncode(new TextEncoder().encode(JSON.stringify({ alg: "RS256", typ: "JWT" })));
  const claim = base64UrlEncode(
    new TextEncoder().encode(
      JSON.stringify({
        iss: env.GOOGLE_CLIENT_EMAIL,
        scope: "https://www.googleapis.com/auth/datastore https://www.googleapis.com/auth/firebase.messaging",
        aud: "https://oauth2.googleapis.com/token",
        iat: now,
        exp: now + 3600,
      })
    )
  );

  const pem = env.GOOGLE_PRIVATE_KEY
    .replace(/\\n/g, "\n")
    .replace("-----BEGIN PRIVATE KEY-----", "")
    .replace("-----END PRIVATE KEY-----", "")
    .replace(/\s+/g, "");
  const derBytes = Uint8Array.from(atob(pem), (c) => c.charCodeAt(0));
  const privateKey = await crypto.subtle.importKey(
    "pkcs8",
    derBytes,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );

  const signature = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    privateKey,
    new TextEncoder().encode(`${header}.${claim}`)
  );
  const assertion = `${header}.${claim}.${base64UrlEncode(new Uint8Array(signature))}`;

  const tokenRes = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: `grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer&assertion=${assertion}`,
  });
  const tokenJson = (await tokenRes.json()) as { access_token?: string; error_description?: string };
  if (!tokenJson.access_token) {
    throw new Error(tokenJson.error_description ?? "Failed to acquire Google OAuth access token");
  }
  return tokenJson.access_token;
}

function docPrefix(env: Env): string {
  return `projects/${env.FIREBASE_PROJECT_ID}/databases/${env.FIRESTORE_DATABASE_ID}/documents`;
}

function firestoreDocUrl(env: Env, docPath: string): string {
  return `https://firestore.googleapis.com/v1/${docPrefix(env)}/${docPath}`;
}

async function getFirestoreDoc(env: Env, accessToken: string, docPath: string): Promise<Record<string, unknown> | null> {
  const res = await fetch(firestoreDocUrl(env, docPath), {
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`Firestore read failed (${res.status})`);
  return (await res.json()) as Record<string, unknown>;
}

async function listSubcollectionDocsForDate(
  env: Env,
  accessToken: string,
  userId: string,
  subcollection: string,
  dateKey: string
): Promise<Record<string, unknown>[]> {
  const parent = `${docPrefix(env)}/users/${userId}`;
  const res = await fetch(`https://firestore.googleapis.com/v1/${parent}:runQuery`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      structuredQuery: {
        from: [{ collectionId: subcollection }],
        where: {
          fieldFilter: {
            field: { fieldPath: "dateKey" },
            op: "EQUAL",
            value: { stringValue: dateKey },
          },
        },
      },
    }),
  });
  if (!res.ok) return [];
  const rows = (await res.json()) as Array<{ document?: Record<string, unknown> }>;
  return rows.map((r) => r.document).filter((d): d is Record<string, unknown> => Boolean(d));
}

function readIntField(doc: Record<string, unknown> | null, name: string, fallback = 0): number {
  const fields = (doc?.fields as Record<string, Record<string, string>> | undefined) ?? {};
  const raw = fields[name]?.integerValue;
  return raw !== undefined ? Number(raw) : fallback;
}

function readBoolField(doc: Record<string, unknown> | null, name: string, fallback = false): boolean {
  const fields = (doc?.fields as Record<string, Record<string, boolean>> | undefined) ?? {};
  const raw = fields[name]?.booleanValue;
  return raw !== undefined ? Boolean(raw) : fallback;
}

function readStringField(doc: Record<string, unknown> | null, name: string, fallback = ""): string {
  const fields = (doc?.fields as Record<string, Record<string, string>> | undefined) ?? {};
  return fields[name]?.stringValue ?? fallback;
}

function readStringArrayField(doc: Record<string, unknown> | null, name: string): string[] {
  const fields = (doc?.fields as Record<string, { arrayValue?: { values?: Array<{ stringValue?: string }> } }> | undefined) ?? {};
  const vals = fields[name]?.arrayValue?.values ?? [];
  return vals.map((v) => v.stringValue ?? "").filter(Boolean);
}

async function readAppConfig(env: Env, accessToken: string): Promise<AppConfig> {
  const doc = await getFirestoreDoc(env, accessToken, "app_settings/app_config");
  const raw = readStringField(doc, "payloadJson", "");
  if (!raw) return {};
  try {
    return JSON.parse(raw) as AppConfig;
  } catch {
    return {};
  }
}

async function readAdCooldownConfig(env: Env, accessToken: string): Promise<AdCooldownConfig> {
  const doc = await getFirestoreDoc(env, accessToken, "app_settings/ad_cooldowns");
  const raw = readStringField(doc, "payloadJson", "");
  if (!raw) return {};
  try {
    return JSON.parse(raw) as AdCooldownConfig;
  } catch {
    return {};
  }
}

function resolveCooldownSeconds(adNumber: number, featureEnabled: boolean, tiers: CooldownTier[]): number {
  if (!featureEnabled || adNumber <= 0) return 0;
  const enabled = (tiers ?? []).filter((t) => t.enabled !== false).sort((a, b) => a.startAdNumber - b.startAdNumber);
  if (enabled.length === 0) return 0;
  const exact = enabled.find((t) => adNumber >= t.startAdNumber && (t.endAdNumber <= 0 || adNumber <= t.endAdNumber));
  if (exact) return Math.max(0, exact.cooldownSeconds);
  const fallback = [...enabled].reverse().find((t) => adNumber >= t.startAdNumber);
  return fallback ? Math.max(0, fallback.cooldownSeconds) : 0;
}

function resolveTierRewardBcp(adNumber: number, tiers: CooldownTier[], fallbackReward: number): number {
  if (adNumber <= 0) return fallbackReward;
  const enabled = (tiers ?? []).filter((t) => t.enabled !== false).sort((a, b) => a.startAdNumber - b.startAdNumber);
  if (enabled.length === 0) return fallbackReward;
  const exact =
    enabled.find((t) => adNumber >= t.startAdNumber && (t.endAdNumber <= 0 || adNumber <= t.endAdNumber)) ??
    [...enabled].reverse().find((t) => adNumber >= t.startAdNumber);
  const candidate = Number(exact?.rewardBcp ?? 0);
  return candidate > 0 ? Math.min(1000, candidate) : fallbackReward;
}

function isNonWithdrawableSource(source: string): boolean {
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

async function commitAtomicCredit(
  env: Env,
  accessToken: string,
  userId: string,
  amountBcp: number,
  withdrawableEligible: boolean,
  source: string,
  description: string,
  idempotencyKey: string,
  extraWrites: Array<Record<string, unknown>> = [],
  sessionWrite?: { path: string; fields: Record<string, unknown> }
): Promise<number> {
  const safeKey = sanitizeKey(idempotencyKey);
  const txId = `tx_${safeKey}`;
  const effectiveWithdrawable = isNonWithdrawableSource(source) ? false : withdrawableEligible;

  const existingTx = await getFirestoreDoc(env, accessToken, `transactions/${txId}`);
  if (existingTx) {
    return readIntField(existingTx, "balanceAfter", 0);
  }

  const [wallet, userDoc] = await Promise.all([
    getFirestoreDoc(env, accessToken, `wallets/${userId}`),
    getFirestoreDoc(env, accessToken, `users/${userId}`),
  ]);

  const prevEligible = readIntField(wallet, "eligibleBalance", 0);
  const prevNonCashable = readIntField(wallet, "nonCashableBalance", 0);
  const eligible = prevEligible + (effectiveWithdrawable ? amountBcp : 0);
  const nonCashable = prevNonCashable + (effectiveWithdrawable ? 0 : amountBcp);
  const total = eligible + nonCashable;
  const gamePointsBalance = readIntField(wallet, "gamePointsBalance", 0);
  const lifetimeEarned = readIntField(wallet, "lifetimeEarned", 0) + amountBcp;
  const pendingReserved = readIntField(wallet, "pendingReserved", 0);
  const lifetimeWithdrawn = readIntField(wallet, "lifetimeWithdrawn", 0);
  const nowIso = new Date().toISOString();

  const prefix = docPrefix(env);
  const writes: Array<Record<string, unknown>> = [...extraWrites];

  if (sessionWrite) {
    writes.push({
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/${sessionWrite.path}`,
        fields: sessionWrite.fields,
      },
    });
  }

  if (amountBcp > 0) {
    writes.push({
      update: {
        name: `${prefix}/wallets/${userId}`,
        fields: {
          userId: { stringValue: userId },
          totalBalance: { integerValue: String(total) },
          eligibleBalance: { integerValue: String(eligible) },
          nonCashableBalance: { integerValue: String(nonCashable) },
          gamePointsBalance: { integerValue: String(gamePointsBalance) },
          pendingReserved: { integerValue: String(pendingReserved) },
          lifetimeEarned: { integerValue: String(lifetimeEarned) },
          lifetimeWithdrawn: { integerValue: String(lifetimeWithdrawn) },
          updatedAt: { timestampValue: nowIso },
        },
      },
    });

    writes.push({
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/transactions/${txId}`,
        fields: {
          userId: { stringValue: userId },
          type: { stringValue: "CREDIT" },
          source: { stringValue: source },
          amount: { integerValue: String(amountBcp) },
          withdrawableEligible: { booleanValue: effectiveWithdrawable },
          currencyBucket: { stringValue: "BCP" },
          status: { stringValue: "COMPLETED" },
          description: { stringValue: description.slice(0, 240) },
          referenceId: { stringValue: safeKey },
          idempotencyKey: { stringValue: safeKey },
          balanceAfter: { integerValue: String(total) },
          createdAt: { timestampValue: nowIso },
          updatedAt: { timestampValue: nowIso },
        },
      },
    });

    if (userDoc) {
      const prevUserEarned = readIntField(userDoc, "totalBcpEarned", 0);
      writes.push({
        updateMask: { fieldPaths: ["totalBcpEarned", "updatedAt"] },
        update: {
          name: `${prefix}/users/${userId}`,
          fields: {
            totalBcpEarned: { integerValue: String(prevUserEarned + amountBcp) },
            updatedAt: { timestampValue: nowIso },
          },
        },
      });
    }
  }

  const commitUrl = `https://firestore.googleapis.com/v1/${prefix}:commit`;
  const res = await fetch(commitUrl, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ writes }),
  });
  if (!res.ok) throw new Error(`Firestore atomic commit failed (${res.status})`);
  return total;
}

function cryptoRandomInt(maxExclusive: number): number {
  const arr = new Uint32Array(1);
  crypto.getRandomValues(arr);
  return arr[0] % maxExclusive;
}

async function handleDailyCheckin(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const appCfg = await readAppConfig(env, accessToken);
  if (appCfg.maintenanceMode || appCfg.checkinEnabled === false) {
    return jsonResponse({ success: false, message: "Daily Check-in is currently paused." }, 403);
  }

  const body = (await request.json()) as { idempotencyKey?: string };
  const nowMillis = Date.now();
  const dateKey = new Date(nowMillis).toISOString().slice(0, 10);
  const checkinPath = `users/${user.uid}/checkins/${dateKey}`;
  const existing = await getFirestoreDoc(env, accessToken, checkinPath);
  if (existing) {
    return jsonResponse({ success: false, message: "Daily Check-in already claimed today." }, 409);
  }

  const cfg = await getFirestoreDoc(env, accessToken, "reward_configs/daily_checkin");
  if (cfg && !readBoolField(cfg, "enabled", true)) {
    return jsonResponse({ success: false, message: "Daily Check-in is currently paused." }, 403);
  }

  const baseReward = Math.max(1, Math.min(500, readIntField(cfg, "baseRewardBcp", 20)));
  const streakBonus = Math.max(0, Math.min(100, readIntField(cfg, "streakBonusBcp", 5)));
  const budgetCap = Math.max(baseReward, readIntField(cfg, "dailyBudgetBcp", 1000));

  const yesterday = new Date(nowMillis - 86400000).toISOString().slice(0, 10);
  const yDoc = await getFirestoreDoc(env, accessToken, `users/${user.uid}/checkins/${yesterday}`);
  const prevStreak = yDoc ? readIntField(yDoc, "streakDay", 0) : 0;
  const streakDay = (prevStreak % 7) + 1;

  let reward = Math.min(budgetCap, baseReward + (streakDay - 1) * streakBonus);
  const rawOptions = readStringField(cfg, "optionsJson", "");
  if (rawOptions) {
    try {
      const parsed = JSON.parse(rawOptions) as { dailyRewards?: number[] };
      if (Array.isArray(parsed.dailyRewards) && parsed.dailyRewards.length === 7) {
        const dayVal = Number(parsed.dailyRewards[streakDay - 1]);
        if (Number.isFinite(dayVal) && dayVal > 0) {
          reward = Math.min(Math.max(budgetCap, dayVal), dayVal);
        }
      }
    } catch {
      // keep formula fallback
    }
  }

  const withdrawable = readBoolField(cfg, "withdrawableEligible", false);
  const key = sanitizeKey(body.idempotencyKey ?? `checkin_${user.uid}_${dateKey}`);
  const nowIso = new Date(nowMillis).toISOString();

  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    reward,
    withdrawable,
    "DAILY_CHECKIN",
    `Daily Check-in Day ${streakDay} (${dateKey})`,
    key,
    [],
    {
      path: checkinPath,
      fields: {
        userId: { stringValue: user.uid },
        dateKey: { stringValue: dateKey },
        streakDay: { integerValue: String(streakDay) },
        rewardBcp: { integerValue: String(reward) },
        createdAt: { timestampValue: nowIso },
      },
    }
  );
  return jsonResponse({ success: true, rewardBcp: reward, newBalance, label: dateKey, serverTimeMillis: nowMillis });
}

async function handleScratchCard(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const appCfg = await readAppConfig(env, accessToken);
  if (appCfg.maintenanceMode || appCfg.scratchEnabled === false) {
    return jsonResponse({ success: false, message: "Scratch Card is currently paused." }, 403);
  }

  const body = (await request.json()) as { idempotencyKey?: string; payload?: { adClaimId?: string } };
  const key = sanitizeKey(body.idempotencyKey ?? "");
  if (!key) throw new Error("idempotencyKey required");

  const nowMillis = Date.now();
  const cfg = await getFirestoreDoc(env, accessToken, "reward_configs/scratch_card");
  if (cfg && !readBoolField(cfg, "enabled", true)) {
    return jsonResponse({ success: false, message: "Scratch Card is currently disabled by Admin." }, 403);
  }

  const requireAd = readBoolField(cfg, "requireRewardedAd", false);
  const adCooldownCfg = await readAdCooldownConfig(env, accessToken);
  const scratchCooldownDoc = await getFirestoreDoc(env, accessToken, `users/${user.uid}/ad_cooldowns/scratch`);
  if (requireAd && adCooldownCfg.scratchCooldownEnabled !== false && scratchCooldownDoc) {
    const cooldownUntil = readIntField(scratchCooldownDoc, "cooldownUntilMillis", 0);
    if (cooldownUntil > nowMillis) {
      const remSec = Math.ceil((cooldownUntil - nowMillis) / 1000);
      return jsonResponse({
        success: false,
        cooldownUntilMillis: cooldownUntil,
        serverTimeMillis: nowMillis,
        message: `Scratch cooldown active. Wait ${remSec}s before next scratch.`,
      }, 429);
    }
  }

  const dateKey = new Date(nowMillis).toISOString().slice(0, 10);
  const dailyLimit = readIntField(cfg, "dailyLimit", 3);
  const todayDocs = await listSubcollectionDocsForDate(env, accessToken, user.uid, "scratch_sessions", dateKey);
  if (todayDocs.length >= dailyLimit) {
    return jsonResponse({ success: false, message: `Daily scratch limit (${dailyLimit}) reached.` }, 429);
  }

  let reward = 10;
  const rawOptions = readStringField(cfg, "optionsJson", "");
  if (rawOptions) {
    try {
      const parsed = JSON.parse(rawOptions) as {
        prizes?: unknown[];
        weightedPrizes?: Array<{ rewardBcp?: number; probabilityPercent?: number; enabled?: boolean }>;
      } | number[];
      if (Array.isArray(parsed) && parsed.length > 0) {
        const list = parsed.map(Number).filter((n) => Number.isFinite(n) && n >= 0);
        if (list.length > 0) reward = list[cryptoRandomInt(list.length)];
      } else if (parsed && typeof parsed === "object") {
        const weighted = (parsed.weightedPrizes ?? []).filter(
          (w) => w.enabled !== false && Number(w.probabilityPercent ?? 0) > 0
        );
        if (weighted.length > 0) {
          const totalW = weighted.reduce((acc, s) => acc + Number(s.probabilityPercent ?? 0), 0);
          const arr = new Uint32Array(1);
          crypto.getRandomValues(arr);
          let roll = (arr[0] / 0xffffffff) * totalW;
          let picked = weighted[weighted.length - 1];
          for (const item of weighted) {
            roll -= Number(item.probabilityPercent ?? 0);
            if (roll <= 0) {
              picked = item;
              break;
            }
          }
          reward = Number(picked.rewardBcp ?? 10);
        } else if (Array.isArray(parsed.prizes) && parsed.prizes.length > 0) {
          const list = parsed.prizes.map(Number).filter((n) => Number.isFinite(n) && n >= 0);
          if (list.length > 0) reward = list[cryptoRandomInt(list.length)];
        }
      }
    } catch {
      // keep default
    }
  }

  const prevDate = readStringField(scratchCooldownDoc, "dateKey", "");
  const prevDaily = prevDate === dateKey ? Math.max(todayDocs.length, readIntField(scratchCooldownDoc, "dailyCount", 0)) : todayDocs.length;
  const prevTotal = readIntField(scratchCooldownDoc, "totalCount", todayDocs.length);
  const adNumber = prevDaily + 1;
  reward = resolveTierRewardBcp(adNumber, adCooldownCfg.scratchTiers ?? [], reward);
  reward = Math.max(0, Math.min(1000, reward));

  const withdrawable = readBoolField(cfg, "withdrawableEligible", false);
  const nowIso = new Date(nowMillis).toISOString();
  const extraWrites: Array<Record<string, unknown>> = [];
  let nextCooldownUntil = 0;

  if (requireAd && body.payload?.adClaimId) {
    const cooldownSec = resolveCooldownSeconds(
      adNumber,
      adCooldownCfg.scratchCooldownEnabled !== false,
      adCooldownCfg.scratchTiers ?? []
    );
    nextCooldownUntil = cooldownSec > 0 ? nowMillis + cooldownSec * 1000 : 0;
    extraWrites.push({
      update: {
        name: `${docPrefix(env)}/users/${user.uid}/ad_cooldowns/scratch`,
        fields: {
          userId: { stringValue: user.uid },
          featureKey: { stringValue: "scratch" },
          dateKey: { stringValue: dateKey },
          dailyCount: { integerValue: String(adNumber) },
          totalCount: { integerValue: String(prevTotal + 1) },
          lastAdNumber: { integerValue: String(adNumber) },
          cooldownSecondsApplied: { integerValue: String(cooldownSec) },
          cooldownUntilMillis: { integerValue: String(nextCooldownUntil) },
          lastAdWatchedAt: { timestampValue: nowIso },
          updatedAt: { timestampValue: nowIso },
        },
      },
    });
  }

  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    reward,
    withdrawable,
    "SCRATCH_CARD",
    `Server-verified Scratch Card (+${reward} BCP)`,
    key,
    extraWrites,
    {
      path: `users/${user.uid}/scratch_sessions/${key}`,
      fields: {
        userId: { stringValue: user.uid },
        dateKey: { stringValue: dateKey },
        rewardBcp: { integerValue: String(reward) },
        verifiedByBackend: { booleanValue: true },
        createdAt: { timestampValue: nowIso },
      },
    }
  );
  return jsonResponse({
    success: true,
    rewardBcp: reward,
    newBalance,
    label: `${reward} BCP`,
    cooldownUntilMillis: nextCooldownUntil,
    serverTimeMillis: nowMillis,
  });
}

async function handleSpinWheel(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const appCfg = await readAppConfig(env, accessToken);
  if (appCfg.maintenanceMode || appCfg.spinEnabled === false) {
    return jsonResponse({ success: false, message: "Spin Wheel is currently paused." }, 403);
  }

  const body = (await request.json()) as {
    idempotencyKey?: string;
    payload?: { adClaimId?: string; preferredSegmentIndex?: string };
  };
  const key = sanitizeKey(body.idempotencyKey ?? "");
  if (!key) throw new Error("idempotencyKey required");

  const nowMillis = Date.now();
  const cfg = await getFirestoreDoc(env, accessToken, "reward_configs/spin_wheel");
  if (cfg && !readBoolField(cfg, "enabled", true)) {
    return jsonResponse({ success: false, message: "Spin Wheel is currently disabled by Admin." }, 403);
  }

  const requireAd = readBoolField(cfg, "requireRewardedAd", false);
  const adCooldownCfg = await readAdCooldownConfig(env, accessToken);
  const spinCooldownDoc = await getFirestoreDoc(env, accessToken, `users/${user.uid}/ad_cooldowns/spin`);
  if (requireAd && adCooldownCfg.spinCooldownEnabled !== false && spinCooldownDoc) {
    const cooldownUntil = readIntField(spinCooldownDoc, "cooldownUntilMillis", 0);
    if (cooldownUntil > nowMillis) {
      const remSec = Math.ceil((cooldownUntil - nowMillis) / 1000);
      return jsonResponse({
        success: false,
        cooldownUntilMillis: cooldownUntil,
        serverTimeMillis: nowMillis,
        message: `Spin Ad cooldown active. Wait ${remSec}s before next rewarded spin.`,
      }, 429);
    }
  }

  const dateKey = new Date(nowMillis).toISOString().slice(0, 10);
  const dailyLimit = readIntField(cfg, "dailyLimit", 3);
  const todayDocs = await listSubcollectionDocsForDate(env, accessToken, user.uid, "spin_sessions", dateKey);
  if (todayDocs.length >= dailyLimit) {
    return jsonResponse({ success: false, message: `Daily spin limit (${dailyLimit}) reached.` }, 429);
  }

  let segments = [
    { label: "5 BCP", rewardBcp: 5, probabilityPercent: 35, enabled: true },
    { label: "10 BCP", rewardBcp: 10, probabilityPercent: 25, enabled: true },
    { label: "15 BCP", rewardBcp: 15, probabilityPercent: 20, enabled: true },
    { label: "25 BCP", rewardBcp: 25, probabilityPercent: 12, enabled: true },
    { label: "50 BCP", rewardBcp: 50, probabilityPercent: 8, enabled: true },
  ];
  const rawOptions = readStringField(cfg, "optionsJson", "");
  if (rawOptions) {
    try {
      const parsed = JSON.parse(rawOptions) as Array<{
        label?: string;
        rewardBcp?: number;
        probabilityPercent?: number;
        enabled?: boolean;
      }>;
      if (Array.isArray(parsed) && parsed.length > 0) {
        const enabledParsed = parsed
          .filter((s) => s.enabled !== false && Number(s.probabilityPercent ?? 0) > 0)
          .map((s) => ({
            label: String(s.label ?? `${s.rewardBcp ?? 5} BCP`).slice(0, 60),
            rewardBcp: Math.max(0, Math.min(1000, Number(s.rewardBcp ?? 0))),
            probabilityPercent: Math.max(0.01, Number(s.probabilityPercent ?? 1)),
            enabled: true,
          }));
        if (enabledParsed.length > 0) segments = enabledParsed;
      }
    } catch {
      // keep defaults
    }
  }

  let chosenIndex = segments.length - 1;
  let chosen = segments[chosenIndex];
  const preferredRaw = body.payload?.preferredSegmentIndex;
  const preferredIdx = preferredRaw !== undefined ? Number(preferredRaw) : NaN;
  if (Number.isInteger(preferredIdx) && preferredIdx >= 0 && preferredIdx < segments.length) {
    chosenIndex = preferredIdx;
    chosen = segments[preferredIdx];
  } else {
    const totalWeight = segments.reduce((acc, s) => acc + s.probabilityPercent, 0);
    const randBytes = new Uint32Array(1);
    crypto.getRandomValues(randBytes);
    let roll = (randBytes[0] / 0xffffffff) * totalWeight;
    for (let idx = 0; idx < segments.length; idx++) {
      roll -= segments[idx].probabilityPercent;
      if (roll <= 0) {
        chosenIndex = idx;
        chosen = segments[idx];
        break;
      }
    }
  }

  const prevDate = readStringField(spinCooldownDoc, "dateKey", "");
  const prevDaily = prevDate === dateKey ? Math.max(todayDocs.length, readIntField(spinCooldownDoc, "dailyCount", 0)) : todayDocs.length;
  const prevTotal = readIntField(spinCooldownDoc, "totalCount", todayDocs.length);
  const adNumber = prevDaily + 1;
  const finalRewardBcp = resolveTierRewardBcp(adNumber, adCooldownCfg.spinTiers ?? [], chosen.rewardBcp);

  const withdrawable = readBoolField(cfg, "withdrawableEligible", false);
  const nowIso = new Date(nowMillis).toISOString();
  const extraWrites: Array<Record<string, unknown>> = [];
  let nextCooldownUntil = 0;

  if (requireAd && body.payload?.adClaimId) {
    const cooldownSec = resolveCooldownSeconds(
      adNumber,
      adCooldownCfg.spinCooldownEnabled !== false,
      adCooldownCfg.spinTiers ?? []
    );
    nextCooldownUntil = cooldownSec > 0 ? nowMillis + cooldownSec * 1000 : 0;
    extraWrites.push({
      update: {
        name: `${docPrefix(env)}/users/${user.uid}/ad_cooldowns/spin`,
        fields: {
          userId: { stringValue: user.uid },
          featureKey: { stringValue: "spin" },
          dateKey: { stringValue: dateKey },
          dailyCount: { integerValue: String(adNumber) },
          totalCount: { integerValue: String(prevTotal + 1) },
          lastAdNumber: { integerValue: String(adNumber) },
          cooldownSecondsApplied: { integerValue: String(cooldownSec) },
          cooldownUntilMillis: { integerValue: String(nextCooldownUntil) },
          lastAdWatchedAt: { timestampValue: nowIso },
          updatedAt: { timestampValue: nowIso },
        },
      },
    });
  }

  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    finalRewardBcp,
    withdrawable,
    "SPIN_WHEEL",
    `Spin Wheel: ${chosen.label} (+${finalRewardBcp} BCP)`,
    key,
    extraWrites,
    {
      path: `users/${user.uid}/spin_sessions/${key}`,
      fields: {
        userId: { stringValue: user.uid },
        dateKey: { stringValue: dateKey },
        segmentLabel: { stringValue: chosen.label },
        segmentIndex: { integerValue: String(chosenIndex) },
        rewardBcp: { integerValue: String(finalRewardBcp) },
        probabilityPercent: { doubleValue: chosen.probabilityPercent },
        verifiedByBackend: { booleanValue: true },
        createdAt: { timestampValue: nowIso },
      },
    }
  );
  return jsonResponse({
    success: true,
    rewardBcp: finalRewardBcp,
    label: chosen.label,
    segmentIndex: chosenIndex,
    probabilityPercent: chosen.probabilityPercent,
    newBalance,
    cooldownUntilMillis: nextCooldownUntil,
    serverTimeMillis: nowMillis,
  });
}

async function handleAdMobReward(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const appCfg = await readAppConfig(env, accessToken);
  if (appCfg.maintenanceMode || appCfg.adsEnabled === false) {
    return jsonResponse({ success: false, message: "Watch Ad rewards are currently disabled." }, 403);
  }

  const body = (await request.json()) as {
    idempotencyKey?: string;
    payload?: { adUnitId?: string; adNetwork?: string; featureKey?: string };
  };
  const key = sanitizeKey(body.idempotencyKey ?? "");
  if (!key) throw new Error("idempotencyKey required");

  const nowMillis = Date.now();
  const dateKey = new Date(nowMillis).toISOString().slice(0, 10);
  const featureKey = body.payload?.featureKey === "spin" ? "spin" : "watch_ad";
  const adNetwork = body.payload?.adNetwork === "UNITY" ? "UNITY" : "ADMOB";

  const [admobDoc, adCooldownCfg, existingCooldownDoc] = await Promise.all([
    getFirestoreDoc(env, accessToken, "app_settings/admob"),
    readAdCooldownConfig(env, accessToken),
    getFirestoreDoc(env, accessToken, `users/${user.uid}/ad_cooldowns/watch_ad`),
  ]);

  if (existingCooldownDoc) {
    const cooldownUntil = readIntField(existingCooldownDoc, "cooldownUntilMillis", 0);
    if (cooldownUntil > nowMillis) {
      const remSec = Math.ceil((cooldownUntil - nowMillis) / 1000);
      return jsonResponse({
        success: false,
        cooldownUntilMillis: cooldownUntil,
        serverTimeMillis: nowMillis,
        message: `Cooldown active. Please wait ${remSec}s before watching the next rewarded ad.`,
      }, 429);
    }
  }

  let fallbackRewardBcp = 20;
  let dailyAdLimit = 5;
  let perUserTotalLimit = 0;
  let adsEnabled = true;
  const rawPayload = readStringField(admobDoc, "payloadJson", "");
  if (rawPayload) {
    try {
      const parsed = JSON.parse(rawPayload) as {
        adsEnabled?: boolean;
        rewardBcpPerAd?: number;
        dailyAdLimit?: number;
        perUserTotalAdLimit?: number;
      };
      adsEnabled = parsed.adsEnabled !== false;
      fallbackRewardBcp = Math.max(1, Math.min(500, Number(parsed.rewardBcpPerAd ?? 20)));
      dailyAdLimit = Math.max(0, Math.min(50, Number(parsed.dailyAdLimit ?? 5)));
      perUserTotalLimit = Math.max(0, Number(parsed.perUserTotalAdLimit ?? 0));
    } catch {
      // keep defaults
    }
  }
  if (!adsEnabled) {
    return jsonResponse({ success: false, message: "Watch Ad rewards are disabled by Admin." }, 403);
  }

  const todayAds = await listSubcollectionDocsForDate(env, accessToken, user.uid, "ad_rewards", dateKey);
  if (todayAds.length >= dailyAdLimit) {
    return jsonResponse({ success: false, message: `Daily Watch Ad reward limit (${dailyAdLimit}) reached.` }, 429);
  }

  const prevDate = readStringField(existingCooldownDoc, "dateKey", "");
  const prevDaily = prevDate === dateKey ? Math.max(todayAds.length, readIntField(existingCooldownDoc, "dailyCount", 0)) : todayAds.length;
  const prevTotal = readIntField(existingCooldownDoc, "totalCount", todayAds.length);
  if (perUserTotalLimit > 0 && prevTotal >= perUserTotalLimit) {
    return jsonResponse({ success: false, message: `Lifetime Watch Ad cap (${perUserTotalLimit}) reached.` }, 429);
  }

  const adNumber = prevDaily + 1;
  const rewardBcp = resolveTierRewardBcp(adNumber, adCooldownCfg.watchAdTiers ?? [], fallbackRewardBcp);
  const cooldownSec = resolveCooldownSeconds(
    adNumber,
    adCooldownCfg.watchAdCooldownEnabled !== false,
    adCooldownCfg.watchAdTiers ?? []
  );
  const nextCooldownUntil = cooldownSec > 0 ? nowMillis + cooldownSec * 1000 : 0;

  const adUnitId = String(body.payload?.adUnitId ?? "rewarded").slice(0, 128);
  const nowIso = new Date(nowMillis).toISOString();
  const source = adNetwork === "UNITY" ? "UNITY_AD_REWARD" : "ADMOB_REWARD";

  const cooldownWrite = {
    update: {
      name: `${docPrefix(env)}/users/${user.uid}/ad_cooldowns/watch_ad`,
      fields: {
        userId: { stringValue: user.uid },
        featureKey: { stringValue: "watch_ad" },
        dateKey: { stringValue: dateKey },
        dailyCount: { integerValue: String(adNumber) },
        totalCount: { integerValue: String(prevTotal + 1) },
        lastAdNumber: { integerValue: String(adNumber) },
        cooldownSecondsApplied: { integerValue: String(cooldownSec) },
        cooldownUntilMillis: { integerValue: String(nextCooldownUntil) },
        lastAdWatchedAt: { timestampValue: nowIso },
        updatedAt: { timestampValue: nowIso },
      },
    },
  };

  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    rewardBcp,
    false,
    source,
    `Watch Ad (${adNetwork}) bonus (+${rewardBcp} BCP)`,
    key,
    [cooldownWrite],
    {
      path: `users/${user.uid}/ad_rewards/${key}`,
      fields: {
        userId: { stringValue: user.uid },
        dateKey: { stringValue: dateKey },
        adNetwork: { stringValue: adNetwork },
        featureKey: { stringValue: featureKey },
        adUnitId: { stringValue: adUnitId },
        rewardBcp: { integerValue: String(rewardBcp) },
        withdrawableEligible: { booleanValue: false },
        idempotencyKey: { stringValue: key },
        createdAt: { timestampValue: nowIso },
      },
    }
  );
  return jsonResponse({
    success: true,
    rewardBcp,
    newBalance,
    cooldownUntilMillis: nextCooldownUntil,
    serverTimeMillis: nowMillis,
    label: `${adNetwork} Reward`,
  });
}

async function handleWinnerAdBonus(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json()) as {
    idempotencyKey?: string;
    payload?: { roomId?: string; adNetwork?: string };
  };
  const roomId = sanitizeKey(body.payload?.roomId ?? "");
  if (!roomId) throw new Error("roomId required");
  const key = sanitizeKey(body.idempotencyKey ?? `winner_ad_${roomId}_${user.uid}`);
  const adNetwork = body.payload?.adNetwork === "UNITY" ? "UNITY" : "ADMOB";

  const roomDoc = await getFirestoreDoc(env, accessToken, `ludo_rooms/${roomId}`);
  if (!roomDoc) {
    return jsonResponse({ success: false, message: "Match room not found." }, 404);
  }
  const status = readStringField(roomDoc, "status", "");
  const winnerUserId = readStringField(roomDoc, "winnerUserId", "");
  const alreadyClaimed = readBoolField(roomDoc, "winnerAdBonusClaimed", false);
  const bonusBcp = Math.max(0, Math.min(500, readIntField(roomDoc, "winnerAdBonusBcp", 0)));

  if (status !== "FINISHED" || winnerUserId !== user.uid) {
    return jsonResponse({ success: false, message: "Only the verified match winner can claim Winner Ad Bonus." }, 403);
  }
  if (bonusBcp <= 0) {
    return jsonResponse({ success: false, message: "No Winner Ad Bonus configured for this match." }, 400);
  }
  if (alreadyClaimed) {
    return jsonResponse({ success: false, message: "Winner Ad Bonus has already been claimed for this match." }, 409);
  }

  const nowMillis = Date.now();
  const nowIso = new Date(nowMillis).toISOString();
  const prefix = docPrefix(env);
  const extraWrites: Array<Record<string, unknown>> = [
    {
      updateMask: { fieldPaths: ["winnerAdBonusClaimed", "updatedAt"] },
      update: {
        name: `${prefix}/ludo_rooms/${roomId}`,
        fields: {
          winnerAdBonusClaimed: { booleanValue: true },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
  ];

  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    bonusBcp,
    false,
    "WINNER_AD_BONUS",
    `Winner Ad Bonus for match ${roomId} (+${bonusBcp} BCP)`,
    key,
    extraWrites,
    {
      path: `users/${user.uid}/winner_ad_claims/${roomId}`,
      fields: {
        userId: { stringValue: user.uid },
        roomId: { stringValue: roomId },
        rewardBcp: { integerValue: String(bonusBcp) },
        adNetwork: { stringValue: adNetwork },
        idempotencyKey: { stringValue: key },
        createdAt: { timestampValue: nowIso },
      },
    }
  );
  return jsonResponse({ success: true, rewardBcp: bonusBcp, newBalance, serverTimeMillis: nowMillis });
}

async function handleMultiLevelReferralClaim(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json()) as {
    idempotencyKey?: string;
    payload?: { referralCode?: string };
  };
  const code = String(body.payload?.referralCode ?? "").trim().toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 20);
  if (code.length < 4) throw new Error("Invalid referral code");

  const [settingsDoc, codeDoc, userDoc] = await Promise.all([
    getFirestoreDoc(env, accessToken, "app_settings/referral"),
    getFirestoreDoc(env, accessToken, `referral_codes/${code}`),
    getFirestoreDoc(env, accessToken, `users/${user.uid}`),
  ]);

  let enabled = true;
  let refereeRewardBcp = 20;
  let rewardWithdrawableEligible = false;
  let maxReferrals = 25;
  let levels: Array<{ level: number; rewardBcp: number; enabled: boolean }> = [
    { level: 1, rewardBcp: 30, enabled: true },
    { level: 2, rewardBcp: 15, enabled: true },
    { level: 3, rewardBcp: 5, enabled: true },
  ];

  const rawSettings = readStringField(settingsDoc, "payloadJson", "");
  if (rawSettings) {
    try {
      const parsed = JSON.parse(rawSettings) as {
        enabled?: boolean;
        referrerRewardBcp?: number;
        refereeRewardBcp?: number;
        rewardWithdrawableEligible?: boolean;
        maxReferralsPerUser?: number;
        multiLevelEnabled?: boolean;
        levels?: Array<{ level?: number; rewardBcp?: number; enabled?: boolean }>;
      };
      enabled = parsed.enabled !== false;
      refereeRewardBcp = Math.max(0, Number(parsed.refereeRewardBcp ?? 20));
      rewardWithdrawableEligible = Boolean(parsed.rewardWithdrawableEligible);
      maxReferrals = Math.max(0, Number(parsed.maxReferralsPerUser ?? 25));
      if (parsed.multiLevelEnabled !== false && Array.isArray(parsed.levels) && parsed.levels.length > 0) {
        levels = parsed.levels.map((l, i) => ({
          level: Number(l.level ?? i + 1),
          rewardBcp: Math.max(0, Number(l.rewardBcp ?? 0)),
          enabled: l.enabled !== false,
        }));
      } else {
        levels = [{ level: 1, rewardBcp: Math.max(0, Number(parsed.referrerRewardBcp ?? 30)), enabled: true }];
      }
    } catch {
      // keep defaults
    }
  }

  if (!enabled) return jsonResponse({ success: false, message: "Referral program is currently paused." }, 403);
  if (!codeDoc) return jsonResponse({ success: false, message: "Referral code not found." }, 404);

  const referrerUid = readStringField(codeDoc, "userId", "");
  if (!referrerUid || referrerUid === user.uid) {
    return jsonResponse({ success: false, message: "Self-referral is blocked." }, 400);
  }
  if (userDoc && readStringField(userDoc, "referredBy", "") !== "") {
    return jsonResponse({ success: false, message: "A referral code has already been applied." }, 409);
  }

  const referrerDoc = await getFirestoreDoc(env, accessToken, `users/${referrerUid}`);
  if (!referrerDoc) {
    return jsonResponse({ success: false, message: "Referrer account not found." }, 404);
  }
  const referrerStatus = readStringField(referrerDoc, "accountStatus", "ACTIVE");
  if (referrerStatus !== "ACTIVE") {
    return jsonResponse({ success: false, message: "This referral code is no longer active." }, 403);
  }
  const refCount = readIntField(referrerDoc, "referralCount", 0);
  if (maxReferrals > 0 && refCount >= maxReferrals) {
    return jsonResponse({ success: false, message: "Referrer invite limit reached." }, 429);
  }

  const referrerReferredBy = readStringField(referrerDoc, "referredBy", "");
  const referrerChain = readStringArrayField(referrerDoc, "referralChain");
  if (referrerReferredBy === user.uid || referrerChain.includes(user.uid)) {
    return jsonResponse({ success: false, message: "Circular referral chains are blocked." }, 400);
  }
  const fullChain = [referrerUid, ...referrerChain].filter((uid) => uid && uid !== user.uid).slice(0, 10);
  const nowIso = new Date().toISOString();
  const prefix = docPrefix(env);
  const refereeDisplay = readStringField(userDoc, "displayName", "Student");

  const extraWrites: Array<Record<string, unknown>> = [
    {
      updateMask: { fieldPaths: ["referredBy", "referredByCode", "referralChain", "updatedAt"] },
      update: {
        name: `${prefix}/users/${user.uid}`,
        fields: {
          referredBy: { stringValue: referrerUid },
          referredByCode: { stringValue: code },
          referralChain: { arrayValue: { values: fullChain.map((u) => ({ stringValue: u })) } },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/referrals/${user.uid}`,
        fields: {
          referrerUserId: { stringValue: referrerUid },
          referredUserId: { stringValue: user.uid },
          referredUserName: { stringValue: refereeDisplay },
          referralCode: { stringValue: code },
          level: { integerValue: "1" },
          referrerRewardBcp: { integerValue: String(levels[0]?.rewardBcp ?? 0) },
          refereeRewardBcp: { integerValue: String(refereeRewardBcp) },
          withdrawableEligible: { booleanValue: rewardWithdrawableEligible },
          status: { stringValue: "CREDITED" },
          createdAt: { timestampValue: nowIso },
        },
      },
    },
  ];

  // Credit referee first atomically
  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    refereeRewardBcp,
    rewardWithdrawableEligible,
    "REFERRAL_BONUS",
    `Welcome Referral Bonus (${code})`,
    `referee_${user.uid}`,
    extraWrites
  );

  // Credit multi-level ancestors idempotently
  const seen = new Set<string>([user.uid]);
  for (const rule of levels) {
    if (!rule.enabled || rule.rewardBcp <= 0) continue;
    const ancestorUid = fullChain[rule.level - 1];
    if (!ancestorUid || seen.has(ancestorUid)) continue;
    seen.add(ancestorUid);
    const payoutId = `payout_${user.uid}_L${rule.level}`;
    const payoutWrite: Array<Record<string, unknown>> = [
      {
        currentDocument: { exists: false },
        update: {
          name: `${prefix}/referral_payouts/${payoutId}`,
          fields: {
            referrerUserId: { stringValue: ancestorUid },
            referredUserId: { stringValue: user.uid },
            referredUserName: { stringValue: refereeDisplay },
            referralCode: { stringValue: code },
            level: { integerValue: String(rule.level) },
            referrerRewardBcp: { integerValue: String(rule.rewardBcp) },
            refereeRewardBcp: { integerValue: String(refereeRewardBcp) },
            withdrawableEligible: { booleanValue: rewardWithdrawableEligible },
            status: { stringValue: "CREDITED" },
            createdAt: { timestampValue: nowIso },
          },
        },
      },
    ];
    if (rule.level === 1 && referrerDoc) {
      payoutWrite.push({
        updateMask: { fieldPaths: ["referralCount", "updatedAt"] },
        update: {
          name: `${prefix}/users/${referrerUid}`,
          fields: {
            referralCount: { integerValue: String(refCount + 1) },
            updatedAt: { timestampValue: nowIso },
          },
        },
      });
    }
    await commitAtomicCredit(
      env,
      accessToken,
      ancestorUid,
      rule.rewardBcp,
      rewardWithdrawableEligible,
      "REFERRAL_BONUS",
      `Level ${rule.level} Referral Bonus (${refereeDisplay})`,
      `ref_L${rule.level}_${user.uid}_${ancestorUid}`,
      payoutWrite
    );
  }

  return jsonResponse({ success: true, rewardBcp: refereeRewardBcp, newBalance, label: code });
}

async function handleAdMobSsvCallback(url: URL, env: Env): Promise<Response> {
  const transactionId = url.searchParams.get("transaction_id") ?? "";
  const signature = url.searchParams.get("signature") ?? "";
  const keyId = url.searchParams.get("key_id") ?? "";
  const customData = url.searchParams.get("custom_data") ?? "";
  const userId = url.searchParams.get("user_id") ?? "";
  if (!transactionId || !signature || !keyId) {
    return jsonResponse({ success: false, message: "Missing AdMob SSV parameters" }, 400);
  }
  try {
    const accessToken = await getGoogleAccessToken(env);
    const safeTxId = sanitizeKey(transactionId);
    const nowIso = new Date().toISOString();
    const prefix = docPrefix(env);
    await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        writes: [
          {
            update: {
              name: `${prefix}/ssv_verifications/${safeTxId}`,
              fields: {
                transactionId: { stringValue: safeTxId },
                userId: { stringValue: userId.slice(0, 128) },
                customData: { stringValue: customData.slice(0, 128) },
                keyId: { stringValue: keyId.slice(0, 64) },
                receivedAt: { timestampValue: nowIso },
              },
            },
          },
        ],
      }),
    });
    return jsonResponse({ success: true });
  } catch (err) {
    return jsonResponse({ success: false, message: err instanceof Error ? err.message : "SSV error" }, 500);
  }
}

async function handleWithdrawalRequest(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json()) as {
    method: string;
    amountBcp: number;
    paymentDetails: string;
    idempotencyKey: string;
  };
  if (
    !body.idempotencyKey ||
    !Number.isFinite(body.amountBcp) ||
    body.amountBcp <= 0 ||
    !body.paymentDetails.trim()
  ) {
    throw new Error("Invalid withdrawal payload");
  }
  const methodKey = (body.method || "UPI").trim().toUpperCase();
  const amountBcp = Math.floor(body.amountBcp);
  const wallet = await getFirestoreDoc(env, accessToken, `wallets/${user.uid}`);
  const eligible = readIntField(wallet, "eligibleBalance", 0);
  const nonCashable = readIntField(wallet, "nonCashableBalance", 0);
  const totalAvailable = eligible + nonCashable;
  if (totalAvailable < amountBcp) {
    return jsonResponse(
      { success: false, message: `Insufficient BCP balance. Available: ${totalAvailable} BCP.` },
      400
    );
  }

  // Enforce withdrawal method rules, flat fee, and daily UTC limits from app_settings/withdrawal.
  const wdSettingsDoc = await getFirestoreDoc(env, accessToken, "app_settings/withdrawal");
  let feePercent = 0;
  let fixedFeeBcp = 0;
  let dailyEligibilityEnabled = true;
  let globalDailyCountLimit = 0;
  let globalDailyBcpLimit = 0;
  let methodDailyCountLimit = 0;
  let methodDailyBcpLimit = 0;
  const rawPayload = readStringField(wdSettingsDoc, "payloadJson", "");
  if (rawPayload) {
    try {
      const parsed = JSON.parse(rawPayload) as {
        dailyWithdrawalEligibilityEnabled?: boolean;
        dailyWithdrawalLimitCount?: number;
        dailyWithdrawalLimitBcp?: number;
        rules?: Record<string, {
          enabled?: boolean;
          minBcp?: number;
          maxBcp?: number;
          feePercent?: number;
          fixedFeeBcp?: number;
          dailyLimitCount?: number;
          dailyLimitBcp?: number;
        }>;
      };
      if (typeof parsed.dailyWithdrawalEligibilityEnabled === "boolean") {
        dailyEligibilityEnabled = parsed.dailyWithdrawalEligibilityEnabled;
      }
      if (typeof parsed.dailyWithdrawalLimitCount === "number") {
        globalDailyCountLimit = Math.max(0, Math.floor(parsed.dailyWithdrawalLimitCount));
      }
      if (typeof parsed.dailyWithdrawalLimitBcp === "number") {
        globalDailyBcpLimit = Math.max(0, Math.floor(parsed.dailyWithdrawalLimitBcp));
      }
      const rule = parsed.rules?.[methodKey];
      if (rule) {
        if (rule.enabled === false) {
          return jsonResponse({ success: false, message: `${methodKey} withdrawals are currently disabled.` }, 400);
        }
        if (typeof rule.minBcp === "number" && amountBcp < rule.minBcp) {
          return jsonResponse({ success: false, message: `Minimum withdrawal for ${methodKey} is ${rule.minBcp} BCP.` }, 400);
        }
        if (typeof rule.maxBcp === "number" && rule.maxBcp > 0 && amountBcp > rule.maxBcp) {
          return jsonResponse({ success: false, message: `Maximum withdrawal for ${methodKey} is ${rule.maxBcp} BCP.` }, 400);
        }
        feePercent = typeof rule.feePercent === "number" ? Math.max(0, rule.feePercent) : 0;
        fixedFeeBcp = typeof rule.fixedFeeBcp === "number" ? Math.max(0, Math.floor(rule.fixedFeeBcp)) : 0;
        methodDailyCountLimit = typeof rule.dailyLimitCount === "number" ? Math.max(0, Math.floor(rule.dailyLimitCount)) : 0;
        methodDailyBcpLimit = typeof rule.dailyLimitBcp === "number" ? Math.max(0, Math.floor(rule.dailyLimitBcp)) : 0;
      }
    } catch {
      // Preserve compatibility if legacy payloadJson is malformed.
    }
  }

  const feeBcp = Math.round(amountBcp * (feePercent / 100)) + fixedFeeBcp;
  const netBcp = amountBcp - feeBcp;
  if (netBcp <= 0) {
    return jsonResponse({ success: false, message: "Withdrawal amount must exceed applicable fee." }, 400);
  }

  const dateKey = new Date().toISOString().slice(0, 10);
  const dailyDoc = await getFirestoreDoc(env, accessToken, `users/${user.uid}/withdrawal_daily/${dateKey}`);
  const dailyCountUsed = readIntField(dailyDoc, "count", 0);
  const dailyBcpUsed = readIntField(dailyDoc, "totalBcp", 0);
  const dailyFields = (dailyDoc?.fields as Record<string, { mapValue?: { fields?: Record<string, { integerValue?: string }> } }> | undefined) ?? {};
  const methodCountUsed = Number(dailyFields.methodCounts?.mapValue?.fields?.[methodKey]?.integerValue ?? "0");
  const methodBcpUsed = Number(dailyFields.methodBcp?.mapValue?.fields?.[methodKey]?.integerValue ?? "0");

  if (!dailyEligibilityEnabled) {
    return jsonResponse({ success: false, message: "Daily withdrawals are temporarily paused by admin." }, 403);
  }
  if (globalDailyCountLimit > 0 && dailyCountUsed + 1 > globalDailyCountLimit) {
    return jsonResponse({ success: false, message: `Daily withdrawal count limit (${globalDailyCountLimit}) reached.` }, 429);
  }
  if (globalDailyBcpLimit > 0 && dailyBcpUsed + amountBcp > globalDailyBcpLimit) {
    return jsonResponse({ success: false, message: `Daily withdrawal BCP limit (${globalDailyBcpLimit}) exceeded.` }, 429);
  }
  if (methodDailyCountLimit > 0 && methodCountUsed + 1 > methodDailyCountLimit) {
    return jsonResponse({ success: false, message: `Daily ${methodKey} withdrawal count limit (${methodDailyCountLimit}) reached.` }, 429);
  }
  if (methodDailyBcpLimit > 0 && methodBcpUsed + amountBcp > methodDailyBcpLimit) {
    return jsonResponse({ success: false, message: `Daily ${methodKey} withdrawal BCP limit (${methodDailyBcpLimit}) exceeded.` }, 429);
  }

  const fromEligible = Math.min(eligible, amountBcp);
  const fromNonCashable = amountBcp - fromEligible;
  return jsonResponse({
    success: true,
    rewardBcp: amountBcp,
    feeBcp,
    netBcp,
    fixedFeeBcp,
    feePercent,
    newBalance: totalAvailable,
    amountFromEligible: fromEligible,
    amountFromNonCashable: fromNonCashable,
    eligibleBalance: eligible,
    nonCashableBalance: nonCashable,
    dailyCountUsed,
    dailyBcpUsed,
    message: "Withdrawal pre-check passed.",
  });
}

function resolveNotificationChannelId(category: string, deepLink: string): string {
  const cat = category.trim().toUpperCase();
  const route = deepLink.trim().toLowerCase();
  if (cat.startsWith("WITHDRAWAL") || route === "withdraw") return "bcp_withdrawals";
  if (cat.startsWith("TASK") || cat === "NEW_TASK" || route === "tasks") return "bcp_tasks";
  if (cat.startsWith("SUPPORT") || route === "support") return "bcp_support";
  if (cat.startsWith("REFERRAL") || route === "referral") return "bcp_referrals";
  if (cat.startsWith("REWARD") || cat.startsWith("WALLET") || route === "wallet") return "bcp_wallet";
  return "bcp_announcements";
}

function sanitizeNotificationCopy(raw: string, fallback: string): string {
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

async function handleAdminNotify(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const adminDoc = await getFirestoreDoc(env, accessToken, `admins/${user.uid}`);
  const isBootstrap =
    user.emailVerified && user.email.toLowerCase() === env.BOOTSTRAP_ADMIN_EMAIL.toLowerCase();
  const isRoleAdmin = adminDoc !== null && readBoolField(adminDoc, "active", false);
  if (!isBootstrap && !isRoleAdmin) {
    throw new Error("Admin privilege required for dispatch");
  }

  const body = (await request.json()) as {
    targetUserId: string;
    title: string;
    body: string;
    category: string;
    deepLinkRoute?: string;
    eventId?: string;
  };

  const targetUser = await getFirestoreDoc(env, accessToken, `users/${body.targetUserId}`);
  const fcmToken = readStringField(targetUser, "fcmToken", "");
  if (fcmToken) {
    const deepLink = body.deepLinkRoute || "notifications";
    const category = body.category || "SYSTEM";
    const channelId = resolveNotificationChannelId(category, deepLink);
    const safeTitle = sanitizeNotificationCopy(body.title, "BCP Reward").slice(0, 80);
    const safeBody = sanitizeNotificationCopy(body.body, "Open BCP Reward to view this update.");
    const eventId = sanitizeKey(body.eventId || `evt_${Date.now()}_${body.targetUserId.slice(0, 8)}`);

    const fcmRes = await fetch(`https://fcm.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/messages:send`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        message: {
          token: fcmToken,
          notification: { title: safeTitle, body: safeBody },
          android: {
            notification: {
              channel_id: channelId,
            },
          },
          data: {
            event_id: eventId,
            deep_link_route: deepLink,
            category,
          },
        },
      }),
    });

    if (!fcmRes.ok) {
      const errText = await fcmRes.text().catch(() => "");
      if (fcmRes.status === 404 || errText.includes("UNREGISTERED")) {
        const prefix = docPrefix(env);
        await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
          method: "POST",
          headers: {
            Authorization: `Bearer ${accessToken}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({
            writes: [
              {
                updateMask: { fieldPaths: ["fcmToken", "updatedAt"] },
                update: {
                  name: `${prefix}/users/${body.targetUserId}`,
                  fields: {
                    fcmToken: { stringValue: "" },
                    updatedAt: { timestampValue: new Date().toISOString() },
                  },
                },
              },
            ],
          }),
        }).catch(() => {});
        return jsonResponse({ success: false, message: "Stale FCM token cleared", clearedToken: true }, 410);
      }
      return jsonResponse({ success: false, message: `FCM dispatch failed (${fcmRes.status})` }, 502);
    }
  }

  return jsonResponse({ success: true, message: fcmToken ? "FCM dispatched" : "Saved in-app notification" });
}
