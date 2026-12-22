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
import androidx.compose.ui.draw.alpha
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
import com.unity3d.ads.metadata.PlayerMetaData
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

    private val diagnosticsBuffer = AdDiagnosticsBuffer(maxEntries = 40)
    private val _diagnostics = MutableStateFlow<List<AdDiagnosticEntry>>(emptyList())
    val diagnostics: StateFlow<List<AdDiagnosticEntry>> = _diagnostics.asStateFlow()

    fun recordDiagnostic(
        network: AdNetworkType,
        stage: AdDiagnosticStage,
        format: AdFormatType? = null,
        placement: String = "",
        unitId: String = "",
        errorCode: String = "",
        message: String = ""
    ) {
        _diagnostics.value = diagnosticsBuffer.record(
            network = network,
            stage = stage,
            format = format,
            placement = placement,
            unitId = unitId,
            errorCode = errorCode,
            message = message
        )
    }

    fun clearDiagnostics() {
        _diagnostics.value = diagnosticsBuffer.clear()
    }

    val metaAdapter = MetaAudienceNetworkAdapter(
        context = context,
        coordinator = coordinator,
        onAnalytics = { network, format, placement, eventType, unitId, errCode, errMsg ->
            recordAnalytics(network, format, placement, eventType, unitId, errCode, errMsg)
        },
        onDiagnostic = { stage, format, placement, unitId, errCode, msg ->
            recordDiagnostic(AdNetworkType.META, stage, format, placement, unitId, errCode, msg)
        }
    )

    private val _unityRewardedReady = MutableStateFlow(false)
    private val _unityRewardedState = MutableStateFlow<AdLoadState>(AdLoadState.Idle)
    private val _unityInterstitialReady = MutableStateFlow(false)
    private val _unityInitStarted = AtomicBoolean(false)
    private var lastUnityGameId: String = ""
    private var lastUnityTestMode: Boolean? = null
    private var initializedUnityGameId: String? = null
    private var initializedUnityTestMode: Boolean? = null
    private var lastUnityRewardedPlacement: String = ""
    private var lastUnityInterstitialPlacement: String = ""
    private var lastPreloadKey: String = ""
    private var lastAdMobPreloadKey: String = ""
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
        val customClaimData: String? = null,
        val bindS2sMetadata: Boolean = false,
        val onEarnedReward: (network: AdNetworkType, resolvedUnitId: String, claimId: String) -> Unit,
        val onDismissedWithoutReward: () -> Unit,
        val onFailedToShow: (String) -> Unit
    )

    @Volatile
    private var unityS2sVerifiedOnServer: Boolean = false

    fun setUnityS2sVerifiedOnServer(verified: Boolean) {
        unityS2sVerifiedOnServer = verified
    }

    @Volatile
    private var activeRewardedNetwork: AdNetworkType = AdNetworkType.UNITY

    @Volatile
    private var activeRewardedCandidates: List<AdNetworkType> = emptyList()

    @Volatile
    private var activeRewardedPolicyBlockedMessage: String? = null

    private val _rewardedState = MutableStateFlow<AdLoadState>(AdLoadState.Idle)
    val rewardedState: StateFlow<AdLoadState> = _rewardedState.asStateFlow()

    private val _adShowPhase = MutableStateFlow<AdShowPhase>(AdShowPhase.Idle)
    val adShowPhase: StateFlow<AdShowPhase> = _adShowPhase.asStateFlow()

    private fun syncAggregateRewardedState() {
        val candidates = if (activeRewardedCandidates.isNotEmpty()) {
            activeRewardedCandidates
        } else if (activeRewardedPolicyBlockedMessage != null) {
            emptyList()
        } else {
            listOf(activeRewardedNetwork)
        }
        val statesByNetwork = mapOf(
            AdNetworkType.UNITY to _unityRewardedState.value,
            AdNetworkType.ADMOB to adMobManager.rewardedState.value,
            AdNetworkType.META to metaAdapter.rewardedState.value
        )
        _rewardedState.value = AdRewardedStateResolver.resolve(
            candidateNetworks = candidates,
            statesByNetwork = statesByNetwork,
            policyBlockedMessage = activeRewardedPolicyBlockedMessage
        )
    }

    init {
        adMobManager.setDiagnosticListener { stage, format, placement, unitId, errCode, msg ->
            recordDiagnostic(AdNetworkType.ADMOB, stage, format, placement, unitId, errCode, msg)
        }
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
            adMobManager.rewardedState.collect { syncAggregateRewardedState() }
        }
        scope.launch {
            metaAdapter.rewardedState.collect { syncAggregateRewardedState() }
        }
        scope.launch {
            _unityRewardedState.collect { syncAggregateRewardedState() }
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
            recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.INIT, null, "sdk", resolvedGameId, message = "Initializing (testMode=$effectiveTestMode)")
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
                                recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.INIT, null, "sdk", resolvedGameId, message = "Ready (testMode=$effectiveTestMode)")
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
                                val code = error?.name ?: "INIT_FAIL"
                                val detail = message ?: error?.name ?: "Unity init failed"
                                updateUnityStatus(
                                    status = AdRuntimeStatus.FAILED,
                                    errorCode = code,
                                    errorMessage = detail,
                                    testMode = effectiveTestMode
                                )
                                recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.FAILED, null, "sdk", resolvedGameId, code, detail)
                                _unityRewardedState.value = AdLoadState.Failed(detail)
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
                val errMsg = e.message ?: "Unity init error"
                updateUnityStatus(
                    status = AdRuntimeStatus.FAILED,
                    errorCode = "INIT_EXC",
                    errorMessage = errMsg,
                    testMode = effectiveTestMode
                )
                recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.FAILED, null, "sdk", resolvedGameId, "INIT_EXC", errMsg)
                _unityRewardedState.value = AdLoadState.Failed(errMsg)
                failPendingUnityShow("Unity Ads init error: $errMsg")
                Log.w(TAG, "Unity Ads init exception: $errMsg")
            }
        }
    }

    fun preloadConfiguredAds(
        settings: AdMobSettingsPayload,
        userRemoveAdsUnlocked: Boolean = false,
        userId: String = ""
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
            settings.fallbackEnabled,
            settings.placementConfigs[com.example.data.model.AdPlacementKeys.WATCH_AD]?.toString().orEmpty(),
            userRemoveAdsUnlocked
        ).joinToString("|")
        val configChanged = lastPreloadKey != preloadKey
        lastPreloadKey = preloadKey

        val admobPreloadKey = listOf(
            settings.admobTestMode,
            settings.rewardedUnitId,
            settings.interstitialUnitId
        ).joinToString("|")
        val admobConfigChanged = lastAdMobPreloadKey.isNotEmpty() && lastAdMobPreloadKey != admobPreloadKey
        lastAdMobPreloadKey = admobPreloadKey

        val order = settings.resolvedPriorityOrder()
        val preferredWatchNet = settings.placementConfigFor(com.example.data.model.AdPlacementKeys.WATCH_AD).networkEnum()
        activeRewardedNetwork = when {
            !settings.fallbackEnabled -> preferredWatchNet
            settings.isNetworkEnabled(preferredWatchNet) -> preferredWatchNet
            else -> order.firstOrNull { settings.isNetworkEnabled(it) } ?: preferredWatchNet
        }
        val watchResolution = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = com.example.data.model.AdPlacementKeys.WATCH_AD,
            settings = settings,
            formatOverride = AdFormatType.REWARDED,
            isCashRewardPlacement = true,
            userRemoveAdsUnlocked = false,
            forceTestMode = BuildConfig.DEBUG,
            unityS2sVerified = unityS2sVerifiedOnServer
        )
        val eligibleRewarded = watchResolution.candidates.map { it.network }.distinct()
        activeRewardedCandidates = eligibleRewarded
        activeRewardedPolicyBlockedMessage = if (settings.rewardedEnabled && eligibleRewarded.isEmpty()) {
            watchResolution.message.ifBlank {
                "No eligible rewarded ad network is configured."
            }
        } else {
            null
        }
        syncAggregateRewardedState()

        val forceDebugTest = BuildConfig.DEBUG
        networkTestModeMap[AdNetworkType.UNITY] = forceDebugTest || settings.isNetworkTestMode(AdNetworkType.UNITY)
        networkTestModeMap[AdNetworkType.ADMOB] = forceDebugTest || settings.isNetworkTestMode(AdNetworkType.ADMOB)
        networkTestModeMap[AdNetworkType.META] = forceDebugTest || settings.isNetworkTestMode(AdNetworkType.META)

        val unityPolicyBlocked = settings.unityEnabled && !settings.isCashRewardPolicyApproved(AdNetworkType.UNITY)
        val admobPolicyBlocked = settings.admobEnabled && !settings.isCashRewardPolicyApproved(AdNetworkType.ADMOB)
        val metaPolicyBlocked = settings.metaEnabled && !settings.isCashRewardPolicyApproved(AdNetworkType.META)
        setRewardedPolicyBlocked(AdNetworkType.UNITY, unityPolicyBlocked)
        setRewardedPolicyBlocked(AdNetworkType.ADMOB, admobPolicyBlocked)
        setRewardedPolicyBlocked(AdNetworkType.META, metaPolicyBlocked)

        if (configChanged && settings.rewardedEnabled) {
            if (unityPolicyBlocked) {
                recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.POLICY, AdFormatType.REWARDED, "preload", settings.unityRewardedPlacement, "PROVIDER_POLICY_RESTRICTED", "Unity SDK playback enabled; reward payouts stay off until approved/verified")
            }
            if (admobPolicyBlocked) {
                recordDiagnostic(AdNetworkType.ADMOB, AdDiagnosticStage.POLICY, AdFormatType.REWARDED, "preload", settings.rewardedUnitId, "PROVIDER_POLICY_RESTRICTED", "AdMob rewarded eligibility toggle OFF in Admin Panel")
            }
            if (metaPolicyBlocked) {
                recordDiagnostic(AdNetworkType.META, AdDiagnosticStage.POLICY, AdFormatType.REWARDED, "preload", settings.metaPlacementRewarded, "PROVIDER_POLICY_RESTRICTED", "Meta rewarded eligibility toggle OFF in Admin Panel")
            }
        }

        if (settings.unityEnabled) {
            val unityTest = networkTestModeMap[AdNetworkType.UNITY] ?: true
            if (hasUnityModeConflict(settings.unityGameId, unityTest)) {
                clearUnityPendingAndReady()
                updateUnityStatus(AdRuntimeStatus.FAILED, errorCode = "MODE_CONFLICT", errorMessage = "Restart app to switch Unity mode", testMode = unityTest)
                recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.FAILED, null, "sdk", settings.unityGameId, "MODE_CONFLICT", "Restart app to switch Unity mode")
            } else {
                ensureUnityInitialized(
                    gameId = settings.unityGameId,
                    testMode = unityTest,
                    onInitialized = {
                        // Unity Rewarded Ads preload normally via official Unity Ads SDK without requiring S2S callbacks.
                        if (settings.rewardedEnabled && settings.unityRewardedPlacement.isNotBlank()) {
                            loadUnityRewarded(settings.unityRewardedPlacement, forceReload = false)
                        }
                        if (settings.interstitialEnabled && !userRemoveAdsUnlocked) {
                            loadUnityInterstitial(settings.unityInterstitialPlacement, forceReload = false)
                        }
                    },
                    onConflict = { msg ->
                        updateUnityStatus(AdRuntimeStatus.FAILED, errorCode = "MODE_CONFLICT", errorMessage = msg.take(60), testMode = unityTest)
                        _unityRewardedState.value = AdLoadState.Failed(msg)
                    }
                )
            }
        } else {
            clearUnityPendingAndReady()
            _unityRewardedState.value = AdLoadState.Idle
            updateUnityStatus(AdRuntimeStatus.DISABLED)
        }

        if (settings.admobEnabled) {
            val admobTest = networkTestModeMap[AdNetworkType.ADMOB] ?: true
            if (admobConfigChanged) {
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
                    forceReload = false,
                    userId = userId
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
        isCashRewardPlacement: Boolean = true,
        userId: String = ""
    ) {
        if (!settings.adsEnabled) {
            activeRewardedCandidates = emptyList()
            activeRewardedPolicyBlockedMessage = "Rewarded Ads are currently disabled."
            syncAggregateRewardedState()
            return
        }
        val resolution = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = placementTag,
            settings = settings,
            formatOverride = AdFormatType.REWARDED,
            isCashRewardPlacement = isCashRewardPlacement,
            verifiedOnly = placementTag == "task_claim",
            userRemoveAdsUnlocked = false,
            forceTestMode = BuildConfig.DEBUG,
            unityS2sVerified = unityS2sVerifiedOnServer
        )
        val candidates = resolution.candidates
        if (candidates.isEmpty()) {
            val diagCode = resolution.diagnosticCode?.name ?: "NO_ELIGIBLE_NETWORK"
            val policyMsg = resolution.message.ifBlank {
                "No eligible ad network configured for this placement."
            }
            activeRewardedCandidates = emptyList()
            activeRewardedPolicyBlockedMessage = policyMsg
            recordDiagnostic(
                network = settings.placementConfigFor(placementTag).networkEnum(),
                stage = AdDiagnosticStage.POLICY,
                format = AdFormatType.REWARDED,
                placement = placementTag,
                errorCode = diagCode,
                message = policyMsg
            )
            syncAggregateRewardedState()
            return
        }
        activeRewardedNetwork = candidates.first().network
        activeRewardedCandidates = candidates.map { it.network }.distinct()
        activeRewardedPolicyBlockedMessage = null
        syncAggregateRewardedState()
        candidates.forEach { candidate ->
            when (candidate.network) {
                AdNetworkType.UNITY -> {
                    val placement = candidate.unitId.trim()
                    if (placement.isNotBlank() && !hasUnityModeConflict(settings.unityGameId, candidate.useTestMode)) {
                        ensureUnityInitialized(
                            gameId = settings.unityGameId,
                            testMode = candidate.useTestMode,
                            onInitialized = {
                                loadUnityRewarded(placement, forceReload = forceReload, placementTag = placementTag, manualRetry = forceReload)
                            }
                        )
                    }
                }
                AdNetworkType.ADMOB -> {
                    adMobManager.loadRewardedAd(
                        configuredUnitId = candidate.unitId,
                        forceReload = forceReload,
                        useTestIds = candidate.useTestMode,
                        placementTag = placementTag,
                        manualRetry = forceReload
                    )
                }
                AdNetworkType.META -> {
                    metaAdapter.loadRewardedAd(
                        placementId = candidate.unitId,
                        testMode = candidate.useTestMode,
                        placementTag = placementTag,
                        forceReload = forceReload,
                        manualRetry = forceReload,
                        userId = userId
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
            customClaimData = pending.customClaimData,
            bindS2sMetadata = pending.bindS2sMetadata,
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
        placementTag: String = "watch_ad",
        manualRetry: Boolean = false
    ) {
        val placement = placementId.trim()
        if (placement.isEmpty()) {
            val msg = "Unity Rewarded Placement ID is not configured."
            _unityRewardedState.value = AdLoadState.Failed(msg)
            updateUnityStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "NO_ID", msg)
            recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.FAILED, AdFormatType.REWARDED, placementTag, "", "NO_ID", msg)
            failPendingUnityShow(msg)
            return
        }
        val placementChanged = lastUnityRewardedPlacement != placement
        if (!forceReload && !placementChanged && _unityRewardedReady.value) {
            updateUnityStatus(AdRuntimeStatus.LOADED, AdFormatType.REWARDED, placementTag)
            _unityRewardedState.value = AdLoadState.Ready
            consumePendingUnityShow(placement)
            return
        }
        if (!context.isNetworkAvailable()) {
            val offline = "No internet connection available for ads."
            _unityRewardedState.value = AdLoadState.Failed(offline)
            updateUnityStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "NO_NET", offline)
            recordAnalytics(AdNetworkType.UNITY, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, placement, "NO_NET", offline)
            recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.FAILED, AdFormatType.REWARDED, placementTag, placement, "NO_NET", offline)
            failPendingUnityShow(offline)
            return
        }
        val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.UNITY, AdFormatType.REWARDED, placement)
        val gate = coordinator.canStartLoad(
            key = slotKey,
            minReloadIntervalMs = AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS,
            ignoreCooldown = forceReload || manualRetry
        )
        when (gate) {
            LoadGateDecision.BlockedInFlight -> {
                Log.d(TAG, "Unity rewarded already in-flight ($placement)")
                recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.COOLDOWN, AdFormatType.REWARDED, placementTag, placement, "IN_FLIGHT", "Already loading")
                return
            }
            is LoadGateDecision.BlockedBackoff,
            is LoadGateDecision.BlockedCooldown,
            is LoadGateDecision.BlockedMaxRetries -> {
                val msg = AdRewardedStateResolver.formatWaitMessage(gate, "Unity")
                Log.d(TAG, "Unity rewarded load skipped ($placement): $msg")
                _unityRewardedState.value = AdLoadState.Failed(msg)
                recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.COOLDOWN, AdFormatType.REWARDED, placementTag, placement, "WAIT", msg)
                failPendingUnityShow(msg)
                return
            }
            LoadGateDecision.Allowed -> Unit
        }

        lastUnityRewardedPlacement = placement
        _unityRewardedReady.value = false
        coordinator.onLoadStarted(slotKey)
        updateUnityStatus(AdRuntimeStatus.LOADING, AdFormatType.REWARDED, placementTag)
        _unityRewardedState.value = AdLoadState.Loading
        recordAnalytics(AdNetworkType.UNITY, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.REQUEST, placement)
        recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.REQUEST, AdFormatType.REWARDED, placementTag, placement, message = "Requesting Unity rewarded (test=${initializedUnityTestMode ?: BuildConfig.DEBUG})")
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
                        recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.LOADED, AdFormatType.REWARDED, placementTag, placement, message = "Loaded")
                        _unityRewardedState.value = AdLoadState.Ready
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
                        recordDiagnostic(
                            AdNetworkType.UNITY,
                            if (isNoFill) AdDiagnosticStage.NO_FILL else AdDiagnosticStage.FAILED,
                            AdFormatType.REWARDED,
                            placementTag,
                            placement,
                            code,
                            detail
                        )
                        _unityRewardedState.value = AdLoadState.Failed(detail)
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
        val resolution = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = placementTag,
            settings = settings,
            formatOverride = AdFormatType.REWARDED,
            isCashRewardPlacement = isCashRewardPlacement,
            verifiedOnly = requireVerifiedSsv,
            userRemoveAdsUnlocked = false,
            forceTestMode = BuildConfig.DEBUG,
            unityS2sVerified = unityS2sVerifiedOnServer
        )
        val candidates = resolution.candidates
        candidates.forEach { networkTestModeMap[it.network] = it.useTestMode }
        if (candidates.isEmpty()) {
            val diagCode = resolution.diagnosticCode?.name ?: "NO_ELIGIBLE_NETWORK"
            val msg = resolution.message.ifBlank {
                "No eligible ad network configured for this placement."
            }
            recordDiagnostic(
                network = settings.placementConfigFor(placementTag).networkEnum(),
                stage = AdDiagnosticStage.POLICY,
                format = AdFormatType.REWARDED,
                placement = placementTag,
                errorCode = diagCode,
                message = msg
            )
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
                        customClaimData = customClaimData,
                        bindS2sMetadata = true,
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
                        customClaimData = customClaimData,
                        bindS2sMetadata = true,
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
                    recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.SHOW_REQUEST, AdFormatType.REWARDED, placementTag, placement, message = "Waiting for Unity rewarded")
                    ensureUnityInitialized(
                        gameId = settings.unityGameId,
                        testMode = testMode,
                        onInitialized = {
                            loadUnityRewarded(placement, forceReload = false, placementTag = placementTag, manualRetry = true)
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
        customClaimData: String? = null,
        bindS2sMetadata: Boolean = false,
        onEarnedReward: (network: AdNetworkType, resolvedUnitId: String, claimId: String) -> Unit,
        onDismissedWithoutReward: () -> Unit,
        onFailedToShow: (String) -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) {
            _adShowPhase.value = AdShowPhase.Failed("Unable to open ad while screen is closing.")
            onFailedToShow("Unable to open ad while screen is closing.")
            return
        }
        val safeUid = userId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "user" }.take(64)
        val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val claimId = customClaimData?.trim()?.takeIf { it.isNotEmpty() }
            ?: "ad_unity_${safeUid}_${dateKey}_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        // Bind server-id (sid) strictly for S2S-verified BCP reward claims; game-only playback stays S2S-independent.
        if (bindS2sMetadata) {
            runCatching {
                val playerMeta = PlayerMetaData(context.applicationContext)
                playerMeta.setServerId("${safeUid}__${claimId}")
                playerMeta.commit()
            }.onFailure { err ->
                Log.w(TAG, "Unable to commit Unity PlayerMetaData sid: ${err.message}")
            }
        }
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
                        recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.FAILED, AdFormatType.REWARDED, placementTag, placement, error?.name.orEmpty(), errText)
                        _unityRewardedState.value = AdLoadState.Failed(errText)
                        onFailedToShow(errText)
                    }
                }

                override fun onUnityAdsShowStart(id: String?) {
                    runOnMain {
                        _adShowPhase.value = AdShowPhase.Playing
                        updateUnityStatus(AdRuntimeStatus.SHOWING, AdFormatType.REWARDED, placementTag)
                        recordAnalytics(AdNetworkType.UNITY, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.IMPRESSION, placement)
                        recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.SHOWING, AdFormatType.REWARDED, placementTag, placement, message = "Showing full screen")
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
                        _unityRewardedState.value = AdLoadState.Idle
                        coordinator.onAdDismissed(slotKey, AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS)
                        updateUnityStatus(AdRuntimeStatus.READY, AdFormatType.REWARDED, placementTag)
                        recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.DISMISSED, AdFormatType.REWARDED, placementTag, placement, message = "Complete state=${state?.name}")
                        if (state == UnityAds.UnityAdsShowCompletionState.COMPLETED) {
                            if (completedGuard.compareAndSet(false, true)) {
                                recordAnalytics(AdNetworkType.UNITY, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.COMPLETE, placement)
                                recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.REWARD, AdFormatType.REWARDED, placementTag, placement, message = "Completed")
                                _adShowPhase.value = AdShowPhase.Completed
                                onEarnedReward(AdNetworkType.UNITY, placement, claimId)
                            }
                        } else if (!completedGuard.get()) {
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

    /**
     * Debug-only non-crediting SDK verification helper.
     * Exercises the real SDK load+show pipeline independently of cash-reward policy flags
     * and NEVER credits any wallet, backend endpoint, or user reward.
     */
    fun debugPreviewRewardedAd(
        activity: Activity,
        settings: AdMobSettingsPayload,
        network: AdNetworkType,
        onResult: (String) -> Unit
    ) {
        if (!BuildConfig.DEBUG) return
        if (!context.isNetworkAvailable()) {
            onResult("Offline: connect to internet to test ${network.label}.")
            return
        }
        onResult("Testing ${network.label} rewarded SDK...")
        recordDiagnostic(network, AdDiagnosticStage.SHOW_REQUEST, AdFormatType.REWARDED, "debug_preview", message = "Debug-only non-crediting test")
        when (network) {
            AdNetworkType.ADMOB -> {
                adMobManager.showRewardedAd(
                    activity = activity,
                    userId = "debug_preview",
                    configuredUnitId = settings.rewardedUnitId,
                    useTestIds = true,
                    placementTag = "debug_preview",
                    onEarnedReward = { unitId, _ -> onResult("AdMob OK: completed (${AdIdSafetyPolicy.maskUnitId(unitId)}, no credit)") },
                    onDismissedWithoutReward = { onResult("AdMob OK: closed before completion (no credit)") },
                    onFailedToShow = { err -> onResult("AdMob failed: $err") }
                )
            }
            AdNetworkType.META -> {
                val placement = settings.metaPlacementRewarded.trim()
                if (placement.isEmpty()) {
                    onResult("Meta placement ID is blank in Admin settings.")
                    return
                }
                metaAdapter.showRewardedAd(
                    activity = activity,
                    userId = "debug_preview",
                    placementId = placement,
                    placementTag = "debug_preview",
                    testMode = true,
                    onEarnedReward = { unitId, _ -> onResult("Meta OK: completed (${AdIdSafetyPolicy.maskUnitId(unitId)}, no credit)") },
                    onDismissedWithoutReward = { onResult("Meta OK: closed before completion (no credit)") },
                    onFailedToShow = { err -> onResult("Meta failed: $err") }
                )
            }
            AdNetworkType.UNITY -> {
                val placement = settings.unityRewardedPlacement.trim()
                if (placement.isEmpty()) {
                    onResult("Unity Rewarded Placement ID is blank in Admin settings.")
                    return
                }
                if (hasUnityModeConflict(settings.unityGameId, true)) {
                    onResult(unityModeConflictMessage(true))
                    return
                }
                pendingUnityShowTimeout?.let { mainHandler.removeCallbacks(it) }
                pendingUnityShow = PendingUnityRewardedShow(
                    activityRef = WeakReference(activity),
                    userId = "debug_preview",
                    placement = placement,
                    placementTag = "debug_preview",
                    requestedTestMode = true,
                    onEarnedReward = { _, unitId, _ -> onResult("Unity OK: completed (${AdIdSafetyPolicy.maskUnitId(unitId)}, no credit)") },
                    onDismissedWithoutReward = { onResult("Unity OK: closed before completion (no credit)") },
                    onFailedToShow = { err -> onResult("Unity failed: $err") }
                )
                val timeoutRunnable = Runnable {
                    if (pendingUnityShow != null) failPendingUnityShow("Unity Rewarded Ad timed out.")
                }
                pendingUnityShowTimeout = timeoutRunnable
                mainHandler.postDelayed(timeoutRunnable, 10_000L)
                ensureUnityInitialized(
                    gameId = settings.unityGameId,
                    testMode = true,
                    onInitialized = {
                        loadUnityRewarded(placement, forceReload = false, placementTag = "debug_preview", manualRetry = true)
                    },
                    onConflict = { conflict -> failPendingUnityShow(conflict) }
                )
            }
        }
    }

    /**
     * Plays a Unity Rewarded Ad using the official Unity Ads Android SDK directly,
     * with no dependency on UNITY_S2S_SECRET, PlayerMetaData, or /api/unity/ssv.
     * Callers must NOT grant withdrawable BCP Points from client-only completion.
     */
    fun showUnityRewardedPlayback(
        activity: Activity,
        settings: AdMobSettingsPayload,
        placementTag: String = "unity_playback",
        onCompleted: (resolvedPlacementId: String) -> Unit,
        onDismissedWithoutCompletion: () -> Unit,
        onFailedToShow: (String) -> Unit
    ) {
        if (!settings.adsEnabled || !settings.unityEnabled || !settings.rewardedEnabled) {
            onFailedToShow("Unity Rewarded Ads are disabled in Admin settings.")
            return
        }
        val resolution = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = placementTag,
            settings = settings,
            formatOverride = AdFormatType.REWARDED,
            isCashRewardPlacement = false,
            verifiedOnly = false,
            userRemoveAdsUnlocked = false,
            forceTestMode = BuildConfig.DEBUG
        )
        val unityCandidate = resolution.candidates.firstOrNull { it.network == AdNetworkType.UNITY }
        val placement = (unityCandidate?.unitId ?: settings.unityRewardedPlacement).trim()
        if (placement.isEmpty()) {
            onFailedToShow("Unity Rewarded Placement ID is missing.")
            return
        }
        val useTestMode = unityCandidate?.useTestMode ?: (BuildConfig.DEBUG || settings.isNetworkTestMode(AdNetworkType.UNITY))
        if (!context.isNetworkAvailable()) {
            onFailedToShow("No internet connection available. Connect to internet and retry.")
            return
        }
        if (hasUnityModeConflict(settings.unityGameId, useTestMode)) {
            onFailedToShow(unityModeConflictMessage(useTestMode))
            return
        }
        if (UnityAds.isInitialized &&
            _unityRewardedReady.value &&
            lastUnityRewardedPlacement == placement &&
            initializedUnityTestMode == useTestMode
        ) {
            presentUnityRewarded(
                activity = activity,
                userId = "playback",
                placement = placement,
                placementTag = placementTag,
                onEarnedReward = { _, unitId, _ -> onCompleted(unitId) },
                onDismissedWithoutReward = onDismissedWithoutCompletion,
                onFailedToShow = onFailedToShow
            )
            return
        }
        runOnMain {
            pendingUnityShowTimeout?.let { mainHandler.removeCallbacks(it) }
            pendingUnityShow = PendingUnityRewardedShow(
                activityRef = WeakReference(activity),
                userId = "playback",
                placement = placement,
                placementTag = placementTag,
                requestedTestMode = useTestMode,
                onEarnedReward = { _, unitId, _ -> onCompleted(unitId) },
                onDismissedWithoutReward = onDismissedWithoutCompletion,
                onFailedToShow = onFailedToShow
            )
            val timeoutRunnable = Runnable {
                if (pendingUnityShow != null) failPendingUnityShow("Unity Rewarded Ad timed out.")
            }
            pendingUnityShowTimeout = timeoutRunnable
            mainHandler.postDelayed(timeoutRunnable, 10_000L)
            ensureUnityInitialized(
                gameId = settings.unityGameId,
                testMode = useTestMode,
                onInitialized = {
                    loadUnityRewarded(placement, forceReload = false, placementTag = placementTag, manualRetry = true)
                },
                onConflict = { conflict -> failPendingUnityShow(conflict) }
            )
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

    val containerHeight = when {
        bannerLoaded -> 56.dp
        bannerFailed -> 0.dp
        else -> 1.dp // Keep AndroidView attached/measured while loading without blank gaps.
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(containerHeight)
            .alpha(if (bannerLoaded) 1f else 0f),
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
                    val gate = if (admobUnit.isNotBlank()) {
                        unifiedAdsManager.coordinator.canStartLoad(slotKey, AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS, maxAutoRetries = 3)
                    } else null
                    if (admobUnit.isBlank() || gate != LoadGateDecision.Allowed) {
                        unifiedAdsManager.recordDiagnostic(
                            AdNetworkType.ADMOB,
                            if (admobUnit.isBlank()) AdDiagnosticStage.FAILED else AdDiagnosticStage.COOLDOWN,
                            AdFormatType.BANNER,
                            placementTag,
                            admobUnit,
                            if (admobUnit.isBlank()) "NO_ID" else "WAIT",
                            if (admobUnit.isBlank()) "Banner unit ID blank" else AdRewardedStateResolver.formatWaitMessage(gate ?: LoadGateDecision.BlockedInFlight, "AdMob")
                        )
                        advanceOrCollapse()
                    } else {
                        unifiedAdsManager.coordinator.onLoadStarted(slotKey)
                        unifiedAdsManager.adMobManager.reportSlotStatus(AdFormatType.BANNER, placementTag, AdRuntimeStatus.LOADING, testMode = admobTest)
                        unifiedAdsManager.recordAnalytics(
                            AdNetworkType.ADMOB, AdFormatType.BANNER, placementTag, AdAnalyticsEventType.REQUEST, admobUnit
                        )
                        unifiedAdsManager.recordDiagnostic(AdNetworkType.ADMOB, AdDiagnosticStage.REQUEST, AdFormatType.BANNER, placementTag, admobUnit, message = "Loading banner")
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
                                    unifiedAdsManager.recordDiagnostic(AdNetworkType.ADMOB, AdDiagnosticStage.LOADED, AdFormatType.BANNER, placementTag, admobUnit, message = "Loaded")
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
                                    unifiedAdsManager.recordDiagnostic(
                                        AdNetworkType.ADMOB,
                                        if (isNoFill) AdDiagnosticStage.NO_FILL else AdDiagnosticStage.FAILED,
                                        AdFormatType.BANNER,
                                        placementTag,
                                        admobUnit,
                                        error.code.toString(),
                                        error.message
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
                    val modeConflict = unifiedAdsManager.hasUnityModeConflict(unityGameId, unityTest)
                    val gate = if (activity != null && unityPlacement.isNotBlank() && !modeConflict) {
                        unifiedAdsManager.coordinator.canStartLoad(slotKey, AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS, maxAutoRetries = 3)
                    } else null
                    if (activity == null || unityPlacement.isBlank() || modeConflict || gate != LoadGateDecision.Allowed) {
                        val reason = when {
                            unityPlacement.isBlank() -> "Unity banner placement blank"
                            modeConflict -> "Unity mode conflict"
                            activity == null -> "No host Activity"
                            else -> AdRewardedStateResolver.formatWaitMessage(gate ?: LoadGateDecision.BlockedInFlight, "Unity")
                        }
                        unifiedAdsManager.recordDiagnostic(
                            AdNetworkType.UNITY,
                            if (gate != null && gate != LoadGateDecision.Allowed) AdDiagnosticStage.COOLDOWN else AdDiagnosticStage.FAILED,
                            AdFormatType.BANNER,
                            placementTag,
                            unityPlacement,
                            if (modeConflict) "MODE_CONFLICT" else if (unityPlacement.isBlank()) "NO_ID" else "WAIT",
                            reason
                        )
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
                                    unifiedAdsManager.recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.REQUEST, AdFormatType.BANNER, placementTag, unityPlacement, message = "Loading banner")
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
                                                        unifiedAdsManager.recordDiagnostic(AdNetworkType.UNITY, AdDiagnosticStage.LOADED, AdFormatType.BANNER, placementTag, unityPlacement, message = "Loaded")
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
                                                        unifiedAdsManager.recordDiagnostic(
                                                            AdNetworkType.UNITY,
                                                            if (isNoFill) AdDiagnosticStage.NO_FILL else AdDiagnosticStage.FAILED,
                                                            AdFormatType.BANNER,
                                                            placementTag,
                                                            unityPlacement,
                                                            code,
                                                            msg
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
