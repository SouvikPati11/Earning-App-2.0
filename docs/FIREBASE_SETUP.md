# Firebase Setup (Spark Plan)

BCP Arena runs completely on the **Firebase Spark Plan (free tier)** and does not require Firebase Cloud Functions, Firebase Cloud Storage, or a Blaze billing account.

## Enabled Firebase Services
1. **Firebase Authentication**: Google Sign-In provider enabled.
2. **Cloud Firestore**: Named database ID configured in `app/src/main/res/values/firebase_applet_config.xml` (`firestore_database_id`). The Android codebase always resolves Firestore using `FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))`.
3. **Firebase Cloud Messaging (FCM)**: Enabled via `google-services.json` and `BcpFirebaseMessagingService`.
4. **Firebase App Check**: Enabled in `BcpArenaApplication.kt` using `PlayIntegrityAppCheckProviderFactory` (release) and `DebugAppCheckProviderFactory` (debug builds).

## Registering Your Own Firebase Project
1. Create a Firebase project on the Spark Plan in the Firebase Console.
2. Register Android app package ID `com.aistudio.bcparena.qzkmvx` (or your customized `applicationId` from `app/build.gradle.kts`).
3. Add your Debug and Release SHA-1 and SHA-256 certificate fingerprints in **Project Settings → Your Apps**.
4. Download `google-services.json` into `app/google-services.json` (or store base64 as `GOOGLE_SERVICES_JSON_BASE64` in GitHub Secrets for CI).
5. Deploy `/firestore.rules`:
   ```bash
   firebase deploy --only firestore:rules
   ```
6. Ensure `app/src/main/res/values/firebase_applet_config.xml` matches your target Firestore database ID (or `(default)` for standalone Firebase projects).
