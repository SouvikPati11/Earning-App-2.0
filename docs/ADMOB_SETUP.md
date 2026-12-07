# Google AdMob Setup & Compliance

BCP Arena integrates the **Google Mobile Ads SDK** (`com.google.android.gms:play-services-ads`) for Banner, Interstitial, and Rewarded Ads via `AdMobManager.kt`.

## Policy Compliance Rules
Per Google AdMob policies:
- **Rewarded Ads must NEVER grant cash, cryptocurrency, gift cards, or points redeemable for monetary value.**
- Accordingly, all AdMob rewards in BCP Arena are recorded with `withdrawableEligible = false` and credited strictly to `nonCashableBalance` inside the single BCP Wallet.
- `nonCashableBalance` is usable only for non-monetary in-app perks/free-play experiences and is permanently excluded from `eligibleBalance` when requesting payouts.
- Security enforcement in `/firestore.rules` explicitly blocks creating any `ad_rewards` document or `ADMOB_REWARD` transaction with `withdrawableEligible == true`.

## Configuring Ad Unit IDs
1. **Debug Builds**: `AdMobManager.kt` automatically uses Google's official sample Ad Unit IDs (`ca-app-pub-3940256099942544/...`) whenever `BuildConfig.DEBUG` is true or production IDs are left blank.
2. **Manifest App ID**: `app/build.gradle.kts` sets `manifestPlaceholders["admobAppId"]` to Google's sample App ID for safe development. Before Play Store release, replace `admobAppId` in Gradle (or inject from an environment variable) with your verified AdMob Application ID.
3. **Dynamic Remote Configuration**: Admins can update live Rewarded & Banner Ad Unit IDs, global ad toggles, BCP per ad, and daily ad caps inside **Admin Panel → Config → AdMob Controls** (`/app_settings/admob`).
