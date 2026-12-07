# Trusted Backend Setup (Cloudflare Workers Free Tier)

Because BCP Arena targets the **Firebase Spark Plan** without Firebase Cloud Functions, `/backend/cloudflare-worker/` provides a zero-cost, trusted serverless API built on **Cloudflare Workers**.

## Capabilities & Free-Tier Limits
- **Free Tier**: 100,000 requests/day on Cloudflare Workers.
- **Verification**: Verifies Firebase Auth ID Tokens (RS256 against Google public JWKs) on every request.
- **Server-Side RNG & Anti-Cheat**: Executes Scratch Card and Spin Wheel probability rolls server-side (`crypto.getRandomValues`) with idempotency keys and Firestore REST atomic commits.
- **AdMob Policy Enforcement**: `POST /api/rewards/admob` forces `withdrawableEligible: false` on all ad credits.
- **FCM HTTP v1 Push**: Dispatches real push notifications from `POST /api/admin/notify` after verifying admin authorization.

## Deployment Steps
1. Install dependencies:
   ```bash
   cd backend/cloudflare-worker
   npm install
   ```
2. Configure `/backend/cloudflare-worker/wrangler.toml` (`FIREBASE_PROJECT_ID`, `FIRESTORE_DATABASE_ID`, `BOOTSTRAP_ADMIN_EMAIL`).
3. Create a Google Cloud Service Account with **Cloud Datastore User** and **Firebase Cloud Messaging API Admin** roles, download the JSON locally (never commit it), and upload secrets via Wrangler:
   ```bash
   npx wrangler secret put GOOGLE_CLIENT_EMAIL
   npx wrangler secret put GOOGLE_PRIVATE_KEY
   ```
4. Deploy:
   ```bash
   npx wrangler deploy
   ```
5. Set the resulting worker URL in `BACKEND_BASE_URL` via GitHub Actions Secrets, an environment variable, a Gradle property, or `.env` (never commit `.env`). When `BACKEND_BASE_URL` is unset or empty, `BuildConfig.BACKEND_BASE_URL` compiles safely as `""` and the app runs directly via Firestore security-rule-enforced atomic transactions.
