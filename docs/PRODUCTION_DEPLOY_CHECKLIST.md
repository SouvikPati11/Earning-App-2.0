# BCP Reward v1.1.0 (Diamond) — Production Deployment & Smoke Test Checklist

## Verified Production Targets
- **Firebase Project ID**: `lifereset-e709f`
- **Firebase Project Number**: `182193506454`
- **Firestore Database ID**: `ai-studio-android-bcparena-88d38fd4-6367-42fe-8cde-0dc154b6ac64`
- **Cloudflare Worker**: `bcp-arena-worker` (`backend/cloudflare-worker/wrangler.toml`)
- **App Check Flag**: `ENFORCE_APP_CHECK = "false"` *(do not enable until older Play Store builds and Play Integrity rates are confirmed)*
- **Android App**: `com.aistudio.bcparena.qzkmvx` • `versionName = "1.1.0"` • `versionCode = 3`

## Pre-Deployment Validation (Automated in `deploy-production.yml`)
1. Config alignment guard across `.firebaserc`, `firebase.json`, `wrangler.toml`, `firebase_applet_config.xml`, and `app/build.gradle.kts`.
2. Worker dependency install (`npm ci`) and TypeScript check (`tsc --noEmit`).
3. Worker security & Diamond regression tests (`node --test backend/cloudflare-worker/test/security.test.mjs`).
4. Firestore Rules Emulator tests (`firestore.test.js`).
5. Explicit confirmation input (`confirm_production = DEPLOY`) before any remote change runs.

## Required Secrets (Names Only — Never Share Values)

### GitHub Actions Secrets (`Settings → Secrets and variables → Actions`)
For **`.github/workflows/deploy-production.yml`** (Backend & Rules):
- `FIREBASE_SERVICE_ACCOUNT_JSON` (Service account JSON for project `lifereset-e709f` with the four least-privilege roles below)
  - **`roles/serviceusage.serviceUsageConsumer`** *(exact fix for `HTTP Error 403: Permission denied to get service [firestore.googleapis.com]` — grants `serviceusage.services.get` and `serviceusage.services.use`)*
  - **`roles/firebaserules.admin`** *(grants `resourcemanager.projects.get` and `firebaserules.releases.*` / `firebaserules.rulesets.*`)*
  - **`roles/datastore.viewer`** *(grants `datastore.databases.getMetadata` required by `firebase-tools@15.38.1` to verify the named Firestore database exists; a custom role with only `datastore.databases.getMetadata` can be used if you want zero document-read access)*
  - **`roles/datastore.indexAdmin`** *(grants `datastore.indexes.list`, `datastore.indexes.get`, `datastore.indexes.create`, `datastore.indexes.update`, and `datastore.indexes.delete` required to deploy `firestore.indexes.json` via `firebase deploy --only firestore:rules,firestore:indexes`)*
  - Also used by the workflow to auto-sync missing `GOOGLE_CLIENT_EMAIL` / `GOOGLE_PRIVATE_KEY` secrets to `bcp-arena-worker` safely via stdin.
- `GCP_IAM_ADMIN_SA_JSON` *(Optional — only needed when explicitly running the preflight with `AUTO_GRANT_IAM=true` to add missing least-privilege roles automatically. `AUTO_GRANT_IAM` is disabled by default, so preflight fails closed without modifying IAM unless explicitly authorized; requires `resourcemanager.projects.getIamPolicy` and `resourcemanager.projects.setIamPolicy`, e.g., `roles/resourcemanager.projectIamAdmin`.)*
- `CLOUDFLARE_API_TOKEN` (Cloudflare API token with Workers Scripts Edit permission)
- `CLOUDFLARE_ACCOUNT_ID` (Your Cloudflare Account ID from Dashboard URL / Overview)
- `REPO_CONFIG_TOKEN` *(Optional — fine-grained token with `Variables: Read and write` to also sync repository variable `BACKEND_BASE_URL`. Even without it, `deploy-production.yml` uploads the verified `bcp-reward-worker-url` artifact and `android-ci.yml` consumes it automatically.)*

For **`.github/workflows/android-ci.yml`** (Signed Release AAB/APK):
- `BACKEND_BASE_URL` *(Automatic — resolved in order: `secrets.BACKEND_BASE_URL` → `vars.BACKEND_BASE_URL` → latest verified `bcp-reward-worker-url` artifact from `deploy-production.yml`.)*
- `ADMOB_APP_ID` (Production AdMob App ID: `ca-app-pub-16digits~10digits`, NOT Google's test ID)
- `GOOGLE_SERVICES_JSON_BASE64` (Base64 of `app/google-services.json` containing `com.aistudio.bcparena.qzkmvx`, Web OAuth client `client_type: 3`, Upload Key SHA-1 `client_type: 1`, and Debug SHA-1 `client_type: 1` because `build_release_apk_aab` depends on `test_and_build_debug`)
- `DEBUG_KEYSTORE_BASE64` *(Required by `android-ci.yml` as currently written because `build_release_apk_aab` has `needs: test_and_build_debug`, even though Gradle's Release task itself does not use the debug keystore.)*
- `KEYSTORE_BASE64` (Base64 of upload keystore `my-upload-key.jks`, alias `upload`)
- `STORE_PASSWORD` (Upload keystore password)
- `KEY_PASSWORD` (Upload key password)

### Cloudflare Worker Secrets (`Workers & Pages → bcp-arena-worker → Settings → Variables and Secrets`)
Required (Type: **Secret**):
- `GOOGLE_CLIENT_EMAIL`
- `GOOGLE_PRIVATE_KEY`

Optional (leave unset to keep fail-closed unless you use those provider SSV callbacks):
- `UNITY_S2S_SECRET`
- `META_SSV_TOKEN`

## Post-Deployment Smoke Tests
1. **Backend health & time**:
   - Open `<WORKER_URL>/health` in a browser → verify HTTP `200` and `"status":"ok"`.
   - Open `<WORKER_URL>/api/time` → verify HTTP `200` and current `serverTimeMillis`.
2. **Authenticated request guard**:
   - Verified automatically by `deploy-production.yml`: unauthenticated `POST /api/tasks/create-with-diamond` returns HTTP `401`.
   - Inside the signed-in Android app, verify Home / Wallet / Tasks load without permission errors.
3. **BCP reward + Diamond dual credit**:
   - Watch one eligible rewarded ad (with SSV verification) on a test account.
   - Verify the exact existing BCP reward credits to BCP Wallet **and** the configured Diamond bonus credits separately to `diamond_wallets` / `diamond_ledger`.
   - Confirm duplicate/retry tap does **not** double-credit either currency.
4. **Diamond task creation**:
   - Create a task using Diamonds from **Tasks**.
   - Confirm **only** the creator's Diamond balance is deducted (`TASK_CREATION_FEE`) and the creator's BCP balance is unchanged.
   - Confirm a task completer still receives the exact existing BCP reward.
5. **Diamond refund after task creation failure**:
   - If task creation fails after Diamond deduction (e.g. network drop or retry with same `idempotencyKey`), confirm `TASK_CREATION_REFUND` restores the exact fee once and never double-refunds.
6. **Existing BCP wallet & withdrawals**:
   - Open **Wallet & Withdraw**, verify BCP balance breakdown, transaction history, UPI/Binance limits, fees, and withdrawal request/cancel behave exactly as before.
   - Confirm Diamonds cannot be withdrawn, transferred, or converted to BCP.
