package com.example.core

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.BuildConfig
import com.example.data.model.AdAnalyticsEventType
import com.example.data.model.AdFormatType
import com.example.data.model.AdNetworkType
import com.example.data.model.ProductionAdDefaults
import com.facebook.ads.Ad
import com.facebook.ads.AdError
import com.facebook.ads.AdListener
import com.facebook.ads.AdSettings
import com.facebook.ads.AdSize
import com.facebook.ads.AdView
import com.facebook.ads.AudienceNetworkAds
import com.facebook.ads.InterstitialAd
import com.facebook.ads.InterstitialAdListener
import com.facebook.ads.NativeAd
import com.facebook.ads.NativeAdListener
import com.facebook.ads.NativeBannerAd
import com.facebook.ads.RewardData
import com.facebook.ads.RewardedInterstitialAd
import com.facebook.ads.RewardedInterstitialAdListener
import com.facebook.ads.RewardedVideoAd
import com.facebook.ads.RewardedVideoAdListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Direct Meta Audience Network (FAN) SDK 6.22.1 adapter supporting
 * Banner, Medium Rectangle, Native, Native Banner, Interstitial, Rewarded Video,
 * and Rewarded Interstitial (kept strictly separate from Rewarded Video to prevent error 1203).
 *
 * Guarantees:
 * - Single coordinated SDK initialization on the main thread with test mode applied BEFORE init.
 * - Duplicate-load prevention, minimum reload intervals, and exponential backoff via [AdLoadCoordinator]
 *   to eliminate Meta "Ad was re-loaded too frequently" errors (error code 1002).
 * - Distinct lifecycle status reporting (Initializing, Ready, Loading, Loaded, Showing, No Fill, Failed).
 * - Main-thread callback safety and proper SDK view cleanup.
 */
class MetaAudienceNetworkAdapter(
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
    ) -> Unit,
    private val onDiagnostic: (
        stage: AdDiagnosticStage,
        format: AdFormatType?,
        placement: String,
        unitId: String,
        errorCode: String,
        message: String
    ) -> Unit = { _, _, _, _, _, _ -> }
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val initStarted = AtomicBoolean(false)
    private val pendingInitCallbacks = mutableListOf<(Boolean) -> Unit>()

    @Volatile
    private var lastAppliedTestMode: Boolean? = null

    private var rewardedAd: RewardedVideoAd? = null
    private var loadedRewardedPlacement: String = ""
    private var loadedRewardedUserId: String = ""
    private var loadedRewardedClaimId: String = ""
    private var rewardedReady = false

    private var rewardedInterstitialAd: RewardedInterstitialAd? = null
    private var loadedRewardedInterstitialPlacement: String = ""
    private var loadedRewardedInterstitialUserId: String = ""
    private var loadedRewardedInterstitialClaimId: String = ""
    private var rewardedInterstitialReady = false

    private var interstitialAd: InterstitialAd? = null
    private var loadedInterstitialPlacement: String = ""
    private var interstitialReady = false
    private var activeInterstitialClosed: (() -> Unit)? = null

    private val _rewardedState = MutableStateFlow<AdLoadState>(AdLoadState.Idle)
    val rewardedState: StateFlow<AdLoadState> = _rewardedState.asStateFlow()

    private val _sdkStatus = MutableStateFlow(
        AdNetworkStatusSnapshot(
            network = AdNetworkType.META,
            status = AdRuntimeStatus.IDLE,
            testMode = BuildConfig.DEBUG
        )
    )
    val sdkStatus: StateFlow<AdNetworkStatusSnapshot> = _sdkStatus.asStateFlow()

    private var pendingShow: PendingShow? = null
    private var pendingTimeout: Runnable? = null

    private var pendingRewardedInterstitialShow: PendingShow? = null
    private var pendingRewardedInterstitialTimeout: Runnable? = null

    private var activeRewardedCallbacks: ActiveRewardedCallbacks? = null
    private var activeRewardedInterstitialCallbacks: ActiveRewardedCallbacks? = null

    private data class ActiveRewardedCallbacks(
        val onEarned: (unitId: String) -> Unit,
        val onDismissedWithoutReward: () -> Unit
    )

    private data class PendingShow(
        val activityRef: WeakReference<Activity>,
        val userId: String,
        val placementId: String,
        val placementTag: String,
        val testMode: Boolean,
        val onEarnedReward: (resolvedUnitId: String, claimId: String) -> Unit,
        val onDismissedWithoutReward: () -> Unit,
        val onFailedToShow: (String) -> Unit
    )

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    private fun updateStatus(
        status: AdRuntimeStatus,
        format: AdFormatType? = _sdkStatus.value.lastFormat,
        placement: String = _sdkStatus.value.lastPlacement,
        errorCode: String = "",
        errorMessage: String = "",
        testMode: Boolean = lastAppliedTestMode ?: BuildConfig.DEBUG,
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

    fun markInitializing(testMode: Boolean) {
        val effectiveTestMode = BuildConfig.DEBUG || testMode
        lastAppliedTestMode = effectiveTestMode
        initStarted.set(true)
        updateStatus(AdRuntimeStatus.INITIALIZING, testMode = effectiveTestMode)
        onDiagnostic(AdDiagnosticStage.INIT, null, "sdk", "", "", "Initializing (testMode=$effectiveTestMode)")
    }

    fun markInitResult(success: Boolean, message: String, testMode: Boolean) {
        val effectiveTestMode = BuildConfig.DEBUG || testMode
        lastAppliedTestMode = effectiveTestMode
        if (success) {
            if (_sdkStatus.value.status in setOf(AdRuntimeStatus.IDLE, AdRuntimeStatus.INITIALIZING, AdRuntimeStatus.FAILED)) {
                updateStatus(AdRuntimeStatus.READY, testMode = effectiveTestMode)
            }
            onDiagnostic(AdDiagnosticStage.INIT, null, "sdk", "", "", "Ready (testMode=$effectiveTestMode)")
        } else {
            initStarted.set(false)
            val errMsg = message.ifBlank { "Meta SDK initialization failed" }
            updateStatus(
                status = AdRuntimeStatus.FAILED,
                errorCode = "INIT_FAIL",
                errorMessage = errMsg,
                testMode = effectiveTestMode
            )
            onDiagnostic(AdDiagnosticStage.FAILED, null, "sdk", "", "INIT_FAIL", errMsg)
        }
        val callbacks = run {
            val copy = pendingInitCallbacks.toList()
            pendingInitCallbacks.clear()
            copy
        }
        callbacks.forEach { cb -> cb(success) }
    }

    fun markDisabled() {
        updateStatus(AdRuntimeStatus.DISABLED)
    }

    fun ensureInitialized(testMode: Boolean, onInitComplete: ((Boolean) -> Unit)? = null) {
        runOnMain {
            val effectiveTestMode = BuildConfig.DEBUG || testMode
            try {
                if (lastAppliedTestMode != effectiveTestMode) {
                    AdSettings.setTestMode(effectiveTestMode)
                    lastAppliedTestMode = effectiveTestMode
                }
                if (AudienceNetworkAds.isInitialized(appContext)) {
                    if (_sdkStatus.value.status in setOf(AdRuntimeStatus.IDLE, AdRuntimeStatus.INITIALIZING)) {
                        updateStatus(AdRuntimeStatus.READY, testMode = effectiveTestMode)
                    }
                    onInitComplete?.invoke(true)
                    return@runOnMain
                }
                if (onInitComplete != null) {
                    pendingInitCallbacks.add(onInitComplete)
                }
                if (!initStarted.compareAndSet(false, true)) {
                    // Already initializing from BcpArenaApplication or a prior call — queued callback will run on completion.
                    return@runOnMain
                }
                updateStatus(AdRuntimeStatus.INITIALIZING, testMode = effectiveTestMode)
                onDiagnostic(AdDiagnosticStage.INIT, null, "sdk", "", "", "Initializing (testMode=$effectiveTestMode)")
                AudienceNetworkAds.buildInitSettings(appContext)
                    .withInitListener { result ->
                        runOnMain {
                            val ok = result.isSuccess
                            val msg = result.message.orEmpty()
                            Log.d(TAG, "Meta Audience Network init (testMode=$effectiveTestMode): $ok - $msg")
                            markInitResult(ok, msg, effectiveTestMode)
                        }
                    }
                    .initialize()
            } catch (e: Exception) {
                initStarted.set(false)
                val msg = e.message ?: "Meta SDK init error"
                Log.w(TAG, "Meta SDK init warning: $msg")
                markInitResult(false, msg, effectiveTestMode)
            }
        }
    }

    fun clearCachedAds() {
        runOnMain {
            cancelPendingShow()
            rewardedAd?.destroy()
            rewardedAd = null
            loadedRewardedPlacement = ""
            rewardedReady = false

            rewardedInterstitialAd?.destroy()
            rewardedInterstitialAd = null
            loadedRewardedInterstitialPlacement = ""
            loadedRewardedInterstitialUserId = ""
            loadedRewardedInterstitialClaimId = ""
            rewardedInterstitialReady = false
            activeRewardedInterstitialCallbacks = null

            interstitialAd?.destroy()
            interstitialAd = null
            loadedInterstitialPlacement = ""
            interstitialReady = false
            activeInterstitialClosed = null
            _rewardedState.value = AdLoadState.Idle
        }
    }

    fun cancelPendingShow() {
        runOnMain {
            pendingTimeout?.let { mainHandler.removeCallbacks(it) }
            pendingTimeout = null
            pendingShow = null

            pendingRewardedInterstitialTimeout?.let { mainHandler.removeCallbacks(it) }
            pendingRewardedInterstitialTimeout = null
            pendingRewardedInterstitialShow = null
        }
    }

    private fun validatePlacementFormat(cleanId: String, expectedFormat: AdFormatType): String? {
        val actualFormat = when (cleanId) {
            ProductionAdDefaults.META_BANNER_PLACEMENT_ID -> AdFormatType.BANNER
            ProductionAdDefaults.META_MEDIUM_RECTANGLE_PLACEMENT_ID -> AdFormatType.MEDIUM_RECTANGLE
            ProductionAdDefaults.META_INTERSTITIAL_PLACEMENT_ID -> AdFormatType.INTERSTITIAL
            ProductionAdDefaults.META_REWARDED_INTERSTITIAL_PLACEMENT_ID -> AdFormatType.REWARDED_INTERSTITIAL
            ProductionAdDefaults.META_NATIVE_PLACEMENT_ID -> AdFormatType.NATIVE
            ProductionAdDefaults.META_NATIVE_BANNER_PLACEMENT_ID -> AdFormatType.NATIVE_BANNER
            else -> return null
        }
        return if (actualFormat != expectedFormat) {
            "Meta placement ${AdIdSafetyPolicy.maskUnitId(cleanId)} is ${actualFormat.label} and cannot be loaded as ${expectedFormat.label}."
        } else null
    }

    fun isRewardedReady(placementId: String): Boolean {
        val clean = placementId.trim()
        return clean.isNotEmpty() && loadedRewardedPlacement == clean && rewardedReady &&
            (rewardedAd?.isAdLoaded == true) && (rewardedAd?.isAdInvalidated == false)
    }

    fun loadRewardedAd(
        placementId: String,
        testMode: Boolean,
        placementTag: String = "watch_ad",
        forceReload: Boolean = false,
        manualRetry: Boolean = false,
        userId: String = ""
    ) {
        runOnMain {
            val clean = placementId.trim()
            val effectiveTestMode = BuildConfig.DEBUG || testMode
            if (clean.isEmpty()) {
                val msg = "Meta Rewarded Placement ID is not configured."
                _rewardedState.value = AdLoadState.Failed(msg)
                updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "NO_ID", msg, effectiveTestMode)
                onDiagnostic(AdDiagnosticStage.FAILED, AdFormatType.REWARDED, placementTag, "", "NO_ID", msg)
                failPending(msg)
                return@runOnMain
            }
            val formatError = validatePlacementFormat(clean, AdFormatType.REWARDED)
            if (formatError != null) {
                _rewardedState.value = AdLoadState.Failed(formatError)
                updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "FORMAT_MISMATCH", formatError, effectiveTestMode, lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean))
                onDiagnostic(AdDiagnosticStage.FAILED, AdFormatType.REWARDED, placementTag, clean, "FORMAT_MISMATCH", formatError)
                failPending(formatError)
                return@runOnMain
            }
            if (!context.isNetworkAvailable()) {
                val msg = "No internet connection available for ads."
                _rewardedState.value = AdLoadState.Failed(msg)
                updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "NO_NET", msg, effectiveTestMode, lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean))
                onAnalytics(AdNetworkType.META, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, clean, "NO_NET", msg)
                onDiagnostic(AdDiagnosticStage.FAILED, AdFormatType.REWARDED, placementTag, clean, "NO_NET", msg)
                failPending(msg)
                return@runOnMain
            }

            val cleanUserId = userId.trim()
            val userMatches = cleanUserId.isEmpty() ||
                (loadedRewardedUserId == cleanUserId && loadedRewardedClaimId.isNotEmpty())
            if (isRewardedReady(clean) && userMatches) {
                _rewardedState.value = AdLoadState.Ready
                updateStatus(AdRuntimeStatus.LOADED, AdFormatType.REWARDED, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean))
                return@runOnMain
            }

            val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.META, AdFormatType.REWARDED, clean)
            val gate = coordinator.canStartLoad(
                key = slotKey,
                minReloadIntervalMs = AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS,
                ignoreCooldown = forceReload || manualRetry,
                manualRetryFloorMs = AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS,
                respectBackoffOnManualRetry = true
            )
            when (gate) {
                LoadGateDecision.BlockedInFlight -> {
                    Log.d(TAG, "Skipping duplicate Meta rewarded load for $clean (already loading)")
                    onDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.REWARDED, placementTag, clean, "IN_FLIGHT", "Already loading")
                    return@runOnMain
                }
                is LoadGateDecision.BlockedBackoff -> {
                    val msg = AdRewardedStateResolver.formatWaitMessage(gate, "Meta")
                    Log.d(TAG, "Meta rewarded load throttled ($clean): $msg")
                    _rewardedState.value = AdLoadState.Failed(msg)
                    updateStatus(
                        status = if (gate.isRateLimited) AdRuntimeStatus.FAILED else _sdkStatus.value.status,
                        format = AdFormatType.REWARDED,
                        placement = placementTag,
                        errorCode = if (gate.isRateLimited) "1002" else _sdkStatus.value.errorCode,
                        errorMessage = msg,
                        testMode = effectiveTestMode,
                        nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey)
                    )
                    onDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.REWARDED, placementTag, clean, if (gate.isRateLimited) "1002" else "BACKOFF", msg)
                    failPending(msg)
                    return@runOnMain
                }
                is LoadGateDecision.BlockedCooldown -> {
                    val msg = AdRewardedStateResolver.formatWaitMessage(gate, "Meta")
                    Log.d(TAG, "Meta rewarded load cooldown ($clean): $msg")
                    _rewardedState.value = AdLoadState.Failed(msg)
                    onDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.REWARDED, placementTag, clean, "COOLDOWN", msg)
                    failPending(msg)
                    return@runOnMain
                }
                is LoadGateDecision.BlockedMaxRetries -> {
                    val msg = AdRewardedStateResolver.formatWaitMessage(gate, "Meta")
                    Log.d(TAG, "Meta rewarded max auto-retries reached for $clean")
                    _rewardedState.value = AdLoadState.Failed(msg)
                    onDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.REWARDED, placementTag, clean, "MAX_RETRY", msg)
                    failPending(msg)
                    return@runOnMain
                }
                LoadGateDecision.Allowed -> Unit
            }

            rewardedAd?.destroy()
            rewardedAd = null
            rewardedReady = false
            loadedRewardedPlacement = clean
            val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val boundClaimId = if (cleanUserId.isNotEmpty()) {
                "ad_meta_${cleanUserId}_${dateKey}_${UUID.randomUUID().toString().replace("-", "").take(10)}"
            } else {
                ""
            }
            loadedRewardedUserId = cleanUserId
            loadedRewardedClaimId = boundClaimId
            val maskedId = AdIdSafetyPolicy.maskUnitId(clean)
            coordinator.onLoadStarted(slotKey)
            _rewardedState.value = AdLoadState.Loading
            updateStatus(AdRuntimeStatus.LOADING, AdFormatType.REWARDED, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = maskedId)
            onAnalytics(AdNetworkType.META, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.REQUEST, clean, "", "")
            onDiagnostic(AdDiagnosticStage.REQUEST, AdFormatType.REWARDED, placementTag, clean, "", "Requesting Meta rewarded (test=$effectiveTestMode)")

            try {
                val ad = RewardedVideoAd(appContext, clean)
                val earnedGuard = AtomicBoolean(false)
                val listener = object : RewardedVideoAdListener {
                    override fun onError(adObj: Ad?, error: AdError?) {
                        runOnMain {
                            rewardedReady = false
                            val code = error?.errorCode?.toString().orEmpty()
                            val rawMsg = error?.errorMessage?.ifBlank { "Meta error $code" } ?: "Meta rewarded error"
                            val isNoFill = error?.errorCode?.let { AdLoadCoordinator.isMetaNoFill(it) } == true
                            val isRateLimited = AdLoadCoordinator.isMetaRateLimited(code, rawMsg)
                            val backoffMs = coordinator.onLoadFailed(
                                key = slotKey,
                                errorCode = code,
                                errorMessage = rawMsg,
                                isNoFill = isNoFill,
                                isRateLimited = isRateLimited
                            )
                            val status = if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED
                            val displayMsg = if (isRateLimited) {
                                "Ad was re-loaded too frequently (wait ${backoffMs / 1000L}s)"
                            } else rawMsg
                            _rewardedState.value = AdLoadState.Failed(displayMsg)
                            updateStatus(
                                status = status,
                                format = AdFormatType.REWARDED,
                                placement = placementTag,
                                errorCode = code,
                                errorMessage = displayMsg,
                                testMode = effectiveTestMode,
                                nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey)
                            )
                            onAnalytics(AdNetworkType.META, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, clean, code, rawMsg)
                            onDiagnostic(
                                if (isNoFill) AdDiagnosticStage.NO_FILL else AdDiagnosticStage.FAILED,
                                AdFormatType.REWARDED,
                                placementTag,
                                clean,
                                code,
                                displayMsg
                            )
                            failPending(displayMsg)
                        }
                    }

                    override fun onAdLoaded(adObj: Ad?) {
                        runOnMain {
                            if (loadedRewardedPlacement != clean) return@runOnMain
                            coordinator.onLoadSucceeded(slotKey)
                            rewardedReady = true
                            _rewardedState.value = AdLoadState.Ready
                            updateStatus(AdRuntimeStatus.LOADED, AdFormatType.REWARDED, placementTag, testMode = effectiveTestMode)
                            onAnalytics(AdNetworkType.META, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.LOAD, clean, "", "")
                            onDiagnostic(AdDiagnosticStage.LOADED, AdFormatType.REWARDED, placementTag, clean, "", "Loaded")
                            val pending = pendingShow
                            if (pending != null && pending.placementId == clean) {
                                pendingTimeout?.let { mainHandler.removeCallbacks(it) }
                                pendingTimeout = null
                                pendingShow = null
                                presentRewardedInternal(ad, pending)
                            }
                        }
                    }

                    override fun onAdClicked(adObj: Ad?) {
                        AnalyticsManager.logAdEvent(
                            eventName = AnalyticsManager.EVENT_AD_CLICKED,
                            network = AdNetworkType.META.name,
                            format = AdFormatType.REWARDED.name,
                            placementKey = placementTag,
                            isTestMode = effectiveTestMode
                        )
                    }

                    override fun onLoggingImpression(adObj: Ad?) {
                        runOnMain {
                            updateStatus(AdRuntimeStatus.SHOWING, AdFormatType.REWARDED, placementTag, testMode = effectiveTestMode)
                            onAnalytics(AdNetworkType.META, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.IMPRESSION, clean, "", "")
                            onDiagnostic(AdDiagnosticStage.SHOWING, AdFormatType.REWARDED, placementTag, clean, "", "Impression logged")
                        }
                    }

                    override fun onRewardedVideoCompleted() {
                        runOnMain {
                            if (earnedGuard.compareAndSet(false, true)) {
                                onDiagnostic(AdDiagnosticStage.REWARD, AdFormatType.REWARDED, placementTag, clean, "", "Completed")
                                activeRewardedCallbacks?.let { cb ->
                                    onAnalytics(AdNetworkType.META, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.COMPLETE, clean, "", "")
                                    cb.onEarned(clean)
                                }
                            }
                        }
                    }

                    override fun onRewardedVideoClosed() {
                        runOnMain {
                            rewardedReady = false
                            coordinator.onAdDismissed(slotKey, AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS)
                            val cb = activeRewardedCallbacks
                            activeRewardedCallbacks = null
                            ad.destroy()
                            if (rewardedAd === ad) rewardedAd = null
                            _rewardedState.value = AdLoadState.Idle
                            updateStatus(AdRuntimeStatus.READY, AdFormatType.REWARDED, placementTag, testMode = effectiveTestMode)
                            onDiagnostic(AdDiagnosticStage.DISMISSED, AdFormatType.REWARDED, placementTag, clean, "", "Closed (earned=${earnedGuard.get()})")
                            if (!earnedGuard.get()) {
                                cb?.onDismissedWithoutReward?.invoke()
                            }
                            // Do NOT immediately force-reload here — let the next eligible request respect the 15s floor.
                        }
                    }
                }
                rewardedAd = ad
                val loadCfgBuilder = ad.buildLoadAdConfig().withAdListener(listener)
                if (cleanUserId.isNotEmpty() && boundClaimId.isNotEmpty()) {
                    loadCfgBuilder.withRewardData(RewardData(cleanUserId, boundClaimId))
                }
                val loadConfig = loadCfgBuilder.build()
                ensureInitialized(effectiveTestMode) { ok ->
                    if (ok && rewardedAd === ad && !ad.isAdInvalidated) {
                        try {
                            ad.loadAd(loadConfig)
                        } catch (e: Exception) {
                            val msg = e.localizedMessage ?: "Meta rewarded load error"
                            coordinator.onLoadFailed(slotKey, "EXC", msg)
                            _rewardedState.value = AdLoadState.Failed(msg)
                            updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "EXC", msg, effectiveTestMode, lastUnitIdMasked = maskedId)
                            onAnalytics(AdNetworkType.META, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, clean, "EXC", msg)
                            failPending(msg)
                        }
                    } else if (!ok && rewardedAd === ad) {
                        val msg = "Meta SDK initialization failed"
                        coordinator.onLoadFailed(slotKey, "INIT_FAIL", msg)
                        _rewardedState.value = AdLoadState.Failed(msg)
                        updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "INIT_FAIL", msg, effectiveTestMode, lastUnitIdMasked = maskedId)
                        failPending(msg)
                    }
                }
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Meta rewarded load error"
                coordinator.onLoadFailed(slotKey, "EXC", msg)
                _rewardedState.value = AdLoadState.Failed(msg)
                updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, placementTag, "EXC", msg, effectiveTestMode, lastUnitIdMasked = maskedId)
                onAnalytics(AdNetworkType.META, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, clean, "EXC", msg)
                failPending(msg)
            }
        }
    }

    fun showRewardedAd(
        activity: Activity,
        userId: String,
        placementId: String,
        placementTag: String,
        testMode: Boolean,
        onEarnedReward: (resolvedUnitId: String, claimId: String) -> Unit,
        onDismissedWithoutReward: () -> Unit,
        onFailedToShow: (String) -> Unit
    ) {
        runOnMain {
            val clean = placementId.trim()
            val effectiveTestMode = BuildConfig.DEBUG || testMode
            if (clean.isEmpty()) {
                onFailedToShow("Meta Rewarded Placement ID is not configured.")
                return@runOnMain
            }
            if (activity.isFinishing || activity.isDestroyed) {
                onFailedToShow("Screen closing before ad could open.")
                return@runOnMain
            }
            val current = rewardedAd
            val cleanUserId = userId.trim()
            val isBoundForUser = cleanUserId.isEmpty() ||
                (loadedRewardedUserId == cleanUserId && loadedRewardedClaimId.isNotEmpty())
            if (isRewardedReady(clean) && current != null && isBoundForUser) {
                cancelPendingShow()
                presentRewardedInternal(
                    ad = current,
                    pending = PendingShow(
                        activityRef = WeakReference(activity),
                        userId = userId,
                        placementId = clean,
                        placementTag = placementTag,
                        testMode = effectiveTestMode,
                        onEarnedReward = onEarnedReward,
                        onDismissedWithoutReward = onDismissedWithoutReward,
                        onFailedToShow = onFailedToShow
                    )
                )
                return@runOnMain
            }

            pendingTimeout?.let { mainHandler.removeCallbacks(it) }
            pendingShow = PendingShow(
                activityRef = WeakReference(activity),
                userId = userId,
                placementId = clean,
                placementTag = placementTag,
                testMode = effectiveTestMode,
                onEarnedReward = onEarnedReward,
                onDismissedWithoutReward = onDismissedWithoutReward,
                onFailedToShow = onFailedToShow
            )
            val timeout = Runnable {
                val p = pendingShow ?: return@Runnable
                pendingShow = null
                pendingTimeout = null
                p.onFailedToShow("Meta Rewarded Ad timed out.")
            }
            pendingTimeout = timeout
            mainHandler.postDelayed(timeout, 10_000L)

            onDiagnostic(AdDiagnosticStage.SHOW_REQUEST, AdFormatType.REWARDED, placementTag, clean, "", "Waiting for Meta rewarded")
            val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.META, AdFormatType.REWARDED, clean)
            if (coordinator.isLoading(slotKey) && loadedRewardedPlacement == clean) {
                // Already loading — wait for the in-flight request instead of destroying and reloading!
                return@runOnMain
            }
            loadRewardedAd(
                placementId = clean,
                testMode = effectiveTestMode,
                placementTag = placementTag,
                forceReload = false,
                manualRetry = true,
                userId = cleanUserId
            )
        }
    }

    private fun presentRewardedInternal(ad: RewardedVideoAd, pending: PendingShow) {
        val act = pending.activityRef.get()
        if (act == null || act.isFinishing || act.isDestroyed || !ad.isAdLoaded || ad.isAdInvalidated) {
            pending.onFailedToShow("Meta Rewarded Ad is not ready.")
            return
        }
        val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.META, AdFormatType.REWARDED, pending.placementId)
        rewardedReady = false
        coordinator.onAdShown(slotKey)
        updateStatus(AdRuntimeStatus.SHOWING, AdFormatType.REWARDED, pending.placementTag, testMode = pending.testMode)

        val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val claimId = loadedRewardedClaimId.takeIf { it.isNotBlank() && loadedRewardedUserId == pending.userId.trim() }
            ?: "ad_meta_${pending.userId}_${dateKey}_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        activeRewardedCallbacks = ActiveRewardedCallbacks(
            onEarned = { unitId -> pending.onEarnedReward(unitId, claimId) },
            onDismissedWithoutReward = pending.onDismissedWithoutReward
        )
        try {
            ad.show()
        } catch (e: Exception) {
            activeRewardedCallbacks = null
            coordinator.onAdDismissed(slotKey, AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS)
            updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED, pending.placementTag, "SHOW_EXC", e.localizedMessage.orEmpty(), pending.testMode)
            pending.onFailedToShow(e.localizedMessage ?: "Meta show failed.")
        }
    }

    private fun failPending(message: String) {
        val p = pendingShow ?: return
        pendingTimeout?.let { mainHandler.removeCallbacks(it) }
        pendingTimeout = null
        pendingShow = null
        p.onFailedToShow(message)
    }

    fun isRewardedInterstitialReady(placementId: String): Boolean {
        val clean = placementId.trim()
        return clean.isNotEmpty() && loadedRewardedInterstitialPlacement == clean && rewardedInterstitialReady &&
            (rewardedInterstitialAd?.isAdLoaded == true) && (rewardedInterstitialAd?.isAdInvalidated == false)
    }

    /**
     * Loads a Meta Audience Network Rewarded Interstitial placement using [RewardedInterstitialAd]
     * (never [RewardedVideoAd], which triggers Meta error 1203 format mismatch).
     */
    fun loadRewardedInterstitialAd(
        placementId: String,
        testMode: Boolean,
        placementTag: String = "watch_ad",
        forceReload: Boolean = false,
        manualRetry: Boolean = false,
        userId: String = ""
    ) {
        runOnMain {
            val clean = placementId.trim()
            val effectiveTestMode = BuildConfig.DEBUG || testMode
            if (clean.isEmpty()) {
                val msg = "Meta Rewarded Interstitial Placement ID is not configured."
                _rewardedState.value = AdLoadState.Failed(msg)
                updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED_INTERSTITIAL, placementTag, "NO_ID", msg, effectiveTestMode, lastUnitIdMasked = "")
                onDiagnostic(AdDiagnosticStage.FAILED, AdFormatType.REWARDED_INTERSTITIAL, placementTag, "", "NO_ID", msg)
                failPendingRewardedInterstitial(msg)
                return@runOnMain
            }
            val formatError = validatePlacementFormat(clean, AdFormatType.REWARDED_INTERSTITIAL)
            if (formatError != null) {
                _rewardedState.value = AdLoadState.Failed(formatError)
                updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED_INTERSTITIAL, placementTag, "FORMAT_MISMATCH", formatError, effectiveTestMode, lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean))
                onDiagnostic(AdDiagnosticStage.FAILED, AdFormatType.REWARDED_INTERSTITIAL, placementTag, clean, "FORMAT_MISMATCH", formatError)
                failPendingRewardedInterstitial(formatError)
                return@runOnMain
            }
            if (!context.isNetworkAvailable()) {
                val msg = "No internet connection available for ads."
                _rewardedState.value = AdLoadState.Failed(msg)
                updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED_INTERSTITIAL, placementTag, "NO_NET", msg, effectiveTestMode, lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean))
                onAnalytics(AdNetworkType.META, AdFormatType.REWARDED_INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, clean, "NO_NET", msg)
                onDiagnostic(AdDiagnosticStage.FAILED, AdFormatType.REWARDED_INTERSTITIAL, placementTag, clean, "NO_NET", msg)
                failPendingRewardedInterstitial(msg)
                return@runOnMain
            }

            val cleanUserId = userId.trim()
            val userMatches = cleanUserId.isEmpty() ||
                (loadedRewardedInterstitialUserId == cleanUserId && loadedRewardedInterstitialClaimId.isNotEmpty())
            if (isRewardedInterstitialReady(clean) && userMatches) {
                _rewardedState.value = AdLoadState.Ready
                updateStatus(AdRuntimeStatus.LOADED, AdFormatType.REWARDED_INTERSTITIAL, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean))
                return@runOnMain
            }

            val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.META, AdFormatType.REWARDED_INTERSTITIAL, clean)
            val gate = coordinator.canStartLoad(
                key = slotKey,
                minReloadIntervalMs = AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS,
                ignoreCooldown = forceReload || manualRetry,
                manualRetryFloorMs = AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS,
                respectBackoffOnManualRetry = true
            )
            when (gate) {
                LoadGateDecision.BlockedInFlight -> {
                    onDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.REWARDED_INTERSTITIAL, placementTag, clean, "IN_FLIGHT", "Already loading rewarded interstitial")
                    return@runOnMain
                }
                is LoadGateDecision.BlockedBackoff -> {
                    val msg = AdRewardedStateResolver.formatWaitMessage(gate, "Meta")
                    _rewardedState.value = AdLoadState.Failed(msg)
                    updateStatus(
                        status = if (gate.isRateLimited) AdRuntimeStatus.FAILED else _sdkStatus.value.status,
                        format = AdFormatType.REWARDED_INTERSTITIAL,
                        placement = placementTag,
                        errorCode = if (gate.isRateLimited) "1002" else _sdkStatus.value.errorCode,
                        errorMessage = msg,
                        testMode = effectiveTestMode,
                        nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey),
                        lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean)
                    )
                    onDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.REWARDED_INTERSTITIAL, placementTag, clean, if (gate.isRateLimited) "1002" else "BACKOFF", msg)
                    failPendingRewardedInterstitial(msg)
                    return@runOnMain
                }
                is LoadGateDecision.BlockedCooldown -> {
                    val msg = AdRewardedStateResolver.formatWaitMessage(gate, "Meta")
                    _rewardedState.value = AdLoadState.Failed(msg)
                    onDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.REWARDED_INTERSTITIAL, placementTag, clean, "COOLDOWN", msg)
                    failPendingRewardedInterstitial(msg)
                    return@runOnMain
                }
                is LoadGateDecision.BlockedMaxRetries -> {
                    val msg = AdRewardedStateResolver.formatWaitMessage(gate, "Meta")
                    _rewardedState.value = AdLoadState.Failed(msg)
                    onDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.REWARDED_INTERSTITIAL, placementTag, clean, "MAX_RETRY", msg)
                    failPendingRewardedInterstitial(msg)
                    return@runOnMain
                }
                LoadGateDecision.Allowed -> Unit
            }

            rewardedInterstitialAd?.destroy()
            rewardedInterstitialAd = null
            rewardedInterstitialReady = false
            loadedRewardedInterstitialPlacement = clean
            val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val boundClaimId = if (cleanUserId.isNotEmpty()) {
                "ad_meta_ri_${cleanUserId}_${dateKey}_${UUID.randomUUID().toString().replace("-", "").take(10)}"
            } else {
                ""
            }
            loadedRewardedInterstitialUserId = cleanUserId
            loadedRewardedInterstitialClaimId = boundClaimId
            coordinator.onLoadStarted(slotKey)
            _rewardedState.value = AdLoadState.Loading
            updateStatus(AdRuntimeStatus.LOADING, AdFormatType.REWARDED_INTERSTITIAL, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean))
            onAnalytics(AdNetworkType.META, AdFormatType.REWARDED_INTERSTITIAL, placementTag, AdAnalyticsEventType.REQUEST, clean, "", "")
            onDiagnostic(AdDiagnosticStage.REQUEST, AdFormatType.REWARDED_INTERSTITIAL, placementTag, clean, "", "Requesting Meta rewarded interstitial (test=$effectiveTestMode)")

            try {
                val ad = RewardedInterstitialAd(appContext, clean)
                val earnedGuard = AtomicBoolean(false)
                val listener = object : RewardedInterstitialAdListener {
                    override fun onError(adObj: Ad?, error: AdError?) {
                        runOnMain {
                            rewardedInterstitialReady = false
                            val code = error?.errorCode?.toString().orEmpty()
                            val rawMsg = error?.errorMessage?.ifBlank { "Meta error $code" } ?: "Meta rewarded interstitial error"
                            val isNoFill = error?.errorCode?.let { AdLoadCoordinator.isMetaNoFill(it) } == true
                            val isRateLimited = AdLoadCoordinator.isMetaRateLimited(code, rawMsg)
                            val backoffMs = coordinator.onLoadFailed(
                                key = slotKey,
                                errorCode = code,
                                errorMessage = rawMsg,
                                isNoFill = isNoFill,
                                isRateLimited = isRateLimited
                            )
                            val status = if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED
                            val displayMsg = if (isRateLimited) {
                                "Ad was re-loaded too frequently (wait ${backoffMs / 1000L}s)"
                            } else rawMsg
                            _rewardedState.value = AdLoadState.Failed(displayMsg)
                            updateStatus(
                                status = status,
                                format = AdFormatType.REWARDED_INTERSTITIAL,
                                placement = placementTag,
                                errorCode = code,
                                errorMessage = displayMsg,
                                testMode = effectiveTestMode,
                                nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey),
                                lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean)
                            )
                            onAnalytics(AdNetworkType.META, AdFormatType.REWARDED_INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, clean, code, rawMsg)
                            onDiagnostic(
                                if (isNoFill) AdDiagnosticStage.NO_FILL else AdDiagnosticStage.FAILED,
                                AdFormatType.REWARDED_INTERSTITIAL,
                                placementTag,
                                clean,
                                code,
                                displayMsg
                            )
                            failPendingRewardedInterstitial(displayMsg)
                        }
                    }

                    override fun onAdLoaded(adObj: Ad?) {
                        runOnMain {
                            if (loadedRewardedInterstitialPlacement != clean) return@runOnMain
                            coordinator.onLoadSucceeded(slotKey)
                            rewardedInterstitialReady = true
                            _rewardedState.value = AdLoadState.Ready
                            updateStatus(AdRuntimeStatus.LOADED, AdFormatType.REWARDED_INTERSTITIAL, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean))
                            onAnalytics(AdNetworkType.META, AdFormatType.REWARDED_INTERSTITIAL, placementTag, AdAnalyticsEventType.LOAD, clean, "", "")
                            onDiagnostic(AdDiagnosticStage.LOADED, AdFormatType.REWARDED_INTERSTITIAL, placementTag, clean, "", "Rewarded interstitial loaded")
                            val pending = pendingRewardedInterstitialShow
                            if (pending != null && pending.placementId == clean) {
                                pendingRewardedInterstitialTimeout?.let { mainHandler.removeCallbacks(it) }
                                pendingRewardedInterstitialTimeout = null
                                pendingRewardedInterstitialShow = null
                                presentRewardedInterstitialInternal(ad, pending)
                            }
                        }
                    }

                    override fun onAdClicked(adObj: Ad?) {
                        AnalyticsManager.logAdEvent(
                            eventName = AnalyticsManager.EVENT_AD_CLICKED,
                            network = AdNetworkType.META.name,
                            format = AdFormatType.REWARDED_INTERSTITIAL.name,
                            placementKey = placementTag,
                            isTestMode = effectiveTestMode
                        )
                    }

                    override fun onLoggingImpression(adObj: Ad?) {
                        runOnMain {
                            updateStatus(AdRuntimeStatus.SHOWING, AdFormatType.REWARDED_INTERSTITIAL, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean))
                            onAnalytics(AdNetworkType.META, AdFormatType.REWARDED_INTERSTITIAL, placementTag, AdAnalyticsEventType.IMPRESSION, clean, "", "")
                            onDiagnostic(AdDiagnosticStage.SHOWING, AdFormatType.REWARDED_INTERSTITIAL, placementTag, clean, "", "Impression logged")
                        }
                    }

                    override fun onRewardedInterstitialCompleted() {
                        runOnMain {
                            if (earnedGuard.compareAndSet(false, true)) {
                                onDiagnostic(AdDiagnosticStage.REWARD, AdFormatType.REWARDED_INTERSTITIAL, placementTag, clean, "", "Rewarded interstitial completed")
                                activeRewardedInterstitialCallbacks?.let { cb ->
                                    onAnalytics(AdNetworkType.META, AdFormatType.REWARDED_INTERSTITIAL, placementTag, AdAnalyticsEventType.COMPLETE, clean, "", "")
                                    cb.onEarned(clean)
                                }
                            }
                        }
                    }

                    override fun onRewardedInterstitialClosed() {
                        runOnMain {
                            rewardedInterstitialReady = false
                            coordinator.onAdDismissed(slotKey, AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS)
                            val cb = activeRewardedInterstitialCallbacks
                            activeRewardedInterstitialCallbacks = null
                            ad.destroy()
                            if (rewardedInterstitialAd === ad) rewardedInterstitialAd = null
                            _rewardedState.value = AdLoadState.Idle
                            updateStatus(AdRuntimeStatus.READY, AdFormatType.REWARDED_INTERSTITIAL, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean))
                            onDiagnostic(AdDiagnosticStage.DISMISSED, AdFormatType.REWARDED_INTERSTITIAL, placementTag, clean, "", "Rewarded interstitial closed (earned=${earnedGuard.get()})")
                            if (!earnedGuard.get()) {
                                cb?.onDismissedWithoutReward?.invoke()
                            }
                        }
                    }
                }
                rewardedInterstitialAd = ad
                val loadCfgBuilder = ad.buildLoadAdConfig().withAdListener(listener)
                if (cleanUserId.isNotEmpty() && boundClaimId.isNotEmpty()) {
                    loadCfgBuilder.withRewardData(RewardData(cleanUserId, boundClaimId))
                }
                val loadConfig = loadCfgBuilder.build()
                ensureInitialized(effectiveTestMode) { ok ->
                    if (ok && rewardedInterstitialAd === ad && !ad.isAdInvalidated) {
                        try {
                            ad.loadAd(loadConfig)
                        } catch (e: Exception) {
                            val msg = e.localizedMessage ?: "Meta rewarded interstitial load error"
                            coordinator.onLoadFailed(slotKey, "EXC", msg)
                            _rewardedState.value = AdLoadState.Failed(msg)
                            updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED_INTERSTITIAL, placementTag, "EXC", msg, effectiveTestMode, lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean))
                            onAnalytics(AdNetworkType.META, AdFormatType.REWARDED_INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, clean, "EXC", msg)
                            failPendingRewardedInterstitial(msg)
                        }
                    } else if (!ok && rewardedInterstitialAd === ad) {
                        val msg = "Meta SDK initialization failed"
                        coordinator.onLoadFailed(slotKey, "INIT_FAIL", msg)
                        _rewardedState.value = AdLoadState.Failed(msg)
                        updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED_INTERSTITIAL, placementTag, "INIT_FAIL", msg, effectiveTestMode, lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean))
                        failPendingRewardedInterstitial(msg)
                    }
                }
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Meta rewarded interstitial load error"
                coordinator.onLoadFailed(slotKey, "EXC", msg)
                _rewardedState.value = AdLoadState.Failed(msg)
                updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED_INTERSTITIAL, placementTag, "EXC", msg, effectiveTestMode, lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean))
                onAnalytics(AdNetworkType.META, AdFormatType.REWARDED_INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, clean, "EXC", msg)
                failPendingRewardedInterstitial(msg)
            }
        }
    }

    fun showRewardedInterstitialAd(
        activity: Activity,
        userId: String,
        placementId: String,
        placementTag: String,
        testMode: Boolean,
        onEarnedReward: (resolvedUnitId: String, claimId: String) -> Unit,
        onDismissedWithoutReward: () -> Unit,
        onFailedToShow: (String) -> Unit
    ) {
        runOnMain {
            val clean = placementId.trim()
            val effectiveTestMode = BuildConfig.DEBUG || testMode
            if (clean.isEmpty()) {
                onFailedToShow("Meta Rewarded Interstitial Placement ID is not configured.")
                return@runOnMain
            }
            if (activity.isFinishing || activity.isDestroyed) {
                onFailedToShow("Screen closing before ad could open.")
                return@runOnMain
            }
            val current = rewardedInterstitialAd
            val cleanUserId = userId.trim()
            val isBoundForUser = cleanUserId.isEmpty() ||
                (loadedRewardedInterstitialUserId == cleanUserId && loadedRewardedInterstitialClaimId.isNotEmpty())
            if (isRewardedInterstitialReady(clean) && current != null && isBoundForUser) {
                cancelPendingShow()
                presentRewardedInterstitialInternal(
                    ad = current,
                    pending = PendingShow(
                        activityRef = WeakReference(activity),
                        userId = userId,
                        placementId = clean,
                        placementTag = placementTag,
                        testMode = effectiveTestMode,
                        onEarnedReward = onEarnedReward,
                        onDismissedWithoutReward = onDismissedWithoutReward,
                        onFailedToShow = onFailedToShow
                    )
                )
                return@runOnMain
            }

            pendingRewardedInterstitialTimeout?.let { mainHandler.removeCallbacks(it) }
            pendingRewardedInterstitialShow = PendingShow(
                activityRef = WeakReference(activity),
                userId = userId,
                placementId = clean,
                placementTag = placementTag,
                testMode = effectiveTestMode,
                onEarnedReward = onEarnedReward,
                onDismissedWithoutReward = onDismissedWithoutReward,
                onFailedToShow = onFailedToShow
            )
            val timeout = Runnable {
                val p = pendingRewardedInterstitialShow ?: return@Runnable
                pendingRewardedInterstitialShow = null
                pendingRewardedInterstitialTimeout = null
                p.onFailedToShow("Meta Rewarded Interstitial Ad timed out.")
            }
            pendingRewardedInterstitialTimeout = timeout
            mainHandler.postDelayed(timeout, 10_000L)

            onDiagnostic(AdDiagnosticStage.SHOW_REQUEST, AdFormatType.REWARDED_INTERSTITIAL, placementTag, clean, "", "Waiting for Meta rewarded interstitial")
            val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.META, AdFormatType.REWARDED_INTERSTITIAL, clean)
            if (coordinator.isLoading(slotKey) && loadedRewardedInterstitialPlacement == clean) {
                return@runOnMain
            }
            loadRewardedInterstitialAd(
                placementId = clean,
                testMode = effectiveTestMode,
                placementTag = placementTag,
                forceReload = false,
                manualRetry = true,
                userId = cleanUserId
            )
        }
    }

    private fun presentRewardedInterstitialInternal(ad: RewardedInterstitialAd, pending: PendingShow) {
        val act = pending.activityRef.get()
        if (act == null || act.isFinishing || act.isDestroyed || !ad.isAdLoaded || ad.isAdInvalidated) {
            pending.onFailedToShow("Meta Rewarded Interstitial Ad is not ready.")
            return
        }
        val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.META, AdFormatType.REWARDED_INTERSTITIAL, pending.placementId)
        val maskedId = AdIdSafetyPolicy.maskUnitId(pending.placementId)
        rewardedInterstitialReady = false
        coordinator.onAdShown(slotKey)
        updateStatus(AdRuntimeStatus.SHOWING, AdFormatType.REWARDED_INTERSTITIAL, pending.placementTag, testMode = pending.testMode, lastUnitIdMasked = maskedId)

        val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val claimId = loadedRewardedInterstitialClaimId.takeIf { it.isNotBlank() && loadedRewardedInterstitialUserId == pending.userId.trim() }
            ?: "ad_meta_ri_${pending.userId}_${dateKey}_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        activeRewardedInterstitialCallbacks = ActiveRewardedCallbacks(
            onEarned = { unitId -> pending.onEarnedReward(unitId, claimId) },
            onDismissedWithoutReward = pending.onDismissedWithoutReward
        )
        try {
            ad.show()
        } catch (e: Exception) {
            activeRewardedInterstitialCallbacks = null
            coordinator.onAdDismissed(slotKey, AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS)
            updateStatus(AdRuntimeStatus.FAILED, AdFormatType.REWARDED_INTERSTITIAL, pending.placementTag, "SHOW_EXC", e.localizedMessage.orEmpty(), pending.testMode, lastUnitIdMasked = maskedId)
            pending.onFailedToShow(e.localizedMessage ?: "Meta rewarded interstitial show failed.")
        }
    }

    private fun failPendingRewardedInterstitial(message: String) {
        val p = pendingRewardedInterstitialShow ?: return
        pendingRewardedInterstitialTimeout?.let { mainHandler.removeCallbacks(it) }
        pendingRewardedInterstitialTimeout = null
        pendingRewardedInterstitialShow = null
        p.onFailedToShow(message)
    }

    fun isInterstitialReady(placementId: String): Boolean {
        val clean = placementId.trim()
        return clean.isNotEmpty() && loadedInterstitialPlacement == clean && interstitialReady &&
            (interstitialAd?.isAdLoaded == true) && (interstitialAd?.isAdInvalidated == false)
    }

    fun loadInterstitial(placementId: String, testMode: Boolean, placementTag: String = "interstitial") {
        runOnMain {
            val clean = placementId.trim()
            val effectiveTestMode = BuildConfig.DEBUG || testMode
            if (clean.isEmpty() || !context.isNetworkAvailable()) return@runOnMain
            val maskedId = AdIdSafetyPolicy.maskUnitId(clean)
            val formatError = validatePlacementFormat(clean, AdFormatType.INTERSTITIAL)
            if (formatError != null) {
                updateStatus(AdRuntimeStatus.FAILED, AdFormatType.INTERSTITIAL, placementTag, "FORMAT_MISMATCH", formatError, effectiveTestMode, lastUnitIdMasked = maskedId)
                onDiagnostic(AdDiagnosticStage.FAILED, AdFormatType.INTERSTITIAL, placementTag, clean, "FORMAT_MISMATCH", formatError)
                return@runOnMain
            }
            if (isInterstitialReady(clean)) return@runOnMain

            val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.META, AdFormatType.INTERSTITIAL, clean)
            val gate = coordinator.canStartLoad(
                key = slotKey,
                minReloadIntervalMs = AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS,
                maxAutoRetries = 3
            )
            if (gate != LoadGateDecision.Allowed) {
                val waitMsg = AdRewardedStateResolver.formatWaitMessage(gate, "Meta")
                Log.d(TAG, "Meta interstitial load skipped ($clean): $gate")
                onDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.INTERSTITIAL, placementTag, clean, "WAIT", waitMsg)
                return@runOnMain
            }

            interstitialAd?.destroy()
            interstitialAd = null
            interstitialReady = false
            loadedInterstitialPlacement = clean
            coordinator.onLoadStarted(slotKey)
            updateStatus(AdRuntimeStatus.LOADING, AdFormatType.INTERSTITIAL, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = maskedId)
            onAnalytics(AdNetworkType.META, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.REQUEST, clean, "", "")

            try {
                val ad = InterstitialAd(appContext, clean)
                val listener = object : InterstitialAdListener {
                    override fun onInterstitialDisplayed(p0: Ad?) {
                        runOnMain {
                            coordinator.onAdShown(slotKey)
                            updateStatus(AdRuntimeStatus.SHOWING, AdFormatType.INTERSTITIAL, placementTag, testMode = effectiveTestMode)
                        }
                    }

                    override fun onInterstitialDismissed(p0: Ad?) {
                        runOnMain {
                            interstitialReady = false
                            coordinator.onAdDismissed(slotKey, AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS)
                            ad.destroy()
                            if (interstitialAd === ad) interstitialAd = null
                            updateStatus(AdRuntimeStatus.READY, AdFormatType.INTERSTITIAL, placementTag, testMode = effectiveTestMode)
                            activeInterstitialClosed?.invoke()
                            activeInterstitialClosed = null
                        }
                    }

                    override fun onError(p0: Ad?, error: AdError?) {
                        runOnMain {
                            interstitialReady = false
                            val code = error?.errorCode?.toString().orEmpty()
                            val msg = error?.errorMessage.orEmpty()
                            val isNoFill = error?.errorCode?.let { AdLoadCoordinator.isMetaNoFill(it) } == true
                            val isRateLimited = AdLoadCoordinator.isMetaRateLimited(code, msg)
                            coordinator.onLoadFailed(slotKey, code, msg, isNoFill = isNoFill, isRateLimited = isRateLimited)
                            updateStatus(
                                status = if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED,
                                format = AdFormatType.INTERSTITIAL,
                                placement = placementTag,
                                errorCode = code,
                                errorMessage = msg,
                                testMode = effectiveTestMode,
                                nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey)
                            )
                            onAnalytics(AdNetworkType.META, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, clean, code, msg)
                            activeInterstitialClosed?.invoke()
                            activeInterstitialClosed = null
                        }
                    }

                    override fun onAdLoaded(p0: Ad?) {
                        runOnMain {
                            if (loadedInterstitialPlacement == clean) {
                                coordinator.onLoadSucceeded(slotKey)
                                interstitialReady = true
                                updateStatus(AdRuntimeStatus.LOADED, AdFormatType.INTERSTITIAL, placementTag, testMode = effectiveTestMode)
                                onAnalytics(AdNetworkType.META, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.LOAD, clean, "", "")
                            }
                        }
                    }

                    override fun onAdClicked(p0: Ad?) {}
                    override fun onLoggingImpression(p0: Ad?) {
                        runOnMain {
                            onAnalytics(AdNetworkType.META, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.IMPRESSION, clean, "", "")
                        }
                    }
                }
                interstitialAd = ad
                val loadConfig = ad.buildLoadAdConfig().withAdListener(listener).build()
                ensureInitialized(effectiveTestMode) { ok ->
                    if (ok && interstitialAd === ad && !ad.isAdInvalidated) {
                        try {
                            ad.loadAd(loadConfig)
                        } catch (e: Exception) {
                            coordinator.onLoadFailed(slotKey, "EXC", e.message.orEmpty())
                            updateStatus(AdRuntimeStatus.FAILED, AdFormatType.INTERSTITIAL, placementTag, "EXC", e.message.orEmpty(), effectiveTestMode, lastUnitIdMasked = maskedId)
                        }
                    } else if (!ok && interstitialAd === ad) {
                        coordinator.onLoadFailed(slotKey, "INIT_FAIL", "Meta SDK initialization failed")
                        updateStatus(AdRuntimeStatus.FAILED, AdFormatType.INTERSTITIAL, placementTag, "INIT_FAIL", "Meta SDK initialization failed", effectiveTestMode, lastUnitIdMasked = maskedId)
                    }
                }
            } catch (e: Exception) {
                coordinator.onLoadFailed(slotKey, "EXC", e.message.orEmpty())
                Log.d(TAG, "Meta interstitial load exception: ${e.message}")
            }
        }
    }

    fun showInterstitialIfReady(
        placementId: String,
        testMode: Boolean,
        placementTag: String,
        onClosed: () -> Unit
    ): Boolean {
        val clean = placementId.trim()
        val effectiveTestMode = BuildConfig.DEBUG || testMode
        val ad = interstitialAd
        if (!isInterstitialReady(clean) || ad == null) {
            if (clean.isNotEmpty()) loadInterstitial(clean, effectiveTestMode, placementTag)
            return false
        }
        interstitialReady = false
        val guard = AtomicBoolean(false)
        activeInterstitialClosed = {
            if (guard.compareAndSet(false, true)) onClosed()
        }
        return try {
            val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.META, AdFormatType.INTERSTITIAL, clean)
            coordinator.onAdShown(slotKey)
            ad.show()
            true
        } catch (_: Exception) {
            activeInterstitialClosed = null
            false
        }
    }

    /**
     * Requests a fresh Meta interstitial (or uses the ready cached one), respects cooldown/backoff,
     * shows it if available, and guarantees [onDone] is called exactly once.
     */
    fun requestAndShowInterstitial(
        placementId: String,
        testMode: Boolean,
        placementTag: String,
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
            val clean = placementId.trim()
            val effectiveTestMode = BuildConfig.DEBUG || testMode
            if (clean.isEmpty() || !context.isNetworkAvailable()) {
                finish(false)
                return@runOnMain
            }
            if (isInterstitialReady(clean)) {
                val shown = showInterstitialIfReady(
                    placementId = clean,
                    testMode = effectiveTestMode,
                    placementTag = placementTag,
                    onClosed = { finish(true) }
                )
                if (!shown) finish(false)
                return@runOnMain
            }

            val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.META, AdFormatType.INTERSTITIAL, clean)
            val gate = coordinator.canStartLoad(
                key = slotKey,
                minReloadIntervalMs = AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS,
                ignoreCooldown = false
            )
            if (gate != LoadGateDecision.Allowed) {
                val msg = AdRewardedStateResolver.formatWaitMessage(gate, "Meta")
                Log.d(TAG, "Meta requestAndShowInterstitial blocked ($clean): $msg")
                onDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.INTERSTITIAL, placementTag, clean, "WAIT", msg)
                finish(false)
                return@runOnMain
            }

            val maskedId = AdIdSafetyPolicy.maskUnitId(clean)
            val formatError = validatePlacementFormat(clean, AdFormatType.INTERSTITIAL)
            if (formatError != null) {
                updateStatus(AdRuntimeStatus.FAILED, AdFormatType.INTERSTITIAL, placementTag, "FORMAT_MISMATCH", formatError, effectiveTestMode, lastUnitIdMasked = maskedId)
                onDiagnostic(AdDiagnosticStage.FAILED, AdFormatType.INTERSTITIAL, placementTag, clean, "FORMAT_MISMATCH", formatError)
                finish(false)
                return@runOnMain
            }
            val timeout = Runnable { finish(false) }
            mainHandler.postDelayed(timeout, timeoutMs)
            coordinator.onLoadStarted(slotKey)
            updateStatus(AdRuntimeStatus.LOADING, AdFormatType.INTERSTITIAL, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = maskedId)
            onAnalytics(AdNetworkType.META, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.REQUEST, clean, "", "")
            try {
                val ad = InterstitialAd(appContext, clean)
                val listener = object : InterstitialAdListener {
                    override fun onInterstitialDisplayed(p0: Ad?) {
                        runOnMain {
                            coordinator.onAdShown(slotKey)
                            updateStatus(AdRuntimeStatus.SHOWING, AdFormatType.INTERSTITIAL, placementTag, testMode = effectiveTestMode)
                        }
                    }

                    override fun onInterstitialDismissed(p0: Ad?) {
                        runOnMain {
                            coordinator.onAdDismissed(slotKey, AdLoadCoordinator.META_FULLSCREEN_MIN_RELOAD_MS)
                            ad.destroy()
                            updateStatus(AdRuntimeStatus.READY, AdFormatType.INTERSTITIAL, placementTag, testMode = effectiveTestMode)
                            finish(true)
                        }
                    }

                    override fun onError(p0: Ad?, error: AdError?) {
                        runOnMain {
                            mainHandler.removeCallbacks(timeout)
                            val code = error?.errorCode?.toString().orEmpty()
                            val msg = error?.errorMessage.orEmpty()
                            val isNoFill = error?.errorCode?.let { AdLoadCoordinator.isMetaNoFill(it) } == true
                            val isRateLimited = AdLoadCoordinator.isMetaRateLimited(code, msg)
                            coordinator.onLoadFailed(slotKey, code, msg, isNoFill = isNoFill, isRateLimited = isRateLimited)
                            updateStatus(
                                status = if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED,
                                format = AdFormatType.INTERSTITIAL,
                                placement = placementTag,
                                errorCode = code,
                                errorMessage = msg,
                                testMode = effectiveTestMode,
                                nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey)
                            )
                            onAnalytics(AdNetworkType.META, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, clean, code, msg)
                            ad.destroy()
                            finish(false)
                        }
                    }

                    override fun onAdLoaded(p0: Ad?) {
                        runOnMain {
                            mainHandler.removeCallbacks(timeout)
                            coordinator.onLoadSucceeded(slotKey)
                            if (doneGuard.get()) {
                                if (interstitialAd == null) {
                                    interstitialAd = ad
                                    loadedInterstitialPlacement = clean
                                    interstitialReady = true
                                    updateStatus(AdRuntimeStatus.LOADED, AdFormatType.INTERSTITIAL, placementTag, testMode = effectiveTestMode)
                                } else {
                                    ad.destroy()
                                }
                                return@runOnMain
                            }
                            onAnalytics(AdNetworkType.META, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.LOAD, clean, "", "")
                            try {
                                ad.show()
                            } catch (_: Exception) {
                                ad.destroy()
                                finish(false)
                            }
                        }
                    }

                    override fun onAdClicked(p0: Ad?) {}
                    override fun onLoggingImpression(p0: Ad?) {
                        runOnMain {
                            onAnalytics(AdNetworkType.META, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.IMPRESSION, clean, "", "")
                        }
                    }
                }
                val loadConfig = ad.buildLoadAdConfig().withAdListener(listener).build()
                ensureInitialized(effectiveTestMode) { ok ->
                    if (doneGuard.get()) {
                        ad.destroy()
                        return@ensureInitialized
                    }
                    if (ok && !ad.isAdInvalidated) {
                        try {
                            ad.loadAd(loadConfig)
                        } catch (e: Exception) {
                            mainHandler.removeCallbacks(timeout)
                            coordinator.onLoadFailed(slotKey, "EXC", e.message.orEmpty())
                            updateStatus(AdRuntimeStatus.FAILED, AdFormatType.INTERSTITIAL, placementTag, "EXC", e.message.orEmpty(), effectiveTestMode, lastUnitIdMasked = maskedId)
                            onAnalytics(AdNetworkType.META, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, clean, "EXC", e.message.orEmpty())
                            finish(false)
                        }
                    } else if (!ok) {
                        mainHandler.removeCallbacks(timeout)
                        coordinator.onLoadFailed(slotKey, "INIT_FAIL", "Meta SDK initialization failed")
                        updateStatus(AdRuntimeStatus.FAILED, AdFormatType.INTERSTITIAL, placementTag, "INIT_FAIL", "Meta SDK initialization failed", effectiveTestMode, lastUnitIdMasked = maskedId)
                        finish(false)
                    }
                }
            } catch (e: Exception) {
                mainHandler.removeCallbacks(timeout)
                coordinator.onLoadFailed(slotKey, "EXC", e.message.orEmpty())
                onAnalytics(AdNetworkType.META, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, clean, "EXC", e.message.orEmpty())
                finish(false)
            }
        }
    }

    fun createBannerAdView(
        placementId: String,
        testMode: Boolean,
        placementTag: String,
        adSize: AdSize = AdSize.BANNER_HEIGHT_50,
        formatType: AdFormatType = AdFormatType.BANNER,
        onLoaded: () -> Unit,
        onFailed: (String) -> Unit
    ): AdView? {
        val clean = placementId.trim()
        val effectiveTestMode = BuildConfig.DEBUG || testMode
        if (clean.isEmpty()) {
            runOnMain { onFailed("Meta Banner Placement ID is not configured.") }
            return null
        }
        val formatError = validatePlacementFormat(clean, formatType)
        if (formatError != null) {
            updateStatus(AdRuntimeStatus.FAILED, formatType, placementTag, "FORMAT_MISMATCH", formatError, effectiveTestMode, lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean))
            onDiagnostic(AdDiagnosticStage.FAILED, formatType, placementTag, clean, "FORMAT_MISMATCH", formatError)
            runOnMain { onFailed(formatError) }
            return null
        }

        val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.META, formatType, "$placementTag:$clean")
        val gate = coordinator.canStartLoad(
            key = slotKey,
            minReloadIntervalMs = AdLoadCoordinator.META_BANNER_MIN_RELOAD_MS,
            maxAutoRetries = 3
        )
        if (gate != LoadGateDecision.Allowed) {
            val waitMsg = AdRewardedStateResolver.formatWaitMessage(gate, "Meta")
            Log.d(TAG, "Meta banner load throttled ($slotKey): $gate")
            onDiagnostic(AdDiagnosticStage.COOLDOWN, formatType, placementTag, clean, "WAIT", waitMsg)
            runOnMain { onFailed("Meta banner throttled") }
            return null
        }

        coordinator.onLoadStarted(slotKey)
        val maskedId = AdIdSafetyPolicy.maskUnitId(clean)
        updateStatus(AdRuntimeStatus.LOADING, formatType, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = maskedId)
        onAnalytics(AdNetworkType.META, formatType, placementTag, AdAnalyticsEventType.REQUEST, clean, "", "")

        return try {
            AdView(appContext, clean, adSize).also { adView ->
                val listener = object : AdListener {
                    override fun onError(ad: Ad?, error: AdError?) {
                        runOnMain {
                            val code = error?.errorCode?.toString().orEmpty()
                            val msg = error?.errorMessage?.ifBlank { "Meta banner failed" } ?: "Meta banner failed"
                            val isNoFill = error?.errorCode?.let { AdLoadCoordinator.isMetaNoFill(it) } == true
                            val isRateLimited = AdLoadCoordinator.isMetaRateLimited(code, msg)
                            coordinator.onLoadFailed(
                                key = slotKey,
                                errorCode = code,
                                errorMessage = msg,
                                isNoFill = isNoFill,
                                isRateLimited = isRateLimited,
                                baseBackoffMs = AdLoadCoordinator.META_BANNER_MIN_RELOAD_MS
                            )
                            updateStatus(
                                status = if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED,
                                format = formatType,
                                placement = placementTag,
                                errorCode = code,
                                errorMessage = msg,
                                testMode = effectiveTestMode,
                                nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey),
                                lastUnitIdMasked = maskedId
                            )
                            onAnalytics(AdNetworkType.META, formatType, placementTag, AdAnalyticsEventType.FAILURE, clean, code, msg)
                            onFailed(msg)
                        }
                    }

                    override fun onAdLoaded(ad: Ad?) {
                        runOnMain {
                            coordinator.onLoadSucceeded(slotKey)
                            updateStatus(AdRuntimeStatus.LOADED, formatType, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = maskedId)
                            onAnalytics(AdNetworkType.META, formatType, placementTag, AdAnalyticsEventType.LOAD, clean, "", "")
                            onLoaded()
                        }
                    }

                    override fun onAdClicked(ad: Ad?) {}
                    override fun onLoggingImpression(ad: Ad?) {
                        runOnMain {
                            updateStatus(AdRuntimeStatus.SHOWING, formatType, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = maskedId)
                            onAnalytics(AdNetworkType.META, formatType, placementTag, AdAnalyticsEventType.IMPRESSION, clean, "", "")
                        }
                    }
                }
                val loadConfig = adView.buildLoadAdConfig().withAdListener(listener).build()
                ensureInitialized(effectiveTestMode) { ok ->
                    if (ok && !adView.isAdInvalidated) {
                        adView.loadAd(loadConfig)
                    } else if (!ok) {
                        coordinator.onLoadFailed(slotKey, "INIT_FAIL", "Meta SDK init failed", baseBackoffMs = AdLoadCoordinator.META_BANNER_MIN_RELOAD_MS)
                        updateStatus(AdRuntimeStatus.FAILED, formatType, placementTag, "INIT_FAIL", "Meta SDK init failed", effectiveTestMode, lastUnitIdMasked = maskedId)
                        onFailed("Meta SDK init failed")
                    }
                }
            }
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Meta banner error"
            coordinator.onLoadFailed(slotKey, "EXC", msg)
            runOnMain { onFailed(msg) }
            null
        }
    }

    /**
     * Loads a real Meta Audience Network NativeAd. Caller owns calling destroy() on disposal.
     */
    fun loadNativeAd(
        placementId: String,
        testMode: Boolean,
        placementTag: String,
        onLoaded: (NativeAd) -> Unit,
        onFailed: (String) -> Unit
    ): NativeAd? {
        val clean = placementId.trim()
        val effectiveTestMode = BuildConfig.DEBUG || testMode
        if (clean.isEmpty()) {
            runOnMain { onFailed("Meta Native Placement ID is not configured.") }
            return null
        }
        val formatError = validatePlacementFormat(clean, AdFormatType.NATIVE)
        if (formatError != null) {
            updateStatus(AdRuntimeStatus.FAILED, AdFormatType.NATIVE, placementTag, "FORMAT_MISMATCH", formatError, effectiveTestMode, lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean))
            onDiagnostic(AdDiagnosticStage.FAILED, AdFormatType.NATIVE, placementTag, clean, "FORMAT_MISMATCH", formatError)
            runOnMain { onFailed(formatError) }
            return null
        }

        val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.META, AdFormatType.NATIVE, "$placementTag:$clean")
        val gate = coordinator.canStartLoad(
            key = slotKey,
            minReloadIntervalMs = AdLoadCoordinator.META_BANNER_MIN_RELOAD_MS,
            maxAutoRetries = 3
        )
        if (gate != LoadGateDecision.Allowed) {
            val msg = AdRewardedStateResolver.formatWaitMessage(gate, "Meta")
            Log.d(TAG, "Meta native load throttled ($slotKey): $msg")
            onDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.NATIVE, placementTag, clean, "WAIT", msg)
            runOnMain { onFailed(msg) }
            return null
        }

        coordinator.onLoadStarted(slotKey)
        val maskedId = AdIdSafetyPolicy.maskUnitId(clean)
        updateStatus(AdRuntimeStatus.LOADING, AdFormatType.NATIVE, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = maskedId)
        onAnalytics(AdNetworkType.META, AdFormatType.NATIVE, placementTag, AdAnalyticsEventType.REQUEST, clean, "", "")
        return try {
            NativeAd(appContext, clean).also { nativeAd ->
                val listener = object : NativeAdListener {
                    override fun onMediaDownloaded(ad: Ad?) {}
                    override fun onError(ad: Ad?, error: AdError?) {
                        runOnMain {
                            val code = error?.errorCode?.toString().orEmpty()
                            val msg = error?.errorMessage?.ifBlank { "Meta native ad failed" } ?: "Meta native ad failed"
                            val isNoFill = error?.errorCode?.let { AdLoadCoordinator.isMetaNoFill(it) } == true
                            val isRateLimited = AdLoadCoordinator.isMetaRateLimited(code, msg)
                            coordinator.onLoadFailed(
                                key = slotKey,
                                errorCode = code,
                                errorMessage = msg,
                                isNoFill = isNoFill,
                                isRateLimited = isRateLimited,
                                baseBackoffMs = AdLoadCoordinator.META_BANNER_MIN_RELOAD_MS
                            )
                            updateStatus(
                                status = if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED,
                                format = AdFormatType.NATIVE,
                                placement = placementTag,
                                errorCode = code,
                                errorMessage = msg,
                                testMode = effectiveTestMode,
                                nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey),
                                lastUnitIdMasked = maskedId
                            )
                            onAnalytics(AdNetworkType.META, AdFormatType.NATIVE, placementTag, AdAnalyticsEventType.FAILURE, clean, code, msg)
                            onFailed(msg)
                        }
                    }

                    override fun onAdLoaded(ad: Ad?) {
                        runOnMain {
                            if (ad != nativeAd) return@runOnMain
                            coordinator.onLoadSucceeded(slotKey)
                            updateStatus(AdRuntimeStatus.LOADED, AdFormatType.NATIVE, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = maskedId)
                            onAnalytics(AdNetworkType.META, AdFormatType.NATIVE, placementTag, AdAnalyticsEventType.LOAD, clean, "", "")
                            onLoaded(nativeAd)
                        }
                    }

                    override fun onAdClicked(ad: Ad?) {}
                    override fun onLoggingImpression(ad: Ad?) {
                        runOnMain {
                            updateStatus(AdRuntimeStatus.SHOWING, AdFormatType.NATIVE, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = maskedId)
                            onAnalytics(AdNetworkType.META, AdFormatType.NATIVE, placementTag, AdAnalyticsEventType.IMPRESSION, clean, "", "")
                        }
                    }
                }
                val loadConfig = nativeAd.buildLoadAdConfig().withAdListener(listener).build()
                ensureInitialized(effectiveTestMode) { ok ->
                    if (ok && !nativeAd.isAdInvalidated) {
                        nativeAd.loadAd(loadConfig)
                    } else if (!ok) {
                        coordinator.onLoadFailed(slotKey, "INIT_FAIL", "Meta SDK init failed", baseBackoffMs = AdLoadCoordinator.META_BANNER_MIN_RELOAD_MS)
                        updateStatus(AdRuntimeStatus.FAILED, AdFormatType.NATIVE, placementTag, "INIT_FAIL", "Meta SDK init failed", effectiveTestMode, lastUnitIdMasked = maskedId)
                        onFailed("Meta SDK init failed")
                    }
                }
            }
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Meta native load error"
            coordinator.onLoadFailed(slotKey, "EXC", msg)
            onAnalytics(AdNetworkType.META, AdFormatType.NATIVE, placementTag, AdAnalyticsEventType.FAILURE, clean, "EXC", msg)
            runOnMain { onFailed(msg) }
            null
        }
    }

    /**
     * Loads a real Meta Audience Network NativeBannerAd. Caller owns calling destroy() on disposal.
     */
    fun loadNativeBannerAd(
        placementId: String,
        testMode: Boolean,
        placementTag: String,
        onLoaded: (NativeBannerAd) -> Unit,
        onFailed: (String) -> Unit
    ): NativeBannerAd? {
        val clean = placementId.trim()
        val effectiveTestMode = BuildConfig.DEBUG || testMode
        if (clean.isEmpty()) {
            runOnMain { onFailed("Meta Native Banner Placement ID is not configured.") }
            return null
        }
        val formatError = validatePlacementFormat(clean, AdFormatType.NATIVE_BANNER)
        if (formatError != null) {
            updateStatus(AdRuntimeStatus.FAILED, AdFormatType.NATIVE_BANNER, placementTag, "FORMAT_MISMATCH", formatError, effectiveTestMode, lastUnitIdMasked = AdIdSafetyPolicy.maskUnitId(clean))
            onDiagnostic(AdDiagnosticStage.FAILED, AdFormatType.NATIVE_BANNER, placementTag, clean, "FORMAT_MISMATCH", formatError)
            runOnMain { onFailed(formatError) }
            return null
        }

        val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.META, AdFormatType.NATIVE_BANNER, "$placementTag:$clean")
        val gate = coordinator.canStartLoad(
            key = slotKey,
            minReloadIntervalMs = AdLoadCoordinator.META_BANNER_MIN_RELOAD_MS,
            maxAutoRetries = 3
        )
        if (gate != LoadGateDecision.Allowed) {
            val msg = AdRewardedStateResolver.formatWaitMessage(gate, "Meta")
            Log.d(TAG, "Meta native banner load throttled ($slotKey): $msg")
            onDiagnostic(AdDiagnosticStage.COOLDOWN, AdFormatType.NATIVE_BANNER, placementTag, clean, "WAIT", msg)
            runOnMain { onFailed(msg) }
            return null
        }

        coordinator.onLoadStarted(slotKey)
        val maskedId = AdIdSafetyPolicy.maskUnitId(clean)
        updateStatus(AdRuntimeStatus.LOADING, AdFormatType.NATIVE_BANNER, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = maskedId)
        onAnalytics(AdNetworkType.META, AdFormatType.NATIVE_BANNER, placementTag, AdAnalyticsEventType.REQUEST, clean, "", "")
        return try {
            NativeBannerAd(appContext, clean).also { nativeBanner ->
                val listener = object : NativeAdListener {
                    override fun onMediaDownloaded(ad: Ad?) {}
                    override fun onError(ad: Ad?, error: AdError?) {
                        runOnMain {
                            val code = error?.errorCode?.toString().orEmpty()
                            val msg = error?.errorMessage?.ifBlank { "Meta native banner failed" } ?: "Meta native banner failed"
                            val isNoFill = error?.errorCode?.let { AdLoadCoordinator.isMetaNoFill(it) } == true
                            val isRateLimited = AdLoadCoordinator.isMetaRateLimited(code, msg)
                            coordinator.onLoadFailed(
                                key = slotKey,
                                errorCode = code,
                                errorMessage = msg,
                                isNoFill = isNoFill,
                                isRateLimited = isRateLimited,
                                baseBackoffMs = AdLoadCoordinator.META_BANNER_MIN_RELOAD_MS
                            )
                            updateStatus(
                                status = if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED,
                                format = AdFormatType.NATIVE_BANNER,
                                placement = placementTag,
                                errorCode = code,
                                errorMessage = msg,
                                testMode = effectiveTestMode,
                                nextRetryAtMillis = coordinator.nextAllowedLoadAtMs(slotKey),
                                lastUnitIdMasked = maskedId
                            )
                            onAnalytics(AdNetworkType.META, AdFormatType.NATIVE_BANNER, placementTag, AdAnalyticsEventType.FAILURE, clean, code, msg)
                            onFailed(msg)
                        }
                    }

                    override fun onAdLoaded(ad: Ad?) {
                        runOnMain {
                            if (ad != nativeBanner) return@runOnMain
                            coordinator.onLoadSucceeded(slotKey)
                            updateStatus(AdRuntimeStatus.LOADED, AdFormatType.NATIVE_BANNER, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = maskedId)
                            onAnalytics(AdNetworkType.META, AdFormatType.NATIVE_BANNER, placementTag, AdAnalyticsEventType.LOAD, clean, "", "")
                            onLoaded(nativeBanner)
                        }
                    }

                    override fun onAdClicked(ad: Ad?) {}
                    override fun onLoggingImpression(ad: Ad?) {
                        runOnMain {
                            updateStatus(AdRuntimeStatus.SHOWING, AdFormatType.NATIVE_BANNER, placementTag, testMode = effectiveTestMode, lastUnitIdMasked = maskedId)
                            onAnalytics(AdNetworkType.META, AdFormatType.NATIVE_BANNER, placementTag, AdAnalyticsEventType.IMPRESSION, clean, "", "")
                        }
                    }
                }
                val loadConfig = nativeBanner.buildLoadAdConfig().withAdListener(listener).build()
                ensureInitialized(effectiveTestMode) { ok ->
                    if (ok && !nativeBanner.isAdInvalidated) {
                        nativeBanner.loadAd(loadConfig)
                    } else if (!ok) {
                        coordinator.onLoadFailed(slotKey, "INIT_FAIL", "Meta SDK init failed", baseBackoffMs = AdLoadCoordinator.META_BANNER_MIN_RELOAD_MS)
                        updateStatus(AdRuntimeStatus.FAILED, AdFormatType.NATIVE_BANNER, placementTag, "INIT_FAIL", "Meta SDK init failed", effectiveTestMode, lastUnitIdMasked = maskedId)
                        onFailed("Meta SDK init failed")
                    }
                }
            }
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Meta native banner load error"
            coordinator.onLoadFailed(slotKey, "EXC", msg)
            onAnalytics(AdNetworkType.META, AdFormatType.NATIVE_BANNER, placementTag, AdAnalyticsEventType.FAILURE, clean, "EXC", msg)
            runOnMain { onFailed(msg) }
            null
        }
    }

    private companion object {
        const val TAG = "MetaAudienceNetwork"
    }
}
