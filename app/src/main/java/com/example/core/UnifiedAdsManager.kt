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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.BuildConfig
import com.example.data.model.AdAnalyticsEventType
import com.example.data.model.AdFormatType
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.repository.AdAnalyticsRepository
import com.example.domain.AdsWaterfallPolicy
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
import java.lang.ref.WeakReference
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
 * Multi-network Ads Manager supporting Unity Ads (4.22.0), Google AdMob (23.6.0),
 * and Meta Audience Network (6.22.1) as independent SDK integrations with Admin-controlled
 * priority waterfall, per-screen placement gates, cooldowns, exponential retry backoff,
 * and accurate analytics event tracking.
 */
class UnifiedAdsManager(
    private val context: Context,
    val adMobManager: AdMobManager,
    private val adAnalyticsRepository: AdAnalyticsRepository? = null,
    val coordinator: AdLoadCoordinator = AdLoadCoordinator()
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val metaAdapter = MetaAudienceNetworkAdapter(context, coordinator) { network, format, placement, eventType, unitId, errCode, errMsg ->
        recordAnalytics(network, format, placement, eventType, unitId, errCode, errMsg)
    }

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
    private var lastInterstitialShownAtMs: Long = 0L
    private val lastInterstitialShownByPlacement = mutableMapOf<String, Long>()
    private val networkTestModeMap = java.util.concurrent.ConcurrentHashMap<AdNetworkType, Boolean>()
    private val interstitialTransitionInFlight = AtomicBoolean(false)

    private val pendingUnityCallbacks = mutableListOf<() -> Unit>()
    private var pendingUnityShow: PendingUnityRewardedShow? = null
    private var pendingUnityShowTimeout: Runnable? = null

    private val _networkStatus = MutableStateFlow<Map<AdNetworkType, AdNetworkStatusSnapshot>>(
        mapOf(
            AdNetworkType.UNITY to AdNetworkStatusSnapshot(AdNetworkType.UNITY, AdRuntimeStatus.IDLE, testMode = BuildConfig.DEBUG),
            AdNetworkType.ADMOB to AdNetworkStatusSnapshot(AdNetworkType.ADMOB, AdRuntimeStatus.IDLE, testMode = BuildConfig.DEBUG),
            AdNetworkType.META to AdNetworkStatusSnapshot(AdNetworkType.META, AdRuntimeStatus.IDLE, testMode = BuildConfig.DEBUG)
        )
    )
    val networkStatus: StateFlow<Map<AdNetworkType, AdNetworkStatusSnapshot>> = _networkStatus.asStateFlow()

    private val _networkHealth = MutableStateFlow<Map<AdNetworkType, String>>(
        mapOf(
            AdNetworkType.UNITY to "Idle",
            AdNetworkType.ADMOB to "Idle",
            AdNetworkType.META to "Idle"
        )
    )
    val networkHealth: StateFlow<Map<AdNetworkType, String>> = _networkHealth.asStateFlow()

    private data class PendingUnityRewardedShow(
        val activityRef: WeakReference<Activity>,
        val userId: String,
        val placement: String,
        val placementTag: String,
        val requestedTestMode: Boolean,
        val onEarnedReward: (network: AdNetworkType, resolvedUnitId: String, claimId: String) -> Unit,
        val onDismissedWithoutReward: () -> Unit,
        val onFailedToShow: (String) -> Unit
    )

    @Volatile
    private var activeRewardedNetwork: AdNetworkType = AdNetworkType.UNITY

    private val _rewardedState = MutableStateFlow<AdLoadState>(AdLoadState.Idle)
    val rewardedState: StateFlow<AdLoadState> = _rewardedState.asStateFlow()

    private val _adShowPhase = MutableStateFlow<AdShowPhase>(AdShowPhase.Idle)
    val adShowPhase: StateFlow<AdShowPhase> = _adShowPhase.asStateFlow()

    init {
        scope.launch {
            adMobManager.sdkStatus.collect { snap ->
                val prev = _networkStatus.value[AdNetworkType.ADMOB]
                updateNetworkSnapshot(snap.copy(rewardedPolicyBlocked = prev?.rewardedPolicyBlocked ?: false))
            }
        }
        scope.launch {
            metaAdapter.sdkStatus.collect { snap ->
                val prev = _networkStatus.value[AdNetworkType.META]
                updateNetworkSnapshot(snap.copy(rewardedPolicyBlocked = prev?.rewardedPolicyBlocked ?: false))
            }
        }
        scope.launch {
            adMobManager.rewardedState.collect { state ->
                if (activeRewardedNetwork == AdNetworkType.ADMOB) {
                    _rewardedState.value = state
                }
            }
        }
        scope.launch {
            metaAdapter.rewardedState.collect { state ->
                if (activeRewardedNetwork == AdNetworkType.META) {
                    _rewardedState.value = state
                }
            }
        }
    }

    private fun updateNetworkSnapshot(snapshot: AdNetworkStatusSnapshot) {
        _networkStatus.value = _networkStatus.value.toMutableMap().apply {
            put(snapshot.network, snapshot)
        }
        _networkHealth.value = _networkHealth.value.toMutableMap().apply {
            put(snapshot.network, snapshot.pillText())
        }
    }

    fun updateUnityStatus(
        status: AdRuntimeStatus,
        format: AdFormatType? = _networkStatus.value[AdNetworkType.UNITY]?.lastFormat,
        placement: String = _networkStatus.value[AdNetworkType.UNITY]?.lastPlacement.orEmpty(),
        errorCode: String = "",
        errorMessage: String = "",
        testMode: Boolean = initializedUnityTestMode ?: networkTestModeMap[AdNetworkType.UNITY] ?: BuildConfig.DEBUG,
        nextRetryAtMillis: Long = 0L
    ) {
        val current = _networkStatus.value[AdNetworkType.UNITY] ?: AdNetworkStatusSnapshot(AdNetworkType.UNITY)
        updateNetworkSnapshot(
            current.copy(
                status = status,
                lastFormat = format,
                lastPlacement = placement,
                errorCode = errorCode,
                errorMessage = errorMessage,
                testMode = testMode,
                nextRetryAtMillis = nextRetryAtMillis,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    private fun setRewardedPolicyBlocked(network: AdNetworkType, blocked: Boolean) {
        val current = _networkStatus.value[network] ?: AdNetworkStatusSnapshot(network)
        if (current.rewardedPolicyBlocked != blocked) {
            updateNetworkSnapshot(current.copy(rewardedPolicyBlocked = blocked))
        }
    }

    private fun setNetworkHealth(network: AdNetworkType, status: String) {
        _networkHealth.value = _networkHealth.value.toMutableMap().apply {
            put(network, status)
        }
    }

    fun recordAnalytics(
        network: AdNetworkType,
        format: AdFormatType,
        placement: String,
        eventType: AdAnalyticsEventType,
        unitId: String = "",
        errorCode: String = "",
        errorMessage: String = ""
    ) {
        adAnalyticsRepository?.logEvent(
            network = network,
            format = format,
            placement = placement,
            eventType = eventType,
            unitId = unitId,
            errorCode = errorCode,
            errorMessage = errorMessage
        )
        val eventName = when (eventType) {
            AdAnalyticsEventType.REQUEST -> AnalyticsManager.EVENT_AD_REQUEST
            AdAnalyticsEventType.LOAD -> AnalyticsManager.EVENT_AD_LOADED
            AdAnalyticsEventType.IMPRESSION -> AnalyticsManager.EVENT_AD_IMPRESSION
            AdAnalyticsEventType.COMPLETE -> AnalyticsManager.EVENT_AD_COMPLETED
            AdAnalyticsEventType.FAILURE -> AnalyticsManager.EVENT_AD_FAILED
        }
        val effectiveTestMode = networkTestModeMap[network] ?: BuildConfig.DEBUG
        AnalyticsManager.logAdEvent(
            eventName = eventName,
            network = network.name,
            format = format.name,
            placementKey = placement,
            placementName = placement,
            result = eventType.name.lowercase(),
            failureReason = errorMessage,
            isTestMode = effectiveTestMode
        )
        if (eventType == AdAnalyticsEventType.COMPLETE && format == AdFormatType.REWARDED) {
            AnalyticsManager.logAdEvent(
                eventName = AnalyticsManager.EVENT_REWARDED_AD_REWARDED,
                network = network.name,
                format = format.name,
                placementKey = placement,
                placementName = placement,
                result = "rewarded",
                isTestMode = effectiveTestMode
            )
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
        metaAdapter.cancelPendingShow()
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
        val effectiveTestMode = BuildConfig.DEBUG || testMode
        val resolvedGameId = gameId.trim().ifBlank { DEFAULT_UNITY_GAME_ID }
        if (hasUnityModeConflict(resolvedGameId, effectiveTestMode)) {
            val msg = unityModeConflictMessage(effectiveTestMode)
            Log.w(TAG, msg)
            _unityRewardedReady.value = false
            _unityInterstitialReady.value = false
            updateUnityStatus(
                status = AdRuntimeStatus.FAILED,
                errorCode = "MODE_CONFLICT",
                errorMessage = "Restart app to switch Unity mode",
                testMode = effectiveTestMode
            )
            runOnMain {
                if (activeRewardedNetwork == AdNetworkType.UNITY) {
                    _rewardedState.value = AdLoadState.Failed(msg)
                }
                onConflict?.invoke(msg)
            }
            return
        }
        val configChanged = lastUnityGameId != resolvedGameId ||
            (lastUnityTestMode != null && lastUnityTestMode != effectiveTestMode)
        if (configChanged) {
            _unityRewardedReady.value = false
            _unityInterstitialReady.value = false
            _unityInitStarted.set(false)
        }
        if (UnityAds.isInitialized && !configChanged) {
            if (initializedUnityTestMode == null) {
                initializedUnityTestMode = lastUnityTestMode ?: effectiveTestMode
                initializedUnityGameId = lastUnityGameId.ifBlank { resolvedGameId }
            }
            val currentUnityStatus = _networkStatus.value[AdNetworkType.UNITY]?.status
            if (currentUnityStatus in setOf(AdRuntimeStatus.IDLE, AdRuntimeStatus.INITIALIZING, AdRuntimeStatus.DISABLED)) {
                updateUnityStatus(AdRuntimeStatus.READY, testMode = effectiveTestMode)
            }
            runOnMain { onInitialized?.invoke() }
            return
        }
        runOnMain {
            synchronized(pendingUnityCallbacks) {
                if (onInitialized != null) {
                    pendingUnityCallbacks += onInitialized
                }
                if (_unityInitStarted.getAndSet(true) && lastUnityGameId == resolvedGameId && lastUnityTestMode == effectiveTestMode) {
                    return@runOnMain
                }
                lastUnityGameId = resolvedGameId
                lastUnityTestMode = effectiveTestMode
                initializedUnityGameId = resolvedGameId
                initializedUnityTestMode = effectiveTestMode
            }
            updateUnityStatus(AdRuntimeStatus.INITIALIZING, testMode = effectiveTestMode)
            try {
                UnityAds.initialize(
                    context.applicationContext,
                    resolvedGameId,
                    effectiveTestMode,
                    object : IUnityAdsInitializationListener {
                        override fun onInitializationComplete() {
                            Log.d(TAG, "Unity Ads initialized (gameId=$resolvedGameId, testMode=$effectiveTestMode)")
                            runOnMain {
                                val current = _networkStatus.value[AdNetworkType.UNITY]?.status
                                if (current in setOf(null, AdRuntimeStatus.IDLE, AdRuntimeStatus.INITIALIZING, AdRuntimeStatus.FAILED)) {
                                    updateUnityStatus(AdRuntimeStatus.READY, testMode = effectiveTestMode)
                                }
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
                                updateUnityStatus(
                                    status = AdRuntimeStatus.FAILED,
                                    errorCode = error?.name ?: "INIT_FAIL",
                                    errorMessage = detail,
                                    testMode = effectiveTestMode
                                )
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
                updateUnityStatus(
                    status = AdRuntimeStatus.FAILED,
                    errorCode = "INIT_EXC",
                    errorMessage = e.message ?: "Unity init error",
                    testMode = effectiveTestMode
                )
                failPendingUnityShow("Unity Ads init error: ${e.message}")
                Log.w(TAG, "Unity Ads init exception: ${e.message}")
            }
        }
    }

    fun preloadConfiguredAds(
        settings: AdMobSettingsPayload,
        userRemoveAdsUnlocked: Boolean = false
    ) {
        if (!settings.adsEnabled) {
            cancelPendingRewardedShow()
            adMobManager.clearCachedAds()
            adMobManager.markDisabled()
            metaAdapter.clearCachedAds()
            metaAdapter.markDisabled()
            clearUnityPendingAndReady()
            _rewardedState.value = AdLoadState.Idle
            updateUnityStatus(AdRuntimeStatus.DISABLED)
            return
        }

        val preloadKey = listOf(
            settings.activeAdMode,
            settings.unityEnabled,
            settings.unityTestMode,
            settings.unityGameId,
            settings.unityRewardedPlacement,
            settings.unityInterstitialPlacement,
            settings.unityCashRewardPolicyApproved,
            settings.admobEnabled,
            settings.admobTestMode,
            settings.rewardedUnitId,
            settings.interstitialUnitId,
            settings.admobCashRewardPolicyApproved,
            settings.metaEnabled,
            settings.metaTestMode,
            settings.metaPlacementRewarded,
            settings.metaPlacementInterstitial,
            settings.metaCashRewardPolicyApproved,
            settings.rewardedEnabled,
            settings.interstitialEnabled,
            settings.priorityOrder.joinToString(","),
            userRemoveAdsUnlocked
        ).joinToString("|")
        val configChanged = lastPreloadKey != preloadKey
        lastPreloadKey = preloadKey

        val order = settings.resolvedPriorityOrder()
        activeRewardedNetwork = order.firstOrNull { settings.isNetworkEnabled(it) } ?: settings.effectiveAdMode().network

        val forceDebugTest = BuildConfig.DEBUG
        networkTestModeMap[AdNetworkType.UNITY] = forceDebugTest || settings.isNetworkTestMode(AdNetworkType.UNITY)
        networkTestModeMap[AdNetworkType.ADMOB] = forceDebugTest || settings.isNetworkTestMode(AdNetworkType.ADMOB)
        networkTestModeMap[AdNetworkType.META] = forceDebugTest || settings.isNetworkTestMode(AdNetworkType.META)

        setRewardedPolicyBlocked(AdNetworkType.UNITY, settings.unityEnabled && !settings.isCashRewardPolicyApproved(AdNetworkType.UNITY))
        setRewardedPolicyBlocked(AdNetworkType.ADMOB, settings.admobEnabled && !settings.isCashRewardPolicyApproved(AdNetworkType.ADMOB))
        setRewardedPolicyBlocked(AdNetworkType.META, settings.metaEnabled && !settings.isCashRewardPolicyApproved(AdNetworkType.META))

        if (settings.unityEnabled) {
            val unityTest = networkTestModeMap[AdNetworkType.UNITY] ?: true
            if (hasUnityModeConflict(settings.unityGameId, unityTest)) {
                clearUnityPendingAndReady()
                updateUnityStatus(AdRuntimeStatus.FAILED, errorCode = "MODE_CONFLICT", errorMessage = "Restart app to switch Unity mode", testMode = unityTest)
            } else {
                ensureUnityInitialized(
                    gameId = settings.unityGameId,
                    testMode = unityTest,
                    onInitialized = {
                        if (settings.rewardedEnabled && settings.isCashRewardPolicyApproved(AdNetworkType.UNITY)) {
                            loadUnityRewarded(settings.unityRewardedPlacement, forceReload = false)
                        }
                        if (settings.interstitialEnabled && !userRemoveAdsUnlocked) {
                            loadUnityInterstitial(settings.unityInterstitialPlacement, forceReload = false)
                        }
                    },
                    onConflict = { msg ->
                        updateUnityStatus(AdRuntimeStatus.FAILED, errorCode = "MODE_CONFLICT", errorMessage = msg.take(60), testMode = unityTest)
                        if (activeRewardedNetwork == AdNetworkType.UNITY) {
                            _rewardedState.value = AdLoadState.Failed(msg)
                        }
                    }
                )
            }
        } else {
            clearUnityPendingAndReady()
            updateUnityStatus(AdRuntimeStatus.DISABLED)
        }

        if (settings.admobEnabled) {
            val admobTest = networkTestModeMap[AdNetworkType.ADMOB] ?: true
            if (configChanged) {
                coordinator.resetNetwork(AdNetworkType.ADMOB, preserveRateLimit = true)
            }
            if (settings.rewardedEnabled && settings.isCashRewardPolicyApproved(AdNetworkType.ADMOB)) {
                adMobManager.loadRewardedAd(
                    configuredUnitId = settings.rewardedUnitId,
                    forceReload = false,
                    useTestIds = admobTest,
                    placementTag = "preload"
                )
            }
            if (settings.interstitialEnabled && !userRemoveAdsUnlocked) {
                adMobManager.loadInterstitialAd(
                    configuredUnitId = settings.interstitialUnitId,
                    useTestIds = admobTest,
                    placementTag = "preload"
                )
            }
        } else {
            adMobManager.clearCachedAds()
            adMobManager.markDisabled()
        }

        if (settings.metaEnabled) {
            val metaTest = networkTestModeMap[AdNetworkType.META] ?: true
            metaAdapter.ensureInitialized(metaTest)
            if (settings.rewardedEnabled &&
                settings.isCashRewardPolicyApproved(AdNetworkType.META) &&
                settings.metaPlacementRewarded.isNotBlank()
            ) {
                metaAdapter.loadRewardedAd(
                    placementId = settings.metaPlacementRewarded,
                    testMode = metaTest,
                    placementTag = "preload",
                    forceReload = false
                )
            }
            if (settings.interstitialEnabled && !userRemoveAdsUnlocked && settings.metaPlacementInterstitial.isNotBlank()) {
                metaAdapter.loadInterstitial(
                    placementId = settings.metaPlacementInterstitial,
                    testMode = metaTest,
                    placementTag = "preload"
                )
            }
        } else {
            metaAdapter.clearCachedAds()
            metaAdapter.markDisabled()
        }
    }

    fun loadRewardedAd(
        settings: AdMobSettingsPayload,
        forceReload: Boolean = false,
        placementTag: String = "watch_ad",
        isCashRewardPlacement: Boolean = true
    ) {
        if (!settings.adsEnabled) {
            _rewardedState.value = AdLoadState.Failed("Rewarded Ads are currently disabled.")
            return
        }
        val candidates = AdsWaterfallPolicy.resolvePlacementCandidates(
            placementKey = placementTag,
            settings = settings,
            formatOverride = AdFormatType.REWARDED,
            isCashRewardPlacement = isCashRewardPlacement,
            userRemoveAdsUnlocked = false,
            forceTestMode = BuildConfig.DEBUG
        )
        if (candidates.isEmpty()) {
            _rewardedState.value = AdLoadState.Failed("No ad network enabled, configured, or approved for this placement.")
            return
        }
        activeRewardedNetwork = candidates.first().network
        candidates.forEach { candidate ->
            when (candidate.network) {
                AdNetworkType.UNITY -> {
                    val placement = candidate.unitId.trim()
                    if (placement.isNotBlank() && !hasUnityModeConflict(settings.unityGameId, candidate.useTestMode)) {
                        ensureUnityInitialized(
                            gameId = settings.unityGameId,
                            testMode = candidate.useTestMode,
                            onInitialized = {
                                loadUnityRewarded(placement, forceReload = forceReload, placementTag = placementTag)
                            }
                        )
                    }
                }
                AdNetworkType.ADMOB -> {
                    adMobManager.loadRewardedAd(
                        configuredUnitId = candidate.unitId,
                        forceReload = forceReload,
                        useTestIds = candidate.useTestMode,
                        placementTag = placementTag
                    )
                }
                AdNetworkType.META -> {
                    metaAdapter.loadRewardedAd(
                        placementId = candidate.unitId,
                        testMode = candidate.useTestMode,
                        placementTag = placementTag,
                        forceReload = forceReload
                    )
                }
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
            placementTag = pending.placementTag,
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

    private fun loadUnityRewarded(
        placementId: String,
        forceReload: Boolean = false,
        placementTag: String = "watch_ad"
    ) {
        val placement = placementId.trim()
        if (placement.isEmpty()) {
            val msg = "Unity Rewarded Placement ID is not configured."
            updateUnityStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "NO_ID", msg)
            failPendingUnityShow(msg)
            return
        }
        val placementChanged = lastUnityRewardedPlacement != placement
        if (!forceReload && !placementChanged && _unityRewardedReady.value) {
            updateUnityStatus(AdRuntimeStatus.LOADED, AdFormatType.REWARDED, placementTag)
            if (activeRewardedNetwork == AdNetworkType.UNITY) {
                _rewardedState.value = AdLoadState.Ready
            }
            consumePendingUnityShow(placement)
            return
        }
        if (!context.isNetworkAvailable()) {
            val offline = "No internet connection available for ads."
            updateUnityStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "NO_NET", offline)
            recordAnalytics(AdNetworkType.UNITY, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, placement, "NO_NET", offline)
            failPendingUnityShow(offline)
            return
        }
        val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.UNITY, AdFormatType.REWARDED, placement)
        val gate = coordinator.canStartLoad(
            key = slotKey,
            minReloadIntervalMs = AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS,
            ignoreCooldown = forceReload
        )
        if (gate != LoadGateDecision.Allowed) {
            Log.d(TAG, "Unity rewarded load skipped ($placement): $gate")
            return
        }

        lastUnityRewardedPlacement = placement
        _unityRewardedReady.value = false
        coordinator.onLoadStarted(slotKey)
        updateUnityStatus(AdRuntimeStatus.LOADING, AdFormatType.REWARDED, placementTag)
        if (activeRewardedNetwork == AdNetworkType.UNITY) {
            _rewardedState.value = AdLoadState.Loading
        }
        recordAnalytics(AdNetworkType.UNITY, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.REQUEST, placement)
        UnityAds.load(
            placement,
            object : IUnityAdsLoadListener {
                override fun onUnityAdsAdLoaded(id: String?) {
                    runOnMain {
                        if (lastUnityRewardedPlacement != placement) return@runOnMain
                        coordinator.onLoadSucceeded(slotKey)
                        _unityRewardedReady.value = true
                        updateUnityStatus(AdRuntimeStatus.LOADED, AdFormatType.REWARDED, placementTag)
                        recordAnalytics(AdNetworkType.UNITY, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.LOAD, placement)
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
                        val code = error?.name.orEmpty()
                        val detail = message?.ifBlank { code } ?: code.ifBlank { "Unity rewarded load failed" }
                        val isNoFill = AdLoadCoordinator.isUnityNoFill(code, detail)
                        coordinator.onLoadFailed(slotKey, code, detail, isNoFill = isNoFill)
                        updateUnityStatus(
                            status = if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED,
                            format = AdFormatType.REWARDED,
                            placement = placementTag,
                            errorCode = code,
                            errorMessage = detail,
                            nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey)
                        )
                        recordAnalytics(
                            AdNetworkType.UNITY,
                            AdFormatType.REWARDED,
                            placementTag,
                            AdAnalyticsEventType.FAILURE,
                            placement,
                            code,
                            detail
                        )
                        if (activeRewardedNetwork == AdNetworkType.UNITY) {
                            _rewardedState.value = AdLoadState.Failed(detail)
                        }
                        failPendingUnityShow(detail)
                    }
                }
            }
        )
    }

    private fun loadUnityInterstitial(
        placementId: String,
        forceReload: Boolean = false,
        placementTag: String = "interstitial"
    ) {
        val placement = placementId.trim()
        if (placement.isEmpty() || !context.isNetworkAvailable()) return
        val changed = lastUnityInterstitialPlacement != placement
        if (!forceReload && !changed && _unityInterstitialReady.value) return
        val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.UNITY, AdFormatType.INTERSTITIAL, placement)
        val gate = coordinator.canStartLoad(
            key = slotKey,
            minReloadIntervalMs = AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS,
            maxAutoRetries = 3,
            ignoreCooldown = forceReload
        )
        if (gate != LoadGateDecision.Allowed) return

        lastUnityInterstitialPlacement = placement
        _unityInterstitialReady.value = false
        coordinator.onLoadStarted(slotKey)
        updateUnityStatus(AdRuntimeStatus.LOADING, AdFormatType.INTERSTITIAL, placementTag)
        recordAnalytics(AdNetworkType.UNITY, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.REQUEST, placement)
        UnityAds.load(
            placement,
            object : IUnityAdsLoadListener {
                override fun onUnityAdsAdLoaded(id: String?) {
                    runOnMain {
                        if (lastUnityInterstitialPlacement == placement) {
                            coordinator.onLoadSucceeded(slotKey)
                            _unityInterstitialReady.value = true
                            updateUnityStatus(AdRuntimeStatus.LOADED, AdFormatType.INTERSTITIAL, placementTag)
                            recordAnalytics(AdNetworkType.UNITY, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.LOAD, placement)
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
                            val code = error?.name.orEmpty()
                            val detail = message?.ifBlank { code } ?: code
                            val isNoFill = AdLoadCoordinator.isUnityNoFill(code, detail)
                            coordinator.onLoadFailed(slotKey, code, detail, isNoFill = isNoFill)
                            updateUnityStatus(
                                status = if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED,
                                format = AdFormatType.INTERSTITIAL,
                                placement = placementTag,
                                errorCode = code,
                                errorMessage = detail,
                                nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey)
                            )
                            recordAnalytics(
                                AdNetworkType.UNITY,
                                AdFormatType.INTERSTITIAL,
                                placementTag,
                                AdAnalyticsEventType.FAILURE,
                                placement,
                                code,
                                detail
                            )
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
        placementTag: String = "watch_ad",
        isCashRewardPlacement: Boolean = false,
        submissionId: String? = null,
        verifiedOnly: Boolean = false,
        onEarnedReward: (network: AdNetworkType, resolvedUnitId: String, claimId: String) -> Unit,
        onDismissedWithoutReward: () -> Unit,
        onFailedToShow: (String) -> Unit
    ) {
        if (!context.isNetworkAvailable()) {
            val msg = "No internet connection available. Connect to internet and retry."
            _adShowPhase.value = AdShowPhase.Failed(msg)
            onFailedToShow(msg)
            return
        }
        val requireVerifiedSsv = verifiedOnly || placementTag == "task_claim"
        val rawCandidates = AdsWaterfallPolicy.resolvePlacementCandidates(
            placementKey = placementTag,
            settings = settings,
            formatOverride = AdFormatType.REWARDED,
            isCashRewardPlacement = isCashRewardPlacement,
            userRemoveAdsUnlocked = false,
            forceTestMode = BuildConfig.DEBUG
        )
        val candidates = if (requireVerifiedSsv) {
            rawCandidates.filter { it.network == AdNetworkType.ADMOB }
        } else {
            rawCandidates
        }
        candidates.forEach { networkTestModeMap[it.network] = it.useTestMode }
        if (candidates.isEmpty()) {
            val msg = when {
                !settings.adsEnabled -> "Rewarded Ads are currently disabled by Admin."
                requireVerifiedSsv -> "Task reward claims require a verified AdMob rewarded ad. Please ask Admin to enable AdMob."
                else -> "No ad network is configured or approved for this placement."
            }
            _adShowPhase.value = AdShowPhase.Failed(msg)
            onFailedToShow(msg)
            return
        }

        val customClaimData = if (requireVerifiedSsv && !submissionId.isNullOrBlank()) {
            val safeSubId = submissionId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(120)
            val nonce = UUID.randomUUID().toString().replace("-", "").take(12)
            "tc|$safeSubId|$nonce"
        } else {
            null
        }

        _adShowPhase.value = AdShowPhase.Loading
        tryShowRewardedWaterfall(
            activity = activity,
            userId = userId,
            settings = settings,
            placementTag = placementTag,
            candidates = candidates,
            index = 0,
            lastError = null,
            customClaimData = customClaimData,
            onEarnedReward = onEarnedReward,
            onDismissedWithoutReward = onDismissedWithoutReward,
            onFailedToShow = onFailedToShow
        )
    }

    private fun tryShowRewardedWaterfall(
        activity: Activity,
        userId: String,
        settings: AdMobSettingsPayload,
        placementTag: String,
        candidates: List<com.example.domain.ResolvedAdCandidate>,
        index: Int,
        lastError: String?,
        customClaimData: String? = null,
        onEarnedReward: (network: AdNetworkType, resolvedUnitId: String, claimId: String) -> Unit,
        onDismissedWithoutReward: () -> Unit,
        onFailedToShow: (String) -> Unit
    ) {
        if (index >= candidates.size) {
            val msg = lastError ?: "No rewarded ad available right now. Please try again in a moment."
            _adShowPhase.value = AdShowPhase.Failed(msg)
            onFailedToShow(msg)
            return
        }
        if (activity.isFinishing || activity.isDestroyed) {
            val msg = "Screen closed before ad could start."
            _adShowPhase.value = AdShowPhase.Failed(msg)
            onFailedToShow(msg)
            return
        }

        val candidate = candidates[index]
        val network = candidate.network
        activeRewardedNetwork = network
        val tryNext: (String) -> Unit = { err ->
            if (settings.fallbackEnabled && index + 1 < candidates.size) {
                val delayMs = if (settings.maxRetryAttempts > 0L) {
                    AdsWaterfallPolicy.computeBackoffDelayMs(index, settings.retryBaseDelaySeconds).coerceAtMost(2_000L)
                } else 0L
                if (delayMs > 0L) {
                    mainHandler.postDelayed({
                        tryShowRewardedWaterfall(
                            activity = activity,
                            userId = userId,
                            settings = settings,
                            placementTag = placementTag,
                            candidates = candidates,
                            index = index + 1,
                            lastError = err,
                            customClaimData = customClaimData,
                            onEarnedReward = onEarnedReward,
                            onDismissedWithoutReward = onDismissedWithoutReward,
                            onFailedToShow = onFailedToShow
                        )
                    }, delayMs)
                } else {
                    tryShowRewardedWaterfall(
                        activity = activity,
                        userId = userId,
                        settings = settings,
                        placementTag = placementTag,
                        candidates = candidates,
                        index = index + 1,
                        lastError = err,
                        customClaimData = customClaimData,
                        onEarnedReward = onEarnedReward,
                        onDismissedWithoutReward = onDismissedWithoutReward,
                        onFailedToShow = onFailedToShow
                    )
                }
            } else {
                _adShowPhase.value = AdShowPhase.Failed(err)
                onFailedToShow(err)
            }
        }

        when (network) {
            AdNetworkType.ADMOB -> {
                adMobManager.showRewardedAd(
                    activity = activity,
                    userId = userId,
                    configuredUnitId = candidate.unitId,
                    useTestIds = candidate.useTestMode,
                    placementTag = placementTag,
                    customClaimData = customClaimData,
                    onEarnedReward = { unitId, claimId ->
                        _adShowPhase.value = AdShowPhase.Completed
                        onEarnedReward(AdNetworkType.ADMOB, unitId, claimId)
                    },
                    onDismissedWithoutReward = {
                        _adShowPhase.value = AdShowPhase.Skipped
                        onDismissedWithoutReward()
                    },
                    onFailedToShow = tryNext
                )
            }

            AdNetworkType.META -> {
                metaAdapter.showRewardedAd(
                    activity = activity,
                    userId = userId,
                    placementId = candidate.unitId,
                    testMode = candidate.useTestMode,
                    placementTag = placementTag,
                    onEarnedReward = { unitId, claimId ->
                        _adShowPhase.value = AdShowPhase.Completed
                        onEarnedReward(AdNetworkType.META, unitId, claimId)
                    },
                    onDismissedWithoutReward = {
                        _adShowPhase.value = AdShowPhase.Skipped
                        onDismissedWithoutReward()
                    },
                    onFailedToShow = tryNext
                )
            }

            AdNetworkType.UNITY -> {
                val testMode = candidate.useTestMode
                if (hasUnityModeConflict(settings.unityGameId, testMode)) {
                    tryNext(unityModeConflictMessage(testMode))
                    return
                }
                val placement = candidate.unitId.trim()
                if (placement.isBlank()) {
                    tryNext("Unity Rewarded placement ID is missing.")
                    return
                }
                if (UnityAds.isInitialized &&
                    _unityRewardedReady.value &&
                    lastUnityRewardedPlacement == placement &&
                    initializedUnityTestMode == testMode
                ) {
                    presentUnityRewarded(
                        activity = activity,
                        userId = userId,
                        placement = placement,
                        placementTag = placementTag,
                        onEarnedReward = onEarnedReward,
                        onDismissedWithoutReward = onDismissedWithoutReward,
                        onFailedToShow = tryNext
                    )
                    return
                }
                runOnMain {
                    pendingUnityShowTimeout?.let { mainHandler.removeCallbacks(it) }
                    pendingUnityShow = PendingUnityRewardedShow(
                        activityRef = WeakReference(activity),
                        userId = userId,
                        placement = placement,
                        placementTag = placementTag,
                        requestedTestMode = testMode,
                        onEarnedReward = onEarnedReward,
                        onDismissedWithoutReward = onDismissedWithoutReward,
                        onFailedToShow = tryNext
                    )
                    val timeoutRunnable = Runnable {
                        if (pendingUnityShow != null) {
                            failPendingUnityShow("Unity Rewarded Ad timed out.")
                        }
                    }
                    pendingUnityShowTimeout = timeoutRunnable
                    mainHandler.postDelayed(timeoutRunnable, 10_000L)
                    ensureUnityInitialized(
                        gameId = settings.unityGameId,
                        testMode = testMode,
                        onInitialized = {
                            loadUnityRewarded(placement, forceReload = false, placementTag = placementTag)
                        },
                        onConflict = { conflict -> failPendingUnityShow(conflict) }
                    )
                }
            }
        }
    }

    private fun presentUnityRewarded(
        activity: Activity,
        userId: String,
        placement: String,
        placementTag: String,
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
        val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.UNITY, AdFormatType.REWARDED, placement)
        coordinator.onAdShown(slotKey)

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
                        coordinator.onLoadFailed(slotKey, error?.name.orEmpty(), errText)
                        updateUnityStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, error?.name.orEmpty(), errText)
                        recordAnalytics(
                            AdNetworkType.UNITY,
                            AdFormatType.REWARDED,
                            placementTag,
                            AdAnalyticsEventType.FAILURE,
                            placement,
                            error?.name.orEmpty(),
                            errText
                        )
                        onFailedToShow(errText)
                    }
                }

                override fun onUnityAdsShowStart(id: String?) {
                    runOnMain {
                        _adShowPhase.value = AdShowPhase.Playing
                        updateUnityStatus(AdRuntimeStatus.SHOWING, AdFormatType.REWARDED, placementTag)
                        recordAnalytics(AdNetworkType.UNITY, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.IMPRESSION, placement)
                    }
                }

                override fun onUnityAdsShowClick(id: String?) {
                    AnalyticsManager.logAdEvent(
                        eventName = AnalyticsManager.EVENT_AD_CLICKED,
                        network = AdNetworkType.UNITY.name,
                        format = AdFormatType.REWARDED.name,
                        placementKey = placementTag,
                        isTestMode = initializedUnityTestMode ?: networkTestModeMap[AdNetworkType.UNITY] ?: BuildConfig.DEBUG
                    )
                }

                override fun onUnityAdsShowComplete(
                    id: String?,
                    state: UnityAds.UnityAdsShowCompletionState?
                ) {
                    runOnMain {
                        _unityRewardedReady.value = false
                        coordinator.onAdDismissed(slotKey, AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS)
                        updateUnityStatus(AdRuntimeStatus.READY, AdFormatType.REWARDED, placementTag)
                        if (state == UnityAds.UnityAdsShowCompletionState.COMPLETED &&
                            completedGuard.compareAndSet(false, true)
                        ) {
                            recordAnalytics(AdNetworkType.UNITY, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.COMPLETE, placement)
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

    fun preloadPlacementInterstitial(
        settings: AdMobSettingsPayload,
        placementKey: String,
        userRemoveAdsUnlocked: Boolean = false
    ) {
        if (!settings.adsEnabled || userRemoveAdsUnlocked || !context.isNetworkAvailable()) return
        val candidates = AdsWaterfallPolicy.resolvePlacementCandidates(
            placementKey = placementKey,
            settings = settings,
            formatOverride = AdFormatType.INTERSTITIAL,
            isCashRewardPlacement = false,
            userRemoveAdsUnlocked = userRemoveAdsUnlocked,
            forceTestMode = BuildConfig.DEBUG
        )
        candidates.forEach { candidate ->
            when (candidate.network) {
                AdNetworkType.ADMOB -> adMobManager.loadInterstitialAd(
                    configuredUnitId = candidate.unitId,
                    useTestIds = candidate.useTestMode,
                    placementTag = placementKey
                )
                AdNetworkType.META -> metaAdapter.loadInterstitial(
                    placementId = candidate.unitId,
                    testMode = candidate.useTestMode,
                    placementTag = placementKey
                )
                AdNetworkType.UNITY -> {
                    val placement = candidate.unitId.trim()
                    if (placement.isNotBlank() && !hasUnityModeConflict(settings.unityGameId, candidate.useTestMode)) {
                        ensureUnityInitialized(
                            gameId = settings.unityGameId,
                            testMode = candidate.useTestMode,
                            onInitialized = { loadUnityInterstitial(placement, forceReload = false, placementTag = placementKey) }
                        )
                    }
                }
            }
        }
    }

    private fun isPlacementInterstitialCooldownActive(
        settings: AdMobSettingsPayload,
        placementKey: String,
        nowMs: Long
    ): Boolean {
        val placementCfg = settings.placementConfigFor(placementKey)
        val cooldownSec = if (settings.placementConfigs.containsKey(AdMobSettingsPayload.normalizePlacementKey(placementKey))) {
            placementCfg.frequencySeconds.coerceAtLeast(0L)
        } else {
            settings.interstitialCooldownSeconds.coerceAtLeast(0L)
        }
        val cooldownMs = cooldownSec * 1000L
        if (cooldownMs <= 0L) return false
        val lastShown = lastInterstitialShownByPlacement[placementKey] ?: lastInterstitialShownAtMs
        return lastShown > 0L && (nowMs - lastShown) < cooldownMs
    }

    private fun markInterstitialShown(placementKey: String, nowMs: Long) {
        lastInterstitialShownAtMs = nowMs
        lastInterstitialShownByPlacement[placementKey] = nowMs
    }

    /**
     * Used on explicit transitions (e.g. Tic Tac Toe Replay).
     * Guarantees:
     * - Never runs duplicate ad requests or shows multiple ads for one action.
     * - Uses the placement's selected network & Ad Unit ID (with safe fallback if enabled).
     * - Requests a fresh interstitial if not yet cached, waits up to [timeoutMs], and ALWAYS calls
     *   [onProceed] exactly once when dismissed, failed, offline, disabled, or timed out.
     */
    fun showPlacementInterstitialForTransition(
        activity: Activity,
        settings: AdMobSettingsPayload,
        placementKey: String,
        placementEnabled: Boolean = true,
        userRemoveAdsUnlocked: Boolean = false,
        timeoutMs: Long = 4_500L,
        onProceed: () -> Unit
    ) {
        val normalizedKey = AdMobSettingsPayload.normalizePlacementKey(placementKey)
        val proceedGuard = AtomicBoolean(false)
        val finish: (Boolean) -> Unit = { releaseLock ->
            if (proceedGuard.compareAndSet(false, true)) {
                if (releaseLock) interstitialTransitionInFlight.set(false)
                runOnMain { onProceed() }
            }
        }
        if (!placementEnabled || !settings.adsEnabled || userRemoveAdsUnlocked || !context.isNetworkAvailable()) {
            finish(false)
            return
        }
        if (activity.isFinishing || activity.isDestroyed) {
            finish(false)
            return
        }
        val now = System.currentTimeMillis()
        if (isPlacementInterstitialCooldownActive(settings, normalizedKey, now)) {
            finish(false)
            return
        }
        val candidates = AdsWaterfallPolicy.resolvePlacementCandidates(
            placementKey = normalizedKey,
            settings = settings,
            formatOverride = AdFormatType.INTERSTITIAL,
            isCashRewardPlacement = false,
            userRemoveAdsUnlocked = userRemoveAdsUnlocked,
            forceTestMode = BuildConfig.DEBUG
        )
        if (candidates.isEmpty()) {
            finish(false)
            return
        }
        if (!interstitialTransitionInFlight.compareAndSet(false, true)) {
            // Duplicate tap while an interstitial request/display is already active
            return
        }

        fun tryCandidate(index: Int) {
            if (index >= candidates.size || activity.isFinishing || activity.isDestroyed) {
                finish(true)
                return
            }
            val candidate = candidates[index]
            when (candidate.network) {
                AdNetworkType.ADMOB -> {
                    adMobManager.requestAndShowInterstitial(
                        activity = activity,
                        configuredUnitId = candidate.unitId,
                        useTestIds = candidate.useTestMode,
                        placementTag = normalizedKey,
                        timeoutMs = timeoutMs,
                        onDone = { shown ->
                            if (shown) {
                                markInterstitialShown(normalizedKey, System.currentTimeMillis())
                                finish(true)
                            } else if (settings.fallbackEnabled && index + 1 < candidates.size) {
                                tryCandidate(index + 1)
                            } else {
                                finish(true)
                            }
                        }
                    )
                }
                AdNetworkType.META -> {
                    metaAdapter.requestAndShowInterstitial(
                        placementId = candidate.unitId,
                        testMode = candidate.useTestMode,
                        placementTag = normalizedKey,
                        timeoutMs = timeoutMs,
                        onDone = { shown ->
                            if (shown) {
                                markInterstitialShown(normalizedKey, System.currentTimeMillis())
                                finish(true)
                            } else if (settings.fallbackEnabled && index + 1 < candidates.size) {
                                tryCandidate(index + 1)
                            } else {
                                finish(true)
                            }
                        }
                    )
                }
                AdNetworkType.UNITY -> {
                    val placement = candidate.unitId.trim()
                    if (placement.isBlank()) {
                        if (settings.fallbackEnabled && index + 1 < candidates.size) {
                            tryCandidate(index + 1)
                        } else {
                            finish(true)
                        }
                    } else {
                        requestAndShowUnityInterstitial(
                            activity = activity,
                            gameId = settings.unityGameId,
                            placementId = placement,
                            testMode = candidate.useTestMode,
                            placementTag = normalizedKey,
                            timeoutMs = timeoutMs,
                            onDone = { shown ->
                                if (shown) {
                                    markInterstitialShown(normalizedKey, System.currentTimeMillis())
                                    finish(true)
                                } else if (settings.fallbackEnabled && index + 1 < candidates.size) {
                                    tryCandidate(index + 1)
                                } else {
                                    finish(true)
                                }
                            }
                        )
                    }
                }
            }
        }
        tryCandidate(0)
    }

    private fun requestAndShowUnityInterstitial(
        activity: Activity,
        gameId: String,
        placementId: String,
        testMode: Boolean,
        placementTag: String,
        timeoutMs: Long,
        onDone: (shown: Boolean) -> Unit
    ) {
        val doneGuard = AtomicBoolean(false)
        val finish: (Boolean) -> Unit = { shown ->
            if (doneGuard.compareAndSet(false, true)) {
                runOnMain { onDone(shown) }
            }
        }
        if (hasUnityModeConflict(gameId, testMode) || activity.isFinishing || activity.isDestroyed) {
            finish(false)
            return
        }
        val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.UNITY, AdFormatType.INTERSTITIAL, placementId)
        val actRef = WeakReference(activity)
        val presentReady: () -> Unit = {
            val act = actRef.get()
            if (doneGuard.get() || act == null || act.isFinishing || act.isDestroyed) {
                finish(false)
            } else {
                _unityInterstitialReady.value = false
                coordinator.onAdShown(slotKey)
                updateUnityStatus(AdRuntimeStatus.SHOWING, AdFormatType.INTERSTITIAL, placementTag, testMode = testMode)
                UnityAds.show(
                    act,
                    placementId,
                    UnityAdsShowOptions(),
                    object : IUnityAdsShowListener {
                        override fun onUnityAdsShowFailure(id: String?, error: UnityAds.UnityAdsShowError?, message: String?) {
                            runOnMain {
                                _unityInterstitialReady.value = false
                                val errCode = error?.name.orEmpty()
                                val errMsg = message.orEmpty()
                                coordinator.onLoadFailed(slotKey, errCode, errMsg)
                                updateUnityStatus(
                                    status = AdRuntimeStatus.FAILED,
                                    format = AdFormatType.INTERSTITIAL,
                                    placement = placementTag,
                                    errorCode = errCode,
                                    errorMessage = errMsg,
                                    testMode = testMode,
                                    nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey)
                                )
                                recordAnalytics(
                                    AdNetworkType.UNITY,
                                    AdFormatType.INTERSTITIAL,
                                    placementTag,
                                    AdAnalyticsEventType.FAILURE,
                                    placementId,
                                    errCode,
                                    errMsg
                                )
                                finish(false)
                            }
                        }
                        override fun onUnityAdsShowStart(id: String?) {
                            recordAnalytics(AdNetworkType.UNITY, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.IMPRESSION, placementId)
                        }
                        override fun onUnityAdsShowClick(id: String?) {}
                        override fun onUnityAdsShowComplete(id: String?, state: UnityAds.UnityAdsShowCompletionState?) {
                            runOnMain {
                                _unityInterstitialReady.value = false
                                coordinator.onAdDismissed(slotKey, AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS)
                                updateUnityStatus(AdRuntimeStatus.READY, AdFormatType.INTERSTITIAL, placementTag, testMode = testMode)
                                finish(true)
                            }
                        }
                    }
                )
            }
        }
        if (UnityAds.isInitialized &&
            _unityInterstitialReady.value &&
            lastUnityInterstitialPlacement == placementId &&
            initializedUnityTestMode == testMode
        ) {
            presentReady()
            return
        }
        if (coordinator.canStartLoad(slotKey, AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS, maxAutoRetries = 3) != LoadGateDecision.Allowed) {
            finish(false)
            return
        }
        val timeoutRunnable = Runnable { finish(false) }
        mainHandler.postDelayed(timeoutRunnable, timeoutMs)
        ensureUnityInitialized(
            gameId = gameId,
            testMode = testMode,
            onInitialized = {
                if (doneGuard.get()) return@ensureUnityInitialized
                lastUnityInterstitialPlacement = placementId
                coordinator.onLoadStarted(slotKey)
                updateUnityStatus(AdRuntimeStatus.LOADING, AdFormatType.INTERSTITIAL, placementTag, testMode = testMode)
                recordAnalytics(AdNetworkType.UNITY, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.REQUEST, placementId)
                UnityAds.load(
                    placementId,
                    object : IUnityAdsLoadListener {
                        override fun onUnityAdsAdLoaded(id: String?) {
                            runOnMain {
                                mainHandler.removeCallbacks(timeoutRunnable)
                                coordinator.onLoadSucceeded(slotKey)
                                _unityInterstitialReady.value = true
                                updateUnityStatus(AdRuntimeStatus.LOADED, AdFormatType.INTERSTITIAL, placementTag, testMode = testMode)
                                recordAnalytics(AdNetworkType.UNITY, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.LOAD, placementId)
                                if (!doneGuard.get()) {
                                    presentReady()
                                }
                            }
                        }

                        override fun onUnityAdsFailedToLoad(id: String?, error: UnityAds.UnityAdsLoadError?, message: String?) {
                            runOnMain {
                                mainHandler.removeCallbacks(timeoutRunnable)
                                _unityInterstitialReady.value = false
                                val errCode = error?.name.orEmpty()
                                val errMsg = message.orEmpty()
                                val isNoFill = AdLoadCoordinator.isUnityNoFill(errCode, errMsg)
                                coordinator.onLoadFailed(slotKey, errCode, errMsg, isNoFill = isNoFill)
                                updateUnityStatus(
                                    status = if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED,
                                    format = AdFormatType.INTERSTITIAL,
                                    placement = placementTag,
                                    errorCode = errCode,
                                    errorMessage = errMsg,
                                    testMode = testMode,
                                    nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey)
                                )
                                recordAnalytics(
                                    AdNetworkType.UNITY,
                                    AdFormatType.INTERSTITIAL,
                                    placementTag,
                                    AdAnalyticsEventType.FAILURE,
                                    placementId,
                                    errCode,
                                    errMsg
                                )
                                finish(false)
                            }
                        }
                    }
                )
            },
            onConflict = {
                mainHandler.removeCallbacks(timeoutRunnable)
                finish(false)
            }
        )
    }

    fun showInterstitialIfReady(
        activity: Activity,
        settings: AdMobSettingsPayload,
        placementEnabled: Boolean = settings.interstitialEnabled,
        placementTag: String = "interstitial",
        userRemoveAdsUnlocked: Boolean = false,
        onClosed: () -> Unit = {}
    ) {
        val normalizedKey = AdMobSettingsPayload.normalizePlacementKey(placementTag)
        val closedGuard = AtomicBoolean(false)
        val notifyClosed: () -> Unit = {
            if (closedGuard.compareAndSet(false, true)) {
                runOnMain { onClosed() }
            }
        }
        if (!placementEnabled || !context.isNetworkAvailable()) {
            notifyClosed()
            return
        }
        val now = System.currentTimeMillis()
        if (isPlacementInterstitialCooldownActive(settings, normalizedKey, now)) {
            notifyClosed()
            return
        }

        val candidates = AdsWaterfallPolicy.resolvePlacementCandidates(
            placementKey = normalizedKey,
            settings = settings,
            formatOverride = AdFormatType.INTERSTITIAL,
            isCashRewardPlacement = false,
            userRemoveAdsUnlocked = userRemoveAdsUnlocked,
            forceTestMode = BuildConfig.DEBUG
        )
        if (candidates.isEmpty()) {
            notifyClosed()
            return
        }

        for (candidate in candidates) {
            when (candidate.network) {
                AdNetworkType.ADMOB -> {
                    if (adMobManager.hasInterstitialReady(candidate.unitId, candidate.useTestMode)) {
                        markInterstitialShown(normalizedKey, now)
                        adMobManager.showInterstitialIfReady(
                            activity = activity,
                            configuredUnitId = candidate.unitId,
                            useTestIds = candidate.useTestMode,
                            placementTag = normalizedKey,
                            onClosed = notifyClosed
                        )
                        return
                    } else {
                        adMobManager.loadInterstitialAd(candidate.unitId, candidate.useTestMode, normalizedKey)
                    }
                }
                AdNetworkType.META -> {
                    val metaUnit = candidate.unitId.trim()
                    if (metaAdapter.isInterstitialReady(metaUnit)) {
                        markInterstitialShown(normalizedKey, now)
                        val shown = metaAdapter.showInterstitialIfReady(
                            placementId = metaUnit,
                            testMode = candidate.useTestMode,
                            placementTag = normalizedKey,
                            onClosed = notifyClosed
                        )
                        if (shown) return
                    } else if (metaUnit.isNotBlank()) {
                        metaAdapter.loadInterstitial(metaUnit, candidate.useTestMode, normalizedKey)
                    }
                }
                AdNetworkType.UNITY -> {
                    val unityTest = candidate.useTestMode
                    val placement = candidate.unitId.trim()
                    if (placement.isNotBlank()) {
                        val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.UNITY, AdFormatType.INTERSTITIAL, placement)
                        if (!hasUnityModeConflict(settings.unityGameId, unityTest) &&
                            UnityAds.isInitialized &&
                            _unityInterstitialReady.value &&
                            lastUnityInterstitialPlacement == placement &&
                            initializedUnityTestMode == unityTest
                        ) {
                            markInterstitialShown(normalizedKey, now)
                            _unityInterstitialReady.value = false
                            coordinator.onAdShown(slotKey)
                            updateUnityStatus(AdRuntimeStatus.SHOWING, AdFormatType.INTERSTITIAL, normalizedKey, testMode = unityTest)
                            UnityAds.show(
                                activity,
                                placement,
                                UnityAdsShowOptions(),
                                object : IUnityAdsShowListener {
                                    override fun onUnityAdsShowFailure(id: String?, error: UnityAds.UnityAdsShowError?, message: String?) {
                                        runOnMain {
                                            _unityInterstitialReady.value = false
                                            val errCode = error?.name.orEmpty()
                                            val errMsg = message.orEmpty()
                                            coordinator.onLoadFailed(slotKey, errCode, errMsg)
                                            updateUnityStatus(
                                                status = AdRuntimeStatus.FAILED,
                                                format = AdFormatType.INTERSTITIAL,
                                                placement = normalizedKey,
                                                errorCode = errCode,
                                                errorMessage = errMsg,
                                                testMode = unityTest,
                                                nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey)
                                            )
                                            recordAnalytics(
                                                AdNetworkType.UNITY,
                                                AdFormatType.INTERSTITIAL,
                                                normalizedKey,
                                                AdAnalyticsEventType.FAILURE,
                                                placement,
                                                errCode,
                                                errMsg
                                            )
                                            notifyClosed()
                                        }
                                    }
                                    override fun onUnityAdsShowStart(id: String?) {
                                        recordAnalytics(AdNetworkType.UNITY, AdFormatType.INTERSTITIAL, normalizedKey, AdAnalyticsEventType.IMPRESSION, placement)
                                    }
                                    override fun onUnityAdsShowClick(id: String?) {}
                                    override fun onUnityAdsShowComplete(id: String?, state: UnityAds.UnityAdsShowCompletionState?) {
                                        runOnMain {
                                            _unityInterstitialReady.value = false
                                            coordinator.onAdDismissed(slotKey, AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS)
                                            updateUnityStatus(AdRuntimeStatus.READY, AdFormatType.INTERSTITIAL, normalizedKey, testMode = unityTest)
                                            notifyClosed()
                                        }
                                    }
                                }
                            )
                            return
                        } else if (!hasUnityModeConflict(settings.unityGameId, unityTest)) {
                            ensureUnityInitialized(
                                gameId = settings.unityGameId,
                                testMode = unityTest,
                                onInitialized = { loadUnityInterstitial(placement, forceReload = false, placementTag = normalizedKey) }
                            )
                        }
                    }
                }
            }
        }
        notifyClosed()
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
 * Lifecycle-safe multi-network Banner Ad slot supporting Google AdMob, Unity Ads,
 * and Meta Audience Network with automatic waterfall fallback if the primary fails.
 */
@Composable
fun ArenaBannerAdSlot(
    settings: AdMobSettingsPayload,
    unifiedAdsManager: UnifiedAdsManager,
    placementTag: String,
    userRemoveAdsUnlocked: Boolean = false,
    modifier: Modifier = Modifier
) {
    val candidates = remember(
        placementTag,
        settings.adsEnabled,
        settings.bannerEnabled,
        settings.homeBannerEnabled,
        settings.earnBannerEnabled,
        settings.admobEnabled,
        settings.admobTestMode,
        settings.bannerUnitId,
        settings.unityEnabled,
        settings.unityTestMode,
        settings.unityGameId,
        settings.unityBannerPlacement,
        settings.metaEnabled,
        settings.metaTestMode,
        settings.metaPlacementBanner,
        settings.fallbackEnabled,
        settings.priorityOrder,
        settings.placementConfigs[AdMobSettingsPayload.normalizePlacementKey(placementTag)],
        userRemoveAdsUnlocked
    ) {
        AdsWaterfallPolicy.resolvePlacementCandidates(
            placementKey = placementTag,
            settings = settings,
            formatOverride = AdFormatType.BANNER,
            isCashRewardPlacement = false,
            userRemoveAdsUnlocked = userRemoveAdsUnlocked,
            forceTestMode = BuildConfig.DEBUG
        )
    }
    if (candidates.isEmpty()) return

    val context = LocalContext.current
    if (!context.isNetworkAvailable()) return

    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current

    val candidateListKey = remember(placementTag, candidates) {
        candidates.joinToString("|") { "${it.network.name}:${it.format.name}:${it.unitId}:${it.useTestMode}" }
    }
    var attemptIndex by remember(candidateListKey) { mutableIntStateOf(0) }
    val activeCandidate = candidates.getOrNull(attemptIndex) ?: return
    val activeNetwork = activeCandidate.network
    val stableSlotKey = "${placementTag}|${activeNetwork.name}|${activeCandidate.unitId}|${activeCandidate.useTestMode}"

    var bannerLoaded by remember(stableSlotKey) { mutableStateOf(false) }
    var bannerFailed by remember(stableSlotKey) { mutableStateOf(false) }

    val advanceOrCollapse: () -> Unit = {
        if (attemptIndex + 1 < candidates.size) {
            attemptIndex += 1
        } else {
            bannerLoaded = false
            bannerFailed = true
        }
    }

    val containerHeight = if (bannerFailed && !bannerLoaded) 0.dp else 56.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(containerHeight),
        contentAlignment = Alignment.Center
    ) {
        val bucketedWidthDp = AdIdSafetyPolicy.bucketWidthDp(maxWidth.value.toInt())
        val admobBannerSize = remember(bucketedWidthDp) {
            AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, bucketedWidthDp)
        }
        val admobTest = activeCandidate.useTestMode
        val admobUnit = remember(activeCandidate.unitId, admobTest) {
            unifiedAdsManager.adMobManager.resolveBannerUnitId(activeCandidate.unitId, admobTest)
        }
        val unityTest = activeCandidate.useTestMode
        val unityPlacement = remember(activeCandidate.unitId) { activeCandidate.unitId.trim() }
        val unityGameId = remember(settings.unityGameId) {
            settings.unityGameId.trim().ifBlank { UnifiedAdsManager.DEFAULT_UNITY_GAME_ID }
        }
        val metaTest = activeCandidate.useTestMode
        val metaUnit = remember(activeCandidate.unitId) { activeCandidate.unitId.trim() }

        val hostContainer = remember(stableSlotKey, bucketedWidthDp) {
            FrameLayout(context)
        }
        var activeAdMobView by remember(stableSlotKey, bucketedWidthDp) { mutableStateOf<AdView?>(null) }
        var activeUnityView by remember(stableSlotKey) { mutableStateOf<BannerView?>(null) }
        var activeMetaView by remember(stableSlotKey) { mutableStateOf<com.facebook.ads.AdView?>(null) }

        DisposableEffect(lifecycleOwner, activeAdMobView) {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                when (event) {
                    androidx.lifecycle.Lifecycle.Event.ON_RESUME -> activeAdMobView?.resume()
                    androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> activeAdMobView?.pause()
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        DisposableEffect(stableSlotKey, admobBannerSize, unityGameId) {
            bannerLoaded = false
            bannerFailed = false
            var disposed = false

            when (activeNetwork) {
                AdNetworkType.ADMOB -> {
                    val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.ADMOB, AdFormatType.BANNER, "$placementTag:$admobUnit")
                    if (admobUnit.isBlank() || unifiedAdsManager.coordinator.canStartLoad(slotKey, AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS, maxAutoRetries = 3) != LoadGateDecision.Allowed) {
                        advanceOrCollapse()
                    } else {
                        unifiedAdsManager.coordinator.onLoadStarted(slotKey)
                        unifiedAdsManager.adMobManager.reportSlotStatus(AdFormatType.BANNER, placementTag, AdRuntimeStatus.LOADING, testMode = admobTest)
                        unifiedAdsManager.recordAnalytics(
                            AdNetworkType.ADMOB, AdFormatType.BANNER, placementTag, AdAnalyticsEventType.REQUEST, admobUnit
                        )
                        val adView = AdView(context).apply {
                            setAdSize(admobBannerSize)
                            adUnitId = admobUnit
                            adListener = object : AdListener() {
                                override fun onAdLoaded() {
                                    if (disposed) return
                                    unifiedAdsManager.coordinator.onLoadSucceeded(slotKey)
                                    unifiedAdsManager.adMobManager.reportSlotStatus(AdFormatType.BANNER, placementTag, AdRuntimeStatus.LOADED, testMode = admobTest)
                                    bannerLoaded = true
                                    bannerFailed = false
                                    unifiedAdsManager.recordAnalytics(
                                        AdNetworkType.ADMOB, AdFormatType.BANNER, placementTag, AdAnalyticsEventType.LOAD, admobUnit
                                    )
                                }

                                override fun onAdImpression() {
                                    if (disposed) return
                                    unifiedAdsManager.adMobManager.reportSlotStatus(AdFormatType.BANNER, placementTag, AdRuntimeStatus.SHOWING, testMode = admobTest)
                                    unifiedAdsManager.recordAnalytics(
                                        AdNetworkType.ADMOB, AdFormatType.BANNER, placementTag, AdAnalyticsEventType.IMPRESSION, admobUnit
                                    )
                                }

                                override fun onAdFailedToLoad(error: LoadAdError) {
                                    if (disposed) return
                                    val isNoFill = AdLoadCoordinator.isAdMobNoFill(error.code)
                                    unifiedAdsManager.coordinator.onLoadFailed(slotKey, error.code.toString(), error.message, isNoFill = isNoFill)
                                    unifiedAdsManager.adMobManager.reportSlotStatus(
                                        AdFormatType.BANNER, placementTag,
                                        if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED,
                                        error.code.toString(), error.message, admobTest
                                    )
                                    unifiedAdsManager.recordAnalytics(
                                        AdNetworkType.ADMOB, AdFormatType.BANNER, placementTag, AdAnalyticsEventType.FAILURE,
                                        admobUnit, error.code.toString(), error.message
                                    )
                                    advanceOrCollapse()
                                }
                            }
                        }
                        activeAdMobView = adView
                        hostContainer.removeAllViews()
                        hostContainer.addView(
                            adView,
                            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
                        )
                        hostContainer.post {
                            if (!disposed) {
                                adView.loadAd(AdRequest.Builder().build())
                                if (lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                                    adView.resume()
                                }
                            }
                        }
                    }
                }

                AdNetworkType.UNITY -> {
                    val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.UNITY, AdFormatType.BANNER, "$placementTag:$unityPlacement")
                    if (activity == null || unityPlacement.isBlank() ||
                        unifiedAdsManager.hasUnityModeConflict(unityGameId, unityTest) ||
                        unifiedAdsManager.coordinator.canStartLoad(slotKey, AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS, maxAutoRetries = 3) != LoadGateDecision.Allowed
                    ) {
                        advanceOrCollapse()
                    } else {
                        unifiedAdsManager.ensureUnityInitialized(
                            gameId = unityGameId,
                            testMode = unityTest,
                            onInitialized = {
                                if (disposed) return@ensureUnityInitialized
                                activity.runOnUiThread {
                                    if (disposed) return@runOnUiThread
                                    unifiedAdsManager.coordinator.onLoadStarted(slotKey)
                                    unifiedAdsManager.updateUnityStatus(AdRuntimeStatus.LOADING, AdFormatType.BANNER, placementTag, testMode = unityTest)
                                    unifiedAdsManager.recordAnalytics(
                                        AdNetworkType.UNITY, AdFormatType.BANNER, placementTag, AdAnalyticsEventType.REQUEST, unityPlacement
                                    )
                                    val banner = BannerView(activity, unityPlacement, UnityBannerSize(320, 50)).apply {
                                        listener = object : BannerView.IListener {
                                            override fun onBannerLoaded(view: BannerView) {
                                                activity.runOnUiThread {
                                                    if (!disposed) {
                                                        unifiedAdsManager.coordinator.onLoadSucceeded(slotKey)
                                                        unifiedAdsManager.updateUnityStatus(AdRuntimeStatus.LOADED, AdFormatType.BANNER, placementTag, testMode = unityTest)
                                                        bannerLoaded = true
                                                        bannerFailed = false
                                                        unifiedAdsManager.recordAnalytics(
                                                            AdNetworkType.UNITY, AdFormatType.BANNER, placementTag, AdAnalyticsEventType.LOAD, unityPlacement
                                                        )
                                                    }
                                                }
                                            }
                                            override fun onBannerShown(view: BannerView) {
                                                activity.runOnUiThread {
                                                    unifiedAdsManager.updateUnityStatus(AdRuntimeStatus.SHOWING, AdFormatType.BANNER, placementTag, testMode = unityTest)
                                                    unifiedAdsManager.recordAnalytics(
                                                        AdNetworkType.UNITY, AdFormatType.BANNER, placementTag, AdAnalyticsEventType.IMPRESSION, unityPlacement
                                                    )
                                                }
                                            }
                                            override fun onBannerClick(view: BannerView) {}
                                            override fun onBannerFailedToLoad(view: BannerView, errorInfo: BannerErrorInfo) {
                                                activity.runOnUiThread {
                                                    if (!disposed) {
                                                        val code = errorInfo.errorCode.name
                                                        val msg = errorInfo.errorMessage.orEmpty()
                                                        val isNoFill = AdLoadCoordinator.isUnityNoFill(code, msg)
                                                        unifiedAdsManager.coordinator.onLoadFailed(slotKey, code, msg, isNoFill = isNoFill)
                                                        unifiedAdsManager.updateUnityStatus(
                                                            status = if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED,
                                                            format = AdFormatType.BANNER,
                                                            placement = placementTag,
                                                            errorCode = code,
                                                            errorMessage = msg,
                                                            testMode = unityTest,
                                                            nextRetryAtMillis = unifiedAdsManager.coordinator.nextAllowedLoadAtMs(slotKey)
                                                        )
                                                        unifiedAdsManager.recordAnalytics(
                                                            AdNetworkType.UNITY, AdFormatType.BANNER, placementTag, AdAnalyticsEventType.FAILURE,
                                                            unityPlacement, code, msg
                                                        )
                                                        advanceOrCollapse()
                                                    }
                                                }
                                            }
                                            override fun onBannerLeftApplication(view: BannerView) {}
                                        }
                                    }
                                    activeUnityView = banner
                                    hostContainer.removeAllViews()
                                    hostContainer.addView(
                                        banner,
                                        FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
                                    )
                                    hostContainer.post { if (!disposed) banner.load() }
                                }
                            },
                            onConflict = {
                                activity.runOnUiThread { if (!disposed) advanceOrCollapse() }
                            }
                        )
                    }
                }

                AdNetworkType.META -> {
                    val metaBanner = unifiedAdsManager.metaAdapter.createBannerAdView(
                        placementId = metaUnit,
                        testMode = metaTest,
                        placementTag = placementTag,
                        onLoaded = {
                            if (!disposed) {
                                bannerLoaded = true
                                bannerFailed = false
                            }
                        },
                        onFailed = {
                            if (!disposed) {
                                advanceOrCollapse()
                            }
                        }
                    )
                    if (metaBanner == null) {
                        advanceOrCollapse()
                    } else {
                        activeMetaView = metaBanner
                        hostContainer.removeAllViews()
                        hostContainer.addView(
                            metaBanner,
                            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
                        )
                    }
                }
            }

            onDispose {
                disposed = true
                activeAdMobView?.let { v ->
                    v.adListener = object : AdListener() {}
                    v.pause()
                    (v.parent as? ViewGroup)?.removeView(v)
                    v.destroy()
                }
                activeAdMobView = null
                activeUnityView?.let { u ->
                    u.listener = null
                    (u.parent as? ViewGroup)?.removeView(u)
                    u.destroy()
                }
                activeUnityView = null
                activeMetaView?.let { m ->
                    (m.parent as? ViewGroup)?.removeView(m)
                    m.destroy()
                }
                activeMetaView = null
                hostContainer.removeAllViews()
            }
        }

        AndroidView(
            factory = { hostContainer },
            modifier = Modifier
                .fillMaxWidth()
                .height(containerHeight)
        )
    }
}
