# Project Architecture

## Tech Stack
- **Language**: Kotlin 2.x
- **UI**: Jetpack Compose + Material Design 3 (`BcpArenaTheme`) + Navigation Compose (type-safe `@Serializable AppRoute`)
- **Architecture**: MVVM + Repository pattern with Kotlin Coroutines and `StateFlow` / `Flow`
- **Persistence**: Cloud Firestore (explicit named database instance via `R.string.firestore_database_id`) + Jetpack DataStore (`PreferencesManager`) for client UI & notification preferences
- **Authentication**: Firebase Auth + Jetpack `CredentialManager` (`GetSignInWithGoogleOption` / `GetGoogleIdOption`)
- **Security**: Firebase App Check (Play Integrity in release, Debug provider in debug builds) + zero-trust `firestore.rules`
- **Trusted Server Option**: Retrofit (`CloudflareBackendApi`) + Cloudflare Worker (`backend/cloudflare-worker/src/index.ts`)
- **Ads & Messaging**: Google Mobile Ads SDK (`AdMobManager`) + Firebase Cloud Messaging (`BcpFirebaseMessagingService`)

## Package Layout (`app/src/main/java/com/example/`)
- `BcpArenaApplication.kt` — Application entry point initializing Firebase App Check, Notification Channels, and Google Mobile Ads SDK.
- `MainActivity.kt` — Edge-to-edge host managing Auth state gate, keyed `MainViewModel` instantiation, and FCM deep-link forwarding.
- `core/` — `AdMobManager.kt`, `PreferencesManager.kt`, `FirestoreErrorHandler.kt` (`UiState`, retry/cancellation helpers).
- `data/model/Models.kt` — Firestore `@Keep @IgnoreExtraProperties` entities (`UserProfile`, `BcpWallet`, `WalletTransaction`, `EarningTask`, `TaskSubmission`, `WithdrawalRequest`, `LudoRoom`, etc.) and `@Serializable` config payloads.
- `data/remote/BackendApi.kt` — Retrofit client attaching Firebase Auth ID tokens as `Authorization: Bearer <idToken>` headers.
- `data/repository/` — `AuthRepository`, `WalletRepository`, `EarningRepository`, `WithdrawalRepository`, `LudoRepository`, `NotificationRepository`, `AdminRepository`.
- `ludo/` — Pure deterministic `LudoEngine.kt` and custom `LudoBoardCanvas.kt`.
- `notifications/` — `BcpFirebaseMessagingService.kt`.
- `ui/auth/` — `AuthScreen.kt` & `CredentialManagerHelper.kt`.
- `ui/viewmodel/` — `MainViewModel.kt` (user-scoped) and `AdminViewModel.kt` (composed strictly when `isAdmin == true`).
- `ui/screens/` — `MainScaffold.kt`, `HomeScreen.kt`, `EarnScreen.kt`, `TasksScreen.kt`, `WalletWithdrawScreen.kt`, `LudoScreen.kt`, `NotificationsScreen.kt`, `ProfileSupportScreen.kt`, `AdminPanelScreen.kt`, `AdminConfigSections.kt`.
