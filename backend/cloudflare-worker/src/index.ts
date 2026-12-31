/**
 * BCP Arena Trusted Server-Side Worker (Cloudflare Workers Free Tier)
 *
 * - Verifies Firebase Auth ID Tokens (RS256 against Google public JWKs).
 * - Signs short-lived Google OAuth2 Service Account assertions via WebCrypto for Firestore REST & FCM v1.
 * - Executes atomic commits for Check-in, Scratch, Spin (exact weighted index), Watch Ad (AdMob + Unity),
 *   Tiered Ad Cooldowns (server clock enforced), Multi-level Referrals, Ludo Winner Ad Bonus, and Withdrawals.
 * - Enforces AdMob / Unity / Winner Ad Bonus / Ludo non-withdrawable compliance (withdrawableEligible = false ALWAYS).
 */

import {
  AdminPermissionArea,
  AdMobVerifierKey,
  ChampionClaimFrequency,
  ChampionDefinition,
  DEFAULT_DIAMOND_CONFIG,
  DEFAULT_WITHDRAWAL_RULES,
  DailyCounterState,
  DiamondConfig,
  FirestoreQueryError,
  FixedWithdrawalAmountConfig,
  SUPPORTED_WITHDRAWAL_METHODS,
  WithdrawalEligibilityConfig,
  WithdrawalEligibilityPeriod,
  WithdrawalRuleConfig,
  YOUTUBE_WATCH_SESSION_TTL_MS,
  advanceYouTubeWatchSession,
  aggregateEligibleBcpEarnings,
  allocateAllBcpWithdrawal,
  allocateBcpDebit,
  allocateDiamondBudgetLock,
  allocateDiamondCredit,
  allocateDiamondDebit,
  allocateDiamondRefund,
  buildAdminUserEarningsList,
  buildChampionClaimId,
  buildDataOnlyFcmMessage,
  buildDiamondWalletWrite,
  buildFirestoreQueryFailureError,
  buildHighBcpLeaderboard,
  buildLegacyChampionClaimId,
  buildMostReferLeaderboard,
  buildPendingAdRewardDocKey,
  buildTodayEarningLeaderboard,
  calculateBcpToDiamondConversion,
  calculateTaskBudgetLock,
  calculateUnusedTaskBudget,
  calculateWithdrawalBreakdown,
  canAdminRolePerform,
  canRestoreQuotaOnCancel,
  computeChampionPeriodKey,
  computeCheckinStreakAndReward,
  computeEligibilityWindowStartMs,
  computeUtcDateKey,
  decrementDailyQuotaForCancellation,
  evaluateAdminSubmissionReviewTransition,
  evaluateAndIncrementDailyQuota,
  evaluateChampionEligibility,
  evaluatePendingAdRewardTransition,
  evaluateRemainingQuotaCount,
  evaluateTaskEligibilityForClaim,
  evaluateVerifiedAdPayoutGate,
  evaluateWithdrawalCriteria,
  evaluateYouTubeWatchCompletion,
  executeDiamondCreditWithRetry,
  extractSubmissionIdFromCustomData,
  filterActiveChampionsForUser,
  isBoundSsvSubmissionValid,
  isCorsOriginAllowed,
  isEligibleVerifiedTaskRewardTx,
  isEligibleWithdrawalEarningTx,
  isNetworkVerifiedForTaskClaim,
  isNonWithdrawableSource,
  isSsvTimestampFresh,
  isSupportedWithdrawalMethod,
  isYouTubeViewsCategory,
  normalizeDiamondConfig,
  normalizeTaskCategories,
  paginateLeaderboardEntries,
  parseUnityS2sSid,
  requireVerifiedSsvForRewardedAd,
  resolveContestRule,
  resolveDiamondRewardForPlacement,
  resolveQuizRewardRule,
  sanitizeKey,
  selectScratchPrize,
  selectWeightedSpinSegment,
  validateAdNetworkForRewardPolicy,
  validateAutoTaskSubmission,
  validateFixedWithdrawalAmountSelection,
  validateOnlineLudoWin,
  validateReferralEligibility,
  validateRoomCancelRefund,
  validateRoomJoinEligibility,
  validateUserTaskCreatePayload,
  verifyAdMobSsvSignature,
  verifyMetaSsvToken,
  verifyUnityS2sSignature,
} from "./security";

export interface Env {
  FIREBASE_PROJECT_ID: string;
  FIREBASE_PROJECT_NUMBER?: string;
  FIRESTORE_DATABASE_ID: string;
  BOOTSTRAP_ADMIN_EMAIL: string;
  GOOGLE_CLIENT_EMAIL: string;
  GOOGLE_PRIVATE_KEY: string;
  ENFORCE_APP_CHECK?: string;
  ALLOWED_CORS_ORIGINS?: string;
  ALLOW_UNVERIFIED_AD_REWARDS?: string;
  UNITY_S2S_SECRET?: string;
  UNITY_S2S_ALGO?: string;
  META_SSV_TOKEN?: string;
}

function getSsvAvailability(env: Env): { unityS2sEnabled: boolean; metaSsvEnabled: boolean } {
  return {
    unityS2sEnabled: Boolean(env.UNITY_S2S_SECRET?.trim()),
    metaSsvEnabled: Boolean(env.META_SSV_TOKEN?.trim()),
  };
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
  ludoEnabled?: boolean;
  referralsEnabled?: boolean;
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
    const reqOrigin = request.headers.get("Origin");
    const cors = corsHeaders(reqOrigin, env.ALLOWED_CORS_ORIGINS);
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: cors });
    }

    const url = new URL(request.url);
    if (request.method === "GET" && url.pathname === "/health") {
      return jsonResponse({ status: "ok", service: "bcp-arena-worker", serverTimeMillis: Date.now() }, 200, cors);
    }

    if (request.method === "GET" && url.pathname === "/api/time") {
      const now = Date.now();
      return jsonResponse({ serverTimeMillis: now, dateKey: new Date(now).toISOString().slice(0, 10) }, 200, cors);
    }

    if (request.method === "GET" && url.pathname === "/api/admob/ssv") {
      return await handleAdMobSsvCallback(url, env);
    }

    if (request.method === "GET" && url.pathname === "/api/unity/ssv") {
      return await handleUnityS2sCallback(url, env);
    }

    if (request.method === "GET" && url.pathname === "/api/meta/ssv") {
      return await handleMetaSsvCallback(url, env);
    }

    try {
      const user = await verifyFirebaseBearerToken(request, env.FIREBASE_PROJECT_ID);
      await verifyAppCheckIfRequired(request, env);
      const isNotifyRoute = request.method === "POST" && url.pathname === "/api/admin/notify";
      const accessToken = await getGoogleAccessToken(env, isNotifyRoute);

      let res: Response;
      switch (`${request.method} ${url.pathname}`) {
        case "GET /api/ads/verification-status": {
          const avail = getSsvAvailability(env);
          res = jsonResponse({
            success: true,
            admob: true,
            unity: avail.unityS2sEnabled,
            meta: avail.metaSsvEnabled,
          });
          break;
        }
        case "POST /api/rewards/checkin":
          res = await handleDailyCheckin(request, env, accessToken, user);
          break;
        case "POST /api/rewards/scratch":
          res = await handleScratchCard(request, env, accessToken, user);
          break;
        case "POST /api/rewards/spin":
          res = await handleSpinWheel(request, env, accessToken, user);
          break;
        case "POST /api/rewards/admob":
          res = await handleAdMobReward(request, env, accessToken, user);
          break;
        case "POST /api/rewards/minigame":
          res = await handleMiniGameReward(request, env, accessToken, user);
          break;
        case "POST /api/rewards/quiz":
          res = await handleQuizQuestionReward(request, env, accessToken, user);
          break;
        case "POST /api/rewards/winner-ad-bonus":
          res = await handleWinnerAdBonus(request, env, accessToken, user);
          break;
        case "POST /api/rewards/pending/status":
          res = await handlePendingRewardStatus(request, env, accessToken, user);
          break;
        case "POST /api/tasks/submit-auto":
          res = await handleAutoTaskSubmit(request, env, accessToken, user);
          break;
        case "POST /api/tasks/claim":
          res = await handleTaskRewardClaim(request, env, accessToken, user);
          break;
        case "POST /api/tasks/youtube-view-claim":
          res = await handleYouTubeViewTaskClaim(request, env, accessToken, user);
          break;
        case "POST /api/tasks/youtube-watch/start":
          res = await handleYouTubeWatchStart(request, env, accessToken, user);
          break;
        case "POST /api/tasks/youtube-watch/heartbeat":
          res = await handleYouTubeWatchHeartbeat(request, env, accessToken, user);
          break;
        case "POST /api/tasks/youtube-watch/complete":
          res = await handleYouTubeWatchComplete(request, env, accessToken, user);
          break;
        case "POST /api/tasks/youtube-watch/cancel":
          res = await handleYouTubeWatchCancel(request, env, accessToken, user);
          break;
        case "POST /api/tasks/create-with-diamond":
          res = await handleCreateTaskWithDiamond(request, env, accessToken, user);
          break;
        case "GET /api/leaderboards":
          res = await handleLeaderboards(url, env, accessToken, user);
          break;
        case "POST /api/currency/convert-bcp-to-diamond":
          res = await handleConvertBcpToDiamond(request, env, accessToken, user);
          break;
        case "POST /api/currency/convert-diamond-to-bcp":
          res = jsonResponse(
            { success: false, message: "Diamonds are non-withdrawable and can never be converted into BCP." },
            403
          );
          break;
        case "GET /api/champions/progress":
          res = await handleChampionsProgress(env, accessToken, user);
          break;
        case "POST /api/champions/claim":
          res = await handleChampionClaim(request, env, accessToken, user);
          break;
        case "POST /api/ludo/local-win":
          res = await handleLocalBotWin(request, env, accessToken, user);
          break;
        case "POST /api/ludo/contest-entry":
          res = await handleContestEntryFee(request, env, accessToken, user);
          break;
        case "POST /api/ludo/create-room":
          res = await handleCreateLudoRoom(request, env, accessToken, user);
          break;
        case "POST /api/ludo/join-room":
          res = await handleJoinLudoRoom(request, env, accessToken, user);
          break;
        case "POST /api/ludo/cancel-room":
          res = await handleCancelLudoRoom(request, env, accessToken, user);
          break;
        case "POST /api/ludo/online-win":
          res = await handleOnlineLudoWin(request, env, accessToken, user);
          break;
        case "POST /api/referrals/apply":
          res = await handleReferralApply(request, env, accessToken, user);
          break;
        case "POST /api/referrals/claim":
          res = await handleMultiLevelReferralClaim(request, env, accessToken, user);
          break;
        case "GET /api/withdrawals/quota":
          res = await handleWithdrawalQuota(env, accessToken, user);
          break;
        case "GET /api/withdrawals/eligibility":
          res = await handleWithdrawalEligibility(env, accessToken, user);
          break;
        case "POST /api/withdrawals/request":
          res = await handleWithdrawalRequest(request, env, accessToken, user);
          break;
        case "POST /api/withdrawals/cancel":
          res = await handleWithdrawalCancel(request, env, accessToken, user);
          break;
        case "POST /api/admin/notify":
          res = await handleAdminNotify(request, env, accessToken, user);
          break;
        case "POST /api/admin/tasks/moderate":
          res = await handleAdminTaskModerate(request, env, accessToken, user);
          break;
        case "POST /api/admin/tasks/review-submission":
          res = await handleAdminReviewSubmission(request, env, accessToken, user);
          break;
        case "POST /api/admin/tasks/close":
          res = await handleAdminTaskClose(request, env, accessToken, user);
          break;
        case "POST /api/admin/champions/save":
          res = await handleAdminChampionSave(request, env, accessToken, user);
          break;
        case "POST /api/admin/champions/toggle":
          res = await handleAdminChampionToggle(request, env, accessToken, user);
          break;
        case "POST /api/admin/champions/delete":
          res = await handleAdminChampionDelete(request, env, accessToken, user);
          break;
        case "GET /api/admin/users/earnings":
          res = await handleAdminUserEarnings(url, env, accessToken, user);
          break;
        case "POST /api/admin/audit-log":
          res = await handleAdminAuditLog(request, env, accessToken, user);
          break;
        default:
          res = jsonResponse({ success: false, message: "Route not found" }, 404);
      }
      return attachCorsHeaders(res, cors);
    } catch (err) {
      if (err instanceof FirestoreQueryError) {
        return jsonResponse({ success: false, code: err.code, message: err.message }, err.status, cors);
      }
      const message = err instanceof Error ? err.message : "Unauthorized or internal error";
      const lower = message.toLowerCase();
      const status =
        lower.includes("missing bearer") ||
        lower.includes("expired firebase id token") ||
        lower.includes("malformed firebase id token") ||
        lower.includes("invalid firebase token") ||
        lower.includes("invalid token subject") ||
        lower.includes("firebase token signature")
          ? 401
          : lower.includes("app check") || lower.includes("admin privilege") || lower.includes("token")
            ? 403
            : lower.includes("unable to fetch")
              ? 502
              : lower.includes("conflict") || lower.includes("already") || lower.includes("concurrent")
                ? 409
                : 400;
      return jsonResponse({ success: false, message }, status, cors);
    }
  },
};

function corsHeaders(origin?: string | null, allowedOriginsCsv?: string): Record<string, string> {
  const allowed = isCorsOriginAllowed(origin, allowedOriginsCsv);
  const headers: Record<string, string> = {
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Authorization, X-Firebase-AppCheck",
  };
  if (allowed) {
    headers["Access-Control-Allow-Origin"] = allowed;
    headers["Vary"] = "Origin";
  }
  return headers;
}

function attachCorsHeaders(res: Response, cors: Record<string, string>): Response {
  const headers = new Headers(res.headers);
  for (const [k, v] of Object.entries(cors)) {
    headers.set(k, v);
  }
  return new Response(res.body, { status: res.status, statusText: res.statusText, headers });
}

function jsonResponse(payload: unknown, status = 200, cors: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { "Content-Type": "application/json", ...cors },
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
  if (payload.iat !== undefined && Number(payload.iat) > nowSec + 300) {
    throw new Error("Invalid Firebase token issued-at timestamp");
  }
  if (payload.aud !== projectId || payload.iss !== `https://securetoken.google.com/${projectId}`) {
    throw new Error("Invalid Firebase token audience or issuer");
  }
  const uid = String(payload.sub ?? "");
  if (!uid || uid.length > 128) throw new Error("Invalid token subject");

  const jwkRes = await fetch(JWK_ENDPOINT, { cf: { cacheTtl: 3600, cacheEverything: true } });
  if (!jwkRes.ok) throw new Error("Unable to fetch Firebase signing JWKS");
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
    base64UrlDecode(parts[2]) as BufferSource,
    new TextEncoder().encode(`${parts[0]}.${parts[1]}`)
  );
  if (!sigValid) throw new Error("Firebase token signature verification failed");

  return {
    uid,
    email: String(payload.email ?? ""),
    emailVerified: Boolean(payload.email_verified),
  };
}

const APP_CHECK_JWKS_ENDPOINT = "https://firebaseappcheck.googleapis.com/v1/jwks";
const ADMOB_VERIFIER_KEYS_ENDPOINT = "https://gstatic.com/admob/reward/verifier-keys.json";

async function verifyAppCheckIfRequired(request: Request, env: Env): Promise<void> {
  const token = request.headers.get("X-Firebase-AppCheck")?.trim() ?? "";
  const enforce = String(env.ENFORCE_APP_CHECK ?? "").toLowerCase() === "true";
  if (!token) {
    if (enforce) {
      throw new Error("Missing Firebase App Check token");
    }
    return;
  }
  const parts = token.split(".");
  if (parts.length !== 3) throw new Error("Malformed Firebase App Check token");

  const header = JSON.parse(new TextDecoder().decode(base64UrlDecode(parts[0]))) as { kid?: string; alg?: string; typ?: string };
  const payload = JSON.parse(new TextDecoder().decode(base64UrlDecode(parts[1]))) as Record<string, unknown>;
  if (header.alg !== "RS256" || !header.kid) {
    throw new Error("Unsupported App Check token algorithm");
  }
  const nowSec = Math.floor(Date.now() / 1000);
  if (Number(payload.exp ?? 0) <= nowSec) {
    throw new Error("Expired Firebase App Check token");
  }
  const projectNumber = (env.FIREBASE_PROJECT_NUMBER ?? "").trim();
  const audList = Array.isArray(payload.aud) ? payload.aud.map(String) : [String(payload.aud ?? "")];
  const validProjectRef = audList.some(
    (a) =>
      a === `projects/${env.FIREBASE_PROJECT_ID}` ||
      (projectNumber.length > 0 && a === `projects/${projectNumber}`)
  );
  if (!validProjectRef) {
    throw new Error("Invalid Firebase App Check token audience");
  }
  const iss = String(payload.iss ?? "");
  if (projectNumber.length > 0 && iss !== `https://firebaseappcheck.googleapis.com/${projectNumber}`) {
    throw new Error("Invalid Firebase App Check token issuer");
  }

  const jwkRes = await fetch(APP_CHECK_JWKS_ENDPOINT, { cf: { cacheTtl: 3600, cacheEverything: true } });
  if (!jwkRes.ok) throw new Error("Unable to fetch Firebase App Check JWKS");
  const jwkBody = (await jwkRes.json()) as { keys: JwkKey[] };
  const matchingKey = jwkBody.keys.find((k) => k.kid === header.kid);
  if (!matchingKey) throw new Error("App Check signing JWK not found");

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
    base64UrlDecode(parts[2]) as BufferSource,
    new TextEncoder().encode(`${parts[0]}.${parts[1]}`)
  );
  if (!sigValid) throw new Error("Firebase App Check signature verification failed");
}

async function getGoogleAccessToken(env: Env, includeMessaging = false): Promise<string> {
  if (!env.GOOGLE_CLIENT_EMAIL || !env.GOOGLE_PRIVATE_KEY) {
    throw new Error("Worker service account secrets are not configured");
  }
  const now = Math.floor(Date.now() / 1000);
  const scope = includeMessaging
    ? "https://www.googleapis.com/auth/datastore https://www.googleapis.com/auth/firebase.messaging"
    : "https://www.googleapis.com/auth/datastore";
  const header = base64UrlEncode(new TextEncoder().encode(JSON.stringify({ alg: "RS256", typ: "JWT" })));
  const claim = base64UrlEncode(
    new TextEncoder().encode(
      JSON.stringify({
        iss: env.GOOGLE_CLIENT_EMAIL,
        scope,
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
  if (!tokenRes.ok) {
    throw new Error(`Unable to fetch Google OAuth access token (${tokenRes.status})`);
  }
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
  if (!res.ok) {
    const errText = await res.text().catch(() => "");
    throw buildFirestoreQueryFailureError(subcollection, res.status, errText);
  }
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

function cryptoRandomUnit(): number {
  const arr = new Uint32Array(1);
  crypto.getRandomValues(arr);
  return arr[0] / 0x100000000;
}

async function resolveAndBuildSsvConsumeWrites(
  env: Env,
  accessToken: string,
  userUid: string,
  featureKey: string,
  rewardBcp: number,
  rawClaimId: string,
  rawSsvTxId: string,
  nowMs: number,
  nowIso: string,
  expectedNetwork: "ADMOB" | "UNITY" | "META" = "ADMOB"
): Promise<
  | { ok: true; ssvTxId: string; adClaimDocId: string; writes: Array<Record<string, unknown>> }
  | { ok: false; status: number; code?: string; message: string }
> {
  let ssvTxId = rawSsvTxId ? sanitizeKey(rawSsvTxId, 120) : "";
  const safeClaimKey = rawClaimId ? sanitizeKey(rawClaimId, 120) : "";
  if (!ssvTxId && safeClaimKey) {
    const indexDoc = await getFirestoreDoc(env, accessToken, `ssv_custom_claims/${safeClaimKey}`);
    if (!indexDoc) {
      return {
        ok: false,
        status: 409,
        code: "SSV_PENDING_OR_MISSING",
        message: `Ad completion has not been verified by ${expectedNetwork} yet. Please retry in a few seconds.`,
      };
    }
    ssvTxId = sanitizeKey(readStringField(indexDoc, "transactionId", ""), 120);
  }
  if (!ssvTxId) {
    return { ok: false, status: 403, message: `Server-verified ${expectedNetwork} SSV proof is required.` };
  }
  const ssvPath = `ssv_verifications/${ssvTxId}`;
  const ssvDoc = await getFirestoreDoc(env, accessToken, ssvPath);
  if (!ssvDoc) {
    return { ok: false, status: 403, message: "Verified SSV record does not exist." };
  }
  if (!readBoolField(ssvDoc, "verified", false)) {
    return { ok: false, status: 403, message: "SSV record is not cryptographically verified." };
  }
  const recordedNetwork = readStringField(ssvDoc, "adNetwork", "");
  if (recordedNetwork !== expectedNetwork) {
    return { ok: false, status: 403, message: `SSV record network mismatch (expected ${expectedNetwork}).` };
  }
  if (readStringField(ssvDoc, "userId", "") !== userUid) {
    return { ok: false, status: 403, message: "SSV verification user mismatch." };
  }
  if (readBoolField(ssvDoc, "consumed", false)) {
    return { ok: false, status: 409, message: "This verified ad claim has already been used." };
  }
  const receivedAtStr = readTimestampString(ssvDoc, "receivedAt");
  const receivedAtMs = receivedAtStr ? Date.parse(receivedAtStr) : 0;
  if (!receivedAtMs || !isSsvTimestampFresh(receivedAtMs, nowMs)) {
    return { ok: false, status: 403, message: "Ad verification expired. Please watch a new rewarded ad." };
  }
  const recordedClaimKey = sanitizeKey(readStringField(ssvDoc, "customClaimKey", ""), 120);
  if (safeClaimKey && recordedClaimKey && recordedClaimKey !== safeClaimKey) {
    return { ok: false, status: 403, message: "SSV verification claim key mismatch." };
  }
  const adClaimDocId = recordedClaimKey || sanitizeKey(ssvTxId, 120);
  const pendingSettleWrite = await buildPendingAdRewardSettleWriteIfExists(
    env,
    accessToken,
    userUid,
    safeClaimKey || recordedClaimKey,
    expectedNetwork,
    ssvTxId,
    rewardBcp,
    "",
    nowMs,
    nowIso
  );
  if (pendingSettleWrite && !pendingSettleWrite.ok) {
    return { ok: false, status: pendingSettleWrite.status, message: pendingSettleWrite.message };
  }
  const prefix = docPrefix(env);
  const writes: Array<Record<string, unknown>> = [
    {
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/ad_claims/${adClaimDocId}`,
        fields: {
          claimId: { stringValue: adClaimDocId },
          ssvTransactionId: { stringValue: ssvTxId },
          userId: { stringValue: userUid },
          adNetwork: { stringValue: expectedNetwork },
          featureKey: { stringValue: featureKey },
          rewardBcp: { integerValue: String(rewardBcp) },
          verifiedByServer: { booleanValue: true },
          createdAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: { updateTime: readUpdateTime(ssvDoc) },
      updateMask: { fieldPaths: ["consumed", "consumedByFeature", "consumedAt"] },
      update: {
        name: `${prefix}/${ssvPath}`,
        fields: {
          consumed: { booleanValue: true },
          consumedByFeature: { stringValue: featureKey },
          consumedAt: { timestampValue: nowIso },
        },
      },
    },
  ];
  if (pendingSettleWrite?.ok && pendingSettleWrite.write) {
    writes.push(pendingSettleWrite.write);
  }
  return {
    ok: true,
    ssvTxId,
    adClaimDocId,
    writes,
  };
}

const PENDING_AD_REWARD_TTL_MS = 24 * 60 * 60 * 1000;

async function buildPendingAdRewardSettleWriteIfExists(
  env: Env,
  accessToken: string,
  userUid: string,
  rawClaimKey: string,
  expectedNetwork: "ADMOB" | "UNITY" | "META",
  ssvTxId: string,
  rewardBcp: number,
  creditedTransactionId: string,
  nowMs: number,
  nowIso: string
): Promise<{ ok: true; write: Record<string, unknown> | null } | { ok: false; status: number; message: string }> {
  const pendingKey = buildPendingAdRewardDocKey(userUid, rawClaimKey);
  if (!pendingKey) return { ok: true, write: null };
  const pendingDoc = await getFirestoreDoc(env, accessToken, `pending_ad_rewards/${pendingKey}`);
  if (!pendingDoc) return { ok: true, write: null };

  const expiresAtStr = readTimestampString(pendingDoc, "expiresAt");
  const expiresAtMs = expiresAtStr ? Date.parse(expiresAtStr) : 0;
  const decision = evaluatePendingAdRewardTransition({
    status: readStringField(pendingDoc, "status", "PENDING"),
    recordUserId: readStringField(pendingDoc, "userId", ""),
    requesterUid: userUid,
    recordNetwork: readStringField(pendingDoc, "adNetwork", ""),
    expectedNetwork,
    expiresAtMs,
    nowMs,
    ssvArrived: true,
    ssvVerified: true,
    ssvFresh: true,
    ssvConsumed: false,
    ssvNetwork: expectedNetwork,
    ssvUserId: userUid,
  });
  if (decision.action === "ALREADY_CREDITED") {
    return { ok: false, status: 409, message: decision.message };
  }
  if (decision.action !== "SETTLE_TO_CREDITED") {
    return { ok: false, status: decision.status, message: decision.message };
  }
  const fields: Record<string, unknown> = {
    status: { stringValue: "CREDITED" },
    ssvTransactionId: { stringValue: ssvTxId },
    rewardBcp: { integerValue: String(rewardBcp) },
    verifiedAt: { timestampValue: nowIso },
    updatedAt: { timestampValue: nowIso },
  };
  const fieldPaths = ["status", "ssvTransactionId", "rewardBcp", "verifiedAt", "updatedAt"];
  if (creditedTransactionId) {
    fields.creditedTransactionId = { stringValue: creditedTransactionId };
    fieldPaths.push("creditedTransactionId");
  }
  return {
    ok: true,
    write: {
      currentDocument: { updateTime: readUpdateTime(pendingDoc) },
      updateMask: { fieldPaths },
      update: {
        name: `${docPrefix(env)}/pending_ad_rewards/${pendingKey}`,
        fields,
      },
    },
  };
}

async function respondPendingSsv(
  env: Env,
  accessToken: string,
  input: {
    userUid: string;
    featureKey: string;
    adNetwork: "ADMOB" | "UNITY" | "META";
    claimKey: string;
    expectedRewardBcp: number;
    withdrawableEligible: boolean;
    submissionId?: string;
    message?: string;
    nowMs: number;
    nowIso: string;
  }
): Promise<Response> {
  const safeClaimKey = sanitizeKey(input.claimKey, 120);
  const pendingKey = buildPendingAdRewardDocKey(input.userUid, safeClaimKey);
  if (pendingKey) {
    const expiresIso = new Date(input.nowMs + PENDING_AD_REWARD_TTL_MS).toISOString();
    const prefix = docPrefix(env);
    await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
      method: "POST",
      headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
      body: JSON.stringify({
        writes: [
          {
            currentDocument: { exists: false },
            update: {
              name: `${prefix}/pending_ad_rewards/${pendingKey}`,
              fields: {
                pendingId: { stringValue: pendingKey },
                userId: { stringValue: input.userUid },
                featureKey: { stringValue: sanitizeKey(input.featureKey, 60) },
                adNetwork: { stringValue: input.adNetwork },
                claimKey: { stringValue: safeClaimKey },
                submissionId: { stringValue: sanitizeKey(input.submissionId ?? "", 120) },
                expectedRewardBcp: { integerValue: String(Math.max(0, Math.floor(input.expectedRewardBcp))) },
                withdrawableEligible: { booleanValue: Boolean(input.withdrawableEligible) },
                status: { stringValue: "PENDING" },
                createdAt: { timestampValue: input.nowIso },
                expiresAt: { timestampValue: expiresIso },
                updatedAt: { timestampValue: input.nowIso },
              },
            },
          },
        ],
      }),
    }).catch(() => null); // 409 ALREADY_EXISTS is expected on polling retries
  }

  return jsonResponse(
    {
      success: false,
      pending: true,
      status: "PENDING",
      code: "SSV_PENDING_OR_MISSING",
      pendingId: pendingKey,
      adNetwork: input.adNetwork,
      message:
        input.message ??
        `Ad completion received. Waiting for ${input.adNetwork} server verification before crediting BCP Points.`,
    },
    202
  );
}

async function handlePendingRewardStatus(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json().catch(() => ({}))) as { pendingId?: string; claimId?: string };
  const pendingKey = sanitizeKey(
    body.pendingId || buildPendingAdRewardDocKey(user.uid, body.claimId ?? ""),
    120
  );
  if (!pendingKey) {
    return jsonResponse({ success: false, message: "pendingId or claimId is required." }, 400);
  }
  const pendingDoc = await getFirestoreDoc(env, accessToken, `pending_ad_rewards/${pendingKey}`);
  if (!pendingDoc) {
    return jsonResponse({ success: false, message: "Pending ad reward not found." }, 404);
  }
  if (readStringField(pendingDoc, "userId", "") !== user.uid) {
    return jsonResponse({ success: false, message: "Cross-user pending reward access is forbidden." }, 403);
  }

  let status = readStringField(pendingDoc, "status", "PENDING");
  const expiresAtStr = readTimestampString(pendingDoc, "expiresAt");
  const expiresAtMs = expiresAtStr ? Date.parse(expiresAtStr) : 0;
  const nowMs = Date.now();
  if (status === "PENDING" && expiresAtMs > 0 && nowMs > expiresAtMs) {
    status = "EXPIRED";
    const prefix = docPrefix(env);
    await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
      method: "POST",
      headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
      body: JSON.stringify({
        writes: [
          {
            currentDocument: { updateTime: readUpdateTime(pendingDoc) },
            updateMask: { fieldPaths: ["status", "updatedAt"] },
            update: {
              name: `${prefix}/pending_ad_rewards/${pendingKey}`,
              fields: {
                status: { stringValue: "EXPIRED" },
                updatedAt: { timestampValue: new Date(nowMs).toISOString() },
              },
            },
          },
        ],
      }),
    }).catch(() => null);
  }

  return jsonResponse({
    success: true,
    pendingId: pendingKey,
    status,
    adNetwork: readStringField(pendingDoc, "adNetwork", ""),
    featureKey: readStringField(pendingDoc, "featureKey", ""),
    rewardBcp: readIntField(pendingDoc, "rewardBcp", readIntField(pendingDoc, "expectedRewardBcp", 0)),
    creditedTransactionId: readStringField(pendingDoc, "creditedTransactionId", ""),
    expiresAt: expiresAtStr,
  });
}

function buildSingleUseUserAdClaimWrite(
  env: Env,
  userUid: string,
  claimId: string,
  featureKey: string,
  rewardBcp: number,
  nowIso: string
): Record<string, unknown> {
  const safeClaimId = sanitizeKey(claimId, 120);
  return {
    currentDocument: { exists: false },
    update: {
      name: `${docPrefix(env)}/users/${userUid}/ad_claims/${safeClaimId}`,
      fields: {
        userId: { stringValue: userUid },
        claimId: { stringValue: safeClaimId },
        featureKey: { stringValue: featureKey },
        rewardBcp: { integerValue: String(rewardBcp) },
        verifiedByServer: { booleanValue: false },
        createdAt: { timestampValue: nowIso },
      },
    },
  };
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
  sessionWrite?: { path: string; fields: Record<string, unknown> },
  auditMeta?: { ssvVerified?: boolean; verificationMode?: "SSV" | "CLIENT_CALLBACK" }
): Promise<number> {
  const safeKey = sanitizeKey(idempotencyKey);
  const txId = `tx_${safeKey}`;
  const effectiveWithdrawable = isNonWithdrawableSource(source) ? false : withdrawableEligible;

  const existingTx = await getFirestoreDoc(env, accessToken, `transactions/${txId}`);
  if (existingTx) {
    const owner = readStringField(existingTx, "userId", "");
    if (owner && owner !== userId) {
      throw new Error("Conflict: transaction key already belongs to another user");
    }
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
      currentDocument: wallet ? { updateTime: readUpdateTime(wallet) } : { exists: false },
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
          ...(auditMeta
            ? {
                ...(typeof auditMeta.ssvVerified === "boolean"
                  ? { ssvVerified: { booleanValue: auditMeta.ssvVerified } }
                  : {}),
                ...(auditMeta.verificationMode
                  ? { verificationMode: { stringValue: auditMeta.verificationMode } }
                  : {}),
              }
            : {}),
          createdAt: { timestampValue: nowIso },
          updatedAt: { timestampValue: nowIso },
        },
      },
    });

    if (userDoc) {
      const prevUserEarned = readIntField(userDoc, "totalBcpEarned", 0);
      writes.push({
        currentDocument: { updateTime: readUpdateTime(userDoc) },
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
  if (!res.ok) {
    const errText = await res.text().catch(() => "");
    if (res.status === 409 || errText.includes("ALREADY_EXISTS") || errText.includes("FAILED_PRECONDITION")) {
      throw new Error("Concurrent or duplicate reward claim conflict. Please refresh and try again.");
    }
    throw new Error(`Firestore atomic commit failed (${res.status})`);
  }
  return total;
}

async function readDiamondConfig(env: Env, accessToken: string): Promise<DiamondConfig> {
  const doc = await getFirestoreDoc(env, accessToken, "app_settings/diamond_config");
  const raw = readStringField(doc, "payloadJson", "");
  if (!raw) return normalizeDiamondConfig(DEFAULT_DIAMOND_CONFIG);
  try {
    return normalizeDiamondConfig(JSON.parse(raw) as Partial<DiamondConfig>);
  } catch {
    return normalizeDiamondConfig(DEFAULT_DIAMOND_CONFIG);
  }
}

async function creditDiamondsAfterBcpCommit(
  env: Env,
  accessToken: string,
  input: {
    userId: string;
    placementKey: string;
    source: string;
    referenceId: string;
    idempotencyKey: string;
    description: string;
    ssvVerified: boolean;
    adCompletionAccepted?: boolean;
    nowIso: string;
  }
): Promise<{ rewardDiamonds: number; newDiamondBalance: number }> {
  const allowCallbackCompletion = Boolean(input.adCompletionAccepted);
  if (!input.ssvVerified && !allowCallbackCompletion) {
    return { rewardDiamonds: 0, newDiamondBalance: 0 };
  }
  const safeKey = sanitizeKey(input.idempotencyKey, 120);
  const ledgerId = `dia_cr_${safeKey}`;
  const prefix = docPrefix(env);
  const commitUrl = `https://firestore.googleapis.com/v1/${prefix}:commit`;

  try {
    const config = await readDiamondConfig(env, accessToken);
    const rewardDiamonds = resolveDiamondRewardForPlacement(
      config,
      input.placementKey,
      input.ssvVerified,
      allowCallbackCompletion
    );
    if (rewardDiamonds <= 0) {
      return { rewardDiamonds: 0, newDiamondBalance: 0 };
    }

    const result = await executeDiamondCreditWithRetry({
      rewardDiamonds,
      readWalletAndLedger: async () => {
        const [walletDoc, existingLedger] = await Promise.all([
          getFirestoreDoc(env, accessToken, `diamond_wallets/${input.userId}`),
          getFirestoreDoc(env, accessToken, `diamond_ledger/${ledgerId}`),
        ]);
        return {
          walletDoc,
          existingLedger,
          currentBalance: readIntField(walletDoc, "balance", 0),
          lockedBalance: readIntField(walletDoc, "lockedBalance", 0),
          totalEarned: readIntField(walletDoc, "totalEarned", 0),
          totalSpent: readIntField(walletDoc, "totalSpent", 0),
          totalRefunded: readIntField(walletDoc, "totalRefunded", 0),
        };
      },
      commitCredit: async ({ walletDoc, next, credited }) => {
        const res = await fetch(commitUrl, {
          method: "POST",
          headers: {
            Authorization: `Bearer ${accessToken}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({
            writes: [
              buildDiamondWalletWrite({
                resourceName: `${prefix}/diamond_wallets/${input.userId}`,
                userId: input.userId,
                hasExistingDoc: Boolean(walletDoc),
                updateTime: walletDoc ? readUpdateTime(walletDoc) : undefined,
                next,
                nowIso: input.nowIso,
              }),
              {
                currentDocument: { exists: false },
                update: {
                  name: `${prefix}/diamond_ledger/${ledgerId}`,
                  fields: {
                    transactionId: { stringValue: ledgerId },
                    userId: { stringValue: input.userId },
                    type: { stringValue: "CREDIT" },
                    amount: { integerValue: String(credited) },
                    source: { stringValue: input.source },
                    referenceId: { stringValue: sanitizeKey(input.referenceId, 120) },
                    description: { stringValue: input.description.slice(0, 240) },
                    status: { stringValue: "COMPLETED" },
                    ssvVerified: { booleanValue: Boolean(input.ssvVerified) },
                    verificationMode: { stringValue: input.ssvVerified ? "SSV" : "CLIENT_CALLBACK" },
                    balanceAfter: { integerValue: String(next.balance) },
                    createdAt: { timestampValue: input.nowIso },
                  },
                },
              },
            ],
          }),
        });
        if (res.ok) return { ok: true, status: res.status };
        const errText = await res.text().catch(() => "");
        console.error("[diamond-credit-error]", input.placementKey, input.userId, res.status);
        return { ok: false, status: res.status, errText };
      },
      readFinalLedgerBalance: async () => {
        const finalLedger = await getFirestoreDoc(env, accessToken, `diamond_ledger/${ledgerId}`);
        return finalLedger ? readIntField(finalLedger, "balanceAfter", 0) : null;
      },
    });
    return {
      rewardDiamonds: result.rewardDiamonds,
      newDiamondBalance: result.newDiamondBalance,
    };
  } catch (err) {
    console.error("[diamond-credit-exception]", input.placementKey, input.userId, err);
  }
  return { rewardDiamonds: 0, newDiamondBalance: 0 };
}

async function reconcileMissingDiamondCredit(
  env: Env,
  accessToken: string,
  input: {
    userId: string;
    placementKey: string;
    source: string;
    referenceId: string;
    idempotencyKey: string;
    description: string;
    nowIso: string;
  }
): Promise<{ rewardDiamonds: number; newDiamondBalance: number; recovered: boolean }> {
  const safeKey = sanitizeKey(input.idempotencyKey, 120);
  const ledgerId = `dia_cr_${safeKey}`;
  const existingLedger = await getFirestoreDoc(env, accessToken, `diamond_ledger/${ledgerId}`);
  if (existingLedger) {
    return {
      rewardDiamonds: 0,
      newDiamondBalance: readIntField(existingLedger, "balanceAfter", 0),
      recovered: false,
    };
  }
  const config = await readDiamondConfig(env, accessToken);
  const rewardDiamonds = resolveDiamondRewardForPlacement(config, input.placementKey, true);
  if (rewardDiamonds <= 0) {
    return { rewardDiamonds: 0, newDiamondBalance: 0, recovered: false };
  }
  const prefix = docPrefix(env);
  const commitUrl = `https://firestore.googleapis.com/v1/${prefix}:commit`;
  const result = await executeDiamondCreditWithRetry({
    rewardDiamonds,
    readWalletAndLedger: async () => {
      const [walletDoc, ledgerDoc] = await Promise.all([
        getFirestoreDoc(env, accessToken, `diamond_wallets/${input.userId}`),
        getFirestoreDoc(env, accessToken, `diamond_ledger/${ledgerId}`),
      ]);
      return {
        walletDoc,
        existingLedger: ledgerDoc,
        currentBalance: readIntField(walletDoc, "balance", 0),
        lockedBalance: readIntField(walletDoc, "lockedBalance", 0),
        totalEarned: readIntField(walletDoc, "totalEarned", 0),
        totalSpent: readIntField(walletDoc, "totalSpent", 0),
        totalRefunded: readIntField(walletDoc, "totalRefunded", 0),
      };
    },
    commitCredit: async ({ walletDoc, next, credited }) => {
      const res = await fetch(commitUrl, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${accessToken}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          writes: [
            buildDiamondWalletWrite({
              resourceName: `${prefix}/diamond_wallets/${input.userId}`,
              userId: input.userId,
              hasExistingDoc: Boolean(walletDoc),
              updateTime: walletDoc ? readUpdateTime(walletDoc) : undefined,
              next,
              nowIso: input.nowIso,
            }),
            {
              currentDocument: { exists: false },
              update: {
                name: `${prefix}/diamond_ledger/${ledgerId}`,
                fields: {
                  transactionId: { stringValue: ledgerId },
                  userId: { stringValue: input.userId },
                  type: { stringValue: "CREDIT" },
                  amount: { integerValue: String(credited) },
                  source: { stringValue: input.source },
                  referenceId: { stringValue: sanitizeKey(input.referenceId, 120) },
                  description: { stringValue: input.description.slice(0, 240) },
                  status: { stringValue: "COMPLETED" },
                  balanceAfter: { integerValue: String(next.balance) },
                  createdAt: { timestampValue: input.nowIso },
                },
              },
            },
          ],
        }),
      });
      if (res.ok) return { ok: true, status: res.status };
      const errText = await res.text().catch(() => "");
      return { ok: false, status: res.status, errText };
    },
    readFinalLedgerBalance: async () => {
      const finalLedger = await getFirestoreDoc(env, accessToken, `diamond_ledger/${ledgerId}`);
      return finalLedger ? readIntField(finalLedger, "balanceAfter", 0) : null;
    },
  });
  return {
    rewardDiamonds: result.rewardDiamonds,
    newDiamondBalance: result.newDiamondBalance,
    recovered: result.rewardDiamonds > 0,
  };
}

async function refundDiamondTaskCreationOnce(
  env: Env,
  accessToken: string,
  input: {
    userId: string;
    fee: number;
    taskId: string;
    refundLedgerId: string;
    description: string;
    fallbackState: { balance: number; totalEarned: number; totalSpent: number; totalRefunded: number };
  }
): Promise<{ refunded: boolean; alreadyRefunded: boolean; balance: number }> {
  const prefix = docPrefix(env);
  const commitUrl = `https://firestore.googleapis.com/v1/${prefix}:commit`;
  const fee = Math.max(0, Math.floor(input.fee));
  if (fee <= 0) {
    return { refunded: false, alreadyRefunded: false, balance: input.fallbackState.balance };
  }

  for (let attempt = 0; attempt < 3; attempt++) {
    try {
      const [latestWallet, existingRefund] = await Promise.all([
        getFirestoreDoc(env, accessToken, `diamond_wallets/${input.userId}`),
        getFirestoreDoc(env, accessToken, `diamond_ledger/${input.refundLedgerId}`),
      ]);
      const currentBalance = readIntField(latestWallet, "balance", input.fallbackState.balance);
      if (existingRefund) {
        return {
          refunded: true,
          alreadyRefunded: true,
          balance: readIntField(existingRefund, "balanceAfter", currentBalance),
        };
      }
      const refund = allocateDiamondRefund(
        {
          balance: currentBalance,
          lockedBalance: readIntField(latestWallet, "lockedBalance", 0),
          totalEarned: readIntField(latestWallet, "totalEarned", input.fallbackState.totalEarned),
          totalSpent: readIntField(latestWallet, "totalSpent", input.fallbackState.totalSpent),
          totalRefunded: readIntField(latestWallet, "totalRefunded", input.fallbackState.totalRefunded),
        },
        fee
      );
      if (!refund.ok) {
        return { refunded: false, alreadyRefunded: false, balance: currentBalance };
      }
      const refundIso = new Date().toISOString();
      const refundRes = await fetch(commitUrl, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${accessToken}`,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          writes: [
            buildDiamondWalletWrite({
              resourceName: `${prefix}/diamond_wallets/${input.userId}`,
              userId: input.userId,
              hasExistingDoc: Boolean(latestWallet),
              updateTime: latestWallet ? readUpdateTime(latestWallet) : undefined,
              next: refund.next,
              nowIso: refundIso,
            }),
            {
              currentDocument: { exists: false },
              update: {
                name: `${prefix}/diamond_ledger/${input.refundLedgerId}`,
                fields: {
                  transactionId: { stringValue: input.refundLedgerId },
                  userId: { stringValue: input.userId },
                  type: { stringValue: "REFUND" },
                  amount: { integerValue: String(fee) },
                  source: { stringValue: "TASK_CREATION_REFUND" },
                  referenceId: { stringValue: input.taskId },
                  description: { stringValue: input.description.slice(0, 240) },
                  status: { stringValue: "COMPLETED" },
                  balanceAfter: { integerValue: String(refund.next.balance) },
                  createdAt: { timestampValue: refundIso },
                },
              },
            },
          ],
        }),
      });
      if (refundRes.ok) {
        return { refunded: true, alreadyRefunded: false, balance: refund.next.balance };
      }
      const errText = await refundRes.text().catch(() => "");
      if (refundRes.status === 409 || errText.includes("ALREADY_EXISTS") || errText.includes("FAILED_PRECONDITION")) {
        continue;
      }
      return { refunded: false, alreadyRefunded: false, balance: currentBalance };
    } catch {
      if (attempt === 2) break;
    }
  }
  return { refunded: false, alreadyRefunded: false, balance: input.fallbackState.balance };
}

async function handleCreateTaskWithDiamond(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json().catch(() => ({}))) as {
    idempotencyKey?: string;
    payload?: {
      title?: string;
      description?: string;
      instructions?: string;
      category?: string;
      rewardBcp?: number;
      requiredParticipants?: number;
      diamondCostPerParticipant?: number;
      externalUrl?: string;
      isYoutubeTask?: boolean;
      requiresScreenshot?: boolean;
      requiresText?: boolean;
      requiresReference?: boolean;
      requiresUrl?: boolean;
    };
  };
  const safeKey = sanitizeKey(body.idempotencyKey ?? "", 80);
  if (!safeKey || safeKey.length < 8) {
    return jsonResponse({ success: false, message: "A valid idempotencyKey is required." }, 400);
  }
  const taskId = `utask_${safeKey}`;
  const debitLedgerId = `dia_db_${safeKey}`;
  const refundLedgerId = `dia_rf_${safeKey}`;

  const [existingDebit, existingTask, existingRefund] = await Promise.all([
    getFirestoreDoc(env, accessToken, `diamond_ledger/${debitLedgerId}`),
    getFirestoreDoc(env, accessToken, `tasks/${taskId}`),
    getFirestoreDoc(env, accessToken, `diamond_ledger/${refundLedgerId}`),
  ]);
  if (existingDebit) {
    const owner = readStringField(existingDebit, "userId", "");
    if (owner && owner !== user.uid) {
      return jsonResponse({ success: false, message: "Idempotency key conflict." }, 409);
    }
    if (existingTask) {
      const feePaid = readIntField(existingDebit, "amount", 0);
      const walletDoc = await getFirestoreDoc(env, accessToken, `diamond_wallets/${user.uid}`);
      return jsonResponse({
        success: true,
        alreadyProcessed: true,
        taskId,
        diamondFeePaid: feePaid,
        diamondBudgetLocked: readIntField(existingTask, "diamondBudgetLocked", feePaid),
        moderationStatus: readStringField(existingTask, "moderationStatus", "PENDING_REVIEW"),
        newDiamondBalance: readIntField(walletDoc, "balance", 0),
        message: "Task already submitted with this request.",
      });
    }
    if (existingRefund) {
      return jsonResponse({
        success: false,
        refunded: true,
        message: "Previous attempt failed and Diamonds were already refunded. Please submit again.",
      }, 409);
    }
    // Debit succeeded earlier, but task creation did not complete and no refund was recorded yet.
    const priorFee = readIntField(existingDebit, "amount", 0);
    const refundRes = await refundDiamondTaskCreationOnce(env, accessToken, {
      userId: user.uid,
      fee: priorFee,
      taskId,
      refundLedgerId,
      description: `Auto-refund: incomplete previous task creation (${taskId})`,
      fallbackState: { balance: 0, totalEarned: 0, totalSpent: priorFee, totalRefunded: 0 },
    });
    return jsonResponse({
      success: false,
      refunded: refundRes.refunded,
      newDiamondBalance: refundRes.balance,
      message: refundRes.refunded
        ? `Previous task creation did not complete. ${priorFee} Diamonds have been refunded.`
        : "Previous task creation is awaiting refund reconciliation. Please contact support if unresolved.",
    }, 409);
  }

  const [config, categoriesDoc] = await Promise.all([
    readDiamondConfig(env, accessToken),
    getFirestoreDoc(env, accessToken, "app_settings/task_categories"),
  ]);
  if (!config.enabled) {
    return jsonResponse({ success: false, message: "Diamond task creation is currently paused by Admin." }, 403);
  }
  const categoryConfigs = normalizeTaskCategories(
    readStringField(categoriesDoc, "payloadJson", ""),
    config.defaultTaskRewardBcp ?? 20
  );

  const validated = validateUserTaskCreatePayload(body.payload, {
    allowAdminRewardOverride: false,
    serverRewardBcp: config.defaultTaskRewardBcp ?? 20,
    categoryConfigs,
  });
  if (!validated.ok) {
    return jsonResponse({ success: false, message: validated.message }, validated.status);
  }

  const budgetCalc = calculateTaskBudgetLock({
    requiredParticipants: validated.task.requiredParticipants,
    diamondCostPerParticipant: validated.task.diamondCostPerParticipant,
    legacyFlatFeeDiamonds: config.taskCreationFeeDiamonds,
  });
  const fee = budgetCalc.totalBudgetLocked;

  const walletDoc = await getFirestoreDoc(env, accessToken, `diamond_wallets/${user.uid}`);
  const prevState = {
    balance: readIntField(walletDoc, "balance", 0),
    lockedBalance: readIntField(walletDoc, "lockedBalance", 0),
    totalEarned: readIntField(walletDoc, "totalEarned", 0),
    totalSpent: readIntField(walletDoc, "totalSpent", 0),
    totalRefunded: readIntField(walletDoc, "totalRefunded", 0),
  };
  const lockRes = allocateDiamondBudgetLock(prevState, fee);
  if (!lockRes.ok) {
    return jsonResponse({ success: false, message: lockRes.message }, lockRes.status);
  }

  const nowMs = Date.now();
  const nowIso = new Date(nowMs).toISOString();
  const prefix = docPrefix(env);
  const commitUrl = `https://firestore.googleapis.com/v1/${prefix}:commit`;

  // Step A: Atomically lock the full Diamond budget BEFORE creating the task. Zero BCP touched.
  const debitRes = await fetch(commitUrl, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      writes: [
        {
          currentDocument: walletDoc ? { updateTime: readUpdateTime(walletDoc) } : { exists: false },
          update: {
            name: `${prefix}/diamond_wallets/${user.uid}`,
            fields: {
              userId: { stringValue: user.uid },
              balance: { integerValue: String(lockRes.next.balance) },
              lockedBalance: { integerValue: String(lockRes.next.lockedBalance ?? fee) },
              totalEarned: { integerValue: String(lockRes.next.totalEarned) },
              totalSpent: { integerValue: String(lockRes.next.totalSpent) },
              totalRefunded: { integerValue: String(lockRes.next.totalRefunded) },
              updatedAt: { timestampValue: nowIso },
            },
          },
        },
        {
          currentDocument: { exists: false },
          update: {
            name: `${prefix}/diamond_ledger/${debitLedgerId}`,
            fields: {
              transactionId: { stringValue: debitLedgerId },
              userId: { stringValue: user.uid },
              type: { stringValue: "DEBIT" },
              amount: { integerValue: String(fee) },
              source: { stringValue: "TASK_BUDGET_LOCK" },
              referenceId: { stringValue: taskId },
              description: {
                stringValue: `Locked ${fee} Diamonds for ${validated.task.requiredParticipants} participant(s): ${validated.task.title}`.slice(0, 240),
              },
              status: { stringValue: "COMPLETED" },
              balanceAfter: { integerValue: String(lockRes.next.balance) },
              createdAt: { timestampValue: nowIso },
            },
          },
        },
      ],
    }),
  });
  if (!debitRes.ok) {
    const errText = await debitRes.text().catch(() => "");
    if (debitRes.status === 409 || errText.includes("ALREADY_EXISTS") || errText.includes("FAILED_PRECONDITION")) {
      return jsonResponse({ success: false, message: "Diamond balance changed or duplicate request. Please retry." }, 409);
    }
    return jsonResponse({ success: false, message: `Diamond budget lock failed (${debitRes.status}).` }, 500);
  }

  // Step B: Create the task in PENDING_REVIEW moderation state. If creation fails, auto-refund once.
  let taskCreated = false;
  try {
    const createRes = await fetch(commitUrl, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        writes: [
          {
            currentDocument: { exists: false },
            update: {
              name: `${prefix}/tasks/${taskId}`,
              fields: {
                title: { stringValue: validated.task.title },
                description: { stringValue: validated.task.description },
                instructions: { stringValue: validated.task.instructions },
                category: { stringValue: validated.task.category },
                categoryKey: { stringValue: validated.task.categoryKey },
                proofMode: { stringValue: validated.task.proofMode },
                autoViewSeconds: { integerValue: String(validated.task.autoViewSeconds) },
                rewardBcp: { integerValue: String(validated.task.rewardBcp) },
                externalUrl: { stringValue: validated.task.externalUrl },
                requiresScreenshot: { booleanValue: validated.task.requiresScreenshot },
                requiresText: { booleanValue: validated.task.requiresText },
                requiresReference: { booleanValue: validated.task.requiresReference },
                requiresUrl: { booleanValue: validated.task.requiresUrl },
                withdrawableEligible: { booleanValue: false },
                verificationMode: { stringValue: validated.task.proofMode === "AUTO_VIEW_60S" ? "AUTO_VIEW_60S" : "MANUAL" },
                active: { booleanValue: false },
                moderationStatus: { stringValue: "PENDING_REVIEW" },
                rejectionReason: { stringValue: "" },
                paidWithDiamonds: { booleanValue: true },
                createdByUserId: { stringValue: user.uid },
                diamondFeePaid: { integerValue: String(fee) },
                requiredParticipants: { integerValue: String(validated.task.requiredParticipants) },
                completedParticipants: { integerValue: "0" },
                diamondBudgetLocked: { integerValue: String(fee) },
                diamondBudgetSettled: { integerValue: "0" },
                diamondBudgetRefunded: { integerValue: "0" },
                diamondCostPerParticipant: { integerValue: String(budgetCalc.costPerParticipant) },
                isYoutubeTask: { booleanValue: validated.task.isYoutubeTask },
                youtubeVideoId: { stringValue: validated.task.youtubeVideoId },
                createdAt: { timestampValue: nowIso },
                updatedAt: { timestampValue: nowIso },
              },
            },
          },
        ],
      }),
    });
    taskCreated = createRes.ok;
  } catch {
    taskCreated = false;
  }

  if (!taskCreated) {
    // Step C: Exact single-use auto-refund on task creation failure.
    const refundRes = await refundDiamondTaskCreationOnce(env, accessToken, {
      userId: user.uid,
      fee,
      taskId,
      refundLedgerId,
      description: `Auto-refund: task creation failed (${validated.task.title})`,
      fallbackState: lockRes.next,
    });
    return jsonResponse({
      success: false,
      refunded: refundRes.refunded,
      newDiamondBalance: refundRes.balance,
      message: refundRes.refunded
        ? `Task creation failed. ${fee} Diamonds were automatically refunded.`
        : "Task creation failed. Refund reconciliation required.",
    }, 500);
  }

  return jsonResponse({
    success: true,
    taskId,
    diamondFeePaid: fee,
    diamondBudgetLocked: fee,
    costPerParticipant: budgetCalc.costPerParticipant,
    requiredParticipants: validated.task.requiredParticipants,
    category: validated.task.category,
    categoryKey: validated.task.categoryKey,
    proofMode: validated.task.proofMode,
    autoViewSeconds: validated.task.autoViewSeconds,
    moderationStatus: "PENDING_REVIEW",
    isYoutubeTask: validated.task.isYoutubeTask,
    youtubeVideoId: validated.task.youtubeVideoId,
    newDiamondBalance: lockRes.next.balance,
    serverTimeMillis: nowMs,
    message: `Task submitted for Admin review! ${fee} Diamonds locked from your balance.`,
  });
}

async function commitAtomicDebit(
  env: Env,
  accessToken: string,
  userId: string,
  amountBcp: number,
  type: string,
  source: string,
  description: string,
  idempotencyKey: string,
  referenceId?: string
): Promise<number> {
  const safeKey = sanitizeKey(idempotencyKey, 120);
  const txId = `tx_${safeKey}`;

  const existingTx = await getFirestoreDoc(env, accessToken, `transactions/${txId}`);
  if (existingTx) {
    const owner = readStringField(existingTx, "userId", "");
    if (owner && owner !== userId) {
      throw new Error("Conflict: transaction key already belongs to another user");
    }
    return readIntField(existingTx, "balanceAfter", 0);
  }

  const wallet = await getFirestoreDoc(env, accessToken, `wallets/${userId}`);
  const prevEligible = readIntField(wallet, "eligibleBalance", 0);
  const prevNonCashable = readIntField(wallet, "nonCashableBalance", 0);
  const allocRes = allocateBcpDebit(prevEligible, prevNonCashable, amountBcp);
  if (!allocRes.ok) {
    throw new Error(allocRes.message);
  }
  const alloc = allocRes.allocation;
  const nowIso = new Date().toISOString();
  const prefix = docPrefix(env);

  const writes: Array<Record<string, unknown>> = [
    {
      currentDocument: wallet ? { updateTime: readUpdateTime(wallet) } : { exists: false },
      update: {
        name: `${prefix}/wallets/${userId}`,
        fields: {
          userId: { stringValue: userId },
          totalBalance: { integerValue: String(alloc.newTotal) },
          eligibleBalance: { integerValue: String(alloc.newEligible) },
          nonCashableBalance: { integerValue: String(alloc.newNonCashable) },
          gamePointsBalance: { integerValue: String(readIntField(wallet, "gamePointsBalance", 0)) },
          pendingReserved: { integerValue: String(readIntField(wallet, "pendingReserved", 0)) },
          lifetimeEarned: { integerValue: String(readIntField(wallet, "lifetimeEarned", 0)) },
          lifetimeWithdrawn: { integerValue: String(readIntField(wallet, "lifetimeWithdrawn", 0)) },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/transactions/${txId}`,
        fields: {
          userId: { stringValue: userId },
          type: { stringValue: type },
          source: { stringValue: source },
          amount: { integerValue: String(Math.floor(amountBcp)) },
          withdrawableEligible: { booleanValue: false },
          currencyBucket: { stringValue: "BCP" },
          status: { stringValue: "COMPLETED" },
          description: { stringValue: description.slice(0, 240) },
          referenceId: { stringValue: (referenceId ?? safeKey).slice(0, 128) },
          idempotencyKey: { stringValue: safeKey },
          balanceAfter: { integerValue: String(alloc.newTotal) },
          amountFromEligible: { integerValue: String(alloc.fromEligible) },
          amountFromNonCashable: { integerValue: String(alloc.fromNonCashable) },
          createdAt: { timestampValue: nowIso },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
  ];

  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ writes }),
  });

  if (!commitRes.ok) {
    const errText = await commitRes.text().catch(() => "");
    if (commitRes.status === 409 || errText.includes("ALREADY_EXISTS") || errText.includes("FAILED_PRECONDITION")) {
      throw new Error("Conflict: concurrent wallet debit detected, please retry");
    }
    throw new Error(`Debit commit failed (${commitRes.status})`);
  }
  return alloc.newTotal;
}

async function readGameContestsDoc(
  env: Env,
  accessToken: string
): Promise<Record<string, unknown> | null> {
  // Canonical Android path is app_settings/contests; check legacy app_settings/game_contests only if missing.
  const canonical = await getFirestoreDoc(env, accessToken, "app_settings/contests");
  if (canonical) return canonical;
  return await getFirestoreDoc(env, accessToken, "app_settings/game_contests");
}

function parseContestsList(
  doc: Record<string, unknown> | null
): Array<{
  id?: string;
  title?: string;
  enabled?: boolean;
  entryFeeBcp?: number;
  winningPrizeBcp?: number;
  winnerAdBonusBcp?: number;
}> {
  const raw = readStringField(doc, "payloadJson", "");
  if (!raw) return [];
  try {
    const parsed = JSON.parse(raw) as {
      contests?: Array<{
        id?: string;
        title?: string;
        enabled?: boolean;
        entryFeeBcp?: number;
        winningPrizeBcp?: number;
        winnerAdBonusBcp?: number;
      }>;
    };
    return Array.isArray(parsed.contests) ? parsed.contests : [];
  } catch {
    return [];
  }
}

async function handleAutoTaskSubmit(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const appCfg = await readAppConfig(env, accessToken);
  if (appCfg.maintenanceMode) {
    return jsonResponse({ success: false, message: "Tasks are temporarily paused for maintenance." }, 403);
  }

  const body = (await request.json()) as {
    idempotencyKey?: string;
    payload?: {
      taskId?: string;
      answerText?: string;
      referenceNumber?: string;
      proofUrl?: string;
    };
  };
  const taskId = sanitizeKey(body.payload?.taskId ?? "", 100);
  if (!taskId) {
    return jsonResponse({ success: false, message: "taskId is required." }, 400);
  }

  const subId = sanitizeKey(`auto_${user.uid}_${taskId}`, 120);
  const idemKey = sanitizeKey(`task_auto_${user.uid}_${taskId}`, 120);
  const claimTxDocId = `tx_${idemKey}`;

  const [taskDoc, existingSub, userDoc, refSettingsDoc] = await Promise.all([
    getFirestoreDoc(env, accessToken, `tasks/${taskId}`),
    getFirestoreDoc(env, accessToken, `task_submissions/${subId}`),
    getFirestoreDoc(env, accessToken, `users/${user.uid}`),
    getFirestoreDoc(env, accessToken, "app_settings/referral"),
  ]);

  if (existingSub) {
    const existingTx = await getFirestoreDoc(env, accessToken, `transactions/${claimTxDocId}`);
    return jsonResponse(
      {
        success: false,
        code: "ALREADY_CLAIMED",
        newBalance: existingTx ? readIntField(existingTx, "balanceAfter", 0) : 0,
        message: "Task reward already claimed.",
      },
      409
    );
  }

  const validation = validateAutoTaskSubmission({
    exists: taskDoc !== null,
    active: readBoolField(taskDoc, "active", false),
    verificationMode: readStringField(taskDoc, "verificationMode", "MANUAL"),
    rewardBcp: readIntField(taskDoc, "rewardBcp", 0),
    withdrawableEligible: readBoolField(taskDoc, "withdrawableEligible", false),
    title: readStringField(taskDoc, "title", "Auto Task"),
  });
  if (!validation.ok) {
    return jsonResponse({ success: false, message: validation.message }, validation.status);
  }

  const nowMs = Date.now();
  const nowIso = new Date(nowMs).toISOString();
  const trimmedAnswer = String(body.payload?.answerText ?? "").trim().slice(0, 1000);
  const trimmedRef = String(body.payload?.referenceNumber ?? "").trim().slice(0, 120);
  const trimmedProof = String(body.payload?.proofUrl ?? "").trim().slice(0, 150000);
  const prefix = docPrefix(env);

  // Set status to CLAIMED immediately after crediting so /api/tasks/claim can never double-credit.
  const subFields: Record<string, unknown> = {
    userId: { stringValue: user.uid },
    taskId: { stringValue: taskId },
    taskTitle: { stringValue: validation.title },
    rewardBcp: { integerValue: String(validation.rewardBcp) },
    withdrawableEligible: { booleanValue: validation.withdrawableEligible },
    verificationMode: { stringValue: "AUTOMATIC" },
    answerText: { stringValue: trimmedAnswer },
    status: { stringValue: "CLAIMED" },
    reviewNote: { stringValue: "Auto-verified and credited by server" },
    reviewedBy: { stringValue: "AUTOMATIC" },
    claimTransactionId: { stringValue: claimTxDocId },
    claimedAt: { timestampValue: nowIso },
    createdAt: { timestampValue: nowIso },
    updatedAt: { timestampValue: nowIso },
  };
  if (trimmedRef) subFields.referenceNumber = { stringValue: trimmedRef };
  if (trimmedProof) subFields.proofUrl = { stringValue: trimmedProof };

  const extraWrites: Array<Record<string, unknown>> = [];
  // Optional idempotent upline commission entries when referral chain exists.
  const chain = readStringArrayField(userDoc, "referralChain");
  const rawRefSettings = readStringField(refSettingsDoc, "payloadJson", "");
  if (chain.length > 0 && rawRefSettings && validation.rewardBcp > 0) {
    try {
      const refParsed = JSON.parse(rawRefSettings) as {
        enabled?: boolean;
        commissionEnabled?: boolean;
        rewardWithdrawableEligible?: boolean;
        commissionLevels?: Array<{ level?: number; percent?: number; enabled?: boolean }>;
      };
      if (refParsed.enabled !== false && refParsed.commissionEnabled && Array.isArray(refParsed.commissionLevels)) {
        const referredName = readStringField(userDoc, "displayName", "Student").slice(0, 80);
        const refCodeRaw = readStringField(userDoc, "referredByCode", readStringField(userDoc, "referralCode", "COMM"));
        const refCode = refCodeRaw.length >= 4 ? refCodeRaw.slice(0, 32) : "COMM";
        for (const rule of refParsed.commissionLevels) {
          const level = Math.floor(Number(rule.level ?? 0));
          const pct = Number(rule.percent ?? 0);
          if (!rule.enabled || level < 1 || level > 10 || !Number.isFinite(pct) || pct <= 0) continue;
          const ancestorUid = chain[level - 1];
          if (!ancestorUid || ancestorUid === user.uid) continue;
          const commBcp = Math.floor((validation.rewardBcp * Math.min(50, pct)) / 100);
          if (commBcp <= 0) continue;
          const payoutId = sanitizeKey(`comm_${idemKey}_L${level}`, 120);
          extraWrites.push({
            currentDocument: { exists: false },
            update: {
              name: `${prefix}/referral_payouts/${payoutId}`,
              fields: {
                referrerUserId: { stringValue: ancestorUid },
                referredUserId: { stringValue: user.uid },
                referredUserName: { stringValue: referredName },
                referralCode: { stringValue: refCode },
                level: { integerValue: String(level) },
                referrerRewardBcp: { integerValue: String(commBcp) },
                refereeRewardBcp: { integerValue: "0" },
                withdrawableEligible: { booleanValue: Boolean(refParsed.rewardWithdrawableEligible) },
                status: { stringValue: "PENDING_REFERRER_CLAIM" },
                createdAt: { timestampValue: nowIso },
              },
            },
          });
        }
      }
    } catch {
      // Skip malformed referral settings safely.
    }
  }

  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    validation.rewardBcp,
    validation.withdrawableEligible,
    "TASK_REWARD",
    `Task completed: ${validation.title}`,
    idemKey,
    extraWrites,
    {
      path: `task_submissions/${subId}`,
      fields: subFields,
    }
  );

  return jsonResponse({
    success: true,
    rewardBcp: validation.rewardBcp,
    newBalance,
    claimTransactionId: claimTxDocId,
    label: validation.title,
    serverTimeMillis: nowMs,
    message: "Task verified and reward credited.",
  });
}

async function handleLocalBotWin(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const appCfg = await readAppConfig(env, accessToken);
  if (appCfg.maintenanceMode || appCfg.ludoEnabled === false) {
    return jsonResponse({ success: false, message: "Game section is currently disabled by Admin." }, 403);
  }

  const body = (await request.json()) as {
    idempotencyKey?: string;
    payload?: { contestId?: string; matchSessionId?: string };
  };
  const contestId = sanitizeKey(body.payload?.contestId ?? "", 80);
  const matchSessionId = sanitizeKey(body.payload?.matchSessionId ?? "", 80);
  if (!contestId || !matchSessionId) {
    return jsonResponse({ success: false, message: "contestId and matchSessionId are required." }, 400);
  }

  const contestsDoc = await readGameContestsDoc(env, accessToken);
  const rule = resolveContestRule(parseContestsList(contestsDoc), contestId);
  if (!rule) {
    return jsonResponse({ success: false, message: "Contest not found or currently disabled." }, 404);
  }
  if (rule.winningPrizeBcp <= 0) {
    return jsonResponse({ success: true, rewardBcp: 0, serverTimeMillis: Date.now() });
  }

  const nowMs = Date.now();
  const dateKey = computeUtcDateKey(nowMs);
  const nowIso = new Date(nowMs).toISOString();
  const claimId = sanitizeKey(`bot_win_${user.uid}_${matchSessionId}`, 120);

  const [existingClaim, todayClaims] = await Promise.all([
    getFirestoreDoc(env, accessToken, `users/${user.uid}/ludo_claims/${claimId}`),
    listSubcollectionDocsForDate(env, accessToken, user.uid, "ludo_claims", dateKey),
  ]);
  if (existingClaim) {
    return jsonResponse({ success: false, message: "Match victory reward already claimed." }, 409);
  }
  const maxDailyBotWins = 30;
  if (todayClaims.length >= maxDailyBotWins) {
    return jsonResponse({ success: false, message: `Daily game victory reward limit (${maxDailyBotWins}) reached.` }, 429);
  }

  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    rule.winningPrizeBcp,
    false, // LUDO_MATCH is always non-cashable bucket
    "LUDO_MATCH",
    `Game Victory: ${rule.title} (+${rule.winningPrizeBcp} BCP)`,
    claimId,
    [],
    {
      path: `users/${user.uid}/ludo_claims/${claimId}`,
      fields: {
        userId: { stringValue: user.uid },
        claimType: { stringValue: "LOCAL_BOT_WIN" },
        contestId: { stringValue: rule.id },
        matchSessionId: { stringValue: matchSessionId },
        dateKey: { stringValue: dateKey },
        rewardBcp: { integerValue: String(rule.winningPrizeBcp) },
        createdAt: { timestampValue: nowIso },
      },
    }
  );

  return jsonResponse({
    success: true,
    rewardBcp: rule.winningPrizeBcp,
    newBalance,
    label: rule.title,
    serverTimeMillis: nowMs,
  });
}

async function handleContestEntryFee(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const appCfg = await readAppConfig(env, accessToken);
  if (appCfg.maintenanceMode || appCfg.ludoEnabled === false) {
    return jsonResponse({ success: false, message: "Game section is currently disabled by Admin." }, 403);
  }

  const body = (await request.json()) as {
    idempotencyKey?: string;
    payload?: { contestId?: string; roomId?: string; sessionKey?: string };
  };
  const contestId = sanitizeKey(body.payload?.contestId ?? "", 80);
  const roomId = sanitizeKey(body.payload?.roomId ?? "", 80);
  const sessionKey = sanitizeKey(body.payload?.sessionKey || body.idempotencyKey || "", 60);
  if (!sessionKey) {
    return jsonResponse({ success: false, message: "sessionKey is required." }, 400);
  }

  let entryFeeBcp = 0;
  let description = "Game contest entry";
  let refId = contestId || roomId || sessionKey;

  if (roomId) {
    const roomDoc = await getFirestoreDoc(env, accessToken, `ludo_rooms/${roomId}`);
    if (!roomDoc) return jsonResponse({ success: false, message: "Match room not found." }, 404);
    if (readBoolField(roomDoc, "freePlay", false)) {
      return jsonResponse({ success: true, rewardBcp: 0, newBalance: 0, serverTimeMillis: Date.now() });
    }
    const status = readStringField(roomDoc, "status", "");
    if (status !== "WAITING") {
      return jsonResponse({ success: false, message: "Room is no longer accepting new entries." }, 409);
    }
    const playerUids = readStringArrayField(roomDoc, "playerUids");
    if (playerUids.includes(user.uid)) {
      return jsonResponse({ success: true, rewardBcp: 0, newBalance: 0, serverTimeMillis: Date.now() });
    }
    entryFeeBcp = Math.max(0, Math.min(100_000, readIntField(roomDoc, "entryFeeBcp", 0)));
    const roomCode = readStringField(roomDoc, "roomCode", roomId);
    description = `Joined Game contest ${roomCode} (${entryFeeBcp} BCP)`;
    refId = roomId;
  } else if (contestId) {
    const contestsDoc = await readGameContestsDoc(env, accessToken);
    const rule = resolveContestRule(parseContestsList(contestsDoc), contestId);
    if (!rule) {
      return jsonResponse({ success: false, message: "Contest not found or currently disabled." }, 404);
    }
    entryFeeBcp = rule.entryFeeBcp;
    description = `Game contest entry: ${rule.title} (-${entryFeeBcp} BCP)`;
    refId = rule.id;
  } else {
    return jsonResponse({ success: false, message: "contestId or roomId is required." }, 400);
  }

  if (entryFeeBcp <= 0) {
    return jsonResponse({ success: true, rewardBcp: 0, serverTimeMillis: Date.now() });
  }

  const idemKey = sanitizeKey(`contest_entry_${user.uid}_${refId}_${sessionKey}`, 120);
  const newBalance = await commitAtomicDebit(
    env,
    accessToken,
    user.uid,
    entryFeeBcp,
    "LUDO_ENTRY",
    "LUDO_MATCH",
    description,
    idemKey,
    refId
  );

  return jsonResponse({
    success: true,
    rewardBcp: entryFeeBcp,
    newBalance,
    serverTimeMillis: Date.now(),
    message: "Contest entry fee settled atomically.",
  });
}

function generateRoomCode(): string {
  const chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const bytes = new Uint8Array(6);
  crypto.getRandomValues(bytes);
  let out = "";
  for (let i = 0; i < bytes.length; i++) out += chars[bytes[i] % chars.length];
  return out;
}

async function handleCreateLudoRoom(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const appCfg = await readAppConfig(env, accessToken);
  if (appCfg.maintenanceMode || appCfg.ludoEnabled === false) {
    return jsonResponse({ success: false, message: "Ludo is currently disabled by Admin." }, 403);
  }

  const body = (await request.json().catch(() => ({}))) as {
    displayName?: string;
    mode?: string;
    visibility?: string;
    freePlay?: boolean;
    contestId?: string;
    idempotencyKey?: string;
  };
  const modeRaw = String(body.mode ?? "TWO_PLAYER").trim().toUpperCase();
  const mode = modeRaw === "THREE_PLAYER" || modeRaw === "FOUR_PLAYER" ? modeRaw : "TWO_PLAYER";
  const visibility = String(body.visibility ?? "PUBLIC").trim().toUpperCase() === "PRIVATE" ? "PRIVATE" : "PUBLIC";
  const displayName = String(body.displayName ?? "Player").trim().slice(0, 40) || "Player";
  const requestedFreePlay = Boolean(body.freePlay);
  const contestId = sanitizeKey(body.contestId ?? "", 80);

  let effectiveFee = 0;
  let effectiveReward = 0;
  let effectiveAdBonus = 0;
  let contestTitle = "";
  let isFreePlay = requestedFreePlay;

  if (!requestedFreePlay) {
    if (!contestId) {
      return jsonResponse({ success: false, message: "A valid contestId is required for paid rooms." }, 400);
    }
    const contestsDoc = await readGameContestsDoc(env, accessToken);
    const rule = resolveContestRule(parseContestsList(contestsDoc), contestId);
    if (!rule) {
      return jsonResponse({ success: false, message: "Contest not found or currently disabled." }, 404);
    }
    effectiveFee = rule.entryFeeBcp;
    effectiveReward = rule.winningPrizeBcp;
    effectiveAdBonus = rule.winnerAdBonusBcp;
    contestTitle = rule.title;
    isFreePlay = effectiveFee === 0;
  }

  const safeIdem = sanitizeKey(body.idempotencyKey ?? "", 60);
  const roomId = safeIdem
    ? sanitizeKey(`room_${safeIdem}`, 80)
    : `room_${crypto.randomUUID().replace(/-/g, "").slice(0, 12)}`;
  const existingRoom = await getFirestoreDoc(env, accessToken, `ludo_rooms/${roomId}`);
  if (existingRoom) {
    if (readStringField(existingRoom, "hostUserId", "") !== user.uid) {
      return jsonResponse({ success: false, message: "Room ID already exists." }, 409);
    }
    const walletDoc = await getFirestoreDoc(env, accessToken, `wallets/${user.uid}`);
    return jsonResponse({
      success: true,
      roomId,
      roomCode: readStringField(existingRoom, "roomCode", ""),
      status: readStringField(existingRoom, "status", "WAITING"),
      newBalance: readIntField(walletDoc, "totalBalance", 0),
      message: "Room already created.",
    });
  }

  const roomCode = generateRoomCode();
  const initialTokens = JSON.stringify({ [user.uid]: [-1, -1, -1, -1] });
  const nowIso = new Date().toISOString();
  const prefix = docPrefix(env);
  const writes: Array<Record<string, unknown>> = [];
  let newBalance = 0;

  if (effectiveFee > 0) {
    const wallet = await getFirestoreDoc(env, accessToken, `wallets/${user.uid}`);
    const allocRes = allocateBcpDebit(
      readIntField(wallet, "eligibleBalance", 0),
      readIntField(wallet, "nonCashableBalance", 0),
      effectiveFee
    );
    if (!allocRes.ok) {
      return jsonResponse({ success: false, message: allocRes.message }, allocRes.status);
    }
    const alloc = allocRes.allocation;
    newBalance = alloc.newTotal;
    const entryTxKey = sanitizeKey(`ludo_entry_${roomId}_${user.uid}`, 120);
    writes.push(
      {
        currentDocument: wallet ? { updateTime: readUpdateTime(wallet) } : { exists: false },
        update: {
          name: `${prefix}/wallets/${user.uid}`,
          fields: {
            userId: { stringValue: user.uid },
            totalBalance: { integerValue: String(alloc.newTotal) },
            eligibleBalance: { integerValue: String(alloc.newEligible) },
            nonCashableBalance: { integerValue: String(alloc.newNonCashable) },
            gamePointsBalance: { integerValue: String(readIntField(wallet, "gamePointsBalance", 0)) },
            pendingReserved: { integerValue: String(readIntField(wallet, "pendingReserved", 0)) },
            lifetimeEarned: { integerValue: String(readIntField(wallet, "lifetimeEarned", 0)) },
            lifetimeWithdrawn: { integerValue: String(readIntField(wallet, "lifetimeWithdrawn", 0)) },
            updatedAt: { timestampValue: nowIso },
          },
        },
      },
      {
        currentDocument: { exists: false },
        update: {
          name: `${prefix}/transactions/tx_${entryTxKey}`,
          fields: {
            userId: { stringValue: user.uid },
            type: { stringValue: "LUDO_ENTRY" },
            source: { stringValue: "LUDO_MATCH" },
            amount: { integerValue: String(effectiveFee) },
            withdrawableEligible: { booleanValue: false },
            currencyBucket: { stringValue: "BCP" },
            status: { stringValue: "COMPLETED" },
            description: { stringValue: `Created Game contest ${roomCode} (-${effectiveFee} BCP)`.slice(0, 240) },
            referenceId: { stringValue: roomId },
            idempotencyKey: { stringValue: entryTxKey },
            balanceAfter: { integerValue: String(alloc.newTotal) },
            amountFromEligible: { integerValue: String(alloc.fromEligible) },
            amountFromNonCashable: { integerValue: String(alloc.fromNonCashable) },
            createdAt: { timestampValue: nowIso },
            updatedAt: { timestampValue: nowIso },
          },
        },
      }
    );
  }

  const roomFields: Record<string, unknown> = {
    roomCode: { stringValue: roomCode },
    hostUserId: { stringValue: user.uid },
    mode: { stringValue: mode },
    visibility: { stringValue: visibility },
    entryFeeBcp: { integerValue: String(effectiveFee) },
    rewardBcp: { integerValue: String(effectiveReward) },
    winnerAdBonusBcp: { integerValue: String(Math.min(500, effectiveAdBonus)) },
    winnerAdBonusClaimed: { booleanValue: false },
    freePlay: { booleanValue: isFreePlay },
    status: { stringValue: "WAITING" },
    playerUids: { arrayValue: { values: [{ stringValue: user.uid }] } },
    playerNames: { mapValue: { fields: { [user.uid]: { stringValue: displayName } } } },
    currentTurnIndex: { integerValue: "0" },
    lastDiceValue: { integerValue: "0" },
    awaitingMove: { booleanValue: false },
    consecutiveSixes: { integerValue: "0" },
    tokensJson: { stringValue: initialTokens },
    createdAt: { timestampValue: nowIso },
    updatedAt: { timestampValue: nowIso },
  };
  if (contestId) roomFields.contestId = { stringValue: contestId };
  if (contestTitle) roomFields.contestTitle = { stringValue: contestTitle.slice(0, 120) };

  writes.push({
    currentDocument: { exists: false },
    update: {
      name: `${prefix}/ludo_rooms/${roomId}`,
      fields: roomFields,
    },
  });

  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({ writes }),
  });
  if (!commitRes.ok) {
    const errText = await commitRes.text().catch(() => "");
    if (commitRes.status === 409 || errText.includes("ALREADY_EXISTS") || errText.includes("FAILED_PRECONDITION")) {
      return jsonResponse({ success: false, message: "Concurrent wallet update or duplicate room. Please retry." }, 409);
    }
    return jsonResponse({ success: false, message: `Room creation commit failed (${commitRes.status})` }, 500);
  }

  return jsonResponse({
    success: true,
    roomId,
    roomCode,
    status: "WAITING",
    newBalance,
    entryFeeBcp: effectiveFee,
    rewardBcp: effectiveReward,
    serverTimeMillis: Date.now(),
    message: "Match room created atomically.",
  });
}

async function handleJoinLudoRoom(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json().catch(() => ({}))) as {
    roomId?: string;
    displayName?: string;
  };
  const roomId = sanitizeKey(body.roomId ?? "", 100);
  if (!roomId) {
    return jsonResponse({ success: false, message: "roomId is required." }, 400);
  }
  const displayName = String(body.displayName ?? "Player").trim().slice(0, 40) || "Player";

  const roomDoc = await getFirestoreDoc(env, accessToken, `ludo_rooms/${roomId}`);
  const currentUids = readStringArrayField(roomDoc, "playerUids");
  const mode = readStringField(roomDoc, "mode", "TWO_PLAYER");
  const eligibility = validateRoomJoinEligibility({
    exists: roomDoc !== null,
    status: readStringField(roomDoc, "status", ""),
    mode,
    playerUids: currentUids,
    requesterUid: user.uid,
  });
  if (!eligibility.ok) {
    return jsonResponse({ success: false, message: eligibility.message }, eligibility.status);
  }
  if (eligibility.alreadyJoined) {
    const wallet = await getFirestoreDoc(env, accessToken, `wallets/${user.uid}`);
    return jsonResponse({
      success: true,
      roomId,
      roomCode: readStringField(roomDoc, "roomCode", roomId),
      status: eligibility.nextStatus,
      newBalance: readIntField(wallet, "totalBalance", 0),
      message: "Already joined this room.",
    });
  }

  const isFreePlay = readBoolField(roomDoc, "freePlay", false);
  const entryFeeBcp = isFreePlay ? 0 : Math.max(0, Math.min(100_000, readIntField(roomDoc, "entryFeeBcp", 0)));
  const roomCode = readStringField(roomDoc, "roomCode", roomId);
  const updatedUids = [...currentUids, user.uid];

  const existingNamesMap: Record<string, { stringValue: string }> = {};
  const rawNamesObj = (roomDoc?.fields as Record<string, { mapValue?: { fields?: Record<string, { stringValue?: string }> } }> | undefined)
    ?.playerNames?.mapValue?.fields ?? {};
  for (const [k, v] of Object.entries(rawNamesObj)) {
    if (v?.stringValue) existingNamesMap[k] = { stringValue: v.stringValue };
  }
  existingNamesMap[user.uid] = { stringValue: displayName };

  let tokensObj: Record<string, number[]> = {};
  try {
    const parsed = JSON.parse(readStringField(roomDoc, "tokensJson", "{}")) as Record<string, number[]>;
    if (parsed && typeof parsed === "object") tokensObj = parsed;
  } catch {
    tokensObj = {};
  }
  for (const uid of updatedUids) {
    if (!Array.isArray(tokensObj[uid]) || tokensObj[uid].length !== 4) {
      tokensObj[uid] = [-1, -1, -1, -1];
    }
  }

  const nowIso = new Date().toISOString();
  const prefix = docPrefix(env);
  const writes: Array<Record<string, unknown>> = [];
  let newBalance = 0;

  if (entryFeeBcp > 0) {
    const wallet = await getFirestoreDoc(env, accessToken, `wallets/${user.uid}`);
    const allocRes = allocateBcpDebit(
      readIntField(wallet, "eligibleBalance", 0),
      readIntField(wallet, "nonCashableBalance", 0),
      entryFeeBcp
    );
    if (!allocRes.ok) {
      return jsonResponse({ success: false, message: allocRes.message }, allocRes.status);
    }
    const alloc = allocRes.allocation;
    newBalance = alloc.newTotal;
    const entryTxKey = sanitizeKey(`ludo_entry_${roomId}_${user.uid}`, 120);
    writes.push(
      {
        currentDocument: wallet ? { updateTime: readUpdateTime(wallet) } : { exists: false },
        update: {
          name: `${prefix}/wallets/${user.uid}`,
          fields: {
            userId: { stringValue: user.uid },
            totalBalance: { integerValue: String(alloc.newTotal) },
            eligibleBalance: { integerValue: String(alloc.newEligible) },
            nonCashableBalance: { integerValue: String(alloc.newNonCashable) },
            gamePointsBalance: { integerValue: String(readIntField(wallet, "gamePointsBalance", 0)) },
            pendingReserved: { integerValue: String(readIntField(wallet, "pendingReserved", 0)) },
            lifetimeEarned: { integerValue: String(readIntField(wallet, "lifetimeEarned", 0)) },
            lifetimeWithdrawn: { integerValue: String(readIntField(wallet, "lifetimeWithdrawn", 0)) },
            updatedAt: { timestampValue: nowIso },
          },
        },
      },
      {
        currentDocument: { exists: false },
        update: {
          name: `${prefix}/transactions/tx_${entryTxKey}`,
          fields: {
            userId: { stringValue: user.uid },
            type: { stringValue: "LUDO_ENTRY" },
            source: { stringValue: "LUDO_MATCH" },
            amount: { integerValue: String(entryFeeBcp) },
            withdrawableEligible: { booleanValue: false },
            currencyBucket: { stringValue: "BCP" },
            status: { stringValue: "COMPLETED" },
            description: { stringValue: `Joined Game contest ${roomCode} (-${entryFeeBcp} BCP)`.slice(0, 240) },
            referenceId: { stringValue: roomId },
            idempotencyKey: { stringValue: entryTxKey },
            balanceAfter: { integerValue: String(alloc.newTotal) },
            amountFromEligible: { integerValue: String(alloc.fromEligible) },
            amountFromNonCashable: { integerValue: String(alloc.fromNonCashable) },
            createdAt: { timestampValue: nowIso },
            updatedAt: { timestampValue: nowIso },
          },
        },
      }
    );
  }

  writes.push({
    currentDocument: { updateTime: readUpdateTime(roomDoc) },
    updateMask: { fieldPaths: ["playerUids", "playerNames", "tokensJson", "status", "updatedAt"] },
    update: {
      name: `${prefix}/ludo_rooms/${roomId}`,
      fields: {
        playerUids: { arrayValue: { values: updatedUids.map((u) => ({ stringValue: u })) } },
        playerNames: { mapValue: { fields: existingNamesMap } },
        tokensJson: { stringValue: JSON.stringify(tokensObj) },
        status: { stringValue: eligibility.nextStatus },
        updatedAt: { timestampValue: nowIso },
      },
    },
  });

  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({ writes }),
  });
  if (!commitRes.ok) {
    const errText = await commitRes.text().catch(() => "");
    if (commitRes.status === 409 || errText.includes("ALREADY_EXISTS") || errText.includes("FAILED_PRECONDITION")) {
      return jsonResponse({ success: false, message: "Room state changed concurrently. Please refresh and retry." }, 409);
    }
    return jsonResponse({ success: false, message: `Join room commit failed (${commitRes.status})` }, 500);
  }

  return jsonResponse({
    success: true,
    roomId,
    roomCode,
    status: eligibility.nextStatus,
    newBalance,
    serverTimeMillis: Date.now(),
    message: "Joined room atomically.",
  });
}

async function handleCancelLudoRoom(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json().catch(() => ({}))) as { roomId?: string };
  const roomId = sanitizeKey(body.roomId ?? "", 100);
  if (!roomId) {
    return jsonResponse({ success: false, message: "roomId is required." }, 400);
  }

  const [roomDoc, adminDoc] = await Promise.all([
    getFirestoreDoc(env, accessToken, `ludo_rooms/${roomId}`),
    getFirestoreDoc(env, accessToken, `admins/${user.uid}`),
  ]);
  const isAdmin =
    (user.emailVerified && user.email.toLowerCase() === env.BOOTSTRAP_ADMIN_EMAIL.toLowerCase()) ||
    (adminDoc !== null && readBoolField(adminDoc, "active", false));

  const check = validateRoomCancelRefund({
    exists: roomDoc !== null,
    status: readStringField(roomDoc, "status", ""),
    hostUserId: readStringField(roomDoc, "hostUserId", ""),
    requesterUid: user.uid,
    isAdmin,
    freePlay: readBoolField(roomDoc, "freePlay", false),
    entryFeeBcp: readIntField(roomDoc, "entryFeeBcp", 0),
    playerUids: readStringArrayField(roomDoc, "playerUids"),
  });
  if (!check.ok) {
    return jsonResponse({ success: false, message: check.message }, check.status);
  }

  const nowIso = new Date().toISOString();
  const prefix = docPrefix(env);
  const roomCode = readStringField(roomDoc, "roomCode", roomId);
  const writes: Array<Record<string, unknown>> = [
    {
      currentDocument: { updateTime: readUpdateTime(roomDoc) },
      updateMask: { fieldPaths: ["status", "cancelledAt", "cancelledBy", "updatedAt"] },
      update: {
        name: `${prefix}/ludo_rooms/${roomId}`,
        fields: {
          status: { stringValue: "CANCELLED" },
          cancelledAt: { timestampValue: nowIso },
          cancelledBy: { stringValue: user.uid },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
  ];

  let refundedCount = 0;
  for (const targetUid of check.refundTargets) {
    const entryTxKey = sanitizeKey(`ludo_entry_${roomId}_${targetUid}`, 120);
    const refundTxKey = sanitizeKey(`ludo_refund_${roomId}_${targetUid}`, 120);
    const [walletDoc, entryTxDoc, existingRefundDoc] = await Promise.all([
      getFirestoreDoc(env, accessToken, `wallets/${targetUid}`),
      getFirestoreDoc(env, accessToken, `transactions/tx_${entryTxKey}`),
      getFirestoreDoc(env, accessToken, `transactions/tx_${refundTxKey}`),
    ]);
    if (existingRefundDoc) continue;

    let fromEligible = readIntField(entryTxDoc, "amountFromEligible", -1);
    let fromNonCashable = readIntField(entryTxDoc, "amountFromNonCashable", -1);
    if (fromEligible < 0 || fromNonCashable < 0 || fromEligible + fromNonCashable !== check.entryFeeBcp) {
      fromEligible = 0;
      fromNonCashable = check.entryFeeBcp;
    }

    const nextEligible = readIntField(walletDoc, "eligibleBalance", 0) + fromEligible;
    const nextNonCashable = readIntField(walletDoc, "nonCashableBalance", 0) + fromNonCashable;
    const nextTotal = nextEligible + nextNonCashable;

    writes.push(
      {
        currentDocument: walletDoc ? { updateTime: readUpdateTime(walletDoc) } : { exists: false },
        update: {
          name: `${prefix}/wallets/${targetUid}`,
          fields: {
            userId: { stringValue: targetUid },
            totalBalance: { integerValue: String(nextTotal) },
            eligibleBalance: { integerValue: String(nextEligible) },
            nonCashableBalance: { integerValue: String(nextNonCashable) },
            gamePointsBalance: { integerValue: String(readIntField(walletDoc, "gamePointsBalance", 0)) },
            pendingReserved: { integerValue: String(readIntField(walletDoc, "pendingReserved", 0)) },
            lifetimeEarned: { integerValue: String(readIntField(walletDoc, "lifetimeEarned", 0)) },
            lifetimeWithdrawn: { integerValue: String(readIntField(walletDoc, "lifetimeWithdrawn", 0)) },
            updatedAt: { timestampValue: nowIso },
          },
        },
      },
      {
        currentDocument: { exists: false },
        update: {
          name: `${prefix}/transactions/tx_${refundTxKey}`,
          fields: {
            userId: { stringValue: targetUid },
            type: { stringValue: "LUDO_REFUND" },
            source: { stringValue: "LUDO_MATCH" },
            amount: { integerValue: String(check.entryFeeBcp) },
            withdrawableEligible: { booleanValue: fromEligible > 0 },
            currencyBucket: { stringValue: "BCP" },
            status: { stringValue: "COMPLETED" },
            description: { stringValue: `Refunded cancelled room ${roomCode} (+${check.entryFeeBcp} BCP)`.slice(0, 240) },
            referenceId: { stringValue: roomId },
            idempotencyKey: { stringValue: refundTxKey },
            balanceAfter: { integerValue: String(nextTotal) },
            amountFromEligible: { integerValue: String(fromEligible) },
            amountFromNonCashable: { integerValue: String(fromNonCashable) },
            createdAt: { timestampValue: nowIso },
            updatedAt: { timestampValue: nowIso },
          },
        },
      }
    );
    refundedCount++;
  }

  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({ writes }),
  });
  if (!commitRes.ok) {
    const errText = await commitRes.text().catch(() => "");
    if (commitRes.status === 409 || errText.includes("ALREADY_EXISTS") || errText.includes("FAILED_PRECONDITION")) {
      return jsonResponse({ success: false, message: "Room state changed concurrently. Please refresh." }, 409);
    }
    return jsonResponse({ success: false, message: `Cancel room commit failed (${commitRes.status})` }, 500);
  }

  return jsonResponse({
    success: true,
    roomId,
    roomCode,
    status: "CANCELLED",
    refundedCount,
    serverTimeMillis: Date.now(),
    message: refundedCount > 0 ? "Room cancelled and entry fees refunded." : "Room cancelled.",
  });
}

async function handleOnlineLudoWin(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json()) as {
    idempotencyKey?: string;
    payload?: { roomId?: string };
  };
  const roomId = sanitizeKey(body.payload?.roomId ?? "", 100);
  if (!roomId) {
    return jsonResponse({ success: false, message: "roomId is required." }, 400);
  }

  const roomDoc = await getFirestoreDoc(env, accessToken, `ludo_rooms/${roomId}`);
  const playerUids = readStringArrayField(roomDoc, "playerUids");
  const contestId = readStringField(roomDoc, "contestId", "");
  let serverContestRewardBcp: number | null = null;
  if (roomDoc && contestId) {
    const contestsDoc = await readGameContestsDoc(env, accessToken);
    const rule = resolveContestRule(parseContestsList(contestsDoc), contestId);
    if (rule) {
      serverContestRewardBcp = rule.winningPrizeBcp;
    }
  }
  const check = validateOnlineLudoWin({
    exists: roomDoc !== null,
    status: readStringField(roomDoc, "status", ""),
    winnerUserId: readStringField(roomDoc, "winnerUserId", ""),
    rewardBcp: readIntField(roomDoc, "rewardBcp", 0),
    requesterUid: user.uid,
    playerCount: playerUids.length,
    serverContestRewardBcp,
  });
  if (!check.ok) {
    return jsonResponse({ success: false, message: check.message }, check.status);
  }

  const nowMs = Date.now();
  const dateKey = computeUtcDateKey(nowMs);
  const nowIso = new Date(nowMs).toISOString();
  const claimId = sanitizeKey(`ludo_win_${roomId}_${user.uid}`, 120);
  const roomCode = readStringField(roomDoc, "roomCode", roomId);

  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    check.rewardBcp,
    false, // LUDO_MATCH is always non-cashable bucket
    "LUDO_MATCH",
    `Ludo Contest Victory (+${check.rewardBcp} BCP • Room ${roomCode})`,
    claimId,
    [],
    {
      path: `users/${user.uid}/ludo_claims/${claimId}`,
      fields: {
        userId: { stringValue: user.uid },
        claimType: { stringValue: "ONLINE_ROOM_WIN" },
        roomId: { stringValue: roomId },
        dateKey: { stringValue: dateKey },
        rewardBcp: { integerValue: String(check.rewardBcp) },
        createdAt: { timestampValue: nowIso },
      },
    }
  );

  return jsonResponse({
    success: true,
    rewardBcp: check.rewardBcp,
    newBalance,
    serverTimeMillis: nowMs,
  });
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

  const body = (await request.json().catch(() => ({}))) as {
    payload?: { adClaimId?: string; adNetwork?: string; ssvTransactionId?: string };
  };
  const nowMillis = Date.now();
  const dateKey = computeUtcDateKey(nowMillis);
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
  const requireAd = readBoolField(cfg, "requireRewardedAd", false);
  const withdrawable = readBoolField(cfg, "withdrawableEligible", false);

  const yesterday = computeUtcDateKey(nowMillis - 86400000);
  const yDoc = await getFirestoreDoc(env, accessToken, `users/${user.uid}/checkins/${yesterday}`);
  const prevStreak = yDoc ? readIntField(yDoc, "streakDay", 0) : 0;

  let dailyRewards: number[] | undefined;
  const rawOptions = readStringField(cfg, "optionsJson", "");
  if (rawOptions) {
    try {
      const parsed = JSON.parse(rawOptions) as { dailyRewards?: number[] };
      if (Array.isArray(parsed.dailyRewards) && parsed.dailyRewards.length === 7) {
        dailyRewards = parsed.dailyRewards;
      }
    } catch {
      // keep formula fallback
    }
  }

  const { streakDay, rewardBcp: reward } = computeCheckinStreakAndReward({
    previousStreakDay: prevStreak,
    baseRewardBcp: baseReward,
    streakBonusBcp: streakBonus,
    dailyBudgetBcp: budgetCap,
    dailyRewards,
  });

  const nowIso = new Date(nowMillis).toISOString();
  const extraWrites: Array<Record<string, unknown>> = [];
  let ssvVerified = false;
  let adCompletionAccepted = false;
  if (requireAd) {
    const ssvAvail = getSsvAvailability(env);
    const adGate = requireVerifiedSsvForRewardedAd(body.payload?.adNetwork ?? "ADMOB", env.ALLOW_UNVERIFIED_AD_REWARDS, ssvAvail);
    if (!adGate.ok) return jsonResponse({ success: false, message: adGate.message }, adGate.status);
    const adPolicy = validateAdNetworkForRewardPolicy(adGate.network, withdrawable, ssvAvail);
    if (!adPolicy.ok) return jsonResponse({ success: false, message: adPolicy.message }, adPolicy.status);
    const rawClaim = String(body.payload?.adClaimId ?? "").trim();
    const rawSsv = String(body.payload?.ssvTransactionId ?? "").trim();
    if (adGate.requireSsv || adPolicy.requiresSsv || rawSsv) {
      const ssvRes = await resolveAndBuildSsvConsumeWrites(
        env, accessToken, user.uid, "daily_checkin", reward, rawClaim, rawSsv, nowMillis, nowIso, adGate.network
      );
      if (!ssvRes.ok) {
        if (ssvRes.code === "SSV_PENDING_OR_MISSING" && rawClaim) {
          return await respondPendingSsv(env, accessToken, {
            userUid: user.uid,
            featureKey: "daily_checkin",
            adNetwork: adGate.network,
            claimKey: rawClaim,
            expectedRewardBcp: reward,
            withdrawableEligible: withdrawable,
            message: ssvRes.message,
            nowMs: nowMillis,
            nowIso,
          });
        }
        return jsonResponse({ success: false, code: ssvRes.code, message: ssvRes.message }, ssvRes.status);
      }
      extraWrites.push(...ssvRes.writes);
      ssvVerified = true;
    } else if (!rawClaim) {
      return jsonResponse({ success: false, message: "Complete the rewarded ad before claiming daily check-in." }, 400);
    } else {
      extraWrites.push(buildSingleUseUserAdClaimWrite(env, user.uid, rawClaim, "daily_checkin", reward, nowIso));
      adCompletionAccepted = adGate.network === "UNITY" || adGate.network === "META";
    }
  }

  // Deterministic server-derived idempotency key guarantees one check-in per UTC day.
  const key = sanitizeKey(`checkin_${user.uid}_${dateKey}`);
  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    reward,
    withdrawable,
    "DAILY_CHECKIN",
    `Daily Check-in Day ${streakDay} (${dateKey})`,
    key,
    extraWrites,
    {
      path: checkinPath,
      fields: {
        userId: { stringValue: user.uid },
        dateKey: { stringValue: dateKey },
        streakDay: { integerValue: String(streakDay) },
        rewardBcp: { integerValue: String(reward) },
        verifiedByBackend: { booleanValue: true },
        ssvVerified: { booleanValue: ssvVerified },
        ...(requireAd
          ? { verificationMode: { stringValue: ssvVerified ? "SSV" : "CLIENT_CALLBACK" } }
          : {}),
        createdAt: { timestampValue: nowIso },
      },
    },
    requireAd
      ? { ssvVerified, verificationMode: ssvVerified ? "SSV" : "CLIENT_CALLBACK" }
      : undefined
  );
  const diamondCredit = await creditDiamondsAfterBcpCommit(env, accessToken, {
    userId: user.uid,
    placementKey: "daily_checkin",
    source: "DAILY_CHECKIN_AD",
    referenceId: key,
    idempotencyKey: key,
    description: `Daily Check-in rewarded ad (+${streakDay})`,
    ssvVerified: requireAd && ssvVerified,
    adCompletionAccepted: requireAd && adCompletionAccepted,
    nowIso,
  });
  return jsonResponse({
    success: true,
    rewardBcp: reward,
    diamondReward: diamondCredit.rewardDiamonds,
    newDiamondBalance: diamondCredit.newDiamondBalance,
    newBalance,
    label: dateKey,
    ...(requireAd ? { ssvVerified, verificationMode: ssvVerified ? "SSV" : "CLIENT_CALLBACK" } : {}),
    serverTimeMillis: nowMillis,
  });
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

  const body = (await request.json()) as {
    idempotencyKey?: string;
    payload?: { adClaimId?: string; adNetwork?: string; ssvTransactionId?: string };
  };
  const key = sanitizeKey(body.idempotencyKey ?? "");
  if (!key) return jsonResponse({ success: false, message: "idempotencyKey is required." }, 400);

  const nowMillis = Date.now();
  const cfg = await getFirestoreDoc(env, accessToken, "reward_configs/scratch_card");
  if (cfg && !readBoolField(cfg, "enabled", true)) {
    return jsonResponse({ success: false, message: "Scratch Card is currently disabled by Admin." }, 403);
  }

  const requireAd = readBoolField(cfg, "requireRewardedAd", false);
  const withdrawable = readBoolField(cfg, "withdrawableEligible", false);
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

  const dateKey = computeUtcDateKey(nowMillis);
  const dailyLimit = readIntField(cfg, "dailyLimit", 3);
  const perUserTotalLimit = readIntField(cfg, "perUserTotalLimit", 0);
  const todayDocs = await listSubcollectionDocsForDate(env, accessToken, user.uid, "scratch_sessions", dateKey);
  const prevDate = readStringField(scratchCooldownDoc, "dateKey", "");
  const prevDaily = prevDate === dateKey ? Math.max(todayDocs.length, readIntField(scratchCooldownDoc, "dailyCount", 0)) : todayDocs.length;
  const prevTotal = Math.max(todayDocs.length, readIntField(scratchCooldownDoc, "totalCount", 0));

  if (dailyLimit > 0 && prevDaily >= dailyLimit) {
    return jsonResponse({ success: false, message: `Daily scratch limit (${dailyLimit}) reached.` }, 429);
  }
  if (perUserTotalLimit > 0 && prevTotal >= perUserTotalLimit) {
    return jsonResponse({ success: false, message: `Total scratch card limit (${perUserTotalLimit}) reached.` }, 429);
  }

  // Strictly server-side prize selection — ignores any client-provided previewRewardBcp.
  let parsedOptions: { prizes?: number[]; weightedPrizes?: Array<{ rewardBcp?: number; probabilityPercent?: number; enabled?: boolean }> } | number[] | null = null;
  const rawOptions = readStringField(cfg, "optionsJson", "");
  if (rawOptions) {
    try {
      parsedOptions = JSON.parse(rawOptions);
    } catch {
      parsedOptions = null;
    }
  }
  let reward = selectScratchPrize(parsedOptions, cryptoRandomUnit(), 10);
  const adNumber = prevDaily + 1;
  reward = resolveTierRewardBcp(adNumber, adCooldownCfg.scratchTiers ?? [], reward);
  reward = Math.max(0, Math.min(1000, reward));

  const nowIso = new Date(nowMillis).toISOString();
  const extraWrites: Array<Record<string, unknown>> = [];
  let ssvVerified = false;
  let adCompletionAccepted = false;
  let nextCooldownUntil = 0;

  if (requireAd) {
    const ssvAvail = getSsvAvailability(env);
    const adGate = requireVerifiedSsvForRewardedAd(body.payload?.adNetwork ?? "ADMOB", env.ALLOW_UNVERIFIED_AD_REWARDS, ssvAvail);
    if (!adGate.ok) return jsonResponse({ success: false, message: adGate.message }, adGate.status);
    const adPolicy = validateAdNetworkForRewardPolicy(adGate.network, withdrawable, ssvAvail);
    if (!adPolicy.ok) return jsonResponse({ success: false, message: adPolicy.message }, adPolicy.status);
    const rawClaim = String(body.payload?.adClaimId ?? "").trim();
    const rawSsv = String(body.payload?.ssvTransactionId ?? "").trim();
    if (adGate.requireSsv || adPolicy.requiresSsv || rawSsv) {
      const ssvRes = await resolveAndBuildSsvConsumeWrites(
        env, accessToken, user.uid, "scratch_card", reward, rawClaim, rawSsv, nowMillis, nowIso, adGate.network
      );
      if (!ssvRes.ok) {
        if (ssvRes.code === "SSV_PENDING_OR_MISSING" && rawClaim) {
          return await respondPendingSsv(env, accessToken, {
            userUid: user.uid,
            featureKey: "scratch_card",
            adNetwork: adGate.network,
            claimKey: rawClaim,
            expectedRewardBcp: reward,
            withdrawableEligible: withdrawable,
            message: ssvRes.message,
            nowMs: nowMillis,
            nowIso,
          });
        }
        return jsonResponse({ success: false, code: ssvRes.code, message: ssvRes.message }, ssvRes.status);
      }
      extraWrites.push(...ssvRes.writes);
      ssvVerified = true;
    } else if (!rawClaim) {
      return jsonResponse({ success: false, message: "Complete the rewarded ad before claiming scratch reward." }, 400);
    } else {
      extraWrites.push(buildSingleUseUserAdClaimWrite(env, user.uid, rawClaim, "scratch_card", reward, nowIso));
      adCompletionAccepted = adGate.network === "UNITY" || adGate.network === "META";
    }

    const cooldownSec = resolveCooldownSeconds(
      adNumber,
      adCooldownCfg.scratchCooldownEnabled !== false,
      adCooldownCfg.scratchTiers ?? []
    );
    nextCooldownUntil = cooldownSec > 0 ? nowMillis + cooldownSec * 1000 : 0;
    extraWrites.push({
      currentDocument: scratchCooldownDoc ? { updateTime: readUpdateTime(scratchCooldownDoc) } : { exists: false },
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
  } else {
    extraWrites.push({
      currentDocument: scratchCooldownDoc ? { updateTime: readUpdateTime(scratchCooldownDoc) } : { exists: false },
      update: {
        name: `${docPrefix(env)}/users/${user.uid}/ad_cooldowns/scratch`,
        fields: {
          userId: { stringValue: user.uid },
          featureKey: { stringValue: "scratch" },
          dateKey: { stringValue: dateKey },
          dailyCount: { integerValue: String(adNumber) },
          totalCount: { integerValue: String(prevTotal + 1) },
          lastAdNumber: { integerValue: String(adNumber) },
          cooldownSecondsApplied: { integerValue: "0" },
          cooldownUntilMillis: { integerValue: "0" },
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
        ssvVerified: { booleanValue: ssvVerified },
        ...(requireAd
          ? { verificationMode: { stringValue: ssvVerified ? "SSV" : "CLIENT_CALLBACK" } }
          : {}),
        createdAt: { timestampValue: nowIso },
      },
    },
    requireAd
      ? { ssvVerified, verificationMode: ssvVerified ? "SSV" : "CLIENT_CALLBACK" }
      : undefined
  );
  const diamondCredit = await creditDiamondsAfterBcpCommit(env, accessToken, {
    userId: user.uid,
    placementKey: "scratch_card",
    source: "SCRATCH_CARD_AD",
    referenceId: key,
    idempotencyKey: key,
    description: `Scratch Card rewarded ad`,
    ssvVerified: requireAd && ssvVerified,
    adCompletionAccepted: requireAd && adCompletionAccepted,
    nowIso,
  });
  return jsonResponse({
    success: true,
    rewardBcp: reward,
    diamondReward: diamondCredit.rewardDiamonds,
    newDiamondBalance: diamondCredit.newDiamondBalance,
    newBalance,
    label: `${reward} BCP`,
    cooldownUntilMillis: nextCooldownUntil,
    ...(requireAd ? { ssvVerified, verificationMode: ssvVerified ? "SSV" : "CLIENT_CALLBACK" } : {}),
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
    payload?: { adClaimId?: string; adNetwork?: string; ssvTransactionId?: string };
  };
  const key = sanitizeKey(body.idempotencyKey ?? "");
  if (!key) return jsonResponse({ success: false, message: "idempotencyKey is required." }, 400);

  const nowMillis = Date.now();
  const cfg = await getFirestoreDoc(env, accessToken, "reward_configs/spin_wheel");
  if (cfg && !readBoolField(cfg, "enabled", true)) {
    return jsonResponse({ success: false, message: "Spin Wheel is currently disabled by Admin." }, 403);
  }

  const requireAd = readBoolField(cfg, "requireRewardedAd", false);
  const withdrawable = readBoolField(cfg, "withdrawableEligible", false);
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

  const dateKey = computeUtcDateKey(nowMillis);
  const dailyLimit = readIntField(cfg, "dailyLimit", 3);
  const perUserTotalLimit = readIntField(cfg, "perUserTotalLimit", 0);
  const todayDocs = await listSubcollectionDocsForDate(env, accessToken, user.uid, "spin_sessions", dateKey);
  const prevDate = readStringField(spinCooldownDoc, "dateKey", "");
  const prevDaily = prevDate === dateKey ? Math.max(todayDocs.length, readIntField(spinCooldownDoc, "dailyCount", 0)) : todayDocs.length;
  const prevTotal = Math.max(todayDocs.length, readIntField(spinCooldownDoc, "totalCount", 0));

  if (dailyLimit > 0 && prevDaily >= dailyLimit) {
    return jsonResponse({ success: false, message: `Daily spin limit (${dailyLimit}) reached.` }, 429);
  }
  if (perUserTotalLimit > 0 && prevTotal >= perUserTotalLimit) {
    return jsonResponse({ success: false, message: `Total spin limit (${perUserTotalLimit}) reached.` }, 429);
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

  // Strictly server-side weighted spin selection — NEVER trust client preferredSegmentIndex.
  const { index: chosenIndex, segment: chosen } = selectWeightedSpinSegment(segments, cryptoRandomUnit());
  const adNumber = prevDaily + 1;
  const finalRewardBcp = Math.max(
    0,
    Math.min(1000, resolveTierRewardBcp(adNumber, adCooldownCfg.spinTiers ?? [], chosen.rewardBcp))
  );

  const nowIso = new Date(nowMillis).toISOString();
  const extraWrites: Array<Record<string, unknown>> = [];
  let ssvVerified = false;
  let adCompletionAccepted = false;
  let nextCooldownUntil = 0;

  if (requireAd) {
    const ssvAvail = getSsvAvailability(env);
    const adGate = requireVerifiedSsvForRewardedAd(body.payload?.adNetwork ?? "ADMOB", env.ALLOW_UNVERIFIED_AD_REWARDS, ssvAvail);
    if (!adGate.ok) return jsonResponse({ success: false, message: adGate.message }, adGate.status);
    const adPolicy = validateAdNetworkForRewardPolicy(adGate.network, withdrawable, ssvAvail);
    if (!adPolicy.ok) return jsonResponse({ success: false, message: adPolicy.message }, adPolicy.status);
    const rawClaim = String(body.payload?.adClaimId ?? "").trim();
    const rawSsv = String(body.payload?.ssvTransactionId ?? "").trim();
    if (adGate.requireSsv || adPolicy.requiresSsv || rawSsv) {
      const ssvRes = await resolveAndBuildSsvConsumeWrites(
        env, accessToken, user.uid, "spin_wheel", finalRewardBcp, rawClaim, rawSsv, nowMillis, nowIso, adGate.network
      );
      if (!ssvRes.ok) {
        if (ssvRes.code === "SSV_PENDING_OR_MISSING" && rawClaim) {
          return await respondPendingSsv(env, accessToken, {
            userUid: user.uid,
            featureKey: "spin_wheel",
            adNetwork: adGate.network,
            claimKey: rawClaim,
            expectedRewardBcp: finalRewardBcp,
            withdrawableEligible: withdrawable,
            message: ssvRes.message,
            nowMs: nowMillis,
            nowIso,
          });
        }
        return jsonResponse({ success: false, code: ssvRes.code, message: ssvRes.message }, ssvRes.status);
      }
      extraWrites.push(...ssvRes.writes);
      ssvVerified = true;
    } else if (!rawClaim) {
      return jsonResponse({ success: false, message: "Complete the rewarded ad before spinning." }, 400);
    } else {
      extraWrites.push(buildSingleUseUserAdClaimWrite(env, user.uid, rawClaim, "spin_wheel", finalRewardBcp, nowIso));
      adCompletionAccepted = adGate.network === "UNITY" || adGate.network === "META";
    }

    const cooldownSec = resolveCooldownSeconds(
      adNumber,
      adCooldownCfg.spinCooldownEnabled !== false,
      adCooldownCfg.spinTiers ?? []
    );
    nextCooldownUntil = cooldownSec > 0 ? nowMillis + cooldownSec * 1000 : 0;
    extraWrites.push({
      currentDocument: spinCooldownDoc ? { updateTime: readUpdateTime(spinCooldownDoc) } : { exists: false },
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
  } else {
    extraWrites.push({
      currentDocument: spinCooldownDoc ? { updateTime: readUpdateTime(spinCooldownDoc) } : { exists: false },
      update: {
        name: `${docPrefix(env)}/users/${user.uid}/ad_cooldowns/spin`,
        fields: {
          userId: { stringValue: user.uid },
          featureKey: { stringValue: "spin" },
          dateKey: { stringValue: dateKey },
          dailyCount: { integerValue: String(adNumber) },
          totalCount: { integerValue: String(prevTotal + 1) },
          lastAdNumber: { integerValue: String(adNumber) },
          cooldownSecondsApplied: { integerValue: "0" },
          cooldownUntilMillis: { integerValue: "0" },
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
        ssvVerified: { booleanValue: ssvVerified },
        ...(requireAd
          ? { verificationMode: { stringValue: ssvVerified ? "SSV" : "CLIENT_CALLBACK" } }
          : {}),
        createdAt: { timestampValue: nowIso },
      },
    },
    requireAd
      ? { ssvVerified, verificationMode: ssvVerified ? "SSV" : "CLIENT_CALLBACK" }
      : undefined
  );
  const diamondCredit = await creditDiamondsAfterBcpCommit(env, accessToken, {
    userId: user.uid,
    placementKey: "spin_wheel",
    source: "SPIN_WHEEL_AD",
    referenceId: key,
    idempotencyKey: key,
    description: `Spin Wheel rewarded ad`,
    ssvVerified: requireAd && ssvVerified,
    adCompletionAccepted: requireAd && adCompletionAccepted,
    nowIso,
  });
  return jsonResponse({
    success: true,
    rewardBcp: finalRewardBcp,
    diamondReward: diamondCredit.rewardDiamonds,
    newDiamondBalance: diamondCredit.newDiamondBalance,
    label: chosen.label,
    segmentIndex: chosenIndex,
    probabilityPercent: chosen.probabilityPercent,
    newBalance,
    cooldownUntilMillis: nextCooldownUntil,
    ...(requireAd ? { ssvVerified, verificationMode: ssvVerified ? "SSV" : "CLIENT_CALLBACK" } : {}),
    serverTimeMillis: nowMillis,
  });
}

async function handleAdMobReward(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json()) as {
    idempotencyKey?: string;
    payload?: { adUnitId?: string; adNetwork?: string; featureKey?: string; adClaimId?: string; ssvTransactionId?: string };
  };
  const key = sanitizeKey(body.idempotencyKey ?? "");
  if (!key) return jsonResponse({ success: false, message: "idempotencyKey is required." }, 400);

  const nowMillis = Date.now();
  const nowIso = new Date(nowMillis).toISOString();
  const dateKey = computeUtcDateKey(nowMillis);
  const featureKey = body.payload?.featureKey === "spin" ? "spin" : "watch_ad";
  const rawNet = String(body.payload?.adNetwork ?? "ADMOB").trim().toUpperCase();
  const adNetwork = rawNet === "UNITY" ? "UNITY" : rawNet === "META" ? "META" : "ADMOB";

  const [existingTx, existingAdReward, appCfg, admobDoc, adCooldownCfg, existingCooldownDoc] = await Promise.all([
    getFirestoreDoc(env, accessToken, `transactions/tx_${key}`),
    getFirestoreDoc(env, accessToken, `users/${user.uid}/ad_rewards/${key}`),
    readAppConfig(env, accessToken),
    getFirestoreDoc(env, accessToken, "app_settings/admob"),
    readAdCooldownConfig(env, accessToken),
    getFirestoreDoc(env, accessToken, `users/${user.uid}/ad_cooldowns/watch_ad`),
  ]);

  const existingTxOwnerUid = readStringField(existingTx, "userId", "");
  const alreadySettled = Boolean(existingAdReward && readStringField(existingAdReward, "userId", "") === user.uid);
  const adGate = requireVerifiedSsvForRewardedAd(adNetwork, env.ALLOW_UNVERIFIED_AD_REWARDS, getSsvAvailability(env));
  if (!adGate.ok) {
    return jsonResponse({ success: false, message: adGate.message }, adGate.status);
  }

  // Check cross-user conflicts & idempotent Diamond recovery FIRST so previously earned rewards
  // always recover their Diamond bonus and never double-credit BCP even if Admin toggled ads off.
  const preGate = evaluateVerifiedAdPayoutGate({
    maintenanceMode: appCfg.maintenanceMode,
    appAdsEnabled: appCfg.adsEnabled,
    admobAdsEnabled: undefined,
    requireSsv: adGate.requireSsv,
    ssvVerified: Boolean(alreadySettled && readBoolField(existingAdReward, "ssvVerified", false)),
    alreadySettled,
    existingTxOwnerUid,
    userUid: user.uid,
  });
  if (preGate.action === "CONFLICT_CROSS_USER") {
    return jsonResponse({ success: false, message: preGate.message }, preGate.status);
  }
  if (preGate.action === "RECOVER_DIAMONDS") {
    const bcpBalanceAfter = readIntField(existingTx, "balanceAfter", 0);
    const rewardBcpSettled = readIntField(existingAdReward, "rewardBcp", 0);
    const settledSsv = readBoolField(existingAdReward, "ssvVerified", false);
    const settledNetwork = readStringField(existingAdReward, "adNetwork", "").toUpperCase();
    const settledAcceptedCallback = settledNetwork === "UNITY" || settledNetwork === "META";
    let recovered = { rewardDiamonds: 0, newDiamondBalance: 0, recovered: false };
    if (settledSsv || settledAcceptedCallback) {
      recovered = await reconcileMissingDiamondCredit(env, accessToken, {
        userId: user.uid,
        placementKey: "watch_ad",
        source: "WATCH_AD",
        referenceId: key,
        idempotencyKey: key,
        description: `Watch Ad (${adNetwork}) rewarded ad`,
        nowIso,
      });
    }
    return jsonResponse({
      success: true,
      alreadyCredited: true,
      recoveredDiamondCredit: recovered.recovered,
      rewardBcp: rewardBcpSettled,
      diamondReward: recovered.rewardDiamonds,
      newDiamondBalance: recovered.newDiamondBalance,
      newBalance: bcpBalanceAfter,
      ssvVerified: settledSsv,
      verificationMode: settledSsv ? "SSV" : "CLIENT_CALLBACK",
      serverTimeMillis: nowMillis,
      label: `${adNetwork} Reward`,
    });
  }

  let fallbackRewardBcp = 20;
  let dailyAdLimit = 5;
  let perUserTotalLimit = 0;
  let admobAdsEnabled = true;
  const rawPayload = readStringField(admobDoc, "payloadJson", "");
  if (rawPayload) {
    try {
      const parsed = JSON.parse(rawPayload) as {
        adsEnabled?: boolean;
        rewardBcpPerAd?: number;
        dailyAdLimit?: number;
        perUserTotalAdLimit?: number;
      };
      admobAdsEnabled = parsed.adsEnabled !== false;
      fallbackRewardBcp = Math.max(1, Math.min(500, Number(parsed.rewardBcpPerAd ?? 20)));
      dailyAdLimit = Math.max(0, Math.min(50, Number(parsed.dailyAdLimit ?? 5)));
      perUserTotalLimit = Math.max(0, Number(parsed.perUserTotalAdLimit ?? 0));
    } catch {
      // keep defaults
    }
  }

  const rawClaim = String(body.payload?.adClaimId ?? key).trim();
  const rawSsv = String(body.payload?.ssvTransactionId ?? "").trim();

  // Only enforce Admin pause switches on unverified claims; SSV-verified earned rewards always proceed.
  const pauseGate = evaluateVerifiedAdPayoutGate({
    maintenanceMode: appCfg.maintenanceMode,
    appAdsEnabled: appCfg.adsEnabled,
    admobAdsEnabled,
    requireSsv: adGate.requireSsv,
    ssvVerified: false,
    alreadySettled: false,
    existingTxOwnerUid,
    userUid: user.uid,
  });
  if (pauseGate.action === "BLOCK_ADMIN_PAUSED") {
    return jsonResponse({ success: false, message: pauseGate.message }, pauseGate.status);
  }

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

  const todayAds = await listSubcollectionDocsForDate(env, accessToken, user.uid, "ad_rewards", dateKey);
  const prevDate = readStringField(existingCooldownDoc, "dateKey", "");
  const prevDaily = prevDate === dateKey ? Math.max(todayAds.length, readIntField(existingCooldownDoc, "dailyCount", 0)) : todayAds.length;
  const prevTotal = Math.max(todayAds.length, readIntField(existingCooldownDoc, "totalCount", 0));

  if (prevDaily >= dailyAdLimit) {
    return jsonResponse({ success: false, message: `Daily Watch Ad reward limit (${dailyAdLimit}) reached.` }, 429);
  }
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
  const source =
    adNetwork === "UNITY" ? "UNITY_AD_REWARD" : adNetwork === "META" ? "META_AD_REWARD" : "ADMOB_REWARD";

  const extraWrites: Array<Record<string, unknown>> = [
    {
      currentDocument: existingCooldownDoc ? { updateTime: readUpdateTime(existingCooldownDoc) } : { exists: false },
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
    },
  ];

  let ssvVerified = false;
  let adCompletionAccepted = false;
  if (adGate.requireSsv || rawSsv) {
    const ssvRes = await resolveAndBuildSsvConsumeWrites(
      env, accessToken, user.uid, "watch_ad", rewardBcp, rawClaim, rawSsv, nowMillis, nowIso, adGate.network
    );
    if (!ssvRes.ok) {
      if (ssvRes.code === "SSV_PENDING_OR_MISSING" && rawClaim) {
        return await respondPendingSsv(env, accessToken, {
          userUid: user.uid,
          featureKey: "watch_ad",
          adNetwork: adGate.network,
          claimKey: rawClaim,
          expectedRewardBcp: rewardBcp,
          withdrawableEligible: false,
          message: ssvRes.message,
          nowMs: nowMillis,
          nowIso,
        });
      }
      return jsonResponse({ success: false, code: ssvRes.code, message: ssvRes.message }, ssvRes.status);
    }
    extraWrites.push(...ssvRes.writes);
    ssvVerified = true;
  } else if (!rawClaim) {
    return jsonResponse({ success: false, message: "Complete the rewarded ad before claiming reward." }, 400);
  } else {
    extraWrites.push(buildSingleUseUserAdClaimWrite(env, user.uid, rawClaim, "watch_ad", rewardBcp, nowIso));
    adCompletionAccepted = adGate.network === "UNITY" || adGate.network === "META";
  }

  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    rewardBcp,
    false, // Watch Ad rewards are ALWAYS non-withdrawable
    source,
    `Watch Ad (${adNetwork}) bonus (+${rewardBcp} BCP)`,
    key,
    extraWrites,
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
        ssvVerified: { booleanValue: ssvVerified },
        verificationMode: { stringValue: ssvVerified ? "SSV" : "CLIENT_CALLBACK" },
        idempotencyKey: { stringValue: key },
        createdAt: { timestampValue: nowIso },
      },
    },
    { ssvVerified, verificationMode: ssvVerified ? "SSV" : "CLIENT_CALLBACK" }
  );
  const diamondCredit = await creditDiamondsAfterBcpCommit(env, accessToken, {
    userId: user.uid,
    placementKey: "watch_ad",
    source: "WATCH_AD",
    referenceId: key,
    idempotencyKey: key,
    description: `Watch Ad (${adNetwork}) rewarded ad`,
    ssvVerified,
    adCompletionAccepted,
    nowIso,
  });
  return jsonResponse({
    success: true,
    rewardBcp,
    diamondReward: diamondCredit.rewardDiamonds,
    newDiamondBalance: diamondCredit.newDiamondBalance,
    newBalance,
    cooldownUntilMillis: nextCooldownUntil,
    ssvVerified,
    verificationMode: ssvVerified ? "SSV" : "CLIENT_CALLBACK",
    serverTimeMillis: nowMillis,
    label: `${adNetwork} Reward`,
  });
}

async function handleMiniGameReward(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const appCfg = await readAppConfig(env, accessToken);
  if (appCfg.maintenanceMode || appCfg.ludoEnabled === false) {
    return jsonResponse({ success: false, message: "Game section is currently disabled by Admin." }, 403);
  }

  const body = (await request.json()) as {
    idempotencyKey?: string;
    payload?: { gameKey?: string; sessionId?: string; adClaimId?: string; adNetwork?: string; ssvTransactionId?: string };
  };
  const gameKey = sanitizeKey(body.payload?.gameKey ?? "", 60);
  const sessionId = sanitizeKey(body.payload?.sessionId ?? "", 80);
  if (!gameKey || !sessionId) {
    return jsonResponse({ success: false, message: "gameKey and sessionId are required." }, 400);
  }

  let ruleEnabled = false;
  let rewardBcp = 0;
  let title = gameKey;
  let rewardedAdEnabled = false;
  let dailyLimit = 20;

  if (gameKey.startsWith("html_")) {
    const htmlId = sanitizeKey(gameKey.slice(5), 80);
    const htmlDoc = await getFirestoreDoc(env, accessToken, `html_games/${htmlId}`);
    if (!htmlDoc) return jsonResponse({ success: false, message: "Mini game not found." }, 404);
    ruleEnabled = readBoolField(htmlDoc, "enabled", false);
    rewardBcp = Math.max(0, Math.min(1000, readIntField(htmlDoc, "rewardBcp", 0)));
    title = readStringField(htmlDoc, "title", gameKey);
    rewardedAdEnabled = readBoolField(htmlDoc, "rewardedAdEnabled", false);
  } else {
    const cfgDoc = await getFirestoreDoc(env, accessToken, "app_settings/mini_games");
    const raw = readStringField(cfgDoc, "payloadJson", "");
    if (raw) {
      try {
        const parsed = JSON.parse(raw) as {
          games?: Array<{
            gameKey?: string;
            title?: string;
            enabled?: boolean;
            rewardBcp?: number;
            rewardedAdEnabled?: boolean;
            dailyLimit?: number;
          }>;
        };
        const found = (parsed.games ?? []).find((g) => g.gameKey === gameKey);
        if (found) {
          ruleEnabled = found.enabled !== false;
          rewardBcp = Math.max(0, Math.min(1000, Math.floor(Number(found.rewardBcp ?? 0))));
          title = String(found.title ?? gameKey).slice(0, 80);
          rewardedAdEnabled = Boolean(found.rewardedAdEnabled);
          if (typeof found.dailyLimit === "number" && found.dailyLimit > 0) {
            dailyLimit = Math.floor(found.dailyLimit);
          }
        }
      } catch {
        // leave disabled
      }
    }
  }

  if (!ruleEnabled) {
    return jsonResponse({ success: false, message: `${title} is currently disabled by Admin.` }, 403);
  }

  const nowMillis = Date.now();
  const dateKey = computeUtcDateKey(nowMillis);
  const nowIso = new Date(nowMillis).toISOString();
  const todayClaims = await listSubcollectionDocsForDate(env, accessToken, user.uid, "minigame_claims", dateKey);
  if (dailyLimit > 0 && todayClaims.length >= dailyLimit) {
    return jsonResponse({ success: false, message: `Daily mini-game reward limit (${dailyLimit}) reached.` }, 429);
  }

  const key = sanitizeKey(`mg_${gameKey}_${user.uid}_${sessionId}`, 120);
  const existingClaim = await getFirestoreDoc(env, accessToken, `users/${user.uid}/minigame_claims/${key}`);
  if (existingClaim) {
    return jsonResponse({ success: false, message: "Reward already claimed for this game session." }, 409);
  }

  const extraWrites: Array<Record<string, unknown>> = [];
  let ssvVerified = false;
  let adCompletionAccepted = false;
  if (rewardedAdEnabled) {
    const adGate = requireVerifiedSsvForRewardedAd(body.payload?.adNetwork ?? "ADMOB", env.ALLOW_UNVERIFIED_AD_REWARDS, getSsvAvailability(env));
    if (!adGate.ok) return jsonResponse({ success: false, message: adGate.message }, adGate.status);
    const rawClaim = String(body.payload?.adClaimId ?? "").trim();
    const rawSsv = String(body.payload?.ssvTransactionId ?? "").trim();
    if (adGate.requireSsv || rawSsv) {
      const ssvRes = await resolveAndBuildSsvConsumeWrites(
        env, accessToken, user.uid, "mini_game", rewardBcp, rawClaim, rawSsv, nowMillis, nowIso, adGate.network
      );
      if (!ssvRes.ok) {
        if (ssvRes.code === "SSV_PENDING_OR_MISSING" && rawClaim) {
          return await respondPendingSsv(env, accessToken, {
            userUid: user.uid,
            featureKey: "mini_game",
            adNetwork: adGate.network,
            claimKey: rawClaim,
            expectedRewardBcp: rewardBcp,
            withdrawableEligible: false,
            message: ssvRes.message,
            nowMs: nowMillis,
            nowIso,
          });
        }
        return jsonResponse({ success: false, code: ssvRes.code, message: ssvRes.message }, ssvRes.status);
      }
      extraWrites.push(...ssvRes.writes);
      ssvVerified = true;
    } else if (!rawClaim) {
      return jsonResponse({ success: false, message: "Complete the rewarded ad before claiming mini-game reward." }, 400);
    } else {
      extraWrites.push(buildSingleUseUserAdClaimWrite(env, user.uid, rawClaim, "mini_game", rewardBcp, nowIso));
      adCompletionAccepted = adGate.network === "UNITY" || adGate.network === "META";
    }
  }

  if (rewardBcp <= 0) {
    return jsonResponse({ success: true, rewardBcp: 0, diamondReward: 0, newDiamondBalance: 0, serverTimeMillis: nowMillis });
  }

  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    rewardBcp,
    false, // MINI_GAME_REWARD is strictly non-withdrawable
    "MINI_GAME_REWARD",
    `${title} reward (+${rewardBcp} BCP)`,
    key,
    extraWrites,
    {
      path: `users/${user.uid}/minigame_claims/${key}`,
      fields: {
        userId: { stringValue: user.uid },
        gameKey: { stringValue: gameKey },
        sessionId: { stringValue: sessionId },
        dateKey: { stringValue: dateKey },
        rewardBcp: { integerValue: String(rewardBcp) },
        verifiedByBackend: { booleanValue: true },
        ssvVerified: { booleanValue: ssvVerified },
        ...(rewardedAdEnabled
          ? { verificationMode: { stringValue: ssvVerified ? "SSV" : "CLIENT_CALLBACK" } }
          : {}),
        createdAt: { timestampValue: nowIso },
      },
    },
    rewardedAdEnabled
      ? { ssvVerified, verificationMode: ssvVerified ? "SSV" : "CLIENT_CALLBACK" }
      : undefined
  );
  const diamondCredit = await creditDiamondsAfterBcpCommit(env, accessToken, {
    userId: user.uid,
    placementKey: "mini_game",
    source: "MINI_GAME_AD",
    referenceId: key,
    idempotencyKey: key,
    description: `${title} rewarded ad`,
    ssvVerified: rewardedAdEnabled && ssvVerified,
    adCompletionAccepted: rewardedAdEnabled && adCompletionAccepted,
    nowIso,
  });
  return jsonResponse({
    success: true,
    rewardBcp,
    diamondReward: diamondCredit.rewardDiamonds,
    newDiamondBalance: diamondCredit.newDiamondBalance,
    newBalance,
    label: title,
    ...(rewardedAdEnabled ? { ssvVerified, verificationMode: ssvVerified ? "SSV" : "CLIENT_CALLBACK" } : {}),
    serverTimeMillis: nowMillis,
  });
}

async function handleQuizQuestionReward(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const appCfg = await readAppConfig(env, accessToken);
  if (appCfg.maintenanceMode) {
    return jsonResponse({ success: false, message: "Quiz rewards are temporarily paused." }, 403);
  }

  const body = (await request.json()) as {
    idempotencyKey?: string;
    payload?: {
      questionId?: string;
      attemptId?: string;
      selectedOptionIndex?: string;
      isCorrect?: string;
      adClaimId?: string;
      adNetwork?: string;
      ssvTransactionId?: string;
    };
  };
  const questionId = sanitizeKey(body.payload?.questionId ?? "", 80);
  const attemptId = sanitizeKey(body.payload?.attemptId ?? "", 80);
  if (!questionId || !attemptId) {
    return jsonResponse({ success: false, message: "questionId and attemptId are required." }, 400);
  }

  const [miniCfgDoc, quizCfgDoc] = await Promise.all([
    getFirestoreDoc(env, accessToken, "app_settings/mini_games"),
    getFirestoreDoc(env, accessToken, "app_settings/quiz_config"),
  ]);

  const resolvedRule = resolveQuizRewardRule(readStringField(miniCfgDoc, "payloadJson", ""));
  if (!resolvedRule.ok) {
    return jsonResponse({ success: false, message: resolvedRule.message }, resolvedRule.status);
  }
  const rewardBcp = resolvedRule.rewardBcp;
  const rewardedAdEnabled = resolvedRule.rewardedAdEnabled;
  const dailyLimit = resolvedRule.dailyLimit;

  // Only mark answer correct when verified server-side against app_settings/quiz_config.
  let isCorrectVerified = false;
  const rawQuiz = readStringField(quizCfgDoc, "payloadJson", "");
  if (rawQuiz) {
    try {
      const parsedQuiz = JSON.parse(rawQuiz) as {
        questions?: Array<{ id?: string; correctIndex?: number }>;
      };
      const q = (parsedQuiz.questions ?? []).find((item) => item.id === questionId);
      if (q && typeof q.correctIndex === "number") {
        const submittedIdx = Number(body.payload?.selectedOptionIndex);
        if (Number.isInteger(submittedIdx)) {
          isCorrectVerified = submittedIdx === q.correctIndex;
        }
      }
    } catch {
      isCorrectVerified = false;
    }
  }

  const nowMillis = Date.now();
  const dateKey = computeUtcDateKey(nowMillis);
  const nowIso = new Date(nowMillis).toISOString();
  const todayClaims = await listSubcollectionDocsForDate(env, accessToken, user.uid, "quiz_claims", dateKey);
  if (dailyLimit > 0 && todayClaims.length >= dailyLimit) {
    return jsonResponse({ success: false, message: `Daily quiz reward limit (${dailyLimit}) reached.` }, 429);
  }

  const key = sanitizeKey(`qz_${questionId}_${user.uid}_${attemptId}`, 120);
  const existingClaim = await getFirestoreDoc(env, accessToken, `users/${user.uid}/quiz_claims/${key}`);
  if (existingClaim) {
    return jsonResponse({ success: false, message: "Reward already claimed for this question attempt." }, 409);
  }

  const extraWrites: Array<Record<string, unknown>> = [];
  let ssvVerified = false;
  let adCompletionAccepted = false;
  if (rewardedAdEnabled) {
    const adGate = requireVerifiedSsvForRewardedAd(body.payload?.adNetwork ?? "ADMOB", env.ALLOW_UNVERIFIED_AD_REWARDS, getSsvAvailability(env));
    if (!adGate.ok) return jsonResponse({ success: false, message: adGate.message }, adGate.status);
    const rawClaim = String(body.payload?.adClaimId ?? "").trim();
    const rawSsv = String(body.payload?.ssvTransactionId ?? "").trim();
    if (adGate.requireSsv || rawSsv) {
      const ssvRes = await resolveAndBuildSsvConsumeWrites(
        env, accessToken, user.uid, "quiz", rewardBcp, rawClaim, rawSsv, nowMillis, nowIso, adGate.network
      );
      if (!ssvRes.ok) {
        if (ssvRes.code === "SSV_PENDING_OR_MISSING" && rawClaim) {
          return await respondPendingSsv(env, accessToken, {
            userUid: user.uid,
            featureKey: "quiz",
            adNetwork: adGate.network,
            claimKey: rawClaim,
            expectedRewardBcp: rewardBcp,
            withdrawableEligible: true,
            message: ssvRes.message,
            nowMs: nowMillis,
            nowIso,
          });
        }
        return jsonResponse({ success: false, code: ssvRes.code, message: ssvRes.message }, ssvRes.status);
      }
      extraWrites.push(...ssvRes.writes);
      ssvVerified = true;
    } else if (!rawClaim) {
      return jsonResponse({ success: false, message: "Complete the rewarded ad before claiming quiz reward." }, 400);
    } else {
      extraWrites.push(buildSingleUseUserAdClaimWrite(env, user.uid, rawClaim, "quiz", rewardBcp, nowIso));
      adCompletionAccepted = adGate.network === "UNITY" || adGate.network === "META";
    }
  }

  if (!Number.isFinite(rewardBcp) || rewardBcp <= 0) {
    return jsonResponse(
      { success: false, message: "Quiz reward must be greater than 0 BCP." },
      400
    );
  }

  const statusLabel = isCorrectVerified ? "Correct Answer" : "Participation Bonus";
  const newBalance = await commitAtomicCredit(
    env,
    accessToken,
    user.uid,
    rewardBcp,
    true, // Eligible quiz rewards count toward withdrawal eligibility & Today Most Earning
    "QUIZ_REWARD",
    `Quiz (${statusLabel}): +${rewardBcp} BCP`,
    key,
    extraWrites,
    {
      path: `users/${user.uid}/quiz_claims/${key}`,
      fields: {
        userId: { stringValue: user.uid },
        questionId: { stringValue: questionId },
        attemptId: { stringValue: attemptId },
        dateKey: { stringValue: dateKey },
        isCorrect: { booleanValue: isCorrectVerified },
        rewardBcp: { integerValue: String(rewardBcp) },
        verifiedByBackend: { booleanValue: true },
        ssvVerified: { booleanValue: ssvVerified },
        ...(rewardedAdEnabled
          ? { verificationMode: { stringValue: ssvVerified ? "SSV" : "CLIENT_CALLBACK" } }
          : {}),
        createdAt: { timestampValue: nowIso },
      },
    },
    rewardedAdEnabled
      ? { ssvVerified, verificationMode: ssvVerified ? "SSV" : "CLIENT_CALLBACK" }
      : undefined
  );
  const diamondCredit = await creditDiamondsAfterBcpCommit(env, accessToken, {
    userId: user.uid,
    placementKey: "quiz",
    source: "QUIZ_AD",
    referenceId: key,
    idempotencyKey: key,
    description: `Quiz (${statusLabel}) rewarded ad`,
    ssvVerified: rewardedAdEnabled && ssvVerified,
    adCompletionAccepted: rewardedAdEnabled && adCompletionAccepted,
    nowIso,
  });
  return jsonResponse({
    success: true,
    rewardBcp,
    claimTransactionId: `tx_${key}`,
    diamondReward: diamondCredit.rewardDiamonds,
    newDiamondBalance: diamondCredit.newDiamondBalance,
    newBalance,
    label: statusLabel,
    ...(rewardedAdEnabled ? { ssvVerified, verificationMode: ssvVerified ? "SSV" : "CLIENT_CALLBACK" } : {}),
    serverTimeMillis: nowMillis,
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
    payload?: {
      roomId?: string;
      matchSessionId?: string;
      matchType?: string;
      contestId?: string;
      contestTitle?: string;
      adNetwork?: string;
      adClaimId?: string;
      ssvTransactionId?: string;
    };
  };
  const nowMillis = Date.now();
  const nowIso = new Date(nowMillis).toISOString();
  const rawNet = String(body.payload?.adNetwork ?? "ADMOB").trim().toUpperCase();
  const adNetwork = rawNet === "UNITY" ? "UNITY" : rawNet === "META" ? "META" : "ADMOB";
  const rawClaim = String(body.payload?.adClaimId ?? "").trim();
  const rawSsv = String(body.payload?.ssvTransactionId ?? "").trim();
  const matchType = String(body.payload?.matchType ?? "online").trim().toLowerCase();
  const prefix = docPrefix(env);

  if (matchType === "local") {
    const matchSessionId = sanitizeKey(body.payload?.matchSessionId ?? "", 80);
    if (!matchSessionId) {
      return jsonResponse({ success: false, message: "matchSessionId is required." }, 400);
    }
    const safeMatchId = sanitizeKey(`local_${matchSessionId}`, 100);
    const key = sanitizeKey(`winner_local_${matchSessionId}_${user.uid}`, 120);
    const existingClaim = await getFirestoreDoc(env, accessToken, `users/${user.uid}/winner_ad_claims/${safeMatchId}`);
    if (existingClaim) {
      return jsonResponse({ success: false, message: "Winner Ad Bonus for this match has already been claimed." }, 409);
    }

    const adGate = requireVerifiedSsvForRewardedAd(adNetwork, env.ALLOW_UNVERIFIED_AD_REWARDS, getSsvAvailability(env));
    if (!adGate.ok) {
      return jsonResponse({ success: false, message: adGate.message }, adGate.status);
    }

    // Authoritative bonus comes strictly from server contest config (app_settings/contests).
    let bonusBcp = 0;
    const contestId = sanitizeKey(body.payload?.contestId ?? "", 80);
    const contestDoc = await readGameContestsDoc(env, accessToken);
    const foundContest = resolveContestRule(parseContestsList(contestDoc), contestId);
    if (foundContest) {
      bonusBcp = foundContest.winnerAdBonusBcp;
    }
    if (bonusBcp <= 0) {
      return jsonResponse({ success: false, message: "No Winner Ad Bonus configured for this contest." }, 400);
    }

    const extraWrites: Array<Record<string, unknown>> = [];
    let ssvVerifiedLocal = false;
    let adCompletionAcceptedLocal = false;
    if (adGate.requireSsv || rawSsv) {
      const ssvRes = await resolveAndBuildSsvConsumeWrites(
        env, accessToken, user.uid, "winner_ad_bonus", bonusBcp, rawClaim, rawSsv, nowMillis, nowIso, adGate.network
      );
      if (!ssvRes.ok) {
        if (ssvRes.code === "SSV_PENDING_OR_MISSING" && rawClaim) {
          return await respondPendingSsv(env, accessToken, {
            userUid: user.uid,
            featureKey: "winner_ad_bonus",
            adNetwork: adGate.network,
            claimKey: rawClaim,
            expectedRewardBcp: bonusBcp,
            withdrawableEligible: false,
            message: ssvRes.message,
            nowMs: nowMillis,
            nowIso,
          });
        }
        return jsonResponse({ success: false, code: ssvRes.code, message: ssvRes.message }, ssvRes.status);
      }
      extraWrites.push(...ssvRes.writes);
      ssvVerifiedLocal = true;
    } else if (!rawClaim) {
      return jsonResponse({ success: false, message: "Complete the rewarded ad before claiming bonus." }, 400);
    } else {
      extraWrites.push(buildSingleUseUserAdClaimWrite(env, user.uid, rawClaim, "winner_ad_bonus", bonusBcp, nowIso));
      adCompletionAcceptedLocal = adGate.network === "UNITY" || adGate.network === "META";
    }

    const newBalance = await commitAtomicCredit(
      env,
      accessToken,
      user.uid,
      bonusBcp,
      false, // WINNER_AD_BONUS is strictly non-withdrawable
      "WINNER_AD_BONUS",
      `Winner Ad Bonus • ${String(body.payload?.contestTitle ?? "Game Match").slice(0, 60)}`,
      key,
      extraWrites,
      {
        path: `users/${user.uid}/winner_ad_claims/${safeMatchId}`,
        fields: {
          userId: { stringValue: user.uid },
          roomId: { stringValue: safeMatchId },
          rewardBcp: { integerValue: String(bonusBcp) },
          adNetwork: { stringValue: adNetwork },
          ssvVerified: { booleanValue: ssvVerifiedLocal },
          verificationMode: { stringValue: ssvVerifiedLocal ? "SSV" : "CLIENT_CALLBACK" },
          idempotencyKey: { stringValue: key },
          createdAt: { timestampValue: nowIso },
        },
      },
      { ssvVerified: ssvVerifiedLocal, verificationMode: ssvVerifiedLocal ? "SSV" : "CLIENT_CALLBACK" }
    );
    const diamondCreditLocal = await creditDiamondsAfterBcpCommit(env, accessToken, {
      userId: user.uid,
      placementKey: "winner_ad_bonus",
      source: "WINNER_AD_BONUS_AD",
      referenceId: key,
      idempotencyKey: key,
      description: `Winner Ad Bonus (local match)`,
      ssvVerified: ssvVerifiedLocal,
      adCompletionAccepted: adCompletionAcceptedLocal,
      nowIso,
    });
    return jsonResponse({
      success: true,
      rewardBcp: bonusBcp,
      diamondReward: diamondCreditLocal.rewardDiamonds,
      newDiamondBalance: diamondCreditLocal.newDiamondBalance,
      newBalance,
      ssvVerified: ssvVerifiedLocal,
      verificationMode: ssvVerifiedLocal ? "SSV" : "CLIENT_CALLBACK",
      serverTimeMillis: nowMillis,
    });
  }

  const roomId = sanitizeKey(body.payload?.roomId ?? "");
  if (!roomId) return jsonResponse({ success: false, message: "roomId is required." }, 400);
  const key = sanitizeKey(`winner_ad_${roomId}_${user.uid}`, 120);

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

  const extraWrites: Array<Record<string, unknown>> = [
    {
      currentDocument: { updateTime: readUpdateTime(roomDoc) },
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
  const adGate = requireVerifiedSsvForRewardedAd(adNetwork, env.ALLOW_UNVERIFIED_AD_REWARDS, getSsvAvailability(env));
  if (!adGate.ok) {
    return jsonResponse({ success: false, message: adGate.message }, adGate.status);
  }
  let ssvVerifiedOnline = false;
  let adCompletionAcceptedOnline = false;
  if (adGate.requireSsv || rawSsv) {
    const ssvRes = await resolveAndBuildSsvConsumeWrites(
      env, accessToken, user.uid, "winner_ad_bonus", bonusBcp, rawClaim, rawSsv, nowMillis, nowIso, adGate.network
    );
    if (!ssvRes.ok) {
      if (ssvRes.code === "SSV_PENDING_OR_MISSING" && rawClaim) {
        return await respondPendingSsv(env, accessToken, {
          userUid: user.uid,
          featureKey: "winner_ad_bonus",
          adNetwork: adGate.network,
          claimKey: rawClaim,
          expectedRewardBcp: bonusBcp,
          withdrawableEligible: false,
          message: ssvRes.message,
          nowMs: nowMillis,
          nowIso,
        });
      }
      return jsonResponse({ success: false, code: ssvRes.code, message: ssvRes.message }, ssvRes.status);
    }
    extraWrites.push(...ssvRes.writes);
    ssvVerifiedOnline = true;
  } else if (!rawClaim) {
    return jsonResponse({ success: false, message: "Complete the rewarded ad before claiming bonus." }, 400);
  } else {
    extraWrites.push(buildSingleUseUserAdClaimWrite(env, user.uid, rawClaim, "winner_ad_bonus", bonusBcp, nowIso));
    adCompletionAcceptedOnline = adGate.network === "UNITY" || adGate.network === "META";
  }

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
        ssvVerified: { booleanValue: ssvVerifiedOnline },
        verificationMode: { stringValue: ssvVerifiedOnline ? "SSV" : "CLIENT_CALLBACK" },
        idempotencyKey: { stringValue: key },
        createdAt: { timestampValue: nowIso },
      },
    },
    { ssvVerified: ssvVerifiedOnline, verificationMode: ssvVerifiedOnline ? "SSV" : "CLIENT_CALLBACK" }
  );
  const diamondCreditOnline = await creditDiamondsAfterBcpCommit(env, accessToken, {
    userId: user.uid,
    placementKey: "winner_ad_bonus",
    source: "WINNER_AD_BONUS_AD",
    referenceId: key,
    idempotencyKey: key,
    description: `Winner Ad Bonus (match ${roomId})`,
    ssvVerified: ssvVerifiedOnline,
    adCompletionAccepted: adCompletionAcceptedOnline,
    nowIso,
  });
  return jsonResponse({
    success: true,
    rewardBcp: bonusBcp,
    diamondReward: diamondCreditOnline.rewardDiamonds,
    newDiamondBalance: diamondCreditOnline.newDiamondBalance,
    newBalance,
    ssvVerified: ssvVerifiedOnline,
    verificationMode: ssvVerifiedOnline ? "SSV" : "CLIENT_CALLBACK",
    serverTimeMillis: nowMillis,
  });
}

async function handleReferralApply(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json()) as {
    idempotencyKey?: string;
    payload?: { referralCode?: string };
  };
  return await executeReferralCodeApply(env, accessToken, user, body.payload?.referralCode ?? "");
}

async function handleMultiLevelReferralClaim(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json().catch(() => ({}))) as {
    idempotencyKey?: string;
    payload?: { referralCode?: string; settlePending?: string; payoutIds?: string };
  };
  // Backward compatibility: older clients pass referralCode to /api/referrals/claim.
  const rawCode = String(body.payload?.referralCode ?? "").trim();
  if (rawCode) {
    return await executeReferralCodeApply(env, accessToken, user, rawCode);
  }

  // Settle caller's own PENDING_REFERRER_CLAIM payouts atomically server-side.
  const prefix = docPrefix(env);
  const queryUrl = `https://firestore.googleapis.com/v1/${prefix}:runQuery`;
  const listPending = async (collectionId: string) => {
    const res = await fetch(queryUrl, {
      method: "POST",
      headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
      body: JSON.stringify({
        structuredQuery: {
          from: [{ collectionId }],
          where: {
            compositeFilter: {
              op: "AND",
              filters: [
                { fieldFilter: { field: { fieldPath: "referrerUserId" }, op: "EQUAL", value: { stringValue: user.uid } } },
                { fieldFilter: { field: { fieldPath: "status" }, op: "EQUAL", value: { stringValue: "PENDING_REFERRER_CLAIM" } } },
              ],
            },
          },
          limit: 25,
        },
      }),
    });
    if (!res.ok) {
      const errText = await res.text().catch(() => "");
      throw buildFirestoreQueryFailureError(collectionId, res.status, errText);
    }
    const rows = (await res.json()) as Array<{ document?: Record<string, unknown> }>;
    return rows.map((r) => r.document).filter((d): d is Record<string, unknown> => Boolean(d));
  };

  const [pendingPayouts, pendingRefs] = await Promise.all([
    listPending("referral_payouts"),
    listPending("referrals"),
  ]);

  let totalCredited = 0;
  let lastBalance = 0;
  let failedCount = 0;
  const coveredL1 = new Set<string>();
  const nowIso = new Date().toISOString();

  for (const doc of pendingPayouts) {
    const name = String(doc.name ?? "");
    const docId = name.split("/").pop() ?? "";
    if (!docId) continue;
    const referredUserId = readStringField(doc, "referredUserId", "");
    const level = readIntField(doc, "level", 1);
    const bonus = Math.max(0, Math.min(10000, readIntField(doc, "referrerRewardBcp", 0)));
    const withdrawable = readBoolField(doc, "withdrawableEligible", false);
    const isComm = docId.startsWith("comm_");
    if (!isComm && level === 1 && referredUserId) coveredL1.add(referredUserId);

    const idem = isComm
      ? sanitizeKey(`ref_${docId}_${user.uid}`, 100)
      : sanitizeKey(`ref_L${level}_${referredUserId}_${user.uid}`, 100);
    const extraWrites: Array<Record<string, unknown>> = [
      {
        currentDocument: { updateTime: readUpdateTime(doc) },
        updateMask: { fieldPaths: ["status"] },
        update: {
          name: `${prefix}/referral_payouts/${docId}`,
          fields: { status: { stringValue: "CREDITED" } },
        },
      },
    ];
    try {
      lastBalance = await commitAtomicCredit(
        env,
        accessToken,
        user.uid,
        bonus,
        withdrawable,
        "REFERRAL_BONUS",
        isComm ? `Level ${level} Referral Commission` : `Level ${level} Referral Bonus`,
        idem,
        extraWrites
      );
      totalCredited += bonus;
    } catch {
      failedCount++;
    }
  }

  for (const doc of pendingRefs) {
    const name = String(doc.name ?? "");
    const referredUserId = name.split("/").pop() ?? "";
    if (!referredUserId || coveredL1.has(referredUserId)) continue;
    const bonus = Math.max(0, Math.min(10000, readIntField(doc, "referrerRewardBcp", 0)));
    const withdrawable = readBoolField(doc, "withdrawableEligible", false);
    const idem = sanitizeKey(`ref_host_${user.uid}_${referredUserId}`, 100);
    const extraWrites: Array<Record<string, unknown>> = [
      {
        currentDocument: { updateTime: readUpdateTime(doc) },
        updateMask: { fieldPaths: ["status"] },
        update: {
          name: `${prefix}/referrals/${referredUserId}`,
          fields: { status: { stringValue: "CREDITED" } },
        },
      },
    ];
    try {
      lastBalance = await commitAtomicCredit(
        env,
        accessToken,
        user.uid,
        bonus,
        withdrawable,
        "REFERRAL_BONUS",
        `Referral Bonus (${referredUserId.slice(0, 8)})`,
        idem,
        extraWrites
      );
      totalCredited += bonus;
    } catch {
      failedCount++;
    }
  }

  return jsonResponse({
    success: true,
    rewardBcp: totalCredited,
    newBalance: lastBalance,
    failedCount,
    serverTimeMillis: Date.parse(nowIso),
  });
}

async function executeReferralCodeApply(
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser,
  rawCode: string
): Promise<Response> {
  const code = String(rawCode ?? "").trim().toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 20);
  if (code.length < 4) return jsonResponse({ success: false, message: "Invalid referral code." }, 400);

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
      refereeRewardBcp = Math.max(0, Math.min(10000, Number(parsed.refereeRewardBcp ?? 20)));
      rewardWithdrawableEligible = Boolean(parsed.rewardWithdrawableEligible);
      maxReferrals = Math.max(0, Number(parsed.maxReferralsPerUser ?? 25));
      if (parsed.multiLevelEnabled !== false && Array.isArray(parsed.levels) && parsed.levels.length > 0) {
        levels = parsed.levels.map((l, i) => ({
          level: Number(l.level ?? i + 1),
          rewardBcp: Math.max(0, Math.min(10000, Number(l.rewardBcp ?? 0))),
          enabled: l.enabled !== false,
        }));
      } else {
        levels = [{ level: 1, rewardBcp: Math.max(0, Math.min(10000, Number(parsed.referrerRewardBcp ?? 30))), enabled: true }];
      }
    } catch {
      // keep defaults
    }
  }

  if (!codeDoc) return jsonResponse({ success: false, message: "Referral code not found." }, 404);
  const referrerUid = readStringField(codeDoc, "userId", "");
  const referrerDoc = referrerUid ? await getFirestoreDoc(env, accessToken, `users/${referrerUid}`) : null;
  if (!referrerDoc) {
    return jsonResponse({ success: false, message: "Referrer account not found." }, 404);
  }

  const refCount = readIntField(referrerDoc, "referralCount", 0);
  const eligibility = validateReferralEligibility({
    enabled,
    requesterUid: user.uid,
    referrerUid,
    referrerStatus: readStringField(referrerDoc, "accountStatus", "ACTIVE"),
    existingReferredBy: userDoc ? readStringField(userDoc, "referredBy", "") : "",
    referrerReferredBy: readStringField(referrerDoc, "referredBy", ""),
    referrerChain: readStringArrayField(referrerDoc, "referralChain"),
    referrerReferralCount: refCount,
    maxReferralsPerUser: maxReferrals,
  });
  if (!eligibility.ok) {
    return jsonResponse({ success: false, message: eligibility.message }, eligibility.status);
  }

  const fullChain = eligibility.fullChain;
  const nowIso = new Date().toISOString();
  const prefix = docPrefix(env);
  const refereeDisplay = readStringField(userDoc, "displayName", "Student");

  const extraWrites: Array<Record<string, unknown>> = [
    {
      currentDocument: userDoc ? { updateTime: readUpdateTime(userDoc) } : { exists: false },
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

  // Credit referee first atomically (also creates referrals/{user.uid} once).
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

  // Credit multi-level ancestors idempotently with optimistic concurrency.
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
        currentDocument: { updateTime: readUpdateTime(referrerDoc) },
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
    try {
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
    } catch {
      // Idempotent retry safety: payout already created or concurrent ancestor credit won race.
    }
  }

  return jsonResponse({ success: true, rewardBcp: refereeRewardBcp, newBalance, label: code });
}

function readIntMapField(doc: Record<string, unknown> | null, name: string): Record<string, number> {
  const fields = (doc?.fields as Record<string, { mapValue?: { fields?: Record<string, { integerValue?: string }> } }> | undefined) ?? {};
  const mapFields = fields[name]?.mapValue?.fields ?? {};
  const out: Record<string, number> = {};
  for (const [k, v] of Object.entries(mapFields)) {
    const num = Number(v?.integerValue ?? "0");
    if (Number.isFinite(num) && num >= 0) {
      out[k.toUpperCase()] = Math.floor(num);
    }
  }
  return out;
}

function encodeIntMapField(map: Record<string, number>): Record<string, unknown> {
  const fields: Record<string, { integerValue: string }> = {};
  for (const [k, v] of Object.entries(map)) {
    fields[k.toUpperCase()] = { integerValue: String(Math.max(0, Math.floor(v))) };
  }
  return { mapValue: { fields } };
}

function parseDailyCounterDoc(doc: Record<string, unknown> | null): DailyCounterState {
  return {
    count: readIntField(doc, "count", 0),
    totalBcp: readIntField(doc, "totalBcp", 0),
    methodCounts: readIntMapField(doc, "methodCounts"),
    methodBcp: readIntMapField(doc, "methodBcp"),
  };
}

function readTimestampString(doc: Record<string, unknown> | null, name: string): string {
  const fields = (doc?.fields as Record<string, { timestampValue?: string }> | undefined) ?? {};
  return fields[name]?.timestampValue ?? "";
}

function readUpdateTime(doc: Record<string, unknown> | null): string {
  return typeof doc?.updateTime === "string" ? doc.updateTime : "";
}

function parseWithdrawalConfig(rawPayload: string): {
  systemStatus: string;
  dailyEligibilityEnabled: boolean;
  globalDailyLimitCount: number;
  globalDailyLimitBcp: number;
  dailyTotalWithdrawalBudgetBcp: number;
  requireFixedAmountSelection: boolean;
  fixedWithdrawalAmounts: FixedWithdrawalAmountConfig[];
  eligibilityRules: WithdrawalEligibilityConfig;
  rules: Record<string, WithdrawalRuleConfig>;
} {
  const rules: Record<string, WithdrawalRuleConfig> = {};
  for (const m of SUPPORTED_WITHDRAWAL_METHODS) {
    rules[m] = { ...DEFAULT_WITHDRAWAL_RULES[m] };
  }
  let systemStatus = "ACTIVE";
  let dailyEligibilityEnabled = true;
  let globalDailyLimitCount = 1;
  let globalDailyLimitBcp = 0;
  let dailyTotalWithdrawalBudgetBcp = 0;
  let requireFixedAmountSelection = true;
  let fixedWithdrawalAmounts: FixedWithdrawalAmountConfig[] = [];
  let eligibilityRules: WithdrawalEligibilityConfig = {
    enabled: false,
    requiredTaskBcp: 0,
    requiredDiamondsEarned: 0,
    periodMode: "DAILY",
    manualAdminApprovalRequired: true,
    allowLegacyBalanceOnly: true,
  };

  if (rawPayload) {
    try {
      const parsed = JSON.parse(rawPayload) as {
        withdrawalStatus?: string;
        dailyWithdrawalEligibilityEnabled?: boolean;
        dailyWithdrawalLimitCount?: number;
        globalDailyLimitCount?: number;
        dailyWithdrawalLimitBcp?: number;
        dailyTotalWithdrawalBudgetBcp?: number;
        requireFixedAmountSelection?: boolean;
        fixedWithdrawalAmounts?: Array<Partial<FixedWithdrawalAmountConfig>>;
        eligibilityRules?: Partial<WithdrawalEligibilityConfig>;
        rules?: Record<string, Partial<WithdrawalRuleConfig>>;
        methods?: Array<Partial<WithdrawalRuleConfig> & { method?: string }>;
      };
      if (typeof parsed.withdrawalStatus === "string" && parsed.withdrawalStatus.trim()) {
        systemStatus = parsed.withdrawalStatus.trim().toUpperCase();
      }
      if (typeof parsed.dailyWithdrawalEligibilityEnabled === "boolean") {
        dailyEligibilityEnabled = parsed.dailyWithdrawalEligibilityEnabled;
      }
      const rawGlobalCount =
        typeof parsed.dailyWithdrawalLimitCount === "number"
          ? parsed.dailyWithdrawalLimitCount
          : typeof parsed.globalDailyLimitCount === "number"
            ? parsed.globalDailyLimitCount
            : undefined;
      if (typeof rawGlobalCount === "number" && Number.isFinite(rawGlobalCount)) {
        globalDailyLimitCount = Math.max(0, Math.floor(rawGlobalCount));
      }
      if (typeof parsed.dailyWithdrawalLimitBcp === "number" && Number.isFinite(parsed.dailyWithdrawalLimitBcp)) {
        globalDailyLimitBcp = Math.max(0, Math.floor(parsed.dailyWithdrawalLimitBcp));
      }
      if (typeof parsed.dailyTotalWithdrawalBudgetBcp === "number" && Number.isFinite(parsed.dailyTotalWithdrawalBudgetBcp)) {
        dailyTotalWithdrawalBudgetBcp = Math.max(0, Math.floor(parsed.dailyTotalWithdrawalBudgetBcp));
      }
      if (typeof parsed.requireFixedAmountSelection === "boolean") {
        requireFixedAmountSelection = true;
      }
      if (Array.isArray(parsed.fixedWithdrawalAmounts)) {
        fixedWithdrawalAmounts = parsed.fixedWithdrawalAmounts
          .filter((a) => a && Number.isFinite(Number(a.amountBcp)) && Number(a.amountBcp) > 0)
          .map((a, idx) => ({
            id: sanitizeKey(String(a.id || `amt_${Math.floor(Number(a.amountBcp))}_${idx}`), 40),
            amountBcp: Math.floor(Number(a.amountBcp)),
            enabled: a.enabled !== false,
            label: String(a.label || `${Math.floor(Number(a.amountBcp))} BCP`).slice(0, 40),
          }));
      }
      if (parsed.eligibilityRules && typeof parsed.eligibilityRules === "object") {
        const er = parsed.eligibilityRules;
        const validPeriods: WithdrawalEligibilityPeriod[] = ["DAILY", "LAST_7_DAYS", "LAST_30_DAYS", "LIFETIME"];
        const pMode = String(er.periodMode ?? "DAILY").trim().toUpperCase() as WithdrawalEligibilityPeriod;
        eligibilityRules = {
          enabled: Boolean(er.enabled),
          requiredTaskBcp: Number.isFinite(Number(er.requiredTaskBcp)) ? Math.max(0, Math.floor(Number(er.requiredTaskBcp))) : 0,
          requiredDiamondsEarned: Number.isFinite(Number(er.requiredDiamondsEarned)) ? Math.max(0, Math.floor(Number(er.requiredDiamondsEarned))) : 0,
          periodMode: validPeriods.includes(pMode) ? pMode : "DAILY",
          manualAdminApprovalRequired: er.manualAdminApprovalRequired !== false,
          allowLegacyBalanceOnly: Boolean(er.allowLegacyBalanceOnly),
        };
      }

      const mergeRule = (keyRaw: string, src: Partial<WithdrawalRuleConfig>) => {
        const key = keyRaw.trim().toUpperCase();
        if (!isSupportedWithdrawalMethod(key)) return;
        const base = rules[key];
        rules[key] = {
          enabled: typeof src.enabled === "boolean" ? src.enabled : base.enabled,
          minBcp: typeof src.minBcp === "number" && Number.isFinite(src.minBcp) && src.minBcp > 0 ? Math.floor(src.minBcp) : base.minBcp,
          maxBcp: typeof src.maxBcp === "number" && Number.isFinite(src.maxBcp) && src.maxBcp >= 0 ? Math.floor(src.maxBcp) : base.maxBcp,
          feePercent: typeof src.feePercent === "number" && Number.isFinite(src.feePercent) ? Math.max(0, Math.min(50, src.feePercent)) : base.feePercent,
          fixedFeeBcp: typeof src.fixedFeeBcp === "number" && Number.isFinite(src.fixedFeeBcp) ? Math.max(0, Math.floor(src.fixedFeeBcp)) : base.fixedFeeBcp,
          exchangeRatePerBcp:
            typeof src.exchangeRatePerBcp === "number" && Number.isFinite(src.exchangeRatePerBcp) && src.exchangeRatePerBcp > 0
              ? src.exchangeRatePerBcp
              : base.exchangeRatePerBcp,
          currencyCode: typeof src.currencyCode === "string" && src.currencyCode.trim() ? src.currencyCode.trim().toUpperCase() : base.currencyCode,
          dailyLimitCount: typeof src.dailyLimitCount === "number" && Number.isFinite(src.dailyLimitCount) ? Math.max(0, Math.floor(src.dailyLimitCount)) : base.dailyLimitCount,
          dailyLimitBcp: typeof src.dailyLimitBcp === "number" && Number.isFinite(src.dailyLimitBcp) ? Math.max(0, Math.floor(src.dailyLimitBcp)) : base.dailyLimitBcp,
        };
      };

      if (parsed.rules && typeof parsed.rules === "object") {
        for (const [k, v] of Object.entries(parsed.rules)) {
          if (v && typeof v === "object") mergeRule(k, v);
        }
      }
      if (Array.isArray(parsed.methods)) {
        for (const entry of parsed.methods) {
          if (entry && typeof entry.method === "string") mergeRule(entry.method, entry);
        }
      }
    } catch {
      // Preserve authoritative defaults if legacy payloadJson is malformed.
    }
  }

  return {
    systemStatus,
    dailyEligibilityEnabled,
    globalDailyLimitCount,
    globalDailyLimitBcp,
    dailyTotalWithdrawalBudgetBcp,
    requireFixedAmountSelection,
    fixedWithdrawalAmounts,
    eligibilityRules,
    rules,
  };
}

async function handleAdMobSsvCallback(url: URL, env: Env): Promise<Response> {
  const transactionId = url.searchParams.get("transaction_id") ?? "";
  const signature = url.searchParams.get("signature") ?? "";
  const keyId = url.searchParams.get("key_id") ?? "";
  const customData = url.searchParams.get("custom_data") ?? "";
  const userId = url.searchParams.get("user_id") ?? "";
  const adUnit = url.searchParams.get("ad_unit") ?? "";
  const rewardAmount = url.searchParams.get("reward_amount") ?? "0";
  const rewardItem = url.searchParams.get("reward_item") ?? "";
  const timestampRaw = url.searchParams.get("timestamp") ?? "";

  if (!transactionId || !signature || !keyId || !userId || !customData) {
    return jsonResponse({ success: false, message: "Missing required AdMob SSV parameters" }, 400);
  }

  const nowMs = Date.now();
  if (!timestampRaw || !isSsvTimestampFresh(timestampRaw, nowMs)) {
    return jsonResponse({ success: false, message: "AdMob SSV callback timestamp missing, expired, or invalid" }, 403);
  }

  let verifierKeys: AdMobVerifierKey[] = [];
  try {
    const keysRes = await fetch(ADMOB_VERIFIER_KEYS_ENDPOINT, {
      cf: { cacheTtl: 86400, cacheEverything: true },
    });
    if (!keysRes.ok) {
      return jsonResponse({ success: false, message: "Failed to fetch Google AdMob verifier keys" }, 502);
    }
    const keysBody = (await keysRes.json()) as { keys?: AdMobVerifierKey[] };
    verifierKeys = Array.isArray(keysBody.keys) ? keysBody.keys : [];
  } catch {
    return jsonResponse({ success: false, message: "Unable to load Google AdMob verifier keys" }, 502);
  }

  const verification = await verifyAdMobSsvSignature(url.search, signature, keyId, verifierKeys);
  if (!verification.valid) {
    return jsonResponse(
      { success: false, message: `Invalid AdMob SSV signature: ${verification.reason ?? "verification failed"}` },
      403
    );
  }

  try {
    const accessToken = await getGoogleAccessToken(env);
    const safeTxId = sanitizeKey(transactionId, 120);
    const safeClaimId = sanitizeKey(customData, 120);
    const safeUserId = sanitizeKey(userId, 128);
    const boundSubmissionId = extractSubmissionIdFromCustomData(customData);
    const nowIso = new Date(nowMs).toISOString();
    const prefix = docPrefix(env);

    // Atomic create-only write prevents duplicate or replayed SSV callbacks.
    const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        writes: [
          {
            currentDocument: { exists: false },
            update: {
              name: `${prefix}/ssv_verifications/${safeTxId}`,
              fields: {
                transactionId: { stringValue: safeTxId },
                adNetwork: { stringValue: "ADMOB" },
                verified: { booleanValue: true },
                consumed: { booleanValue: false },
                userId: { stringValue: safeUserId },
                customData: { stringValue: customData.slice(0, 128) },
                customClaimKey: { stringValue: safeClaimId },
                submissionId: { stringValue: boundSubmissionId },
                adUnit: { stringValue: adUnit.slice(0, 128) },
                rewardAmount: { stringValue: rewardAmount.slice(0, 32) },
                rewardItem: { stringValue: rewardItem.slice(0, 64) },
                keyId: { stringValue: keyId.slice(0, 64) },
                callbackTimestampMs: { integerValue: String(Number(timestampRaw) || nowMs) },
                receivedAt: { timestampValue: nowIso },
              },
            },
          },
          {
            currentDocument: { exists: false },
            update: {
              name: `${prefix}/ssv_custom_claims/${safeClaimId}`,
              fields: {
                claimKey: { stringValue: safeClaimId },
                transactionId: { stringValue: safeTxId },
                userId: { stringValue: safeUserId },
                adNetwork: { stringValue: "ADMOB" },
                submissionId: { stringValue: boundSubmissionId },
                receivedAt: { timestampValue: nowIso },
              },
            },
          },
        ],
      }),
    });

    if (!commitRes.ok) {
      const errText = await commitRes.text().catch(() => "");
      if (commitRes.status === 409 || errText.includes("ALREADY_EXISTS") || errText.includes("FAILED_PRECONDITION")) {
        return jsonResponse({ success: false, message: "Duplicate or replayed AdMob SSV callback rejected" }, 409);
      }
      return jsonResponse({ success: false, message: `SSV persistence failed (${commitRes.status})` }, 500);
    }

    return jsonResponse({ success: true, verified: true, transactionId: safeTxId });
  } catch (err) {
    return jsonResponse({ success: false, message: err instanceof Error ? err.message : "SSV error" }, 500);
  }
}

async function handleUnityS2sCallback(url: URL, env: Env): Promise<Response> {
  const secret = env.UNITY_S2S_SECRET?.trim() ?? "";
  if (!secret) {
    return jsonResponse({ success: false, message: "Unity S2S verification is not configured on this server." }, 503);
  }
  const sid = (url.searchParams.get("sid") ?? "").trim();
  const oid = (url.searchParams.get("oid") ?? "").trim();
  const productId = (url.searchParams.get("productid") ?? "").trim();
  const hmac = (url.searchParams.get("hmac") ?? "").trim();
  const tsRaw = (url.searchParams.get("ts") ?? "").trim();
  if (!sid || !oid || !hmac) {
    return jsonResponse({ success: false, message: "Missing required Unity S2S parameters (sid, oid, hmac)" }, 400);
  }
  const nowMs = Date.now();
  if (tsRaw && !isSsvTimestampFresh(tsRaw, nowMs)) {
    return jsonResponse({ success: false, message: "Expired or invalid Unity S2S callback timestamp" }, 403);
  }
  const algo = String(env.UNITY_S2S_ALGO ?? "sha256").trim().toLowerCase() === "md5" ? "md5" : "sha256";
  const verification = await verifyUnityS2sSignature(url.search, secret, algo);
  if (!verification.valid) {
    return jsonResponse({ success: false, message: `Invalid Unity S2S signature: ${verification.reason ?? "failed"}` }, 403);
  }
  const parsedSid = parseUnityS2sSid(sid);
  if (!parsedSid.ok) {
    return jsonResponse({ success: false, message: parsedSid.message }, 400);
  }
  try {
    const accessToken = await getGoogleAccessToken(env);
    const safeTxId = sanitizeKey(`unity_${oid}`, 120);
    const safeClaimId = parsedSid.claimKey;
    const safeUserId = parsedSid.userId;
    const boundSubmissionId = parsedSid.submissionId;
    const nowIso = new Date(nowMs).toISOString();
    const prefix = docPrefix(env);

    const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
      method: "POST",
      headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
      body: JSON.stringify({
        writes: [
          {
            currentDocument: { exists: false },
            update: {
              name: `${prefix}/ssv_verifications/${safeTxId}`,
              fields: {
                transactionId: { stringValue: safeTxId },
                adNetwork: { stringValue: "UNITY" },
                verified: { booleanValue: true },
                consumed: { booleanValue: false },
                userId: { stringValue: safeUserId },
                customData: { stringValue: sid.slice(0, 256) },
                customClaimKey: { stringValue: safeClaimId },
                submissionId: { stringValue: boundSubmissionId },
                adUnit: { stringValue: productId.slice(0, 128) },
                receivedAt: { timestampValue: nowIso },
              },
            },
          },
          {
            currentDocument: { exists: false },
            update: {
              name: `${prefix}/ssv_custom_claims/${safeClaimId}`,
              fields: {
                claimKey: { stringValue: safeClaimId },
                transactionId: { stringValue: safeTxId },
                userId: { stringValue: safeUserId },
                adNetwork: { stringValue: "UNITY" },
                submissionId: { stringValue: boundSubmissionId },
                receivedAt: { timestampValue: nowIso },
              },
            },
          },
        ],
      }),
    });
    if (!commitRes.ok) {
      const errText = await commitRes.text().catch(() => "");
      if (commitRes.status === 409 || errText.includes("ALREADY_EXISTS") || errText.includes("FAILED_PRECONDITION")) {
        return jsonResponse({ success: false, message: "Duplicate or replayed Unity S2S callback rejected" }, 409);
      }
      return jsonResponse({ success: false, message: `Unity S2S persistence failed (${commitRes.status})` }, 500);
    }
    return jsonResponse({ success: true, verified: true, transactionId: safeTxId });
  } catch (err) {
    return jsonResponse({ success: false, message: err instanceof Error ? err.message : "Unity S2S error" }, 500);
  }
}

async function handleMetaSsvCallback(url: URL, env: Env): Promise<Response> {
  const expectedToken = env.META_SSV_TOKEN?.trim() ?? "";
  if (!expectedToken) {
    return jsonResponse({ success: false, message: "Meta SSV verification is not configured on this server." }, 503);
  }
  const token = (url.searchParams.get("token") ?? "").trim();
  const puid = (url.searchParams.get("puid") ?? "").trim();
  const ptid = (url.searchParams.get("ptid") ?? "").trim();
  const pc = (url.searchParams.get("pc") ?? "").trim();
  const tsRaw = (url.searchParams.get("ts") ?? "").trim();
  if (!token || !puid || !ptid) {
    return jsonResponse({ success: false, message: "Missing required Meta SSV parameters (token, puid, ptid)" }, 400);
  }
  const nowMs = Date.now();
  if (tsRaw && !isSsvTimestampFresh(tsRaw, nowMs)) {
    return jsonResponse({ success: false, message: "Expired or invalid Meta SSV callback timestamp" }, 403);
  }
  const check = verifyMetaSsvToken(token, expectedToken);
  if (!check.valid) {
    return jsonResponse({ success: false, message: check.reason ?? "Invalid Meta SSV token" }, 403);
  }
  try {
    const accessToken = await getGoogleAccessToken(env);
    const safeTxId = sanitizeKey(`meta_${ptid}`, 120);
    const safeClaimId = sanitizeKey(pc || ptid, 120);
    const safeUserId = sanitizeKey(puid, 128);
    const nowIso = new Date(nowMs).toISOString();
    const prefix = docPrefix(env);

    const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
      method: "POST",
      headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
      body: JSON.stringify({
        writes: [
          {
            currentDocument: { exists: false },
            update: {
              name: `${prefix}/ssv_verifications/${safeTxId}`,
              fields: {
                transactionId: { stringValue: safeTxId },
                adNetwork: { stringValue: "META" },
                verified: { booleanValue: true },
                consumed: { booleanValue: false },
                userId: { stringValue: safeUserId },
                customData: { stringValue: pc.slice(0, 128) },
                customClaimKey: { stringValue: safeClaimId },
                receivedAt: { timestampValue: nowIso },
              },
            },
          },
          {
            currentDocument: { exists: false },
            update: {
              name: `${prefix}/ssv_custom_claims/${safeClaimId}`,
              fields: {
                claimKey: { stringValue: safeClaimId },
                transactionId: { stringValue: safeTxId },
                userId: { stringValue: safeUserId },
                adNetwork: { stringValue: "META" },
                receivedAt: { timestampValue: nowIso },
              },
            },
          },
        ],
      }),
    });
    if (!commitRes.ok) {
      const errText = await commitRes.text().catch(() => "");
      if (commitRes.status === 409 || errText.includes("ALREADY_EXISTS") || errText.includes("FAILED_PRECONDITION")) {
        return jsonResponse({ success: false, message: "Duplicate or replayed Meta SSV callback rejected" }, 409);
      }
      return jsonResponse({ success: false, message: `Meta SSV persistence failed (${commitRes.status})` }, 500);
    }
    return jsonResponse({ success: true, verified: true, transactionId: safeTxId });
  } catch (err) {
    return jsonResponse({ success: false, message: err instanceof Error ? err.message : "Meta SSV error" }, 500);
  }
}

async function handleTaskRewardClaim(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json()) as {
    submissionId?: string;
    adNetwork?: string;
    verifiedAdClaimId?: string;
    ssvTransactionId?: string;
  };

  const submissionId = sanitizeKey(body.submissionId ?? "", 120);
  const adNetwork = String(body.adNetwork ?? "").trim().toUpperCase();
  const rawClaimId = String(body.verifiedAdClaimId ?? "").trim();
  const rawTxId = String(body.ssvTransactionId ?? "").trim();

  if (!submissionId) {
    return jsonResponse({ success: false, message: "submissionId is required." }, 400);
  }
  const ssvAvail = getSsvAvailability(env);
  if (!isNetworkVerifiedForTaskClaim(adNetwork, ssvAvail)) {
    return jsonResponse(
      {
        success: false,
        message: `${adNetwork || "Selected ad network"} does not have server-side reward verification enabled for task claims. Please use AdMob verified ads.`,
      },
      403
    );
  }
  if (!rawClaimId && !rawTxId) {
    return jsonResponse({ success: false, message: "Server-verified rewarded ad claim is required." }, 400);
  }

  const subPath = `task_submissions/${submissionId}`;
  const subDoc = await getFirestoreDoc(env, accessToken, subPath);
  if (!subDoc) {
    return jsonResponse({ success: false, message: "Task submission not found." }, 404);
  }
  const subOwner = readStringField(subDoc, "userId", "");
  if (subOwner !== user.uid) {
    return jsonResponse({ success: false, message: "Unauthorized task reward claim." }, 403);
  }

  const txIdemKey = sanitizeKey(`task_claim_${user.uid}_${submissionId}`, 120);
  const claimTxDocId = `tx_${txIdemKey}`;
  const subStatus = readStringField(subDoc, "status", "");
  if (subStatus === "CLAIMED") {
    const existingClaimTx = await getFirestoreDoc(env, accessToken, `transactions/${claimTxDocId}`);
    return jsonResponse({
      success: true,
      alreadyClaimed: true,
      rewardBcp: readIntField(subDoc, "rewardBcp", 0),
      newBalance: existingClaimTx ? readIntField(existingClaimTx, "balanceAfter", 0) : 0,
      claimTransactionId: readStringField(subDoc, "claimTransactionId", claimTxDocId),
      message: "Task reward already claimed.",
    });
  }
  const taskIdForClaim = readStringField(subDoc, "taskId", "");
  const parentTaskDoc = taskIdForClaim
    ? await getFirestoreDoc(env, accessToken, `tasks/${taskIdForClaim}`)
    : null;
  const taskEligibility = evaluateTaskEligibilityForClaim({
    submissionStatus: subStatus,
    parentTaskExists: Boolean(parentTaskDoc),
    parentTaskModerationStatus: parentTaskDoc ? readStringField(parentTaskDoc, "moderationStatus", "") : "",
    parentTaskPaidWithDiamonds: parentTaskDoc ? readBoolField(parentTaskDoc, "paidWithDiamonds", false) : false,
  });
  if (!taskEligibility.ok) {
    return jsonResponse({ success: false, message: taskEligibility.message }, taskEligibility.status);
  }
  const parentCat = parentTaskDoc ? readStringField(parentTaskDoc, "category", "") : "";
  const parentProofMode = parentTaskDoc ? readStringField(parentTaskDoc, "proofMode", "") : "";
  if (!isYouTubeViewsCategory(parentCat, parentProofMode)) {
    return jsonResponse(
      {
        success: false,
        message: "Manually approved tasks are automatically credited upon Admin approval. Only YouTube Views tasks use rewarded ad claims.",
      },
      403
    );
  }

  // Resolve the server-verified AdMob SSV record (never trust a client-generated claimId alone).
  let ssvTxId = rawTxId ? sanitizeKey(rawTxId, 120) : "";
  const safeClaimKey = rawClaimId ? sanitizeKey(rawClaimId, 120) : "";
  if (!ssvTxId && safeClaimKey) {
    const indexDoc = await getFirestoreDoc(env, accessToken, `ssv_custom_claims/${safeClaimKey}`);
    if (!indexDoc) {
      return await respondPendingSsv(env, accessToken, {
        userUid: user.uid,
        featureKey: "task_claim",
        adNetwork: adNetwork as "ADMOB" | "UNITY" | "META",
        claimKey: safeClaimKey,
        expectedRewardBcp: Math.max(0, readIntField(subDoc, "rewardBcp", 0)),
        withdrawableEligible: readBoolField(subDoc, "withdrawableEligible", false),
        submissionId,
        message: `Ad completion has not been verified by ${adNetwork} yet. Please retry in a few seconds.`,
        nowMs: Date.now(),
        nowIso: new Date().toISOString(),
      });
    }
    ssvTxId = sanitizeKey(readStringField(indexDoc, "transactionId", ""), 120);
  }

  if (!ssvTxId) {
    return jsonResponse({ success: false, message: "Verified SSV transaction not found." }, 403);
  }

  const ssvPath = `ssv_verifications/${ssvTxId}`;
  const ssvDoc = await getFirestoreDoc(env, accessToken, ssvPath);
  if (!ssvDoc) {
    return jsonResponse({ success: false, message: "Verified SSV record does not exist." }, 403);
  }
  if (!readBoolField(ssvDoc, "verified", false)) {
    return jsonResponse({ success: false, message: "SSV record is not cryptographically verified." }, 403);
  }
  const recordedNetwork = readStringField(ssvDoc, "adNetwork", "");
  if (recordedNetwork !== adNetwork || !isNetworkVerifiedForTaskClaim(recordedNetwork, ssvAvail)) {
    return jsonResponse({ success: false, message: "SSV record network mismatch or unverified network." }, 403);
  }
  const recordedClaimKey = sanitizeKey(readStringField(ssvDoc, "customClaimKey", ""), 120);
  if (safeClaimKey && recordedClaimKey && recordedClaimKey !== safeClaimKey) {
    return jsonResponse({ success: false, message: "SSV verification claim key mismatch." }, 403);
  }
  if (readStringField(ssvDoc, "userId", "") !== user.uid) {
    return jsonResponse({ success: false, message: "SSV verification user mismatch." }, 403);
  }
  if (readBoolField(ssvDoc, "consumed", false)) {
    return jsonResponse({ success: false, message: "This verified ad claim has already been used." }, 409);
  }
  const boundSubmissionId = readStringField(ssvDoc, "submissionId", "");
  if (!isBoundSsvSubmissionValid(boundSubmissionId, submissionId)) {
    return jsonResponse({ success: false, message: "Ad verification is missing or bound to a different task submission." }, 403);
  }
  const receivedAtStr = readTimestampString(ssvDoc, "receivedAt");
  const receivedAtMs = receivedAtStr ? Date.parse(receivedAtStr) : 0;
  const nowMs = Date.now();
  if (!receivedAtMs || !isSsvTimestampFresh(receivedAtMs, nowMs)) {
    return jsonResponse({ success: false, message: "Ad verification expired. Please watch a new rewarded ad." }, 403);
  }

  // Authoritative reward values come strictly from the server-stored APPROVED submission.
  const rewardBcp = Math.max(0, readIntField(subDoc, "rewardBcp", 0));
  const withdrawableEligible = readBoolField(subDoc, "withdrawableEligible", false);
  const taskTitle = readStringField(subDoc, "taskTitle", "Approved Task");
  const adClaimDocId = sanitizeKey(readStringField(ssvDoc, "customClaimKey", ssvTxId), 120);

  const [walletDoc, userDoc] = await Promise.all([
    getFirestoreDoc(env, accessToken, `wallets/${user.uid}`),
    getFirestoreDoc(env, accessToken, `users/${user.uid}`),
  ]);

  const prevEligible = readIntField(walletDoc, "eligibleBalance", 0);
  const prevNonCashable = readIntField(walletDoc, "nonCashableBalance", 0);
  const nextEligible = prevEligible + (withdrawableEligible ? rewardBcp : 0);
  const nextNonCashable = prevNonCashable + (withdrawableEligible ? 0 : rewardBcp);
  const nextTotal = nextEligible + nextNonCashable;
  const nowIso = new Date(nowMs).toISOString();
  const prefix = docPrefix(env);

  const writes: Array<Record<string, unknown>> = [
    // 1. Single-use server-only ad_claims lock prevents reuse across multiple tasks.
    {
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/ad_claims/${adClaimDocId}`,
        fields: {
          claimId: { stringValue: adClaimDocId },
          ssvTransactionId: { stringValue: ssvTxId },
          userId: { stringValue: user.uid },
          submissionId: { stringValue: submissionId },
          adNetwork: { stringValue: adNetwork },
          featureKey: { stringValue: "task_claim" },
          rewardBcp: { integerValue: String(rewardBcp) },
          verifiedByServer: { booleanValue: true },
          createdAt: { timestampValue: nowIso },
        },
      },
    },
    // 2. Mark SSV verification consumed atomically with updateTime precondition.
    {
      currentDocument: { updateTime: readUpdateTime(ssvDoc) },
      updateMask: { fieldPaths: ["consumed", "consumedBySubmissionId", "consumedAt"] },
      update: {
        name: `${prefix}/${ssvPath}`,
        fields: {
          consumed: { booleanValue: true },
          consumedBySubmissionId: { stringValue: submissionId },
          consumedAt: { timestampValue: nowIso },
        },
      },
    },
    // 3. Transition APPROVED -> CLAIMED atomically with updateTime precondition.
    {
      currentDocument: { updateTime: readUpdateTime(subDoc) },
      updateMask: { fieldPaths: ["status", "claimTransactionId", "claimAdNetwork", "verifiedAdClaimId", "claimedAt", "updatedAt"] },
      update: {
        name: `${prefix}/${subPath}`,
        fields: {
          status: { stringValue: "CLAIMED" },
          claimTransactionId: { stringValue: claimTxDocId },
          claimAdNetwork: { stringValue: adNetwork },
          verifiedAdClaimId: { stringValue: ssvTxId },
          claimedAt: { timestampValue: nowIso },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
  ];

  const taskPendingSettle = await buildPendingAdRewardSettleWriteIfExists(
    env,
    accessToken,
    user.uid,
    safeClaimKey || adClaimDocId,
    adNetwork as "ADMOB" | "UNITY" | "META",
    ssvTxId,
    rewardBcp,
    claimTxDocId,
    nowMs,
    nowIso
  );
  if (taskPendingSettle && !taskPendingSettle.ok) {
    return jsonResponse({ success: false, message: taskPendingSettle.message }, taskPendingSettle.status);
  }
  if (taskPendingSettle?.ok && taskPendingSettle.write) {
    writes.push(taskPendingSettle.write);
  }

  if (rewardBcp > 0) {
    writes.push(
      {
        currentDocument: walletDoc ? { updateTime: readUpdateTime(walletDoc) } : { exists: false },
        update: {
          name: `${prefix}/wallets/${user.uid}`,
          fields: {
            userId: { stringValue: user.uid },
            totalBalance: { integerValue: String(nextTotal) },
            eligibleBalance: { integerValue: String(nextEligible) },
            nonCashableBalance: { integerValue: String(nextNonCashable) },
            gamePointsBalance: { integerValue: String(readIntField(walletDoc, "gamePointsBalance", 0)) },
            pendingReserved: { integerValue: String(readIntField(walletDoc, "pendingReserved", 0)) },
            lifetimeEarned: { integerValue: String(readIntField(walletDoc, "lifetimeEarned", 0) + rewardBcp) },
            lifetimeWithdrawn: { integerValue: String(readIntField(walletDoc, "lifetimeWithdrawn", 0)) },
            updatedAt: { timestampValue: nowIso },
          },
        },
      },
      {
        currentDocument: { exists: false },
        update: {
          name: `${prefix}/transactions/${claimTxDocId}`,
          fields: {
            userId: { stringValue: user.uid },
            type: { stringValue: "CREDIT" },
            source: { stringValue: "TASK_REWARD" },
            amount: { integerValue: String(rewardBcp) },
            withdrawableEligible: { booleanValue: withdrawableEligible },
            currencyBucket: { stringValue: "BCP" },
            status: { stringValue: "COMPLETED" },
            description: { stringValue: `Task reward claimed: ${taskTitle}`.slice(0, 240) },
            referenceId: { stringValue: submissionId },
            idempotencyKey: { stringValue: txIdemKey },
            balanceAfter: { integerValue: String(nextTotal) },
            ssvVerified: { booleanValue: true },
            verificationMode: { stringValue: "SSV" },
            createdAt: { timestampValue: nowIso },
            updatedAt: { timestampValue: nowIso },
          },
        },
      }
    );
    if (userDoc) {
      writes.push({
        currentDocument: { updateTime: readUpdateTime(userDoc) },
        updateMask: { fieldPaths: ["totalBcpEarned", "updatedAt"] },
        update: {
          name: `${prefix}/users/${user.uid}`,
          fields: {
            totalBcpEarned: { integerValue: String(readIntField(userDoc, "totalBcpEarned", 0) + rewardBcp) },
            updatedAt: { timestampValue: nowIso },
          },
        },
      });
    }
  }

  // Settle creator's locked marketplace budget & increment completedParticipants atomically.
  // For non-marketplace tasks, verify the parent task updateTime unchanged so concurrent Admin rejection blocks claiming.
  if (taskIdForClaim && parentTaskDoc) {
    const taskDoc = parentTaskDoc;
    if (readBoolField(taskDoc, "paidWithDiamonds", false)) {
      const creatorUid = readStringField(taskDoc, "createdByUserId", "");
      const reqPart = Math.max(1, readIntField(taskDoc, "requiredParticipants", 1));
      const curDone = Math.max(0, readIntField(taskDoc, "completedParticipants", 0));
      const nextDone = curDone + 1;
      const locked = Math.max(0, readIntField(taskDoc, "diamondBudgetLocked", 0));
      const settled = Math.max(0, readIntField(taskDoc, "diamondBudgetSettled", 0));
      const refunded = Math.max(0, readIntField(taskDoc, "diamondBudgetRefunded", 0));
      const costPer = Math.max(0, readIntField(taskDoc, "diamondCostPerParticipant", 0));
      const settleAmt = Math.min(costPer, Math.max(0, locked - settled - refunded));
      const stillOpen = nextDone < reqPart;
      writes.push({
        currentDocument: { updateTime: readUpdateTime(taskDoc) },
        updateMask: { fieldPaths: ["completedParticipants", "diamondBudgetSettled", "active", "updatedAt"] },
        update: {
          name: `${prefix}/tasks/${taskIdForClaim}`,
          fields: {
            completedParticipants: { integerValue: String(nextDone) },
            diamondBudgetSettled: { integerValue: String(settled + settleAmt) },
            active: { booleanValue: readBoolField(taskDoc, "active", false) && stillOpen },
            updatedAt: { timestampValue: nowIso },
          },
        },
      });
      if (creatorUid && settleAmt > 0) {
        const creatorDiaDoc = await getFirestoreDoc(env, accessToken, `diamond_wallets/${creatorUid}`);
        if (creatorDiaDoc) {
          const prevLocked = Math.max(0, readIntField(creatorDiaDoc, "lockedBalance", 0));
          writes.push({
            currentDocument: { updateTime: readUpdateTime(creatorDiaDoc) },
            updateMask: { fieldPaths: ["lockedBalance", "updatedAt"] },
            update: {
              name: `${prefix}/diamond_wallets/${creatorUid}`,
              fields: {
                lockedBalance: { integerValue: String(Math.max(0, prevLocked - settleAmt)) },
                updatedAt: { timestampValue: nowIso },
              },
            },
          });
        }
        writes.push({
          currentDocument: { exists: false },
          update: {
            name: `${prefix}/diamond_ledger/${sanitizeKey(`dia_stl_${submissionId}`, 120)}`,
            fields: {
              transactionId: { stringValue: sanitizeKey(`dia_stl_${submissionId}`, 120) },
              userId: { stringValue: creatorUid },
              type: { stringValue: "DEBIT" },
              amount: { integerValue: String(settleAmt) },
              source: { stringValue: "TASK_BUDGET_SETTLED" },
              referenceId: { stringValue: submissionId },
              description: { stringValue: `Participant claim settled for task: ${taskTitle}`.slice(0, 240) },
              status: { stringValue: "COMPLETED" },
              balanceAfter: { integerValue: String(readIntField(creatorDiaDoc, "balance", 0)) },
              createdAt: { timestampValue: nowIso },
            },
          },
        });
      }
    } else {
      writes.push({
        currentDocument: { updateTime: readUpdateTime(taskDoc) },
        verify: `${prefix}/tasks/${taskIdForClaim}`,
      });
    }
  }

  writes.push({
    update: {
      name: `${prefix}/users/${user.uid}/notifications/${sanitizeKey(`notif_task_claim_${submissionId}`, 120)}`,
      fields: {
        userId: { stringValue: user.uid },
        title: { stringValue: "Task Reward Claimed" },
        body: { stringValue: "Your approved task reward has been added to your wallet." },
        category: { stringValue: "TASK_CLAIMED" },
        deepLinkRoute: { stringValue: "tasks" },
        read: { booleanValue: false },
        createdAt: { timestampValue: nowIso },
        updatedAt: { timestampValue: nowIso },
      },
    },
  });

  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ writes }),
  });

  if (!commitRes.ok) {
    const errText = await commitRes.text().catch(() => "");
    if (commitRes.status === 409 || errText.includes("ALREADY_EXISTS") || errText.includes("FAILED_PRECONDITION")) {
      return jsonResponse({ success: false, message: "Concurrent or duplicate task claim rejected. Please refresh." }, 409);
    }
    return jsonResponse({ success: false, message: `Task claim commit failed (${commitRes.status})` }, 500);
  }

  const taskDiamondCredit = await creditDiamondsAfterBcpCommit(env, accessToken, {
    userId: user.uid,
    placementKey: "task_claim",
    source: "TASK_CLAIM_AD",
    referenceId: submissionId,
    idempotencyKey: `task_claim_${submissionId}`,
    description: `Task claim rewarded ad: ${taskTitle}`,
    ssvVerified: true,
    nowIso,
  });

  return jsonResponse({
    success: true,
    rewardBcp,
    diamondReward: taskDiamondCredit.rewardDiamonds,
    newDiamondBalance: taskDiamondCredit.newDiamondBalance,
    newBalance: nextTotal,
    claimTransactionId: claimTxDocId,
    verifiedSsvTransactionId: ssvTxId,
    message: "Task reward verified and credited.",
  });
}

async function handleWithdrawalRequest(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json()) as {
    method?: string;
    amountBcp?: number;
    paymentDetails?: string;
    idempotencyKey?: string;
  };
  const trimmedDetails = String(body.paymentDetails ?? "").trim();
  const rawMethod = String(body.method ?? "").trim().toUpperCase();
  const rawIdemKey = sanitizeKey(body.idempotencyKey ?? "", 64);
  if (
    !rawIdemKey ||
    !Number.isFinite(body.amountBcp) ||
    !Number.isInteger(Number(body.amountBcp)) ||
    Number(body.amountBcp) <= 0 ||
    trimmedDetails.length < 3 ||
    trimmedDetails.length > 300
  ) {
    return jsonResponse({ success: false, message: "Invalid withdrawal request payload." }, 400);
  }
  if (!isSupportedWithdrawalMethod(rawMethod)) {
    return jsonResponse({ success: false, message: `Unsupported withdrawal method: ${rawMethod || "unknown"}.` }, 400);
  }

  const amountBcp = Math.floor(Number(body.amountBcp));
  const nowMs = Date.now();
  const nowIso = new Date(nowMs).toISOString();
  const dateKey = nowIso.slice(0, 10); // Authoritative server UTC dateKey

  const wdId = rawIdemKey.startsWith(`wd_${user.uid}_`) ? rawIdemKey : sanitizeKey(`wd_${user.uid}_${rawIdemKey}`, 100);
  const txIdemKey = `wd_res_${wdId}`;
  const txDocId = `tx_${txIdemKey}`;
  const dailyPath = `users/${user.uid}/withdrawal_daily/${dateKey}`;

  const [existingWd, wdSettingsDoc, walletDoc, dailyDoc] = await Promise.all([
    getFirestoreDoc(env, accessToken, `withdrawals/${wdId}`),
    getFirestoreDoc(env, accessToken, "app_settings/withdrawal"),
    getFirestoreDoc(env, accessToken, `wallets/${user.uid}`),
    getFirestoreDoc(env, accessToken, dailyPath),
  ]);

  if (existingWd) {
    return jsonResponse({ success: false, message: "Duplicate withdrawal request blocked." }, 409);
  }

  const cfg = parseWithdrawalConfig(readStringField(wdSettingsDoc, "payloadJson", ""));
  if (cfg.systemStatus === "HOLD") {
    return jsonResponse({ success: false, message: "Withdrawals are temporarily on HOLD by Admin." }, 403);
  }
  if (cfg.systemStatus === "DEACTIVATED") {
    return jsonResponse({ success: false, message: "Withdrawals are currently deactivated by Admin." }, 403);
  }

  const rule = cfg.rules[rawMethod];
  const fixedCheck = validateFixedWithdrawalAmountSelection(
    amountBcp,
    cfg.fixedWithdrawalAmounts,
    true
  );
  if (!fixedCheck.ok) {
    return jsonResponse({ success: false, message: fixedCheck.message }, fixedCheck.status);
  }
  const calc = calculateWithdrawalBreakdown(amountBcp, rule, false);
  if (!calc.ok) {
    return jsonResponse({ success: false, message: calc.message }, 400);
  }
  const breakdown = calc.breakdown;

  const payoutGate = await checkWithdrawalPayoutGate(env, accessToken, user.uid, cfg, dateKey, amountBcp, nowMs);
  if (!payoutGate.ok) {
    return jsonResponse({ success: false, message: payoutGate.message, lockReasons: payoutGate.lockReasons }, 403);
  }

  const currentDaily = parseDailyCounterDoc(dailyDoc);
  const quotaResult = evaluateAndIncrementDailyQuota(currentDaily, rawMethod, amountBcp, {
    dailyEligibilityEnabled: cfg.dailyEligibilityEnabled,
    globalDailyLimitCount: cfg.globalDailyLimitCount,
    globalDailyLimitBcp: cfg.globalDailyLimitBcp,
    methodDailyLimitCount: rule.dailyLimitCount,
    methodDailyLimitBcp: rule.dailyLimitBcp,
  });
  if (!quotaResult.ok) {
    return jsonResponse({ success: false, message: quotaResult.message }, quotaResult.status);
  }

  const eligible = readIntField(walletDoc, "eligibleBalance", 0);
  const nonCashable = readIntField(walletDoc, "nonCashableBalance", 0);
  const pendingReserved = readIntField(walletDoc, "pendingReserved", 0);
  const allocResult = allocateAllBcpWithdrawal(eligible, nonCashable, amountBcp);
  if (!allocResult.ok) {
    return jsonResponse({ success: false, message: allocResult.message }, 400);
  }
  const alloc = allocResult.allocation;
  const newPending = pendingReserved + amountBcp;
  const prefix = docPrefix(env);

  const writes: Array<Record<string, unknown>> = [];
  if (payoutGate.platformDailyWrite) {
    writes.push(payoutGate.platformDailyWrite);
  }
  writes.push(
    {
      currentDocument: dailyDoc ? { updateTime: readUpdateTime(dailyDoc) } : { exists: false },
      update: {
        name: `${prefix}/${dailyPath}`,
        fields: {
          userId: { stringValue: user.uid },
          dateKey: { stringValue: dateKey },
          count: { integerValue: String(quotaResult.next.count) },
          totalBcp: { integerValue: String(quotaResult.next.totalBcp) },
          methodCounts: encodeIntMapField(quotaResult.next.methodCounts),
          methodBcp: encodeIntMapField(quotaResult.next.methodBcp),
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: walletDoc ? { updateTime: readUpdateTime(walletDoc) } : { exists: false },
      update: {
        name: `${prefix}/wallets/${user.uid}`,
        fields: {
          userId: { stringValue: user.uid },
          totalBalance: { integerValue: String(alloc.newTotal) },
          eligibleBalance: { integerValue: String(alloc.newEligible) },
          nonCashableBalance: { integerValue: String(alloc.newNonCashable) },
          gamePointsBalance: { integerValue: String(readIntField(walletDoc, "gamePointsBalance", 0)) },
          pendingReserved: { integerValue: String(newPending) },
          lifetimeEarned: { integerValue: String(readIntField(walletDoc, "lifetimeEarned", 0)) },
          lifetimeWithdrawn: { integerValue: String(readIntField(walletDoc, "lifetimeWithdrawn", 0)) },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/withdrawals/${wdId}`,
        fields: {
          userId: { stringValue: user.uid },
          method: { stringValue: rawMethod },
          amountBcp: { integerValue: String(breakdown.amountBcp) },
          feeBcp: { integerValue: String(breakdown.feeBcp) },
          netBcp: { integerValue: String(breakdown.netBcp) },
          amountFromEligible: { integerValue: String(alloc.fromEligible) },
          amountFromNonCashable: { integerValue: String(alloc.fromNonCashable) },
          eligibleBalanceBefore: { integerValue: String(eligible) },
          nonCashableBalanceBefore: { integerValue: String(nonCashable) },
          exchangeRateAtRequest: { doubleValue: breakdown.exchangeRatePerBcp },
          currencyCode: { stringValue: breakdown.currencyCode },
          estimatedPayoutAmount: { doubleValue: breakdown.finalPayable },
          paymentDetails: { stringValue: trimmedDetails },
          status: { stringValue: "REQUESTED" },
          idempotencyKey: { stringValue: txIdemKey },
          utcDateKey: { stringValue: dateKey },
          createdAt: { timestampValue: nowIso },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/transactions/${txDocId}`,
        fields: {
          userId: { stringValue: user.uid },
          type: { stringValue: "WITHDRAWAL_RESERVE" },
          source: { stringValue: "WITHDRAWAL" },
          amount: { integerValue: String(breakdown.amountBcp) },
          withdrawableEligible: { booleanValue: true },
          currencyBucket: { stringValue: "BCP" },
          status: { stringValue: "PENDING" },
          description: { stringValue: `Reserved ${breakdown.amountBcp} BCP for ${rawMethod} withdrawal` },
          referenceId: { stringValue: wdId },
          idempotencyKey: { stringValue: txIdemKey },
          balanceAfter: { integerValue: String(alloc.newTotal) },
          amountFromEligible: { integerValue: String(alloc.fromEligible) },
          amountFromNonCashable: { integerValue: String(alloc.fromNonCashable) },
          createdAt: { timestampValue: nowIso },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
    {
      update: {
        name: `${prefix}/users/${user.uid}/notifications/${sanitizeKey(`notif_${wdId}`, 120)}`,
        fields: {
          userId: { stringValue: user.uid },
          title: { stringValue: "Withdrawal Requested" },
          body: { stringValue: `Your ${rawMethod} withdrawal request has been submitted for review.` },
          category: { stringValue: "WITHDRAWAL_SUBMITTED" },
          deepLinkRoute: { stringValue: "withdraw" },
          read: { booleanValue: false },
          createdAt: { timestampValue: nowIso },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
  );

  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ writes }),
  });

  if (!commitRes.ok) {
    const errText = await commitRes.text().catch(() => "");
    if (commitRes.status === 409 || errText.includes("ALREADY_EXISTS") || errText.includes("FAILED_PRECONDITION")) {
      return jsonResponse({ success: false, message: "Concurrent withdrawal request rejected. Please retry." }, 409);
    }
    return jsonResponse({ success: false, message: `Withdrawal commit failed (${commitRes.status})` }, 500);
  }

  return jsonResponse({
    success: true,
    withdrawalId: wdId,
    method: rawMethod,
    amountBcp: breakdown.amountBcp,
    feeBcp: breakdown.feeBcp,
    netBcp: breakdown.netBcp,
    exchangeRateAtRequest: breakdown.exchangeRatePerBcp,
    currencyCode: breakdown.currencyCode,
    estimatedPayoutAmount: breakdown.finalPayable,
    amountFromEligible: alloc.fromEligible,
    amountFromNonCashable: alloc.fromNonCashable,
    eligibleBalanceBefore: eligible,
    nonCashableBalanceBefore: nonCashable,
    newBalance: alloc.newTotal,
    status: "REQUESTED",
    idempotencyKey: txIdemKey,
    utcDateKey: dateKey,
    serverTimeMillis: nowMs,
    message: "Withdrawal submitted and reserved atomically.",
  });
}

async function handleWithdrawalCancel(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json()) as { withdrawalId?: string };
  const wdId = sanitizeKey(body.withdrawalId ?? "", 120);
  if (!wdId) {
    return jsonResponse({ success: false, message: "withdrawalId is required." }, 400);
  }

  const wdPath = `withdrawals/${wdId}`;
  const relKey = `wd_rel_${wdId}`;
  const relTxId = `tx_${relKey}`;
  const nowMs = Date.now();
  const nowIso = new Date(nowMs).toISOString();
  const todayUtcDateKey = nowIso.slice(0, 10);

  const [wdDoc, relTxDoc, walletDoc] = await Promise.all([
    getFirestoreDoc(env, accessToken, wdPath),
    getFirestoreDoc(env, accessToken, `transactions/${relTxId}`),
    getFirestoreDoc(env, accessToken, `wallets/${user.uid}`),
  ]);

  if (!wdDoc) {
    return jsonResponse({ success: false, message: "Withdrawal request not found." }, 404);
  }
  if (readStringField(wdDoc, "userId", "") !== user.uid) {
    return jsonResponse({ success: false, message: "Unauthorized cancellation." }, 403);
  }
  const status = readStringField(wdDoc, "status", "");
  if (status !== "REQUESTED" && status !== "PENDING") {
    return jsonResponse({ success: false, message: "Only REQUESTED or PENDING withdrawals can be cancelled." }, 409);
  }
  if (relTxDoc) {
    return jsonResponse({ success: false, message: "Withdrawal funds were already released." }, 409);
  }

  const amountBcp = readIntField(wdDoc, "amountBcp", 0);
  const methodKey = readStringField(wdDoc, "method", "UPI").toUpperCase();
  const wdIdemKey = readStringField(wdDoc, "idempotencyKey", "");

  let fromEligible = readIntField(wdDoc, "amountFromEligible", -1);
  let fromNonCashable = readIntField(wdDoc, "amountFromNonCashable", -1);
  if (fromEligible < 0 || fromNonCashable < 0 || fromEligible + fromNonCashable !== amountBcp) {
    // Legacy compatibility: inspect reserve transaction if withdrawal lacks explicit split fields.
    const reserveTxDoc = wdIdemKey
      ? await getFirestoreDoc(env, accessToken, `transactions/tx_${wdIdemKey}`)
      : null;
    const rElig = readIntField(reserveTxDoc, "amountFromEligible", -1);
    const rNonCash = readIntField(reserveTxDoc, "amountFromNonCashable", -1);
    if (rElig >= 0 && rNonCash >= 0 && rElig + rNonCash === amountBcp) {
      fromEligible = rElig;
      fromNonCashable = rNonCash;
    } else {
      // Conservative legacy fallback: restore into nonCashableBalance (never convert non-cashable into eligible).
      fromEligible = 0;
      fromNonCashable = amountBcp;
    }
  }

  const prevEligible = readIntField(walletDoc, "eligibleBalance", 0);
  const prevNonCashable = readIntField(walletDoc, "nonCashableBalance", 0);
  const prevPending = readIntField(walletDoc, "pendingReserved", 0);
  const newEligible = prevEligible + fromEligible;
  const newNonCashable = prevNonCashable + fromNonCashable;
  const newTotal = newEligible + newNonCashable;
  const newPending = Math.max(0, prevPending - amountBcp);

  const createdAtStr = readTimestampString(wdDoc, "createdAt");
  const wdDateKey =
    readStringField(wdDoc, "utcDateKey", "") ||
    (createdAtStr && createdAtStr.length >= 10 ? createdAtStr.slice(0, 10) : "");

  const prefix = docPrefix(env);
  const writes: Array<Record<string, unknown>> = [
    {
      currentDocument: { updateTime: readUpdateTime(wdDoc) },
      updateMask: { fieldPaths: ["status", "updatedAt"] },
      update: {
        name: `${prefix}/${wdPath}`,
        fields: {
          status: { stringValue: "CANCELLED" },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: walletDoc ? { updateTime: readUpdateTime(walletDoc) } : { exists: false },
      update: {
        name: `${prefix}/wallets/${user.uid}`,
        fields: {
          userId: { stringValue: user.uid },
          totalBalance: { integerValue: String(newTotal) },
          eligibleBalance: { integerValue: String(newEligible) },
          nonCashableBalance: { integerValue: String(newNonCashable) },
          gamePointsBalance: { integerValue: String(readIntField(walletDoc, "gamePointsBalance", 0)) },
          pendingReserved: { integerValue: String(newPending) },
          lifetimeEarned: { integerValue: String(readIntField(walletDoc, "lifetimeEarned", 0)) },
          lifetimeWithdrawn: { integerValue: String(readIntField(walletDoc, "lifetimeWithdrawn", 0)) },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/transactions/${relTxId}`,
        fields: {
          userId: { stringValue: user.uid },
          type: { stringValue: "WITHDRAWAL_RELEASE" },
          source: { stringValue: "WITHDRAWAL" },
          amount: { integerValue: String(amountBcp) },
          withdrawableEligible: { booleanValue: fromEligible > 0 },
          currencyBucket: { stringValue: "BCP" },
          status: { stringValue: "COMPLETED" },
          description: { stringValue: `Released ${amountBcp} BCP from cancelled withdrawal` },
          referenceId: { stringValue: wdId },
          idempotencyKey: { stringValue: relKey },
          balanceAfter: { integerValue: String(newTotal) },
          amountFromEligible: { integerValue: String(fromEligible) },
          amountFromNonCashable: { integerValue: String(fromNonCashable) },
          createdAt: { timestampValue: nowIso },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
  ];

  // Cancellation Quota Policy: restore quota ONLY once when cancelled on the same server UTC date.
  const alreadyQuotaRestored = readBoolField(wdDoc, "quotaRestored", false);
  let quotaRestored = false;
  if (
    canRestoreQuotaOnCancel({
      status,
      alreadyQuotaRestored,
      withdrawalUtcDateKey: wdDateKey,
      todayUtcDateKey,
    })
  ) {
    const dailyPath = `users/${user.uid}/withdrawal_daily/${todayUtcDateKey}`;
    const dailyDoc = await getFirestoreDoc(env, accessToken, dailyPath);
    if (dailyDoc) {
      const dec = decrementDailyQuotaForCancellation(
        parseDailyCounterDoc(dailyDoc),
        methodKey,
        amountBcp,
        wdDateKey,
        todayUtcDateKey
      );
      if (dec.restored) {
        quotaRestored = true;
        // Mark quotaRestored atomically on the withdrawal doc so duplicate cancel can never double-restore.
        writes[0] = {
          currentDocument: { updateTime: readUpdateTime(wdDoc) },
          updateMask: { fieldPaths: ["status", "quotaRestored", "quotaRestoredAt", "updatedAt"] },
          update: {
            name: `${prefix}/${wdPath}`,
            fields: {
              status: { stringValue: "CANCELLED" },
              quotaRestored: { booleanValue: true },
              quotaRestoredAt: { timestampValue: nowIso },
              updatedAt: { timestampValue: nowIso },
            },
          },
        };
        writes.push({
          currentDocument: { updateTime: readUpdateTime(dailyDoc) },
          update: {
            name: `${prefix}/${dailyPath}`,
            fields: {
              userId: { stringValue: user.uid },
              dateKey: { stringValue: todayUtcDateKey },
              count: { integerValue: String(dec.next.count) },
              totalBcp: { integerValue: String(dec.next.totalBcp) },
              methodCounts: encodeIntMapField(dec.next.methodCounts),
              methodBcp: encodeIntMapField(dec.next.methodBcp),
              updatedAt: { timestampValue: nowIso },
            },
          },
        });
      }
    }
    const platformRestore = await buildPlatformBudgetRestoreWrite(env, accessToken, todayUtcDateKey, amountBcp, nowIso);
    if (platformRestore) {
      writes.push(platformRestore);
    }
  }

  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ writes }),
  });

  if (!commitRes.ok) {
    const errText = await commitRes.text().catch(() => "");
    if (commitRes.status === 409 || errText.includes("ALREADY_EXISTS") || errText.includes("FAILED_PRECONDITION")) {
      return jsonResponse({ success: false, message: "Concurrent cancellation conflict. Please refresh." }, 409);
    }
    return jsonResponse({ success: false, message: `Withdrawal cancel commit failed (${commitRes.status})` }, 500);
  }

  return jsonResponse({
    success: true,
    withdrawalId: wdId,
    amountBcp,
    amountFromEligible: fromEligible,
    amountFromNonCashable: fromNonCashable,
    newBalance: newTotal,
    quotaRestored,
    status: "CANCELLED",
    message: quotaRestored
      ? "Withdrawal cancelled, exact balances restored, and today's daily quota released."
      : "Withdrawal cancelled and exact balances restored.",
  });
}

async function handleWithdrawalQuota(
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const nowMs = Date.now();
  const utcDateKey = computeUtcDateKey(nowMs);
  const [wdSettingsDoc, dailyDoc] = await Promise.all([
    getFirestoreDoc(env, accessToken, "app_settings/withdrawal"),
    getFirestoreDoc(env, accessToken, `users/${user.uid}/withdrawal_daily/${utcDateKey}`),
  ]);
  const cfg = parseWithdrawalConfig(readStringField(wdSettingsDoc, "payloadJson", ""));
  const daily = parseDailyCounterDoc(dailyDoc);
  const remainingCount = evaluateRemainingQuotaCount(cfg.globalDailyLimitCount, daily.count);
  return jsonResponse({
    success: true,
    utcDateKey,
    serverTimeMillis: nowMs,
    dailyEligibilityEnabled: cfg.dailyEligibilityEnabled,
    globalLimitCount: cfg.globalDailyLimitCount,
    globalUsedCount: daily.count,
    globalRemainingCount: remainingCount,
    globalLimitBcp: cfg.globalDailyLimitBcp,
    globalUsedBcp: daily.totalBcp,
    methodCounts: daily.methodCounts,
    methodBcp: daily.methodBcp,
    countingPolicy:
      "REQUESTED, PENDING, UNDER_REVIEW, APPROVED, PAID, REJECTED, and FAILED count toward the UTC daily limit. CANCELLED restores quota only once when cancelled on the same server UTC date.",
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
    eventId?: string;
  };

  const targetUser = await getFirestoreDoc(env, accessToken, `users/${body.targetUserId}`);
  const fcmToken = readStringField(targetUser, "fcmToken", "");
  if (fcmToken) {
    const eventId = sanitizeKey(body.eventId || `evt_${Date.now()}_${body.targetUserId.slice(0, 8)}`);
    // Data-only payload guarantees BcpFirebaseMessagingService.onMessageReceived() runs
    // sanitization, deduplication, channel routing, and deep-link allowlisting in all states.
    const fcmPayload = buildDataOnlyFcmMessage({
      token: fcmToken,
      title: body.title,
      body: body.body,
      category: body.category || "SYSTEM",
      deepLinkRoute: body.deepLinkRoute,
      eventId,
    });

    const fcmRes = await fetch(`https://fcm.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/messages:send`, {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify(fcmPayload),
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

  return jsonResponse({ success: true, message: fcmToken ? "FCM data-only push dispatched" : "Saved in-app notification" });
}

// =============================================================================
// BCP Arena Redesign: RBAC, Audit Logs, One-Way Conversion, Marketplace,
// Champions & Redesigned Withdrawal Eligibility
// =============================================================================

async function resolveVerifiedAdminRole(
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<{ authorized: boolean; role: string }> {
  const isBootstrap =
    user.emailVerified && user.email.toLowerCase() === env.BOOTSTRAP_ADMIN_EMAIL.toLowerCase();
  if (isBootstrap) {
    return { authorized: true, role: "SUPER_ADMIN" };
  }
  const adminDoc = await getFirestoreDoc(env, accessToken, `admins/${user.uid}`);
  if (!adminDoc || !readBoolField(adminDoc, "active", false)) {
    return { authorized: false, role: "NONE" };
  }
  const role = readStringField(adminDoc, "role", "MODERATOR").toUpperCase();
  return { authorized: true, role };
}

async function requireAdminPermission(
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser,
  area: AdminPermissionArea
): Promise<{ ok: true; role: string } | { ok: false; response: Response }> {
  const resolved = await resolveVerifiedAdminRole(env, accessToken, user);
  if (!resolved.authorized || !canAdminRolePerform(resolved.role, area)) {
    return {
      ok: false,
      response: jsonResponse(
        { success: false, message: `Admin role (${resolved.role}) does not have permission for ${area}.` },
        403
      ),
    };
  }
  return { ok: true, role: resolved.role };
}

async function writeAdminAuditLog(
  env: Env,
  accessToken: string,
  actor: VerifiedFirebaseUser,
  actorRole: string,
  action: string,
  targetType: string,
  targetId: string,
  reason: string
): Promise<void> {
  const prefix = docPrefix(env);
  const nowIso = new Date().toISOString();
  const logId = sanitizeKey(`aud_${Date.now()}_${actor.uid.slice(0, 8)}_${Math.random().toString(36).slice(2, 7)}`, 120);
  await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      writes: [
        {
          currentDocument: { exists: false },
          update: {
            name: `${prefix}/audit_logs/${logId}`,
            fields: {
              actorUid: { stringValue: actor.uid },
              actorEmail: { stringValue: actor.email },
              actorRole: { stringValue: actorRole },
              action: { stringValue: String(action).slice(0, 80) },
              targetType: { stringValue: String(targetType).slice(0, 60) },
              targetId: { stringValue: String(targetId).slice(0, 120) },
              reason: { stringValue: String(reason).slice(0, 500) },
              createdAt: { timestampValue: nowIso },
            },
          },
        },
      ],
    }),
  }).catch(() => {});
}

async function queryUserDocsSince(
  env: Env,
  accessToken: string,
  collectionId: string,
  userId: string,
  extraFieldFilter?: { fieldPath: string; value: string }
): Promise<Record<string, unknown>[]> {
  const prefix = docPrefix(env);
  const filters: Array<Record<string, unknown>> = [
    {
      fieldFilter: {
        field: { fieldPath: "userId" },
        op: "EQUAL",
        value: { stringValue: userId },
      },
    },
  ];
  if (extraFieldFilter) {
    filters.push({
      fieldFilter: {
        field: { fieldPath: extraFieldFilter.fieldPath },
        op: "EQUAL",
        value: { stringValue: extraFieldFilter.value },
      },
    });
  }
  const where = filters.length === 1 ? filters[0] : { compositeFilter: { op: "AND", filters } };
  const res = await fetch(`https://firestore.googleapis.com/v1/${prefix}:runQuery`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      structuredQuery: {
        from: [{ collectionId }],
        where,
        limit: 500,
      },
    }),
  });
  if (!res.ok) {
    const errText = await res.text().catch(() => "");
    throw buildFirestoreQueryFailureError(collectionId, res.status, errText);
  }
  const rows = (await res.json()) as Array<{ document?: Record<string, unknown> }>;
  return rows.map((r) => r.document).filter((d): d is Record<string, unknown> => Boolean(d));
}

async function listTopLevelDocs(
  env: Env,
  accessToken: string,
  collectionId: string,
  limit = 100
): Promise<Record<string, unknown>[]> {
  const prefix = docPrefix(env);
  const res = await fetch(`https://firestore.googleapis.com/v1/${prefix}:runQuery`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      structuredQuery: {
        from: [{ collectionId }],
        limit,
      },
    }),
  });
  if (!res.ok) {
    const errText = await res.text().catch(() => "");
    throw buildFirestoreQueryFailureError(collectionId, res.status, errText);
  }
  const rows = (await res.json()) as Array<{ document?: Record<string, unknown> }>;
  return rows.map((r) => r.document).filter((d): d is Record<string, unknown> => Boolean(d));
}

async function computeUserEligibilityMetrics(
  env: Env,
  accessToken: string,
  userId: string,
  windowStartMs: number
): Promise<{ taskBcpEarned: number; diamondsEarned: number }> {
  const [userTxs, diaEntries] = await Promise.all([
    queryUserDocsSince(env, accessToken, "transactions", userId),
    queryUserDocsSince(env, accessToken, "diamond_ledger", userId, { fieldPath: "type", value: "CREDIT" }),
  ]);

  const txRecords = userTxs.map((doc) => {
    const docName = typeof doc.name === "string" ? doc.name : "";
    const id = docName.split("/").pop() ?? readStringField(doc, "id", "");
    const createdStr = readTimestampString(doc, "createdAt");
    return {
      id,
      idempotencyKey: readStringField(doc, "idempotencyKey", ""),
      referenceId: readStringField(doc, "referenceId", ""),
      type: readStringField(doc, "type", ""),
      source: readStringField(doc, "source", ""),
      status: readStringField(doc, "status", "COMPLETED"),
      withdrawableEligible: readBoolField(doc, "withdrawableEligible", false),
      currencyBucket: readStringField(doc, "currencyBucket", "BCP"),
      ssvVerified: readBoolField(doc, "ssvVerified", false),
      verificationMode: readStringField(doc, "verificationMode", ""),
      amount: Math.max(0, readIntField(doc, "amount", 0)),
      createdAtMs: createdStr ? Date.parse(createdStr) : 0,
    };
  });
  const taskBcpEarned = aggregateEligibleBcpEarnings(txRecords, windowStartMs).totalBcp;

  let diamondsEarned = 0;
  for (const doc of diaEntries) {
    const source = readStringField(doc, "source", "").toUpperCase();
    if (source.includes("REFUND") || source === "BCP_TO_DIAMOND_CONVERSION") continue;
    const createdStr = readTimestampString(doc, "createdAt");
    const createdMs = createdStr ? Date.parse(createdStr) : 0;
    if (windowStartMs > 0 && (!createdMs || createdMs < windowStartMs)) continue;
    diamondsEarned += Math.max(0, readIntField(doc, "amount", 0));
  }

  return { taskBcpEarned, diamondsEarned };
}

function parseChampionDoc(doc: Record<string, unknown>): ChampionDefinition {
  const name = typeof doc.name === "string" ? doc.name : "";
  const id = name.split("/").pop() ?? readStringField(doc, "id", "");
  const freqRaw = readStringField(doc, "claimFrequency", "ONCE").toUpperCase();
  const claimFrequency: ChampionClaimFrequency =
    freqRaw === "DAILY" ? "DAILY" : freqRaw === "MONTHLY" ? "MONTHLY" : "ONCE";
  const startStr = readTimestampString(doc, "startAt");
  const endStr = readTimestampString(doc, "endAt");
  return {
    id,
    name: readStringField(doc, "name", "Champion"),
    description: readStringField(doc, "description", ""),
    imageUrl: readStringField(doc, "imageUrl", ""),
    requiredTaskBcp: Math.max(0, readIntField(doc, "requiredTaskBcp", 0)),
    requiredDiamonds: Math.max(0, readIntField(doc, "requiredDiamonds", 0)),
    bonusBcp: Math.max(0, readIntField(doc, "bonusBcp", 0)),
    startAtMillis: readIntField(doc, "startAtMillis", 0) || (startStr ? Date.parse(startStr) : 0),
    endAtMillis: readIntField(doc, "endAtMillis", 0) || (endStr ? Date.parse(endStr) : 0),
    active: readBoolField(doc, "active", false),
    claimFrequency,
    eligibilityRuleNote: readStringField(doc, "eligibilityRuleNote", ""),
  };
}

async function handleConvertBcpToDiamond(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json().catch(() => ({}))) as {
    amountBcp?: number;
    direction?: string;
    idempotencyKey?: string;
  };
  if (body.direction && String(body.direction).trim().toUpperCase() !== "BCP_TO_DIAMOND") {
    return jsonResponse(
      { success: false, message: "Only BCP to Diamonds conversion is permitted. Diamonds can never convert into BCP." },
      403
    );
  }
  const safeKey = sanitizeKey(body.idempotencyKey ?? "", 64);
  if (!safeKey || safeKey.length < 6) {
    return jsonResponse({ success: false, message: "A valid idempotencyKey is required." }, 400);
  }
  const config = await readDiamondConfig(env, accessToken);
  const conv = calculateBcpToDiamondConversion(Number(body.amountBcp), config);
  if (!conv.ok) {
    return jsonResponse({ success: false, message: conv.message }, conv.status);
  }

  const txDocId = `tx_conv_${user.uid.slice(0, 12)}_${safeKey}`;
  const diaLedgerId = `dia_conv_${user.uid.slice(0, 12)}_${safeKey}`;
  const [existingTx, walletDoc, diaDoc] = await Promise.all([
    getFirestoreDoc(env, accessToken, `transactions/${txDocId}`),
    getFirestoreDoc(env, accessToken, `wallets/${user.uid}`),
    getFirestoreDoc(env, accessToken, `diamond_wallets/${user.uid}`),
  ]);
  if (existingTx) {
    return jsonResponse({
      success: true,
      alreadyProcessed: true,
      amountBcpDebited: conv.amountBcp,
      diamondsCredited: conv.diamondsCredited,
      newBcpBalance: readIntField(walletDoc, "totalBalance", 0),
      newDiamondBalance: readIntField(diaDoc, "balance", 0),
      message: "Conversion already processed.",
    });
  }

  const prevElig = readIntField(walletDoc, "eligibleBalance", 0);
  const prevNonCash = readIntField(walletDoc, "nonCashableBalance", 0);
  const debit = allocateBcpDebit(prevElig, prevNonCash, conv.amountBcp);
  if (!debit.ok) {
    return jsonResponse({ success: false, message: debit.message }, debit.status);
  }
  const credit = allocateDiamondCredit(
    {
      balance: readIntField(diaDoc, "balance", 0),
      lockedBalance: readIntField(diaDoc, "lockedBalance", 0),
      totalEarned: readIntField(diaDoc, "totalEarned", 0),
      totalSpent: readIntField(diaDoc, "totalSpent", 0),
      totalRefunded: readIntField(diaDoc, "totalRefunded", 0),
    },
    conv.diamondsCredited
  );
  if (!credit.ok) {
    return jsonResponse({ success: false, message: credit.message }, credit.status);
  }

  const nowIso = new Date().toISOString();
  const prefix = docPrefix(env);
  const writes: Array<Record<string, unknown>> = [
    {
      currentDocument: walletDoc ? { updateTime: readUpdateTime(walletDoc) } : { exists: false },
      update: {
        name: `${prefix}/wallets/${user.uid}`,
        fields: {
          userId: { stringValue: user.uid },
          totalBalance: { integerValue: String(debit.allocation.newTotal) },
          eligibleBalance: { integerValue: String(debit.allocation.newEligible) },
          nonCashableBalance: { integerValue: String(debit.allocation.newNonCashable) },
          gamePointsBalance: { integerValue: String(readIntField(walletDoc, "gamePointsBalance", 0)) },
          pendingReserved: { integerValue: String(readIntField(walletDoc, "pendingReserved", 0)) },
          lifetimeEarned: { integerValue: String(readIntField(walletDoc, "lifetimeEarned", 0)) },
          lifetimeWithdrawn: { integerValue: String(readIntField(walletDoc, "lifetimeWithdrawn", 0)) },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: diaDoc ? { updateTime: readUpdateTime(diaDoc) } : { exists: false },
      update: {
        name: `${prefix}/diamond_wallets/${user.uid}`,
        fields: {
          userId: { stringValue: user.uid },
          balance: { integerValue: String(credit.next.balance) },
          lockedBalance: { integerValue: String(readIntField(diaDoc, "lockedBalance", 0)) },
          totalEarned: { integerValue: String(credit.next.totalEarned) },
          totalSpent: { integerValue: String(credit.next.totalSpent) },
          totalRefunded: { integerValue: String(credit.next.totalRefunded) },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/transactions/${txDocId}`,
        fields: {
          userId: { stringValue: user.uid },
          type: { stringValue: "DEBIT" },
          source: { stringValue: "BCP_TO_DIAMOND_CONVERSION" },
          amount: { integerValue: String(conv.amountBcp) },
          withdrawableEligible: { booleanValue: false },
          currencyBucket: { stringValue: "BCP" },
          status: { stringValue: "COMPLETED" },
          description: { stringValue: `Converted ${conv.amountBcp} BCP to ${conv.diamondsCredited} Diamonds (rate: ${conv.rate})` },
          referenceId: { stringValue: diaLedgerId },
          idempotencyKey: { stringValue: safeKey },
          balanceAfter: { integerValue: String(debit.allocation.newTotal) },
          createdAt: { timestampValue: nowIso },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/diamond_ledger/${diaLedgerId}`,
        fields: {
          transactionId: { stringValue: diaLedgerId },
          userId: { stringValue: user.uid },
          type: { stringValue: "CREDIT" },
          amount: { integerValue: String(conv.diamondsCredited) },
          source: { stringValue: "BCP_TO_DIAMOND_CONVERSION" },
          referenceId: { stringValue: txDocId },
          description: { stringValue: `Converted from ${conv.amountBcp} BCP (non-withdrawable)` },
          status: { stringValue: "COMPLETED" },
          balanceAfter: { integerValue: String(credit.next.balance) },
          createdAt: { timestampValue: nowIso },
        },
      },
    },
  ];

  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({ writes }),
  });
  if (!commitRes.ok) {
    const status = commitRes.status === 409 ? 409 : 500;
    return jsonResponse({ success: false, message: "Conversion conflict or commit failure. Please retry." }, status);
  }
  return jsonResponse({
    success: true,
    amountBcpDebited: conv.amountBcp,
    diamondsCredited: conv.diamondsCredited,
    rate: conv.rate,
    newBcpBalance: debit.allocation.newTotal,
    newDiamondBalance: credit.next.balance,
    message: `Converted ${conv.amountBcp} BCP into ${conv.diamondsCredited} Diamonds.`,
  });
}

async function handleAdminTaskModerate(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json().catch(() => ({}))) as {
    taskId?: string;
    action?: string;
    rejectionReason?: string;
  };
  const taskId = sanitizeKey(body.taskId ?? "", 120);
  const action = String(body.action ?? "").trim().toUpperCase();
  const reason = String(body.rejectionReason ?? "").trim().slice(0, 400);
  if (!taskId || (action !== "APPROVE" && action !== "REJECT")) {
    return jsonResponse({ success: false, message: "taskId and action (APPROVE or REJECT) are required." }, 400);
  }

  const taskDoc = await getFirestoreDoc(env, accessToken, `tasks/${taskId}`);
  if (!taskDoc) {
    return jsonResponse({ success: false, message: "Task not found." }, 404);
  }
  const isYt = readBoolField(taskDoc, "isYoutubeTask", false);
  const perm = await requireAdminPermission(env, accessToken, user, isYt ? "YOUTUBE" : "TASKS");
  if (!perm.ok) return perm.response;

  const prefix = docPrefix(env);
  const nowIso = new Date().toISOString();
  const creatorUid = readStringField(taskDoc, "createdByUserId", "");
  const taskTitle = readStringField(taskDoc, "title", "Task");

  const writes: Array<Record<string, unknown>> = [];
  let refundedDiamonds = 0;

  if (action === "APPROVE") {
    writes.push({
      currentDocument: { updateTime: readUpdateTime(taskDoc) },
      updateMask: { fieldPaths: ["active", "moderationStatus", "rejectionReason", "updatedAt"] },
      update: {
        name: `${prefix}/tasks/${taskId}`,
        fields: {
          active: { booleanValue: true },
          moderationStatus: { stringValue: "APPROVED" },
          rejectionReason: { stringValue: "" },
          updatedAt: { timestampValue: nowIso },
        },
      },
    });
  } else {
    const unused = calculateUnusedTaskBudget({
      diamondBudgetLocked: readIntField(taskDoc, "diamondBudgetLocked", 0),
      diamondBudgetSettled: readIntField(taskDoc, "diamondBudgetSettled", 0),
      diamondBudgetRefunded: readIntField(taskDoc, "diamondBudgetRefunded", 0),
    });
    const prevRefunded = readIntField(taskDoc, "diamondBudgetRefunded", 0);
    writes.push({
      currentDocument: { updateTime: readUpdateTime(taskDoc) },
      updateMask: { fieldPaths: ["active", "moderationStatus", "rejectionReason", "diamondBudgetRefunded", "updatedAt"] },
      update: {
        name: `${prefix}/tasks/${taskId}`,
        fields: {
          active: { booleanValue: false },
          moderationStatus: { stringValue: "REJECTED" },
          rejectionReason: { stringValue: reason || "Rejected during Admin compliance review." },
          diamondBudgetRefunded: { integerValue: String(prevRefunded + unused) },
          updatedAt: { timestampValue: nowIso },
        },
      },
    });
    if (creatorUid && unused > 0) {
      const creatorDia = await getFirestoreDoc(env, accessToken, `diamond_wallets/${creatorUid}`);
      const refund = allocateDiamondRefund(
        {
          balance: readIntField(creatorDia, "balance", 0),
          totalEarned: readIntField(creatorDia, "totalEarned", 0),
          totalSpent: readIntField(creatorDia, "totalSpent", 0),
          totalRefunded: readIntField(creatorDia, "totalRefunded", 0),
        },
        unused
      );
      if (refund.ok) {
        refundedDiamonds = refund.refunded;
        const prevLocked = Math.max(0, readIntField(creatorDia, "lockedBalance", 0));
        writes.push(
          {
            currentDocument: creatorDia ? { updateTime: readUpdateTime(creatorDia) } : { exists: false },
            update: {
              name: `${prefix}/diamond_wallets/${creatorUid}`,
              fields: {
                userId: { stringValue: creatorUid },
                balance: { integerValue: String(refund.next.balance) },
                lockedBalance: { integerValue: String(Math.max(0, prevLocked - unused)) },
                totalEarned: { integerValue: String(refund.next.totalEarned) },
                totalSpent: { integerValue: String(refund.next.totalSpent) },
                totalRefunded: { integerValue: String(refund.next.totalRefunded) },
                updatedAt: { timestampValue: nowIso },
              },
            },
          },
          {
            currentDocument: { exists: false },
            update: {
              name: `${prefix}/diamond_ledger/${sanitizeKey(`dia_rj_${taskId}`, 120)}`,
              fields: {
                transactionId: { stringValue: sanitizeKey(`dia_rj_${taskId}`, 120) },
                userId: { stringValue: creatorUid },
                type: { stringValue: "CREDIT" },
                amount: { integerValue: String(unused) },
                source: { stringValue: "TASK_BUDGET_REFUND" },
                referenceId: { stringValue: taskId },
                description: { stringValue: `Unused budget refunded after task rejection: ${taskTitle}`.slice(0, 240) },
                status: { stringValue: "COMPLETED" },
                balanceAfter: { integerValue: String(refund.next.balance) },
                createdAt: { timestampValue: nowIso },
              },
            },
          }
        );
      }
    }
  }

  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({ writes }),
  });
  if (!commitRes.ok) {
    return jsonResponse({ success: false, message: `Moderation commit failed (${commitRes.status}).` }, 500);
  }
  await writeAdminAuditLog(env, accessToken, user, perm.role, `TASK_${action}`, "TASK", taskId, reason || taskTitle);
  return jsonResponse({
    success: true,
    taskId,
    action,
    refundedDiamonds,
    message: action === "APPROVE" ? "Task approved and published live." : `Task rejected. ${refundedDiamonds} unused Diamonds refunded.`,
  });
}

async function handleAdminTaskClose(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json().catch(() => ({}))) as { taskId?: string; reason?: string };
  const taskId = sanitizeKey(body.taskId ?? "", 120);
  if (!taskId) {
    return jsonResponse({ success: false, message: "taskId is required." }, 400);
  }
  const taskDoc = await getFirestoreDoc(env, accessToken, `tasks/${taskId}`);
  if (!taskDoc) {
    return jsonResponse({ success: false, message: "Task not found." }, 404);
  }
  const isYt = readBoolField(taskDoc, "isYoutubeTask", false);
  const perm = await requireAdminPermission(env, accessToken, user, isYt ? "YOUTUBE" : "TASKS");
  if (!perm.ok) return perm.response;

  const unused = calculateUnusedTaskBudget({
    diamondBudgetLocked: readIntField(taskDoc, "diamondBudgetLocked", 0),
    diamondBudgetSettled: readIntField(taskDoc, "diamondBudgetSettled", 0),
    diamondBudgetRefunded: readIntField(taskDoc, "diamondBudgetRefunded", 0),
  });
  const prevRefunded = readIntField(taskDoc, "diamondBudgetRefunded", 0);
  const creatorUid = readStringField(taskDoc, "createdByUserId", "");
  const taskTitle = readStringField(taskDoc, "title", "Task");
  const prefix = docPrefix(env);
  const nowIso = new Date().toISOString();
  const writes: Array<Record<string, unknown>> = [
    {
      currentDocument: { updateTime: readUpdateTime(taskDoc) },
      updateMask: { fieldPaths: ["active", "moderationStatus", "diamondBudgetRefunded", "updatedAt"] },
      update: {
        name: `${prefix}/tasks/${taskId}`,
        fields: {
          active: { booleanValue: false },
          moderationStatus: { stringValue: "CLOSED" },
          diamondBudgetRefunded: { integerValue: String(prevRefunded + unused) },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
  ];
  let refundedDiamonds = 0;
  if (creatorUid && unused > 0) {
    const creatorDia = await getFirestoreDoc(env, accessToken, `diamond_wallets/${creatorUid}`);
    const refund = allocateDiamondRefund(
      {
        balance: readIntField(creatorDia, "balance", 0),
        totalEarned: readIntField(creatorDia, "totalEarned", 0),
        totalSpent: readIntField(creatorDia, "totalSpent", 0),
        totalRefunded: readIntField(creatorDia, "totalRefunded", 0),
      },
      unused
    );
    if (refund.ok) {
      refundedDiamonds = refund.refunded;
      const prevLocked = Math.max(0, readIntField(creatorDia, "lockedBalance", 0));
      writes.push(
        {
          currentDocument: creatorDia ? { updateTime: readUpdateTime(creatorDia) } : { exists: false },
          update: {
            name: `${prefix}/diamond_wallets/${creatorUid}`,
            fields: {
              userId: { stringValue: creatorUid },
              balance: { integerValue: String(refund.next.balance) },
              lockedBalance: { integerValue: String(Math.max(0, prevLocked - unused)) },
              totalEarned: { integerValue: String(refund.next.totalEarned) },
              totalSpent: { integerValue: String(refund.next.totalSpent) },
              totalRefunded: { integerValue: String(refund.next.totalRefunded) },
              updatedAt: { timestampValue: nowIso },
            },
          },
        },
        {
          currentDocument: { exists: false },
          update: {
            name: `${prefix}/diamond_ledger/${sanitizeKey(`dia_cl_${taskId}`, 120)}`,
            fields: {
              transactionId: { stringValue: sanitizeKey(`dia_cl_${taskId}`, 120) },
              userId: { stringValue: creatorUid },
              type: { stringValue: "CREDIT" },
              amount: { integerValue: String(unused) },
              source: { stringValue: "TASK_BUDGET_REFUND" },
              referenceId: { stringValue: taskId },
              description: { stringValue: `Unused budget refunded on task close: ${taskTitle}`.slice(0, 240) },
              status: { stringValue: "COMPLETED" },
              balanceAfter: { integerValue: String(refund.next.balance) },
              createdAt: { timestampValue: nowIso },
            },
          },
        }
      );
    }
  }
  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({ writes }),
  });
  if (!commitRes.ok) {
    return jsonResponse({ success: false, message: `Task close failed (${commitRes.status}).` }, 500);
  }
  await writeAdminAuditLog(env, accessToken, user, perm.role, "TASK_CLOSED", "TASK", taskId, body.reason || `Refunded ${refundedDiamonds} unused Diamonds`);
  return jsonResponse({
    success: true,
    taskId,
    refundedDiamonds,
    message: `Task closed. ${refundedDiamonds} unused Diamonds returned to creator.`,
  });
}

async function handleChampionsProgress(
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const nowMs = Date.now();
  const [championDocs, diaDoc, claimsDocs, metrics] = await Promise.all([
    listTopLevelDocs(env, accessToken, "champions", 100),
    getFirestoreDoc(env, accessToken, `diamond_wallets/${user.uid}`),
    queryUserDocsSince(env, accessToken, "champion_claims", user.uid),
    computeUserEligibilityMetrics(env, accessToken, user.uid, 0),
  ]);
  const heldDiamonds = readIntField(diaDoc, "balance", 0);
  const claimIds = new Set(
    claimsDocs.map((d) => (typeof d.name === "string" ? d.name.split("/").pop() ?? "" : ""))
  );

  const activeChampions = filterActiveChampionsForUser(championDocs.map((doc) => parseChampionDoc(doc)));
  const items = activeChampions.map((c) => {
    const periodKey = computeChampionPeriodKey(c.claimFrequency, nowMs);
    const claimId = buildChampionClaimId(c.id, user.uid, periodKey);
    const legacyClaimId = buildLegacyChampionClaimId(c.id, user.uid, periodKey);
    const alreadyClaimed = claimIds.has(claimId) || claimIds.has(legacyClaimId);
    const evalRes = evaluateChampionEligibility({
      champion: c,
      nowMs,
      eligibleTaskBcpEarned: metrics.taskBcpEarned,
      heldDiamonds,
      alreadyClaimedInPeriod: alreadyClaimed,
    });
    return {
      ...c,
      periodKey,
      alreadyClaimed,
      eligible: evalRes.eligible,
      reasons: evalRes.reasons,
      eligibleTaskBcpEarned: metrics.taskBcpEarned,
      heldDiamonds,
    };
  });

  return jsonResponse({
    success: true,
    serverTimeMillis: nowMs,
    eligibleTaskBcpEarned: metrics.taskBcpEarned,
    heldDiamonds,
    champions: items,
  });
}

async function handleChampionClaim(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json().catch(() => ({}))) as { championId?: string };
  const championId = sanitizeKey(body.championId ?? "", 80);
  if (!championId) {
    return jsonResponse({ success: false, message: "championId is required." }, 400);
  }
  const nowMs = Date.now();
  const nowIso = new Date(nowMs).toISOString();

  const [champDoc, walletDoc, diaDoc, metrics] = await Promise.all([
    getFirestoreDoc(env, accessToken, `champions/${championId}`),
    getFirestoreDoc(env, accessToken, `wallets/${user.uid}`),
    getFirestoreDoc(env, accessToken, `diamond_wallets/${user.uid}`),
    computeUserEligibilityMetrics(env, accessToken, user.uid, 0),
  ]);
  if (!champDoc) {
    return jsonResponse({ success: false, message: "Champion milestone not found." }, 404);
  }
  const c = parseChampionDoc(champDoc);
  if (!c.active) {
    return jsonResponse(
      { success: false, message: "This Champion milestone is currently inactive." },
      403
    );
  }
  const periodKey = computeChampionPeriodKey(c.claimFrequency, nowMs);
  const claimId = buildChampionClaimId(c.id, user.uid, periodKey);
  const legacyClaimId = buildLegacyChampionClaimId(c.id, user.uid, periodKey);
  const [existingClaim, existingLegacyClaim] = await Promise.all([
    getFirestoreDoc(env, accessToken, `champion_claims/${claimId}`),
    legacyClaimId !== claimId
      ? getFirestoreDoc(env, accessToken, `champion_claims/${legacyClaimId}`)
      : Promise.resolve(null),
  ]);
  const alreadyClaimedInPeriod = Boolean(existingClaim || existingLegacyClaim);
  const heldDiamonds = readIntField(diaDoc, "balance", 0);

  const evalRes = evaluateChampionEligibility({
    champion: c,
    nowMs,
    eligibleTaskBcpEarned: metrics.taskBcpEarned,
    heldDiamonds,
    alreadyClaimedInPeriod,
  });
  if (!evalRes.eligible) {
    return jsonResponse(
      { success: false, message: evalRes.reasons[0] ?? "Not eligible for this Champion bonus.", reasons: evalRes.reasons },
      alreadyClaimedInPeriod ? 409 : 403
    );
  }

  const diaNext = c.requiredDiamonds > 0
    ? allocateDiamondDebit(
        {
          balance: heldDiamonds,
          totalEarned: readIntField(diaDoc, "totalEarned", 0),
          totalSpent: readIntField(diaDoc, "totalSpent", 0),
          totalRefunded: readIntField(diaDoc, "totalRefunded", 0),
        },
        c.requiredDiamonds
      )
    : {
        ok: true as const,
        debited: 0,
        next: {
          balance: heldDiamonds,
          totalEarned: readIntField(diaDoc, "totalEarned", 0),
          totalSpent: readIntField(diaDoc, "totalSpent", 0),
          totalRefunded: readIntField(diaDoc, "totalRefunded", 0),
        },
      };
  if (!diaNext.ok) {
    return jsonResponse({ success: false, message: diaNext.message }, diaNext.status);
  }

  const prevEligible = readIntField(walletDoc, "eligibleBalance", 0);
  const prevNonCash = readIntField(walletDoc, "nonCashableBalance", 0);
  const nextEligible = prevEligible + c.bonusBcp;
  const nextTotal = nextEligible + prevNonCash;
  const prefix = docPrefix(env);
  const txId = `tx_${claimId}`;

  const writes: Array<Record<string, unknown>> = [
    // Guard against concurrent Admin edits/deactivation/deletion of the Champion definition during claim commit.
    {
      currentDocument: { updateTime: readUpdateTime(champDoc) },
      verify: `${prefix}/champions/${championId}`,
    },
    {
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/champion_claims/${claimId}`,
        fields: {
          claimId: { stringValue: claimId },
          championId: { stringValue: c.id },
          championName: { stringValue: c.name },
          userId: { stringValue: user.uid },
          periodKey: { stringValue: periodKey },
          diamondsSpent: { integerValue: String(c.requiredDiamonds) },
          bonusBcpCredited: { integerValue: String(c.bonusBcp) },
          createdAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: walletDoc ? { updateTime: readUpdateTime(walletDoc) } : { exists: false },
      update: {
        name: `${prefix}/wallets/${user.uid}`,
        fields: {
          userId: { stringValue: user.uid },
          totalBalance: { integerValue: String(nextTotal) },
          eligibleBalance: { integerValue: String(nextEligible) },
          nonCashableBalance: { integerValue: String(prevNonCash) },
          gamePointsBalance: { integerValue: String(readIntField(walletDoc, "gamePointsBalance", 0)) },
          pendingReserved: { integerValue: String(readIntField(walletDoc, "pendingReserved", 0)) },
          lifetimeEarned: { integerValue: String(readIntField(walletDoc, "lifetimeEarned", 0) + c.bonusBcp) },
          lifetimeWithdrawn: { integerValue: String(readIntField(walletDoc, "lifetimeWithdrawn", 0)) },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/transactions/${txId}`,
        fields: {
          userId: { stringValue: user.uid },
          type: { stringValue: "CREDIT" },
          source: { stringValue: "CHAMPION_BONUS" },
          amount: { integerValue: String(c.bonusBcp) },
          withdrawableEligible: { booleanValue: true },
          currencyBucket: { stringValue: "BCP" },
          status: { stringValue: "COMPLETED" },
          description: { stringValue: `Champion bonus claimed: ${c.name}`.slice(0, 240) },
          referenceId: { stringValue: claimId },
          idempotencyKey: { stringValue: claimId },
          balanceAfter: { integerValue: String(nextTotal) },
          verificationMode: { stringValue: "SYSTEM" },
          createdAt: { timestampValue: nowIso },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
  ];
  if (c.requiredDiamonds > 0) {
    writes.push(
      {
        currentDocument: diaDoc ? { updateTime: readUpdateTime(diaDoc) } : { exists: false },
        update: {
          name: `${prefix}/diamond_wallets/${user.uid}`,
          fields: {
            userId: { stringValue: user.uid },
            balance: { integerValue: String(diaNext.next.balance) },
            lockedBalance: { integerValue: String(readIntField(diaDoc, "lockedBalance", 0)) },
            totalEarned: { integerValue: String(diaNext.next.totalEarned) },
            totalSpent: { integerValue: String(diaNext.next.totalSpent) },
            totalRefunded: { integerValue: String(diaNext.next.totalRefunded) },
            updatedAt: { timestampValue: nowIso },
          },
        },
      },
      {
        currentDocument: { exists: false },
        update: {
          name: `${prefix}/diamond_ledger/${sanitizeKey(`dia_${claimId}`, 120)}`,
          fields: {
            transactionId: { stringValue: sanitizeKey(`dia_${claimId}`, 120) },
            userId: { stringValue: user.uid },
            type: { stringValue: "DEBIT" },
            amount: { integerValue: String(c.requiredDiamonds) },
            source: { stringValue: "CHAMPION_BONUS_REDEMPTION" },
            referenceId: { stringValue: claimId },
            description: { stringValue: `Redeemed for Champion bonus: ${c.name}`.slice(0, 240) },
            status: { stringValue: "COMPLETED" },
            balanceAfter: { integerValue: String(diaNext.next.balance) },
            createdAt: { timestampValue: nowIso },
          },
        },
      }
    );
  }

  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({ writes }),
  });
  if (!commitRes.ok) {
    return jsonResponse({ success: false, message: "Duplicate or concurrent Champion claim blocked." }, 409);
  }
  return jsonResponse({
    success: true,
    championId: c.id,
    bonusBcp: c.bonusBcp,
    diamondsSpent: c.requiredDiamonds,
    newBcpBalance: nextTotal,
    newDiamondBalance: diaNext.next.balance,
    message: `Claimed ${c.bonusBcp} BCP Champion bonus!`,
  });
}

async function handleAdminChampionSave(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const perm = await requireAdminPermission(env, accessToken, user, "CHAMPIONS");
  if (!perm.ok) return perm.response;
  const body = (await request.json().catch(() => ({}))) as Partial<ChampionDefinition>;
  const id = sanitizeKey(body.id || `champ_${Date.now()}`, 80);
  const name = String(body.name ?? "").trim().slice(0, 80);
  if (name.length < 2) {
    return jsonResponse({ success: false, message: "Champion name is required (min 2 chars)." }, 400);
  }
  const bonusBcp = Math.max(1, Math.min(1_000_000, Math.floor(Number(body.bonusBcp ?? 0))));
  const requiredTaskBcp = Math.max(0, Math.min(10_000_000, Math.floor(Number(body.requiredTaskBcp ?? 0))));
  const requiredDiamonds = Math.max(0, Math.min(1_000_000, Math.floor(Number(body.requiredDiamonds ?? 0))));
  const freqRaw = String(body.claimFrequency ?? "ONCE").toUpperCase();
  const claimFrequency: ChampionClaimFrequency =
    freqRaw === "DAILY" ? "DAILY" : freqRaw === "MONTHLY" ? "MONTHLY" : "ONCE";
  const prefix = docPrefix(env);
  const nowIso = new Date().toISOString();
  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      writes: [
        {
          update: {
            name: `${prefix}/champions/${id}`,
            fields: {
              id: { stringValue: id },
              name: { stringValue: name },
              description: { stringValue: String(body.description ?? "").trim().slice(0, 400) },
              imageUrl: { stringValue: String(body.imageUrl ?? "").trim().slice(0, 500) },
              requiredTaskBcp: { integerValue: String(requiredTaskBcp) },
              requiredDiamonds: { integerValue: String(requiredDiamonds) },
              bonusBcp: { integerValue: String(bonusBcp) },
              startAtMillis: { integerValue: String(Math.max(0, Math.floor(Number(body.startAtMillis ?? 0)))) },
              endAtMillis: { integerValue: String(Math.max(0, Math.floor(Number(body.endAtMillis ?? 0)))) },
              active: { booleanValue: body.active !== false },
              claimFrequency: { stringValue: claimFrequency },
              eligibilityRuleNote: { stringValue: String(body.eligibilityRuleNote ?? "").trim().slice(0, 300) },
              updatedAt: { timestampValue: nowIso },
            },
          },
        },
      ],
    }),
  });
  if (!commitRes.ok) {
    return jsonResponse({ success: false, message: `Failed to save Champion (${commitRes.status}).` }, 500);
  }
  await writeAdminAuditLog(env, accessToken, user, perm.role, "CHAMPION_SAVED", "CHAMPION", id, `${name}: +${bonusBcp} BCP`);
  return jsonResponse({ success: true, id, message: `Champion "${name}" saved.` });
}

async function handleAdminChampionToggle(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const perm = await requireAdminPermission(env, accessToken, user, "CHAMPIONS");
  if (!perm.ok) return perm.response;
  const body = (await request.json().catch(() => ({}))) as { id?: string; active?: boolean };
  const id = sanitizeKey(body.id ?? "", 80);
  if (!id) return jsonResponse({ success: false, message: "id is required." }, 400);
  const prefix = docPrefix(env);
  const nowIso = new Date().toISOString();
  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      writes: [
        {
          updateMask: { fieldPaths: ["active", "updatedAt"] },
          update: {
            name: `${prefix}/champions/${id}`,
            fields: {
              active: { booleanValue: Boolean(body.active) },
              updatedAt: { timestampValue: nowIso },
            },
          },
        },
      ],
    }),
  });
  if (!commitRes.ok) {
    return jsonResponse({ success: false, message: "Champion toggle failed." }, 500);
  }
  await writeAdminAuditLog(env, accessToken, user, perm.role, "CHAMPION_TOGGLED", "CHAMPION", id, `active=${Boolean(body.active)}`);
  return jsonResponse({ success: true, id, active: Boolean(body.active) });
}

async function handleAdminChampionDelete(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const perm = await requireAdminPermission(env, accessToken, user, "CHAMPIONS");
  if (!perm.ok) return perm.response;
  const body = (await request.json().catch(() => ({}))) as { id?: string };
  const id = sanitizeKey(body.id ?? "", 80);
  if (!id) return jsonResponse({ success: false, message: "id is required." }, 400);
  const prefix = docPrefix(env);
  const delRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}/champions/${id}`, {
    method: "DELETE",
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  if (!delRes.ok) {
    if (delRes.status === 404) {
      return jsonResponse({ success: false, message: "Champion not found or already deleted." }, 404);
    }
    const errText = await delRes.text().catch(() => "");
    return jsonResponse(
      { success: false, message: `Failed to delete Champion (${delRes.status}). ${errText.slice(0, 120)}`.trim() },
      500
    );
  }
  await writeAdminAuditLog(env, accessToken, user, perm.role, "CHAMPION_DELETED", "CHAMPION", id, "Deleted by Admin");
  return jsonResponse({ success: true, id, message: "Champion deleted." });
}

async function checkWithdrawalPayoutGate(
  env: Env,
  accessToken: string,
  userId: string,
  cfg: ReturnType<typeof parseWithdrawalConfig>,
  dateKey: string,
  amountBcp: number,
  nowMs: number
): Promise<{
  ok: boolean;
  message?: string;
  lockReasons: string[];
  platformDailyWrite?: Record<string, unknown>;
}> {
  const platformPath = `platform_withdrawal_daily/${dateKey}`;
  const platformDoc = await getFirestoreDoc(env, accessToken, platformPath);
  const usedBudget = Math.max(0, readIntField(platformDoc, "totalBcp", 0));
  const dailyBudgetLimit = Math.max(0, cfg.dailyTotalWithdrawalBudgetBcp);
  const remainingBudget = dailyBudgetLimit > 0 ? Math.max(0, dailyBudgetLimit - usedBudget) : -1;

  const windowStartMs = computeEligibilityWindowStartMs(cfg.eligibilityRules.periodMode, nowMs);
  const metrics = cfg.eligibilityRules.enabled
    ? await computeUserEligibilityMetrics(env, accessToken, userId, windowStartMs)
    : { taskBcpEarned: 0, diamondsEarned: 0 };

  const evalRes = evaluateWithdrawalCriteria({
    rules: cfg.eligibilityRules,
    taskBcpEarnedInPeriod: metrics.taskBcpEarned,
    bonusEarnedInPeriod: metrics.diamondsEarned,
    platformBudgetRemainingBcp: remainingBudget,
    requestedAmountBcp: amountBcp,
  });
  if (!evalRes.eligible) {
    return {
      ok: false,
      message: evalRes.lockReasons[0] ?? "Withdrawal eligibility criteria not yet met.",
      lockReasons: evalRes.lockReasons,
    };
  }
  const prefix = docPrefix(env);
  const nowIso = new Date(nowMs).toISOString();
  const platformDailyWrite: Record<string, unknown> = {
    currentDocument: platformDoc ? { updateTime: readUpdateTime(platformDoc) } : { exists: false },
    update: {
      name: `${prefix}/${platformPath}`,
      fields: {
        dateKey: { stringValue: dateKey },
        totalBcp: { integerValue: String(usedBudget + amountBcp) },
        count: { integerValue: String(Math.max(0, readIntField(platformDoc, "count", 0)) + 1) },
        updatedAt: { timestampValue: nowIso },
      },
    },
  };
  return { ok: true, lockReasons: [], platformDailyWrite };
}

async function buildPlatformBudgetRestoreWrite(
  env: Env,
  accessToken: string,
  dateKey: string,
  amountBcp: number,
  nowIso: string
): Promise<Record<string, unknown> | null> {
  const platformPath = `platform_withdrawal_daily/${dateKey}`;
  const platformDoc = await getFirestoreDoc(env, accessToken, platformPath);
  if (!platformDoc) return null;
  const used = Math.max(0, readIntField(platformDoc, "totalBcp", 0));
  const count = Math.max(0, readIntField(platformDoc, "count", 0));
  const prefix = docPrefix(env);
  return {
    currentDocument: { updateTime: readUpdateTime(platformDoc) },
    update: {
      name: `${prefix}/${platformPath}`,
      fields: {
        dateKey: { stringValue: dateKey },
        totalBcp: { integerValue: String(Math.max(0, used - amountBcp)) },
        count: { integerValue: String(Math.max(0, count - 1)) },
        updatedAt: { timestampValue: nowIso },
      },
    },
  };
}

async function handleWithdrawalEligibility(
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const nowMs = Date.now();
  const dateKey = computeUtcDateKey(nowMs);
  const [wdSettingsDoc, userDailyDoc, platformDoc, walletDoc] = await Promise.all([
    getFirestoreDoc(env, accessToken, "app_settings/withdrawal"),
    getFirestoreDoc(env, accessToken, `users/${user.uid}/withdrawal_daily/${dateKey}`),
    getFirestoreDoc(env, accessToken, `platform_withdrawal_daily/${dateKey}`),
    getFirestoreDoc(env, accessToken, `wallets/${user.uid}`),
  ]);
  const cfg = parseWithdrawalConfig(readStringField(wdSettingsDoc, "payloadJson", ""));
  const userDaily = parseDailyCounterDoc(userDailyDoc);
  const usedPlatformBcp = Math.max(0, readIntField(platformDoc, "totalBcp", 0));
  const remainingPlatformBcp =
    cfg.dailyTotalWithdrawalBudgetBcp > 0
      ? Math.max(0, cfg.dailyTotalWithdrawalBudgetBcp - usedPlatformBcp)
      : -1;
  const eligibleBalance = Math.max(0, readIntField(walletDoc, "eligibleBalance", 0));
  const nonCashableBalance = Math.max(0, readIntField(walletDoc, "nonCashableBalance", 0));
  const totalBalance = Math.max(0, readIntField(walletDoc, "totalBalance", eligibleBalance + nonCashableBalance));
  const pendingReserved = Math.max(0, readIntField(walletDoc, "pendingReserved", 0));
  const enabledFixedAmounts = cfg.fixedWithdrawalAmounts.filter((a) => a.enabled && a.amountBcp > 0);
  const withdrawalsAvailable = cfg.systemStatus === "ACTIVE" && enabledFixedAmounts.length > 0;
  const windowStartMs = computeEligibilityWindowStartMs(cfg.eligibilityRules.periodMode, nowMs);
  const metrics = cfg.eligibilityRules.enabled
    ? await computeUserEligibilityMetrics(env, accessToken, user.uid, windowStartMs)
    : { taskBcpEarned: 0, diamondsEarned: 0 };
  const evalRes = evaluateWithdrawalCriteria({
    rules: cfg.eligibilityRules,
    taskBcpEarnedInPeriod: metrics.taskBcpEarned,
    bonusEarnedInPeriod: metrics.diamondsEarned,
    platformBudgetRemainingBcp: remainingPlatformBcp,
    requestedAmountBcp: 0,
  });
  const combinedLockReasons = [...evalRes.lockReasons];
  if (cfg.systemStatus === "HOLD") {
    combinedLockReasons.unshift("Withdrawals are temporarily on HOLD by Admin.");
  } else if (cfg.systemStatus === "DEACTIVATED") {
    combinedLockReasons.unshift("Withdrawals are currently deactivated by Admin.");
  } else if (enabledFixedAmounts.length === 0) {
    combinedLockReasons.unshift("Withdrawal temporarily unavailable");
  }
  const userDailyRemainingCount = evaluateRemainingQuotaCount(cfg.globalDailyLimitCount, userDaily.count);
  if (cfg.dailyEligibilityEnabled && userDailyRemainingCount === 0) {
    combinedLockReasons.push(`Daily withdrawal limit reached (${userDaily.count}/${cfg.globalDailyLimitCount}).`);
  }
  const reqTask = cfg.eligibilityRules.enabled ? Math.max(0, cfg.eligibilityRules.requiredTaskBcp) : 0;
  const reqDiamonds = cfg.eligibilityRules.enabled ? Math.max(0, cfg.eligibilityRules.requiredDiamondsEarned) : 0;

  return jsonResponse({
    success: true,
    utcDateKey: dateKey,
    serverTimeMillis: nowMs,
    systemStatus: cfg.systemStatus,
    requireFixedAmountSelection: true,
    fixedWithdrawalAmounts: cfg.fixedWithdrawalAmounts,
    enabledFixedAmounts,
    withdrawalsAvailable,
    withdrawableBcpBalance: totalBalance,
    eligibleBcpBalance: eligibleBalance,
    nonCashableBcpBalance: nonCashableBalance,
    pendingReservedBcp: pendingReserved,
    dailyTotalWithdrawalBudgetBcp: cfg.dailyTotalWithdrawalBudgetBcp,
    platformUsedBudgetBcp: usedPlatformBcp,
    platformRemainingBudgetBcp: remainingPlatformBcp,
    userDailyLimitCount: cfg.globalDailyLimitCount,
    userDailyUsedCount: userDaily.count,
    userDailyRemainingCount,
    eligibilityRules: cfg.eligibilityRules,
    taskBcpEarnedInPeriod: metrics.taskBcpEarned,
    diamondsEarnedInPeriod: metrics.diamondsEarned,
    remainingTaskBcpRequired: Math.max(0, reqTask - metrics.taskBcpEarned),
    remainingDiamondsRequired: Math.max(0, reqDiamonds - metrics.diamondsEarned),
    eligible: evalRes.eligible && withdrawalsAvailable && !(cfg.dailyEligibilityEnabled && userDailyRemainingCount === 0),
    lockReasons: combinedLockReasons,
  });
}

async function handleAdminAuditLog(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const perm = await requireAdminPermission(env, accessToken, user, "DASHBOARD");
  if (!perm.ok) return perm.response;
  const body = (await request.json().catch(() => ({}))) as {
    action?: string;
    targetType?: string;
    targetId?: string;
    reason?: string;
  };
  await writeAdminAuditLog(
    env,
    accessToken,
    user,
    perm.role,
    body.action || "ADMIN_UPDATE",
    body.targetType || "CONFIG",
    body.targetId || "",
    body.reason || ""
  );
  return jsonResponse({ success: true });
}

// --- 1. Admin Task Submission Review with Automatic Atomic BCP Credit ---

async function handleAdminReviewSubmission(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json().catch(() => ({}))) as {
    submissionId?: string;
    approve?: boolean;
    reviewNote?: string;
  };
  const submissionId = sanitizeKey(body.submissionId ?? "", 120);
  const approve = Boolean(body.approve);
  const reviewNote = String(body.reviewNote ?? "").trim().slice(0, 400);
  if (!submissionId) {
    return jsonResponse({ success: false, message: "submissionId is required." }, 400);
  }

  const subPath = `task_submissions/${submissionId}`;
  const subDoc = await getFirestoreDoc(env, accessToken, subPath);
  if (!subDoc) {
    return jsonResponse({ success: false, message: "Task submission not found." }, 404);
  }

  const taskId = readStringField(subDoc, "taskId", "");
  const parentTaskDoc = taskId ? await getFirestoreDoc(env, accessToken, `tasks/${taskId}`) : null;
  const isYt = parentTaskDoc ? readBoolField(parentTaskDoc, "isYoutubeTask", false) : false;
  const perm = await requireAdminPermission(env, accessToken, user, isYt ? "YOUTUBE" : "TASKS");
  if (!perm.ok) return perm.response;

  const currentStatus = readStringField(subDoc, "status", "PENDING");
  const transition = evaluateAdminSubmissionReviewTransition({ currentStatus, approve });
  if (!transition.ok) {
    return jsonResponse({ success: false, message: transition.message }, transition.status);
  }

  const ownerUid = readStringField(subDoc, "userId", "");
  if (!ownerUid) {
    return jsonResponse({ success: false, message: "Submission is missing userId." }, 400);
  }
  const txIdemKey = sanitizeKey(`task_auto_credit_${ownerUid}_${submissionId}`, 120);
  const txDocId = `tx_${txIdemKey}`;
  const rewardBcp = Math.max(0, readIntField(subDoc, "rewardBcp", 0));
  const withdrawableEligible = readBoolField(subDoc, "withdrawableEligible", false);
  const taskTitle = readStringField(subDoc, "taskTitle", parentTaskDoc ? readStringField(parentTaskDoc, "title", "Task") : "Task");
  const nowIso = new Date().toISOString();
  const prefix = docPrefix(env);

  if (transition.alreadyCredited) {
    const existingTx = await getFirestoreDoc(env, accessToken, `transactions/${txDocId}`);
    return jsonResponse({
      success: true,
      alreadyCredited: true,
      submissionId,
      status: "CLAIMED",
      rewardBcp,
      newBalance: existingTx ? readIntField(existingTx, "balanceAfter", 0) : 0,
      claimTransactionId: readStringField(subDoc, "claimTransactionId", txDocId),
      message: "Submission was already approved and credited.",
    });
  }

  if (!approve) {
    const rejectWrites: Array<Record<string, unknown>> = [
      {
        currentDocument: { updateTime: readUpdateTime(subDoc) },
        updateMask: { fieldPaths: ["status", "reviewNote", "reviewedBy", "updatedAt"] },
        update: {
          name: `${prefix}/${subPath}`,
          fields: {
            status: { stringValue: "REJECTED" },
            reviewNote: { stringValue: reviewNote || "Rejected by Admin" },
            reviewedBy: { stringValue: user.uid },
            updatedAt: { timestampValue: nowIso },
          },
        },
      },
      {
        update: {
          name: `${prefix}/users/${ownerUid}/notifications/${sanitizeKey(`notif_task_rej_${submissionId}`, 120)}`,
          fields: {
            userId: { stringValue: ownerUid },
            title: { stringValue: "Task Submission Rejected" },
            body: { stringValue: `${taskTitle}: ${reviewNote || "Rejected by Admin."}`.slice(0, 220) },
            category: { stringValue: "TASK_REJECTED" },
            deepLinkRoute: { stringValue: "tasks" },
            read: { booleanValue: false },
            createdAt: { timestampValue: nowIso },
            updatedAt: { timestampValue: nowIso },
          },
        },
      },
    ];
    const rejRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
      method: "POST",
      headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
      body: JSON.stringify({ writes: rejectWrites }),
    });
    if (!rejRes.ok) {
      return jsonResponse({ success: false, message: `Submission rejection failed (${rejRes.status}).` }, rejRes.status === 409 ? 409 : 500);
    }
    await writeAdminAuditLog(env, accessToken, user, perm.role, "TASK_SUBMISSION_REJECT", "TASK_SUBMISSION", submissionId, reviewNote || "Rejected");
    return jsonResponse({
      success: true,
      submissionId,
      status: "REJECTED",
      rewardBcp: 0,
      message: "Submission rejected.",
    });
  }

  // Approve & automatically credit BCP atomically in a single Firestore commit.
  if (parentTaskDoc) {
    const modStatus = readStringField(parentTaskDoc, "moderationStatus", "").toUpperCase();
    const paidDia = readBoolField(parentTaskDoc, "paidWithDiamonds", false);
    if ((paidDia && modStatus !== "APPROVED") || (modStatus && modStatus !== "APPROVED")) {
      return jsonResponse(
        { success: false, message: `Parent task moderation status is "${modStatus || "UNKNOWN"}". Approve the parent task before crediting.` },
        409
      );
    }
  }

  const [existingTx, walletDoc, ownerUserDoc] = await Promise.all([
    getFirestoreDoc(env, accessToken, `transactions/${txDocId}`),
    getFirestoreDoc(env, accessToken, `wallets/${ownerUid}`),
    getFirestoreDoc(env, accessToken, `users/${ownerUid}`),
  ]);

  if (existingTx) {
    await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
      method: "POST",
      headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
      body: JSON.stringify({
        writes: [
          {
            currentDocument: { updateTime: readUpdateTime(subDoc) },
            updateMask: { fieldPaths: ["status", "reviewNote", "reviewedBy", "claimTransactionId", "claimedAt", "updatedAt"] },
            update: {
              name: `${prefix}/${subPath}`,
              fields: {
                status: { stringValue: "CLAIMED" },
                reviewNote: { stringValue: reviewNote || "Approved and auto-credited by Admin" },
                reviewedBy: { stringValue: user.uid },
                claimTransactionId: { stringValue: txDocId },
                claimedAt: { timestampValue: nowIso },
                updatedAt: { timestampValue: nowIso },
              },
            },
          },
        ],
      }),
    }).catch(() => {});
    return jsonResponse({
      success: true,
      alreadyCredited: true,
      submissionId,
      status: "CLAIMED",
      rewardBcp,
      newBalance: readIntField(existingTx, "balanceAfter", 0),
      claimTransactionId: txDocId,
      message: "Reward was already credited; submission status reconciled.",
    });
  }

  const prevEligible = readIntField(walletDoc, "eligibleBalance", 0);
  const prevNonCashable = readIntField(walletDoc, "nonCashableBalance", 0);
  const nextEligible = prevEligible + (withdrawableEligible ? rewardBcp : 0);
  const nextNonCashable = prevNonCashable + (withdrawableEligible ? 0 : rewardBcp);
  const nextTotal = nextEligible + nextNonCashable;

  const writes: Array<Record<string, unknown>> = [
    {
      currentDocument: { updateTime: readUpdateTime(subDoc) },
      updateMask: { fieldPaths: ["status", "reviewNote", "reviewedBy", "claimTransactionId", "claimedAt", "updatedAt"] },
      update: {
        name: `${prefix}/${subPath}`,
        fields: {
          status: { stringValue: "CLAIMED" },
          reviewNote: { stringValue: reviewNote || "Approved and automatically credited by Admin" },
          reviewedBy: { stringValue: user.uid },
          claimTransactionId: { stringValue: txDocId },
          claimedAt: { timestampValue: nowIso },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
  ];

  if (rewardBcp > 0) {
    writes.push(
      {
        currentDocument: walletDoc ? { updateTime: readUpdateTime(walletDoc) } : { exists: false },
        update: {
          name: `${prefix}/wallets/${ownerUid}`,
          fields: {
            userId: { stringValue: ownerUid },
            totalBalance: { integerValue: String(nextTotal) },
            eligibleBalance: { integerValue: String(nextEligible) },
            nonCashableBalance: { integerValue: String(nextNonCashable) },
            gamePointsBalance: { integerValue: String(readIntField(walletDoc, "gamePointsBalance", 0)) },
            pendingReserved: { integerValue: String(readIntField(walletDoc, "pendingReserved", 0)) },
            lifetimeEarned: { integerValue: String(readIntField(walletDoc, "lifetimeEarned", 0) + rewardBcp) },
            lifetimeWithdrawn: { integerValue: String(readIntField(walletDoc, "lifetimeWithdrawn", 0)) },
            updatedAt: { timestampValue: nowIso },
          },
        },
      },
      {
        currentDocument: { exists: false },
        update: {
          name: `${prefix}/transactions/${txDocId}`,
          fields: {
            userId: { stringValue: ownerUid },
            type: { stringValue: "CREDIT" },
            source: { stringValue: "TASK_REWARD" },
            amount: { integerValue: String(rewardBcp) },
            withdrawableEligible: { booleanValue: withdrawableEligible },
            currencyBucket: { stringValue: "BCP" },
            status: { stringValue: "COMPLETED" },
            description: { stringValue: `Task approved & credited: ${taskTitle}`.slice(0, 240) },
            referenceId: { stringValue: submissionId },
            idempotencyKey: { stringValue: txIdemKey },
            balanceAfter: { integerValue: String(nextTotal) },
            verifiedByBackend: { booleanValue: true },
            verificationMode: { stringValue: "ADMIN_APPROVED" },
            createdAt: { timestampValue: nowIso },
            updatedAt: { timestampValue: nowIso },
          },
        },
      }
    );
    if (ownerUserDoc) {
      writes.push({
        currentDocument: { updateTime: readUpdateTime(ownerUserDoc) },
        updateMask: { fieldPaths: ["totalBcpEarned", "updatedAt"] },
        update: {
          name: `${prefix}/users/${ownerUid}`,
          fields: {
            totalBcpEarned: { integerValue: String(readIntField(ownerUserDoc, "totalBcpEarned", 0) + rewardBcp) },
            updatedAt: { timestampValue: nowIso },
          },
        },
      });
    }
  }

  // Settle creator's locked marketplace Diamond budget atomically when applicable.
  if (taskId && parentTaskDoc) {
    if (readBoolField(parentTaskDoc, "paidWithDiamonds", false)) {
      const creatorUid = readStringField(parentTaskDoc, "createdByUserId", "");
      const reqPart = Math.max(1, readIntField(parentTaskDoc, "requiredParticipants", 1));
      const curDone = Math.max(0, readIntField(parentTaskDoc, "completedParticipants", 0));
      const nextDone = curDone + 1;
      const locked = Math.max(0, readIntField(parentTaskDoc, "diamondBudgetLocked", 0));
      const settled = Math.max(0, readIntField(parentTaskDoc, "diamondBudgetSettled", 0));
      const refunded = Math.max(0, readIntField(parentTaskDoc, "diamondBudgetRefunded", 0));
      const costPer = Math.max(0, readIntField(parentTaskDoc, "diamondCostPerParticipant", 0));
      const settleAmt = Math.min(costPer, Math.max(0, locked - settled - refunded));
      const stillOpen = nextDone < reqPart;
      writes.push({
        currentDocument: { updateTime: readUpdateTime(parentTaskDoc) },
        updateMask: { fieldPaths: ["completedParticipants", "diamondBudgetSettled", "active", "updatedAt"] },
        update: {
          name: `${prefix}/tasks/${taskId}`,
          fields: {
            completedParticipants: { integerValue: String(nextDone) },
            diamondBudgetSettled: { integerValue: String(settled + settleAmt) },
            active: { booleanValue: readBoolField(parentTaskDoc, "active", false) && stillOpen },
            updatedAt: { timestampValue: nowIso },
          },
        },
      });
      if (creatorUid && settleAmt > 0) {
        const creatorDiaDoc = await getFirestoreDoc(env, accessToken, `diamond_wallets/${creatorUid}`);
        if (creatorDiaDoc) {
          const prevLocked = Math.max(0, readIntField(creatorDiaDoc, "lockedBalance", 0));
          writes.push({
            currentDocument: { updateTime: readUpdateTime(creatorDiaDoc) },
            updateMask: { fieldPaths: ["lockedBalance", "updatedAt"] },
            update: {
              name: `${prefix}/diamond_wallets/${creatorUid}`,
              fields: {
                lockedBalance: { integerValue: String(Math.max(0, prevLocked - settleAmt)) },
                updatedAt: { timestampValue: nowIso },
              },
            },
          });
        }
        const settleId = sanitizeKey(`dia_stl_${submissionId}`, 120);
        writes.push({
          currentDocument: { exists: false },
          update: {
            name: `${prefix}/diamond_ledger/${settleId}`,
            fields: {
              transactionId: { stringValue: settleId },
              userId: { stringValue: creatorUid },
              type: { stringValue: "DEBIT" },
              amount: { integerValue: String(settleAmt) },
              source: { stringValue: "TASK_BUDGET_SETTLED" },
              referenceId: { stringValue: submissionId },
              description: { stringValue: `Participant approval settled for task: ${taskTitle}`.slice(0, 240) },
              status: { stringValue: "COMPLETED" },
              balanceAfter: { integerValue: String(readIntField(creatorDiaDoc, "balance", 0)) },
              createdAt: { timestampValue: nowIso },
            },
          },
        });
      }
    } else {
      writes.push({
        currentDocument: { updateTime: readUpdateTime(parentTaskDoc) },
        verify: `${prefix}/tasks/${taskId}`,
      });
    }
  }

  writes.push({
    update: {
      name: `${prefix}/users/${ownerUid}/notifications/${sanitizeKey(`notif_task_appr_${submissionId}`, 120)}`,
      fields: {
        userId: { stringValue: ownerUid },
        title: { stringValue: "Task Approved & Credited!" },
        body: { stringValue: `${taskTitle}: +${rewardBcp} BCP has been added to your wallet.`.slice(0, 220) },
        category: { stringValue: "TASK_CLAIMED" },
        deepLinkRoute: { stringValue: "tasks" },
        read: { booleanValue: false },
        createdAt: { timestampValue: nowIso },
        updatedAt: { timestampValue: nowIso },
      },
    },
  });

  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({ writes }),
  });
  if (!commitRes.ok) {
    const errText = await commitRes.text().catch(() => "");
    if (commitRes.status === 409 || errText.includes("ALREADY_EXISTS") || errText.includes("FAILED_PRECONDITION")) {
      const checkTx = await getFirestoreDoc(env, accessToken, `transactions/${txDocId}`);
      if (checkTx) {
        return jsonResponse({
          success: true,
          alreadyCredited: true,
          submissionId,
          status: "CLAIMED",
          rewardBcp,
          newBalance: readIntField(checkTx, "balanceAfter", 0),
          claimTransactionId: txDocId,
          message: "Reward already credited.",
        });
      }
      return jsonResponse({ success: false, message: "Concurrent update detected. Please retry." }, 409);
    }
    return jsonResponse({ success: false, message: `Atomic credit commit failed (${commitRes.status}).` }, 500);
  }

  await writeAdminAuditLog(
    env,
    accessToken,
    user,
    perm.role,
    transition.legacyReconciliation ? "TASK_SUBMISSION_RECONCILE_CREDIT" : "TASK_SUBMISSION_APPROVE_CREDIT",
    "TASK_SUBMISSION",
    submissionId,
    `${reviewNote || "Approved & auto-credited"} (+${rewardBcp} BCP)`
  );

  return jsonResponse({
    success: true,
    alreadyCredited: false,
    submissionId,
    status: "CLAIMED",
    rewardBcp,
    newBalance: nextTotal,
    claimTransactionId: txDocId,
    message: `Approved & +${rewardBcp} BCP credited automatically to user wallet.`,
  });
}

// --- 2. YouTube Views 60s Automatic Viewing + SSV Reward Ad Claim ---

async function handleYouTubeViewTaskClaim(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json().catch(() => ({}))) as {
    taskId?: string;
    watchedSeconds?: number;
    adNetwork?: string;
    verifiedAdClaimId?: string;
    ssvTransactionId?: string;
  };
  const taskId = sanitizeKey(body.taskId ?? "", 100);
  const watchedSeconds = Math.floor(Number(body.watchedSeconds ?? 0));
  const adNetwork = String(body.adNetwork ?? "").trim().toUpperCase();
  const rawClaimId = String(body.verifiedAdClaimId ?? "").trim();
  const rawTxId = String(body.ssvTransactionId ?? "").trim();

  if (!taskId) {
    return jsonResponse({ success: false, message: "taskId is required." }, 400);
  }
  const ssvAvail = getSsvAvailability(env);
  if (!isNetworkVerifiedForTaskClaim(adNetwork, ssvAvail)) {
    return jsonResponse(
      { success: false, message: `${adNetwork || "Selected ad network"} does not have server-side reward verification enabled.` },
      403
    );
  }
  if (!rawClaimId && !rawTxId) {
    return jsonResponse({ success: false, message: "Server-verified rewarded ad claim is required." }, 400);
  }

  const subId = sanitizeKey(`ytv_${user.uid}_${taskId}`, 120);
  const txIdemKey = sanitizeKey(`ytv_claim_${user.uid}_${taskId}`, 120);
  const claimTxDocId = `tx_${txIdemKey}`;
  const [taskDoc, existingSub] = await Promise.all([
    getFirestoreDoc(env, accessToken, `tasks/${taskId}`),
    getFirestoreDoc(env, accessToken, `task_submissions/${subId}`),
  ]);
  if (existingSub && readStringField(existingSub, "status", "") === "CLAIMED") {
    const existingTx = await getFirestoreDoc(env, accessToken, `transactions/${claimTxDocId}`);
    return jsonResponse({
      success: true,
      alreadyClaimed: true,
      rewardBcp: readIntField(existingSub, "rewardBcp", 0),
      newBalance: existingTx ? readIntField(existingTx, "balanceAfter", 0) : 0,
      claimTransactionId: claimTxDocId,
      message: "YouTube Views task reward already claimed.",
    });
  }
  if (!taskDoc) {
    return jsonResponse({ success: false, message: "Task not found." }, 404);
  }
  const cat = readStringField(taskDoc, "category", "");
  const proofMode = readStringField(taskDoc, "proofMode", "");
  if (!isYouTubeViewsCategory(cat, proofMode)) {
    return jsonResponse({ success: false, message: "Only YouTube Views tasks support automatic 60-second viewing claims." }, 403);
  }
  if (!readBoolField(taskDoc, "active", false)) {
    return jsonResponse({ success: false, message: "This YouTube Views task is no longer active." }, 409);
  }
  const modStatus = readStringField(taskDoc, "moderationStatus", "").toUpperCase();
  if (modStatus && modStatus !== "APPROVED") {
    return jsonResponse({ success: false, message: `Task is currently ${modStatus} and cannot be claimed.` }, 409);
  }
  const requiredSeconds = Math.max(15, readIntField(taskDoc, "autoViewSeconds", 60));
  if (!Number.isFinite(watchedSeconds) || watchedSeconds < requiredSeconds) {
    return jsonResponse(
      { success: false, message: `Please watch the video for at least ${requiredSeconds} seconds before claiming.` },
      400
    );
  }

  let ssvTxId = rawTxId ? sanitizeKey(rawTxId, 120) : "";
  const safeClaimKey = rawClaimId ? sanitizeKey(rawClaimId, 120) : "";
  if (!ssvTxId && safeClaimKey) {
    const indexDoc = await getFirestoreDoc(env, accessToken, `ssv_custom_claims/${safeClaimKey}`);
    if (!indexDoc) {
      return await respondPendingSsv(env, accessToken, {
        userUid: user.uid,
        featureKey: "task_claim",
        adNetwork: adNetwork as "ADMOB" | "UNITY" | "META",
        claimKey: safeClaimKey,
        expectedRewardBcp: Math.max(0, readIntField(taskDoc, "rewardBcp", 0)),
        withdrawableEligible: readBoolField(taskDoc, "withdrawableEligible", false),
        submissionId: subId,
        message: `Ad completion has not been verified by ${adNetwork} yet. Please retry in a few seconds.`,
        nowMs: Date.now(),
        nowIso: new Date().toISOString(),
      });
    }
    ssvTxId = sanitizeKey(readStringField(indexDoc, "transactionId", ""), 120);
  }
  if (!ssvTxId) {
    return jsonResponse({ success: false, message: "Verified SSV transaction not found." }, 403);
  }
  const ssvPath = `ssv_verifications/${ssvTxId}`;
  const ssvDoc = await getFirestoreDoc(env, accessToken, ssvPath);
  if (!ssvDoc || !readBoolField(ssvDoc, "verified", false)) {
    return jsonResponse({ success: false, message: "SSV record is missing or unverified." }, 403);
  }
  const recordedNetwork = readStringField(ssvDoc, "adNetwork", "");
  if (recordedNetwork !== adNetwork || !isNetworkVerifiedForTaskClaim(recordedNetwork, ssvAvail)) {
    return jsonResponse({ success: false, message: "SSV network mismatch or unverified network." }, 403);
  }
  if (readStringField(ssvDoc, "userId", "") !== user.uid) {
    return jsonResponse({ success: false, message: "SSV verification user mismatch." }, 403);
  }
  if (readBoolField(ssvDoc, "consumed", false)) {
    return jsonResponse({ success: false, message: "This verified ad claim has already been used." }, 409);
  }
  const boundSub = readStringField(ssvDoc, "submissionId", "");
  if (!isBoundSsvSubmissionValid(boundSub, subId) && !isBoundSsvSubmissionValid(boundSub, taskId)) {
    return jsonResponse({ success: false, message: "Ad verification is bound to a different task." }, 403);
  }
  const nowMs = Date.now();
  const receivedAtStr = readTimestampString(ssvDoc, "receivedAt");
  const receivedAtMs = receivedAtStr ? Date.parse(receivedAtStr) : 0;
  if (!receivedAtMs || !isSsvTimestampFresh(receivedAtMs, nowMs)) {
    return jsonResponse({ success: false, message: "Ad verification expired. Please watch a new rewarded ad." }, 403);
  }

  const rewardBcp = Math.max(0, readIntField(taskDoc, "rewardBcp", 0));
  if (rewardBcp <= 0) {
    return jsonResponse({ success: false, message: "This YouTube Views task has 0 BCP reward configured." }, 400);
  }
  const withdrawableEligible = readBoolField(taskDoc, "withdrawableEligible", false);
  const taskTitle = readStringField(taskDoc, "title", "YouTube Views Task");
  const adClaimDocId = sanitizeKey(readStringField(ssvDoc, "customClaimKey", ssvTxId), 120);
  const nowIso = new Date(nowMs).toISOString();
  const prefix = docPrefix(env);
  const [walletDoc, ownerUserDoc] = await Promise.all([
    getFirestoreDoc(env, accessToken, `wallets/${user.uid}`),
    getFirestoreDoc(env, accessToken, `users/${user.uid}`),
  ]);
  const prevEligible = readIntField(walletDoc, "eligibleBalance", 0);
  const prevNonCashable = readIntField(walletDoc, "nonCashableBalance", 0);
  const nextEligible = prevEligible + (withdrawableEligible ? rewardBcp : 0);
  const nextNonCashable = prevNonCashable + (withdrawableEligible ? 0 : rewardBcp);
  const nextTotal = nextEligible + nextNonCashable;

  const writes: Array<Record<string, unknown>> = [
    {
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/ad_claims/${adClaimDocId}`,
        fields: {
          claimId: { stringValue: adClaimDocId },
          ssvTransactionId: { stringValue: ssvTxId },
          userId: { stringValue: user.uid },
          submissionId: { stringValue: subId },
          adNetwork: { stringValue: adNetwork },
          featureKey: { stringValue: "task_claim" },
          rewardBcp: { integerValue: String(rewardBcp) },
          verifiedByServer: { booleanValue: true },
          createdAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: { updateTime: readUpdateTime(ssvDoc) },
      updateMask: { fieldPaths: ["consumed", "consumedBySubmissionId", "consumedAt"] },
      update: {
        name: `${prefix}/${ssvPath}`,
        fields: {
          consumed: { booleanValue: true },
          consumedBySubmissionId: { stringValue: subId },
          consumedAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/task_submissions/${subId}`,
        fields: {
          userId: { stringValue: user.uid },
          taskId: { stringValue: taskId },
          taskTitle: { stringValue: taskTitle },
          rewardBcp: { integerValue: String(rewardBcp) },
          withdrawableEligible: { booleanValue: withdrawableEligible },
          verificationMode: { stringValue: "AUTO_VIEW_60S" },
          answerText: { stringValue: `Completed ${watchedSeconds}s viewing + verified rewarded ad.` },
          status: { stringValue: "CLAIMED" },
          reviewNote: { stringValue: "60s view + SSV rewarded ad verified" },
          reviewedBy: { stringValue: "SSV_VERIFIED" },
          claimTransactionId: { stringValue: claimTxDocId },
          claimAdNetwork: { stringValue: adNetwork },
          verifiedAdClaimId: { stringValue: ssvTxId },
          claimedAt: { timestampValue: nowIso },
          createdAt: { timestampValue: nowIso },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
  ];

  if (rewardBcp > 0) {
    writes.push(
      {
        currentDocument: walletDoc ? { updateTime: readUpdateTime(walletDoc) } : { exists: false },
        update: {
          name: `${prefix}/wallets/${user.uid}`,
          fields: {
            userId: { stringValue: user.uid },
            totalBalance: { integerValue: String(nextTotal) },
            eligibleBalance: { integerValue: String(nextEligible) },
            nonCashableBalance: { integerValue: String(nextNonCashable) },
            gamePointsBalance: { integerValue: String(readIntField(walletDoc, "gamePointsBalance", 0)) },
            pendingReserved: { integerValue: String(readIntField(walletDoc, "pendingReserved", 0)) },
            lifetimeEarned: { integerValue: String(readIntField(walletDoc, "lifetimeEarned", 0) + rewardBcp) },
            lifetimeWithdrawn: { integerValue: String(readIntField(walletDoc, "lifetimeWithdrawn", 0)) },
            updatedAt: { timestampValue: nowIso },
          },
        },
      },
      {
        currentDocument: { exists: false },
        update: {
          name: `${prefix}/transactions/${claimTxDocId}`,
          fields: {
            userId: { stringValue: user.uid },
            type: { stringValue: "CREDIT" },
            source: { stringValue: "TASK_REWARD" },
            amount: { integerValue: String(rewardBcp) },
            withdrawableEligible: { booleanValue: withdrawableEligible },
            currencyBucket: { stringValue: "BCP" },
            status: { stringValue: "COMPLETED" },
            description: { stringValue: `YouTube Views reward: ${taskTitle}`.slice(0, 240) },
            referenceId: { stringValue: subId },
            idempotencyKey: { stringValue: txIdemKey },
            balanceAfter: { integerValue: String(nextTotal) },
            ssvVerified: { booleanValue: true },
            verificationMode: { stringValue: "SSV" },
            createdAt: { timestampValue: nowIso },
            updatedAt: { timestampValue: nowIso },
          },
        },
      }
    );
    if (ownerUserDoc) {
      writes.push({
        currentDocument: { updateTime: readUpdateTime(ownerUserDoc) },
        updateMask: { fieldPaths: ["totalBcpEarned", "updatedAt"] },
        update: {
          name: `${prefix}/users/${user.uid}`,
          fields: {
            totalBcpEarned: { integerValue: String(readIntField(ownerUserDoc, "totalBcpEarned", 0) + rewardBcp) },
            updatedAt: { timestampValue: nowIso },
          },
        },
      });
    }
  }

  if (readBoolField(taskDoc, "paidWithDiamonds", false)) {
    const creatorUid = readStringField(taskDoc, "createdByUserId", "");
    const reqPart = Math.max(1, readIntField(taskDoc, "requiredParticipants", 1));
    const curDone = Math.max(0, readIntField(taskDoc, "completedParticipants", 0));
    const nextDone = curDone + 1;
    const locked = Math.max(0, readIntField(taskDoc, "diamondBudgetLocked", 0));
    const settled = Math.max(0, readIntField(taskDoc, "diamondBudgetSettled", 0));
    const refunded = Math.max(0, readIntField(taskDoc, "diamondBudgetRefunded", 0));
    const costPer = Math.max(0, readIntField(taskDoc, "diamondCostPerParticipant", 0));
    const settleAmt = Math.min(costPer, Math.max(0, locked - settled - refunded));
    writes.push({
      currentDocument: { updateTime: readUpdateTime(taskDoc) },
      updateMask: { fieldPaths: ["completedParticipants", "diamondBudgetSettled", "active", "updatedAt"] },
      update: {
        name: `${prefix}/tasks/${taskId}`,
        fields: {
          completedParticipants: { integerValue: String(nextDone) },
          diamondBudgetSettled: { integerValue: String(settled + settleAmt) },
          active: { booleanValue: readBoolField(taskDoc, "active", false) && nextDone < reqPart },
          updatedAt: { timestampValue: nowIso },
        },
      },
    });
    if (creatorUid && settleAmt > 0) {
      const creatorDiaDoc = await getFirestoreDoc(env, accessToken, `diamond_wallets/${creatorUid}`);
      if (creatorDiaDoc) {
        const prevLocked = Math.max(0, readIntField(creatorDiaDoc, "lockedBalance", 0));
        writes.push({
          currentDocument: { updateTime: readUpdateTime(creatorDiaDoc) },
          updateMask: { fieldPaths: ["lockedBalance", "updatedAt"] },
          update: {
            name: `${prefix}/diamond_wallets/${creatorUid}`,
            fields: {
              lockedBalance: { integerValue: String(Math.max(0, prevLocked - settleAmt)) },
              updatedAt: { timestampValue: nowIso },
            },
          },
        });
      }
      const settleId = sanitizeKey(`dia_stl_${subId}`, 120);
      writes.push({
        currentDocument: { exists: false },
        update: {
          name: `${prefix}/diamond_ledger/${settleId}`,
          fields: {
            transactionId: { stringValue: settleId },
            userId: { stringValue: creatorUid },
            type: { stringValue: "DEBIT" },
            amount: { integerValue: String(settleAmt) },
            source: { stringValue: "TASK_BUDGET_SETTLED" },
            referenceId: { stringValue: subId },
            description: { stringValue: `YouTube Views settled: ${taskTitle}`.slice(0, 240) },
            status: { stringValue: "COMPLETED" },
            balanceAfter: { integerValue: String(readIntField(creatorDiaDoc, "balance", 0)) },
            createdAt: { timestampValue: nowIso },
          },
        },
      });
    }
  }

  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({ writes }),
  });
  if (!commitRes.ok) {
    const errText = await commitRes.text().catch(() => "");
    if (commitRes.status === 409 || errText.includes("ALREADY_EXISTS") || errText.includes("FAILED_PRECONDITION")) {
      return jsonResponse({ success: false, message: "Reward already claimed or concurrent update detected." }, 409);
    }
    return jsonResponse({ success: false, message: `YouTube Views reward commit failed (${commitRes.status}).` }, 500);
  }
  return jsonResponse({
    success: true,
    alreadyClaimed: false,
    rewardBcp,
    newBalance: nextTotal,
    claimTransactionId: claimTxDocId,
    submissionId: subId,
    message: `YouTube Views task verified! +${rewardBcp} BCP credited.`,
  });
}

// --- 3. Privacy-Safe Backend-Authoritative Leaderboards ---

async function queryTransactionsSinceUtcStart(
  env: Env,
  accessToken: string,
  startIso: string,
  limit = 1000
): Promise<Record<string, unknown>[]> {
  const prefix = docPrefix(env);
  const res = await fetch(`https://firestore.googleapis.com/v1/${prefix}:runQuery`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      structuredQuery: {
        from: [{ collectionId: "transactions" }],
        where: {
          fieldFilter: {
            field: { fieldPath: "createdAt" },
            op: "GREATER_THAN_OR_EQUAL",
            value: { timestampValue: startIso },
          },
        },
        limit,
      },
    }),
  });
  if (!res.ok) {
    const errText = await res.text().catch(() => "");
    throw buildFirestoreQueryFailureError("transactions", res.status, errText);
  }
  const rows = (await res.json()) as Array<{ document?: Record<string, unknown> }>;
  return rows.map((r) => r.document).filter((d): d is Record<string, unknown> => Boolean(d));
}

async function handleLeaderboards(
  url: URL,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const rawType = String(url.searchParams.get("type") ?? "HIGH_BCP").trim().toUpperCase();
  if (rawType !== "HIGH_BCP" && rawType !== "MOST_REFER" && rawType !== "TODAY_EARNING") {
    return jsonResponse({ success: false, message: "Invalid leaderboard type. Use HIGH_BCP, MOST_REFER, or TODAY_EARNING." }, 400);
  }
  const page = Number(url.searchParams.get("page") ?? 1);
  const limit = Number(url.searchParams.get("limit") ?? 20);
  const nowMs = Date.now();
  const dateKey = computeUtcDateKey(nowMs);
  const startOfUtcDayIso = `${dateKey}T00:00:00.000Z`;
  const startOfUtcDayMs = Date.parse(startOfUtcDayIso);

  const userDocs = await listTopLevelDocs(env, accessToken, "users", 1000);
  const profiles = new Map<string, { userId: string; displayName: string; photoUrl: string }>();
  for (const doc of userDocs) {
    const name = typeof doc.name === "string" ? doc.name : "";
    const uid = name.split("/").pop() ?? readStringField(doc, "uid", "");
    if (!uid) continue;
    // Project strictly public non-PII fields ONLY (never email, phone, UPI, or wallet address).
    profiles.set(uid, {
      userId: uid,
      displayName: readStringField(doc, "displayName", readStringField(doc, "name", "")),
      photoUrl: readStringField(doc, "photoUrl", ""),
    });
  }

  let sorted: Array<{ userId: string; displayName: string; photoUrl: string; score: number; metricLabel: string }> = [];

  if (rawType === "HIGH_BCP") {
    const walletDocs = await listTopLevelDocs(env, accessToken, "wallets", 1000);
    const wallets = walletDocs.map((doc) => {
      const name = typeof doc.name === "string" ? doc.name : "";
      const uid = name.split("/").pop() ?? readStringField(doc, "userId", "");
      return {
        userId: uid,
        totalBalance: readIntField(doc, "totalBalance", 0),
      };
    });
    sorted = buildHighBcpLeaderboard(wallets, profiles);
  } else if (rawType === "MOST_REFER") {
    const refDocs = await listTopLevelDocs(env, accessToken, "referrals", 1000);
    const referrals = refDocs.map((doc) => ({
      referrerUserId: readStringField(doc, "referrerUserId", ""),
      referredUserId: readStringField(doc, "referredUserId", ""),
      status: readStringField(doc, "status", ""),
    }));
    sorted = buildMostReferLeaderboard(referrals, profiles);
  } else {
    const txDocs = await queryTransactionsSinceUtcStart(env, accessToken, startOfUtcDayIso, 1000);
    const txs = txDocs.map((doc) => {
      const createdStr = readTimestampString(doc, "createdAt");
      return {
        userId: readStringField(doc, "userId", ""),
        type: readStringField(doc, "type", ""),
        source: readStringField(doc, "source", ""),
        status: readStringField(doc, "status", ""),
        withdrawableEligible: readBoolField(doc, "withdrawableEligible", false),
        currencyBucket: readStringField(doc, "currencyBucket", "BCP"),
        ssvVerified: readBoolField(doc, "ssvVerified", false),
        verificationMode: readStringField(doc, "verificationMode", ""),
        amount: readIntField(doc, "amount", 0),
        createdAtMs: createdStr ? Date.parse(createdStr) : 0,
      };
    });
    sorted = buildTodayEarningLeaderboard(txs, startOfUtcDayMs, nowMs, profiles);
  }

  const paged = paginateLeaderboardEntries(sorted, page, limit, user.uid);
  return jsonResponse({
    success: true,
    type: rawType,
    utcDateKey: dateKey,
    serverTimeMillis: nowMs,
    entries: paged.entries,
    currentUserEntry: paged.currentUserEntry,
    totalCount: paged.totalCount,
    page: paged.page,
    limit: paged.limit,
    hasMore: paged.hasMore,
  });
}

// --- 4. Admin-Only Eligible BCP Earnings Ranking (Users Tab Filter) ---

async function handleAdminUserEarnings(
  url: URL,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const perm = await requireAdminPermission(env, accessToken, user, "USERS");
  if (!perm.ok) return perm.response;

  const page = Number(url.searchParams.get("page") ?? 1);
  const limit = Number(url.searchParams.get("limit") ?? 20);
  const search = String(url.searchParams.get("search") ?? "").trim().slice(0, 120);

  const [userDocs, walletDocs, txDocs] = await Promise.all([
    listTopLevelDocs(env, accessToken, "users", 1000),
    listTopLevelDocs(env, accessToken, "wallets", 1000),
    listTopLevelDocs(env, accessToken, "transactions", 5000),
  ]);

  const walletByUser = new Map<string, number>();
  for (const w of walletDocs) {
    const name = typeof w.name === "string" ? w.name : "";
    const uid = name.split("/").pop() ?? readStringField(w, "userId", "");
    if (!uid) continue;
    walletByUser.set(uid, Math.max(0, readIntField(w, "totalBalance", 0)));
  }

  const users = userDocs.map((doc) => {
    const name = typeof doc.name === "string" ? doc.name : "";
    const uid = name.split("/").pop() ?? readStringField(doc, "userId", readStringField(doc, "uid", ""));
    return {
      userId: uid,
      displayName: readStringField(doc, "displayName", readStringField(doc, "name", "Unnamed")),
      email: readStringField(doc, "email", ""),
      accountStatus: readStringField(doc, "accountStatus", "ACTIVE"),
      walletBalance: walletByUser.get(uid) ?? 0,
    };
  });

  const txs = txDocs.map((doc) => {
    const name = typeof doc.name === "string" ? doc.name : "";
    const id = name.split("/").pop() ?? readStringField(doc, "id", "");
    const createdStr = readTimestampString(doc, "createdAt");
    return {
      id,
      idempotencyKey: readStringField(doc, "idempotencyKey", ""),
      referenceId: readStringField(doc, "referenceId", ""),
      userId: readStringField(doc, "userId", ""),
      type: readStringField(doc, "type", ""),
      source: readStringField(doc, "source", ""),
      status: readStringField(doc, "status", "COMPLETED"),
      withdrawableEligible: readBoolField(doc, "withdrawableEligible", false),
      currencyBucket: readStringField(doc, "currencyBucket", "BCP"),
      ssvVerified: readBoolField(doc, "ssvVerified", false),
      verificationMode: readStringField(doc, "verificationMode", ""),
      amount: Math.max(0, readIntField(doc, "amount", 0)),
      createdAtMs: createdStr ? Date.parse(createdStr) : 0,
    };
  });

  const result = buildAdminUserEarningsList(users, txs, { search, page, limit });
  return jsonResponse({
    success: true,
    sort: "HIGHEST_ELIGIBLE_BCP",
    serverTimeMillis: Date.now(),
    ...result,
  });
}

// --- 5. Server-Controlled YouTube Video Watch Sessions (60s Active Playback, NO AD) ---

async function handleYouTubeWatchStart(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json().catch(() => ({}))) as { taskId?: string };
  const taskId = sanitizeKey(body.taskId ?? "", 100);
  if (!taskId) {
    return jsonResponse({ success: false, message: "taskId is required." }, 400);
  }

  const subId = sanitizeKey(`ytv_${user.uid}_${taskId}`, 120);
  const claimTxDocId = `tx_${sanitizeKey(`ytv_claim_${user.uid}_${taskId}`, 120)}`;
  const [taskDoc, existingSub] = await Promise.all([
    getFirestoreDoc(env, accessToken, `tasks/${taskId}`),
    getFirestoreDoc(env, accessToken, `task_submissions/${subId}`),
  ]);
  if (existingSub && readStringField(existingSub, "status", "") === "CLAIMED") {
    const existingTx = await getFirestoreDoc(env, accessToken, `transactions/${claimTxDocId}`);
    return jsonResponse({
      success: true,
      alreadyClaimed: true,
      sessionId: "",
      taskId,
      requiredSeconds: Math.max(15, readIntField(taskDoc, "autoViewSeconds", 60)),
      accumulatedPlayedSeconds: Math.max(15, readIntField(taskDoc, "autoViewSeconds", 60)),
      remainingSeconds: 0,
      rewardBcp: readIntField(existingSub, "rewardBcp", 0),
      newBalance: existingTx ? readIntField(existingTx, "balanceAfter", 0) : 0,
      message: "YouTube Views task reward already credited.",
    });
  }
  if (!taskDoc) {
    return jsonResponse({ success: false, message: "Task not found." }, 404);
  }
  if (!isYouTubeViewsCategory(readStringField(taskDoc, "category", ""), readStringField(taskDoc, "proofMode", ""))) {
    return jsonResponse({ success: false, message: "Only YouTube Views tasks use automatic watch sessions." }, 403);
  }
  if (!readBoolField(taskDoc, "active", false)) {
    return jsonResponse({ success: false, message: "This YouTube Views task is no longer active." }, 409);
  }
  const modStatus = readStringField(taskDoc, "moderationStatus", "").toUpperCase();
  if (modStatus && modStatus !== "APPROVED") {
    return jsonResponse({ success: false, message: `Task is currently ${modStatus} and unavailable.` }, 409);
  }
  const rewardBcp = Math.max(0, readIntField(taskDoc, "rewardBcp", 0));
  if (rewardBcp <= 0) {
    return jsonResponse({ success: false, message: "This YouTube Views task has 0 BCP reward configured." }, 400);
  }

  const requiredSeconds = Math.max(15, Math.min(600, readIntField(taskDoc, "autoViewSeconds", 60)));
  const nowMs = Date.now();
  const expiresAtMs = nowMs + YOUTUBE_WATCH_SESSION_TTL_MS;
  const nowIso = new Date(nowMs).toISOString();
  const randBytes = new Uint8Array(8);
  crypto.getRandomValues(randBytes);
  const randHex = Array.from(randBytes).map((b) => b.toString(16).padStart(2, "0")).join("");
  const sessionId = sanitizeKey(`ytws_${user.uid.slice(0, 10)}_${nowMs}_${randHex}`, 100);
  const prefix = docPrefix(env);

  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      writes: [
        {
          currentDocument: { exists: false },
          update: {
            name: `${prefix}/youtube_watch_sessions/${sessionId}`,
            fields: {
              sessionId: { stringValue: sessionId },
              userId: { stringValue: user.uid },
              taskId: { stringValue: taskId },
              status: { stringValue: "ACTIVE" },
              requiredSeconds: { integerValue: String(requiredSeconds) },
              rewardBcp: { integerValue: String(rewardBcp) },
              startedAtMs: { integerValue: String(nowMs) },
              lastHeartbeatAtMs: { integerValue: String(nowMs) },
              lastPlaying: { booleanValue: false },
              accumulatedPlayedMs: { integerValue: "0" },
              lastPlayerTimeSeconds: { doubleValue: 0 },
              expiresAtMs: { integerValue: String(expiresAtMs) },
              createdAt: { timestampValue: nowIso },
              updatedAt: { timestampValue: nowIso },
            },
          },
        },
      ],
    }),
  });
  if (!commitRes.ok) {
    return jsonResponse({ success: false, message: `Could not start watch session (${commitRes.status}).` }, 500);
  }
  return jsonResponse({
    success: true,
    alreadyClaimed: false,
    sessionId,
    taskId,
    requiredSeconds,
    accumulatedPlayedSeconds: 0,
    remainingSeconds: requiredSeconds,
    rewardBcp,
    expiresAtMs,
    serverTimeMillis: nowMs,
  });
}

async function handleYouTubeWatchHeartbeat(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json().catch(() => ({}))) as {
    sessionId?: string;
    isPlaying?: boolean;
    playerTimeSeconds?: number;
  };
  const sessionId = sanitizeKey(body.sessionId ?? "", 100);
  if (!sessionId) {
    return jsonResponse({ success: false, message: "sessionId is required." }, 400);
  }
  const sessionDoc = await getFirestoreDoc(env, accessToken, `youtube_watch_sessions/${sessionId}`);
  if (!sessionDoc) {
    return jsonResponse({ success: false, message: "Watch session not found." }, 404);
  }
  if (readStringField(sessionDoc, "userId", "") !== user.uid) {
    return jsonResponse({ success: false, message: "Forbidden: watch session belongs to another user." }, 403);
  }

  const nowMs = Date.now();
  const isPlaying = body.isPlaying === true;
  const rawPlayerTime = body.playerTimeSeconds !== undefined ? Number(body.playerTimeSeconds) : undefined;
  const playerTimeSeconds = rawPlayerTime !== undefined && Number.isFinite(rawPlayerTime) && rawPlayerTime >= 0
    ? rawPlayerTime
    : undefined;
  const lastPlayerRaw = (sessionDoc.fields as Record<string, { doubleValue?: number; integerValue?: string }> | undefined)
    ?.lastPlayerTimeSeconds;
  const lastPlayerTimeSeconds = lastPlayerRaw?.doubleValue ?? (lastPlayerRaw?.integerValue ? Number(lastPlayerRaw.integerValue) : undefined);

  const adv = advanceYouTubeWatchSession(
    {
      status: readStringField(sessionDoc, "status", "ACTIVE"),
      startedAtMs: readIntField(sessionDoc, "startedAtMs", 0),
      lastHeartbeatAtMs: readIntField(sessionDoc, "lastHeartbeatAtMs", nowMs),
      lastPlaying: readBoolField(sessionDoc, "lastPlaying", false),
      accumulatedPlayedMs: readIntField(sessionDoc, "accumulatedPlayedMs", 0),
      requiredSeconds: readIntField(sessionDoc, "requiredSeconds", 60),
      expiresAtMs: readIntField(sessionDoc, "expiresAtMs", 0),
      lastPlayerTimeSeconds,
    },
    { isPlaying, nowMs, playerTimeSeconds }
  );
  if (!adv.ok) {
    return jsonResponse({ success: false, message: adv.message }, adv.status);
  }

  const prefix = docPrefix(env);
  const nowIso = new Date(nowMs).toISOString();
  const fields: Record<string, unknown> = {
    lastHeartbeatAtMs: { integerValue: String(adv.nextLastHeartbeatAtMs) },
    lastPlaying: { booleanValue: adv.nextLastPlaying },
    accumulatedPlayedMs: { integerValue: String(adv.nextAccumulatedPlayedMs) },
    updatedAt: { timestampValue: nowIso },
  };
  const fieldPaths = ["lastHeartbeatAtMs", "lastPlaying", "accumulatedPlayedMs", "updatedAt"];
  if (playerTimeSeconds !== undefined) {
    fields.lastPlayerTimeSeconds = { doubleValue: playerTimeSeconds };
    fieldPaths.push("lastPlayerTimeSeconds");
  }

  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      writes: [
        {
          currentDocument: { updateTime: readUpdateTime(sessionDoc) },
          updateMask: { fieldPaths },
          update: {
            name: `${prefix}/youtube_watch_sessions/${sessionId}`,
            fields,
          },
        },
      ],
    }),
  });
  if (!commitRes.ok) {
    return jsonResponse({ success: false, message: "Watch session update conflict. Retry heartbeat." }, 409);
  }
  const requiredSeconds = Math.max(15, readIntField(sessionDoc, "requiredSeconds", 60));
  return jsonResponse({
    success: true,
    sessionId,
    status: "ACTIVE",
    requiredSeconds,
    accumulatedPlayedSeconds: Math.floor(adv.nextAccumulatedPlayedMs / 1000),
    remainingSeconds: adv.remainingSeconds,
    readyToComplete: adv.readyToComplete,
    serverTimeMillis: nowMs,
  });
}

async function handleYouTubeWatchComplete(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json().catch(() => ({}))) as { sessionId?: string };
  const sessionId = sanitizeKey(body.sessionId ?? "", 100);
  if (!sessionId) {
    return jsonResponse({ success: false, message: "sessionId is required." }, 400);
  }
  const sessionDoc = await getFirestoreDoc(env, accessToken, `youtube_watch_sessions/${sessionId}`);
  if (!sessionDoc) {
    return jsonResponse({ success: false, message: "Watch session not found." }, 404);
  }
  if (readStringField(sessionDoc, "userId", "") !== user.uid) {
    return jsonResponse({ success: false, message: "Forbidden: watch session belongs to another user." }, 403);
  }

  const taskId = sanitizeKey(readStringField(sessionDoc, "taskId", ""), 100);
  if (!taskId) {
    return jsonResponse({ success: false, message: "Session is missing taskId." }, 400);
  }
  const subId = sanitizeKey(`ytv_${user.uid}_${taskId}`, 120);
  const txIdemKey = sanitizeKey(`ytv_claim_${user.uid}_${taskId}`, 120);
  const claimTxDocId = `tx_${txIdemKey}`;

  const [taskDoc, existingSub] = await Promise.all([
    getFirestoreDoc(env, accessToken, `tasks/${taskId}`),
    getFirestoreDoc(env, accessToken, `task_submissions/${subId}`),
  ]);
  if (existingSub && readStringField(existingSub, "status", "") === "CLAIMED") {
    const existingTx = await getFirestoreDoc(env, accessToken, `transactions/${claimTxDocId}`);
    return jsonResponse({
      success: true,
      alreadyClaimed: true,
      rewardBcp: readIntField(existingSub, "rewardBcp", 0),
      newBalance: existingTx ? readIntField(existingTx, "balanceAfter", 0) : 0,
      claimTransactionId: claimTxDocId,
      submissionId: subId,
      message: "YouTube Views task reward already credited.",
    });
  }
  if (!taskDoc) {
    return jsonResponse({ success: false, message: "Task not found." }, 404);
  }
  if (!isYouTubeViewsCategory(readStringField(taskDoc, "category", ""), readStringField(taskDoc, "proofMode", ""))) {
    return jsonResponse({ success: false, message: "Task is not eligible for automatic watch completion." }, 403);
  }
  if (!readBoolField(taskDoc, "active", false)) {
    return jsonResponse({ success: false, message: "This YouTube Views task is no longer active." }, 409);
  }
  const modStatus = readStringField(taskDoc, "moderationStatus", "").toUpperCase();
  if (modStatus && modStatus !== "APPROVED") {
    return jsonResponse({ success: false, message: `Task is currently ${modStatus} and cannot be rewarded.` }, 409);
  }

  const nowMs = Date.now();
  const evalRes = evaluateYouTubeWatchCompletion(
    {
      status: readStringField(sessionDoc, "status", "ACTIVE"),
      startedAtMs: readIntField(sessionDoc, "startedAtMs", 0),
      lastHeartbeatAtMs: readIntField(sessionDoc, "lastHeartbeatAtMs", nowMs),
      lastPlaying: readBoolField(sessionDoc, "lastPlaying", false),
      accumulatedPlayedMs: readIntField(sessionDoc, "accumulatedPlayedMs", 0),
      requiredSeconds: readIntField(sessionDoc, "requiredSeconds", 60),
      expiresAtMs: readIntField(sessionDoc, "expiresAtMs", 0),
    },
    nowMs
  );
  if (!evalRes.ok) {
    return jsonResponse(
      { success: false, message: evalRes.message, remainingSeconds: evalRes.remainingSeconds },
      evalRes.status
    );
  }

  const rewardBcp = Math.max(0, readIntField(taskDoc, "rewardBcp", 0));
  if (rewardBcp <= 0) {
    return jsonResponse({ success: false, message: "This YouTube Views task has 0 BCP reward configured." }, 400);
  }
  const withdrawableEligible = readBoolField(taskDoc, "withdrawableEligible", false);
  const taskTitle = readStringField(taskDoc, "title", "YouTube Views Task");
  const requiredSeconds = Math.max(15, readIntField(sessionDoc, "requiredSeconds", 60));
  const nowIso = new Date(nowMs).toISOString();
  const prefix = docPrefix(env);

  const [walletDoc, ownerUserDoc] = await Promise.all([
    getFirestoreDoc(env, accessToken, `wallets/${user.uid}`),
    getFirestoreDoc(env, accessToken, `users/${user.uid}`),
  ]);
  const prevEligible = readIntField(walletDoc, "eligibleBalance", 0);
  const prevNonCashable = readIntField(walletDoc, "nonCashableBalance", 0);
  const nextEligible = prevEligible + (withdrawableEligible ? rewardBcp : 0);
  const nextNonCashable = prevNonCashable + (withdrawableEligible ? 0 : rewardBcp);
  const nextTotal = nextEligible + nextNonCashable;

  const writes: Array<Record<string, unknown>> = [
    {
      currentDocument: { updateTime: readUpdateTime(sessionDoc) },
      updateMask: { fieldPaths: ["status", "rewardedAtMs", "claimTransactionId", "updatedAt"] },
      update: {
        name: `${prefix}/youtube_watch_sessions/${sessionId}`,
        fields: {
          status: { stringValue: "REWARDED" },
          rewardedAtMs: { integerValue: String(nowMs) },
          claimTransactionId: { stringValue: claimTxDocId },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/task_submissions/${subId}`,
        fields: {
          userId: { stringValue: user.uid },
          taskId: { stringValue: taskId },
          taskTitle: { stringValue: taskTitle },
          rewardBcp: { integerValue: String(rewardBcp) },
          withdrawableEligible: { booleanValue: withdrawableEligible },
          verificationMode: { stringValue: "AUTO_VIEW_60S" },
          answerText: { stringValue: `Completed ${requiredSeconds}s active video playback (no ad).` },
          status: { stringValue: "CLAIMED" },
          reviewNote: { stringValue: `${requiredSeconds}s active playback verified by server (no ad)` },
          reviewedBy: { stringValue: "AUTO_WATCH_VERIFIED" },
          claimTransactionId: { stringValue: claimTxDocId },
          watchSessionId: { stringValue: sessionId },
          claimedAt: { timestampValue: nowIso },
          createdAt: { timestampValue: nowIso },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: walletDoc ? { updateTime: readUpdateTime(walletDoc) } : { exists: false },
      update: {
        name: `${prefix}/wallets/${user.uid}`,
        fields: {
          userId: { stringValue: user.uid },
          totalBalance: { integerValue: String(nextTotal) },
          eligibleBalance: { integerValue: String(nextEligible) },
          nonCashableBalance: { integerValue: String(nextNonCashable) },
          gamePointsBalance: { integerValue: String(readIntField(walletDoc, "gamePointsBalance", 0)) },
          pendingReserved: { integerValue: String(readIntField(walletDoc, "pendingReserved", 0)) },
          lifetimeEarned: { integerValue: String(readIntField(walletDoc, "lifetimeEarned", 0) + rewardBcp) },
          lifetimeWithdrawn: { integerValue: String(readIntField(walletDoc, "lifetimeWithdrawn", 0)) },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
    {
      currentDocument: { exists: false },
      update: {
        name: `${prefix}/transactions/${claimTxDocId}`,
        fields: {
          userId: { stringValue: user.uid },
          type: { stringValue: "CREDIT" },
          source: { stringValue: "TASK_REWARD" },
          amount: { integerValue: String(rewardBcp) },
          withdrawableEligible: { booleanValue: withdrawableEligible },
          currencyBucket: { stringValue: "BCP" },
          status: { stringValue: "COMPLETED" },
          description: { stringValue: `YouTube Views reward: ${taskTitle}`.slice(0, 240) },
          referenceId: { stringValue: subId },
          idempotencyKey: { stringValue: txIdemKey },
          balanceAfter: { integerValue: String(nextTotal) },
          verificationMode: { stringValue: "AUTO_VIEW_60S" },
          createdAt: { timestampValue: nowIso },
          updatedAt: { timestampValue: nowIso },
        },
      },
    },
  ];

  if (ownerUserDoc) {
    writes.push({
      currentDocument: { updateTime: readUpdateTime(ownerUserDoc) },
      updateMask: { fieldPaths: ["totalBcpEarned", "updatedAt"] },
      update: {
        name: `${prefix}/users/${user.uid}`,
        fields: {
          totalBcpEarned: { integerValue: String(readIntField(ownerUserDoc, "totalBcpEarned", 0) + rewardBcp) },
          updatedAt: { timestampValue: nowIso },
        },
      },
    });
  }

  if (readBoolField(taskDoc, "paidWithDiamonds", false)) {
    const creatorUid = readStringField(taskDoc, "createdByUserId", "");
    const reqPart = Math.max(1, readIntField(taskDoc, "requiredParticipants", 1));
    const curDone = Math.max(0, readIntField(taskDoc, "completedParticipants", 0));
    const nextDone = curDone + 1;
    const locked = Math.max(0, readIntField(taskDoc, "diamondBudgetLocked", 0));
    const settled = Math.max(0, readIntField(taskDoc, "diamondBudgetSettled", 0));
    const refunded = Math.max(0, readIntField(taskDoc, "diamondBudgetRefunded", 0));
    const costPer = Math.max(0, readIntField(taskDoc, "diamondCostPerParticipant", 0));
    const settleAmt = Math.min(costPer, Math.max(0, locked - settled - refunded));
    writes.push({
      currentDocument: { updateTime: readUpdateTime(taskDoc) },
      updateMask: { fieldPaths: ["completedParticipants", "diamondBudgetSettled", "active", "updatedAt"] },
      update: {
        name: `${prefix}/tasks/${taskId}`,
        fields: {
          completedParticipants: { integerValue: String(nextDone) },
          diamondBudgetSettled: { integerValue: String(settled + settleAmt) },
          active: { booleanValue: readBoolField(taskDoc, "active", false) && nextDone < reqPart },
          updatedAt: { timestampValue: nowIso },
        },
      },
    });
    if (creatorUid && settleAmt > 0) {
      const creatorDiaDoc = await getFirestoreDoc(env, accessToken, `diamond_wallets/${creatorUid}`);
      if (creatorDiaDoc) {
        const prevLocked = Math.max(0, readIntField(creatorDiaDoc, "lockedBalance", 0));
        writes.push({
          currentDocument: { updateTime: readUpdateTime(creatorDiaDoc) },
          updateMask: { fieldPaths: ["lockedBalance", "updatedAt"] },
          update: {
            name: `${prefix}/diamond_wallets/${creatorUid}`,
            fields: {
              lockedBalance: { integerValue: String(Math.max(0, prevLocked - settleAmt)) },
              updatedAt: { timestampValue: nowIso },
            },
          },
        });
      }
      const settleId = sanitizeKey(`dia_stl_${subId}`, 120);
      writes.push({
        currentDocument: { exists: false },
        update: {
          name: `${prefix}/diamond_ledger/${settleId}`,
          fields: {
            transactionId: { stringValue: settleId },
            userId: { stringValue: creatorUid },
            type: { stringValue: "DEBIT" },
            amount: { integerValue: String(settleAmt) },
            source: { stringValue: "TASK_BUDGET_SETTLED" },
            referenceId: { stringValue: subId },
            description: { stringValue: `YouTube Views settled: ${taskTitle}`.slice(0, 240) },
            status: { stringValue: "COMPLETED" },
            balanceAfter: { integerValue: String(readIntField(creatorDiaDoc, "balance", 0)) },
            createdAt: { timestampValue: nowIso },
          },
        },
      });
    }
  }

  const commitRes = await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({ writes }),
  });
  if (!commitRes.ok) {
    const errText = await commitRes.text().catch(() => "");
    if (commitRes.status === 409 || errText.includes("ALREADY_EXISTS") || errText.includes("FAILED_PRECONDITION")) {
      return jsonResponse({ success: false, message: "Reward already credited or concurrent update detected." }, 409);
    }
    return jsonResponse({ success: false, message: `YouTube watch reward commit failed (${commitRes.status}).` }, 500);
  }
  return jsonResponse({
    success: true,
    alreadyClaimed: false,
    rewardBcp,
    newBalance: nextTotal,
    claimTransactionId: claimTxDocId,
    submissionId: subId,
    message: `Watched ${requiredSeconds}s! +${rewardBcp} BCP credited automatically.`,
  });
}

async function handleYouTubeWatchCancel(
  request: Request,
  env: Env,
  accessToken: string,
  user: VerifiedFirebaseUser
): Promise<Response> {
  const body = (await request.json().catch(() => ({}))) as { sessionId?: string };
  const sessionId = sanitizeKey(body.sessionId ?? "", 100);
  if (!sessionId) {
    return jsonResponse({ success: false, message: "sessionId is required." }, 400);
  }
  const sessionDoc = await getFirestoreDoc(env, accessToken, `youtube_watch_sessions/${sessionId}`);
  if (!sessionDoc) {
    return jsonResponse({ success: true, cancelled: false });
  }
  if (readStringField(sessionDoc, "userId", "") !== user.uid) {
    return jsonResponse({ success: false, message: "Forbidden: watch session belongs to another user." }, 403);
  }
  const statusUpper = readStringField(sessionDoc, "status", "").toUpperCase();
  if (statusUpper !== "ACTIVE") {
    return jsonResponse({ success: true, cancelled: false, status: statusUpper });
  }
  const prefix = docPrefix(env);
  const nowIso = new Date().toISOString();
  await fetch(`https://firestore.googleapis.com/v1/${prefix}:commit`, {
    method: "POST",
    headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      writes: [
        {
          currentDocument: { updateTime: readUpdateTime(sessionDoc) },
          updateMask: { fieldPaths: ["status", "lastPlaying", "updatedAt"] },
          update: {
            name: `${prefix}/youtube_watch_sessions/${sessionId}`,
            fields: {
              status: { stringValue: "CANCELLED" },
              lastPlaying: { booleanValue: false },
              updatedAt: { timestampValue: nowIso },
            },
          },
        },
      ],
    }),
  });
  return jsonResponse({ success: true, cancelled: true, status: "CANCELLED" });
}


