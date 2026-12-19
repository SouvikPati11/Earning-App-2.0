# BCP Reward v1.1.0 — Staging, Release & Google Play Checklist

> Never commit real private keys, service-account JSONs, keystore passwords, or production tokens into this repository or paste them into chat.

## 1. Environment & Resource Identifiers

Keep these identifiers strictly separated:

| Setting | Value / Format | Notes |
|---|---|---|
| Android `applicationId` | `com.aistudio.bcparena.qzkmvx` | Never change after Play Store launch |
| Android `namespace` | `com.example` | Source package/R class namespace |
| Target Version | `versionName = "1.1.0"`, `versionCode = 3` | Verified in `app/build.gradle.kts` |
| Firebase Project ID | `lifereset-e709f` | Used for Auth, App Check, FCM v1 URL |
| Firestore Database ID | `ai-studio-android-bcparena-88d38fd4-6367-42fe-8cde-0dc154b6ac64` | **NOT** the same as Project ID |
| Worker Name | `bcp-arena-worker` | `backend/cloudflare-worker/wrangler.toml` |

---

## 2. Cloudflare Worker Configuration (Staging vs Production)

### Public `[vars]` (`wrangler.toml`)
- `FIREBASE_PROJECT_ID`: `lifereset-e709f` (use a separate Firebase project for isolated staging)
- `FIRESTORE_DATABASE_ID`: `ai-studio-android-bcparena-88d38fd4-6367-42fe-8cde-0dc154b6ac64`
- `FIREBASE_PROJECT_NUMBER`: Your numeric Firebase Project Number (required when `ENFORCE_APP_CHECK = "true"`)
- `BOOTSTRAP_ADMIN_EMAIL`: Verified bootstrap admin Google account email
- `ENFORCE_APP_CHECK`: Set `"true"` for staging verification and production once Play Integrity & debug tokens are registered
- `ALLOWED_CORS_ORIGINS`: Empty for Android-only traffic, or explicit comma-separated origins for a web Admin dashboard (never `*`)
- `ALLOW_UNVERIFIED_AD_REWARDS`: **Keep `"false"`** in staging and production so rewarded ads require Google AdMob SSV cryptographic verification

### Secret Bindings (`wrangler secret put` ONLY)
Run inside `backend/cloudflare-worker/`:
```bash
wrangler secret put GOOGLE_CLIENT_EMAIL
wrangler secret put GOOGLE_PRIVATE_KEY
```

### Least-Privilege Service Account Permissions
Grant the Worker service account only what it needs:
- **Cloud Datastore User** (`roles/datastore.user`) for Firestore REST reads/writes
- **Firebase Cloud Messaging API Admin** (or custom role with `cloudmessaging.messages.create`) for `/api/admin/notify`
- Do **not** assign `Owner` or `Editor`.

### AdMob SSV Callback URL
Configure in Google AdMob → Rewarded Ad Units → Server-Side Verification:
```
https://<your-production-worker-domain>/api/admob/ssv
```
Do not enable Unity Ads or Meta Audience Network for cash-convertible rewards until their server-to-server cryptographic callbacks are implemented and verified.

---

## 3. Android Build Configuration (`.env` / CI Secrets)

Provide these via CI/CD secrets or local `.env` (never committed):
- `ADMOB_APP_ID`: Production AdMob App ID (`ca-app-pub-16digits~10digits`). Release builds (`assembleRelease` / `bundleRelease`) are blocked if this is missing, malformed, or set to Google's test ID.
- `BACKEND_BASE_URL`: Production HTTPS Cloudflare Worker base URL (`https://...`). Release builds are blocked if empty or non-HTTPS.
- `KEYSTORE_PATH`: Path to upload keystore (default `${rootDir}/my-upload-key.jks`)
- `STORE_PASSWORD`: Upload keystore password
- `KEY_PASSWORD`: Upload key password (`keyAlias = "upload"`)

### Release Hardening Verified in Code
- `firebase-appcheck-debug` is scoped to `debugImplementation` and isolated to `app/src/debug/java/com/example/AppCheckInstaller.kt`. Release uses `PlayIntegrityAppCheckProviderFactory` in `app/src/release/`.
- `HttpLoggingInterceptor` logs `NONE` in Release builds (`BuildConfig.DEBUG` gated).
- `app/src/main/res/xml/network_security_config.xml` sets `cleartextTrafficPermitted="false"`.
- `app/proguard-rules.pro` defines keep rules for Kotlinx Serialization, Moshi, Retrofit, Firebase, AdMob, Unity Ads, and Meta Audience Network.

---

## 4. Backward Compatibility (`v1.0.1` vs `v1.1.0`)

- **All-BCP Withdrawal Policy** (`totalBalance = eligibleBalance + nonCashableBalance`) preserves historical wallet fields and transaction documents without migration deletes.
- **`POST /api/referrals/claim`** retains backward compatibility when older clients pass `payload.referralCode`.
- **Important cutover note**: Once the tightened `firestore.rules` (blocking client wallet mutations, direct `removeAdsUnlocked` edits, and paid `ludo_rooms` creation) are deployed, older `v1.0.1` clients that relied on direct Firestore writes for rewards, withdrawals, or paid Ludo rooms will fail those specific writes.
- **Recommended rollout**:
  1. Deploy Cloudflare Worker to an **isolated staging** environment first.
  2. Deploy `firestore.rules` to staging and test all flows on a real Android device.
  3. Publish `v1.1.0` (`versionCode = 3`) to Play Store **Internal / Closed Testing** first, then staged production rollout.
  4. Use `app_settings/app_config` minimum-version prompt / notice to encourage `v1.0.1` users to upgrade before enforcing strict rules cutover if active `v1.0.1` traffic remains.

---

## 5. Staging Verification Checklist (Required Before Production)

1. Verify `GET /health` and `GET /api/time` respond over HTTPS.
2. Verify unauthenticated requests return `401` and invalid/missing App Check tokens return `403` when `ENFORCE_APP_CHECK = "true"`.
3. Verify AdMob SSV callback signature verification succeeds with a real AdMob test-device rewarded ad callback (both Watch Ad, Winner Ad Bonus, and Approved Task Claim).
4. Verify replay of a consumed `ssvTransactionId` or `adClaimId` returns `409`.
5. Verify Unity/Meta rewarded claims return `403` when `ALLOW_UNVERIFIED_AD_REWARDS = "false"`.
6. Verify paid Ludo room create → join → cancel refund → finish → win reward claim → retry on network failure on two real devices.
7. Verify UPI and Binance withdrawal creation, exact bucket allocation, same-UTC-day once-only cancellation quota restoration, and Admin status progression (`REQUESTED → APPROVED → PAID` and `REJECTED`).
8. Verify FCM token sync (`fcmToken` + `updatedAt`) succeeds after login and data-only push notifications arrive on Android 13+ (foreground, background, terminated).
9. Verify Admin Panel settings control App Open, Rewarded, Interstitial, and Banner placements properly.

---

## 6. Google Play Console Release Checklist

- [ ] Target API Level 36 (`compileSdk = 36`, `targetSdk = 36`)
- [ ] Version bump confirmed: `versionName = "1.1.0"`, `versionCode = 3`
- [ ] Signed AAB (`app/build/outputs/bundle/release/app-release.aab`) built with production `ADMOB_APP_ID`, `BACKEND_BASE_URL`, and upload keystore
- [ ] Play App Signing SHA-1 / SHA-256 registered in Firebase Console (required for Google Sign-In & Play Integrity)
- [ ] Data Safety form updated (Firebase Auth, Firestore, Analytics, FCM, AdMob/Unity/Meta ad SDKs)
- [ ] "Contains ads" declaration set to **Yes**
- [ ] Account deletion flow and public web deletion URL verified
- [ ] Privacy Policy URL accessible and matches collected data & ad SDK disclosures
- [ ] Internal / Closed Testing smoke test completed on a physical Android device
