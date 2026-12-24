package com.example.core

import com.example.data.model.AdFormatType
import com.example.data.model.AdNetworkType
import java.util.Locale
import kotlin.math.min
import kotlin.math.pow

/**
 * Distinct runtime lifecycle states for each ad SDK network, driven by real SDK callbacks.
 */
enum class AdRuntimeStatus(val label: String) {
    DISABLED("Disabled"),
    IDLE("Idle"),
    INITIALIZING("Initializing"),
    READY("Ready"),
    LOADING("Loading"),
    LOADED("Loaded"),
    SHOWING("Showing"),
    NO_FILL("No Fill"),
    FAILED("Failed")
}

/**
 * Safe, non-PII runtime status snapshot displayed in the Admin Panel Ads screen.
 */
data class AdNetworkStatusSnapshot(
    val network: AdNetworkType,
    val status: AdRuntimeStatus = AdRuntimeStatus.IDLE,
    val errorCode: String = "",
    val errorMessage: String = "",
    val lastFormat: AdFormatType? = null,
    val lastPlacement: String = "",
    val lastUnitIdMasked: String = "",
    val testMode: Boolean = false,
    val nextRetryAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L
) {
    fun pillText(): String = when (status) {
        AdRuntimeStatus.DISABLED -> "Disabled"
        AdRuntimeStatus.IDLE -> "Idle"
        AdRuntimeStatus.INITIALIZING -> "Initializing"
        AdRuntimeStatus.READY -> "Ready"
        AdRuntimeStatus.LOADING -> "Loading"
        AdRuntimeStatus.LOADED -> "Loaded"
        AdRuntimeStatus.SHOWING -> "Showing"
        AdRuntimeStatus.NO_FILL -> if (errorCode.isNotBlank()) "No Fill ($errorCode)" else "No Fill"
        AdRuntimeStatus.FAILED -> {
            val shortMsg = errorMessage.trim().take(44)
            when {
                shortMsg.isNotBlank() && errorCode.isNotBlank() -> "Failed: $shortMsg ($errorCode)"
                shortMsg.isNotBlank() -> "Failed: $shortMsg"
                errorCode.isNotBlank() -> "Failed ($errorCode)"
                else -> "Failed"
            }
        }
    }

    fun diagnosticLine(): String? {
        val parts = mutableListOf<String>()
        if (errorCode.isNotBlank() && status == AdRuntimeStatus.FAILED) {
            parts += "Code $errorCode"
        }
        if (errorMessage.isNotBlank() && (status == AdRuntimeStatus.FAILED || status == AdRuntimeStatus.NO_FILL)) {
            parts += errorMessage.trim().take(90)
        }
        if (lastPlacement.isNotBlank() && status in setOf(
                AdRuntimeStatus.LOADING,
                AdRuntimeStatus.LOADED,
                AdRuntimeStatus.SHOWING,
                AdRuntimeStatus.NO_FILL,
                AdRuntimeStatus.FAILED
            )
        ) {
            val slotText = if (lastUnitIdMasked.isNotBlank()) {
                "Slot: $lastPlacement ($lastUnitIdMasked)"
            } else {
                "Slot: $lastPlacement"
            }
            parts += slotText
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" • ")
    }
}

sealed interface LoadGateDecision {
    data object Allowed : LoadGateDecision
    data object BlockedInFlight : LoadGateDecision
    data class BlockedCooldown(val remainingMs: Long) : LoadGateDecision
    data class BlockedBackoff(val remainingMs: Long, val isRateLimited: Boolean) : LoadGateDecision
    data class BlockedMaxRetries(val attempts: Int) : LoadGateDecision
}

/**
 * Pure, unit-testable per-placement load coordinator preventing:
 * - Duplicate concurrent SDK requests while a load is already in flight
 * - Meta "Ad was re-loaded too frequently" errors via minimum reload floors and rate-limit backoff
 * - Infinite retry loops on repeated NO_FILL or failure callbacks
 */
class AdLoadCoordinator(
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private data class SlotState(
        var isLoading: Boolean = false,
        var loadStartedAtMs: Long = 0L,
        var lastLoadedAtMs: Long = 0L,
        var lastDismissedAtMs: Long = 0L,
        var lastFailedAtMs: Long = 0L,
        var consecutiveFailures: Int = 0,
        var nextAllowedLoadAtMs: Long = 0L,
        var rateLimited: Boolean = false,
        var lastErrorCode: String = "",
        var lastErrorMessage: String = ""
    )

    private val states = mutableMapOf<String, SlotState>()

    @Synchronized
    fun canStartLoad(
        key: String,
        minReloadIntervalMs: Long = DEFAULT_MIN_RELOAD_MS,
        staleLoadTimeoutMs: Long = DEFAULT_STALE_LOAD_MS,
        maxAutoRetries: Int = Int.MAX_VALUE,
        ignoreCooldown: Boolean = false,
        manualRetryFloorMs: Long = MANUAL_RETRY_FLOOR_MS,
        respectBackoffOnManualRetry: Boolean = false
    ): LoadGateDecision {
        val now = clockMs()
        val state = states[key] ?: return LoadGateDecision.Allowed

        // Never duplicate an active in-flight load unless it has gone stale.
        if (state.isLoading) {
            val elapsed = now - state.loadStartedAtMs
            if (elapsed < staleLoadTimeoutMs) {
                return LoadGateDecision.BlockedInFlight
            }
            // Stale load expired: allow recovery below, subject to rate-limit backoff.
            state.isLoading = false
        }

        // Rate-limit backoff (e.g. Meta "Ad was re-loaded too frequently") cannot be bypassed by callers.
        if (state.rateLimited && now < state.nextAllowedLoadAtMs) {
            return LoadGateDecision.BlockedBackoff(
                remainingMs = (state.nextAllowedLoadAtMs - now).coerceAtLeast(0L),
                isRateLimited = true
            )
        }

        if ((!ignoreCooldown || respectBackoffOnManualRetry) && now < state.nextAllowedLoadAtMs) {
            return LoadGateDecision.BlockedBackoff(
                remainingMs = (state.nextAllowedLoadAtMs - now).coerceAtLeast(0L),
                isRateLimited = false
            )
        }

        if (!ignoreCooldown && state.consecutiveFailures >= maxAutoRetries) {
            return LoadGateDecision.BlockedMaxRetries(state.consecutiveFailures)
        }

        val effectiveMinInterval = if (state.rateLimited) {
            maxOf(minReloadIntervalMs, META_RATE_LIMIT_BASE_BACKOFF_MS)
        } else if (ignoreCooldown) {
            if (respectBackoffOnManualRetry) {
                maxOf(minReloadIntervalMs, manualRetryFloorMs)
            } else {
                minOf(minReloadIntervalMs, manualRetryFloorMs)
            }
        } else {
            minReloadIntervalMs
        }

        val lastActivity = maxOf(state.lastDismissedAtMs, state.lastLoadedAtMs)
        if (lastActivity > 0L && effectiveMinInterval > 0L) {
            val elapsedSinceActivity = now - lastActivity
            if (elapsedSinceActivity < effectiveMinInterval) {
                return LoadGateDecision.BlockedCooldown(
                    remainingMs = (effectiveMinInterval - elapsedSinceActivity).coerceAtLeast(0L)
                )
            }
        }

        return LoadGateDecision.Allowed
    }

    @Synchronized
    fun onLoadStarted(key: String) {
        val now = clockMs()
        val state = states.getOrPut(key) { SlotState() }
        state.isLoading = true
        state.loadStartedAtMs = now
    }

    @Synchronized
    fun onLoadSucceeded(key: String) {
        val now = clockMs()
        val state = states.getOrPut(key) { SlotState() }
        state.isLoading = false
        state.lastLoadedAtMs = now
        state.consecutiveFailures = 0
        state.nextAllowedLoadAtMs = 0L
        state.rateLimited = false
        state.lastErrorCode = ""
        state.lastErrorMessage = ""
    }

    @Synchronized
    fun onAdShown(key: String) {
        val state = states.getOrPut(key) { SlotState() }
        state.isLoading = false
    }

    @Synchronized
    fun onAdDismissed(key: String, minReloadIntervalMs: Long = DEFAULT_MIN_RELOAD_MS) {
        val now = clockMs()
        val state = states.getOrPut(key) { SlotState() }
        state.isLoading = false
        state.lastDismissedAtMs = now
        val nextFloor = now + minReloadIntervalMs.coerceAtLeast(0L)
        if (nextFloor > state.nextAllowedLoadAtMs) {
            state.nextAllowedLoadAtMs = nextFloor
        }
    }

    @Synchronized
    fun onLoadFailed(
        key: String,
        errorCode: String,
        errorMessage: String,
        isNoFill: Boolean = false,
        isRateLimited: Boolean = false,
        baseBackoffMs: Long = DEFAULT_BASE_BACKOFF_MS,
        maxBackoffMs: Long = DEFAULT_MAX_BACKOFF_MS
    ): Long {
        val now = clockMs()
        val state = states.getOrPut(key) { SlotState() }
        state.isLoading = false
        state.lastFailedAtMs = now
        state.consecutiveFailures += 1
        state.lastErrorCode = errorCode
        state.lastErrorMessage = errorMessage
        state.rateLimited = isRateLimited

        val effectiveBase = when {
            isRateLimited -> maxOf(baseBackoffMs, META_RATE_LIMIT_BASE_BACKOFF_MS)
            isNoFill -> maxOf(baseBackoffMs, NO_FILL_BASE_BACKOFF_MS)
            else -> baseBackoffMs.coerceAtLeast(1_000L)
        }
        val effectiveCap = when {
            isRateLimited -> maxOf(maxBackoffMs, META_RATE_LIMIT_MAX_BACKOFF_MS)
            isNoFill -> maxOf(maxBackoffMs, NO_FILL_MAX_BACKOFF_MS)
            else -> maxBackoffMs.coerceAtLeast(effectiveBase)
        }

        val exponent = (state.consecutiveFailures - 1).coerceIn(0, 5)
        val delayMs = min((effectiveBase * 2.0.pow(exponent.toDouble())).toLong(), effectiveCap)
        state.nextAllowedLoadAtMs = now + delayMs
        return delayMs
    }

    @Synchronized
    fun consecutiveFailures(key: String): Int = states[key]?.consecutiveFailures ?: 0

    @Synchronized
    fun nextAllowedLoadAtMs(key: String): Long = states[key]?.nextAllowedLoadAtMs ?: 0L

    @Synchronized
    fun isRateLimited(key: String): Boolean = states[key]?.rateLimited ?: false

    @Synchronized
    fun isLoading(key: String): Boolean = states[key]?.isLoading ?: false

    @Synchronized
    fun resetKey(key: String, preserveRateLimit: Boolean = true) {
        val existing = states[key] ?: return
        if (preserveRateLimit && existing.rateLimited && clockMs() < existing.nextAllowedLoadAtMs) {
            existing.isLoading = false
            return
        }
        states.remove(key)
    }

    @Synchronized
    fun resetNetwork(network: AdNetworkType, preserveRateLimit: Boolean = true) {
        val prefix = "${network.name}:"
        val now = clockMs()
        val toRemove = states.entries.filter { (k, v) ->
            k.startsWith(prefix) && !(preserveRateLimit && v.rateLimited && now < v.nextAllowedLoadAtMs)
        }.map { it.key }
        toRemove.forEach { states.remove(it) }
    }

    companion object {
        const val DEFAULT_STALE_LOAD_MS = 20_000L
        const val DEFAULT_MIN_RELOAD_MS = 10_000L
        const val META_BANNER_MIN_RELOAD_MS = 30_000L
        const val META_FULLSCREEN_MIN_RELOAD_MS = 15_000L
        const val MANUAL_RETRY_FLOOR_MS = 3_000L

        const val DEFAULT_BASE_BACKOFF_MS = 5_000L
        const val DEFAULT_MAX_BACKOFF_MS = 120_000L
        const val NO_FILL_BASE_BACKOFF_MS = 15_000L
        const val NO_FILL_MAX_BACKOFF_MS = 180_000L
        const val META_RATE_LIMIT_BASE_BACKOFF_MS = 30_000L
        const val META_RATE_LIMIT_MAX_BACKOFF_MS = 300_000L

        fun slotKey(network: AdNetworkType, format: AdFormatType, unitOrPlacement: String): String {
            val cleanUnit = unitOrPlacement.trim().ifBlank { "default" }
            return "${network.name}:${format.name}:$cleanUnit"
        }

        fun isAdMobNoFill(errorCode: Int): Boolean = errorCode == 3 // AdRequest.ERROR_CODE_NO_FILL

        fun isMetaNoFill(errorCode: Int): Boolean = errorCode == 1001 // AdError.NO_FILL_ERROR_CODE

        fun isMetaRateLimited(errorCode: String, errorMessage: String): Boolean {
            val cleanCode = errorCode.trim()
            val lowerMsg = errorMessage.lowercase(Locale.US)
            return cleanCode == "1002" ||
                lowerMsg.contains("too frequently") ||
                lowerMsg.contains("re-loaded too frequently") ||
                lowerMsg.contains("reloaded too frequently") ||
                lowerMsg.contains("rate limit")
        }

        fun isUnityNoFill(errorName: String, errorMessage: String): Boolean {
            val upperName = errorName.uppercase(Locale.US)
            val lowerMsg = errorMessage.lowercase(Locale.US)
            return upperName.contains("NO_FILL") ||
                upperName.contains("NOFILL") ||
                lowerMsg.contains("no fill") ||
                lowerMsg.contains("no ad fill") ||
                lowerMsg.contains("no_fill")
        }
    }
}

/**
 * Debug vs Release ad unit safety policy:
 * - Debug builds ALWAYS resolve official Google test unit IDs for AdMob so dev traffic never hits prod.
 * - Release production mode NEVER serves Google sample/test ad unit IDs.
 */
object AdIdSafetyPolicy {
    private const val GOOGLE_TEST_PUBLISHER_PREFIX = "ca-app-pub-3940256099942544"

    fun isGoogleTestId(id: String): Boolean =
        id.trim().startsWith(GOOGLE_TEST_PUBLISHER_PREFIX)

    fun resolveAdMobUnitId(
        configuredId: String,
        useTestIds: Boolean,
        isDebugBuild: Boolean,
        testUnitId: String
    ): String {
        if (isDebugBuild || useTestIds) {
            return testUnitId
        }
        val clean = configuredId.trim()
        if (clean.isEmpty() || isGoogleTestId(clean)) {
            return ""
        }
        return clean
    }

    /**
     * Buckets container widths to 16dp increments so minor Compose measurement jitter
     * does not tear down and reload banner/native ad views.
     */
    fun bucketWidthDp(widthDp: Int): Int {
        val safe = widthDp.coerceAtLeast(320)
        return (safe / 16) * 16
    }

    /**
     * Returns a non-sensitive masked identifier suitable for on-device diagnostics UI.
     */
    fun maskUnitId(unitId: String): String {
        val clean = unitId.trim()
        if (clean.isEmpty()) return "<blank>"
        if (isGoogleTestId(clean)) {
            val tail = clean.substringAfter('/', clean.takeLast(6))
            return "test:$tail"
        }
        return if (clean.length <= 8) clean else "...${clean.takeLast(6)}"
    }
}

enum class AdDiagnosticStage(val label: String) {
    INIT("INIT"),
    REQUEST("REQ"),
    LOADED("LOADED"),
    NO_FILL("NO FILL"),
    FAILED("FAIL"),
    SHOW_REQUEST("SHOW REQ"),
    SHOWING("SHOWING"),
    DISMISSED("DISMISS"),
    REWARD("REWARD"),
    COOLDOWN("WAIT"),
    POLICY("POLICY")
}

data class AdDiagnosticEntry(
    val timestampMs: Long,
    val network: AdNetworkType,
    val format: AdFormatType?,
    val placement: String,
    val stage: AdDiagnosticStage,
    val unitIdMasked: String = "",
    val errorCode: String = "",
    val message: String = ""
) {
    fun summary(): String {
        val parts = mutableListOf<String>()
        if (format != null) parts += format.name
        if (placement.isNotBlank()) parts += placement
        if (unitIdMasked.isNotBlank()) parts += unitIdMasked
        if (errorCode.isNotBlank()) parts += "code=$errorCode"
        if (message.isNotBlank()) parts += message
        return parts.joinToString(" • ")
    }
}

/**
 * Thread-safe, bounded ring buffer of non-PII ad SDK runtime diagnostics.
 */
class AdDiagnosticsBuffer(
    private val maxEntries: Int = 40,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val entries = ArrayDeque<AdDiagnosticEntry>()

    @Synchronized
    fun record(
        network: AdNetworkType,
        stage: AdDiagnosticStage,
        format: AdFormatType? = null,
        placement: String = "",
        unitId: String = "",
        errorCode: String = "",
        message: String = ""
    ): List<AdDiagnosticEntry> {
        val entry = AdDiagnosticEntry(
            timestampMs = clockMs(),
            network = network,
            format = format,
            placement = placement.trim().take(48),
            stage = stage,
            unitIdMasked = if (unitId.isBlank()) "" else AdIdSafetyPolicy.maskUnitId(unitId),
            errorCode = sanitizeText(errorCode, 32),
            message = sanitizeText(message, 140)
        )
        entries.addFirst(entry)
        while (entries.size > maxEntries) {
            entries.removeLast()
        }
        return entries.toList()
    }

    @Synchronized
    fun snapshot(): List<AdDiagnosticEntry> = entries.toList()

    @Synchronized
    fun clear(): List<AdDiagnosticEntry> {
        entries.clear()
        return emptyList()
    }

    companion object {
        private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
        private val BEARER_REGEX = Regex("(?i)(bearer|token|secret|key|password)\\s*[:=]\\s*\\S+")

        fun sanitizeText(raw: String, maxLen: Int): String {
            if (raw.isBlank()) return ""
            return raw
                .replace(EMAIL_REGEX, "[redacted]")
                .replace(BEARER_REGEX, "$1=[redacted]")
                .trim()
                .take(maxLen)
        }
    }
}

/**
 * Computes the single UI-facing rewarded ad state across all active candidate networks
 * so a stale Loading/Idle state from one network never hides a Ready ad on another.
 */
object AdRewardedStateResolver {
    fun resolve(
        candidateNetworks: List<AdNetworkType>,
        statesByNetwork: Map<AdNetworkType, AdLoadState>,
        unavailableMessage: String? = null
    ): AdLoadState {
        if (candidateNetworks.isEmpty()) {
            return if (!unavailableMessage.isNullOrBlank()) {
                AdLoadState.Failed(unavailableMessage)
            } else {
                AdLoadState.Idle
            }
        }
        val states = candidateNetworks.mapNotNull { statesByNetwork[it] }
        if (states.any { it is AdLoadState.Ready }) return AdLoadState.Ready
        if (states.any { it is AdLoadState.Loading }) return AdLoadState.Loading
        val firstFailed = states.firstOrNull { it is AdLoadState.Failed } as? AdLoadState.Failed
        if (firstFailed != null) return firstFailed
        return AdLoadState.Idle
    }

    fun formatWaitMessage(decision: LoadGateDecision, networkLabel: String): String = when (decision) {
        LoadGateDecision.Allowed -> ""
        LoadGateDecision.BlockedInFlight -> "$networkLabel ad is already loading..."
        is LoadGateDecision.BlockedBackoff -> {
            val secs = ((decision.remainingMs + 999L) / 1000L).coerceAtLeast(1L)
            if (decision.isRateLimited) {
                "$networkLabel rate limited — wait ${secs}s before retrying."
            } else {
                "$networkLabel retrying in ${secs}s. Please wait."
            }
        }
        is LoadGateDecision.BlockedCooldown -> {
            val secs = ((decision.remainingMs + 999L) / 1000L).coerceAtLeast(1L)
            "Please wait ${secs}s before reloading $networkLabel ad."
        }
        is LoadGateDecision.BlockedMaxRetries -> {
            "$networkLabel unavailable after ${decision.attempts} attempts. Tap Reload to try again."
        }
    }
}

