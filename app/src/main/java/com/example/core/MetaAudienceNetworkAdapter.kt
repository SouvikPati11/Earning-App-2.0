package com.example.core

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.data.model.AdAnalyticsEventType
import com.example.data.model.AdFormatType
import com.example.data.model.AdNetworkType
import com.facebook.ads.Ad
import com.facebook.ads.AdError
import com.facebook.ads.AdListener
import com.facebook.ads.AdSettings
import com.facebook.ads.AdSize
import com.facebook.ads.AdView
import com.facebook.ads.AudienceNetworkAds
import com.facebook.ads.InterstitialAd
import com.facebook.ads.InterstitialAdListener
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
 * Banner, Interstitial, and Rewarded Video without mediation wrappers.
 */
class MetaAudienceNetworkAdapter(
    private val context: Context,
    private val onAnalytics: (
        network: AdNetworkType,
        format: AdFormatType,
        placement: String,
        eventType: AdAnalyticsEventType,
        unitId: String,
        errorCode: String,
        errorMessage: String
    ) -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val initStarted = AtomicBoolean(false)

    private var rewardedAd: RewardedVideoAd? = null
    private var loadedRewardedPlacement: String = ""
    private var rewardedReady = false

    private var interstitialAd: InterstitialAd? = null
    private var loadedInterstitialPlacement: String = ""
    private var interstitialReady = false

    private val _rewardedState = MutableStateFlow<AdLoadState>(AdLoadState.Idle)
    val rewardedState: StateFlow<AdLoadState> = _rewardedState.asStateFlow()

    private var pendingShow: PendingShow? = null
    private var pendingTimeout: Runnable? = null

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

    fun ensureInitialized(testMode: Boolean) {
        try {
            AdSettings.setTestMode(testMode)
            if (!AudienceNetworkAds.isInitialized(appContext) && initStarted.compareAndSet(false, true)) {
                AudienceNetworkAds.buildInitSettings(appContext)
                    .withInitListener { result ->
                        Log.d(TAG, "Meta Audience Network init: ${result.isSuccess} - ${result.message}")
                    }
                    .initialize()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Meta SDK init warning: ${e.message}")
        }
    }

    fun clearCachedAds() {
        runOnMain {
            cancelPendingShow()
            rewardedAd?.destroy()
            rewardedAd = null
            loadedRewardedPlacement = ""
            rewardedReady = false

            interstitialAd?.destroy()
            interstitialAd = null
            loadedInterstitialPlacement = ""
            interstitialReady = false
            _rewardedState.value = AdLoadState.Idle
        }
    }

    fun cancelPendingShow() {
        runOnMain {
            pendingTimeout?.let { mainHandler.removeCallbacks(it) }
            pendingTimeout = null
            pendingShow = null
        }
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
        forceReload: Boolean = false
    ) {
        runOnMain {
            val clean = placementId.trim()
            if (clean.isEmpty()) {
                _rewardedState.value = AdLoadState.Failed("Meta Rewarded Placement ID is not configured.")
                failPending("Meta Rewarded Placement ID is not configured.")
                return@runOnMain
            }
            ensureInitialized(testMode)
            if (!forceReload && isRewardedReady(clean)) {
                _rewardedState.value = AdLoadState.Ready
                return@runOnMain
            }
            rewardedAd?.destroy()
            rewardedAd = null
            rewardedReady = false
            loadedRewardedPlacement = clean
            _rewardedState.value = AdLoadState.Loading
            onAnalytics(AdNetworkType.META, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.REQUEST, clean, "", "")

            try {
                val ad = RewardedVideoAd(appContext, clean)
                val earnedGuard = AtomicBoolean(false)
                val listener = object : RewardedVideoAdListener {
                    override fun onError(adObj: Ad?, error: AdError?) {
                        runOnMain {
                            rewardedReady = false
                            val msg = error?.errorMessage?.ifBlank { "Meta error ${error.errorCode}" } ?: "Meta rewarded error"
                            val code = error?.errorCode?.toString().orEmpty()
                            _rewardedState.value = AdLoadState.Failed(msg)
                            onAnalytics(AdNetworkType.META, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, clean, code, msg)
                            failPending(msg)
                        }
                    }

                    override fun onAdLoaded(adObj: Ad?) {
                        runOnMain {
                            if (loadedRewardedPlacement != clean) return@runOnMain
                            rewardedReady = true
                            _rewardedState.value = AdLoadState.Ready
                            onAnalytics(AdNetworkType.META, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.LOAD, clean, "", "")
                            val pending = pendingShow
                            if (pending != null && pending.placementId == clean) {
                                pendingTimeout?.let { mainHandler.removeCallbacks(it) }
                                pendingTimeout = null
                                pendingShow = null
                                presentRewardedInternal(ad, pending, earnedGuard)
                            }
                        }
                    }

                    override fun onAdClicked(adObj: Ad?) {}

                    override fun onLoggingImpression(adObj: Ad?) {
                        onAnalytics(AdNetworkType.META, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.IMPRESSION, clean, "", "")
                    }

                    override fun onRewardedVideoCompleted() {
                        runOnMain {
                            if (earnedGuard.compareAndSet(false, true)) {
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
                            val cb = activeRewardedCallbacks
                            activeRewardedCallbacks = null
                            ad.destroy()
                            rewardedAd = null
                            if (!earnedGuard.get()) {
                                cb?.onDismissedWithoutReward?.invoke()
                            }
                            loadRewardedAd(clean, testMode, placementTag, forceReload = true)
                        }
                    }
                }
                rewardedAd = ad
                ad.loadAd(
                    ad.buildLoadAdConfig()
                        .withAdListener(listener)
                        .build()
                )
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Meta rewarded load error"
                _rewardedState.value = AdLoadState.Failed(msg)
                onAnalytics(AdNetworkType.META, AdFormatType.REWARDED, placementTag, AdAnalyticsEventType.FAILURE, clean, "EXC", msg)
                failPending(msg)
            }
        }
    }

    private data class ActiveRewardedCallbacks(
        val onEarned: (unitId: String) -> Unit,
        val onDismissedWithoutReward: () -> Unit
    )

    private var activeRewardedCallbacks: ActiveRewardedCallbacks? = null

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
            if (clean.isEmpty()) {
                onFailedToShow("Meta Rewarded Placement ID is not configured.")
                return@runOnMain
            }
            if (activity.isFinishing || activity.isDestroyed) {
                onFailedToShow("Screen closing before ad could open.")
                return@runOnMain
            }
            val current = rewardedAd
            if (isRewardedReady(clean) && current != null) {
                cancelPendingShow()
                presentRewardedInternal(
                    ad = current,
                    pending = PendingShow(
                        activityRef = WeakReference(activity),
                        userId = userId,
                        placementId = clean,
                        placementTag = placementTag,
                        testMode = testMode,
                        onEarnedReward = onEarnedReward,
                        onDismissedWithoutReward = onDismissedWithoutReward,
                        onFailedToShow = onFailedToShow
                    ),
                    earnedGuard = AtomicBoolean(false)
                )
                return@runOnMain
            }

            pendingTimeout?.let { mainHandler.removeCallbacks(it) }
            pendingShow = PendingShow(
                activityRef = WeakReference(activity),
                userId = userId,
                placementId = clean,
                placementTag = placementTag,
                testMode = testMode,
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
            loadRewardedAd(clean, testMode, placementTag, forceReload = true)
        }
    }

    private fun presentRewardedInternal(
        ad: RewardedVideoAd,
        pending: PendingShow,
        earnedGuard: AtomicBoolean
    ) {
        val act = pending.activityRef.get()
        if (act == null || act.isFinishing || act.isDestroyed || !ad.isAdLoaded || ad.isAdInvalidated) {
            pending.onFailedToShow("Meta Rewarded Ad is not ready.")
            return
        }
        rewardedReady = false
        val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val claimId = "ad_meta_${pending.userId}_${dateKey}_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        activeRewardedCallbacks = ActiveRewardedCallbacks(
            onEarned = { unitId -> pending.onEarnedReward(unitId, claimId) },
            onDismissedWithoutReward = pending.onDismissedWithoutReward
        )
        try {
            ad.show()
        } catch (e: Exception) {
            activeRewardedCallbacks = null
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

    fun isInterstitialReady(placementId: String): Boolean {
        val clean = placementId.trim()
        return clean.isNotEmpty() && loadedInterstitialPlacement == clean && interstitialReady &&
            (interstitialAd?.isAdLoaded == true) && (interstitialAd?.isAdInvalidated == false)
    }

    fun loadInterstitial(placementId: String, testMode: Boolean, placementTag: String = "interstitial") {
        runOnMain {
            val clean = placementId.trim()
            if (clean.isEmpty()) return@runOnMain
            ensureInitialized(testMode)
            if (isInterstitialReady(clean)) return@runOnMain
            interstitialAd?.destroy()
            interstitialAd = null
            interstitialReady = false
            loadedInterstitialPlacement = clean
            onAnalytics(AdNetworkType.META, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.REQUEST, clean, "", "")

            try {
                val ad = InterstitialAd(appContext, clean)
                val listener = object : InterstitialAdListener {
                    override fun onInterstitialDisplayed(p0: Ad?) {}
                    override fun onInterstitialDismissed(p0: Ad?) {
                        runOnMain {
                            interstitialReady = false
                            ad.destroy()
                            interstitialAd = null
                            activeInterstitialClosed?.invoke()
                            activeInterstitialClosed = null
                            loadInterstitial(clean, testMode, placementTag)
                        }
                    }

                    override fun onError(p0: Ad?, error: AdError?) {
                        runOnMain {
                            interstitialReady = false
                            val msg = error?.errorMessage.orEmpty()
                            val code = error?.errorCode?.toString().orEmpty()
                            onAnalytics(AdNetworkType.META, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.FAILURE, clean, code, msg)
                            activeInterstitialClosed?.invoke()
                            activeInterstitialClosed = null
                        }
                    }

                    override fun onAdLoaded(p0: Ad?) {
                        runOnMain {
                            if (loadedInterstitialPlacement == clean) {
                                interstitialReady = true
                                onAnalytics(AdNetworkType.META, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.LOAD, clean, "", "")
                            }
                        }
                    }

                    override fun onAdClicked(p0: Ad?) {}
                    override fun onLoggingImpression(p0: Ad?) {
                        onAnalytics(AdNetworkType.META, AdFormatType.INTERSTITIAL, placementTag, AdAnalyticsEventType.IMPRESSION, clean, "", "")
                    }
                }
                interstitialAd = ad
                ad.loadAd(ad.buildLoadAdConfig().withAdListener(listener).build())
            } catch (e: Exception) {
                Log.d(TAG, "Meta interstitial load exception: ${e.message}")
            }
        }
    }

    private var activeInterstitialClosed: (() -> Unit)? = null

    fun showInterstitialIfReady(
        placementId: String,
        testMode: Boolean,
        placementTag: String,
        onClosed: () -> Unit
    ): Boolean {
        val clean = placementId.trim()
        val ad = interstitialAd
        if (!isInterstitialReady(clean) || ad == null) {
            if (clean.isNotEmpty()) loadInterstitial(clean, testMode, placementTag)
            return false
        }
        interstitialReady = false
        val guard = AtomicBoolean(false)
        activeInterstitialClosed = {
            if (guard.compareAndSet(false, true)) onClosed()
        }
        return try {
            ad.show()
            true
        } catch (_: Exception) {
            activeInterstitialClosed = null
            false
        }
    }

    fun createBannerAdView(
        placementId: String,
        testMode: Boolean,
        placementTag: String,
        onLoaded: () -> Unit,
        onFailed: (String) -> Unit
    ): AdView? {
        val clean = placementId.trim()
        if (clean.isEmpty()) return null
        ensureInitialized(testMode)
        onAnalytics(AdNetworkType.META, AdFormatType.BANNER, placementTag, AdAnalyticsEventType.REQUEST, clean, "", "")
        return AdView(appContext, clean, AdSize.BANNER_HEIGHT_50).also { adView ->
            val listener = object : AdListener {
                override fun onError(ad: Ad?, error: AdError?) {
                    val msg = error?.errorMessage ?: "Meta banner failed"
                    val code = error?.errorCode?.toString().orEmpty()
                    onAnalytics(AdNetworkType.META, AdFormatType.BANNER, placementTag, AdAnalyticsEventType.FAILURE, clean, code, msg)
                    onFailed(msg)
                }

                override fun onAdLoaded(ad: Ad?) {
                    onAnalytics(AdNetworkType.META, AdFormatType.BANNER, placementTag, AdAnalyticsEventType.LOAD, clean, "", "")
                    onLoaded()
                }

                override fun onAdClicked(ad: Ad?) {}
                override fun onLoggingImpression(ad: Ad?) {
                    onAnalytics(AdNetworkType.META, AdFormatType.BANNER, placementTag, AdAnalyticsEventType.IMPRESSION, clean, "", "")
                }
            }
            adView.loadAd(adView.buildLoadAdConfig().withAdListener(listener).build())
        }
    }

    private companion object {
        const val TAG = "MetaAudienceNetwork"
    }
}
