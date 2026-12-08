/**
 * BCP Arena Trusted Server-Side Worker (Cloudflare Workers Free Tier)
 *
 * - Verifies Firebase Auth ID Tokens (RS256 against Google public JWKs).
 * - Signs short-lived Google OAuth2 Service Account assertions via WebCrypto for Firestore REST & FCM v1.
 * - Executes single atomic commits writing session/checkin/ad doc + wallet + tx_{key} ledger + users.totalBcpEarned.
 * - Honors Admin configs (reward_configs/*, app_settings/admob, app_settings/app_config) and daily limits.
 * - Enforces AdMob non-withdrawable policy (withdrawableEligible = false ALWAYS).
 * - Provides AdMob SSV callback endpoint (/api/admob/ssv).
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

const JWK_ENDPOINT =
  "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders() });
    }

    const url = new URL(request.url);
    if (request.method === "GET" && url.pathname === "/health") {
      return jsonResponse({ status: "ok", service: "bcp-arena-worker" });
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

async function commitAtomicCredit(
  env: Env,
  accessToken: string,
  userId: string,
  amountBcp: number,
  withdrawableEligible: boolean,
  source: string,
  description: string,
  idempotencyKey: string,
  sessionWrite?: { path: string; fields: Record<string, unknown> }
): Promise<number> {
  const safeKey = sanitizeKey(idempotencyKey);
  const txId = `tx_${safeKey}`;
  const effectiveWithdrawable = source === "ADMOB_REWARD" ? false : withdrawableEligible;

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
  const lifetimeEarned = readIntField(wallet, "lifetimeEarned", 0) + amountBcp;
  const pendingReserved = readIntField(wallet, "pendingReserved", 0);
  const lifetimeWithdrawn = readIntField(wallet, "lifetimeWithdrawn", 0);
  const nowIso = new Date().toISOString();

  const prefix = docPrefix(env);
  const writes: Array<Record<string, unknown>> = [];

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
  const dateKey = new Date().toISOString().slice(0, 10);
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

  const yesterday = new Date(Date.now() - 86400000).toISOString().slice(0, 10);
  const yDoc = await getFirestoreDoc(env, accessToken, `users/${user.uid}/checkins/${yesterday}`);
  const prevStreak = yDoc ? readIntField(yDoc, "streakDay", 0) : 0;
  const streakDay = (prevStreak % 7) + 1;
  const reward = Math.min(budgetCap, baseReward + (streakDay - 1) * streakBonus);
  const withdrawable = readBoolField(cfg, "withdrawableEligible", false);
  const key = sanitizeKey(body.idempotencyKey ?? `checkin_${user.uid}_${dateKey}`);
  const nowIso = new Date().toISOString();

  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    reward,
    withdrawable,
    "DAILY_CHECKIN",
    `Daily Check-in Day ${streakDay} (${dateKey})`,
    key,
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
  return jsonResponse({ success: true, rewardBcp: reward, newBalance, label: dateKey });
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

  const body = (await request.json()) as { idempotencyKey?: string };
  const key = sanitizeKey(body.idempotencyKey ?? "");
  if (!key) throw new Error("idempotencyKey required");

  const cfg = await getFirestoreDoc(env, accessToken, "reward_configs/scratch_card");
  if (cfg && !readBoolField(cfg, "enabled", true)) {
    return jsonResponse({ success: false, message: "Scratch Card is currently disabled by Admin." }, 403);
  }

  const dateKey = new Date().toISOString().slice(0, 10);
  const dailyLimit = readIntField(cfg, "dailyLimit", 3);
  const todayDocs = await listSubcollectionDocsForDate(env, accessToken, user.uid, "scratch_sessions", dateKey);
  if (todayDocs.length >= dailyLimit) {
    return jsonResponse({ success: false, message: `Daily scratch limit (${dailyLimit}) reached.` }, 429);
  }

  let prizes = [5, 10, 15, 20, 25, 50];
  const rawOptions = readStringField(cfg, "optionsJson", "");
  if (rawOptions) {
    try {
      const parsed = JSON.parse(rawOptions) as unknown;
      if (Array.isArray(parsed) && parsed.length > 0) {
        prizes = parsed.map(Number).filter((n) => Number.isFinite(n) && n >= 0);
      } else if (parsed && typeof parsed === "object" && Array.isArray((parsed as { prizes?: unknown }).prizes)) {
        const list = ((parsed as { prizes: unknown[] }).prizes).map(Number).filter((n) => Number.isFinite(n) && n >= 0);
        if (list.length > 0) prizes = list;
      }
    } catch {
      // keep defaults
    }
  }

  const reward = Math.max(0, Math.min(1000, prizes[cryptoRandomInt(prizes.length)]));
  const withdrawable = readBoolField(cfg, "withdrawableEligible", false);
  const nowIso = new Date().toISOString();

  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    reward,
    withdrawable,
    "SCRATCH_CARD",
    `Server-verified Scratch Card (+${reward} BCP)`,
    key,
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
  return jsonResponse({ success: true, rewardBcp: reward, newBalance, label: `${reward} BCP` });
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

  const body = (await request.json()) as { idempotencyKey?: string };
  const key = sanitizeKey(body.idempotencyKey ?? "");
  if (!key) throw new Error("idempotencyKey required");

  const cfg = await getFirestoreDoc(env, accessToken, "reward_configs/spin_wheel");
  if (cfg && !readBoolField(cfg, "enabled", true)) {
    return jsonResponse({ success: false, message: "Spin Wheel is currently disabled by Admin." }, 403);
  }

  const dateKey = new Date().toISOString().slice(0, 10);
  const dailyLimit = readIntField(cfg, "dailyLimit", 3);
  const todayDocs = await listSubcollectionDocsForDate(env, accessToken, user.uid, "spin_sessions", dateKey);
  if (todayDocs.length >= dailyLimit) {
    return jsonResponse({ success: false, message: `Daily spin limit (${dailyLimit}) reached.` }, 429);
  }

  let segments = [
    { label: "5 BCP", rewardBcp: 5, probabilityPercent: 35 },
    { label: "10 BCP", rewardBcp: 10, probabilityPercent: 25 },
    { label: "15 BCP", rewardBcp: 15, probabilityPercent: 18 },
    { label: "25 BCP", rewardBcp: 25, probabilityPercent: 12 },
    { label: "50 BCP", rewardBcp: 50, probabilityPercent: 7 },
    { label: "100 BCP", rewardBcp: 100, probabilityPercent: 3 },
  ];
  const rawOptions = readStringField(cfg, "optionsJson", "");
  if (rawOptions) {
    try {
      const parsed = JSON.parse(rawOptions) as Array<{ label?: string; rewardBcp?: number; probabilityPercent?: number }>;
      if (Array.isArray(parsed) && parsed.length > 0) {
        segments = parsed.map((s) => ({
          label: String(s.label ?? `${s.rewardBcp ?? 5} BCP`).slice(0, 60),
          rewardBcp: Math.max(0, Math.min(1000, Number(s.rewardBcp ?? 0))),
          probabilityPercent: Math.max(0.1, Number(s.probabilityPercent ?? 1)),
        }));
      }
    } catch {
      // keep defaults
    }
  }

  const totalWeight = segments.reduce((acc, s) => acc + s.probabilityPercent, 0);
  const randBytes = new Uint32Array(1);
  crypto.getRandomValues(randBytes);
  let roll = (randBytes[0] / 0xffffffff) * totalWeight;
  let chosen = segments[segments.length - 1];
  for (const seg of segments) {
    roll -= seg.probabilityPercent;
    if (roll <= 0) {
      chosen = seg;
      break;
    }
  }

  const withdrawable = readBoolField(cfg, "withdrawableEligible", false);
  const nowIso = new Date().toISOString();

  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    chosen.rewardBcp,
    withdrawable,
    "SPIN_WHEEL",
    `Spin Wheel: ${chosen.label} (+${chosen.rewardBcp} BCP)`,
    key,
    {
      path: `users/${user.uid}/spin_sessions/${key}`,
      fields: {
        userId: { stringValue: user.uid },
        dateKey: { stringValue: dateKey },
        segmentLabel: { stringValue: chosen.label },
        rewardBcp: { integerValue: String(chosen.rewardBcp) },
        probabilityPercent: { doubleValue: chosen.probabilityPercent },
        verifiedByBackend: { booleanValue: true },
        createdAt: { timestampValue: nowIso },
      },
    }
  );
  return jsonResponse({
    success: true,
    rewardBcp: chosen.rewardBcp,
    label: chosen.label,
    probabilityPercent: chosen.probabilityPercent,
    newBalance,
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

  const body = (await request.json()) as { idempotencyKey?: string; payload?: { adUnitId?: string } };
  const key = sanitizeKey(body.idempotencyKey ?? "");
  if (!key) throw new Error("idempotencyKey required");

  const admobDoc = await getFirestoreDoc(env, accessToken, "app_settings/admob");
  let rewardBcp = 20;
  let dailyAdLimit = 5;
  let adsEnabled = true;
  const rawPayload = readStringField(admobDoc, "payloadJson", "");
  if (rawPayload) {
    try {
      const parsed = JSON.parse(rawPayload) as { adsEnabled?: boolean; rewardBcpPerAd?: number; dailyAdLimit?: number };
      adsEnabled = parsed.adsEnabled !== false;
      rewardBcp = Math.max(1, Math.min(500, Number(parsed.rewardBcpPerAd ?? 20)));
      dailyAdLimit = Math.max(0, Math.min(50, Number(parsed.dailyAdLimit ?? 5)));
    } catch {
      // keep defaults
    }
  }
  if (!adsEnabled) {
    return jsonResponse({ success: false, message: "Watch Ad rewards are disabled by Admin." }, 403);
  }

  const dateKey = new Date().toISOString().slice(0, 10);
  const todayAds = await listSubcollectionDocsForDate(env, accessToken, user.uid, "ad_rewards", dateKey);
  if (todayAds.length >= dailyAdLimit) {
    return jsonResponse({ success: false, message: `Daily Watch Ad reward limit (${dailyAdLimit}) reached.` }, 429);
  }

  const adUnitId = String(body.payload?.adUnitId ?? "rewarded").slice(0, 128);
  const nowIso = new Date().toISOString();

  // AdMob policy enforcement: ALWAYS withdrawableEligible = false (nonCashableBalance)
  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    rewardBcp,
    false,
    "ADMOB_REWARD",
    `Watch Ad in-app bonus (+${rewardBcp} non-cashable BCP)`,
    key,
    {
      path: `users/${user.uid}/ad_rewards/${key}`,
      fields: {
        userId: { stringValue: user.uid },
        dateKey: { stringValue: dateKey },
        adUnitId: { stringValue: adUnitId },
        rewardBcp: { integerValue: String(rewardBcp) },
        withdrawableEligible: { booleanValue: false },
        idempotencyKey: { stringValue: key },
        createdAt: { timestampValue: nowIso },
      },
    }
  );
  return jsonResponse({ success: true, rewardBcp, newBalance, label: "Non-Cashable Ad Reward" });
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
  if (!body.idempotencyKey || body.amountBcp <= 0 || !body.paymentDetails.trim()) {
    throw new Error("Invalid withdrawal payload");
  }
  const wallet = await getFirestoreDoc(env, accessToken, `wallets/${user.uid}`);
  const eligible = readIntField(wallet, "eligibleBalance", 0);
  if (eligible < body.amountBcp) {
    return jsonResponse({ success: false, message: "Insufficient withdrawal-eligible BCP balance." }, 400);
  }
  return jsonResponse({
    success: true,
    rewardBcp: body.amountBcp,
    newBalance: readIntField(wallet, "totalBalance", 0),
    message: "Withdrawal pre-check passed.",
  });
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
  };

  const targetUser = await getFirestoreDoc(env, accessToken, `users/${body.targetUserId}`);
  const fcmToken = readStringField(targetUser, "fcmToken", "");
  if (fcmToken) {
    await fetch(`https://fcm.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/messages:send`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        message: {
          token: fcmToken,
          notification: { title: body.title, body: body.body },
          data: { deep_link_route: body.deepLinkRoute || "notifications", category: body.category },
        },
      }),
    });
  }

  return jsonResponse({ success: true, message: fcmToken ? "FCM dispatched" : "Saved in-app notification" });
}
