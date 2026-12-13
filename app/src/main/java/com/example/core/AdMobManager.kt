package com.example.core

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.data.model.AdMobAppIdValidator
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
import java.lang.ref.WeakReference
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
 * Runs all AdMob SDK calls on the main thread, auto-loads & waits up to 12 seconds
 * when showing a Rewarded Ad that isn't cached yet, and recovers from stale loads.
 */
class AdMobManager(private val context: Context) {

    private data class PendingRewardedShow(
        val activityRef: WeakReference<Activity>,
        val userId: String,
        val configuredUnitId: String,
        val resolvedUnitId: String,
        val useTestIds: Boolean,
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

    fun clearCachedAds() {
        runOnMain {
            cancelPendingRewardedShow()
            rewardedLoadGeneration++
            rewardedAd = null
            loadedRewardedUnitId = ""
            loadedRewardedIsTestMode = null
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
        useTestIds: Boolean = false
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
            useTestIds = pending.useTestIds,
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
                    useTestIds = useTestIds,
                    onEarnedReward = onEarnedReward,
                    onDismissedWithoutReward = onDismissedWithoutReward,
                    onFailedToShow = onFailedToShow
                )
                return@runOnMain
            }

            // Auto-load and wait up to SHOW_WAIT_TIMEOUT_MS instead of failing immediately
            pendingShowTimeout?.let { mainHandler.removeCallbacks(it) }
            pendingShow = PendingRewardedShow(
                activityRef = WeakReference(activity),
                userId = userId,
                configuredUnitId = configuredUnitId,
                resolvedUnitId = resolvedUnitId,
                useTestIds = useTestIds,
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
                    pending.onFailedToShow("Rewarded ad took too long to load. Please check connection and retry.")
                }
            }
            pendingShowTimeout = timeoutRunnable
            mainHandler.postDelayed(timeoutRunnable, SHOW_WAIT_TIMEOUT_MS)

            val needsForceReload = loadedRewardedUnitId != resolvedUnitId ||
                loadedRewardedIsTestMode != useTestIds ||
                _rewardedState.value !is AdLoadState.Loading ||
                (System.currentTimeMillis() - rewardedLoadStartedAtMs) > STALE_LOAD_MS
            loadRewardedAd(configuredUnitId, forceReload = needsForceReload, useTestIds = useTestIds)
        }
    }

    private fun presentLoadedRewardedAd(
        activity: Activity,
        ad: RewardedAd,
        userId: String,
        configuredUnitId: String,
        resolvedUnitId: String,
        useTestIds: Boolean,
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
        val claimId = "ad_${userId}_${dateKey}_${UUID.randomUUID().toString().replace("-", "").take(12)}"

        val ssvOptions = ServerSideVerificationOptions.Builder()
            .setUserId(userId)
            .setCustomData(claimId)
            .build()
        ad.setServerSideVerificationOptions(ssvOptions)

        val earnedGuard = AtomicBoolean(false)
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                runOnMain {
                    rewardedAd = null
                    _rewardedState.value = AdLoadState.Idle
                    loadRewardedAd(configuredUnitId, forceReload = true, useTestIds = useTestIds)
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
                    loadRewardedAd(configuredUnitId, forceReload = true, useTestIds = useTestIds)
                    onFailedToShow(detail)
                }
            }
        }

        try {
            ad.show(activity) { _ ->
                runOnMain {
                    if (earnedGuard.compareAndSet(false, true)) {
                        onEarnedReward(resolvedUnitId, claimId)
                    }
                }
            }
        } catch (e: Exception) {
            rewardedAd = null
            _rewardedState.value = AdLoadState.Failed(e.localizedMessage ?: "Failed to show ad")
            loadRewardedAd(configuredUnitId, forceReload = true, useTestIds = useTestIds)
            onFailedToShow(e.localizedMessage ?: "Failed to open Rewarded Ad.")
        }
    }

    fun loadInterstitialAd(configuredUnitId: String, useTestIds: Boolean = false) {
        runOnMain {
            val unitId = resolveInterstitialUnitId(configuredUnitId, useTestIds)
            if (unitId.isBlank()) {
                interstitialAd = null
                loadedInterstitialUnitId = ""
                loadedInterstitialIsTestMode = null
                Log.w(TAG, "AdMob Real Interstitial Unit ID is not configured in Admin Panel.")
                return@runOnMain
            }
            val modeChanged = loadedInterstitialIsTestMode != null && loadedInterstitialIsTestMode != useTestIds
            if (!modeChanged && interstitialAd != null && loadedInterstitialUnitId == unitId) return@runOnMain
            if (modeChanged || loadedInterstitialUnitId != unitId) {
                interstitialAd = null
            }
            loadedInterstitialUnitId = unitId
            loadedInterstitialIsTestMode = useTestIds
            try {
                InterstitialAd.load(
                    context.applicationContext,
                    unitId,
                    AdRequest.Builder().build(),
                    object : InterstitialAdLoadCallback() {
                        override fun onAdLoaded(ad: InterstitialAd) {
                            runOnMain {
                                if (loadedInterstitialUnitId != unitId || loadedInterstitialIsTestMode != useTestIds) return@runOnMain
                                interstitialAd = ad
                            }
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            runOnMain {
                                if (loadedInterstitialUnitId != unitId || loadedInterstitialIsTestMode != useTestIds) return@runOnMain
                                interstitialAd = null
                                Log.d(TAG, "Interstitial load skipped: ${error.message}")
                            }
                        }
                    }
                )
            } catch (e: Exception) {
                interstitialAd = null
                Log.d(TAG, "Interstitial load exception: ${e.message}")
            }
        }
    }

    fun showInterstitialIfReady(
        activity: Activity,
        configuredUnitId: String,
        useTestIds: Boolean = false,
        onClosed: () -> Unit = {}
    ) {
        val closedGuard = java.util.concurrent.atomic.AtomicBoolean(false)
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
                loadInterstitialAd(configuredUnitId, useTestIds)
                notifyClosed()
                return@runOnMain
            }
            interstitialAd = null
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    runOnMain {
                        interstitialAd = null
                        loadInterstitialAd(configuredUnitId, useTestIds)
                        notifyClosed()
                    }
                }

                override fun onAdFailedToShowFullScreenContent(error: AdError) {
                    runOnMain {
                        interstitialAd = null
                        loadInterstitialAd(configuredUnitId, useTestIds)
                        notifyClosed()
                    }
                }
            }
            try {
                ad.show(activity)
            } catch (_: Exception) {
                interstitialAd = null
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
