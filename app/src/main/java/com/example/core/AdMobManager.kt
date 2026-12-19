package com.example.core

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.data.model.AdAnalyticsEventType
import com.example.data.model.AdFormatType
import com.example.data.model.AdMobAppIdValidator
import com.example.data.model.AdNetworkType
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.gms.ads.rewarded.ServerSideVerificationOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

fun Context.isNetworkAvailable(): Boolean {
    return try {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Exception) {
        true
    }
}

sealed interface AdLoadState {
    data object Idle : AdLoadState
    data object Loading : AdLoadState
    data object Ready : AdLoadState
    data class Failed(val reason: String) : AdLoadState
}

/**
 * Policy-compliant Google AdMob Rewarded & Interstitial Ad Manager.
 * Runs all AdMob SDK calls on the main thread, auto-loads & waits up to 12 seconds
 * when showing a Rewarded Ad that isn't cached yet, and recovers from stale loads.
 */
class AdMobManager(
    private val context: Context,
    private val onAnalytics: (
        network: AdNetworkType,
        format: AdFormatType,
        placement: String,
        eventType: AdAnalyticsEventType,
        unitId: String,
        errorCode: String,
        errorMessage: String
    ) -> Unit = { _, _, _, _, _, _, _ -> }
) {

    private data class PendingRewardedShow(
        val activityRef: WeakReference<Activity>,
        val userId: String,
        val configuredUnitId: String,
        val resolvedUnitId: String,
        val placementTag: String,
        val useTestIds: Boolean,
        val customClaimData: String? = null,
        val onEarnedReward: (resolvedUnitId: String, claimId: String) -> Unit,
        val onDismissedWithoutReward: () -> Unit,
        val onFailedToShow: (String) -> Unit
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var rewardedAd: RewardedAd? = null
    private var loadedRewardedUnitId: String = ""
    private var loadedRewardedIsTestMode: Boolean? = null
    private var rewardedLoadStartedAtMs: Long = 0L
    private var rewardedLoadGeneration: Long = 0L
    private var pendingShow: PendingRewardedShow? = null
    private var pendingShowTimeout: Runnable? = null

    private var interstitialAd: InterstitialAd? = null
    private var loadedInterstitialUnitId: String = ""
    private var loadedInterstitialIsTestMode: Boolean? = null
    private var interstitialLoading: Boolean = false
    private var interstitialLoadGeneration: Long = 0L

    private val _rewardedState = MutableStateFlow<AdLoadState>(AdLoadState.Idle)
    val rewardedState: StateFlow<AdLoadState> = _rewardedState.asStateFlow()

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    fun resolveBannerUnitId(configuredId: String, useTestIds: Boolean = false): String {
        val trimmed = configuredId.trim()
        return if (useTestIds) TEST_BANNER_ID else trimmed
    }

    fun resolveRewardedUnitId(configuredId: String, useTestIds: Boolean = false): String {
        val trimmed = configuredId.trim()
        return if (useTestIds) TEST_REWARDED_ID else trimmed
    }

    fun resolveInterstitialUnitId(configuredId: String, useTestIds: Boolean = false): String {
        val trimmed = configuredId.trim()
        return if (useTestIds) TEST_INTERSTITIAL_ID else trimmed
    }

    fun resolveNativeUnitId(configuredId: String, useTestIds: Boolean = false): String {
        val trimmed = configuredId.trim()
        return if (useTestIds) TEST_NATIVE_ID else trimmed
    }

    fun hasRewardedReady(configuredUnitId: String, useTestIds: Boolean): Boolean {
        val unitId = resolveRewardedUnitId(configuredUnitId, useTestIds)
        return unitId.isNotBlank() &&
            loadedRewardedUnitId == unitId &&
            loadedRewardedIsTestMode == useTestIds &&
            rewardedAd != null
    }

    fun hasInterstitialReady(configuredUnitId: String, useTestIds: Boolean): Boolean {
        val unitId = resolveInterstitialUnitId(configuredUnitId, useTestIds)
        return unitId.isNotBlank() &&
            loadedInterstitialUnitId == unitId &&
            loadedInterstitialIsTestMode == useTestIds &&
            interstitialAd != null
    }

    fun clearCachedAds() {
        runOnMain {
            cancelPendingRewardedShow()
            rewardedLoadGeneration++
            rewardedAd = null
            loadedRewardedUnitId = ""
            loadedRewardedIsTestMode = null
            interstitialLoadGeneration++
            interstitialLoading = false
            interstitialAd = null
            loadedInterstitialUnitId = ""
            loadedInterstitialIsTestMode = null
            _rewardedState.value = AdLoadState.Idle
        }
    }

    fun cancelPendingRewardedShow() {
        runOnMain {
            pendingShowTimeout?.let { mainHandler.removeCallbacks(it) }
            pendingShowTimeout = null
            pendingShow = null
        }
    }

    fun loadRewardedAd(
        configuredUnitId: String,
        forceReload: Boolean = false,
        useTestIds: Boolean = false,
        placementTag: String = "watch_ad"
    ) {
        runOnMain {
            val unitId = resolveRewardedUnitId(configuredUnitId, useTestIds)
            if (unitId.isBlank()) {
                rewardedLoadGeneration++
                rewardedAd = null
                loadedRewardedUnitId = ""
                loadedRewardedIsTestMode = null
                val msg = "AdMob Real Rewarded Unit ID is not configured in Admin Panel."
                _rewardedState.value = AdLoadState.Failed(msg)
                failPendingShowIfMatching(unitId, msg)
                return@runOnMain
            }
            if (!context.isNetworkAvailable()) {
                val msg = "No internet connection available for ads."
                _rewardedState.value = AdLoadState.Failed(msg)
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, unitId, "NO_NET", msg)
                failPendingShowIfMatching(unitId, msg)
                return@runOnMain
            }
            val modeChanged = loadedRewardedIsTestMode != null && loadedRewardedIsTestMode != useTestIds
            val unitChanged = loadedRewardedUnitId != unitId || modeChanged
            val loadStale = _rewardedState.value is AdLoadState.Loading &&
                (System.currentTimeMillis() - rewardedLoadStartedAtMs) > STALE_LOAD_MS

            if (!forceReload && !unitChanged && !loadStale &&
                (_rewardedState.value is AdLoadState.Loading || rewardedAd != null)
            ) {
                return@runOnMain
            }
            if (forceReload || unitChanged || loadStale) {
                rewardedAd = null
            }
            loadedRewardedUnitId = unitId
            loadedRewardedIsTestMode = useTestIds
            rewardedLoadStartedAtMs = System.currentTimeMillis()
            val gen = ++rewardedLoadGeneration
            _rewardedState.value = AdLoadState.Loading
            onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.REQUEST, unitId, "", "")

            try {
                RewardedAd.load(
                    context.applicationContext,
                    unitId,
                    AdRequest.Builder().build(),
                    object : RewardedAdLoadCallback() {
                        override fun onAdLoaded(ad: RewardedAd) {
                            runOnMain {
                                if (gen != rewardedLoadGeneration ||
                                    loadedRewardedUnitId != unitId ||
                                    loadedRewardedIsTestMode != useTestIds
                                ) return@runOnMain
                                rewardedAd = ad
                                _rewardedState.value = AdLoadState.Ready
                                onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.LOAD, unitId, "", "")
                                Log.d(TAG, "Rewarded ad loaded ($unitId, testMode=$useTestIds)")
                                consumePendingShowIfMatching(unitId, useTestIds, ad)
                            }
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            runOnMain {
                                if (gen != rewardedLoadGeneration ||
                                    loadedRewardedUnitId != unitId ||
                                    loadedRewardedIsTestMode != useTestIds
                                ) return@runOnMain
                                rewardedAd = null
                                val detail = error.message.ifBlank { "Error code ${error.code}" }
                                Log.w(TAG, "Rewarded ad failed ($unitId, testMode=$useTestIds, code=${error.code}): $detail")
                                _rewardedState.value = AdLoadState.Failed(detail)
                                onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, unitId, error.code.toString(), detail)
                                failPendingShowIfMatching(unitId, "Rewarded ad failed to load: $detail")
                            }
                        }
                    }
                )
            } catch (e: Exception) {
                rewardedAd = null
                val msg = e.localizedMessage ?: "AdMob rewarded load error"
                Log.w(TAG, "Rewarded ad load exception ($unitId): $msg")
                _rewardedState.value = AdLoadState.Failed(msg)
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, unitId, "EXC", msg)
                failPendingShowIfMatching(unitId, msg)
            }
        }
    }

    private fun consumePendingShowIfMatching(unitId: String, useTestIds: Boolean, ad: RewardedAd) {
        val pending = pendingShow ?: return
        if (pending.resolvedUnitId != unitId || pending.useTestIds != useTestIds) return
        pendingShowTimeout?.let { mainHandler.removeCallbacks(it) }
        pendingShowTimeout = null
        pendingShow = null
        val act = pending.activityRef.get()
        if (act == null || act.isFinishing || act.isDestroyed) {
            pending.onFailedToShow("Screen closed before ad could open. Please try again.")
            return
        }
        presentLoadedRewardedAd(
            activity = act,
            ad = ad,
            userId = pending.userId,
            configuredUnitId = pending.configuredUnitId,
            resolvedUnitId = pending.resolvedUnitId,
            placementTag = pending.placementTag,
            useTestIds = pending.useTestIds,
            customClaimData = pending.customClaimData,
            onEarnedReward = pending.onEarnedReward,
            onDismissedWithoutReward = pending.onDismissedWithoutReward,
            onFailedToShow = pending.onFailedToShow
        )
    }

    private fun failPendingShowIfMatching(unitId: String, message: String) {
        val pending = pendingShow ?: return
        if (pending.resolvedUnitId != unitId) return
        pendingShowTimeout?.let { mainHandler.removeCallbacks(it) }
        pendingShowTimeout = null
        pendingShow = null
        pending.onFailedToShow(message)
    }

    fun showRewardedAd(
        activity: Activity,
        userId: String,
        configuredUnitId: String,
        useTestIds: Boolean = false,
        placementTag: String = "watch_ad",
        customClaimData: String? = null,
        onEarnedReward: (resolvedUnitId: String, claimId: String) -> Unit,
        onDismissedWithoutReward: () -> Unit,
        onFailedToShow: (String) -> Unit
    ) {
        runOnMain {
            val resolvedUnitId = resolveRewardedUnitId(configuredUnitId, useTestIds)
            if (resolvedUnitId.isBlank()) {
                val msg = "AdMob Real Rewarded Unit ID is not configured in Admin Panel."
                _rewardedState.value = AdLoadState.Failed(msg)
                onFailedToShow(msg)
                return@runOnMain
            }
            val cachedAd = if (loadedRewardedUnitId == resolvedUnitId && loadedRewardedIsTestMode == useTestIds) {
                rewardedAd
            } else null
            if (cachedAd != null) {
                cancelPendingRewardedShow()
                presentLoadedRewardedAd(
                    activity = activity,
                    ad = cachedAd,
                    userId = userId,
                    configuredUnitId = configuredUnitId,
                    resolvedUnitId = resolvedUnitId,
                    placementTag = placementTag,
                    useTestIds = useTestIds,
                    customClaimData = customClaimData,
                    onEarnedReward = onEarnedReward,
                    onDismissedWithoutReward = onDismissedWithoutReward,
                    onFailedToShow = onFailedToShow
                )
                return@runOnMain
            }

            if (!context.isNetworkAvailable()) {
                val msg = "No internet connection available for ads."
                _rewardedState.value = AdLoadState.Failed(msg)
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, resolvedUnitId, "NO_NET", msg)
                onFailedToShow(msg)
                return@runOnMain
            }

            // Auto-load and wait up to SHOW_WAIT_TIMEOUT_MS instead of failing immediately
            pendingShowTimeout?.let { mainHandler.removeCallbacks(it) }
            pendingShow = PendingRewardedShow(
                activityRef = WeakReference(activity),
                userId = userId,
                configuredUnitId = configuredUnitId,
                resolvedUnitId = resolvedUnitId,
                placementTag = placementTag,
                useTestIds = useTestIds,
                customClaimData = customClaimData,
                onEarnedReward = onEarnedReward,
                onDismissedWithoutReward = onDismissedWithoutReward,
                onFailedToShow = onFailedToShow
            )
            val timeoutRunnable = Runnable {
                val pending = pendingShow ?: return@Runnable
                if (pending.resolvedUnitId == resolvedUnitId && pending.useTestIds == useTestIds) {
                    pendingShow = null
                    pendingShowTimeout = null
                    _rewardedState.value = AdLoadState.Failed("Ad request timed out. Please retry.")
                    onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, resolvedUnitId, "TIMEOUT", "Rewarded timeout")
                    pending.onFailedToShow("Rewarded ad took too long to load. Please check connection and retry.")
                }
            }
            pendingShowTimeout = timeoutRunnable
            mainHandler.postDelayed(timeoutRunnable, SHOW_WAIT_TIMEOUT_MS)

            val needsForceReload = loadedRewardedUnitId != resolvedUnitId ||
                loadedRewardedIsTestMode != useTestIds ||
                _rewardedState.value !is AdLoadState.Loading ||
                (System.currentTimeMillis() - rewardedLoadStartedAtMs) > STALE_LOAD_MS
            loadRewardedAd(configuredUnitId, forceReload = needsForceReload, useTestIds = useTestIds, placementTag = placementTag)
        }
    }

    private fun presentLoadedRewardedAd(
        activity: Activity,
        ad: RewardedAd,
        userId: String,
        configuredUnitId: String,
        resolvedUnitId: String,
        placementTag: String = "watch_ad",
        useTestIds: Boolean,
        customClaimData: String? = null,
        onEarnedReward: (resolvedUnitId: String, claimId: String) -> Unit,
        onDismissedWithoutReward: () -> Unit,
        onFailedToShow: (String) -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) {
            onFailedToShow("Unable to open ad because screen is closing.")
            return
        }
        rewardedAd = null
        val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val claimId = customClaimData?.trim()?.takeIf { it.isNotEmpty() }
            ?: "ad_${userId}_${dateKey}_${UUID.randomUUID().toString().replace("-", "").take(12)}"

        val ssvOptions = ServerSideVerificationOptions.Builder()
            .setUserId(userId)
            .setCustomData(claimId)
            .build()
        ad.setServerSideVerificationOptions(ssvOptions)

        val earnedGuard = AtomicBoolean(false)
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.IMPRESSION, resolvedUnitId, "", "")
            }

            override fun onAdDismissedFullScreenContent() {
                runOnMain {
                    rewardedAd = null
                    _rewardedState.value = AdLoadState.Idle
                    loadRewardedAd(configuredUnitId, forceReload = true, useTestIds = useTestIds, placementTag = placementTag)
                    if (!earnedGuard.get()) {
                        onDismissedWithoutReward()
                    }
                }
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                runOnMain {
                    rewardedAd = null
                    val detail = error.message.ifBlank { "Error code ${error.code}" }
                    Log.w(TAG, "Rewarded ad failed to show ($resolvedUnitId): $detail")
                    _rewardedState.value = AdLoadState.Failed(detail)
                    onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, resolvedUnitId, error.code.toString(), detail)
                    loadRewardedAd(configuredUnitId, forceReload = true, useTestIds = useTestIds, placementTag = placementTag)
                    onFailedToShow(detail)
                }
            }
        }

        try {
            ad.show(activity) { _ ->
                runOnMain {
                    if (earnedGuard.compareAndSet(false, true)) {
                        onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.COMPLETE, resolvedUnitId, "", "")
                        onEarnedReward(resolvedUnitId, claimId)
                    }
                }
            }
        } catch (e: Exception) {
            rewardedAd = null
            val msg = e.localizedMessage ?: "Failed to open Rewarded Ad."
            _rewardedState.value = AdLoadState.Failed(msg)
            onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, resolvedUnitId, "SHOW_EXC", msg)
            loadRewardedAd(configuredUnitId, forceReload = true, useTestIds = useTestIds, placementTag = placementTag)
            onFailedToShow(msg)
        }
    }

    fun loadInterstitialAd(
        configuredUnitId: String,
        useTestIds: Boolean = false,
        placementTag: String = "interstitial"
    ) {
        runOnMain {
            val unitId = resolveInterstitialUnitId(configuredUnitId, useTestIds)
            if (unitId.isBlank()) {
                interstitialAd = null
                loadedInterstitialUnitId = ""
                loadedInterstitialIsTestMode = null
                Log.w(TAG, "AdMob Real Interstitial Unit ID is not configured in Admin Panel.")
                return@runOnMain
            }
            if (!context.isNetworkAvailable()) {
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, "NO_NET", "Offline")
                return@runOnMain
            }
            val modeChanged = loadedInterstitialIsTestMode != null && loadedInterstitialIsTestMode != useTestIds
            val sameUnit = !modeChanged && loadedInterstitialUnitId == unitId
            if (sameUnit && (interstitialAd != null || interstitialLoading)) return@runOnMain
            if (!sameUnit) {
                interstitialAd = null
            }
            loadedInterstitialUnitId = unitId
            loadedInterstitialIsTestMode = useTestIds
            interstitialLoading = true
            val gen = ++interstitialLoadGeneration
            onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.REQUEST, unitId, "", "")
            try {
                InterstitialAd.load(
                    context.applicationContext,
                    unitId,
                    AdRequest.Builder().build(),
                    object : InterstitialAdLoadCallback() {
                        override fun onAdLoaded(ad: InterstitialAd) {
                            runOnMain {
                                if (gen != interstitialLoadGeneration ||
                                    loadedInterstitialUnitId != unitId ||
                                    loadedInterstitialIsTestMode != useTestIds
                                ) return@runOnMain
                                interstitialLoading = false
                                interstitialAd = ad
                                onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.LOAD, unitId, "", "")
                            }
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            runOnMain {
                                if (gen != interstitialLoadGeneration ||
                                    loadedInterstitialUnitId != unitId ||
                                    loadedInterstitialIsTestMode != useTestIds
                                ) return@runOnMain
                                interstitialLoading = false
                                interstitialAd = null
                                onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, error.code.toString(), error.message)
                                Log.d(TAG, "Interstitial load skipped: ${error.message}")
                            }
                        }
                    }
                )
            } catch (e: Exception) {
                interstitialLoading = false
                interstitialAd = null
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, "EXC", e.message.orEmpty())
                Log.d(TAG, "Interstitial load exception: ${e.message}")
            }
        }
    }

    /**
     * Requests a fresh AdMob interstitial (or uses the ready cached one), waits up to [timeoutMs],
     * shows it if available, and guarantees [onDone] is invoked exactly once whether the ad
     * was dismissed, failed, unavailable, or timed out.
     */
    fun requestAndShowInterstitial(
        activity: Activity,
        configuredUnitId: String,
        useTestIds: Boolean = false,
        placementTag: String = "interstitial",
        timeoutMs: Long = 4_500L,
        onDone: (shown: Boolean) -> Unit
    ) {
        val doneGuard = AtomicBoolean(false)
        val finish: (Boolean) -> Unit = { shown ->
            if (doneGuard.compareAndSet(false, true)) {
                runOnMain { onDone(shown) }
            }
        }
        runOnMain {
            if (activity.isFinishing || activity.isDestroyed) {
                finish(false)
                return@runOnMain
            }
            val unitId = resolveInterstitialUnitId(configuredUnitId, useTestIds)
            if (unitId.isBlank() || !context.isNetworkAvailable()) {
                finish(false)
                return@runOnMain
            }
            if (hasInterstitialReady(configuredUnitId, useTestIds)) {
                showInterstitialIfReady(
                    activity = activity,
                    configuredUnitId = configuredUnitId,
                    useTestIds = useTestIds,
                    placementTag = placementTag,
                    onClosed = { finish(true) }
                )
                return@runOnMain
            }
            val actRef = WeakReference(activity)
            val timeoutRunnable = Runnable {
                finish(false)
            }
            mainHandler.postDelayed(timeoutRunnable, timeoutMs)
            onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.REQUEST, unitId, "", "")
            try {
                InterstitialAd.load(
                    context.applicationContext,
                    unitId,
                    AdRequest.Builder().build(),
                    object : InterstitialAdLoadCallback() {
                        override fun onAdLoaded(ad: InterstitialAd) {
                            runOnMain {
                                mainHandler.removeCallbacks(timeoutRunnable)
                                val act = actRef.get()
                                if (doneGuard.get() || act == null || act.isFinishing || act.isDestroyed) {
                                    // Keep cached for the next opportunity if caller already timed out
                                    if (interstitialAd == null) {
                                        interstitialAd = ad
                                        loadedInterstitialUnitId = unitId
                                        loadedInterstitialIsTestMode = useTestIds
                                    }
                                    finish(false)
                                    return@runOnMain
                                }
                                onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.LOAD, unitId, "", "")
                                ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                                    override fun onAdShowedFullScreenContent() {
                                        onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.IMPRESSION, unitId, "", "")
                                    }

                                    override fun onAdDismissedFullScreenContent() {
                                        runOnMain {
                                            loadInterstitialAd(configuredUnitId, useTestIds, placementTag)
                                            finish(true)
                                        }
                                    }

                                    override fun onAdFailedToShowFullScreenContent(error: AdError) {
                                        runOnMain {
                                            onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, error.code.toString(), error.message)
                                            loadInterstitialAd(configuredUnitId, useTestIds, placementTag)
                                            finish(false)
                                        }
                                    }
                                }
                                try {
                                    ad.show(act)
                                } catch (e: Exception) {
                                    onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, "SHOW_EXC", e.message.orEmpty())
                                    finish(false)
                                }
                            }
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            runOnMain {
                                mainHandler.removeCallbacks(timeoutRunnable)
                                onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, error.code.toString(), error.message)
                                finish(false)
                            }
                        }
                    }
                )
            } catch (e: Exception) {
                mainHandler.removeCallbacks(timeoutRunnable)
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, "EXC", e.message.orEmpty())
                finish(false)
            }
        }
    }

    /**
     * Loads a real Google AdMob NativeAd using AdLoader. Caller owns destroying the returned NativeAd.
     */
    fun loadNativeAd(
        configuredUnitId: String,
        useTestIds: Boolean = false,
        placementTag: String = "native",
        onLoaded: (NativeAd) -> Unit,
        onFailed: (String) -> Unit
    ) {
        runOnMain {
            val unitId = resolveNativeUnitId(configuredUnitId, useTestIds)
            if (unitId.isBlank()) {
                onFailed("AdMob Native Unit ID is not configured.")
                return@runOnMain
            }
            if (!context.isNetworkAvailable()) {
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.NATIVE, placementTag, AdAnalyticsEventType.FAILURE, unitId, "NO_NET", "Offline")
                onFailed("Offline")
                return@runOnMain
            }
            onAnalytics(AdNetworkType.ADMOB, AdFormatType.NATIVE, placementTag, AdAnalyticsEventType.REQUEST, unitId, "", "")
            try {
                val loader = AdLoader.Builder(context.applicationContext, unitId)
                    .forNativeAd { nativeAd ->
                        runOnMain {
                            onAnalytics(AdNetworkType.ADMOB, AdFormatType.NATIVE, placementTag, AdAnalyticsEventType.LOAD, unitId, "", "")
                            onLoaded(nativeAd)
                        }
                    }
                    .withAdListener(object : AdListener() {
                        override fun onAdImpression() {
                            onAnalytics(AdNetworkType.ADMOB, AdFormatType.NATIVE, placementTag, AdAnalyticsEventType.IMPRESSION, unitId, "", "")
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            runOnMain {
                                val msg = error.message.ifBlank { "Error ${error.code}" }
                                onAnalytics(AdNetworkType.ADMOB, AdFormatType.NATIVE, placementTag, AdAnalyticsEventType.FAILURE, unitId, error.code.toString(), msg)
                                onFailed(msg)
                            }
                        }
                    })
                    .withNativeAdOptions(
                        NativeAdOptions.Builder()
                            .setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT)
                            .build()
                    )
                    .build()
                loader.loadAd(AdRequest.Builder().build())
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "AdMob native load error"
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.NATIVE, placementTag, AdAnalyticsEventType.FAILURE, unitId, "EXC", msg)
                onFailed(msg)
            }
        }
    }

    fun showInterstitialIfReady(
        activity: Activity,
        configuredUnitId: String,
        useTestIds: Boolean = false,
        placementTag: String = "interstitial",
        onClosed: () -> Unit = {}
    ) {
        val closedGuard = AtomicBoolean(false)
        val notifyClosed: () -> Unit = {
            if (closedGuard.compareAndSet(false, true)) {
                runOnMain { onClosed() }
            }
        }
        runOnMain {
            if (activity.isFinishing || activity.isDestroyed) {
                notifyClosed()
                return@runOnMain
            }
            val unitId = resolveInterstitialUnitId(configuredUnitId, useTestIds)
            if (unitId.isBlank()) {
                interstitialAd = null
                notifyClosed()
                return@runOnMain
            }
            val ad = (if (loadedInterstitialUnitId == unitId && loadedInterstitialIsTestMode == useTestIds) {
                interstitialAd
            } else null) ?: run {
                loadInterstitialAd(configuredUnitId, useTestIds, placementTag)
                notifyClosed()
                return@runOnMain
            }
            interstitialAd = null
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdShowedFullScreenContent() {
                    onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.IMPRESSION, unitId, "", "")
                }

                override fun onAdDismissedFullScreenContent() {
                    runOnMain {
                        interstitialAd = null
                        loadInterstitialAd(configuredUnitId, useTestIds, placementTag)
                        notifyClosed()
                    }
                }

                override fun onAdFailedToShowFullScreenContent(error: AdError) {
                    runOnMain {
                        interstitialAd = null
                        onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, error.code.toString(), error.message)
                        loadInterstitialAd(configuredUnitId, useTestIds, placementTag)
                        notifyClosed()
                    }
                }
            }
            try {
                ad.show(activity)
            } catch (e: Exception) {
                interstitialAd = null
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, "SHOW_EXC", e.message.orEmpty())
                notifyClosed()
            }
        }
    }

    companion object {
        private const val TAG = "AdMobManager"
        private const val SHOW_WAIT_TIMEOUT_MS = 12_000L
        private const val STALE_LOAD_MS = 15_000L
        const val TEST_BANNER_ID = "ca-app-pub-3940256099942544/6300978111"
        const val TEST_REWARDED_ID = "ca-app-pub-3940256099942544/5224354917"
        const val TEST_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/1033173712"
        const val TEST_NATIVE_ID = "ca-app-pub-3940256099942544/2247696110"
    }
}

object AdMobConfigHelper {
    private const val META_APPLICATION_ID = "com.google.android.gms.ads.APPLICATION_ID"

    fun readManifestAppId(context: Context): String {
        return try {
            val appInfo = context.packageManager.getApplicationInfo(
                context.packageName,
                PackageManager.GET_META_DATA
            )
            appInfo.metaData?.getString(META_APPLICATION_ID)?.trim().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    fun hasValidManifestAppId(context: Context): Boolean =
        AdMobAppIdValidator.isValid(readManifestAppId(context))

    fun isTestManifestAppId(context: Context): Boolean =
        AdMobAppIdValidator.isTestAppId(readManifestAppId(context))
}
