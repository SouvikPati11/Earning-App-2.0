package com.example

import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import com.example.core.AdMobConfigHelper
import com.example.core.AppOpenAdManager
import com.example.core.PreferencesManager
import com.example.data.model.AdMobAppIdValidator
import com.example.data.repository.AdAnalyticsRepository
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
        }
        registerActivityLifecycleCallbacks(this)
        initMobileAds()
        initMetaAudienceNetwork()
        createNotificationChannels()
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
                if (!AudienceNetworkAds.isInitialized(this@BcpArenaApplication)) {
                    AudienceNetworkAds.buildInitSettings(this@BcpArenaApplication)
                        .withInitListener { result ->
                            Log.d(TAG, "Meta FAN init: ${result.isSuccess} (${result.message})")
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
            val channelId = getString(R.string.default_notification_channel_id)
            val channelName = getString(R.string.default_notification_channel_name)
            val channel = NotificationChannel(
                channelId,
                channelName,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Rewards, withdrawals, task updates, and Ludo match alerts"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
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
