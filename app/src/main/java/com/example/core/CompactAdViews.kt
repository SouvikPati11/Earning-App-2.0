package com.example.core

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.data.model.AdAnalyticsEventType
import com.example.data.model.AdFormatType
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.domain.AdsWaterfallPolicy
import com.facebook.ads.AdOptionsView
import com.facebook.ads.MediaView as MetaMediaView
import com.facebook.ads.NativeAd as MetaNativeAd
import com.facebook.ads.NativeAdLayout as MetaNativeAdLayout
import com.facebook.ads.NativeBannerAd as MetaNativeBannerAd
import com.facebook.ads.NativeBannerAdView as MetaNativeBannerAdView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.nativead.MediaView as AdMobMediaView
import com.google.android.gms.ads.nativead.NativeAd as AdMobNativeAd
import com.google.android.gms.ads.nativead.NativeAdView as AdMobNativeAdView
import com.unity3d.services.banners.BannerErrorInfo
import com.unity3d.services.banners.BannerView
import com.unity3d.services.banners.UnityBannerSize

private fun Context.dpToPx(dp: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), resources.displayMetrics).toInt()

/**
 * Unified, lifecycle-safe compact ad slot supporting:
 * - BANNER (AdMob adaptive, Meta 320x50, Unity 320x50)
 * - MEDIUM_RECTANGLE (AdMob 300x250, Meta 300x250, Unity 300x250)
 * - NATIVE (AdMob NativeAdView, Meta NativeAdLayout)
 * - NATIVE_BANNER (Meta NativeBannerAdView.Type.HEIGHT_100)
 *
 * Guarantees:
 * - Uses Admin-configured placement network, format, and Ad Unit ID (with safe fallback if enabled).
 * - Never renders a blank container: collapses completely (0.dp / early return) when unfilled,
 *   disabled, unsupported, or offline.
 * - Cleans up listeners and destroys SDK ad objects on disposal.
 */
@Composable
fun ArenaCompactAdSlot(
    settings: AdMobSettingsPayload,
    unifiedAdsManager: UnifiedAdsManager,
    placementKey: String,
    userRemoveAdsUnlocked: Boolean = false,
    modifier: Modifier = Modifier
) {
    val normalizedKey = AdMobSettingsPayload.normalizePlacementKey(placementKey)
    val safeSettings = settings.withProductionAdDefaults()
    val candidates = remember(
        normalizedKey,
        safeSettings.adsEnabled,
        safeSettings.bannerEnabled,
        safeSettings.homeBannerEnabled,
        safeSettings.earnBannerEnabled,
        safeSettings.admobEnabled,
        safeSettings.admobTestMode,
        safeSettings.bannerUnitId,
        safeSettings.admobNativeUnitId,
        safeSettings.unityEnabled,
        safeSettings.unityTestMode,
        safeSettings.unityGameId,
        safeSettings.unityBannerPlacement,
        safeSettings.metaEnabled,
        safeSettings.metaTestMode,
        safeSettings.metaPlacementBanner,
        safeSettings.metaPlacementMediumRectangle,
        safeSettings.metaPlacementNative,
        safeSettings.metaPlacementNativeBanner,
        safeSettings.fallbackEnabled,
        safeSettings.priorityOrder,
        safeSettings.placementConfigs[normalizedKey],
        userRemoveAdsUnlocked
    ) {
        AdsWaterfallPolicy.resolvePlacementCandidates(
            placementKey = normalizedKey,
            settings = safeSettings,
            formatOverride = null,
            isCashRewardPlacement = false,
            userRemoveAdsUnlocked = userRemoveAdsUnlocked,
            forceTestMode = BuildConfig.DEBUG
        ).filter { it.format in AdsWaterfallPolicy.COMPACT_PAGE_FORMATS }
    }
    if (candidates.isEmpty()) return

    val context = LocalContext.current
    if (!context.isNetworkAvailable()) return

    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current

    val candidateListKey = remember(normalizedKey, candidates) {
        candidates.joinToString("|") { "${it.network.name}:${it.format.name}:${it.unitId}:${it.useTestMode}" }
    }
    var attemptIndex by remember(candidateListKey) { mutableIntStateOf(0) }
    val candidate = candidates.getOrNull(attemptIndex) ?: return
    val stableSlotKey = "$normalizedKey|${candidate.network.name}|${candidate.format.name}|${candidate.unitId}|${candidate.useTestMode}"

    var adLoaded by remember(stableSlotKey) { mutableStateOf(false) }
    var adFailed by remember(stableSlotKey) { mutableStateOf(false) }

    val advanceOrCollapse: () -> Unit = {
        if (attemptIndex + 1 < candidates.size) {
            attemptIndex += 1
        } else {
            adLoaded = false
            adFailed = true
        }
    }

    if (adFailed && !adLoaded) return

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (!adLoaded) {
                    // Keep 1.dp height while loading so AndroidView attaches and measures reliably on real devices.
                    Modifier
                        .height(1.dp)
                        .alpha(0f)
                } else {
                    when (candidate.format) {
                        AdFormatType.BANNER -> Modifier.wrapContentHeight()
                        AdFormatType.MEDIUM_RECTANGLE -> Modifier
                            .wrapContentHeight()
                            .padding(vertical = 4.dp)
                        AdFormatType.NATIVE,
                        AdFormatType.NATIVE_BANNER -> Modifier
                            .wrapContentHeight()
                            .padding(vertical = 4.dp)
                        else -> Modifier.height(0.dp)
                    }
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        val widthDp = AdIdSafetyPolicy.bucketWidthDp(maxWidth.value.toInt())
        val hostContainer = remember(stableSlotKey, widthDp) {
            FrameLayout(context).apply {
                clipToPadding = true
                clipChildren = true
            }
        }

        var activeAdMobView by remember(stableSlotKey, widthDp) { mutableStateOf<AdView?>(null) }
        var activeAdMobNative by remember(stableSlotKey) { mutableStateOf<AdMobNativeAd?>(null) }
        var activeUnityView by remember(stableSlotKey) { mutableStateOf<BannerView?>(null) }
        var activeMetaView by remember(stableSlotKey) { mutableStateOf<com.facebook.ads.AdView?>(null) }
        var activeMetaNative by remember(stableSlotKey) { mutableStateOf<MetaNativeAd?>(null) }
        var activeMetaNativeBanner by remember(stableSlotKey) { mutableStateOf<MetaNativeBannerAd?>(null) }

        DisposableEffect(lifecycleOwner, activeAdMobView) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> activeAdMobView?.resume()
                    Lifecycle.Event.ON_PAUSE -> activeAdMobView?.pause()
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        DisposableEffect(stableSlotKey, widthDp, settings.unityGameId) {
            adLoaded = false
            adFailed = false
            var disposed = false

            when (candidate.format) {
                AdFormatType.BANNER,
                AdFormatType.MEDIUM_RECTANGLE -> {
                    val isMrec = candidate.format == AdFormatType.MEDIUM_RECTANGLE
                    when (candidate.network) {
                        AdNetworkType.ADMOB -> {
                            val unitId = unifiedAdsManager.adMobManager.resolveBannerUnitId(
                                candidate.unitId,
                                candidate.useTestMode
                            )
                            val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.ADMOB, candidate.format, "$normalizedKey:$unitId")
                            val gate = if (unitId.isBlank()) null else unifiedAdsManager.coordinator.canStartLoad(
                                slotKey, AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS, maxAutoRetries = 3
                            )
                            if (unitId.isBlank() || gate != LoadGateDecision.Allowed) {
                                unifiedAdsManager.recordDiagnostic(
                                    network = AdNetworkType.ADMOB,
                                    stage = if (unitId.isBlank()) AdDiagnosticStage.FAILED else AdDiagnosticStage.COOLDOWN,
                                    format = candidate.format,
                                    placement = normalizedKey,
                                    unitId = unitId,
                                    errorCode = if (unitId.isBlank()) "NO_ID" else "",
                                    message = if (unitId.isBlank()) "Missing AdMob unit ID" else AdRewardedStateResolver.formatWaitMessage(gate!!, "AdMob")
                                )
                                advanceOrCollapse()
                            } else {
                                val size = if (isMrec) {
                                    AdSize.MEDIUM_RECTANGLE
                                } else {
                                    AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp)
                                }
                                val maskedAdMobUnit = AdIdSafetyPolicy.maskUnitId(unitId)
                                unifiedAdsManager.coordinator.onLoadStarted(slotKey)
                                unifiedAdsManager.adMobManager.reportSlotStatus(
                                    candidate.format, normalizedKey, AdRuntimeStatus.LOADING, testMode = candidate.useTestMode, lastUnitIdMasked = maskedAdMobUnit
                                )
                                unifiedAdsManager.recordAnalytics(
                                    AdNetworkType.ADMOB, candidate.format, placementKey,
                                    AdAnalyticsEventType.REQUEST, unitId
                                )
                                val adView = AdView(context).apply {
                                    setAdSize(size)
                                    adUnitId = unitId
                                    adListener = object : AdListener() {
                                        override fun onAdLoaded() {
                                            if (disposed) return
                                            unifiedAdsManager.coordinator.onLoadSucceeded(slotKey)
                                            unifiedAdsManager.adMobManager.reportSlotStatus(
                                                candidate.format, normalizedKey, AdRuntimeStatus.LOADED, testMode = candidate.useTestMode, lastUnitIdMasked = maskedAdMobUnit
                                            )
                                            adLoaded = true
                                            adFailed = false
                                            unifiedAdsManager.recordAnalytics(
                                                AdNetworkType.ADMOB, candidate.format, placementKey,
                                                AdAnalyticsEventType.LOAD, unitId
                                            )
                                        }

                                        override fun onAdImpression() {
                                            if (disposed) return
                                            unifiedAdsManager.adMobManager.reportSlotStatus(
                                                candidate.format, normalizedKey, AdRuntimeStatus.SHOWING, testMode = candidate.useTestMode, lastUnitIdMasked = maskedAdMobUnit
                                            )
                                            unifiedAdsManager.recordAnalytics(
                                                AdNetworkType.ADMOB, candidate.format, placementKey,
                                                AdAnalyticsEventType.IMPRESSION, unitId
                                            )
                                        }

                                        override fun onAdFailedToLoad(error: LoadAdError) {
                                            if (disposed) return
                                            val isNoFill = AdLoadCoordinator.isAdMobNoFill(error.code)
                                            unifiedAdsManager.coordinator.onLoadFailed(slotKey, error.code.toString(), error.message, isNoFill = isNoFill)
                                            unifiedAdsManager.adMobManager.reportSlotStatus(
                                                candidate.format, normalizedKey,
                                                if (isNoFill) AdRuntimeStatus.NO_FILL else AdRuntimeStatus.FAILED,
                                                error.code.toString(), error.message, candidate.useTestMode,
                                                lastUnitIdMasked = maskedAdMobUnit
                                            )
                                            unifiedAdsManager.recordAnalytics(
                                                AdNetworkType.ADMOB, candidate.format, placementKey,
                                                AdAnalyticsEventType.FAILURE, unitId,
                                                error.code.toString(), error.message
                                            )
                                            advanceOrCollapse()
                                        }
                                    }
                                }
                                activeAdMobView = adView
                                hostContainer.removeAllViews()
                                hostContainer.addView(
                                    adView,
                                    FrameLayout.LayoutParams(
                                        if (isMrec) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.WRAP_CONTENT,
                                        Gravity.CENTER
                                    )
                                )
                                hostContainer.post {
                                    if (!disposed) {
                                        adView.loadAd(AdRequest.Builder().build())
                                        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                            adView.resume()
                                        }
                                    }
                                }
                            }
                        }

                        AdNetworkType.UNITY -> {
                            val unityGameId = settings.unityGameId.trim().ifBlank { UnifiedAdsManager.DEFAULT_UNITY_GAME_ID }
                            val unityPlacement = candidate.unitId.trim()
                            val slotKey = AdLoadCoordinator.slotKey(AdNetworkType.UNITY, candidate.format, "$normalizedKey:$unityPlacement")
                            val gate = if (unityPlacement.isBlank()) null else unifiedAdsManager.coordinator.canStartLoad(
                                slotKey, AdLoadCoordinator.DEFAULT_MIN_RELOAD_MS, maxAutoRetries = 3
                            )
                            if (activity == null || unityPlacement.isBlank() ||
                                unifiedAdsManager.hasUnityModeConflict(unityGameId, candidate.useTestMode) ||
                                gate != LoadGateDecision.Allowed
                            ) {
                                val msg = when {
                                    unityPlacement.isBlank() -> "Missing Unity placement ID"
                                    unifiedAdsManager.hasUnityModeConflict(unityGameId, candidate.useTestMode) -> "Unity mode conflict — restart app"
                                    gate != null && gate != LoadGateDecision.Allowed -> AdRewardedStateResolver.formatWaitMessage(gate, "Unity")
                                    else -> "Activity unavailable"
                                }
                                unifiedAdsManager.recordDiagnostic(
                                    network = AdNetworkType.UNITY,
                                    stage = if (gate != null && gate != LoadGateDecision.Allowed) AdDiagnosticStage.COOLDOWN else AdDiagnosticStage.FAILED,
                                    format = candidate.format,
                                    placement = normalizedKey,
                                    unitId = unityPlacement,
                                    message = msg
                                )
                                advanceOrCollapse()
                            } else {
                                val bannerSize = if (isMrec) UnityBannerSize(300, 250) else UnityBannerSize(320, 50)
                                unifiedAdsManager.ensureUnityInitialized(
                                    gameId = unityGameId,
                                    testMode = candidate.useTestMode,
                                    onInitialized = {
                                        if (disposed) return@ensureUnityInitialized
                                        activity.runOnUiThread {
                                            if (disposed) return@runOnUiThread
                                            unifiedAdsManager.coordinator.onLoadStarted(slotKey)
                                            unifiedAdsManager.updateUnityStatus(AdRuntimeStatus.LOADING, candidate.format, normalizedKey, testMode = candidate.useTestMode, lastUnitIdMasked = unityPlacement)
                                            unifiedAdsManager.recordAnalytics(
                                                AdNetworkType.UNITY, candidate.format, placementKey,
                                                AdAnalyticsEventType.REQUEST, unityPlacement
                                            )
                                            val banner = BannerView(activity, unityPlacement, bannerSize).apply {
                                                listener = object : BannerView.IListener {
                                                    override fun onBannerLoaded(view: BannerView) {
                                                        activity.runOnUiThread {
                                                            if (!disposed) {
                                                                unifiedAdsManager.coordinator.onLoadSucceeded(slotKey)
                                                                unifiedAdsManager.updateUnityStatus(AdRuntimeStatus.LOADED, candidate.format, normalizedKey, testMode = candidate.useTestMode, lastUnitIdMasked = unityPlacement)
                                                                adLoaded = true
                                                                adFailed = false
                                                                unifiedAdsManager.recordAnalytics(
                                                                    AdNetworkType.UNITY, candidate.format, placementKey,
                                                                    AdAnalyticsEventType.LOAD, unityPlacement
                                                                )
                                                            }
                                                        }
                                                    }

                                                    override fun onBannerShown(view: BannerView) {
                                                        activity.runOnUiThread {
                                                            unifiedAdsManager.updateUnityStatus(AdRuntimeStatus.SHOWING, candidate.format, normalizedKey, testMode = candidate.useTestMode, lastUnitIdMasked = unityPlacement)
                                                            unifiedAdsManager.recordAnalytics(
                                                                AdNetworkType.UNITY, candidate.format, placementKey,
                                                                AdAnalyticsEventType.IMPRESSION, unityPlacement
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
                                                                    format = candidate.format,
                                                                    placement = normalizedKey,
                                                                    errorCode = code,
                                                                    errorMessage = msg,
                                                                    testMode = candidate.useTestMode,
                                                                    nextRetryAtMillis = unifiedAdsManager.coordinator.nextAllowedLoadAtMs(slotKey),
                                                                    lastUnitIdMasked = unityPlacement
                                                                )
                                                                unifiedAdsManager.recordAnalytics(
                                                                    AdNetworkType.UNITY, candidate.format, placementKey,
                                                                    AdAnalyticsEventType.FAILURE, unityPlacement,
                                                                    code, msg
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
                                                FrameLayout.LayoutParams(
                                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                                    ViewGroup.LayoutParams.WRAP_CONTENT,
                                                    Gravity.CENTER
                                                )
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
                            val metaSize = if (isMrec) {
                                com.facebook.ads.AdSize.RECTANGLE_HEIGHT_250
                            } else {
                                com.facebook.ads.AdSize.BANNER_HEIGHT_50
                            }
                            val metaView = unifiedAdsManager.metaAdapter.createBannerAdView(
                                placementId = candidate.unitId,
                                testMode = candidate.useTestMode,
                                placementTag = placementKey,
                                adSize = metaSize,
                                formatType = candidate.format,
                                onLoaded = {
                                    if (!disposed) {
                                        adLoaded = true
                                        adFailed = false
                                    }
                                },
                                onFailed = {
                                    if (!disposed) advanceOrCollapse()
                                }
                            )
                            if (metaView == null) {
                                advanceOrCollapse()
                            } else {
                                activeMetaView = metaView
                                hostContainer.removeAllViews()
                                hostContainer.addView(
                                    metaView,
                                    FrameLayout.LayoutParams(
                                        if (isMrec) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.WRAP_CONTENT,
                                        Gravity.CENTER
                                    )
                                )
                            }
                        }
                    }
                }

                AdFormatType.NATIVE -> {
                    when (candidate.network) {
                        AdNetworkType.ADMOB -> {
                            unifiedAdsManager.adMobManager.loadNativeAd(
                                configuredUnitId = candidate.unitId,
                                useTestIds = candidate.useTestMode,
                                placementTag = placementKey,
                                onLoaded = { nativeAd ->
                                    if (disposed) {
                                        nativeAd.destroy()
                                        return@loadNativeAd
                                    }
                                    activeAdMobNative?.destroy()
                                    activeAdMobNative = nativeAd
                                    hostContainer.removeAllViews()
                                    hostContainer.addView(
                                        buildAdMobNativeAdView(context, nativeAd),
                                        FrameLayout.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.WRAP_CONTENT
                                        )
                                    )
                                    adLoaded = true
                                    adFailed = false
                                },
                                onFailed = {
                                    if (!disposed) advanceOrCollapse()
                                }
                            )
                        }

                        AdNetworkType.META -> {
                            val req = unifiedAdsManager.metaAdapter.loadNativeAd(
                                placementId = candidate.unitId,
                                testMode = candidate.useTestMode,
                                placementTag = placementKey,
                                onLoaded = { metaNative ->
                                    if (disposed) {
                                        metaNative.destroy()
                                        return@loadNativeAd
                                    }
                                    hostContainer.removeAllViews()
                                    hostContainer.addView(
                                        buildMetaNativeAdView(context, metaNative),
                                        FrameLayout.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.WRAP_CONTENT
                                        )
                                    )
                                    adLoaded = true
                                    adFailed = false
                                },
                                onFailed = {
                                    if (!disposed) advanceOrCollapse()
                                }
                            )
                            if (req == null) advanceOrCollapse() else activeMetaNative = req
                        }

                        AdNetworkType.UNITY -> advanceOrCollapse()
                    }
                }

                AdFormatType.NATIVE_BANNER -> {
                    if (candidate.network == AdNetworkType.META) {
                        val req = unifiedAdsManager.metaAdapter.loadNativeBannerAd(
                            placementId = candidate.unitId,
                            testMode = candidate.useTestMode,
                            placementTag = placementKey,
                            onLoaded = { metaBanner ->
                                if (disposed) {
                                    metaBanner.destroy()
                                    return@loadNativeBannerAd
                                }
                                hostContainer.removeAllViews()
                                val rendered = MetaNativeBannerAdView.render(
                                    context,
                                    metaBanner,
                                    MetaNativeBannerAdView.Type.HEIGHT_100
                                )
                                val wrapper = MetaNativeAdLayout(context).apply {
                                    addView(
                                        rendered,
                                        FrameLayout.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.WRAP_CONTENT
                                        )
                                    )
                                }
                                hostContainer.addView(
                                    wrapper,
                                    FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.WRAP_CONTENT
                                    )
                                )
                                adLoaded = true
                                adFailed = false
                            },
                            onFailed = {
                                if (!disposed) advanceOrCollapse()
                            }
                        )
                        if (req == null) advanceOrCollapse() else activeMetaNativeBanner = req
                    } else {
                        advanceOrCollapse()
                    }
                }

                else -> advanceOrCollapse()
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

                activeAdMobNative?.destroy()
                activeAdMobNative = null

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

                activeMetaNative?.let { mn ->
                    mn.unregisterView()
                    mn.destroy()
                }
                activeMetaNative = null

                activeMetaNativeBanner?.let { mb ->
                    mb.unregisterView()
                    mb.destroy()
                }
                activeMetaNativeBanner = null

                hostContainer.removeAllViews()
            }
        }

        val innerModifier = if (adLoaded && candidate.format == AdFormatType.MEDIUM_RECTANGLE) {
            Modifier
                .width(300.dp)
                .height(250.dp)
        } else if (adLoaded) {
            Modifier
                .fillMaxWidth()
                .wrapContentHeight()
        } else {
            Modifier
                .fillMaxWidth()
                .height(0.dp)
        }

        AndroidView(
            factory = { hostContainer },
            modifier = innerModifier
        )
    }
}

private fun buildAdMobNativeAdView(context: Context, nativeAd: AdMobNativeAd): AdMobNativeAdView {
    val adView = AdMobNativeAdView(context)
    val card = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val pad = context.dpToPx(12)
        setPadding(pad, pad, pad, pad)
        background = GradientDrawable().apply {
            cornerRadius = context.dpToPx(16).toFloat()
            setColor(AndroidColor.WHITE)
            setStroke(context.dpToPx(1), AndroidColor.parseColor("#E2E8F0"))
        }
    }

    val headerRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val iconView = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        layoutParams = LinearLayout.LayoutParams(context.dpToPx(40), context.dpToPx(40)).apply {
            marginEnd = context.dpToPx(10)
        }
    }
    val textCol = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    val badgeRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val adBadge = TextView(context).apply {
        text = "AD"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
        setTypeface(null, Typeface.BOLD)
        setTextColor(AndroidColor.WHITE)
        setPadding(context.dpToPx(5), context.dpToPx(1), context.dpToPx(5), context.dpToPx(1))
        background = GradientDrawable().apply {
            cornerRadius = context.dpToPx(4).toFloat()
            setColor(AndroidColor.parseColor("#3B82F6"))
        }
    }
    val headlineView = TextView(context).apply {
        text = nativeAd.headline.orEmpty()
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTypeface(null, Typeface.BOLD)
        setTextColor(AndroidColor.parseColor("#0F172A"))
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = context.dpToPx(6)
        }
    }
    badgeRow.addView(adBadge)
    badgeRow.addView(headlineView)

    val bodyView = TextView(context).apply {
        text = nativeAd.body.orEmpty()
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setTextColor(AndroidColor.parseColor("#475569"))
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        visibility = if (nativeAd.body.isNullOrBlank()) View.GONE else View.VISIBLE
    }
    textCol.addView(badgeRow)
    textCol.addView(bodyView)

    if (nativeAd.icon != null) {
        iconView.setImageDrawable(nativeAd.icon?.drawable)
        headerRow.addView(iconView)
    }
    headerRow.addView(textCol)
    card.addView(headerRow)

    val mediaView = AdMobMediaView(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            context.dpToPx(120)
        ).apply {
            topMargin = context.dpToPx(8)
        }
    }
    if (nativeAd.mediaContent != null) {
        mediaView.mediaContent = nativeAd.mediaContent
        card.addView(mediaView)
    }

    val ctaButton = Button(context).apply {
        text = nativeAd.callToAction.orEmpty()
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTypeface(null, Typeface.BOLD)
        setTextColor(AndroidColor.WHITE)
        background = GradientDrawable().apply {
            cornerRadius = context.dpToPx(10).toFloat()
            setColor(AndroidColor.parseColor("#2563EB"))
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            context.dpToPx(42)
        ).apply {
            topMargin = context.dpToPx(8)
        }
        visibility = if (nativeAd.callToAction.isNullOrBlank()) View.GONE else View.VISIBLE
    }
    card.addView(ctaButton)

    adView.addView(card)
    adView.headlineView = headlineView
    adView.bodyView = bodyView
    adView.iconView = if (nativeAd.icon != null) iconView else null
    adView.mediaView = if (nativeAd.mediaContent != null) mediaView else null
    adView.callToActionView = if (nativeAd.callToAction.isNullOrBlank()) null else ctaButton
    adView.setNativeAd(nativeAd)
    return adView
}

private fun buildMetaNativeAdView(context: Context, nativeAd: MetaNativeAd): MetaNativeAdLayout {
    val nativeAdLayout = MetaNativeAdLayout(context)
    val card = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val pad = context.dpToPx(12)
        setPadding(pad, pad, pad, pad)
        background = GradientDrawable().apply {
            cornerRadius = context.dpToPx(16).toFloat()
            setColor(AndroidColor.WHITE)
            setStroke(context.dpToPx(1), AndroidColor.parseColor("#E2E8F0"))
        }
    }

    val headerRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val iconMediaView = MetaMediaView(context).apply {
        layoutParams = LinearLayout.LayoutParams(context.dpToPx(40), context.dpToPx(40)).apply {
            marginEnd = context.dpToPx(10)
        }
    }
    val textCol = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    val titleView = TextView(context).apply {
        text = nativeAd.advertiserName.orEmpty().ifBlank { nativeAd.adHeadline.orEmpty() }
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTypeface(null, Typeface.BOLD)
        setTextColor(AndroidColor.parseColor("#0F172A"))
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    val sponsoredView = TextView(context).apply {
        text = nativeAd.sponsoredTranslation.orEmpty().ifBlank { "Sponsored" }
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        setTextColor(AndroidColor.parseColor("#64748B"))
        maxLines = 1
    }
    textCol.addView(titleView)
    textCol.addView(sponsoredView)

    val adOptionsContainer = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(AdOptionsView(context, nativeAd, nativeAdLayout))
    }

    headerRow.addView(iconMediaView)
    headerRow.addView(textCol)
    headerRow.addView(adOptionsContainer)
    card.addView(headerRow)

    val bodyView = TextView(context).apply {
        text = nativeAd.adBodyText.orEmpty()
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setTextColor(AndroidColor.parseColor("#475569"))
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = context.dpToPx(6) }
        visibility = if (nativeAd.adBodyText.isNullOrBlank()) View.GONE else View.VISIBLE
    }
    card.addView(bodyView)

    val mediaView = MetaMediaView(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            context.dpToPx(120)
        ).apply { topMargin = context.dpToPx(8) }
    }
    card.addView(mediaView)

    val ctaButton = Button(context).apply {
        text = nativeAd.adCallToAction.orEmpty()
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTypeface(null, Typeface.BOLD)
        setTextColor(AndroidColor.WHITE)
        background = GradientDrawable().apply {
            cornerRadius = context.dpToPx(10).toFloat()
            setColor(AndroidColor.parseColor("#2563EB"))
        }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            context.dpToPx(42)
        ).apply { topMargin = context.dpToPx(8) }
        visibility = if (nativeAd.hasCallToAction()) View.VISIBLE else View.GONE
    }
    card.addView(ctaButton)

    nativeAdLayout.addView(card)
    val clickable = buildList<View> {
        add(titleView)
        add(mediaView)
        if (nativeAd.hasCallToAction()) add(ctaButton)
    }
    nativeAd.registerViewForInteraction(card, mediaView, iconMediaView, clickable)
    return nativeAdLayout
}
