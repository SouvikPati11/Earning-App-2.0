# GitHub Actions CI/CD Setup

Automated Firebase validation, unit tests, and APK/AAB packaging are configured in `/.github/workflows/android-ci.yml`.

## How Firebase Configuration Works in CI
`app/google-services.json` is ignored by Git (`.gitignore` / `app/.gitignore`) so private Firebase project credentials are never committed to the repository. In GitHub Actions, both jobs (`test_and_build_debug` and `build_release_apk_aab`) decode the `GOOGLE_SERVICES_JSON_BASE64` secret into `app/google-services.json` **before** running `:app:processDebugGoogleServices`, `:app:compileDebugKotlin`, `:app:testDebugUnitTest`, `:app:assembleDebug`, or `:app:bundleDebug`.

Before Gradle runs, the workflow automatically verifies (without printing the secret or JSON contents):
1. `GOOGLE_SERVICES_JSON_BASE64` is configured and decodes cleanly into valid JSON.
2. An Android client entry matches `applicationId` (`com.aistudio.bcparena.qzkmvx`) in `app/build.gradle.kts`.
3. A Web OAuth Client (`client_type == 3`) is present so the Google Services Gradle Plugin generates `R.string.default_web_client_id`.

## Step-by-Step Secret Configuration

### 1. Download `google-services.json`
Follow `docs/FIREBASE_SETUP.md` to download `google-services.json` for `com.aistudio.bcparena.qzkmvx` after enabling Google Sign-In in Firebase Authentication.

### 2. Encode `google-services.json` as Single-Line Base64
- **Linux**:
  ```bash
  base64 -w 0 app/google-services.json
  ```
- **macOS**:
  ```bash
  base64 -i app/google-services.json | tr -d '\n'
  ```
- **Windows (PowerShell)**:
  ```powershell
  [Convert]::ToBase64String([IO.File]::ReadAllBytes("app\google-services.json"))
  ```

### 3. Add `GOOGLE_SERVICES_JSON_BASE64` to GitHub Repository Secrets
1. Open your GitHub repository.
2. Go to **Settings → Secrets and variables → Actions**.
3. Click **New repository secret**.
4. Name: `GOOGLE_SERVICES_JSON_BASE64`
5. Secret value: Paste the single-line Base64 string generated in Step 2.
6. Click **Add secret**.

## Workflow Jobs
1. **`test_and_build_debug`** (runs on push/PR to `main`/`master` and manual dispatch):
   - Decodes & validates `GOOGLE_SERVICES_JSON_BASE64` → `app/google-services.json`
   - Runs `./gradlew :app:processDebugGoogleServices :app:compileDebugKotlin`
   - Runs `./gradlew :app:testDebugUnitTest`
   - Builds Debug APK & AAB (`:app:assembleDebug :app:bundleDebug`)
   - Uploads `bcp-arena-debug-artifacts` and deletes temporary `app/google-services.json`
2. **`build_release_apk_aab`** (runs on `v*` release tags or manual `workflow_dispatch`):
   - Decodes & validates `GOOGLE_SERVICES_JSON_BASE64` → `app/google-services.json`
   - Decodes `KEYSTORE_BASE64` → `my-upload-key.jks`
   - Injects `BACKEND_BASE_URL` (or safely defaults to `""` when unset) into `BuildConfig` for both debug and release builds
   - Builds signed release APK & Play Store AAB (`:app:processReleaseGoogleServices :app:assembleRelease :app:bundleRelease`)
   - Uploads `bcp-arena-release-artifacts` and cleans up all temporary secrets

## All Required GitHub Repository Secrets
Add these under **Settings → Secrets and variables → Actions**:
- `GOOGLE_SERVICES_JSON_BASE64` (**Required for all builds**): Base64-encoded `app/google-services.json`
- `KEYSTORE_BASE64` (Required for release APK/AAB): Base64-encoded upload keystore (`.jks`)
- `STORE_PASSWORD` (Required for release APK/AAB): Upload keystore password
- `KEY_PASSWORD` (Required for release APK/AAB): Upload key alias (`upload`) password
- `BACKEND_BASE_URL` (Optional): Deployed Cloudflare Worker URL
