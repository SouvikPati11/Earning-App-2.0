# Notification Setup (FCM & In-App Inbox)

BCP Arena provides dual delivery notifications:
1. **In-App Notification Center** (`/users/{userId}/notifications` + `/announcements`) synced in real time via Firestore.
2. **Push Notifications** via **Firebase Cloud Messaging (FCM)** handled by `BcpFirebaseMessagingService.kt`.

## Android Notification Channels & Permissions
- `BcpArenaApplication.kt` creates `R.string.default_notification_channel_id` on Android 8.0+ (`NotificationManager.IMPORTANCE_DEFAULT`).
- `AndroidManifest.xml` declares `android.permission.POST_NOTIFICATIONS`.
- `NotificationsScreen.kt` checks runtime notification permission on Android 13+ (API 33+) and prompts users cleanly using `ActivityResultContracts.RequestPermission()`.
- Users can toggle granular notification categories (Rewards, Withdrawals, Ludo Invites, Announcements) in **Notifications → Preferences** via Jetpack DataStore.

## Deep Links
Push payloads including `data["deep_link_route"]` route directly when tapped in `MainActivity.kt` + `MainScaffold.kt`:
- `wallet`, `withdraw`, `tasks`, `earn`, `ludo`, `notifications`, `support`, or `ludo_room:<roomId>`.

## Push Dispatch on Firebase Spark Plan
Because Firebase Cloud Functions require a Blaze billing plan, push notifications to other users' FCM tokens are dispatched using the **Cloudflare Worker** (`POST /api/admin/notify` in `backend/cloudflare-worker/src/index.ts`) calling **FCM HTTP v1** with a Service Account OAuth2 token.
