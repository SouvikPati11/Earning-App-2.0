package com.example.domain

/**
 * Remote-configurable policy for interstitial ads shown during eligible Back navigation events.
 * Pure Kotlin so it can be unit-tested thoroughly without Android framework dependencies.
 */
data class BackInterstitialConfig(
    val enabled: Boolean = false,
    val minSessionSeconds: Long = 60L,
    val cooldownSeconds: Long = 120L,
    val maxPerSession: Int = 3,
    val showOnExit: Boolean = false
)

data class BackInterstitialRequest(
    val currentRoute: String,
    val isExitConfirmation: Boolean,
    val removeAdsUnlocked: Boolean,
    val hasInFlightTransactionOrClaim: Boolean,
    val hasActiveSubOverlayBlockingBack: Boolean = false,
    val nowMs: Long
)

data class BackInterstitialDecision(
    val shouldShow: Boolean,
    val reason: String
)

/**
 * Tracks foreground app usage duration, cooldown, session frequency cap, and duplicate-back lock.
 * Never interrupts payment/withdrawal, reward claims, task proof submission, auth/security, admin,
 * active matches, or in-flight transactions.
 */
class BackInterstitialSessionTracker(
    initialTimeMs: Long = 0L
) {
    private var accumulatedForegroundMs: Long = 0L
    private var activeSessionStartedMs: Long? = if (initialTimeMs > 0L) initialTimeMs else null
    private var lastShownMs: Long = 0L
    private var shownCountThisSession: Int = 0
    private var adInFlight: Boolean = false

    fun onForegroundStart(nowMs: Long) {
        if (activeSessionStartedMs == null) {
            activeSessionStartedMs = nowMs
        }
    }

    fun onForegroundPause(nowMs: Long) {
        val started = activeSessionStartedMs ?: return
        if (nowMs > started) {
            accumulatedForegroundMs += (nowMs - started)
        }
        activeSessionStartedMs = null
    }

    fun totalForegroundSeconds(nowMs: Long): Long {
        val activeDelta = activeSessionStartedMs?.let { (nowMs - it).coerceAtLeast(0L) } ?: 0L
        return (accumulatedForegroundMs + activeDelta) / 1000L
    }

    fun shownCount(): Int = shownCountThisSession

    fun isAdInFlight(): Boolean = adInFlight

    fun evaluate(
        config: BackInterstitialConfig,
        request: BackInterstitialRequest
    ): BackInterstitialDecision {
        if (!config.enabled) {
            return BackInterstitialDecision(false, "disabled")
        }
        if (request.removeAdsUnlocked) {
            return BackInterstitialDecision(false, "remove_ads_unlocked")
        }
        if (adInFlight) {
            return BackInterstitialDecision(false, "ad_in_flight")
        }
        if (request.hasInFlightTransactionOrClaim || request.hasActiveSubOverlayBlockingBack) {
            return BackInterstitialDecision(false, "sensitive_action_in_flight")
        }
        if (isBlockedRoute(request.currentRoute)) {
            return BackInterstitialDecision(false, "blocked_route_${request.currentRoute.lowercase()}")
        }
        if (request.isExitConfirmation && !config.showOnExit) {
            return BackInterstitialDecision(false, "exit_confirmation_excluded")
        }
        if (config.maxPerSession <= 0 || shownCountThisSession >= config.maxPerSession) {
            return BackInterstitialDecision(false, "session_cap_reached")
        }
        val usageSec = totalForegroundSeconds(request.nowMs)
        if (usageSec < config.minSessionSeconds.coerceAtLeast(0L)) {
            return BackInterstitialDecision(false, "min_session_time_not_met")
        }
        if (lastShownMs > 0L) {
            val elapsedSec = ((request.nowMs - lastShownMs).coerceAtLeast(0L)) / 1000L
            if (elapsedSec < config.cooldownSeconds.coerceAtLeast(0L)) {
                return BackInterstitialDecision(false, "cooldown_active")
            }
        }
        return BackInterstitialDecision(true, "eligible")
    }

    fun markAdDisplayStarted() {
        adInFlight = true
    }

    fun markAdDisplayCompleted(nowMs: Long, actuallyShown: Boolean) {
        adInFlight = false
        if (actuallyShown) {
            lastShownMs = nowMs
            shownCountThisSession += 1
        }
    }

    fun resetSession(nowMs: Long) {
        accumulatedForegroundMs = 0L
        activeSessionStartedMs = nowMs
        lastShownMs = 0L
        shownCountThisSession = 0
        adInFlight = false
    }

    companion object {
        private val BLOCKED_ROUTE_TOKENS = listOf(
            "wallet",
            "withdraw",
            "payment",
            "task",
            "proof",
            "claim",
            "auth",
            "login",
            "onboarding",
            "security",
            "admin",
            "ludo_match",
            "ludomatch",
            "verify"
        )

        fun isBlockedRoute(routeRaw: String): Boolean {
            val r = routeRaw.trim().lowercase()
            if (r.isBlank()) return true
            return BLOCKED_ROUTE_TOKENS.any { token -> r.contains(token) }
        }
    }
}

/**
 * Built-in safe interstitial policy for non-critical user interactions.
 * Intentionally NOT exposed in the Admin Panel — uses fixed reasonable defaults
 * to protect UX and prevent ad spam.
 */
data class ActionInterstitialConfig(
    val cooldownSeconds: Long = 60L,
    val maxPerSession: Int = 6,
    val rapidTapDebounceMs: Long = 2_000L
)

data class ActionInterstitialRequest(
    val placementTag: String,
    val adsGloballyEnabled: Boolean,
    val removeAdsUnlocked: Boolean,
    val hasInFlightTransactionOrClaim: Boolean,
    val nowMs: Long
)

data class ActionInterstitialDecision(
    val shouldShow: Boolean,
    val reason: String
)

/**
 * Session tracker for non-critical button interaction interstitials.
 * - Never interrupts video playback, quiz answering/completion, task proof submission,
 *   withdrawal/payment submission, or authentication.
 * - Consumes cooldown & session cap ONLY when an interstitial is actually displayed.
 * - Prevents rapid double-click duplicate ads.
 */
class ActionInterstitialSessionTracker {
    private var lastShownMs: Long = 0L
    private var lastAttemptMs: Long = 0L
    private var shownCountThisSession: Int = 0
    private var adInFlight: Boolean = false

    fun shownCount(): Int = shownCountThisSession

    fun isAdInFlight(): Boolean = adInFlight

    fun evaluate(
        config: ActionInterstitialConfig = ActionInterstitialConfig(),
        request: ActionInterstitialRequest
    ): ActionInterstitialDecision {
        if (!request.adsGloballyEnabled) {
            return ActionInterstitialDecision(false, "ads_disabled")
        }
        if (request.removeAdsUnlocked) {
            return ActionInterstitialDecision(false, "remove_ads_unlocked")
        }
        if (adInFlight) {
            return ActionInterstitialDecision(false, "ad_in_flight")
        }
        if (request.hasInFlightTransactionOrClaim) {
            return ActionInterstitialDecision(false, "sensitive_action_in_flight")
        }
        val tag = request.placementTag.trim().lowercase()
        if (!isSafePlacement(tag)) {
            return ActionInterstitialDecision(false, "blocked_placement_$tag")
        }
        if (lastAttemptMs > 0L && (request.nowMs - lastAttemptMs) in 0 until config.rapidTapDebounceMs) {
            return ActionInterstitialDecision(false, "rapid_tap_debounced")
        }
        if (config.maxPerSession <= 0 || shownCountThisSession >= config.maxPerSession) {
            return ActionInterstitialDecision(false, "session_cap_reached")
        }
        if (lastShownMs > 0L) {
            val elapsedSec = (request.nowMs - lastShownMs).coerceAtLeast(0L) / 1000L
            if (elapsedSec < config.cooldownSeconds.coerceAtLeast(0L)) {
                return ActionInterstitialDecision(false, "cooldown_active")
            }
        }
        return ActionInterstitialDecision(true, "eligible")
    }

    fun markAdDisplayStarted(nowMs: Long) {
        adInFlight = true
        lastAttemptMs = nowMs
    }

    fun markAdDisplayCompleted(nowMs: Long, actuallyShown: Boolean) {
        adInFlight = false
        if (actuallyShown) {
            lastShownMs = nowMs
            shownCountThisSession += 1
        }
    }

    fun resetSession() {
        lastShownMs = 0L
        lastAttemptMs = 0L
        shownCountThisSession = 0
        adInFlight = false
    }

    companion object {
        val ALLOWED_SAFE_PLACEMENTS: Set<String> = setOf(
            "open_referral",
            "open_notifications",
            "open_support",
            "open_terms",
            "open_privacy",
            "open_custom_cms",
            "open_wallet_history"
        )

        private val BLOCKED_PLACEMENT_TOKENS = listOf(
            "video",
            "youtube",
            "quiz",
            "task",
            "proof",
            "withdraw",
            "payment",
            "auth",
            "login",
            "onboarding",
            "admin",
            "ludo_match",
            "claim"
        )

        fun isSafePlacement(rawTag: String): Boolean {
            val tag = rawTag.trim().lowercase()
            if (tag.isBlank()) return false
            if (BLOCKED_PLACEMENT_TOKENS.any { tag.contains(it) }) return false
            return tag in ALLOWED_SAFE_PLACEMENTS
        }
    }
}

