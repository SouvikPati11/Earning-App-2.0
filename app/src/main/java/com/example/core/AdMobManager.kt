package com.example.core

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.BuildConfig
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
 * Policy-compliant Google AdMob Rewarded, Interstitial, Banner & Native Ad Manager.
 * Runs all AdMob SDK calls on the main thread, enforces Debug/Release unit ID separation,
 * prevents duplicate loads / infinite NO_FILL retry loops via [AdLoadCoordinator],
 * and reports real SDK lifecycle states (Initializing, Ready, Loading, Loaded, Showing, No Fill, Failed).
 */
class AdMobManager(
    private val context: Context,
    private val coordinator: AdLoadCoordinator = AdLoadCoordinator(),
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
    @Volatile
    private var diagnosticListener: ((
        stage: AdDiagnosticStage,
        format: AdFormatType?,
        placement: String,
        unitId: String,
        errorCode: String,
        message: String
    ) -> Unit)? = null

    fun setDiagnosticListener(
        listener: ((
            stage: AdDiagnosticStage,
            format: AdFormatType?,
            placement: String,
            unitId: String,
            errorCode: String,
            message: String
        ) -> Unit)?
    ) {
        diagnosticListener = listener
    }

    private fun emitDiagnostic(
        stage: AdDiagnosticStage,
        format: AdFormatType?,
        placement: String,
        unitId: String = "",
        errorCode: String = "",
        message: String = ""
    ) {
        diagnosticListener?.invoke(stage, format, placement, unitId, errorCode, message)
    }

    private var rewardedAd: RewardedAd? = null
    private var loadedRewardedUnitId: String = ""
    private var loadedRewardedIsTestMode: Boolean? = null
    private var rewardedLoadStartedAtMs: Long = 0L
    private var rewardedLoadGeneration: Long = 0L
    private var pendingShow: PendingRewardedShow? = null
    private var pendingShowTimeout: Runnable? = null
    @Volatile
    private var sdkInitInProgress: Boolean = false
    private val deferredAfterSdkInit = mutableListOf<() -> Unit>()

    private var interstitialAd: InterstitialAd? = null
    private var loadedInterstitialUnitId: String = ""
    private var loadedInterstitialIsTestMode: Boolean? = null
    private var interstitialLoading: Boolean = false
    private var interstitialLoadGeneration: Long = 0L

    private val _rewardedState = MutableStateFlow<AdLoadState>(AdLoadState.Idle)
    val rewardedState: StateFlow<AdLoadState> = _rewardedState.asStateFlow()

    private val _sdkStatus = MutableStateFlow(
        AdNetworkStatusSnapshot(
            network = AdNetworkType.ADMOB,
            status = AdRuntimeStatus.IDLE,
            testMode = BuildConfig.DEBUG
        )
    )
    val sdkStatus: StateFlow<AdNetworkStatusSnapshot> = _sdkStatus.asStateFlow()

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun updateStatus(
        status: AdRuntimeStatus,
        format: AdFormatType? = _sdkStatus.value.lastFormat,
        placement: String = _sdkStatus.value.lastPlacement,
        errorCode: String = "",
        errorMessage: String = "",
        testMode: Boolean = BuildConfig.DEBUG || (_sdkStatus.value.testMode),
        nextRetryAtMillis: Long = 0L,
        lastUnitIdMasked: String = _sdkStatus.value.lastUnitIdMasked
    ) {
        _sdkStatus.value = _sdkStatus.value.copy(
            status = status,
            lastFormat = format,
            lastPlacement = placement,
            lastUnitIdMasked = lastUnitIdMasked,
            errorCode = errorCode,
            errorMessage = errorMessage,
            testMode = testMode,
            nextRetryAtMillis = nextRetryAtMillis,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    fun markInitializing() {
        runOnMain {
            sdkInitInProgress = true
            updateStatus(AdRuntimeStatus.INITIALIZING, testMode = BuildConfig.DEBUG)
            emitDiagnostic(AdDiagnosticStage.INIT, null, "sdk", message = "Initializing (debug=${BuildConfig.DEBUG})")
        }
    }

    fun markReady(isTestAppId: Boolean) {
        runOnMain {
            sdkInitInProgress = false
            if (_sdkStatus.value.status in setOf(AdRuntimeStatus.IDLE, AdRuntimeStatus.INITIALIZING, AdRuntimeStatus.FAILED)) {
                updateStatus(AdRuntimeStatus.READY, testMode = BuildConfig.DEBUG || isTestAppId)
            }
            emitDiagnostic(AdDiagnosticStage.INIT, null, "sdk", message = "Ready (testAppId=$isTestAppId, debug=${BuildConfig.DEBUG})")
            val pending = deferredAfterSdkInit.toList()
            deferredAfterSdkInit.clear()
            pending.forEach { it() }
        }
    }

    fun markInitFailed(code: String, message: String) {
        runOnMain {
            sdkInitInProgress = false
            deferredAfterSdkInit.clear()
            val err = message.ifBlank { "AdMob initialization failed" }
            _rewardedState.value = AdLoadState.Failed(err)
            updateStatus(
                status = AdRuntimeStatus.FAILED,
                errorCode = code,
                errorMessage = err
            )
            emitDiagnostic(AdDiagnosticStage.FAILED, null, "sdk", errorCode = code, message = err)
            val pending = pendingShow
            if (pending != null) {
                pendingShowTimeout?.let { mainHandler.removeCallbacks(it) }
                pendingShowTimeout = null
                pendingShow = null
                pending.onFailedToShow(err)
            }
        }
    }

    fun markDisabled() {
        runOnMain { updateStatus(AdRuntimeStatus.DISABLED) }
    }

    fun reportSlotStatus(
        format: AdFormatType,
        placement: String,
        status: AdRuntimeStatus,
        errorCode: String = "",
        errorMessage: String = "",
        testMode: Boolean = BuildConfig.DEBUG,
        lastUnitIdMasked: String = _sdkStatus.value.lastUnitIdMasked
    ) {
        runOnMain {
            updateStatus(
                status = status,
                format = format,
                placement = placement,
                errorCode = errorCode,
                errorMessage = errorMessage,
                testMode = BuildConfig.DEBUG || testMode,
                lastUnitIdMasked = lastUnitIdMasked
            )
        }
    }

    fun resolveBannerUnitId(configuredId: String, useTestIds: Boolean = false): String =
        AdIdSafetyPolicy.resolveAdMobUnitId(configuredId, useTestIds, BuildConfig.DEBUG, TEST_BANNER_ID)

    fun resolveRewardedUnitId(configuredId: String, useTestIds: Boolean = false): String =
        AdIdSafetyPolicy.resolveAdMobUnitId(configuredId, useTestIds, BuildConfig.DEBUG, TEST_REWARDED_ID)

    fun resolveInterstitialUnitId(configuredId: String, useTestIds: Boolean = false): String =
        AdIdSafetyPolicy.resolveAdMobUnitId(configuredId, useTestIds, BuildConfig.DEBUG, TEST_INTERSTITIAL_ID)

    fun resolveNativeUnitId(configuredId: String, useTestIds: Boolean = false): String =
        AdIdSafetyPolicy.resolveAdMobUnitId(configuredId, useTestIds, BuildConfig.DEBUG, TEST_NATIVE_ID)

    fun hasRewardedReady(configuredUnitId: String, useTestIds: Boolean): Boolean {
        val unitId = resolveRewardedUnitId(configuredUnitId, useTestIds)
        return unitId.isNotBlank() &&
            loadedRewardedUnitId == unitId &&
            loadedRewardedIsTestMode == (BuildConfig.DEBUG || useTestIds) &&
            rewardedAd != null
    }

    fun hasInterstitialReady(configuredUnitId: String, useTestIds: Boolean): Boolean {
        val unitId = resolveInterstitialUnitId(configuredUnitId, useTestIds)
        return unitId.isNotBlank() &&
            loadedInterstitialUnitId == unitId &&
            loadedInterstitialIsTestMode == (BuildConfig.DEBUG || useTestIds) &&
            interstitialAd != null
    }

    fun clearCachedAds() {
        runOnMain {
            cancelPendingRewardedShow()
            deferredAfterSdkInit.clear()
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
        placementTag: String = "watch_ad",
        manualRetry: Boolean = false
    ) {
        runOnMain {
            val effectiveTestIds = BuildConfig.DEBUG || useTestIds
            val unitId = resolveRewardedUnitId(configuredUnitId, effectiveTestIds)
            if (unitId.isBlank()) {
                rewardedLoadGeneration++
                rewardedAd = null
                loadedRewardedUnitId = ""
                loadedRewardedIsTestMode = null
                val msg = "AdMob Rewarded Unit ID is not configured for production."
                _rewardedState.value = AdLoadState.Failed(msg)
                updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "NO_ID", msg, effectiveTestIds)
                emitDiagnostic(AdDiagnosticStage.FAILED, AdFormatType.REWARDED, placementTag, "", "NO_ID", msg)
                failPendingShowIfMatching(unitId, msg)
                return@runOnMain
            }
            if (!context.isNetworkAvailable()) {
                val msg = "No internet connection available for ads."
                _rewardedState.value = AdLoadState.Failed(msg)
                updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "NO_NET", msg, effectiveTestIds)
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, unitId, "NO_NET", msg)
                emitDiagnostic(AdDiagnosticStage.FAILED, AdFormatType.REWARDED, placementTag, unitId, "NO_NET", msg)
                failPendingShowIfMatching(unitId, msg)
                return@runOnMain
            }

            val modeChanged = loadedRewardedIsTestMode != null && loadedRewardedIsTestMode != effectiveTestIds
            val unitChanged = loadedRewardedUnitId != unitId || modeChanged
            if (!unitChanged && !forceReload && rewardedAd != null) {
                _rewardedState.value = AdLoadState.Ready
                updateStatus(AdRuntimeStatus.LOADED, AdFormatType.REWARDED, placementTag, testMode = effectiveTestIds)
                return@runOnMain
            }

            val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.ADMOB, AdFormatType.REWARDED, unitId)
            if (unitChanged) {
                coordinator.resetKey(slotKey)
            }
            val gate = coordinator.canStartLoad(
                key = slotKey,
                minReloadIntervalMs = AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS,
                staleLoadTimeoutMs = STALE_LOAD_MS,
                ignoreCooldown = forceReload || manualRetry
            )
            when (gate) {
                LoadGateDecision.BlockedInFlight -> {
                    if (!unitChanged) {
                        emitDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.REWARDED, placementTag, unitId, "IN_FLIGHT", "Already loading")
                        return@runOnMain
                    }
                }
                is LoadGateDecision.BlockedBackoff -> {
                    val msg = AdRewardedStateResolver.formatWaitMessage(gate, "AdMob")
                    Log.d(TAG, "AdMob rewarded load in backoff ($unitId): $msg")
                    _rewardedState.value = AdLoadState.Failed(msg)
                    emitDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.REWARDED, placementTag, unitId, "BACKOFF", msg)
                    failPendingShowIfMatching(unitId, msg)
                    return@runOnMain
                }
                is LoadGateDecision.BlockedCooldown -> {
                    val msg = AdRewardedStateResolver.formatWaitMessage(gate, "AdMob")
                    Log.d(TAG, "AdMob rewarded load cooldown ($unitId): $msg")
                    _rewardedState.value = AdLoadState.Failed(msg)
                    emitDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.REWARDED, placementTag, unitId, "COOLDOWN", msg)
                    failPendingShowIfMatching(unitId, msg)
                    return@runOnMain
                }
                is LoadGateDecision.BlockedMaxRetries -> {
                    val msg = AdRewardedStateResolver.formatWaitMessage(gate, "AdMob")
                    _rewardedState.value = AdLoadState.Failed(msg)
                    emitDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.REWARDED, placementTag, unitId, "MAX_RETRY", msg)
                    failPendingShowIfMatching(unitId, msg)
                    return@runOnMain
                }
                LoadGateDecision.Allowed -> Unit
            }

            if (sdkInitInProgress) {
                loadedRewardedUnitId = unitId
                loadedRewardedIsTestMode = effectiveTestIds
                val queuedGen = ++rewardedLoadGeneration
                _rewardedState.value = AdLoadState.Loading
                updateStatus(
                    AdRuntimeStatus.INITIALIZING,
                    AdFormatType.REWARDED,
                    placementTag,
                    testMode = effectiveTestIds,
                    lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(unitId)
                )
                deferredAfterSdkInit.add {
                    if (queuedGen == rewardedLoadGeneration && loadedRewardedUnitId == unitId) {
                        loadRewardedAd(configuredUnitId, forceReload = true, useTestIds = useTestIds, placementTag = placementTag, manualRetry = manualRetry)
                    }
                }
                return@runOnMain
            }

            if (forceReload || unitChanged) {
                rewardedAd = null
            }
            loadedRewardedUnitId = unitId
            loadedRewardedIsTestMode = effectiveTestIds
            rewardedLoadStartedAtMs = System.currentTimeMillis()
            val gen = ++rewardedLoadGeneration
            val maskedUnit = AdIdSafetyPolicy.maskUnitId(unitId)
            coordinator.onLoadStarted(slotKey)
            _rewardedState.value = AdLoadState.Loading
            updateStatus(AdRuntimeStatus.LOADING, AdFormatType.REWARDED, placementTag, testMode = effectiveTestIds, lastUnitIdMasked = maskedUnit)
            onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.REQUEST, unitId, "", "")
            emitDiagnostic(AdDiagnosticStage.REQUEST, AdFormatType.REWARDED, placementTag, unitId, message = "Requesting AdMob rewarded (test=$effectiveTestIds)")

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
                                    loadedRewardedIsTestMode != effectiveTestIds
                                ) return@runOnMain
                                coordinator.onLoadSucceeded(slotKey)
                                rewardedAd = ad
                                _rewardedState.value = AdLoadState.Ready
                                updateStatus(AdRuntimeStatus.LOADED, AdFormatType.REWARDED, placementTag, testMode = effectiveTestIds, lastUnitIdMasked = maskedUnit)
                                onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.LOAD, unitId, "", "")
                                emitDiagnostic(AdDiagnosticStage.LOADED, AdFormatType.REWARDED, placementTag, unitId, message = "Loaded")
                                Log.d(TAG, "Rewarded ad loaded ($unitId, testMode=$effectiveTestIds)")
                                consumePendingShowIfMatching(unitId, effectiveTestIds, ad)
                            }
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            runOnMain {
                                if (gen != rewardedLoadGeneration ||
                                    loadedRewardedUnitId != unitId ||
                                    loadedRewardedIsTestMode != effectiveTestIds
                                ) return@runOnMain
                                rewardedAd = null
                                val isNoFill = AdLoadCoordinator.isAdMobNoFill(error.code)
                                val detail = error.message.ifBlank { "Error code ${error.code}" }
                                coordinator.onLoadFailed(
                                    key = slotKey,
                                    errorCode = error.code.toString(),
                                    errorMessage = detail,
                                    isNoFill = isNoFill
                                )
                                Log.w(TAG, "Rewarded ad failed ($unitId, testMode=$effectiveTestIds, code=${error.code}): $detail")
                                _rewardedState.value = AdLoadState.Failed(detail)
                                updateStatus(
                                    status = if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED,
                                    format = AdFormatType.REWARDED,
                                    placement = placementTag,
                                    errorCode = error.code.toString(),
                                    errorMessage = detail,
                                    testMode = effectiveTestIds,
                                    nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey),
                                    lastUnitIdMasked = maskedUnit
                                )
                                onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, unitId, error.code.toString(), detail)
                                emitDiagnostic(
                                    stage = if (isNoFill) AdDiagnosticStage.NO_FILL else AdDiagnosticStage.FAILED,
                                    format = AdFormatType.REWARDED,
                                    placement = placementTag,
                                    unitId = unitId,
                                    errorCode = error.code.toString(),
                                    message = detail
                                )
                                failPendingShowIfMatching(unitId, "Rewarded ad failed to load: $detail")
                            }
                        }
                    }
                )
            } catch (e: Exception) {
                rewardedAd = null
                val msg = e.localizedMessage ?: "AdMob rewarded load error"
                coordinator.onLoadFailed(slotKey, "EXC", msg)
                Log.w(TAG, "Rewarded ad load exception ($unitId): $msg")
                _rewardedState.value = AdLoadState.Failed(msg)
                updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "EXC", msg, effectiveTestIds)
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
            val effectiveTestIds = BuildConfig.DEBUG || useTestIds
            val resolvedUnitId = resolveRewardedUnitId(configuredUnitId, effectiveTestIds)
            if (resolvedUnitId.isBlank()) {
                val msg = "AdMob Rewarded Unit ID is not configured for production."
                _rewardedState.value = AdLoadState.Failed(msg)
                updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "NO_ID", msg, effectiveTestIds)
                onFailedToShow(msg)
                return@runOnMain
            }
            val cachedAd = if (loadedRewardedUnitId == resolvedUnitId && loadedRewardedIsTestMode == effectiveTestIds) {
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
                    useTestIds = effectiveTestIds,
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
                updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "NO_NET", msg, effectiveTestIds)
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, resolvedUnitId, "NO_NET", msg)
                onFailedToShow(msg)
                return@runOnMain
            }

            pendingShowTimeout?.let { mainHandler.removeCallbacks(it) }
            pendingShow = PendingRewardedShow(
                activityRef = WeakReference(activity),
                userId = userId,
                configuredUnitId = configuredUnitId,
                resolvedUnitId = resolvedUnitId,
                placementTag = placementTag,
                useTestIds = effectiveTestIds,
                customClaimData = customClaimData,
                onEarnedReward = onEarnedReward,
                onDismissedWithoutReward = onDismissedWithoutReward,
                onFailedToShow = onFailedToShow
            )
            val timeoutRunnable = Runnable {
                val pending = pendingShow ?: return@Runnable
                if (pending.resolvedUnitId == resolvedUnitId && pending.useTestIds == effectiveTestIds) {
                    pendingShow = null
                    pendingShowTimeout = null
                    _rewardedState.value = AdLoadState.Failed("Ad request timed out. Please retry.")
                    updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "TIMEOUT", "Rewarded timeout", effectiveTestIds)
                    onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, resolvedUnitId, "TIMEOUT", "Rewarded timeout")
                    pending.onFailedToShow("Rewarded ad took too long to load. Please check connection and retry.")
                }
            }
            pendingShowTimeout = timeoutRunnable
            mainHandler.postDelayed(timeoutRunnable, SHOW_WAIT_TIMEOUT_MS)

            emitDiagnostic(AdDiagnosticStage.SHOW_REQUEST, AdFormatType.REWARDED, placementTag, resolvedUnitId, message = "Waiting for AdMob rewarded")
            val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.ADMOB, AdFormatType.REWARDED, resolvedUnitId)
            val alreadyInFlight = loadedRewardedUnitId == resolvedUnitId &&
                loadedRewardedIsTestMode == effectiveTestIds &&
                coordinator.isLoading(slotKey)
            if (!alreadyInFlight) {
                loadRewardedAd(configuredUnitId, forceReload = false, useTestIds = effectiveTestIds, placementTag = placementTag, manualRetry = true)
            }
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
        val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.ADMOB, AdFormatType.REWARDED, resolvedUnitId)
        rewardedAd = null
        coordinator.onAdShown(slotKey)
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
                runOnMain {
                    updateStatus(AdRuntimeStatus.SHOWING, AdFormatType.REWARDED, placementTag, testMode = useTestIds)
                    onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.IMPRESSION, resolvedUnitId, "", "")
                    emitDiagnostic(AdDiagnosticStage.SHOWING, AdFormatType.REWARDED, placementTag, resolvedUnitId, message = "Showing full screen")
                }
            }

            override fun onAdDismissedFullScreenContent() {
                runOnMain {
                    rewardedAd = null
                    coordinator.onAdDismissed(slotKey, AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS)
                    _rewardedState.value = AdLoadState.Idle
                    updateStatus(AdRuntimeStatus.READY, AdFormatType.REWARDED, placementTag, testMode = useTestIds)
                    emitDiagnostic(AdDiagnosticStage.DISMISSED, AdFormatType.REWARDED, placementTag, resolvedUnitId, message = "Dismissed (earned=${earnedGuard.get()})")
                    if (!earnedGuard.get()) {
                        onDismissedWithoutReward()
                    }
                }
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                runOnMain {
                    rewardedAd = null
                    val detail = error.message.ifBlank { "Error code ${error.code}" }
                    coordinator.onLoadFailed(slotKey, error.code.toString(), detail)
                    Log.w(TAG, "Rewarded ad failed to show ($resolvedUnitId): $detail")
                    _rewardedState.value = AdLoadState.Failed(detail)
                    updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, error.code.toString(), detail, useTestIds)
                    onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, resolvedUnitId, error.code.toString(), detail)
                    emitDiagnostic(AdDiagnosticStage.FAILED, AdFormatType.REWARDED, placementTag, resolvedUnitId, error.code.toString(), detail)
                    onFailedToShow(detail)
                }
            }
        }

        try {
            ad.show(activity) { _ ->
                runOnMain {
                    if (earnedGuard.compareAndSet(false, true)) {
                        onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.COMPLETE, resolvedUnitId, "", "")
                        emitDiagnostic(AdDiagnosticStage.REWARD, AdFormatType.REWARDED, placementTag, resolvedUnitId, message = "Reward earned")
                        onEarnedReward(resolvedUnitId, claimId)
                    }
                }
            }
        } catch (e: Exception) {
            rewardedAd = null
            val msg = e.localizedMessage ?: "Failed to open Rewarded Ad."
            coordinator.onLoadFailed(slotKey, "SHOW_EXC", msg)
            _rewardedState.value = AdLoadState.Failed(msg)
            updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "SHOW_EXC", msg, useTestIds)
            onAnalytics(AdNetworkType.ADMOB, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, resolvedUnitId, "SHOW_EXC", msg)
            onFailedToShow(msg)
        }
    }

    fun loadInterstitialAd(
        configuredUnitId: String,
        useTestIds: Boolean = false,
        placementTag: String = "interstitial"
    ) {
        runOnMain {
            val effectiveTestIds = BuildConfig.DEBUG || useTestIds
            val unitId = resolveInterstitialUnitId(configuredUnitId, effectiveTestIds)
            if (unitId.isBlank()) {
                interstitialAd = null
                loadedInterstitialUnitId = ""
                loadedInterstitialIsTestMode = null
                Log.w(TAG, "AdMob Interstitial Unit ID is not configured for production.")
                return@runOnMain
            }
            if (!context.isNetworkAvailable()) {
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, "NO_NET", "Offline")
                return@runOnMain
            }
            val modeChanged = loadedInterstitialIsTestMode != null && loadedInterstitialIsTestMode != effectiveTestIds
            val sameUnit = !modeChanged && loadedInterstitialUnitId == unitId
            if (sameUnit && (interstitialAd != null || interstitialLoading)) return@runOnMain

            val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, unitId)
            val gate = coordinator.canStartLoad(
                key = slotKey,
                minReloadIntervalMs = AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS,
                staleLoadTimeoutMs = STALE_LOAD_MS,
                maxAutoRetries = 3
            )
            if (gate != LoadGateDecision.Allowed) {
                val waitMsg = AdRewardedStateResolver.formatWaitMessage(gate, "AdMob")
                Log.d(TAG, "AdMob interstitial load skipped ($unitId): $gate")
                emitDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.INTERSTITIAL, placementTag, unitId, "WAIT", waitMsg)
                return@runOnMain
            }

            if (sdkInitInProgress) {
                loadedInterstitialUnitId = unitId
                loadedInterstitialIsTestMode = effectiveTestIds
                val queuedGen = ++interstitialLoadGeneration
                deferredAfterSdkInit.add {
                    if (queuedGen == interstitialLoadGeneration && loadedInterstitialUnitId == unitId) {
                        loadInterstitialAd(configuredUnitId, useTestIds = useTestIds, placementTag = placementTag)
                    }
                }
                return@runOnMain
            }

            if (!sameUnit) interstitialAd = null
            loadedInterstitialUnitId = unitId
            loadedInterstitialIsTestMode = effectiveTestIds
            interstitialLoading = true
            val gen = ++interstitialLoadGeneration
            val maskedUnit = AdIdSafetyPolicy.maskUnitId(unitId)
            coordinator.onLoadStarted(slotKey)
            updateStatus(AdRuntimeStatus.LOADING, AdFormatType.INTERSTITIAL, placementTag, testMode = effectiveTestIds, lastUnitIdMasked = maskedUnit)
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
                                    loadedInterstitialIsTestMode != effectiveTestIds
                                ) return@runOnMain
                                interstitialLoading = false
                                interstitialAd = ad
                                coordinator.onLoadSucceeded(slotKey)
                                updateStatus(AdRuntimeStatus.LOADED, AdFormatType.INTERSTITIAL, placementTag, testMode = effectiveTestIds, lastUnitIdMasked = maskedUnit)
                                onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.LOAD, unitId, "", "")
                            }
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            runOnMain {
                                if (gen != interstitialLoadGeneration ||
                                    loadedInterstitialUnitId != unitId ||
                                    loadedInterstitialIsTestMode != effectiveTestIds
                                ) return@runOnMain
                                interstitialLoading = false
                                interstitialAd = null
                                val isNoFill = AdLoadCoordinator.isAdMobNoFill(error.code)
                                val detail = error.message.ifBlank { "Error code ${error.code}" }
                                coordinator.onLoadFailed(slotKey, error.code.toString(), detail, isNoFill = isNoFill)
                                updateStatus(
                                    status = if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED,
                                    format = AdFormatType.INTERSTITIAL,
                                    placement = placementTag,
                                    errorCode = error.code.toString(),
                                    errorMessage = detail,
                                    testMode = effectiveTestIds,
                                    nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey),
                                    lastUnitIdMasked = maskedUnit
                                )
                                onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, error.code.toString(), detail)
                                Log.d(TAG, "Interstitial load failed (${error.code}): $detail")
                            }
                        }
                    }
                )
            } catch (e: Exception) {
                interstitialLoading = false
                interstitialAd = null
                coordinator.onLoadFailed(slotKey, "EXC", e.message.orEmpty())
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, "EXC", e.message.orEmpty())
                Log.d(TAG, "Interstitial load exception: ${e.message}")
            }
        }
    }

    /**
     * Requests a fresh AdMob interstitial (or uses the ready cached one), respects cooldown/backoff,
     * shows it if available, and guarantees [onDone] is invoked exactly once.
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
            val effectiveTestIds = BuildConfig.DEBUG || useTestIds
            val unitId = resolveInterstitialUnitId(configuredUnitId, effectiveTestIds)
            if (unitId.isBlank() || !context.isNetworkAvailable()) {
                finish(false)
                return@runOnMain
            }
            if (hasInterstitialReady(configuredUnitId, effectiveTestIds)) {
                showInterstitialIfReady(
                    activity = activity,
                    configuredUnitId = configuredUnitId,
                    useTestIds = effectiveTestIds,
                    placementTag = placementTag,
                    onClosed = { finish(true) }
                )
                return@runOnMain
            }

            val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, unitId)
            val gate = coordinator.canStartLoad(
                key = slotKey,
                minReloadIntervalMs = AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS,
                staleLoadTimeoutMs = STALE_LOAD_MS
            )
            if (gate != LoadGateDecision.Allowed) {
                val waitMsg = AdRewardedStateResolver.formatWaitMessage(gate, "AdMob")
                Log.d(TAG, "AdMob requestAndShowInterstitial skipped ($unitId): $gate")
                emitDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.INTERSTITIAL, placementTag, unitId, "WAIT", waitMsg)
                finish(false)
                return@runOnMain
            }

            val actRef = WeakReference(activity)
            val timeoutRunnable = Runnable { finish(false) }
            mainHandler.postDelayed(timeoutRunnable, timeoutMs)
            coordinator.onLoadStarted(slotKey)
            interstitialLoading = true
            updateStatus(AdRuntimeStatus.LOADING, AdFormatType.INTERSTITIAL, placementTag, testMode = effectiveTestIds)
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
                                interstitialLoading = false
                                coordinator.onLoadSucceeded(slotKey)
                                val act = actRef.get()
                                if (doneGuard.get() || act == null || act.isFinishing || act.isDestroyed) {
                                    if (interstitialAd == null) {
                                        interstitialAd = ad
                                        loadedInterstitialUnitId = unitId
                                        loadedInterstitialIsTestMode = effectiveTestIds
                                        updateStatus(AdRuntimeStatus.LOADED, AdFormatType.INTERSTITIAL, placementTag, testMode = effectiveTestIds)
                                    }
                                    finish(false)
                                    return@runOnMain
                                }
                                onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.LOAD, unitId, "", "")
                                ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                                    override fun onAdShowedFullScreenContent() {
                                        runOnMain {
                                            coordinator.onAdShown(slotKey)
                                            updateStatus(AdRuntimeStatus.SHOWING, AdFormatType.INTERSTITIAL, placementTag, testMode = effectiveTestIds)
                                            onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.IMPRESSION, unitId, "", "")
                                        }
                                    }

                                    override fun onAdDismissedFullScreenContent() {
                                        runOnMain {
                                            coordinator.onAdDismissed(slotKey, AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS)
                                            updateStatus(AdRuntimeStatus.READY, AdFormatType.INTERSTITIAL, placementTag, testMode = effectiveTestIds)
                                            finish(true)
                                        }
                                    }

                                    override fun onAdFailedToShowFullScreenContent(error: AdError) {
                                        runOnMain {
                                            coordinator.onLoadFailed(slotKey, error.code.toString(), error.message)
                                            onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, error.code.toString(), error.message)
                                            finish(false)
                                        }
                                    }
                                }
                                try {
                                    ad.show(act)
                                } catch (e: Exception) {
                                    coordinator.onLoadFailed(slotKey, "SHOW_EXC", e.message.orEmpty())
                                    onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, "SHOW_EXC", e.message.orEmpty())
                                    finish(false)
                                }
                            }
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            runOnMain {
                                mainHandler.removeCallbacks(timeoutRunnable)
                                interstitialLoading = false
                                val isNoFill = AdLoadCoordinator.isAdMobNoFill(error.code)
                                val detail = error.message.ifBlank { "Error code ${error.code}" }
                                coordinator.onLoadFailed(slotKey, error.code.toString(), detail, isNoFill = isNoFill)
                                updateStatus(
                                    status = if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED,
                                    format = AdFormatType.INTERSTITIAL,
                                    placement = placementTag,
                                    errorCode = error.code.toString(),
                                    errorMessage = detail,
                                    testMode = effectiveTestIds,
                                    nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey)
                                )
                                onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, error.code.toString(), detail)
                                finish(false)
                            }
                        }
                    }
                )
            } catch (e: Exception) {
                mainHandler.removeCallbacks(timeoutRunnable)
                interstitialLoading = false
                coordinator.onLoadFailed(slotKey, "EXC", e.message.orEmpty())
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
            val effectiveTestIds = BuildConfig.DEBUG || useTestIds
            val unitId = resolveNativeUnitId(configuredUnitId, effectiveTestIds)
            if (unitId.isBlank()) {
                onFailed("AdMob Native Unit ID is not configured.")
                return@runOnMain
            }
            if (!context.isNetworkAvailable()) {
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.NATIVE, placementTag, AdAnalyticsEventType.FAILURE, unitId, "NO_NET", "Offline")
                onFailed("Offline")
                return@runOnMain
            }

            val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.ADMOB, AdFormatType.NATIVE, "$placementTag:$unitId")
            val gate = coordinator.canStartLoad(
                key = slotKey,
                minReloadIntervalMs = AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS,
                maxAutoRetries = 3
            )
            if (gate != LoadGateDecision.Allowed) {
                val waitMsg = AdRewardedStateResolver.formatWaitMessage(gate, "AdMob")
                Log.d(TAG, "AdMob native load throttled ($slotKey): $gate")
                emitDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.NATIVE, placementTag, unitId, "WAIT", waitMsg)
                onFailed("Native ad throttled")
                return@runOnMain
            }

            coordinator.onLoadStarted(slotKey)
            updateStatus(AdRuntimeStatus.LOADING, AdFormatType.NATIVE, placementTag, testMode = effectiveTestIds)
            onAnalytics(AdNetworkType.ADMOB, AdFormatType.NATIVE, placementTag, AdAnalyticsEventType.REQUEST, unitId, "", "")
            try {
                val loader = AdLoader.Builder(context.applicationContext, unitId)
                    .forNativeAd { nativeAd ->
                        runOnMain {
                            coordinator.onLoadSucceeded(slotKey)
                            updateStatus(AdRuntimeStatus.LOADED, AdFormatType.NATIVE, placementTag, testMode = effectiveTestIds)
                            onAnalytics(AdNetworkType.ADMOB, AdFormatType.NATIVE, placementTag, AdAnalyticsEventType.LOAD, unitId, "", "")
                            onLoaded(nativeAd)
                        }
                    }
                    .withAdListener(object : AdListener() {
                        override fun onAdImpression() {
                            runOnMain {
                                updateStatus(AdRuntimeStatus.SHOWING, AdFormatType.NATIVE, placementTag, testMode = effectiveTestIds)
                                onAnalytics(AdNetworkType.ADMOB, AdFormatType.NATIVE, placementTag, AdAnalyticsEventType.IMPRESSION, unitId, "", "")
                            }
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            runOnMain {
                                val isNoFill = AdLoadCoordinator.isAdMobNoFill(error.code)
                                val msg = error.message.ifBlank { "Error ${error.code}" }
                                coordinator.onLoadFailed(slotKey, error.code.toString(), msg, isNoFill = isNoFill)
                                updateStatus(
                                    status = if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED,
                                    format = AdFormatType.NATIVE,
                                    placement = placementTag,
                                    errorCode = error.code.toString(),
                                    errorMessage = msg,
                                    testMode = effectiveTestIds,
                                    nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey)
                                )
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
                coordinator.onLoadFailed(slotKey, "EXC", msg)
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
            val effectiveTestIds = BuildConfig.DEBUG || useTestIds
            val unitId = resolveInterstitialUnitId(configuredUnitId, effectiveTestIds)
            if (unitId.isBlank()) {
                interstitialAd = null
                notifyClosed()
                return@runOnMain
            }
            val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, unitId)
            val ad = (if (loadedInterstitialUnitId == unitId && loadedInterstitialIsTestMode == effectiveTestIds) {
                interstitialAd
            } else null) ?: run {
                loadInterstitialAd(configuredUnitId, effectiveTestIds, placementTag)
                notifyClosed()
                return@runOnMain
            }
            interstitialAd = null
            coordinator.onAdShown(slotKey)
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdShowedFullScreenContent() {
                    runOnMain {
                        updateStatus(AdRuntimeStatus.SHOWING, AdFormatType.INTERSTITIAL, placementTag, testMode = effectiveTestIds)
                        onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.IMPRESSION, unitId, "", "")
                    }
                }

                override fun onAdDismissedFullScreenContent() {
                    runOnMain {
                        interstitialAd = null
                        coordinator.onAdDismissed(slotKey, AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS)
                        updateStatus(AdRuntimeStatus.READY, AdFormatType.INTERSTITIAL, placementTag, testMode = effectiveTestIds)
                        notifyClosed()
                    }
                }

                override fun onAdFailedToShowFullScreenContent(error: AdError) {
                    runOnMain {
                        interstitialAd = null
                        coordinator.onLoadFailed(slotKey, error.code.toString(), error.message)
                        onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, error.code.toString(), error.message)
                        notifyClosed()
                    }
                }
            }
            try {
                ad.show(activity)
            } catch (e: Exception) {
                interstitialAd = null
                coordinator.onLoadFailed(slotKey, "SHOW_EXC", e.message.orEmpty())
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, unitId, "SHOW_EXC", e.message.orEmpty())
                notifyClosed()
            }
        }
    }

    companion object {
        private const val TAG = "AdMobManager"
        private const val SHOW_WAIT_TIMEOUT_MS = 12_000L
        private const val STALE_LOAD_MS = 20_000L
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
