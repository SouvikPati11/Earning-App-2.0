# Firebase Setup (Spark Plan)

BCP Arena runs completely on the **Firebase Spark Plan (free tier)** and does not require Firebase Cloud Functions, Firebase Cloud Storage, or a Blaze billing account.

## Enabled Firebase Services
1. **Firebase Authentication**: Google Sign-In provider enabled.
2. **Cloud Firestore**: Named database ID configured in `app/src/main/res/values/firebase_applet_config.xml` (`firestore_database_id`). The Android codebase resolves Firestore using `FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))`.
3. **Firebase Cloud Messaging (FCM)**: Enabled via `google-services.json` and `BcpFirebaseMessagingService`.
4. **Firebase App Check**: Enabled in `BcpArenaApplication.kt` using `PlayIntegrityAppCheckProviderFactory` (release) and `DebugAppCheckProviderFactory` (debug builds).

## Checking the Android Package Name
The Android application ID configured in `app/build.gradle.kts` (`defaultConfig.applicationId`) is:
```kotlin
applicationId = "com.aistudio.bcparena.qzkmvx"
```
Your Firebase Android app entry **must** use the exact same package name (`com.aistudio.bcparena.qzkmvx`) inside `google-services.json` under `client[].client_info.android_client_info.package_name`.

## Configuring the Web OAuth Client ID (`default_web_client_id`)
`CredentialManagerHelper.kt` obtains `R.string.default_web_client_id`, which is generated automatically at build time by the **Google Services Gradle Plugin** (`:app:processDebugGoogleServices`) from `app/google-services.json`.

To ensure `default_web_client_id` is included in `google-services.json`:
1. Open **Firebase Console → Build → Authentication → Sign-in method**.
2. Enable the **Google** sign-in provider and save.
   - Enabling Google Sign-In in Firebase automatically creates a **Web client (`client_type: 3`)** entry in `oauth_client` inside `google-services.json`.
   - Alternatively, in **Google Cloud Console → APIs & Services → Credentials**, verify an **OAuth 2.0 Client ID** of type **Web application** exists for your project and appears under **Web SDK configuration** in Firebase Authentication.
3. Add your SHA-1 and SHA-256 certificate fingerprints (both debug and release upload keys) under **Firebase Console → Project Settings → Your apps → Android app → Add fingerprint**.

## Downloading `google-services.json` & Local Development
1. In **Firebase Console → Project Settings → Your apps**, select the Android app (`com.aistudio.bcparena.qzkmvx`).
2. Click **Download google-services.json**.
3. Open the downloaded file locally and verify:
   - `"package_name"` matches `"com.aistudio.bcparena.qzkmvx"`.
   - `"oauth_client"` contains an object with `"client_type": 3` and a non-empty `"client_id"`.
4. Place the file at:
   ```text
   app/google-services.json
   ```
   > `app/google-services.json` is listed in `.gitignore` and `app/.gitignore` so private Firebase configuration is never accidentally committed to Git.

## Firestore Rules Deployment
1. Deploy `/firestore.rules`:
   ```bash
   firebase deploy --only firestore:rules
   ```
2. Ensure `app/src/main/res/values/firebase_applet_config.xml` matches your target Firestore database ID (or `(default)` for standalone Firebase projects).
