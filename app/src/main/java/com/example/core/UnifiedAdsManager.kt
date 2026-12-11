package com.example.core

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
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
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _unityRewardedReady = MutableStateFlow(false)
    private val _unityInterstitialReady = MutableStateFlow(false)
    private val _unityInitStarted = AtomicBoolean(false)
    private var lastUnityGameId: String = ""
    private var lastUnityTestMode: Boolean = false
    private val pendingUnityCallbacks = mutableListOf<() -> Unit>()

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

    fun resetAdShowPhase() {
        _adShowPhase.value = AdShowPhase.Idle
    }

    fun ensureUnityInitialized(
        gameId: String,
        testMode: Boolean,
        onInitialized: (() -> Unit)? = null
    ) {
        val resolvedGameId = gameId.trim().ifBlank { DEFAULT_UNITY_GAME_ID }
        if (UnityAds.isInitialized) {
            onInitialized?.invoke()
            return
        }
        synchronized(pendingUnityCallbacks) {
            if (onInitialized != null) {
                pendingUnityCallbacks += onInitialized
            }
            if (_unityInitStarted.getAndSet(true) && lastUnityGameId == resolvedGameId) {
                return
            }
            lastUnityGameId = resolvedGameId
            lastUnityTestMode = testMode
        }
        try {
            UnityAds.initialize(
                context.applicationContext,
                resolvedGameId,
                testMode,
                object : IUnityAdsInitializationListener {
                    override fun onInitializationComplete() {
                        Log.d(TAG, "Unity Ads initialized (gameId=$resolvedGameId, testMode=$testMode)")
                        val callbacks = synchronized(pendingUnityCallbacks) {
                            pendingUnityCallbacks.toList().also { pendingUnityCallbacks.clear() }
                        }
                        callbacks.forEach { it.invoke() }
                    }

                    override fun onInitializationFailed(
                        error: UnityAds.UnityAdsInitializationError?,
                        message: String?
                    ) {
                        _unityInitStarted.set(false)
                        synchronized(pendingUnityCallbacks) { pendingUnityCallbacks.clear() }
                        if (activeRewardedNetwork == AdNetworkType.UNITY) {
                            _rewardedState.value = AdLoadState.Failed(message ?: error?.name ?: "Unity init failed")
                        }
                        Log.w(TAG, "Unity Ads init failed: $error - $message")
                    }
                }
            )
        } catch (e: Exception) {
            _unityInitStarted.set(false)
            synchronized(pendingUnityCallbacks) { pendingUnityCallbacks.clear() }
            Log.w(TAG, "Unity Ads init exception: ${e.message}")
        }
    }

    fun preloadConfiguredAds(settings: AdMobSettingsPayload) {
        if (!settings.adsEnabled) return
        val bannerNet = settings.bannerNetworkEnum()
        val interNet = settings.interstitialNetworkEnum()
        val rewNet = settings.rewardedNetworkEnum()
        activeRewardedNetwork = rewNet

        if (bannerNet == AdNetworkType.UNITY || interNet == AdNetworkType.UNITY || rewNet == AdNetworkType.UNITY) {
            ensureUnityInitialized(settings.unityGameId, settings.unityTestMode) {
                if (rewNet == AdNetworkType.UNITY) {
                    loadUnityRewarded(settings.unityRewardedPlacement)
                }
                if (interNet == AdNetworkType.UNITY && settings.interstitialEnabled) {
                    loadUnityInterstitial(settings.unityInterstitialPlacement)
                }
            }
        }
        if (rewNet == AdNetworkType.ADMOB) {
            adMobManager.loadRewardedAd(
                configuredUnitId = settings.rewardedUnitId,
                useTestIds = settings.admobTestMode
            )
        }
        if (interNet == AdNetworkType.ADMOB && settings.interstitialEnabled) {
            adMobManager.loadInterstitialAd(
                configuredUnitId = settings.interstitialUnitId,
                useTestIds = settings.admobTestMode
            )
        }
    }

    fun loadRewardedAd(settings: AdMobSettingsPayload, forceReload: Boolean = false) {
        val network = settings.rewardedNetworkEnum()
        activeRewardedNetwork = network
        when (network) {
            AdNetworkType.UNITY -> {
                if (!forceReload && _unityRewardedReady.value) {
                    _rewardedState.value = AdLoadState.Ready
                    return
                }
                _rewardedState.value = AdLoadState.Loading
                ensureUnityInitialized(settings.unityGameId, settings.unityTestMode) {
                    loadUnityRewarded(settings.unityRewardedPlacement, forceReload)
                }
            }
            AdNetworkType.ADMOB -> {
                adMobManager.loadRewardedAd(
                    configuredUnitId = settings.rewardedUnitId,
                    forceReload = forceReload,
                    useTestIds = settings.admobTestMode
                )
                _rewardedState.value = adMobManager.rewardedState.value
            }
        }
    }

    private fun loadUnityRewarded(placementId: String, forceReload: Boolean = false) {
        val placement = placementId.trim().ifBlank { DEFAULT_UNITY_REWARDED_PLACEMENT }
        if (!forceReload && _unityRewardedReady.value) {
            if (activeRewardedNetwork == AdNetworkType.UNITY) {
                _rewardedState.value = AdLoadState.Ready
            }
            return
        }
        _unityRewardedReady.value = false
        if (activeRewardedNetwork == AdNetworkType.UNITY) {
            _rewardedState.value = AdLoadState.Loading
        }
        UnityAds.load(
            placement,
            object : IUnityAdsLoadListener {
                override fun onUnityAdsAdLoaded(id: String?) {
                    _unityRewardedReady.value = true
                    if (activeRewardedNetwork == AdNetworkType.UNITY) {
                        _rewardedState.value = AdLoadState.Ready
                    }
                }

                override fun onUnityAdsFailedToLoad(
                    id: String?,
                    error: UnityAds.UnityAdsLoadError?,
                    message: String?
                ) {
                    _unityRewardedReady.value = false
                    if (activeRewardedNetwork == AdNetworkType.UNITY) {
                        _rewardedState.value = AdLoadState.Failed(message ?: error?.name ?: "Unity rewarded load failed")
                    }
                }
            }
        )
    }

    private fun loadUnityInterstitial(placementId: String) {
        val placement = placementId.trim().ifBlank { DEFAULT_UNITY_INTERSTITIAL_PLACEMENT }
        if (_unityInterstitialReady.value) return
        UnityAds.load(
            placement,
            object : IUnityAdsLoadListener {
                override fun onUnityAdsAdLoaded(id: String?) {
                    _unityInterstitialReady.value = true
                }

                override fun onUnityAdsFailedToLoad(
                    id: String?,
                    error: UnityAds.UnityAdsLoadError?,
                    message: String?
                ) {
                    _unityInterstitialReady.value = false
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
        val network = settings.rewardedNetworkEnum()
        activeRewardedNetwork = network
        _adShowPhase.value = AdShowPhase.Loading

        if (network == AdNetworkType.ADMOB) {
            adMobManager.showRewardedAd(
                activity = activity,
                userId = userId,
                configuredUnitId = settings.rewardedUnitId,
                useTestIds = settings.admobTestMode,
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

        val placement = settings.unityRewardedPlacement.trim().ifBlank { DEFAULT_UNITY_REWARDED_PLACEMENT }
        if (!UnityAds.isInitialized || !_unityRewardedReady.value) {
            val msg = "Unity Rewarded Ad is loading. Please try again in a moment."
            _adShowPhase.value = AdShowPhase.Failed(msg)
            loadRewardedAd(settings, forceReload = true)
            onFailedToShow(msg)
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
                    _unityRewardedReady.value = false
                    val errText = message ?: error?.name ?: "Unity ad failed to show."
                    _adShowPhase.value = AdShowPhase.Failed(errText)
                    loadUnityRewarded(placement, forceReload = true)
                    onFailedToShow(errText)
                }

                override fun onUnityAdsShowStart(id: String?) {
                    _adShowPhase.value = AdShowPhase.Playing
                }

                override fun onUnityAdsShowClick(id: String?) {}

                override fun onUnityAdsShowComplete(
                    id: String?,
                    state: UnityAds.UnityAdsShowCompletionState?
                ) {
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
        )
    }

    fun showInterstitialIfReady(activity: Activity, settings: AdMobSettingsPayload) {
        if (!settings.adsEnabled || !settings.interstitialEnabled) return
        when (settings.interstitialNetworkEnum()) {
            AdNetworkType.ADMOB -> adMobManager.showInterstitialIfReady(
                activity = activity,
                configuredUnitId = settings.interstitialUnitId,
                useTestIds = settings.admobTestMode
            )
            AdNetworkType.UNITY -> {
                val placement = settings.unityInterstitialPlacement.trim().ifBlank { DEFAULT_UNITY_INTERSTITIAL_PLACEMENT }
                if (!UnityAds.isInitialized || !_unityInterstitialReady.value) {
                    ensureUnityInitialized(settings.unityGameId, settings.unityTestMode) {
                        loadUnityInterstitial(placement)
                    }
                    return
                }
                UnityAds.show(
                    activity,
                    placement,
                    UnityAdsShowOptions(),
                    object : IUnityAdsShowListener {
                        override fun onUnityAdsShowFailure(id: String?, error: UnityAds.UnityAdsShowError?, message: String?) {
                            _unityInterstitialReady.value = false
                            loadUnityInterstitial(placement)
                        }
                        override fun onUnityAdsShowStart(id: String?) {}
                        override fun onUnityAdsShowClick(id: String?) {}
                        override fun onUnityAdsShowComplete(id: String?, state: UnityAds.UnityAdsShowCompletionState?) {
                            _unityInterstitialReady.value = false
                            loadUnityInterstitial(placement)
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
 * Uses a real 50dp container height during load so native AdView/BannerView always
 * receives valid >= 320x50dp bounds, destroys old instances cleanly, and collapses only on error.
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
    val network = settings.bannerNetworkEnum()
    val admobUnit = remember(settings.bannerUnitId, settings.admobTestMode) {
        unifiedAdsManager.adMobManager.resolveBannerUnitId(
            configuredId = settings.bannerUnitId,
            useTestIds = settings.admobTestMode
        )
    }
    val unityPlacement = remember(settings.unityBannerPlacement) {
        settings.unityBannerPlacement.trim().ifBlank { UnifiedAdsManager.DEFAULT_UNITY_BANNER_PLACEMENT }
    }
    val unityGameId = remember(settings.unityGameId) {
        settings.unityGameId.trim().ifBlank { UnifiedAdsManager.DEFAULT_UNITY_GAME_ID }
    }

    var bannerLoaded by remember(
        placementTag, network, admobUnit, unityPlacement, unityGameId,
        settings.admobTestMode, settings.unityTestMode, settings.adsEnabled, settings.bannerEnabled
    ) {
        mutableStateOf(false)
    }
    var bannerFailed by remember(
        placementTag, network, admobUnit, unityPlacement, unityGameId,
        settings.admobTestMode, settings.unityTestMode, settings.adsEnabled, settings.bannerEnabled
    ) {
        mutableStateOf(false)
    }

    if (bannerFailed && !bannerLoaded) {
        return
    }

    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp),
        contentAlignment = Alignment.Center
    ) {
        val widthDp = maxWidth.value.toInt().coerceAtLeast(320)
        val admobBannerSize = remember(widthDp) {
            AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp)
        }

        val admobContainer = remember(placementTag, network, admobUnit, settings.admobTestMode, widthDp) {
            if (network == AdNetworkType.ADMOB) FrameLayout(context) else null
        }
        val unityContainer = remember(placementTag, network, unityPlacement, unityGameId, settings.unityTestMode) {
            if (network == AdNetworkType.UNITY) FrameLayout(context) else null
        }
        var activeAdView by remember(placementTag, network, admobUnit, settings.admobTestMode, widthDp) {
            mutableStateOf<AdView?>(null)
        }
        var unityBannerView by remember(placementTag, network, unityPlacement, unityGameId, settings.unityTestMode) {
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
            placementTag, network, admobContainer, admobUnit, admobBannerSize,
            unityContainer, unityPlacement, unityGameId, settings.admobTestMode, settings.unityTestMode
        ) {
            bannerLoaded = false
            bannerFailed = false
            var localAdView: AdView? = null

            if (network == AdNetworkType.ADMOB && admobContainer != null) {
                val adView = AdView(context).apply {
                    setAdSize(admobBannerSize)
                    adUnitId = admobUnit
                    adListener = object : AdListener() {
                        override fun onAdLoaded() {
                            bannerLoaded = true
                            bannerFailed = false
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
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
                    if (adView.isAttachedToWindow || admobContainer.isAttachedToWindow) {
                        adView.loadAd(AdRequest.Builder().build())
                    } else {
                        adView.loadAd(AdRequest.Builder().build())
                    }
                    adView.resume()
                }
            } else if (network == AdNetworkType.UNITY && activity != null && unityContainer != null) {
                unifiedAdsManager.ensureUnityInitialized(unityGameId, settings.unityTestMode) {
                    activity.runOnUiThread {
                        unityBannerView?.let { prev ->
                            prev.listener = null
                            (prev.parent as? ViewGroup)?.removeView(prev)
                            prev.destroy()
                        }
                        val banner = BannerView(activity, unityPlacement, UnityBannerSize(320, 50)).apply {
                            listener = object : BannerView.IListener {
                                override fun onBannerLoaded(view: BannerView) {
                                    bannerLoaded = true
                                    bannerFailed = false
                                }

                                override fun onBannerShown(view: BannerView) {}
                                override fun onBannerClick(view: BannerView) {}
                                override fun onBannerFailedToLoad(view: BannerView, errorInfo: BannerErrorInfo) {
                                    Log.w("ArenaBannerAdSlot", "Unity banner failed ($placementTag): ${errorInfo.errorMessage}")
                                    bannerLoaded = false
                                    bannerFailed = true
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
                        unityContainer.post { banner.load() }
                    }
                }
            }

            onDispose {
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
                            .height(56.dp)
                    )
                }
            }
            AdNetworkType.UNITY -> {
                if (unityContainer != null) {
                    AndroidView(
                        factory = { unityContainer },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                    )
                }
            }
        }
    }
}
