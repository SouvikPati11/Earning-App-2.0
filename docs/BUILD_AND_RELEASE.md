# Build and Release Guide

## Local Development Build
1. Confirm Java 17/21 and Android SDK (`ANDROID_SDK_ROOT`) are configured.
2. Run unit & Robolectric tests:
   ```bash
   gradle :app:testDebugUnitTest
   ```
3. Build Debug APK:
   ```bash
   gradle :app:assembleDebug
   ```
   Output: `app/build/outputs/apk/debug/app-debug.apk`
4. Build Debug App Bundle (AAB):
   ```bash
   gradle :app:bundleDebug
   ```
   Output: `app/build/outputs/bundle/debug/app-debug.aab`

## Signed Release Build (Play Store)
Provide your upload keystore path and passwords via environment variables (never commit `.jks` or passwords into source control):
```bash
export KEYSTORE_PATH=/path/to/my-upload-key.jks
export STORE_PASSWORD=your_store_password
export KEY_PASSWORD=your_key_password
gradle :app:assembleRelease :app:bundleRelease
```
Outputs:
- `app/build/outputs/apk/release/app-release.apk`
- `app/build/outputs/bundle/release/app-release.aab`

## Pre-Release Verification Checklist
- Replace sample `admobAppId` in `app/build.gradle.kts` with your verified AdMob Application ID.
- Ensure Google Sign-In is enabled in Firebase Console → Authentication → Sign-in method.
- Register Release Upload Keystore and Play App Signing SHA-1 + SHA-256 in Firebase Console (`com.aistudio.bcparena.qzkmvx`) and refresh `app/google-services.json` (and GitHub Secret `GOOGLE_SERVICES_JSON_BASE64`).
- Verify `isMinifyEnabled` / ProGuard keep rules (`@Keep` models are annotated in `Models.kt`).

