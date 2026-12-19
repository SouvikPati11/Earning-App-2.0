package com.example.core

import android.app.Activity
import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.data.model.AdAnalyticsEventType
import com.example.data.model.AdFormatType
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.appopen.AppOpenAd
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Policy-safe Google AdMob App Open Ad Manager.
 * - Never fires on Auth, Wallet Withdrawal confirmation/submission, Support, or Admin screens.
 * - Enforces Admin cooldown (appOpenCooldownSeconds) and daily cap (appOpenDailyLimit).
 * - Cleans stale loads (> 4 hours per AdMob guidance) automatically.
 */
class AppOpenAdManager(
    context: Context,
    private val preferencesManager: PreferencesManager,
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
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var appOpenAd: AppOpenAd? = null
    private var loadedUnitId: String = ""
    private var loadedIsTestMode: Boolean? = null
    private var loadTimeMs: Long = 0L
    private var isLoading = false
    private val isShowing = AtomicBoolean(false)

    @Volatile
    var latestSettings: AdMobSettingsPayload = AdMobSettingsPayload()
    @Volatile
    var latestPreferences: UserPreferences = UserPreferences()
    @Volatile
    var isUserSignedIn: Boolean = false
    @Volatile
    var userRemoveAdsUnlocked: Boolean = false
    @Volatile
    var isSuppressedContext: Boolean = true

    private fun effectiveTestMode(settings: AdMobSettingsPayload): Boolean =
        BuildConfig.DEBUG || settings.admobTestMode

    fun resolveUnitId(settings: AdMobSettingsPayload): String {
        return if (effectiveTestMode(settings)) TEST_APP_OPEN_ID else settings.admobAppOpenUnitId.trim()
    }

    fun preloadIfEligible(settings: AdMobSettingsPayload) {
        latestSettings = settings
        if (!settings.adsEnabled || !settings.appOpenEnabled || !settings.admobEnabled) return
        if (userRemoveAdsUnlocked || !isUserSignedIn) return
        val unitId = resolveUnitId(settings)
        if (unitId.isBlank()) return
        loadAd(unitId, effectiveTestMode(settings))
    }

    private fun isAdAvailable(unitId: String, testMode: Boolean): Boolean {
        val ageMs = System.currentTimeMillis() - loadTimeMs
        return appOpenAd != null &&
            loadedUnitId == unitId &&
            loadedIsTestMode == testMode &&
            ageMs < FOUR_HOURS_MS
    }

    private fun loadAd(unitId: String, testMode: Boolean) {
        if (isLoading || isAdAvailable(unitId, testMode)) return
        isLoading = true
        onAnalytics(AdNetworkType.ADMOB, AdFormatType.APP_OPEN, "app_open", AdAnalyticsEventType.REQUEST, unitId, "", "")

        try {
            AppOpenAd.load(
                appContext,
                unitId,
                AdRequest.Builder().build(),
                object : AppOpenAd.AppOpenAdLoadCallback() {
                    override fun onAdLoaded(ad: AppOpenAd) {
                        isLoading = false
                        appOpenAd = ad
                        loadedUnitId = unitId
                        loadedIsTestMode = testMode
                        loadTimeMs = System.currentTimeMillis()
                        onAnalytics(AdNetworkType.ADMOB, AdFormatType.APP_OPEN, "app_open", AdAnalyticsEventType.LOAD, unitId, "", "")
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        isLoading = false
                        appOpenAd = null
                        onAnalytics(
                            AdNetworkType.ADMOB,
                            AdFormatType.APP_OPEN,
                            "app_open",
                            AdAnalyticsEventType.FAILURE,
                            unitId,
                            error.code.toString(),
                            error.message
                        )
                    }
                }
            )
        } catch (e: Exception) {
            isLoading = false
            appOpenAd = null
            Log.d(TAG, "AppOpen load exception: ${e.message}")
        }
    }

    fun showAdIfAvailable(activity: Activity?) {
        if (activity == null || activity.isFinishing || activity.isDestroyed) return
        val settings = latestSettings
        if (!settings.adsEnabled || !settings.appOpenEnabled || !settings.admobEnabled) return
        if (!isUserSignedIn || userRemoveAdsUnlocked || isSuppressedContext) return
        if (isShowing.get()) return

        val prefs = latestPreferences
        val now = System.currentTimeMillis()
        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))
        val todayCount = if (prefs.appOpenDateKey == todayKey) prefs.appOpenDailyCount else 0
        if (settings.appOpenDailyLimit > 0L && todayCount >= settings.appOpenDailyLimit) return
        val cooldownMs = settings.appOpenCooldownSeconds.coerceAtLeast(30L) * 1000L
        if (prefs.lastAppOpenAtMillis > 0L && (now - prefs.lastAppOpenAtMillis) < cooldownMs) return

        val unitId = resolveUnitId(settings)
        val useTest = effectiveTestMode(settings)
        if (unitId.isBlank()) return
        val ad = appOpenAd
        if (!isAdAvailable(unitId, useTest) || ad == null) {
            loadAd(unitId, useTest)
            return
        }

        if (!isShowing.compareAndSet(false, true)) return
        appOpenAd = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                onAnalytics(AdNetworkType.ADMOB, AdFormatType.APP_OPEN, "app_open", AdAnalyticsEventType.IMPRESSION, unitId, "", "")
                scope.launch { preferencesManager.recordAppOpenShown(todayKey, System.currentTimeMillis()) }
            }

            override fun onAdDismissedFullScreenContent() {
                isShowing.set(false)
                loadAd(unitId, useTest)
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                isShowing.set(false)
                onAnalytics(
                    AdNetworkType.ADMOB,
                    AdFormatType.APP_OPEN,
                    "app_open",
                    AdAnalyticsEventType.FAILURE,
                    unitId,
                    error.code.toString(),
                    error.message
                )
                loadAd(unitId, useTest)
            }
        }
        try {
            ad.show(activity)
        } catch (_: Exception) {
            isShowing.set(false)
        }
    }

    companion object {
        private const val TAG = "AppOpenAdManager"
        private const val FOUR_HOURS_MS = 4L * 60L * 60L * 1000L
        const val TEST_APP_OPEN_ID = "ca-app-pub-3940256099942544/9257395921"
    }
}
