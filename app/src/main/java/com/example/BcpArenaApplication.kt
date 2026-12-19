package com.example

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import com.example.core.AdMobConfigHelper
import com.example.core.AnalyticsManager
import com.example.core.AppOpenAdManager
import com.example.core.PreferencesManager
import com.example.data.model.AdAnalyticsEventType
import com.example.data.model.AdMobAppIdValidator
import com.example.data.repository.AdAnalyticsRepository
import com.example.notifications.NotificationPolicy
import com.facebook.ads.AdSettings
import com.facebook.ads.AudienceNetworkAds
import com.google.android.gms.ads.MobileAds
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

class BcpArenaApplication : Application(), Application.ActivityLifecycleCallbacks {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var preferencesManager: PreferencesManager
        private set
    lateinit var adAnalyticsRepository: AdAnalyticsRepository
        private set
    lateinit var appOpenAdManager: AppOpenAdManager
        private set

    private var startedActivityCount = 0
    private var currentActivityRef: WeakReference<Activity>? = null

    override fun onCreate() {
        super.onCreate()
        initFirebaseAndAppCheck()
        AnalyticsManager.init(this)
        AnalyticsManager.logAppOpen()
        logDailyActiveUserIfNeeded()
        preferencesManager = PreferencesManager(this)
        val db = FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
        adAnalyticsRepository = AdAnalyticsRepository(db, com.google.firebase.Firebase.auth)
        appOpenAdManager = AppOpenAdManager(this, preferencesManager) { network, format, placement, eventType, unitId, errCode, errMsg ->
            adAnalyticsRepository.logEvent(
                network = network,
                format = format,
                placement = placement,
                eventType = eventType,
                unitId = unitId,
                errorCode = errCode,
                errorMessage = errMsg
            )
            val analyticsEvent = when (eventType) {
                AdAnalyticsEventType.REQUEST -> AnalyticsManager.EVENT_AD_REQUEST
                AdAnalyticsEventType.LOAD -> AnalyticsManager.EVENT_AD_LOADED
                AdAnalyticsEventType.IMPRESSION -> AnalyticsManager.EVENT_AD_IMPRESSION
                AdAnalyticsEventType.COMPLETE -> AnalyticsManager.EVENT_AD_COMPLETED
                AdAnalyticsEventType.FAILURE -> AnalyticsManager.EVENT_AD_FAILED
            }
            AnalyticsManager.logAdEvent(
                eventName = analyticsEvent,
                network = network.name,
                format = format.name,
                placementKey = placement,
                failureReason = errMsg,
                isTestMode = BuildConfig.DEBUG
            )
        }
        registerActivityLifecycleCallbacks(this)
        initMobileAds()
        initMetaAudienceNetwork()
        createNotificationChannels()
    }

    private fun logDailyActiveUserIfNeeded() {
        try {
            val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
            val prefs = getSharedPreferences("bcp_analytics_meta", MODE_PRIVATE)
            if (prefs.getString("last_dau_date", null) != today) {
                prefs.edit().putString("last_dau_date", today).apply()
                AnalyticsManager.logDailyActiveUser()
            }
        } catch (_: Exception) {
        }
    }

    private fun initFirebaseAndAppCheck() {
        try {
            FirebaseApp.initializeApp(this)
            val appCheck = FirebaseAppCheck.getInstance()
            if (BuildConfig.DEBUG) {
                appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
            } else {
                appCheck.installAppCheckProviderFactory(PlayIntegrityAppCheckProviderFactory.getInstance())
            }
        } catch (e: Exception) {
            Log.w(TAG, "Firebase/AppCheck initialization skipped or deferred: ${e.message}")
        }
    }

    private fun initMobileAds() {
        appScope.launch {
            try {
                val manifestAppId = AdMobConfigHelper.readManifestAppId(this@BcpArenaApplication)
                if (!AdMobAppIdValidator.isValid(manifestAppId)) {
                    Log.w(TAG, "Skipping MobileAds.initialize: manifest APPLICATION_ID is missing or invalid.")
                    return@launch
                }
                val isTestId = AdMobAppIdValidator.isTestAppId(manifestAppId)
                MobileAds.initialize(this@BcpArenaApplication) { status ->
                    Log.d(
                        TAG,
                        "AdMob initialized (manifestTestId=$isTestId, adapters=${status.adapterStatusMap.keys})"
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "AdMob initialization warning: ${e.message}")
            }
        }
    }

    private fun initMetaAudienceNetwork() {
        appScope.launch {
            try {
                if (BuildConfig.DEBUG) {
                    AdSettings.setTestMode(true)
                }
                if (!AudienceNetworkAds.isInitialized(this@BcpArenaApplication)) {
                    AudienceNetworkAds.buildInitSettings(this@BcpArenaApplication)
                        .withInitListener { result ->
                            Log.d(TAG, "Meta FAN init (debugTest=${BuildConfig.DEBUG}): ${result.isSuccess} (${result.message})")
                        }
                        .initialize()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Meta Audience Network init warning: ${e.message}")
            }
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channels = listOf(
                NotificationChannel(
                    getString(R.string.default_notification_channel_id),
                    getString(R.string.default_notification_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "General BCP Reward alerts and updates"
                },
                NotificationChannel(
                    NotificationPolicy.CHANNEL_WITHDRAWALS,
                    "Withdrawals",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Withdrawal submission, approval, payout, and status updates"
                },
                NotificationChannel(
                    NotificationPolicy.CHANNEL_TASKS,
                    "Tasks & Claims",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Task approval, rejection, and reward claim notifications"
                },
                NotificationChannel(
                    NotificationPolicy.CHANNEL_SUPPORT,
                    "Support Replies",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Support ticket replies and status changes"
                },
                NotificationChannel(
                    NotificationPolicy.CHANNEL_REFERRALS,
                    "Referrals",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Referral registrations and reward updates"
                },
                NotificationChannel(
                    NotificationPolicy.CHANNEL_WALLET,
                    "Wallet & Rewards",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Points credits and reward transaction updates"
                },
                NotificationChannel(
                    NotificationPolicy.CHANNEL_ANNOUNCEMENTS,
                    "Announcements",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "App announcements, updates, and maintenance notices"
                }
            )
            manager.createNotificationChannels(channels)
        }
    }

    override fun onActivityStarted(activity: Activity) {
        val wasInBackground = startedActivityCount == 0
        startedActivityCount++
        currentActivityRef = WeakReference(activity)
        if (wasInBackground && activity is MainActivity) {
            appOpenAdManager.showAdIfAvailable(activity)
        }
    }

    override fun onActivityResumed(activity: Activity) {
        currentActivityRef = WeakReference(activity)
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {
        if (currentActivityRef?.get() === activity) {
            currentActivityRef = null
        }
    }

    private companion object {
        const val TAG = "BcpArenaApp"
    }
}
