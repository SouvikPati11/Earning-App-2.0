# BCP Arena — Ads & Mediation Architecture

## 1. Configured Ad Networks
BCP Arena uses a unified `UnifiedAdsManager` (`app/src/main/java/com/example/ads/UnifiedAdsManager.kt`) that supports independent per-format switching from the Admin Control Center (`app_settings/admob`):

| Ad Format | Supported Networks | Unity Ads Default Placement | AdMob Default Behavior |
|---|---|---|---|
| **Banner** | `ADMOB`, `UNITY` | `BP_Banner_Android` | Configured `bannerUnitId` or Google Test Banner |
| **Interstitial** | `ADMOB`, `UNITY` | `BP_Interstitial_Android` | Configured `interstitialUnitId` or Google Test Interstitial |
| **Rewarded Video** | `ADMOB`, `UNITY` | `BP_Rewarded_Android` | Configured `rewardedUnitId` or Google Test Rewarded |

### Unity Ads SDK Integration
- Dependency: `com.unity3d.ads:unity-ads:4.22.0`
- Unity Game ID: `800500675`
- Configurable in **Admin Control Center → Ads & Limits**:
  - `unityGameId`, `unityTestMode`
  - `unityBannerPlacement` (`BP_Banner_Android`)
  - `unityInterstitialPlacement` (`BP_Interstitial_Android`)
  - `unityRewardedPlacement` (`BP_Rewarded_Android`)

---

## 2. Placement & Deduplication Rules
- **Banner Deduplication**: Maximum **1 banner slot** on `HomeScreen` (`homeBannerEnabled`) and **1 banner slot** on `EarnScreen` (`earnBannerEnabled`). No banner is placed inside the global `bottomBar` scaffold.
- **Post-Match Interstitial**: Shown once after Ludo match completion when `ludoInterstitialEnabled` is active.
- **Rewarded Ads**:
  - **Watch Ad**: Upfront reward preview + active network label, explicit completion verification before credit, plus live tiered cooldown countdown.
  - **Winner Ad Bonus**: Optional once-per-win rewarded video bonus after winning a Ludo match (`WINNER_AD_BONUS`).

---

## 3. Non-Withdrawable Reward Enforcement
All rewarded video credits (`ADMOB_REWARD`, `UNITY_AD_REWARD`, `WINNER_AD_BONUS`) are credited into the user's unified `totalBalance` (`BCP Points`) while internally incrementing `nonCashableBalance` with `withdrawableEligible = false`.  
Both client domain rules (`WalletLedgerPolicy`), Firestore Security Rules (`firestore.rules`), and Cloudflare Worker endpoints reject any attempt to convert or withdraw ad-derived rewards.

---

## 4. Tiered Ad Cooldowns (Anti-Spam)
Configured independently for **Spin Wheel** (`spinTiers`) and **Watch Ad** (`watchAdTiers`) in `app_settings/ad_cooldowns` and enforced in both `AdCooldownPolicy` and Firestore `ad_cooldowns/{uid}_{featureKey}`:
- Example Tiers: Ads `1..3` → `15s/20s`, Ads `4..6` → `45s/60s`, Ads `7+` (`endAdNumber = 0`) → `90s/120s`.
- Users see a live countdown timer inside `EarnScreen` before starting the next cooldown-gated ad.
