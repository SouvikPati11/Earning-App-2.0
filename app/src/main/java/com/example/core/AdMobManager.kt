package com.example.core

import android.app.Activity
import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.gms.ads.rewarded.ServerSideVerificationOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

sealed interface AdLoadState {
    data object Idle : AdLoadState
    data object Loading : AdLoadState
    data object Ready : AdLoadState
    data class Failed(val reason: String) : AdLoadState
}

/**
 * Policy-compliant Google AdMob Rewarded & Interstitial Ad Manager.
 * Uses Google's official sample Ad Unit IDs in debug builds and admin-configured
 * production IDs in release builds. Rewarded Ads only grant non-cashable in-app BCP
 * and attach Server-Side Verification (SSV) custom claim metadata.
 */
class AdMobManager(private val context: Context) {

    private var rewardedAd: RewardedAd? = null
    private var interstitialAd: InterstitialAd? = null

    private val _rewardedState = MutableStateFlow<AdLoadState>(AdLoadState.Idle)
    val rewardedState: StateFlow<AdLoadState> = _rewardedState.asStateFlow()

    fun resolveBannerUnitId(configuredId: String): String =
        if (BuildConfig.DEBUG || configuredId.isBlank()) TEST_BANNER_ID else configuredId

    fun resolveRewardedUnitId(configuredId: String): String =
        if (BuildConfig.DEBUG || configuredId.isBlank()) TEST_REWARDED_ID else configuredId

    fun resolveInterstitialUnitId(configuredId: String): String =
        if (BuildConfig.DEBUG || configuredId.isBlank()) TEST_INTERSTITIAL_ID else configuredId

    fun loadRewardedAd(configuredUnitId: String, forceReload: Boolean = false) {
        if (!forceReload && (_rewardedState.value is AdLoadState.Loading || rewardedAd != null)) return
        if (forceReload) rewardedAd = null
        val unitId = resolveRewardedUnitId(configuredUnitId)
        _rewardedState.value = AdLoadState.Loading

        RewardedAd.load(
            context,
            unitId,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                    _rewardedState.value = AdLoadState.Ready
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewardedAd = null
                    Log.w(TAG, "Rewarded ad failed to load: ${error.message}")
                    _rewardedState.value = AdLoadState.Failed(error.message)
                }
            }
        )
    }

    fun showRewardedAd(
        activity: Activity,
        userId: String,
        configuredUnitId: String,
        onEarnedReward: (resolvedUnitId: String, claimId: String) -> Unit,
        onDismissedWithoutReward: () -> Unit,
        onFailedToShow: (String) -> Unit
    ) {
        val ad = rewardedAd
        if (ad == null) {
            onFailedToShow("Rewarded ad is still loading or unavailable. Please tap Reload Ad.")
            loadRewardedAd(configuredUnitId)
            return
        }

        val resolvedUnitId = resolveRewardedUnitId(configuredUnitId)
        val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val claimId = "ad_${userId}_${dateKey}_${UUID.randomUUID().toString().replace("-", "").take(12)}"

        // Attach AdMob Server-Side Verification metadata for tamper-resistant verification
        val ssvOptions = ServerSideVerificationOptions.Builder()
            .setUserId(userId)
            .setCustomData(claimId)
            .build()
        ad.setServerSideVerificationOptions(ssvOptions)

        val earnedGuard = AtomicBoolean(false)
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                rewardedAd = null
                _rewardedState.value = AdLoadState.Idle
                loadRewardedAd(configuredUnitId)
                if (!earnedGuard.get()) {
                    onDismissedWithoutReward()
                }
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                rewardedAd = null
                _rewardedState.value = AdLoadState.Failed(error.message)
                loadRewardedAd(configuredUnitId)
                onFailedToShow(error.message)
            }
        }

        ad.show(activity) { _ ->
            if (earnedGuard.compareAndSet(false, true)) {
                onEarnedReward(resolvedUnitId, claimId)
            }
        }
    }

    fun loadInterstitialAd(configuredUnitId: String) {
        if (interstitialAd != null) return
        val unitId = resolveInterstitialUnitId(configuredUnitId)
        InterstitialAd.load(
            context,
            unitId,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    interstitialAd = ad
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    interstitialAd = null
                    Log.d(TAG, "Interstitial load skipped: ${error.message}")
                }
            }
        )
    }

    fun showInterstitialIfReady(activity: Activity, configuredUnitId: String) {
        val ad = interstitialAd ?: run {
            loadInterstitialAd(configuredUnitId)
            return
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                interstitialAd = null
                loadInterstitialAd(configuredUnitId)
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                interstitialAd = null
            }
        }
        ad.show(activity)
    }

    companion object {
        private const val TAG = "AdMobManager"
        // Google official sample AdMob test Ad Unit IDs (used only in debug / unconfigured mode)
        const val TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111"
        const val TEST_REWARDED_ID = "ca-app-pub-3940256099942544/5224354917"
        const val TEST_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/1033173712"
    }
}
