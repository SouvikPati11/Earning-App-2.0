# Google Sign-In Setup

Authentication uses **Jetpack Credential Manager** (`androidx.credentials` + `com.google.android.libraries.identity.googleid`) combined with Firebase Authentication (`GoogleAuthProvider`).

## Implementation Overview
- `CredentialManagerHelper.kt` resolves the Web Client ID dynamically from Google Services resources via `context.getString(R.string.default_web_client_id)` — never hardcode OAuth client IDs in Kotlin source.
- Both returning-user silent sign-in (`GetGoogleIdOption`) and interactive account picker (`GetSignInWithGoogleOption`) are supported.
- On first sign-in, `AuthRepository.ensureUserInitialized()` atomically initializes the user's `/users/{uid}` profile, single `/wallets/{uid}`, and if eligible, the bootstrap admin doc in `/admins/{uid}`.

## Required Firebase & Google Cloud Checklist
1. Open **Firebase Console → Authentication → Sign-in method** and enable **Google**.
2. Confirm a Web Client ID exists in Google Cloud **APIs & Services → Credentials** and that `google-services.json` contains a matching `oauth_client` with `client_type: 3`.
3. Register SHA-1 and SHA-256 fingerprints for both:
   - `debug.keystore` (`keytool -list -v -keystore debug.keystore -alias androiddebugkey -storepass android`)
   - Your release upload keystore (`my-upload-key.jks`).
4. Ensure `google-services.json` is regenerated after adding new SHA fingerprints so Google Sign-In works seamlessly across debug and release builds.
