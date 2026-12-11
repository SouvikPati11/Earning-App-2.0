package com.example.core

import android.app.Activity
import android.content.Context
import android.util.Log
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
 * Uses Admin-configured unit IDs whenever provided and test mode is off;
 * falls back to Google's official sample test IDs when test mode is enabled or IDs are blank.
 */
class AdMobManager(private val context: Context) {

    private var rewardedAd: RewardedAd? = null
    private var loadedRewardedUnitId: String = ""
    private var interstitialAd: InterstitialAd? = null
    private var loadedInterstitialUnitId: String = ""

    private val _rewardedState = MutableStateFlow<AdLoadState>(AdLoadState.Idle)
    val rewardedState: StateFlow<AdLoadState> = _rewardedState.asStateFlow()

    fun resolveBannerUnitId(configuredId: String, useTestIds: Boolean = false): String {
        val trimmed = configuredId.trim()
        return if (useTestIds || trimmed.isBlank()) TEST_BANNER_ID else trimmed
    }

    fun resolveRewardedUnitId(configuredId: String, useTestIds: Boolean = false): String {
        val trimmed = configuredId.trim()
        return if (useTestIds || trimmed.isBlank()) TEST_REWARDED_ID else trimmed
    }

    fun resolveInterstitialUnitId(configuredId: String, useTestIds: Boolean = false): String {
        val trimmed = configuredId.trim()
        return if (useTestIds || trimmed.isBlank()) TEST_INTERSTITIAL_ID else trimmed
    }

    fun loadRewardedAd(
        configuredUnitId: String,
        forceReload: Boolean = false,
        useTestIds: Boolean = false
    ) {
        val unitId = resolveRewardedUnitId(configuredUnitId, useTestIds)
        val unitChanged = loadedRewardedUnitId != unitId
        if (!forceReload && !unitChanged && (_rewardedState.value is AdLoadState.Loading || rewardedAd != null)) {
            return
        }
        if (forceReload || unitChanged) {
            rewardedAd = null
        }
        loadedRewardedUnitId = unitId
        _rewardedState.value = AdLoadState.Loading

        RewardedAd.load(
            context,
            unitId,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    if (loadedRewardedUnitId != unitId) return
                    rewardedAd = ad
                    _rewardedState.value = AdLoadState.Ready
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    if (loadedRewardedUnitId != unitId) return
                    rewardedAd = null
                    Log.w(TAG, "Rewarded ad failed to load ($unitId): ${error.message}")
                    _rewardedState.value = AdLoadState.Failed(error.message)
                }
            }
        )
    }

    fun showRewardedAd(
        activity: Activity,
        userId: String,
        configuredUnitId: String,
        useTestIds: Boolean = false,
        onEarnedReward: (resolvedUnitId: String, claimId: String) -> Unit,
        onDismissedWithoutReward: () -> Unit,
        onFailedToShow: (String) -> Unit
    ) {
        val resolvedUnitId = resolveRewardedUnitId(configuredUnitId, useTestIds)
        val ad = if (loadedRewardedUnitId == resolvedUnitId) rewardedAd else null
        if (ad == null) {
            onFailedToShow("Rewarded ad is loading or unavailable. Please tap Retry.")
            loadRewardedAd(configuredUnitId, forceReload = true, useTestIds = useTestIds)
            return
        }

        val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val claimId = "ad_${userId}_${dateKey}_${UUID.randomUUID().toString().replace("-", "").take(12)}"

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
                loadRewardedAd(configuredUnitId, forceReload = true, useTestIds = useTestIds)
                if (!earnedGuard.get()) {
                    onDismissedWithoutReward()
                }
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                rewardedAd = null
                _rewardedState.value = AdLoadState.Failed(error.message)
                loadRewardedAd(configuredUnitId, forceReload = true, useTestIds = useTestIds)
                onFailedToShow(error.message)
            }
        }

        ad.show(activity) { _ ->
            if (earnedGuard.compareAndSet(false, true)) {
                onEarnedReward(resolvedUnitId, claimId)
            }
        }
    }

    fun loadInterstitialAd(configuredUnitId: String, useTestIds: Boolean = false) {
        val unitId = resolveInterstitialUnitId(configuredUnitId, useTestIds)
        if (interstitialAd != null && loadedInterstitialUnitId == unitId) return
        if (loadedInterstitialUnitId != unitId) {
            interstitialAd = null
        }
        loadedInterstitialUnitId = unitId
        InterstitialAd.load(
            context,
            unitId,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    if (loadedInterstitialUnitId != unitId) return
                    interstitialAd = ad
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    if (loadedInterstitialUnitId != unitId) return
                    interstitialAd = null
                    Log.d(TAG, "Interstitial load skipped: ${error.message}")
                }
            }
        )
    }

    fun showInterstitialIfReady(
        activity: Activity,
        configuredUnitId: String,
        useTestIds: Boolean = false
    ) {
        val unitId = resolveInterstitialUnitId(configuredUnitId, useTestIds)
        val ad = (if (loadedInterstitialUnitId == unitId) interstitialAd else null) ?: run {
            loadInterstitialAd(configuredUnitId, useTestIds)
            return
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                interstitialAd = null
                loadInterstitialAd(configuredUnitId, useTestIds)
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                interstitialAd = null
            }
        }
        ad.show(activity)
    }

    companion object {
        private const val TAG = "AdMobManager"
        const val TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111"
        const val TEST_REWARDED_ID = "ca-app-pub-3940256099942544/5224354917"
        const val TEST_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/1033173712"
    }
}
