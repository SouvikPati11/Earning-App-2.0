package com.example.core

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.google.firebase.analytics.FirebaseAnalytics

/**
 * Privacy-safe Firebase Analytics wrapper for BCP Reward.
 *
 * Security & privacy contract:
 * - Strictly blocks PII, financial account details, wallet balances, passwords,
 *   auth tokens, ad unit IDs, and device/advertising identifiers from every event.
 * - Uses only short allowlisted parameter keys and safe scalar values.
 * - Fails gracefully in JVM unit tests or environments without Play Services.
 */
object AnalyticsManager {
    private const val TAG = "BcpAnalytics"

    @Volatile
    private var analytics: FirebaseAnalytics? = null

    fun init(context: Context) {
        if (analytics != null) return
        runCatching {
            analytics = FirebaseAnalytics.getInstance(context.applicationContext)
        }.onFailure { err ->
            Log.w(TAG, "Analytics init skipped: ${err.message}")
        }
    }

    // Event names — User
    const val EVENT_APP_OPEN = FirebaseAnalytics.Event.APP_OPEN
    const val EVENT_SCREEN_VIEW = FirebaseAnalytics.Event.SCREEN_VIEW
    const val EVENT_DAILY_ACTIVE_USER = "daily_active_user"
    const val EVENT_FEATURE_USAGE = "feature_usage"

    // Event names — Tasks
    const val EVENT_TASK_STARTED = "task_started"
    const val EVENT_TASK_SUBMITTED = "task_submitted"
    const val EVENT_TASK_APPROVED = "task_approved"
    const val EVENT_TASK_REJECTED = "task_rejected"
    const val EVENT_TASK_CLAIM_STARTED = "task_claim_started"
    const val EVENT_TASK_REWARD_CLAIMED = "task_reward_claimed"
    const val EVENT_TASK_CLAIM_FAILED = "task_claim_failed"

    // Event names — Withdrawals
    const val EVENT_WITHDRAWAL_METHOD_SELECTED = "withdrawal_method_selected"
    const val EVENT_WITHDRAWAL_REQUEST_SUBMITTED = "withdrawal_request_submitted"
    const val EVENT_WITHDRAWAL_PENDING = "withdrawal_pending"
    const val EVENT_WITHDRAWAL_APPROVED = "withdrawal_approved"
    const val EVENT_WITHDRAWAL_PAID = "withdrawal_paid"
    const val EVENT_WITHDRAWAL_REJECTED = "withdrawal_rejected"
    const val EVENT_WITHDRAWAL_CANCELLED = "withdrawal_cancelled"

    // Event names — Ads
    const val EVENT_AD_REQUEST = "ad_request"
    const val EVENT_AD_LOADED = "ad_loaded"
    const val EVENT_AD_IMPRESSION = "ad_impression"
    const val EVENT_AD_CLICKED = "ad_clicked"
    const val EVENT_AD_COMPLETED = "ad_completed"
    const val EVENT_AD_FAILED = "ad_failed"
    const val EVENT_REWARDED_AD_REWARDED = "rewarded_ad_rewarded"

    // Event names — Support
    const val EVENT_SUPPORT_TICKET_CREATED = "support_ticket_created"
    const val EVENT_SUPPORT_TICKET_REPLIED = "support_ticket_replied"
    const val EVENT_SUPPORT_TICKET_CLOSED = "support_ticket_closed"

    // Event names — Referrals
    const val EVENT_REFERRAL_LINK_OPENED = "referral_link_opened"
    const val EVENT_REFERRAL_REGISTERED = "referral_registered"
    const val EVENT_REFERRAL_REWARD_CREDITED = "referral_reward_credited"

    // Event names — Games
    const val EVENT_GAME_STARTED = "game_started"
    const val EVENT_GAME_COMPLETED = "game_completed"
    const val EVENT_GAME_REPLAYED = "game_replayed"

    private val BLOCKED_KEY_FRAGMENTS = setOf(
        "balance", "wallet", "upi", "bank", "ifsc", "account", "binance", "usdt",
        "address", "email", "phone", "mobile", "password", "pass", "token", "fcm",
        "secret", "key", "auth", "uid", "user_id", "userid", "gaid", "aaid", "ad_id",
        "adid", "device_id", "deviceid", "unit_id", "app_id", "payout_detail", "ssn",
        "note", "message", "body", "reply", "proof", "url"
    )

    private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val LONG_DIGIT_REGEX = Regex("\\b\\d{9,}\\b")
    private val CRYPTO_ADDRESS_REGEX = Regex("\\b(0x[a-fA-F0-9]{16,}|T[A-Za-z1-9]{25,})\\b")

    /**
     * Pure sanitizer exposed for unit tests. Strips any blocked key and masks/drops
     * any string value that resembles PII, payment handles, emails, or account IDs.
     */
    fun sanitizeParams(raw: Map<String, Any?>): Map<String, Any> {
        val clean = linkedMapOf<String, Any>()
        for ((rawKey, rawValue) in raw) {
            val key = rawKey.trim().lowercase().replace(Regex("[^a-z0-9_]"), "_").take(40)
            if (key.isEmpty() || rawValue == null) continue
            if (BLOCKED_KEY_FRAGMENTS.any { fragment -> key.contains(fragment) }) continue
            when (rawValue) {
                is Boolean -> clean[key] = rawValue
                is Int -> clean[key] = rawValue.toLong()
                is Long -> clean[key] = rawValue
                is Float -> if (rawValue.isFinite()) clean[key] = rawValue.toDouble()
                is Double -> if (rawValue.isFinite()) clean[key] = rawValue
                is String -> {
                    val trimmed = rawValue.trim().take(100)
                    if (trimmed.isEmpty()) continue
                    if (EMAIL_REGEX.containsMatchIn(trimmed) ||
                        LONG_DIGIT_REGEX.containsMatchIn(trimmed) ||
                        CRYPTO_ADDRESS_REGEX.containsMatchIn(trimmed)
                    ) {
                        continue
                    }
                    clean[key] = trimmed
                }
            }
        }
        return clean
    }

    fun logEvent(name: String, params: Map<String, Any?> = emptyMap()) {
        val safeName = name.trim().lowercase().replace(Regex("[^a-z0-9_]"), "_").take(40)
        if (safeName.isEmpty()) return
        val sanitized = sanitizeParams(params)
        val instance = analytics ?: return
        runCatching {
            val bundle = Bundle().apply {
                for ((k, v) in sanitized) {
                    when (v) {
                        is Long -> putLong(k, v)
                        is Double -> putDouble(k, v)
                        is Boolean -> putString(k, if (v) "true" else "false")
                        is String -> putString(k, v)
                    }
                }
            }
            instance.logEvent(safeName, bundle)
        }.onFailure { err ->
            Log.w(TAG, "Event $safeName dropped: ${err.message}")
        }
    }

    fun logAppOpen() = logEvent(EVENT_APP_OPEN)

    fun logScreenView(screenName: String) {
        logEvent(
            EVENT_SCREEN_VIEW,
            mapOf(
                FirebaseAnalytics.Param.SCREEN_NAME to screenName.take(60),
                FirebaseAnalytics.Param.SCREEN_CLASS to screenName.take(60)
            )
        )
    }

    fun logFeatureUsage(feature: String, action: String = "open") {
        logEvent(EVENT_FEATURE_USAGE, mapOf("feature" to feature, "action" to action))
    }

    fun logDailyActiveUser() {
        logEvent(EVENT_DAILY_ACTIVE_USER, mapOf("result" to "active"))
    }

    fun logAdEvent(
        eventName: String,
        network: String,
        format: String,
        placementKey: String,
        placementName: String = placementKey,
        result: String = "",
        failureReason: String = "",
        isTestMode: Boolean = false
    ) {
        logEvent(
            eventName,
            buildMap {
                put("ad_network", network.uppercase())
                put("ad_format", format.uppercase())
                put("placement_id", placementKey.lowercase().take(48))
                put("placement_name", placementName.take(60))
                put("test_mode", isTestMode)
                if (result.isNotBlank()) put("result", result.take(40))
                if (failureReason.isNotBlank()) put("failure_reason", failureReason.take(80))
            }
        )
    }

    fun logTaskEvent(eventName: String, verificationMode: String = "", result: String = "", failureReason: String = "") {
        logEvent(
            eventName,
            buildMap {
                if (verificationMode.isNotBlank()) put("verification_mode", verificationMode)
                if (result.isNotBlank()) put("result", result)
                if (failureReason.isNotBlank()) put("failure_reason", failureReason.take(80))
            }
        )
    }

    fun logWithdrawalEvent(eventName: String, method: String, status: String = "") {
        logEvent(
            eventName,
            buildMap {
                put("method", method.uppercase())
                if (status.isNotBlank()) put("status", status.uppercase())
            }
        )
    }

    fun logSupportEvent(eventName: String, status: String = "") {
        logEvent(
            eventName,
            buildMap {
                if (status.isNotBlank()) put("status", status.uppercase())
            }
        )
    }

    fun logReferralEvent(eventName: String, source: String = "") {
        logEvent(
            eventName,
            buildMap {
                if (source.isNotBlank()) put("source", source.take(40))
            }
        )
    }

    fun logGameEvent(eventName: String, gameId: String, result: String = "") {
        logEvent(
            eventName,
            buildMap {
                put("game_id", gameId.take(40))
                if (result.isNotBlank()) put("result", result.take(40))
            }
        )
    }
}
