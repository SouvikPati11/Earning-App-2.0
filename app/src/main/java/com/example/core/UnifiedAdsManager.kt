package com.example.core

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.unity3d.ads.IUnityAdsInitializationListener
import com.unity3d.ads.IUnityAdsLoadListener
import com.unity3d.ads.IUnityAdsShowListener
import com.unity3d.ads.UnityAds
import com.unity3d.ads.UnityAdsShowOptions
import com.unity3d.services.banners.BannerErrorInfo
import com.unity3d.services.banners.BannerView
import com.unity3d.services.banners.UnityBannerSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

sealed interface AdShowPhase {
    data object Idle : AdShowPhase
    data object Loading : AdShowPhase
    data object Playing : AdShowPhase
    data object Completed : AdShowPhase
    data object Skipped : AdShowPhase
    data class Failed(val message: String) : AdShowPhase
}

/**
 * Unified Mediation Manager supporting Google AdMob and Unity Ads side-by-side
 * across Banner, Interstitial, and Rewarded placements controlled remotely by Admin.
 */
class UnifiedAdsManager(
    private val context: Context,
    val adMobManager: AdMobManager
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _unityRewardedReady = MutableStateFlow(false)
    private val _unityInterstitialReady = MutableStateFlow(false)
    private val _unityInitStarted = AtomicBoolean(false)
    private var lastUnityGameId: String = ""
    private var lastUnityTestMode: Boolean? = null
    private var initializedUnityGameId: String? = null
    private var initializedUnityTestMode: Boolean? = null
    private var lastUnityRewardedPlacement: String = ""
    private var lastUnityInterstitialPlacement: String = ""
    private var lastPreloadKey: String = ""
    private val pendingUnityCallbacks = mutableListOf<() -> Unit>()
    private var pendingUnityShow: PendingUnityRewardedShow? = null
    private var pendingUnityShowTimeout: Runnable? = null

    private data class PendingUnityRewardedShow(
        val activityRef: java.lang.ref.WeakReference<Activity>,
        val userId: String,
        val placement: String,
        val requestedTestMode: Boolean,
        val onEarnedReward: (network: AdNetworkType, resolvedUnitId: String, claimId: String) -> Unit,
        val onDismissedWithoutReward: () -> Unit,
        val onFailedToShow: (String) -> Unit
    )

    @Volatile
    private var activeRewardedNetwork: AdNetworkType = AdNetworkType.ADMOB

    private val _rewardedState = MutableStateFlow<AdLoadState>(AdLoadState.Idle)
    val rewardedState: StateFlow<AdLoadState> = _rewardedState.asStateFlow()

    private val _adShowPhase = MutableStateFlow<AdShowPhase>(AdShowPhase.Idle)
    val adShowPhase: StateFlow<AdShowPhase> = _adShowPhase.asStateFlow()

    init {
        scope.launch {
            adMobManager.rewardedState.collect { state ->
                if (activeRewardedNetwork == AdNetworkType.ADMOB) {
                    _rewardedState.value = state
                }
            }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    fun hasUnityModeConflict(gameId: String, requestedTestMode: Boolean): Boolean {
        val resolvedGameId = gameId.trim().ifBlank { DEFAULT_UNITY_GAME_ID }
        val lockedMode = initializedUnityTestMode ?: return false
        val lockedGameId = initializedUnityGameId
        if (!UnityAds.isInitialized && !_unityInitStarted.get()) return false
        return lockedMode != requestedTestMode || (lockedGameId != null && lockedGameId != resolvedGameId)
    }

    private fun unityModeConflictMessage(requestedTestMode: Boolean): String {
        val target = if (requestedTestMode) "Unity Test Ad" else "Unity Real Ad"
        return "Ad mode changed to $target. Please restart the app to safely apply this mode."
    }

    fun resetAdShowPhase() {
        _adShowPhase.value = AdShowPhase.Idle
    }

    fun cancelPendingRewardedShow() {
        adMobManager.cancelPendingRewardedShow()
        runOnMain {
            pendingUnityShowTimeout?.let { mainHandler.removeCallbacks(it) }
            pendingUnityShowTimeout = null
            pendingUnityShow = null
        }
    }

    private fun clearUnityPendingAndReady() {
        runOnMain {
            pendingUnityShowTimeout?.let { mainHandler.removeCallbacks(it) }
            pendingUnityShowTimeout = null
            pendingUnityShow = null
            _unityRewardedReady.value = false
            _unityInterstitialReady.value = false
        }
    }

    fun ensureUnityInitialized(
        gameId: String,
        testMode: Boolean,
        onInitialized: (() -> Unit)? = null,
        onConflict: ((String) -> Unit)? = null
    ) {
        val resolvedGameId = gameId.trim().ifBlank { DEFAULT_UNITY_GAME_ID }
        if (hasUnityModeConflict(resolvedGameId, testMode)) {
            val msg = unityModeConflictMessage(testMode)
            Log.w(TAG, msg)
            _unityRewardedReady.value = false
            _unityInterstitialReady.value = false
            runOnMain {
                if (activeRewardedNetwork == AdNetworkType.UNITY) {
                    _rewardedState.value = AdLoadState.Failed(msg)
                }
                onConflict?.invoke(msg)
            }
            return
        }
        val configChanged = lastUnityGameId != resolvedGameId ||
            (lastUnityTestMode != null && lastUnityTestMode != testMode)
        if (configChanged) {
            _unityRewardedReady.value = false
            _unityInterstitialReady.value = false
            _unityInitStarted.set(false)
        }
        if (UnityAds.isInitialized && !configChanged) {
            if (initializedUnityTestMode == null) {
                initializedUnityTestMode = lastUnityTestMode ?: testMode
                initializedUnityGameId = lastUnityGameId.ifBlank { resolvedGameId }
            }
            runOnMain { onInitialized?.invoke() }
            return
        }
        synchronized(pendingUnityCallbacks) {
            if (onInitialized != null) {
                pendingUnityCallbacks += onInitialized
            }
            if (_unityInitStarted.getAndSet(true) && lastUnityGameId == resolvedGameId && lastUnityTestMode == testMode) {
                return
            }
            lastUnityGameId = resolvedGameId
            lastUnityTestMode = testMode
            initializedUnityGameId = resolvedGameId
            initializedUnityTestMode = testMode
        }
        try {
            UnityAds.initialize(
                context.applicationContext,
                resolvedGameId,
                testMode,
                object : IUnityAdsInitializationListener {
                    override fun onInitializationComplete() {
                        Log.d(TAG, "Unity Ads initialized (gameId=$resolvedGameId, testMode=$testMode)")
                        runOnMain {
                            val callbacks = synchronized(pendingUnityCallbacks) {
                                pendingUnityCallbacks.toList().also { pendingUnityCallbacks.clear() }
                            }
                            callbacks.forEach { it.invoke() }
                        }
                    }

                    override fun onInitializationFailed(
                        error: UnityAds.UnityAdsInitializationError?,
                        message: String?
                    ) {
                        runOnMain {
                            _unityInitStarted.set(false)
                            initializedUnityTestMode = null
                            initializedUnityGameId = null
                            synchronized(pendingUnityCallbacks) { pendingUnityCallbacks.clear() }
                            val detail = message ?: error?.name ?: "Unity init failed"
                            if (activeRewardedNetwork == AdNetworkType.UNITY) {
                                _rewardedState.value = AdLoadState.Failed(detail)
                            }
                            failPendingUnityShow("Unity Ads init failed: $detail")
                            Log.w(TAG, "Unity Ads init failed: $error - $message")
                        }
                    }
                }
            )
        } catch (e: Exception) {
            _unityInitStarted.set(false)
            initializedUnityTestMode = null
            initializedUnityGameId = null
            synchronized(pendingUnityCallbacks) { pendingUnityCallbacks.clear() }
            failPendingUnityShow("Unity Ads init error: ${e.message}")
            Log.w(TAG, "Unity Ads init exception: ${e.message}")
        }
    }

    fun preloadConfiguredAds(settings: AdMobSettingsPayload) {
        if (!settings.adsEnabled) {
            cancelPendingRewardedShow()
            adMobManager.clearCachedAds()
            clearUnityPendingAndReady()
            _rewardedState.value = AdLoadState.Idle
            return
        }
        val mode = settings.effectiveAdMode()
        val network = mode.network
        val testMode = mode.testMode
        val preloadKey = listOf(
            mode.name,
            settings.unityGameId,
            settings.unityRewardedPlacement,
            settings.unityInterstitialPlacement,
            settings.rewardedUnitId,
            settings.interstitialUnitId
        ).joinToString("|")
        val configChanged = lastPreloadKey != preloadKey
        lastPreloadKey = preloadKey
        activeRewardedNetwork = network

        when (network) {
            AdNetworkType.UNITY -> {
                adMobManager.clearCachedAds()
                if (hasUnityModeConflict(settings.unityGameId, testMode)) {
                    clearUnityPendingAndReady()
                    _rewardedState.value = AdLoadState.Failed(unityModeConflictMessage(testMode))
                    return
                }
                ensureUnityInitialized(
                    gameId = settings.unityGameId,
                    testMode = testMode,
                    onInitialized = {
                        loadUnityRewarded(settings.unityRewardedPlacement, forceReload = configChanged)
                        loadUnityInterstitial(settings.unityInterstitialPlacement, forceReload = configChanged)
                    },
                    onConflict = { msg -> _rewardedState.value = AdLoadState.Failed(msg) }
                )
            }

            AdNetworkType.ADMOB -> {
                clearUnityPendingAndReady()
                adMobManager.loadRewardedAd(
                    configuredUnitId = settings.rewardedUnitId,
                    forceReload = configChanged,
                    useTestIds = testMode
                )
                _rewardedState.value = adMobManager.rewardedState.value
                adMobManager.loadInterstitialAd(
                    configuredUnitId = settings.interstitialUnitId,
                    useTestIds = testMode
                )
            }
        }
    }

    fun loadRewardedAd(settings: AdMobSettingsPayload, forceReload: Boolean = false) {
        val mode = settings.effectiveAdMode()
        val network = mode.network
        val testMode = mode.testMode
        activeRewardedNetwork = network
        when (network) {
            AdNetworkType.UNITY -> {
                adMobManager.clearCachedAds()
                if (hasUnityModeConflict(settings.unityGameId, testMode)) {
                    val msg = unityModeConflictMessage(testMode)
                    clearUnityPendingAndReady()
                    _rewardedState.value = AdLoadState.Failed(msg)
                    failPendingUnityShow(msg)
                    return
                }
                val placement = settings.unityRewardedPlacement.trim().ifBlank { DEFAULT_UNITY_REWARDED_PLACEMENT }
                val changed = lastUnityRewardedPlacement != placement || lastUnityTestMode != testMode
                if (!forceReload && !changed && _unityRewardedReady.value) {
                    _rewardedState.value = AdLoadState.Ready
                    return
                }
                _rewardedState.value = AdLoadState.Loading
                ensureUnityInitialized(
                    gameId = settings.unityGameId,
                    testMode = testMode,
                    onInitialized = {
                        loadUnityRewarded(placement, forceReload = forceReload || changed)
                    },
                    onConflict = { msg ->
                        _rewardedState.value = AdLoadState.Failed(msg)
                        failPendingUnityShow(msg)
                    }
                )
            }
            AdNetworkType.ADMOB -> {
                clearUnityPendingAndReady()
                adMobManager.loadRewardedAd(
                    configuredUnitId = settings.rewardedUnitId,
                    forceReload = forceReload,
                    useTestIds = testMode
                )
                _rewardedState.value = adMobManager.rewardedState.value
            }
        }
    }

    private fun consumePendingUnityShow(placement: String) {
        val pending = pendingUnityShow ?: return
        if (pending.placement != placement) return
        pendingUnityShowTimeout?.let { mainHandler.removeCallbacks(it) }
        pendingUnityShowTimeout = null
        pendingUnityShow = null
        val act = pending.activityRef.get()
        if (act == null || act.isFinishing || act.isDestroyed) {
            _adShowPhase.value = AdShowPhase.Failed("Screen closed before ad could open.")
            pending.onFailedToShow("Screen closed before ad could open.")
            return
        }
        if (initializedUnityTestMode != pending.requestedTestMode) {
            val msg = unityModeConflictMessage(pending.requestedTestMode)
            _adShowPhase.value = AdShowPhase.Failed(msg)
            pending.onFailedToShow(msg)
            return
        }
        presentUnityRewarded(
            activity = act,
            userId = pending.userId,
            placement = placement,
            onEarnedReward = pending.onEarnedReward,
            onDismissedWithoutReward = pending.onDismissedWithoutReward,
            onFailedToShow = pending.onFailedToShow
        )
    }

    private fun failPendingUnityShow(message: String) {
        val pending = pendingUnityShow ?: return
        pendingUnityShowTimeout?.let { mainHandler.removeCallbacks(it) }
        pendingUnityShowTimeout = null
        pendingUnityShow = null
        _adShowPhase.value = AdShowPhase.Failed(message)
        pending.onFailedToShow(message)
    }

    private fun loadUnityRewarded(placementId: String, forceReload: Boolean = false) {
        val placement = placementId.trim().ifBlank { DEFAULT_UNITY_REWARDED_PLACEMENT }
        val placementChanged = lastUnityRewardedPlacement != placement
        if (!forceReload && !placementChanged && _unityRewardedReady.value) {
            if (activeRewardedNetwork == AdNetworkType.UNITY) {
                _rewardedState.value = AdLoadState.Ready
            }
            consumePendingUnityShow(placement)
            return
        }
        lastUnityRewardedPlacement = placement
        _unityRewardedReady.value = false
        if (activeRewardedNetwork == AdNetworkType.UNITY) {
            _rewardedState.value = AdLoadState.Loading
        }
        UnityAds.load(
            placement,
            object : IUnityAdsLoadListener {
                override fun onUnityAdsAdLoaded(id: String?) {
                    runOnMain {
                        if (lastUnityRewardedPlacement != placement) return@runOnMain
                        _unityRewardedReady.value = true
                        if (activeRewardedNetwork == AdNetworkType.UNITY) {
                            _rewardedState.value = AdLoadState.Ready
                        }
                        consumePendingUnityShow(placement)
                    }
                }

                override fun onUnityAdsFailedToLoad(
                    id: String?,
                    error: UnityAds.UnityAdsLoadError?,
                    message: String?
                ) {
                    runOnMain {
                        if (lastUnityRewardedPlacement != placement) return@runOnMain
                        _unityRewardedReady.value = false
                        val detail = message ?: error?.name ?: "Unity rewarded load failed"
                        if (activeRewardedNetwork == AdNetworkType.UNITY) {
                            _rewardedState.value = AdLoadState.Failed(detail)
                        }
                        failPendingUnityShow(detail)
                    }
                }
            }
        )
    }

    private fun loadUnityInterstitial(placementId: String, forceReload: Boolean = false) {
        val placement = placementId.trim().ifBlank { DEFAULT_UNITY_INTERSTITIAL_PLACEMENT }
        val changed = lastUnityInterstitialPlacement != placement
        if (!forceReload && !changed && _unityInterstitialReady.value) return
        lastUnityInterstitialPlacement = placement
        _unityInterstitialReady.value = false
        UnityAds.load(
            placement,
            object : IUnityAdsLoadListener {
                override fun onUnityAdsAdLoaded(id: String?) {
                    runOnMain {
                        if (lastUnityInterstitialPlacement == placement) {
                            _unityInterstitialReady.value = true
                        }
                    }
                }

                override fun onUnityAdsFailedToLoad(
                    id: String?,
                    error: UnityAds.UnityAdsLoadError?,
                    message: String?
                ) {
                    runOnMain {
                        if (lastUnityInterstitialPlacement == placement) {
                            _unityInterstitialReady.value = false
                        }
                    }
                }
            }
        )
    }

    fun showRewardedAd(
        activity: Activity,
        userId: String,
        settings: AdMobSettingsPayload,
        onEarnedReward: (network: AdNetworkType, resolvedUnitId: String, claimId: String) -> Unit,
        onDismissedWithoutReward: () -> Unit,
        onFailedToShow: (String) -> Unit
    ) {
        val mode = settings.effectiveAdMode()
        val network = mode.network
        val testMode = mode.testMode
        activeRewardedNetwork = network
        _adShowPhase.value = AdShowPhase.Loading

        if (network == AdNetworkType.ADMOB) {
            clearUnityPendingAndReady()
            adMobManager.showRewardedAd(
                activity = activity,
                userId = userId,
                configuredUnitId = settings.rewardedUnitId,
                useTestIds = testMode,
                onEarnedReward = { unitId, claimId ->
                    _adShowPhase.value = AdShowPhase.Completed
                    onEarnedReward(AdNetworkType.ADMOB, unitId, claimId)
                },
                onDismissedWithoutReward = {
                    _adShowPhase.value = AdShowPhase.Skipped
                    onDismissedWithoutReward()
                },
                onFailedToShow = { msg ->
                    _adShowPhase.value = AdShowPhase.Failed(msg)
                    onFailedToShow(msg)
                }
            )
            return
        }

        adMobManager.clearCachedAds()
        if (hasUnityModeConflict(settings.unityGameId, testMode)) {
            val msg = unityModeConflictMessage(testMode)
            _rewardedState.value = AdLoadState.Failed(msg)
            _adShowPhase.value = AdShowPhase.Failed(msg)
            onFailedToShow(msg)
            return
        }

        val placement = settings.unityRewardedPlacement.trim().ifBlank { DEFAULT_UNITY_REWARDED_PLACEMENT }
        if (UnityAds.isInitialized &&
            _unityRewardedReady.value &&
            lastUnityRewardedPlacement == placement &&
            initializedUnityTestMode == testMode
        ) {
            cancelPendingRewardedShow()
            presentUnityRewarded(
                activity = activity,
                userId = userId,
                placement = placement,
                onEarnedReward = onEarnedReward,
                onDismissedWithoutReward = onDismissedWithoutReward,
                onFailedToShow = onFailedToShow
            )
            return
        }

        // Auto-load & wait up to 12s instead of immediately failing
        runOnMain {
            pendingUnityShowTimeout?.let { mainHandler.removeCallbacks(it) }
            pendingUnityShow = PendingUnityRewardedShow(
                activityRef = java.lang.ref.WeakReference(activity),
                userId = userId,
                placement = placement,
                requestedTestMode = testMode,
                onEarnedReward = onEarnedReward,
                onDismissedWithoutReward = onDismissedWithoutReward,
                onFailedToShow = onFailedToShow
            )
            val timeoutRunnable = Runnable {
                if (pendingUnityShow != null) {
                    failPendingUnityShow("Unity Rewarded Ad took too long to load. Please retry.")
                }
            }
            pendingUnityShowTimeout = timeoutRunnable
            mainHandler.postDelayed(timeoutRunnable, 12_000L)
            loadRewardedAd(settings, forceReload = true)
        }
    }

    private fun presentUnityRewarded(
        activity: Activity,
        userId: String,
        placement: String,
        onEarnedReward: (network: AdNetworkType, resolvedUnitId: String, claimId: String) -> Unit,
        onDismissedWithoutReward: () -> Unit,
        onFailedToShow: (String) -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) {
            _adShowPhase.value = AdShowPhase.Failed("Unable to open ad while screen is closing.")
            onFailedToShow("Unable to open ad while screen is closing.")
            return
        }
        val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val claimId = "ad_unity_${userId}_${dateKey}_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val completedGuard = AtomicBoolean(false)

        UnityAds.show(
            activity,
            placement,
            UnityAdsShowOptions(),
            object : IUnityAdsShowListener {
                override fun onUnityAdsShowFailure(
                    id: String?,
                    error: UnityAds.UnityAdsShowError?,
                    message: String?
                ) {
                    runOnMain {
                        _unityRewardedReady.value = false
                        val errText = message ?: error?.name ?: "Unity ad failed to show."
                        _adShowPhase.value = AdShowPhase.Failed(errText)
                        loadUnityRewarded(placement, forceReload = true)
                        onFailedToShow(errText)
                    }
                }

                override fun onUnityAdsShowStart(id: String?) {
                    runOnMain { _adShowPhase.value = AdShowPhase.Playing }
                }

                override fun onUnityAdsShowClick(id: String?) {}

                override fun onUnityAdsShowComplete(
                    id: String?,
                    state: UnityAds.UnityAdsShowCompletionState?
                ) {
                    runOnMain {
                        _unityRewardedReady.value = false
                        loadUnityRewarded(placement, forceReload = true)
                        if (state == UnityAds.UnityAdsShowCompletionState.COMPLETED &&
                            completedGuard.compareAndSet(false, true)
                        ) {
                            _adShowPhase.value = AdShowPhase.Completed
                            onEarnedReward(AdNetworkType.UNITY, placement, claimId)
                        } else {
                            _adShowPhase.value = AdShowPhase.Skipped
                            onDismissedWithoutReward()
                        }
                    }
                }
            }
        )
    }

    fun showInterstitialIfReady(
        activity: Activity,
        settings: AdMobSettingsPayload,
        placementEnabled: Boolean = settings.interstitialEnabled,
        onClosed: () -> Unit = {}
    ) {
        val closedGuard = java.util.concurrent.atomic.AtomicBoolean(false)
        val notifyClosed: () -> Unit = {
            if (closedGuard.compareAndSet(false, true)) {
                runOnMain { onClosed() }
            }
        }
        if (!settings.adsEnabled || !placementEnabled) {
            notifyClosed()
            return
        }
        val mode = settings.effectiveAdMode()
        val testMode = mode.testMode
        when (mode.network) {
            AdNetworkType.ADMOB -> adMobManager.showInterstitialIfReady(
                activity = activity,
                configuredUnitId = settings.interstitialUnitId,
                useTestIds = testMode,
                onClosed = notifyClosed
            )
            AdNetworkType.UNITY -> {
                if (hasUnityModeConflict(settings.unityGameId, testMode)) {
                    notifyClosed()
                    return
                }
                val placement = settings.unityInterstitialPlacement.trim().ifBlank { DEFAULT_UNITY_INTERSTITIAL_PLACEMENT }
                if (!UnityAds.isInitialized ||
                    !_unityInterstitialReady.value ||
                    lastUnityInterstitialPlacement != placement ||
                    initializedUnityTestMode != testMode
                ) {
                    ensureUnityInitialized(
                        gameId = settings.unityGameId,
                        testMode = testMode,
                        onInitialized = { loadUnityInterstitial(placement, forceReload = true) }
                    )
                    notifyClosed()
                    return
                }
                UnityAds.show(
                    activity,
                    placement,
                    UnityAdsShowOptions(),
                    object : IUnityAdsShowListener {
                        override fun onUnityAdsShowFailure(id: String?, error: UnityAds.UnityAdsShowError?, message: String?) {
                            runOnMain {
                                _unityInterstitialReady.value = false
                                loadUnityInterstitial(placement, forceReload = true)
                                notifyClosed()
                            }
                        }
                        override fun onUnityAdsShowStart(id: String?) {}
                        override fun onUnityAdsShowClick(id: String?) {}
                        override fun onUnityAdsShowComplete(id: String?, state: UnityAds.UnityAdsShowCompletionState?) {
                            runOnMain {
                                _unityInterstitialReady.value = false
                                loadUnityInterstitial(placement, forceReload = true)
                                notifyClosed()
                            }
                        }
                    }
                )
            }
        }
    }

    companion object {
        private const val TAG = "UnifiedAdsManager"
        const val DEFAULT_UNITY_GAME_ID = "800500675"
        const val DEFAULT_UNITY_BANNER_PLACEMENT = "BP_Banner_Android"
        const val DEFAULT_UNITY_INTERSTITIAL_PLACEMENT = "BP_Interstitial_Android"
        const val DEFAULT_UNITY_REWARDED_PLACEMENT = "BP_Rewarded_Android"
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Lifecycle-safe single Banner Ad slot supporting both Google AdMob and Unity Ads.
 * Uses a real 56dp container height during load so native AdView/BannerView always
 * receives valid >= 320x50dp bounds, destroys old instances cleanly, and collapses visually on failure.
 */
@Composable
fun ArenaBannerAdSlot(
    settings: AdMobSettingsPayload,
    unifiedAdsManager: UnifiedAdsManager,
    placementTag: String,
    modifier: Modifier = Modifier
) {
    if (!settings.adsEnabled || !settings.bannerEnabled) return

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val mode = settings.effectiveAdMode()
    val network = mode.network
    val testMode = mode.testMode
    val admobUnit = remember(settings.bannerUnitId, testMode) {
        unifiedAdsManager.adMobManager.resolveBannerUnitId(
            configuredId = settings.bannerUnitId,
            useTestIds = testMode
        )
    }
    val unityPlacement = remember(settings.unityBannerPlacement) {
        settings.unityBannerPlacement.trim().ifBlank { UnifiedAdsManager.DEFAULT_UNITY_BANNER_PLACEMENT }
    }
    val unityGameId = remember(settings.unityGameId) {
        settings.unityGameId.trim().ifBlank { UnifiedAdsManager.DEFAULT_UNITY_GAME_ID }
    }

    if (network == AdNetworkType.ADMOB && admobUnit.isBlank()) {
        Log.w("ArenaBannerAdSlot", "AdMob Real Banner Unit ID not configured ($placementTag)")
        return
    }
    if (network == AdNetworkType.UNITY && unifiedAdsManager.hasUnityModeConflict(unityGameId, testMode)) {
        Log.w("ArenaBannerAdSlot", "Unity mode conflict prevents banner load ($placementTag, mode=${mode.name})")
        return
    }

    var bannerLoaded by remember(
        placementTag, mode, admobUnit, unityPlacement, unityGameId,
        settings.adsEnabled, settings.bannerEnabled
    ) {
        mutableStateOf(false)
    }
    var bannerFailed by remember(
        placementTag, mode, admobUnit, unityPlacement, unityGameId,
        settings.adsEnabled, settings.bannerEnabled
    ) {
        mutableStateOf(false)
    }

    val containerHeight = if (bannerFailed && !bannerLoaded) 0.dp else 56.dp

    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(containerHeight),
        contentAlignment = Alignment.Center
    ) {
        val widthDp = maxWidth.value.toInt().coerceAtLeast(320)
        val admobBannerSize = remember(widthDp) {
            AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp)
        }

        val admobContainer = remember(placementTag, mode, admobUnit, widthDp) {
            if (network == AdNetworkType.ADMOB) FrameLayout(context) else null
        }
        val unityContainer = remember(placementTag, mode, unityPlacement, unityGameId) {
            if (network == AdNetworkType.UNITY) FrameLayout(context) else null
        }
        var activeAdView by remember(placementTag, mode, admobUnit, widthDp) {
            mutableStateOf<AdView?>(null)
        }
        var unityBannerView by remember(placementTag, mode, unityPlacement, unityGameId) {
            mutableStateOf<BannerView?>(null)
        }

        DisposableEffect(lifecycleOwner, activeAdView) {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                when (event) {
                    androidx.lifecycle.Lifecycle.Event.ON_RESUME -> activeAdView?.resume()
                    androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> activeAdView?.pause()
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }

        DisposableEffect(
            placementTag, mode, admobContainer, admobUnit, admobBannerSize,
            unityContainer, unityPlacement, unityGameId
        ) {
            bannerLoaded = false
            bannerFailed = false
            var disposed = false
            var localAdView: AdView? = null

            if (network == AdNetworkType.ADMOB && admobContainer != null) {
                val adView = AdView(context).apply {
                    setAdSize(admobBannerSize)
                    adUnitId = admobUnit
                    adListener = object : AdListener() {
                        override fun onAdLoaded() {
                            if (disposed) return
                            bannerLoaded = true
                            bannerFailed = false
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            if (disposed) return
                            Log.w("ArenaBannerAdSlot", "AdMob banner failed ($placementTag, $admobUnit): ${error.message}")
                            bannerLoaded = false
                            bannerFailed = true
                        }
                    }
                }
                localAdView = adView
                activeAdView = adView
                admobContainer.removeAllViews()
                admobContainer.addView(
                    adView,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    )
                )
                admobContainer.post {
                    if (!disposed) {
                        adView.loadAd(AdRequest.Builder().build())
                        adView.resume()
                    }
                }
            } else if (network == AdNetworkType.UNITY && activity != null && unityContainer != null) {
                unifiedAdsManager.ensureUnityInitialized(
                    gameId = unityGameId,
                    testMode = testMode,
                    onInitialized = {
                    if (disposed) return@ensureUnityInitialized
                    activity.runOnUiThread {
                        if (disposed) return@runOnUiThread
                        unityBannerView?.let { prev ->
                            prev.listener = null
                            (prev.parent as? ViewGroup)?.removeView(prev)
                            prev.destroy()
                        }
                        val banner = BannerView(activity, unityPlacement, UnityBannerSize(320, 50)).apply {
                            listener = object : BannerView.IListener {
                                override fun onBannerLoaded(view: BannerView) {
                                    activity.runOnUiThread {
                                        if (!disposed) {
                                            bannerLoaded = true
                                            bannerFailed = false
                                        }
                                    }
                                }

                                override fun onBannerShown(view: BannerView) {}
                                override fun onBannerClick(view: BannerView) {}
                                override fun onBannerFailedToLoad(view: BannerView, errorInfo: BannerErrorInfo) {
                                    Log.w("ArenaBannerAdSlot", "Unity banner failed ($placementTag): ${errorInfo.errorMessage}")
                                    activity.runOnUiThread {
                                        if (!disposed) {
                                            bannerLoaded = false
                                            bannerFailed = true
                                        }
                                    }
                                }

                                override fun onBannerLeftApplication(view: BannerView) {}
                            }
                        }
                        unityBannerView = banner
                        unityContainer.removeAllViews()
                        unityContainer.addView(
                            banner,
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                Gravity.CENTER
                            )
                        )
                        unityContainer.post {
                            if (!disposed) banner.load()
                        }
                    }
                },
                    onConflict = {
                        activity.runOnUiThread {
                            if (!disposed) {
                                bannerLoaded = false
                                bannerFailed = true
                            }
                        }
                    }
                )
            }

            onDispose {
                disposed = true
                localAdView?.let { view ->
                    view.adListener = object : AdListener() {}
                    view.pause()
                    (view.parent as? ViewGroup)?.removeView(view)
                    view.destroy()
                }
                activeAdView = null
                admobContainer?.removeAllViews()
                unityBannerView?.let { uView ->
                    uView.listener = null
                    (uView.parent as? ViewGroup)?.removeView(uView)
                    uView.destroy()
                }
                unityContainer?.removeAllViews()
                unityBannerView = null
            }
        }

        when (network) {
            AdNetworkType.ADMOB -> {
                if (admobContainer != null) {
                    AndroidView(
                        factory = { admobContainer },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(containerHeight)
                    )
                }
            }
            AdNetworkType.UNITY -> {
                if (unityContainer != null) {
                    AndroidView(
                        factory = { unityContainer },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(containerHeight)
                    )
                }
            }
        }
    }
}
