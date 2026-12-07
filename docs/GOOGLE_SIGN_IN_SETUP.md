# Google Sign-In Setup

Authentication uses **Jetpack Credential Manager** (`androidx.credentials` + `com.google.android.libraries.identity.googleid`) orchestrated by `LoginViewModel` and `CredentialManagerHelper`, combined with Firebase Authentication (`GoogleAuthProvider`).

## Implementation Overview
- `CredentialManagerHelper.kt` resolves the Web OAuth Client ID dynamically from Google Services resources via `context.getString(R.string.default_web_client_id)` — never hardcode OAuth client IDs in Kotlin source.
- `Context.findActivity()` unwraps `ContextWrapper` chains safely so `CredentialManager.create(activity)` and `getCredential(activity, ...)` always receive the host `Activity`.
- `LoginViewModel` enforces single-flight Google Sign-In execution, cancels any background silent-check job when the user taps **Continue with Google**, and tries `GetSignInWithGoogleOption` with a clean single-option `GetGoogleIdOption(filterByAuthorizedAccounts = false)` fallback if the device reports `NoCredentialException` or `GetCredentialUnsupportedException`.
- `AuthErrorMapper` maps all `CredentialManager`, Google ID Token, and `FirebaseAuthException` failures into structured diagnostic codes (`BcpAuth` logcat tag without tokens/credentials) and clear user-facing retry guidance.
- On first sign-in, `AuthRepository.ensureUserInitialized()` atomically initializes `/users/{uid}`, `/wallets/{uid}`, `/leaderboard/{uid}`, and if eligible, `/admins/{uid}`, returning `EnsureUserOutcome(profile, isNewUser)` so first-time users see the skippable onboarding flow while returning users go directly to Home.

## Required Firebase & Google Cloud Checklist
1. Open **Firebase Console → Authentication → Sign-in method** and ensure **Google** is **Enabled**.
2. Confirm a Web Client ID exists in Google Cloud **APIs & Services → Credentials** and that `app/google-services.json` contains a matching `oauth_client` with `client_type: 3`.
3. Register **both SHA-1 and SHA-256** fingerprints in **Firebase Console → Project Settings → Your Apps (`com.aistudio.bcparena.qzkmvx`)** for:
   - **Debug**: `keytool -list -v -keystore debug.keystore -alias androiddebugkey -storepass android`
     - Current `debug.keystore` SHA-1: `4F:03:93:C3:8A:19:30:BA:39:6E:80:47:52:1F:54:2F:51:0E:A6:FB`
   - **Release Upload Keystore**: `keytool -list -v -keystore /path/to/my-upload-key.jks -alias upload`
   - **Play App Signing** (if publishing to Google Play): copy SHA-1 and SHA-256 from Google Play Console → App Integrity.
4. Re-download `google-services.json` from Firebase Console after adding release SHA fingerprints and update your local `app/google-services.json` and GitHub Actions secret `GOOGLE_SERVICES_JSON_BASE64`.
