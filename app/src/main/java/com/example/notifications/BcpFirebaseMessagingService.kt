package com.example.notifications

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Pure, unit-testable routing, channel mapping, deduplication, and privacy helpers
 * for BCP Reward push notifications.
 */
object NotificationPolicy {
    const val CHANNEL_WITHDRAWALS = "bcp_withdrawals"
    const val CHANNEL_TASKS = "bcp_tasks"
    const val CHANNEL_SUPPORT = "bcp_support"
    const val CHANNEL_REFERRALS = "bcp_referrals"
    const val CHANNEL_WALLET = "bcp_wallet"
    const val CHANNEL_ANNOUNCEMENTS = "bcp_announcements"

    private val ALLOWED_ROUTES = setOf(
        "home", "tasks", "withdraw", "support", "referral", "wallet", "notifications", "games", "ludo"
    )

    private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val LONG_DIGITS_REGEX = Regex("\\b\\d{10,}\\b")
    private val CRYPTO_REGEX = Regex("\\b(0x[a-fA-F0-9]{16,}|T[A-Za-z1-9]{25,})\\b")

    fun resolveChannelId(category: String, deepLink: String): String {
        val cat = category.trim().uppercase()
        val route = deepLink.trim().lowercase()
        return when {
            cat.startsWith("WITHDRAWAL") || route == "withdraw" -> CHANNEL_WITHDRAWALS
            cat.startsWith("TASK") || cat == "NEW_TASK" || route == "tasks" -> CHANNEL_TASKS
            cat.startsWith("SUPPORT") || route == "support" -> CHANNEL_SUPPORT
            cat.startsWith("REFERRAL") || route == "referral" -> CHANNEL_REFERRALS
            cat.startsWith("REWARD") || cat.startsWith("WALLET") || route == "wallet" -> CHANNEL_WALLET
            else -> CHANNEL_ANNOUNCEMENTS
        }
    }

    fun resolveDeepLinkRoute(rawRoute: String?, category: String?): String {
        val route = rawRoute.orEmpty().trim().lowercase()
        if (route in ALLOWED_ROUTES) return route
        val cat = category.orEmpty().trim().uppercase()
        return when {
            cat.startsWith("WITHDRAWAL") -> "withdraw"
            cat.startsWith("TASK") || cat == "NEW_TASK" -> "tasks"
            cat.startsWith("SUPPORT") -> "support"
            cat.startsWith("REFERRAL") -> "referral"
            cat.startsWith("REWARD") || cat.startsWith("WALLET") -> "wallet"
            else -> "notifications"
        }
    }

    fun sanitizeBodyText(raw: String?, fallback: String = "Open BCP Reward to view this update."): String {
        val trimmed = raw.orEmpty().trim()
        if (trimmed.isEmpty()) return fallback
        if (EMAIL_REGEX.containsMatchIn(trimmed) ||
            LONG_DIGITS_REGEX.containsMatchIn(trimmed) ||
            CRYPTO_REGEX.containsMatchIn(trimmed)
        ) {
            return fallback
        }
        return trimmed.take(220)
    }

    fun shouldDeliverEvent(recentIds: List<String>, eventId: String): Boolean {
        val clean = eventId.trim()
        if (clean.isEmpty()) return true
        return clean !in recentIds
    }

    fun appendRecentEvent(recentIds: List<String>, eventId: String, maxSize: Int = 60): List<String> {
        val clean = eventId.trim()
        if (clean.isEmpty()) return recentIds
        return (recentIds.filterNot { it == clean } + clean).takeLast(maxSize)
    }
}

class BcpFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val cleanToken = token.trim().take(512)
        if (cleanToken.isEmpty()) return
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        try {
            val dbId = applicationContext.getString(R.string.firestore_database_id)
            FirebaseFirestore.getInstance(dbId)
                .collection("users")
                .document(uid)
                .set(
                    mapOf(
                        "fcmToken" to cleanToken,
                        "fcmTokenUpdatedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to sync FCM token: ${e.message}")
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val category = message.data["category"].orEmpty()
        val eventId = message.data["event_id"] ?: message.data["notification_id"] ?: message.messageId.orEmpty()

        if (isDuplicateAndRecord(eventId)) {
            Log.d(TAG, "Skipping duplicate notification event")
            return
        }

        val rawTitle = message.notification?.title ?: message.data["title"] ?: getString(R.string.app_name)
        val rawBody = message.notification?.body ?: message.data["body"] ?: return
        val title = NotificationPolicy.sanitizeBodyText(rawTitle, getString(R.string.app_name)).take(80)
        val body = NotificationPolicy.sanitizeBodyText(rawBody)
        val deepLink = NotificationPolicy.resolveDeepLinkRoute(
            rawRoute = message.data["deep_link_route"] ?: message.data["route"],
            category = category
        )
        val channelId = NotificationPolicy.resolveChannelId(category, deepLink)

        val notificationId = if (eventId.isNotBlank()) {
            eventId.hashCode() and 0x7FFFFFFF
        } else {
            (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
        }

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_DEEP_LINK_ROUTE, deepLink)
            putExtra(EXTRA_NOTIFICATION_CATEGORY, category)
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val largeIcon = BitmapFactory.decodeResource(resources, R.mipmap.ic_launcher)
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_notification_bcp)
            .setLargeIcon(largeIcon)
            .setColor(ContextCompat.getColor(this, R.color.bcp_royal_blue))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        try {
            NotificationManagerCompat.from(this).notify(notificationId, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission not granted: ${e.message}")
        }
    }

    private fun isDuplicateAndRecord(eventId: String): Boolean {
        if (eventId.isBlank()) return false
        return try {
            val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existing = prefs.getString(KEY_RECENT_EVENTS, "")
                .orEmpty()
                .split("|")
                .filter { it.isNotBlank() }
            if (!NotificationPolicy.shouldDeliverEvent(existing, eventId)) {
                true
            } else {
                val updated = NotificationPolicy.appendRecentEvent(existing, eventId)
                prefs.edit().putString(KEY_RECENT_EVENTS, updated.joinToString("|")).apply()
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        private const val TAG = "BcpFcmService"
        private const val PREFS_NAME = "bcp_fcm_dedup"
        private const val KEY_RECENT_EVENTS = "recent_event_ids"
        const val EXTRA_DEEP_LINK_ROUTE = "deep_link_route"
        const val EXTRA_NOTIFICATION_CATEGORY = "notification_category"
    }
}
