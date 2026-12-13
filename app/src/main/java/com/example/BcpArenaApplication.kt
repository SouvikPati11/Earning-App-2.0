package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.util.Log
import com.example.core.AdMobConfigHelper
import com.example.data.model.AdMobAppIdValidator
import com.google.android.gms.ads.MobileAds
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BcpArenaApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        initFirebaseAndAppCheck()
        initMobileAds()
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

    private companion object {
        const val TAG = "BcpArenaApp"
    }
}
