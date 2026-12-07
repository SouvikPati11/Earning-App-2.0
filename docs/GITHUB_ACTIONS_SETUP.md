# GitHub Actions CI/CD Setup

Automated testing and APK/AAB packaging are configured in `/.github/workflows/android-ci.yml`.

## Workflows
1. **`test_and_build_debug`** (runs on every push/PR to `main`/`master` and manual dispatch):
   - Sets up JDK 21 and caches Gradle dependencies.
   - Decodes `GOOGLE_SERVICES_JSON_BASE64` if configured.
   - Runs `gradle :app:testDebugUnitTest`.
   - Builds Debug APK (`gradle :app:assembleDebug`) and uploads `bcp-arena-debug-apk` as a workflow artifact.
2. **`build_release_apk_aab`** (runs on `v*` release tags or manual `workflow_dispatch`):
   - Decodes `KEYSTORE_BASE64` and `GOOGLE_SERVICES_JSON_BASE64`.
   - Generates `.env` from `BACKEND_BASE_URL` secret.
   - Builds signed release APK (`assembleRelease`) and Android App Bundle (`bundleRelease`).
   - Uploads `bcp-arena-release-artifacts` and cleans up ephemeral keystore/env files.

## Required GitHub Repository Secrets
Add these under **Settings → Secrets and variables → Actions**:
- `KEYSTORE_BASE64`: Base64-encoded upload keystore (`.jks`)
- `STORE_PASSWORD`: Upload keystore password
- `KEY_PASSWORD`: Upload key alias (`upload`) password
- `GOOGLE_SERVICES_JSON_BASE64`: Base64-encoded `app/google-services.json`
- `BACKEND_BASE_URL`: (Optional) Deployed Cloudflare Worker URL
