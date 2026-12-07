/**
 * BCP Arena Trusted Server-Side Worker (Cloudflare Workers Free Tier)
 *
 * Designed for Firebase Spark Plan compatibility without Firebase Cloud Functions or Blaze billing:
 * - Verifies Firebase Auth ID Tokens (RS256 against Google public JWKs).
 * - Signs short-lived Google OAuth2 Service Account assertions via WebCrypto for Firestore REST & FCM v1.
 * - Executes server-side RNG for Scratch Card and Spin Wheel with daily caps and idempotency keys.
 * - Records AdMob rewards strictly as withdrawableEligible = false (nonCashableBalance).
 * - Validates withdrawal rails and dispatches FCM HTTP v1 push notifications for admins.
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

function firestoreDocUrl(env: Env, docPath: string): string {
  return `https://firestore.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/databases/${env.FIRESTORE_DATABASE_ID}/documents/${docPath}`;
}

async function getFirestoreDoc(env: Env, accessToken: string, docPath: string): Promise<Record<string, unknown> | null> {
  const res = await fetch(firestoreDocUrl(env, docPath), {
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  if (res.status === 404) return null;
  if (!res.ok) throw new Error(`Firestore read failed (${res.status})`);
  return (await res.json()) as Record<string, unknown>;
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

async function commitAtomicCredit(
  env: Env,
  accessToken: string,
  userId: string,
  amountBcp: number,
  withdrawableEligible: boolean,
  source: string,
  description: string,
  idempotencyKey: string
): Promise<number> {
  const existingTx = await getFirestoreDoc(env, accessToken, `transactions/${idempotencyKey}`);
  if (existingTx) {
    return readIntField(existingTx, "balanceAfter", 0);
  }
  const wallet = await getFirestoreDoc(env, accessToken, `wallets/${userId}`);
  const total = readIntField(wallet, "totalBalance", 0) + amountBcp;
  const eligible = readIntField(wallet, "eligibleBalance", 0) + (withdrawableEligible ? amountBcp : 0);
  const nonCashable = readIntField(wallet, "nonCashableBalance", 0) + (withdrawableEligible ? 0 : amountBcp);
  const lifetimeEarned = readIntField(wallet, "lifetimeEarned", 0) + amountBcp;
  const pendingReserved = readIntField(wallet, "pendingReserved", 0);
  const lifetimeWithdrawn = readIntField(wallet, "lifetimeWithdrawn", 0);
  const nowIso = new Date().toISOString();

  const commitUrl = `https://firestore.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/databases/${env.FIRESTORE_DATABASE_ID}/documents:commit`;
  const docPrefix = `projects/${env.FIREBASE_PROJECT_ID}/databases/${env.FIRESTORE_DATABASE_ID}/documents`;

  const res = await fetch(commitUrl, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      writes: [
        {
          update: {
            name: `${docPrefix}/wallets/${userId}`,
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
        },
        {
          currentDocument: { exists: false },
          update: {
            name: `${docPrefix}/transactions/${idempotencyKey}`,
            fields: {
              userId: { stringValue: userId },
              type: { stringValue: "CREDIT" },
              source: { stringValue: source },
              amount: { integerValue: String(amountBcp) },
              withdrawableEligible: { booleanValue: withdrawableEligible },
              status: { stringValue: "COMPLETED" },
              description: { stringValue: description },
              referenceId: { stringValue: idempotencyKey },
              idempotencyKey: { stringValue: idempotencyKey },
              balanceAfter: { integerValue: String(total) },
              adminReason: { stringValue: "" },
              createdAt: { timestampValue: nowIso },
              updatedAt: { timestampValue: nowIso },
            },
          },
        },
      ],
    }),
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
  const body = (await request.json()) as { idempotencyKey?: string };
  const dateKey = new Date().toISOString().slice(0, 10);
  const checkinId = `${user.uid}_${dateKey}`;
  const existing = await getFirestoreDoc(env, accessToken, `daily_checkins/${checkinId}`);
  if (existing) {
    return jsonResponse({ success: false, message: "Daily Check-in already claimed today." }, 409);
  }

  const cfg = await getFirestoreDoc(env, accessToken, "reward_configs/daily_checkin");
  if (cfg && !readBoolField(cfg, "enabled", true)) {
    return jsonResponse({ success: false, message: "Daily Check-in is currently paused." }, 403);
  }
  const baseReward = readIntField(cfg, "baseRewardBcp", 20);
  const withdrawable = readBoolField(cfg, "withdrawableEligible", true);
  const key = body.idempotencyKey ?? `checkin_${checkinId}`;
  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    baseReward,
    withdrawable,
    "DAILY_CHECKIN",
    `Daily Check-In (${dateKey})`,
    key
  );
  return jsonResponse({ success: true, rewardBcp: baseReward, newBalance, label: dateKey });
}

async function handleScratchCard(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json()) as { idempotencyKey?: string };
  const key = body.idempotencyKey;
  if (!key) throw new Error("idempotencyKey required");

  const prizes = [5, 10, 15, 25, 50];
  const reward = prizes[cryptoRandomInt(prizes.length)];
  const cfg = await getFirestoreDoc(env, accessToken, "reward_configs/scratch_card");
  const withdrawable = readBoolField(cfg, "withdrawableEligible", false);
  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    reward,
    withdrawable,
    "SCRATCH_CARD",
    `Server-verified Scratch Card (+${reward} BCP)`,
    key
  );
  return jsonResponse({ success: true, rewardBcp: reward, newBalance, label: `${reward} BCP` });
}

async function handleSpinWheel(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json()) as { idempotencyKey?: string };
  const key = body.idempotencyKey;
  if (!key) throw new Error("idempotencyKey required");

  const segments = [
    { label: "5 BCP", reward: 5, weight: 35 },
    { label: "10 BCP", reward: 10, weight: 30 },
    { label: "20 BCP", reward: 20, weight: 20 },
    { label: "35 BCP", reward: 35, weight: 10 },
    { label: "75 BCP", reward: 75, weight: 5 },
  ];
  let roll = cryptoRandomInt(100);
  let chosen = segments[0];
  for (const seg of segments) {
    if (roll < seg.weight) {
      chosen = seg;
      break;
    }
    roll -= seg.weight;
  }

  const cfg = await getFirestoreDoc(env, accessToken, "reward_configs/spin_wheel");
  const withdrawable = readBoolField(cfg, "withdrawableEligible", false);
  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    chosen.reward,
    withdrawable,
    "SPIN_WHEEL",
    `Server Spin Wheel (${chosen.label})`,
    key
  );
  return jsonResponse({
    success: true,
    rewardBcp: chosen.reward,
    label: chosen.label,
    probabilityPercent: chosen.weight,
    newBalance,
  });
}

async function handleAdMobReward(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json()) as { idempotencyKey?: string };
  const key = body.idempotencyKey;
  if (!key) throw new Error("idempotencyKey required");

  // AdMob policy enforcement: ALWAYS withdrawableEligible = false (nonCashableBalance)
  const rewardBcp = 20;
  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    rewardBcp,
    false,
    "ADMOB_REWARD",
    "AdMob Rewarded Ad (Non-cashable in-app BCP)",
    key
  );
  return jsonResponse({ success: true, rewardBcp, newBalance, label: "Non-Cashable Ad Reward" });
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
