package com.example.domain

import com.example.data.model.AdCooldownTier
import com.example.data.model.AdFormatType
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.AdPlacementConfig
import com.example.data.model.AdPlacementKeys
import com.example.data.model.CheckinConfigPayload
import com.example.data.model.EarningTask
import com.example.data.model.GameContestConfig
import com.example.data.model.LudoMode
import com.example.data.model.LudoSettingsPayload
import com.example.data.model.MiniGameKeys
import com.example.data.model.HtmlGameConfig
import com.example.data.model.MiniGameRule
import com.example.data.model.QuizCategory
import com.example.data.model.QuizQuestion
import com.example.data.model.ReferralLevelRule
import com.example.data.model.ReferralSettingsPayload
import com.example.data.model.RemoveAdsSettingsPayload
import com.example.data.model.ScratchConfigPayload
import com.example.data.model.ScratchPrizeOption
import com.example.data.model.SpinSegment
import com.example.data.model.SubmissionStatus
import com.example.data.model.TaskLifecycleStatus
import com.example.data.model.TaskSubmission
import com.example.data.model.TaskVerificationMode
import com.example.data.model.TransactionSource
import com.example.data.model.TransactionType
import com.example.data.model.WalletTransaction
import com.example.data.model.WithdrawalMethod
import com.example.data.model.WithdrawalRequest
import com.google.firebase.Timestamp
import kotlinx.serialization.json.Json
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.pow

object AdminAccessPolicy {
    const val BOOTSTRAP_ADMIN_EMAIL = "souvikpati22@gmail.com"

    fun isBootstrapAdminEmail(email: String?, isEmailVerified: Boolean): Boolean {
        if (!isEmailVerified || email.isNullOrBlank()) return false
        return email.trim().equals(BOOTSTRAP_ADMIN_EMAIL, ignoreCase = true)
    }

    fun isAuthorizedAdmin(
        email: String?,
        isEmailVerified: Boolean,
        roleActive: Boolean?
    ): Boolean {
        return isBootstrapAdminEmail(email, isEmailVerified) || (roleActive == true)
    }
}

object WalletLedgerPolicy {
    fun sanitizeKey(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)

    fun txDocId(idempotencyKey: String): String =
        "tx_${sanitizeKey(idempotencyKey)}"

    fun isWithdrawableAllowedForSource(
        source: TransactionSource,
        requestedWithdrawable: Boolean
    ): Boolean {
        return when (source) {
            TransactionSource.ADMOB_REWARD,
            TransactionSource.UNITY_AD_REWARD,
            TransactionSource.META_AD_REWARD,
            TransactionSource.WINNER_AD_BONUS,
            TransactionSource.LUDO_MATCH,
            TransactionSource.GAME_POINTS_BONUS,
            TransactionSource.MINI_GAME_REWARD,
            TransactionSource.QUIZ_REWARD -> false
            else -> requestedWithdrawable
        }
    }

    fun validateAdminWalletAdjustment(
        amountBcp: Long,
        isCredit: Boolean,
        withdrawableEligible: Boolean,
        reason: String
    ): Result<Unit> {
        if (amountBcp <= 0L) {
            return Result.failure(IllegalArgumentException("Adjustment amount must be positive."))
        }
        val normalizedReason = reason.trim()
        if (normalizedReason.length < 3) {
            return Result.failure(IllegalArgumentException("Mandatory audit reason required (min 3 chars)."))
        }
        if (isCredit && withdrawableEligible) {
            val lower = normalizedReason.lowercase()
            val forbiddenTerms = listOf(
                "admob", "unity", "meta", "facebook", "audience network",
                "watch ad", "ad reward", "winner ad", "non-cashable",
                "noncashable", "convert ad", "game point", "ludo win", "ludo prize", "convert game"
            )
            if (forbiddenTerms.any { lower.contains(it) }) {
                return Result.failure(
                    IllegalStateException(
                        "Policy Violation: Ad rewards, Winner Ad Bonus, and Ludo prizes can never be credited or converted as withdrawable balance."
                    )
                )
            }
        }
        return Result.success(Unit)
    }
}

object GamePointsPolicy {
    fun isConversionToWithdrawableAllowed(): Boolean = false

    fun computeContestPrize(
        mode: LudoMode,
        entryGamePoints: Long,
        settings: LudoSettingsPayload
    ): Long {
        if (entryGamePoints <= 0L) {
            return when (mode) {
                LudoMode.TWO_PLAYER -> settings.defaultWinRewardBcp.coerceAtLeast(0L)
                LudoMode.THREE_PLAYER -> settings.threePlayerWinRewardGp.coerceAtLeast(0L)
                LudoMode.FOUR_PLAYER -> settings.fourPlayerWinRewardGp.coerceAtLeast(0L)
            }
        }
        val configuredForDefault = when (mode) {
            LudoMode.TWO_PLAYER -> settings.defaultWinRewardBcp
            LudoMode.THREE_PLAYER -> settings.threePlayerWinRewardGp
            LudoMode.FOUR_PLAYER -> settings.fourPlayerWinRewardGp
        }
        return if (entryGamePoints == settings.defaultEntryFeeBcp && configuredForDefault >= entryGamePoints) {
            configuredForDefault
        } else {
            entryGamePoints * mode.playerCount
        }
    }

    fun validateContestEntry(
        bcpTotalBalance: Long,
        entryBcp: Long
    ): Result<Unit> {
        if (entryBcp < 0L) {
            return Result.failure(IllegalArgumentException("Contest entry fee cannot be negative."))
        }
        if (entryBcp > 0L && bcpTotalBalance < entryBcp) {
            return Result.failure(
                IllegalStateException(
                    "Insufficient BCP Points. Need $entryBcp BCP, available $bcpTotalBalance BCP."
                )
            )
        }
        return Result.success(Unit)
    }

    fun validateWinnerAdBonusClaim(
        requesterUid: String,
        winnerUid: String?,
        bonusBcp: Long,
        alreadyClaimed: Boolean,
        verifiedAdClaimId: String?
    ): Result<Unit> {
        if (winnerUid.isNullOrBlank() || winnerUid != requesterUid) {
            return Result.failure(IllegalStateException("Only the verified match winner can claim the Winner Ad Bonus."))
        }
        if (bonusBcp <= 0L) {
            return Result.failure(IllegalStateException("No Winner Ad Bonus is configured for this contest."))
        }
        if (alreadyClaimed) {
            return Result.failure(IllegalStateException("Winner Ad Bonus for this match has already been claimed."))
        }
        if (verifiedAdClaimId.isNullOrBlank()) {
            return Result.failure(IllegalStateException("Complete the rewarded video ad to unlock the Winner Ad Bonus."))
        }
        return Result.success(Unit)
    }

    fun validateContestConfig(contest: GameContestConfig): Result<Unit> {
        if (contest.title.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Contest name must be at least 2 characters."))
        }
        if (contest.entryFeeBcp < 0L) {
            return Result.failure(IllegalArgumentException("Entry fee cannot be negative."))
        }
        if (contest.winningPrizeBcp <= 0L) {
            return Result.failure(IllegalArgumentException("Winning prize must be greater than 0 BCP."))
        }
        if (contest.winnerAdBonusBcp < 0L) {
            return Result.failure(IllegalArgumentException("Winner Ad Bonus cannot be negative."))
        }
        return Result.success(Unit)
    }
}

object ReferralPolicy {
    const val PLAY_STORE_PACKAGE_NAME = "com.aistudio.bcparena.qzkmvx"
    const val PLAY_STORE_BASE_URL = "https://play.google.com/store/apps/details"
    const val INSTALL_REFERRER_PARAM_KEY = "referral_code"

    fun defaultCodeForUser(userId: String): String {
        val trimmed = userId.trim()
        if (trimmed.isEmpty()) return ""
        return "BCP" + trimmed.take(6).uppercase(Locale.US)
    }

    fun normalizeCode(raw: String): String =
        raw.trim().uppercase(Locale.US).replace(Regex("[^A-Z0-9]"), "").take(20)

    fun isValidCode(raw: String): Boolean {
        val normalized = normalizeCode(raw)
        return normalized.length in 4..20 && normalized.matches(Regex("^[A-Z0-9]+$"))
    }

    fun buildPlayStoreListingUrl(packageName: String = PLAY_STORE_PACKAGE_NAME): String =
        "$PLAY_STORE_BASE_URL?id=${urlEncodeUtf8(packageName.trim())}"

    /**
     * Builds a validated Google Play Store URL with properly URL-encoded `referrer` parameter:
     * https://play.google.com/store/apps/details?id=com.aistudio.bcparena.qzkmvx&referrer=referral_code%3D<CODE>
     * Never appends a second '?'. Returns null if [rawCode] is blank or invalid.
     */
    fun buildPlayStoreReferralUrl(
        rawCode: String,
        packageName: String = PLAY_STORE_PACKAGE_NAME
    ): String? {
        val cleanPackage = packageName.trim()
        if (cleanPackage.isEmpty()) return null
        val code = normalizeCode(rawCode)
        if (!isValidCode(code)) return null
        val encodedReferrer = urlEncodeUtf8("$INSTALL_REFERRER_PARAM_KEY=$code")
        val url = "$PLAY_STORE_BASE_URL?id=${urlEncodeUtf8(cleanPackage)}&referrer=$encodedReferrer"
        return if (isValidPlayStoreShareUrl(url, cleanPackage)) url else null
    }

    /**
     * Verifies a Play Store URL uses the exact expected package name, contains only one '?',
     * and encodes any `referrer` parameter properly.
     */
    fun isValidPlayStoreShareUrl(
        url: String,
        packageName: String = PLAY_STORE_PACKAGE_NAME
    ): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("$PLAY_STORE_BASE_URL?")) return false
        if (trimmed.count { it == '?' } != 1) return false
        if (trimmed.contains(' ') || trimmed.contains('\n') || trimmed.contains('\r')) return false

        val query = trimmed.substringAfter('?', "")
        if (query.isEmpty()) return false
        val params = query.split('&').mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null else pair.substring(0, idx) to pair.substring(idx + 1)
        }.toMap()

        if (urlDecodeUtf8(params["id"].orEmpty()) != packageName.trim()) return false
        if (params.containsKey("ref")) return false

        val rawReferrer = params["referrer"] ?: return true
        // Must not contain raw unencoded '=' or '&' inside the encoded referrer payload
        if (rawReferrer.contains('=') || rawReferrer.contains('&')) return false
        val decodedReferrer = urlDecodeUtf8(rawReferrer)
        return decodedReferrer.isNotBlank()
    }

    fun buildReferralShareMessage(
        rawCode: String,
        refereeRewardBcp: Long,
        packageName: String = PLAY_STORE_PACKAGE_NAME
    ): String {
        val code = normalizeCode(rawCode)
        val referralUrl = buildPlayStoreReferralUrl(code, packageName)
        return if (referralUrl != null) {
            "Join me on BCP Reward! Download the app on Google Play: $referralUrl\n" +
                "Use invite code $code after Google Sign-In to claim +$refereeRewardBcp bonus BCP!"
        } else {
            val listingUrl = buildPlayStoreListingUrl(packageName)
            "Join me on BCP Reward! Download the app on Google Play: $listingUrl"
        }
    }

    /**
     * Extracts and validates `referral_code` from a Google Play Install Referrer string.
     * Supports plain (`referral_code=BCP2I08AU`), URL-encoded (`referral_code%3DBCP2I08AU`),
     * double-encoded, and multi-parameter (`utm_source=x&referral_code=BCP2I08AU`) payloads.
     */
    fun extractReferralCodeFromInstallReferrer(rawReferrer: String?): String? {
        if (rawReferrer.isNullOrBlank()) return null
        val candidates = listOf(
            rawReferrer.trim(),
            urlDecodeUtf8(rawReferrer.trim()),
            urlDecodeUtf8(urlDecodeUtf8(rawReferrer.trim()))
        ).distinct()

        for (candidate in candidates) {
            val cleanQuery = candidate.trimStart('?')
            val parts = cleanQuery.split('&')
            for (part in parts) {
                val eqIdx = part.indexOf('=')
                if (eqIdx <= 0) continue
                val key = urlDecodeUtf8(part.substring(0, eqIdx)).trim().lowercase(Locale.US)
                if (key == INSTALL_REFERRER_PARAM_KEY) {
                    val value = urlDecodeUtf8(part.substring(eqIdx + 1))
                    val normalized = normalizeCode(value)
                    if (isValidCode(normalized)) {
                        return normalized
                    }
                }
            }
        }
        return null
    }

    fun isTransientInstallReferrerFailure(throwable: Throwable): Boolean {
        val chain = generateSequence(throwable) { it.cause }.take(6).toList()
        return chain.any { err ->
            val cls = err::class.java.simpleName
            val msg = err.message.orEmpty().lowercase(Locale.US)
            err is java.io.IOException ||
                cls.contains("Timeout", ignoreCase = true) ||
                msg.contains("network error") ||
                msg.contains("unavailable") ||
                msg.contains("deadline_exceeded") ||
                msg.contains("unable to resolve host") ||
                msg.contains("failed to connect") ||
                msg.contains("try again later")
        }
    }

    private fun urlEncodeUtf8(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name())

    private fun urlDecodeUtf8(value: String): String = try {
        java.net.URLDecoder.decode(value, Charsets.UTF_8.name())
    } catch (_: Exception) {
        value
    }

    fun validateReferralClaim(
        requesterUid: String,
        codeOwnerUid: String?,
        alreadyReferredBy: String?,
        referrerCount: Long,
        settings: ReferralSettingsPayload
    ): Result<Unit> {
        if (!settings.enabled) {
            return Result.failure(IllegalStateException("Referral program is currently paused by Admin."))
        }
        if (codeOwnerUid.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Referral code not found. Check the code and try again."))
        }
        if (codeOwnerUid == requesterUid) {
            return Result.failure(IllegalStateException("Self-referral is blocked. Share your code with a classmate!"))
        }
        if (!alreadyReferredBy.isNullOrBlank()) {
            return Result.failure(IllegalStateException("A referral code has already been applied to your account."))
        }
        if (settings.maxReferralsPerUser > 0L && referrerCount >= settings.maxReferralsPerUser) {
            return Result.failure(IllegalStateException("This referrer has reached the maximum invite cap."))
        }
        return Result.success(Unit)
    }

    /**
     * Resolves multi-level referral rewards given an ordered ancestor chain [directReferrerUid, level2Uid, level3Uid, ...].
     * Prevents loops, duplicate recipients, and self-crediting.
     */
    fun resolveMultiLevelRewards(
        requesterUid: String,
        ancestorChainUids: List<String>,
        settings: ReferralSettingsPayload
    ): List<Pair<Int, Pair<String, Long>>> {
        if (!settings.enabled || ancestorChainUids.isEmpty()) return emptyList()
        val activeRules: List<ReferralLevelRule> = if (settings.multiLevelEnabled && settings.levels.isNotEmpty()) {
            settings.levels.filter { it.enabled && it.rewardBcp > 0L }.sortedBy { it.level }
        } else {
            listOf(ReferralLevelRule(level = 1, rewardBcp = settings.referrerRewardBcp, enabled = settings.referrerRewardBcp > 0L))
        }
        val seen = hashSetOf(requesterUid)
        val payouts = mutableListOf<Pair<Int, Pair<String, Long>>>()
        activeRules.forEach { rule ->
            val idx = rule.level - 1
            if (idx in ancestorChainUids.indices) {
                val uid = ancestorChainUids[idx].trim()
                if (uid.isNotBlank() && seen.add(uid) && rule.rewardBcp > 0L) {
                    payouts += rule.level to (uid to rule.rewardBcp)
                }
            }
        }
        return payouts
    }

    /**
     * Computes percentage commission payouts per enabled upline level when a referred user earns [earnedBcp].
     */
    fun resolveCommissionPayouts(
        requesterUid: String,
        ancestorChainUids: List<String>,
        earnedBcp: Long,
        settings: ReferralSettingsPayload
    ): List<Pair<Int, Pair<String, Long>>> {
        if (!settings.enabled || !settings.multiLevelEnabled || earnedBcp <= 0L || ancestorChainUids.isEmpty()) {
            return emptyList()
        }
        val activeRules = settings.levels
            .filter { it.enabled && it.commissionPercent > 0.0 }
            .sortedBy { it.level }
        val seen = hashSetOf(requesterUid)
        val payouts = mutableListOf<Pair<Int, Pair<String, Long>>>()
        activeRules.forEach { rule ->
            val idx = rule.level - 1
            if (idx in ancestorChainUids.indices) {
                val uid = ancestorChainUids[idx].trim()
                val commBcp = kotlin.math.floor((earnedBcp.toDouble() * rule.commissionPercent) / 100.0)
                    .toLong()
                    .coerceIn(0L, 10_000L)
                if (uid.isNotBlank() && seen.add(uid) && commBcp > 0L) {
                    payouts += rule.level to (uid to commBcp)
                }
            }
        }
        return payouts
    }
}

object AdGatePolicy {
    fun canCreditRewardedAction(
        requireRewardedAd: Boolean,
        verifiedClaimId: String?
    ): Result<Unit> {
        if (requireRewardedAd && verifiedClaimId.isNullOrBlank()) {
            return Result.failure(
                IllegalStateException("Complete the Rewarded Video Ad to unlock and claim this reward.")
            )
        }
        return Result.success(Unit)
    }

    fun canWatchRewardedAd(
        adsEnabled: Boolean,
        dailyLimit: Long,
        todayCount: Int,
        perUserTotalLimit: Long,
        totalCount: Int
    ): Result<Unit> {
        if (!adsEnabled) {
            return Result.failure(IllegalStateException("Watch Ad rewards are currently disabled by Admin."))
        }
        if (todayCount >= dailyLimit) {
            return Result.failure(IllegalStateException("Daily Watch Ad limit ($dailyLimit) reached."))
        }
        if (perUserTotalLimit > 0L && totalCount >= perUserTotalLimit) {
            return Result.failure(IllegalStateException("Lifetime Watch Ad cap ($perUserTotalLimit) reached."))
        }
        return Result.success(Unit)
    }
}

object AdCooldownPolicy {
    fun validateTiers(tiers: List<AdCooldownTier>): Result<Unit> {
        tiers.forEachIndexed { idx, tier ->
            if (tier.startAdNumber < 1L) {
                return Result.failure(IllegalArgumentException("Tier ${idx + 1}: Start ad number must be at least 1."))
            }
            if (tier.endAdNumber != 0L && tier.endAdNumber < tier.startAdNumber) {
                return Result.failure(
                    IllegalArgumentException("Tier ${idx + 1}: End ad number (${tier.endAdNumber}) cannot be less than start (${tier.startAdNumber}). Use 0 for unlimited.")
                )
            }
            if (tier.rewardBcp !in 0L..1000L) {
                return Result.failure(IllegalArgumentException("Tier ${idx + 1}: Reward BCP must be between 0 and 1,000."))
            }
            if (tier.cooldownSeconds < 0L || tier.cooldownSeconds > 86_400L) {
                return Result.failure(IllegalArgumentException("Tier ${idx + 1}: Cooldown seconds must be between 0 and 86,400."))
            }
        }
        return Result.success(Unit)
    }

    /**
     * Finds the cooldown duration (in seconds) that applies AFTER watching `adNumber` (1-based).
     * Example: if a user just finished their 1st ad, `adNumber = 1`.
     * If `endAdNumber <= 0`, the tier acts as an open-ended upper bound (e.g. "7+ ads").
     */
    fun cooldownSecondsForAdNumber(
        adNumber: Long,
        featureCooldownEnabled: Boolean,
        tiers: List<AdCooldownTier>
    ): Long {
        if (!featureCooldownEnabled || adNumber <= 0L) return 0L
        val enabledTiers = tiers.filter { it.enabled }.sortedBy { it.startAdNumber }
        if (enabledTiers.isEmpty()) return 0L
        val exact = enabledTiers.firstOrNull { tier ->
            adNumber >= tier.startAdNumber && (tier.endAdNumber <= 0L || adNumber <= tier.endAdNumber)
        }
        if (exact != null) return exact.cooldownSeconds.coerceAtLeast(0L)
        val fallbackOpen = enabledTiers.lastOrNull { adNumber >= it.startAdNumber }
        return fallbackOpen?.cooldownSeconds?.coerceAtLeast(0L) ?: 0L
    }

    fun rewardBcpForAdNumber(
        adNumber: Long,
        tiers: List<AdCooldownTier>,
        fallbackRewardBcp: Long
    ): Long {
        if (adNumber <= 0L) return fallbackRewardBcp
        val enabledTiers = tiers.filter { it.enabled }.sortedBy { it.startAdNumber }
        if (enabledTiers.isEmpty()) return fallbackRewardBcp
        val exact = enabledTiers.firstOrNull { tier ->
            adNumber >= tier.startAdNumber && (tier.endAdNumber <= 0L || adNumber <= tier.endAdNumber)
        } ?: enabledTiers.lastOrNull { adNumber >= it.startAdNumber }
        val candidate = exact?.rewardBcp ?: 0L
        return if (candidate > 0L) candidate else fallbackRewardBcp
    }

    fun remainingCooldownMillis(
        cooldownUntilMillis: Long,
        serverNowMillis: Long
    ): Long = (cooldownUntilMillis - serverNowMillis).coerceAtLeast(0L)

    fun formatCooldownSeconds(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val mins = safe / 60L
        val secs = safe % 60L
        return if (mins > 0L) String.format(Locale.US, "%02dm %02ds", mins, secs) else "${secs}s"
    }
}

data class WithdrawalBreakdown(
    val requiredBcp: Long,
    val feeBcp: Long,
    val netBcp: Long,
    val exchangeRatePerBcp: Double,
    val currencyCode: String,
    val grossValue: Double,
    val feeValue: Double,
    val finalPayable: Double
)

data class WithdrawalAllocation(
    val amountBcp: Long,
    val fromEligible: Long,
    val fromNonCashable: Long,
    val newEligible: Long,
    val newNonCashable: Long,
    val newTotal: Long,
    val fromHistoricalInference: Boolean = false
)

data class WithdrawalRefundBalances(
    val newEligible: Long,
    val newNonCashable: Long,
    val newTotal: Long,
    val newPendingReserved: Long
)

object WithdrawalPolicy {
    fun allocateWithdrawal(
        eligibleBalance: Long,
        nonCashableBalance: Long,
        amountBcp: Long
    ): Result<WithdrawalAllocation> {
        if (amountBcp <= 0L) {
            return Result.failure(IllegalArgumentException("Withdrawal amount must be positive."))
        }
        if (eligibleBalance < 0L || nonCashableBalance < 0L) {
            return Result.failure(IllegalStateException("Invalid wallet balance state."))
        }
        val totalAvailable = eligibleBalance + nonCashableBalance
        if (totalAvailable < amountBcp) {
            return Result.failure(
                IllegalStateException(
                    "Insufficient BCP balance. Available: $totalAvailable BCP."
                )
            )
        }
        val fromEligible = minOf(eligibleBalance, amountBcp)
        val fromNonCashable = amountBcp - fromEligible
        val newEligible = eligibleBalance - fromEligible
        val newNonCashable = nonCashableBalance - fromNonCashable
        val newTotal = newEligible + newNonCashable
        return Result.success(
            WithdrawalAllocation(
                amountBcp = amountBcp,
                fromEligible = fromEligible,
                fromNonCashable = fromNonCashable,
                newEligible = newEligible,
                newNonCashable = newNonCashable,
                newTotal = newTotal
            )
        )
    }

    fun computeRefundBalances(
        currentEligible: Long,
        currentNonCashable: Long,
        currentPendingReserved: Long,
        fromEligible: Long,
        fromNonCashable: Long
    ): WithdrawalRefundBalances {
        val safeEligible = currentEligible.coerceAtLeast(0L)
        val safeNonCashable = currentNonCashable.coerceAtLeast(0L)
        val safeFromEligible = fromEligible.coerceAtLeast(0L)
        val safeFromNonCashable = fromNonCashable.coerceAtLeast(0L)
        val totalRefund = safeFromEligible + safeFromNonCashable
        val newEligible = safeEligible + safeFromEligible
        val newNonCashable = safeNonCashable + safeFromNonCashable
        val newTotal = newEligible + newNonCashable
        val newPending = (currentPendingReserved - totalRefund).coerceAtLeast(0L)
        return WithdrawalRefundBalances(
            newEligible = newEligible,
            newNonCashable = newNonCashable,
            newTotal = newTotal,
            newPendingReserved = newPending
        )
    }

    /**
     * Resolves exact refund split (`fromEligible` + `fromNonCashable`) for cancellations,
     * admin rejections, or failed payouts:
     * 1. Uses explicit `amountFromEligible` / `amountFromNonCashable` stored on the withdrawal document.
     * 2. Falls back to explicit split on the original `WITHDRAWAL_RESERVE` transaction if present.
     * 3. For legacy withdrawals without stored split fields, replays historical BCP transactions
     *    strictly before the target withdrawal reserve event and restores proportionally without
     *    inventing arbitrary `eligibleBalance` when no supporting history exists.
     */
    fun resolveRefundAllocation(
        amountBcp: Long,
        explicitFromEligible: Long?,
        explicitFromNonCashable: Long?,
        reserveTxFromEligible: Long? = null,
        reserveTxFromNonCashable: Long? = null,
        withdrawalId: String = "",
        withdrawalIdempotencyKey: String = "",
        withdrawalCreatedAt: Timestamp? = null,
        historicalTransactions: List<WalletTransaction> = emptyList()
    ): WithdrawalAllocation {
        val safeAmount = amountBcp.coerceAtLeast(0L)
        if (safeAmount == 0L) {
            return WithdrawalAllocation(0L, 0L, 0L, 0L, 0L, 0L)
        }

        if (explicitFromEligible != null && explicitFromNonCashable != null &&
            explicitFromEligible >= 0L && explicitFromNonCashable >= 0L &&
            explicitFromEligible + explicitFromNonCashable == safeAmount
        ) {
            return WithdrawalAllocation(
                amountBcp = safeAmount,
                fromEligible = explicitFromEligible,
                fromNonCashable = explicitFromNonCashable,
                newEligible = 0L,
                newNonCashable = 0L,
                newTotal = 0L,
                fromHistoricalInference = false
            )
        }

        if (reserveTxFromEligible != null && reserveTxFromNonCashable != null &&
            reserveTxFromEligible >= 0L && reserveTxFromNonCashable >= 0L &&
            reserveTxFromEligible + reserveTxFromNonCashable == safeAmount
        ) {
            return WithdrawalAllocation(
                amountBcp = safeAmount,
                fromEligible = reserveTxFromEligible,
                fromNonCashable = reserveTxFromNonCashable,
                newEligible = 0L,
                newNonCashable = 0L,
                newTotal = 0L,
                fromHistoricalInference = false
            )
        }

        val sortedLedger = historicalTransactions
            .filter {
                it.currencyBucket != "GAME_POINTS" &&
                    it.type != TransactionType.GAME_POINTS_CREDIT.name &&
                    it.type != TransactionType.GAME_POINTS_DEBIT.name &&
                    it.amount > 0L
            }
            .sortedWith(
                compareBy<WalletTransaction>(
                    { it.createdAt?.seconds ?: Long.MAX_VALUE },
                    { it.createdAt?.nanoseconds ?: Int.MAX_VALUE },
                    { it.id }
                )
            )

        val targetTxId = if (withdrawalIdempotencyKey.isNotBlank()) "tx_$withdrawalIdempotencyKey" else ""
        val fallbackTargetTxId = if (withdrawalId.isNotBlank()) "tx_wd_res_$withdrawalId" else ""
        val targetIdx = sortedLedger.indexOfFirst { tx ->
            (targetTxId.isNotEmpty() && tx.id == targetTxId) ||
                (fallbackTargetTxId.isNotEmpty() && tx.id == fallbackTargetTxId) ||
                (tx.type == TransactionType.WITHDRAWAL_RESERVE.name &&
                    ((withdrawalId.isNotEmpty() && tx.referenceId == withdrawalId) ||
                        (withdrawalIdempotencyKey.isNotEmpty() && tx.idempotencyKey == withdrawalIdempotencyKey)))
        }

        val priorTxs = when {
            targetIdx >= 0 -> sortedLedger.subList(0, targetIdx)
            withdrawalCreatedAt != null -> sortedLedger.filter { tx ->
                val isSelfReserveOrRelease =
                    (withdrawalId.isNotEmpty() && tx.referenceId == withdrawalId) ||
                        (withdrawalIdempotencyKey.isNotEmpty() && tx.idempotencyKey == withdrawalIdempotencyKey)
                val ts = tx.createdAt
                !isSelfReserveOrRelease && ts != null &&
                    (ts.seconds < withdrawalCreatedAt.seconds ||
                        (ts.seconds == withdrawalCreatedAt.seconds && ts.nanoseconds <= withdrawalCreatedAt.nanoseconds))
            }
            else -> sortedLedger.filterNot { tx ->
                (withdrawalId.isNotEmpty() && tx.referenceId == withdrawalId) ||
                    (withdrawalIdempotencyKey.isNotEmpty() && tx.idempotencyKey == withdrawalIdempotencyKey)
            }
        }

        var elig = 0L
        var nonCash = 0L
        val priorSplits = mutableMapOf<String, Pair<Long, Long>>()

        priorTxs.forEach { tx ->
            when (tx.type) {
                TransactionType.CREDIT.name,
                TransactionType.ADJUSTMENT.name,
                TransactionType.LUDO_REWARD.name -> {
                    if (tx.withdrawableEligible) elig += tx.amount else nonCash += tx.amount
                }
                TransactionType.DEBIT.name,
                TransactionType.REVERSAL.name,
                TransactionType.LUDO_ENTRY.name -> {
                    val fromNc = minOf(nonCash, tx.amount)
                    val fromEl = minOf(elig, tx.amount - fromNc)
                    nonCash -= fromNc
                    elig -= fromEl
                }
                TransactionType.WITHDRAWAL_RESERVE.name -> {
                    val hasExplicit = tx.amountFromEligible >= 0L && tx.amountFromNonCashable >= 0L &&
                        (tx.amountFromEligible + tx.amountFromNonCashable == tx.amount)
                    val (fromEl, fromNc) = if (hasExplicit) {
                        tx.amountFromEligible to tx.amountFromNonCashable
                    } else {
                        val el = minOf(elig, tx.amount)
                        val nc = minOf(nonCash, tx.amount - el)
                        el to nc
                    }
                    elig = (elig - fromEl).coerceAtLeast(0L)
                    nonCash = (nonCash - fromNc).coerceAtLeast(0L)
                    if (tx.referenceId.isNotBlank()) {
                        priorSplits[tx.referenceId] = fromEl to fromNc
                    }
                }
                TransactionType.WITHDRAWAL_RELEASE.name -> {
                    val hasExplicit = tx.amountFromEligible >= 0L && tx.amountFromNonCashable >= 0L &&
                        (tx.amountFromEligible + tx.amountFromNonCashable == tx.amount)
                    if (hasExplicit) {
                        elig += tx.amountFromEligible
                        nonCash += tx.amountFromNonCashable
                    } else {
                        val matched = priorSplits[tx.referenceId]
                        if (matched != null && matched.first + matched.second == tx.amount) {
                            elig += matched.first
                            nonCash += matched.second
                        } else {
                            // Never fabricate unverified eligibleBalance when prior reserve split is missing
                            nonCash += tx.amount
                        }
                    }
                }
                else -> Unit
            }
        }

        val totalBefore = elig + nonCash
        val (inferredElig, inferredNonCash) = if (totalBefore > 0L) {
            val fromEl = minOf(elig, safeAmount)
            val fromNc = safeAmount - fromEl
            fromEl to fromNc
        } else {
            // Deterministic zero-history fallback: never fabricate eligibleBalance without ledger proof
            0L to safeAmount
        }

        return WithdrawalAllocation(
            amountBcp = safeAmount,
            fromEligible = inferredElig,
            fromNonCashable = inferredNonCash,
            newEligible = 0L,
            newNonCashable = 0L,
            newTotal = 0L,
            fromHistoricalInference = true
        )
    }

    fun calculateBreakdown(
        amountBcp: Long,
        exchangeRatePerBcp: Double,
        feePercent: Double,
        currencyCode: String,
        fixedFeeBcp: Long = 0L
    ): WithdrawalBreakdown {
        val safeBcp = amountBcp.coerceAtLeast(0L)
        val safeRate = exchangeRatePerBcp.coerceAtLeast(0.0)
        val safeFeePct = feePercent.coerceIn(0.0, 50.0)
        val safeFixedFee = fixedFeeBcp.coerceAtLeast(0L)
        val percentFeeBcp = if (safeBcp <= 1L) 0L else ((safeBcp * safeFeePct) / 100.0).toLong().coerceAtLeast(0L)
        val rawTotalFee = percentFeeBcp + safeFixedFee
        val feeBcp = if (safeBcp <= 0L) 0L else rawTotalFee.coerceIn(0L, (safeBcp - 1L).coerceAtLeast(0L))
        val netBcp = (safeBcp - feeBcp).coerceAtLeast(0L)
        return WithdrawalBreakdown(
            requiredBcp = safeBcp,
            feeBcp = feeBcp,
            netBcp = netBcp,
            exchangeRatePerBcp = safeRate,
            currencyCode = currencyCode,
            grossValue = safeBcp * safeRate,
            feeValue = feeBcp * safeRate,
            finalPayable = netBcp * safeRate
        )
    }

    /**
     * Enforces daily withdrawal eligibility, global daily count/amount caps,
     * and independent per-method daily caps. Limit <= 0 means unlimited.
     */
    fun checkDailyWithdrawalLimit(
        amountBcp: Long,
        usedCountToday: Int,
        usedBcpToday: Long,
        dailyEligibilityEnabled: Boolean,
        globalDailyLimitCount: Int,
        globalDailyLimitBcp: Long,
        methodDailyLimitCount: Int = 0,
        methodDailyLimitBcp: Long = 0L,
        methodUsedCountToday: Int = usedCountToday,
        methodUsedBcpToday: Long = usedBcpToday
    ): Result<Unit> {
        if (!dailyEligibilityEnabled) {
            return Result.failure(IllegalStateException("Daily withdrawals are currently paused by Admin."))
        }
        if (globalDailyLimitCount > 0 && usedCountToday >= globalDailyLimitCount) {
            return Result.failure(
                IllegalStateException("Daily withdrawal limit reached ($usedCountToday/$globalDailyLimitCount today). Try again tomorrow.")
            )
        }
        if (globalDailyLimitBcp > 0L && (usedBcpToday + amountBcp) > globalDailyLimitBcp) {
            val remaining = (globalDailyLimitBcp - usedBcpToday).coerceAtLeast(0L)
            return Result.failure(
                IllegalStateException("Daily withdrawal amount cap exceeded ($remaining BCP remaining today).")
            )
        }
        if (methodDailyLimitCount > 0 && methodUsedCountToday >= methodDailyLimitCount) {
            return Result.failure(
                IllegalStateException("Daily method limit reached ($methodUsedCountToday/$methodDailyLimitCount today). Try again tomorrow.")
            )
        }
        if (methodDailyLimitBcp > 0L && (methodUsedBcpToday + amountBcp) > methodDailyLimitBcp) {
            val remaining = (methodDailyLimitBcp - methodUsedBcpToday).coerceAtLeast(0L)
            return Result.failure(
                IllegalStateException("Daily method amount cap exceeded ($remaining BCP remaining today).")
            )
        }
        return Result.success(Unit)
    }

    fun requiredBcpForFiatTarget(
        targetFiat: Long,
        exchangeRatePerBcp: Double,
        feePercent: Double
    ): Long {
        if (targetFiat <= 0L || exchangeRatePerBcp <= 0.0) return 0L
        val feeFraction = (feePercent.coerceIn(0.0, 50.0) / 100.0).coerceAtMost(0.95)
        val netBcpNeeded = targetFiat.toDouble() / exchangeRatePerBcp
        return ceil(netBcpNeeded / (1.0 - feeFraction)).toLong().coerceAtLeast(10L)
    }

    fun validateAndFormatDetails(
        method: WithdrawalMethod,
        rawDetails: String,
        upiHolderName: String,
        upiId: String,
        impsHolderName: String,
        impsBankName: String,
        impsAccountNumber: String,
        impsIfscCode: String,
        giftDenomination: Long?,
        giftCurrencyCode: String,
        giftEmail: String
    ): Result<String> {
        return when (method) {
            WithdrawalMethod.UPI -> {
                val name = upiHolderName.trim()
                val id = upiId.trim()
                if (name.length < 2) {
                    Result.failure(IllegalArgumentException("Enter account holder name."))
                } else if (!id.contains("@") || id.length < 5) {
                    Result.failure(IllegalArgumentException("Enter a valid UPI ID (e.g., name@upi)."))
                } else {
                    Result.success("UPI: $name | $id".take(300))
                }
            }
            WithdrawalMethod.IMPS -> {
                val holder = impsHolderName.trim()
                val bank = impsBankName.trim()
                val acct = impsAccountNumber.trim().replace(" ", "")
                val ifsc = impsIfscCode.trim().uppercase(Locale.US)
                when {
                    holder.length < 2 -> Result.failure(IllegalArgumentException("Enter Account Holder Name."))
                    bank.length < 2 -> Result.failure(IllegalArgumentException("Enter Bank Name."))
                    acct.length < 6 || !acct.all { it.isDigit() } ->
                        Result.failure(IllegalArgumentException("Enter a valid numeric Account Number."))
                    ifsc.length != 11 -> Result.failure(IllegalArgumentException("Enter a valid 11-character IFSC Code."))
                    else -> Result.success("IMPS: $holder | $bank | $acct | $ifsc".take(300))
                }
            }
            WithdrawalMethod.GIFT_CARD -> {
                val email = giftEmail.trim()
                if (giftDenomination == null || giftDenomination <= 0L) {
                    Result.failure(IllegalArgumentException("Select a Gift Card denomination."))
                } else if (!email.contains("@") || !email.contains(".") || email.length < 5) {
                    Result.failure(IllegalArgumentException("Enter a valid Email ID for voucher delivery."))
                } else {
                    val symbol = if (giftCurrencyCode.equals("USD", true) || giftCurrencyCode.equals("USDT", true)) "$" else "₹"
                    Result.success("Gift Card ($symbol$giftDenomination) | $email".take(300))
                }
            }
            WithdrawalMethod.BINANCE, WithdrawalMethod.USDT -> {
                val cleaned = rawDetails.trim()
                if (cleaned.length < 4) {
                    Result.failure(IllegalArgumentException("Enter valid payout destination (min 4 chars)."))
                } else {
                    Result.success(cleaned.take(300))
                }
            }
        }
    }
}

object SpinWheelPolicy {
    const val PROBABILITY_TOLERANCE = 0.05

    fun defaultSegments(): List<SpinSegment> = listOf(
        SpinSegment(id = "seg_1", label = "5 BCP", rewardBcp = 5L, probabilityPercent = 35.0, enabled = true, colorHex = 0xFF2563EB),
        SpinSegment(id = "seg_2", label = "10 BCP", rewardBcp = 10L, probabilityPercent = 25.0, enabled = true, colorHex = 0xFF059669),
        SpinSegment(id = "seg_3", label = "15 BCP", rewardBcp = 15L, probabilityPercent = 20.0, enabled = true, colorHex = 0xFF7C3AED),
        SpinSegment(id = "seg_4", label = "25 BCP", rewardBcp = 25L, probabilityPercent = 12.0, enabled = true, colorHex = 0xFFD97706),
        SpinSegment(id = "seg_5", label = "50 BCP", rewardBcp = 50L, probabilityPercent = 8.0, enabled = true, colorHex = 0xFF0EA5E9)
    )

    fun validateSegments(segments: List<SpinSegment>): Result<Unit> {
        val enabled = segments.filter { it.enabled }
        if (enabled.size < 2) {
            return Result.failure(IllegalArgumentException("At least 2 Spin Wheel segments must be enabled."))
        }
        enabled.forEachIndexed { idx, seg ->
            if (seg.label.trim().isBlank()) {
                return Result.failure(IllegalArgumentException("Enabled segment #${idx + 1} needs a label."))
            }
            if (seg.rewardBcp < 0L) {
                return Result.failure(IllegalArgumentException("Segment '${seg.label}' reward cannot be negative."))
            }
            if (seg.probabilityPercent <= 0.0) {
                return Result.failure(IllegalArgumentException("Enabled segment '${seg.label}' probability must be > 0%."))
            }
        }
        val totalPct = enabled.sumOf { it.probabilityPercent }
        if (abs(totalPct - 100.0) > PROBABILITY_TOLERANCE) {
            return Result.failure(
                IllegalArgumentException(
                    "Enabled Spin Wheel probabilities must equal 100.0% (currently ${String.format(Locale.US, "%.2f", totalPct)}%)."
                )
            )
        }
        return Result.success(Unit)
    }

    data class SelectedSpinOutcome(
        val enabledIndex: Int,
        val segment: SpinSegment
    )

    /**
     * Selects an enabled segment given [fraction01] in [0.0, 1.0).
     */
    fun selectWeightedSegment(
        segments: List<SpinSegment>,
        fraction01: Double
    ): SelectedSpinOutcome {
        val enabled = segments.filter { it.enabled && it.probabilityPercent > 0.0 }
            .ifEmpty { defaultSegments() }
        val total = enabled.sumOf { it.probabilityPercent }.coerceAtLeast(0.0001)
        val clamped = fraction01.coerceIn(0.0, 0.99999999)
        var target = clamped * total
        enabled.forEachIndexed { idx, seg ->
            target -= seg.probabilityPercent
            if (target <= 0.0) {
                return SelectedSpinOutcome(idx, seg)
            }
        }
        return SelectedSpinOutcome(enabled.lastIndex, enabled.last())
    }

    /**
     * Computes exact clockwise rotation angle so the top fixed pointer (-90 deg)
     * stops dead-center inside [segmentIndex] among [totalSegments], regardless of [currentAngle].
     * Canvas draws segment `i` starting at `i * sweep - 90f - sweep / 2f`.
     */
    fun computeTargetSpinAngle(
        currentAngle: Float,
        segmentIndex: Int,
        totalSegments: Int,
        extraFullRotations: Int = 5
    ): Float {
        if (totalSegments <= 0) return currentAngle + extraFullRotations * 360f
        val safeIdx = ((segmentIndex % totalSegments) + totalSegments) % totalSegments
        val sweep = 360f / totalSegments.toFloat()
        val desiredMod = ((360f - (safeIdx * sweep) % 360f) % 360f + 360f) % 360f
        val currentMod = ((currentAngle % 360f) + 360f) % 360f
        val deltaMod = ((desiredMod - currentMod) + 360f) % 360f
        return currentAngle + (extraFullRotations.coerceAtLeast(1) * 360f) + deltaMod
    }
}

object RemoveAdsPolicy {
    fun shouldShowPassiveAds(
        placementEnabled: Boolean,
        userRemoveAdsUnlocked: Boolean = false
    ): Boolean = placementEnabled && !userRemoveAdsUnlocked

    fun validateUnlockPurchase(
        settings: RemoveAdsSettingsPayload,
        userUnlocked: Boolean,
        walletTotalBcp: Long
    ): Result<Unit> {
        if (userUnlocked) {
            return Result.failure(IllegalStateException("Ad-Free Experience is already active on your account."))
        }
        if (!settings.enabled || !settings.allowSelfUnlockWithBcp) {
            return Result.failure(IllegalStateException("Ad-Free self-unlock is disabled."))
        }
        val cost = settings.unlockCostBcp.coerceAtLeast(1L)
        if (walletTotalBcp < cost) {
            return Result.failure(IllegalStateException("Insufficient BCP balance."))
        }
        return Result.success(Unit)
    }
}

object RewardEngineLogic {
    fun computeCheckinStreakDay(lastStreakDay: Long?): Long =
        ((lastStreakDay ?: 0L).coerceAtLeast(0L) % 7L) + 1L

    fun parseCheckinConfig(
        optionsJson: String?,
        fallbackBase: Long,
        fallbackBonus: Long,
        fallbackBudget: Long,
        json: Json = Json { ignoreUnknownKeys = true }
    ): CheckinConfigPayload {
        if (!optionsJson.isNullOrBlank()) {
            try {
                val decoded = json.decodeFromString<CheckinConfigPayload>(optionsJson)
                if (decoded.dailyRewards.size == 7 && decoded.dailyRewards.all { it >= 0L }) {
                    return decoded
                }
            } catch (_: Exception) {
            }
        }
        val generated = (1L..7L).map { day ->
            computeCheckinReward(fallbackBase, fallbackBonus, day, fallbackBudget)
        }
        return CheckinConfigPayload(dailyRewards = generated)
    }

    fun computeCheckinRewardForDay(
        streakDay: Long,
        configPayload: CheckinConfigPayload?,
        baseRewardBcp: Long,
        streakBonusBcp: Long,
        dailyBudgetBcp: Long
    ): Long {
        val dayIdx = (streakDay.coerceIn(1L, 7L) - 1L).toInt()
        val configured = configPayload?.dailyRewards?.getOrNull(dayIdx)
        if (configured != null && configured > 0L) {
            return configured.coerceAtMost(dailyBudgetBcp.coerceAtLeast(configured))
        }
        return computeCheckinReward(baseRewardBcp, streakBonusBcp, streakDay, dailyBudgetBcp)
    }

    fun computeCheckinReward(
        baseRewardBcp: Long,
        streakBonusBcp: Long,
        streakDay: Long,
        dailyBudgetBcp: Long
    ): Long {
        val base = baseRewardBcp.coerceIn(1L, 500L)
        val bonus = streakBonusBcp.coerceIn(0L, 100L)
        val day = streakDay.coerceIn(1L, 7L)
        val cap = dailyBudgetBcp.coerceAtLeast(base)
        return (base + (day - 1L) * bonus).coerceAtMost(cap)
    }

    fun canClaimCheckinToday(
        configEnabled: Boolean,
        dateKey: String,
        existingDateKeys: Collection<String>
    ): Result<Unit> {
        if (!configEnabled) {
            return Result.failure(IllegalStateException("Daily check-in is currently paused by Admin."))
        }
        if (existingDateKeys.any { it == dateKey }) {
            return Result.failure(IllegalStateException("Today's check-in has already been claimed."))
        }
        return Result.success(Unit)
    }

    fun canAttemptDailyFeature(
        featureLabel: String,
        enabled: Boolean,
        dailyLimit: Long,
        todayCount: Int,
        perUserTotalLimit: Long = 0L,
        totalCount: Int = 0
    ): Result<Unit> {
        if (!enabled) {
            return Result.failure(IllegalStateException("$featureLabel is currently disabled by Admin."))
        }
        if (todayCount >= dailyLimit) {
            return Result.failure(
                IllegalStateException("Daily $featureLabel limit ($dailyLimit) reached. Come back tomorrow!")
            )
        }
        if (perUserTotalLimit > 0L && totalCount >= perUserTotalLimit) {
            return Result.failure(
                IllegalStateException("Maximum per-user $featureLabel limit ($perUserTotalLimit) reached.")
            )
        }
        return Result.success(Unit)
    }

    fun parseScratchConfig(
        optionsJson: String?,
        json: Json = Json { ignoreUnknownKeys = true }
    ): ScratchConfigPayload {
        if (!optionsJson.isNullOrBlank()) {
            val trimmed = optionsJson.trim()
            if (trimmed.startsWith("{")) {
                try {
                    val cfg = json.decodeFromString<ScratchConfigPayload>(trimmed)
                    if (cfg.weightedPrizes.isNotEmpty() || cfg.prizes.isNotEmpty()) {
                        val normalizedPrizes = if (cfg.prizes.isNotEmpty()) cfg.prizes else cfg.weightedPrizes.filter { it.enabled }.map { it.rewardBcp }
                        return cfg.copy(prizes = normalizedPrizes)
                    }
                } catch (_: Exception) {
                }
            }
            if (trimmed.startsWith("[")) {
                try {
                    val list = json.decodeFromString<List<Long>>(trimmed)
                    if (list.isNotEmpty()) return ScratchConfigPayload(prizes = list, revealBeforeClaim = true)
                } catch (_: Exception) {
                }
            }
        }
        return ScratchConfigPayload()
    }

    fun selectScratchPrize(
        config: ScratchConfigPayload,
        fraction01: Double
    ): Long {
        val weighted = config.weightedPrizes.filter { it.enabled && it.probabilityPercent > 0.0 && it.rewardBcp >= 0L }
        if (weighted.isNotEmpty()) {
            val total = weighted.sumOf { it.probabilityPercent }.coerceAtLeast(0.0001)
            var target = fraction01.coerceIn(0.0, 0.99999999) * total
            weighted.forEach { opt ->
                target -= opt.probabilityPercent
                if (target <= 0.0) return opt.rewardBcp
            }
            return weighted.last().rewardBcp
        }
        val list = config.prizes.ifEmpty { listOf(10L) }
        val idx = (fraction01.coerceIn(0.0, 0.99999999) * list.size).toInt().coerceIn(0, list.lastIndex)
        return list[idx].coerceAtLeast(0L)
    }

    fun normalizedWeightedPrizes(config: ScratchConfigPayload): List<ScratchPrizeOption> {
        if (config.weightedPrizes.isNotEmpty()) return config.weightedPrizes
        val list = config.prizes.ifEmpty { listOf(5L, 10L, 15L, 20L, 25L, 50L) }
        val eq = 100.0 / list.size.toDouble()
        return list.mapIndexed { idx, amt ->
            ScratchPrizeOption(
                id = "scratch_${idx + 1}",
                rewardBcp = amt,
                probabilityPercent = eq,
                enabled = true
            )
        }
    }
}

object TaskFilterLogic {
    fun classifyTaskStatus(
        taskId: String,
        submissions: List<TaskSubmission>
    ): TaskLifecycleStatus {
        val matching = submissions.filter { it.taskId == taskId }
        if (matching.isEmpty()) return TaskLifecycleStatus.AVAILABLE
        if (matching.any { it.status == SubmissionStatus.CLAIMED.name }) {
            return TaskLifecycleStatus.COMPLETED
        }
        if (matching.any { it.status == SubmissionStatus.APPROVED.name }) {
            return TaskLifecycleStatus.APPROVED
        }
        if (matching.any { it.status == SubmissionStatus.PENDING.name }) {
            return TaskLifecycleStatus.PENDING
        }
        if (matching.any { it.status == SubmissionStatus.REJECTED.name }) {
            return TaskLifecycleStatus.REJECTED
        }
        return TaskLifecycleStatus.AVAILABLE
    }

    fun canSubmitTask(
        task: EarningTask,
        existingSubmissions: List<TaskSubmission>
    ): Result<Unit> {
        if (!task.active) {
            return Result.failure(IllegalStateException("This task is no longer active."))
        }
        return when (classifyTaskStatus(task.id, existingSubmissions)) {
            TaskLifecycleStatus.COMPLETED ->
                Result.failure(IllegalStateException("You have already claimed the reward for this task."))
            TaskLifecycleStatus.APPROVED ->
                Result.failure(IllegalStateException("This task is approved. Watch the rewarded ad to claim your points."))
            TaskLifecycleStatus.PENDING ->
                Result.failure(IllegalStateException("A submission for this task is already under review."))
            TaskLifecycleStatus.AVAILABLE, TaskLifecycleStatus.REJECTED ->
                Result.success(Unit)
        }
    }

    fun validateSubmissionInputs(
        task: EarningTask,
        answerText: String,
        proofUrl: String
    ): Result<Unit> {
        if (task.verificationModeEnum() == TaskVerificationMode.AUTOMATIC) {
            return Result.success(Unit)
        }
        if (task.requiresText && answerText.trim().isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter your text proof / answer."))
        }
        if (task.requiresScreenshot && proofUrl.trim().isEmpty()) {
            return Result.failure(IllegalArgumentException("Please attach a screenshot proof."))
        }
        return Result.success(Unit)
    }
}

object MiniGamePolicy {
    fun supportsCustomTimeLimit(gameKey: String): Boolean {
        return gameKey != MiniGameKeys.TIC_TAC_TOE && gameKey != MiniGameKeys.QUIZ
    }

    fun isHtmlGameKey(gameKey: String): Boolean = gameKey.startsWith("html_")

    fun effectiveTimeLimitSeconds(gameKey: String, requestedSeconds: Long): Long {
        return when {
            !supportsCustomTimeLimit(gameKey) -> 0L
            isHtmlGameKey(gameKey) -> requestedSeconds.coerceIn(0L, 3600L)
            requestedSeconds > 0L -> requestedSeconds
            else -> 60L
        }
    }

    fun resolveTimeLimitSeconds(rule: MiniGameRule): Long {
        return effectiveTimeLimitSeconds(rule.gameKey, rule.timeLimitSeconds)
    }

    fun validateRule(rule: MiniGameRule): Result<Unit> {
        if (rule.gameKey.isBlank() || rule.title.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Game title must be at least 2 characters."))
        }
        if (rule.rewardBcp !in 0L..1000L) {
            return Result.failure(IllegalArgumentException("${rule.title}: Reward BCP must be between 0 and 1,000."))
        }
        if (rule.timeLimitSeconds !in 0L..3600L) {
            return Result.failure(IllegalArgumentException("${rule.title}: Time limit must be 0–3,600 seconds."))
        }
        if (rule.dailyRewardLimit < 0L || rule.dailyRewardLimit > 1000L) {
            return Result.failure(IllegalArgumentException("${rule.title}: Daily limit must be 0–1,000."))
        }
        return Result.success(Unit)
    }

    fun sessionIdempotencyKey(gameKey: String, sessionId: String): String =
        WalletLedgerPolicy.sanitizeKey("mg_${gameKey}_${sessionId}")
}

object HtmlGamePolicy {
    fun normalizeGameUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase()
        return when {
            lower.startsWith("https://") || lower.startsWith("http://") -> trimmed
            lower.startsWith("javascript:") || lower.startsWith("file:") || lower.startsWith("data:") || lower.startsWith("content:") || lower.startsWith("intent:") -> trimmed
            trimmed.contains('.') && !trimmed.contains(' ') -> "https://$trimmed"
            else -> trimmed
        }
    }

    fun isValidHttpUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.length in 8..500 &&
            (trimmed.startsWith("https://", ignoreCase = true) || trimmed.startsWith("http://", ignoreCase = true)) &&
            !trimmed.contains(' ')
    }

    fun isValidImageValue(imageUrl: String): Boolean {
        val trimmed = imageUrl.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed.startsWith("data:image/")) return trimmed.length <= 150_000
        return isValidHttpUrl(trimmed)
    }

    fun validateGame(game: HtmlGameConfig): Result<Unit> {
        if (game.title.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Game name must be at least 2 characters."))
        }
        if (game.title.trim().length > 80) {
            return Result.failure(IllegalArgumentException("Game name must be 80 characters or less."))
        }
        if (game.subtitle.trim().length > 160) {
            return Result.failure(IllegalArgumentException("Short description must be 160 characters or less."))
        }
        if (!isValidHttpUrl(game.gameUrl)) {
            return Result.failure(IllegalArgumentException("Enter a valid http:// or https:// HTML Game URL."))
        }
        if (!isValidImageValue(game.imageUrl)) {
            return Result.failure(IllegalArgumentException("Game image must be a valid URL or a smaller picked photo."))
        }
        if (game.rewardBcp !in 0L..1000L) {
            return Result.failure(IllegalArgumentException("Reward points must be between 0 and 1,000 BCP."))
        }
        if (game.timeLimitSeconds !in 0L..3600L) {
            return Result.failure(IllegalArgumentException("Time limit must be between 0 and 3,600 seconds (0 = No Limit)."))
        }
        return Result.success(Unit)
    }
}

object QuizPolicy {
    fun validateCategory(cat: QuizCategory): Result<Unit> {
        if (cat.name.trim().isEmpty()) {
            return Result.failure(IllegalArgumentException("Category name cannot be empty."))
        }
        return Result.success(Unit)
    }

    fun validateQuestion(q: QuizQuestion): Result<Unit> {
        if (q.categoryId.isBlank()) {
            return Result.failure(IllegalArgumentException("Select a category for the question."))
        }
        if (q.question.trim().length < 3) {
            return Result.failure(IllegalArgumentException("Question text must be at least 3 characters."))
        }
        if (q.options.size != 4 || q.options.any { it.trim().isEmpty() }) {
            return Result.failure(IllegalArgumentException("All 4 MCQ options (A, B, C, D) are required."))
        }
        if (q.correctIndex !in 0..3) {
            return Result.failure(IllegalArgumentException("Select a valid correct option (A–D)."))
        }
        return Result.success(Unit)
    }

    fun evaluateAnswer(question: QuizQuestion, selectedIndex: Int): Boolean {
        return selectedIndex in question.options.indices && selectedIndex == question.correctIndex
    }

    fun attemptIdempotencyKey(questionId: String, attemptId: String): String =
        WalletLedgerPolicy.sanitizeKey("qz_${questionId}_${attemptId}")
}

data class ParsedWithdrawalDetails(
    val holderName: String = "",
    val upiId: String = "",
    val bankName: String = "",
    val accountNumber: String = "",
    val ifscCode: String = "",
    val giftDenomination: String = "",
    val giftEmail: String = "",
    val rawDestination: String = ""
)

object WithdrawalDetailsParser {
    fun parse(method: String, paymentDetails: String): ParsedWithdrawalDetails {
        val raw = paymentDetails.trim()
        if (raw.isEmpty()) return ParsedWithdrawalDetails()
        val upperMethod = method.trim().uppercase(Locale.US)
        val parts = raw.split("|").map { it.trim() }

        return when {
            upperMethod == WithdrawalMethod.UPI.name || raw.startsWith("UPI:", ignoreCase = true) -> {
                val first = parts.firstOrNull().orEmpty()
                val holder = first.removePrefix("UPI:").removePrefix("upi:").trim()
                val upi = parts.getOrNull(1).orEmpty().ifBlank {
                    if (first.contains("@") && parts.size == 1) first else ""
                }
                ParsedWithdrawalDetails(
                    holderName = if (holder == upi) "" else holder,
                    upiId = upi,
                    rawDestination = raw
                )
            }
            upperMethod == WithdrawalMethod.IMPS.name || raw.startsWith("IMPS:", ignoreCase = true) -> {
                val first = parts.firstOrNull().orEmpty()
                val holder = first.removePrefix("IMPS:").removePrefix("imps:").trim()
                val bank = parts.getOrNull(1).orEmpty()
                val acct = parts.getOrNull(2).orEmpty()
                val ifsc = parts.getOrNull(3).orEmpty().uppercase(Locale.US)
                ParsedWithdrawalDetails(
                    holderName = holder,
                    bankName = bank,
                    accountNumber = acct,
                    ifscCode = ifsc,
                    rawDestination = raw
                )
            }
            upperMethod == WithdrawalMethod.GIFT_CARD.name || raw.startsWith("Gift Card", ignoreCase = true) -> {
                val first = parts.firstOrNull().orEmpty()
                val denom = first.substringAfter("(", "").substringBefore(")", "").trim()
                val email = parts.getOrNull(1).orEmpty()
                ParsedWithdrawalDetails(
                    giftDenomination = denom,
                    giftEmail = email,
                    rawDestination = raw
                )
            }
            else -> ParsedWithdrawalDetails(rawDestination = raw)
        }
    }

    fun formatFullRequestSummary(
        req: WithdrawalRequest,
        userName: String = "",
        userEmail: String = ""
    ): String {
        val parsed = parse(req.method, req.paymentDetails)
        return buildString {
            appendLine("Withdrawal Request ID: ${req.id}")
            appendLine("Status: ${req.status}")
            appendLine("User ID: ${req.userId}")
            if (userName.isNotBlank()) appendLine("User Name: $userName")
            if (userEmail.isNotBlank()) appendLine("User Email: $userEmail")
            appendLine("Method: ${req.method}")
            appendLine("Amount: ${req.amountBcp} BCP (Fee: ${req.feeBcp} BCP, Net: ${req.netBcp} BCP)")
            appendLine("Payout: ${String.format(Locale.US, "%.2f", req.estimatedPayoutAmount)} ${req.currencyCode}")
            if (parsed.holderName.isNotBlank()) appendLine("Account Holder: ${parsed.holderName}")
            if (parsed.upiId.isNotBlank()) appendLine("UPI ID: ${parsed.upiId}")
            if (parsed.bankName.isNotBlank()) appendLine("Bank: ${parsed.bankName}")
            if (parsed.accountNumber.isNotBlank()) appendLine("Account Number: ${parsed.accountNumber}")
            if (parsed.ifscCode.isNotBlank()) appendLine("IFSC Code: ${parsed.ifscCode}")
            if (parsed.giftDenomination.isNotBlank()) appendLine("Voucher Value: ${parsed.giftDenomination}")
            if (parsed.giftEmail.isNotBlank()) appendLine("Delivery Email: ${parsed.giftEmail}")
            appendLine("Payment Details: ${req.paymentDetails}")
            if (req.paymentReference.isNotBlank()) appendLine("Transaction Ref / UTR: ${req.paymentReference}")
            if (req.adminNote.isNotBlank()) append("Admin Note: ${req.adminNote}")
        }.trim()
    }
}

object ReviewEligibilityPolicy {
    const val MIN_INSTALL_AGE_MILLIS: Long = 2L * 24L * 60L * 60L * 1000L
    const val COOLDOWN_MILLIS: Long = 7L * 24L * 60L * 60L * 1000L

    private val SAFE_ROUTES = setOf("home")

    fun isEligible(
        firstSeenAtMillis: Long,
        nowMillis: Long,
        lastPromptAtMillis: Long,
        withdrawalPendingPriority: Boolean,
        currentRoute: String,
        isAnyDialogOpen: Boolean,
        isBusyLoading: Boolean
    ): Boolean {
        if (firstSeenAtMillis <= 0L || nowMillis <= 0L) return false
        if (isAnyDialogOpen || isBusyLoading) return false
        if (currentRoute.trim().lowercase(Locale.US) !in SAFE_ROUTES) return false

        if (lastPromptAtMillis > 0L && (nowMillis - lastPromptAtMillis) < COOLDOWN_MILLIS) {
            return false
        }

        if (withdrawalPendingPriority) {
            return true
        }

        return (nowMillis - firstSeenAtMillis) >= MIN_INSTALL_AGE_MILLIS
    }
}

enum class AdResolutionDiagnosticCode(val label: String) {
    NETWORK_DISABLED("Network Disabled"),
    PLACEMENT_DISABLED("Placement Disabled"),
    MISSING_AD_UNIT_ID("Missing Ad Unit ID"),
    INVALID_CONFIGURATION("Invalid Configuration"),
    SERVER_VERIFICATION_REQUIRED("Server Verification Required"),
    NO_ELIGIBLE_NETWORK("No Eligible Network")
}

data class AdPlacementResolution(
    val candidates: List<ResolvedAdCandidate>,
    val diagnosticCode: AdResolutionDiagnosticCode? = null,
    val message: String = "",
    val networkReasons: Map<AdNetworkType, AdResolutionDiagnosticCode> = emptyMap()
)

data class ResolvedAdCandidate(
    val network: AdNetworkType,
    val format: AdFormatType,
    val unitId: String,
    val useTestMode: Boolean,
    val placementKey: String
)

object AdsWaterfallPolicy {
    private const val GOOGLE_SAMPLE_PUBLISHER_PREFIX = "ca-app-pub-3940256099942544"

    private val PASSIVE_FORMATS = setOf(
        AdFormatType.BANNER,
        AdFormatType.MEDIUM_RECTANGLE,
        AdFormatType.NATIVE,
        AdFormatType.NATIVE_BANNER,
        AdFormatType.INTERSTITIAL,
        AdFormatType.APP_OPEN
    )

    val COMPACT_PAGE_FORMATS: List<AdFormatType> = listOf(
        AdFormatType.BANNER,
        AdFormatType.MEDIUM_RECTANGLE,
        AdFormatType.NATIVE,
        AdFormatType.NATIVE_BANNER
    )

    fun isGoogleTestUnitId(unitId: String): Boolean =
        unitId.trim().startsWith(GOOGLE_SAMPLE_PUBLISHER_PREFIX)

    /**
     * Exact SDK format compatibility verified against bundled AARs:
     * - play-services-ads:23.6.0
     * - audience-network-sdk:6.22.1
     * - unity-ads:4.22.0
     */
    fun isFormatSupportedByNetwork(network: AdNetworkType, format: AdFormatType): Boolean = when (network) {
        AdNetworkType.ADMOB -> when (format) {
            AdFormatType.BANNER,
            AdFormatType.MEDIUM_RECTANGLE,
            AdFormatType.NATIVE,
            AdFormatType.INTERSTITIAL,
            AdFormatType.REWARDED,
            AdFormatType.APP_OPEN -> true
            AdFormatType.NATIVE_BANNER,
            AdFormatType.REWARDED_INTERSTITIAL -> false // AdMob SDK exposes NativeAdView / Banner and standard RewardedAd
        }
        AdNetworkType.META -> when (format) {
            AdFormatType.BANNER,
            AdFormatType.MEDIUM_RECTANGLE,
            AdFormatType.NATIVE,
            AdFormatType.NATIVE_BANNER,
            AdFormatType.INTERSTITIAL,
            AdFormatType.REWARDED,
            AdFormatType.REWARDED_INTERSTITIAL -> true
            AdFormatType.APP_OPEN -> false // Meta Audience Network has no App Open format
        }
        AdNetworkType.UNITY -> when (format) {
            AdFormatType.BANNER,
            AdFormatType.MEDIUM_RECTANGLE,
            AdFormatType.INTERSTITIAL,
            AdFormatType.REWARDED -> true
            AdFormatType.NATIVE,
            AdFormatType.NATIVE_BANNER,
            AdFormatType.REWARDED_INTERSTITIAL,
            AdFormatType.APP_OPEN -> false // Unity Ads SDK 4.22.0 has no Native, Rewarded Interstitial, or App Open formats
        }
    }

    fun supportedFormatsFor(network: AdNetworkType, compactOnly: Boolean = false): List<AdFormatType> {
        val base = if (compactOnly) COMPACT_PAGE_FORMATS else AdFormatType.entries
        return base.filter { isFormatSupportedByNetwork(network, it) }
    }

    fun supportedNetworksFor(format: AdFormatType): List<AdNetworkType> =
        AdNetworkType.entries.filter { isFormatSupportedByNetwork(it, format) }

    fun defaultUnitIdForNetworkFormat(
        network: AdNetworkType,
        format: AdFormatType,
        settings: AdMobSettingsPayload
    ): String = when (network) {
        AdNetworkType.ADMOB -> when (format) {
            AdFormatType.BANNER, AdFormatType.MEDIUM_RECTANGLE -> settings.bannerUnitId.trim()
            AdFormatType.NATIVE -> settings.admobNativeUnitId.trim()
            AdFormatType.INTERSTITIAL -> settings.interstitialUnitId.trim()
            AdFormatType.REWARDED -> settings.rewardedUnitId.trim()
            AdFormatType.APP_OPEN -> settings.admobAppOpenUnitId.trim()
            AdFormatType.NATIVE_BANNER, AdFormatType.REWARDED_INTERSTITIAL -> ""
        }
        AdNetworkType.UNITY -> when (format) {
            AdFormatType.BANNER, AdFormatType.MEDIUM_RECTANGLE -> settings.unityBannerPlacement.trim()
            AdFormatType.INTERSTITIAL -> settings.unityInterstitialPlacement.trim()
            AdFormatType.REWARDED -> settings.unityRewardedPlacement.trim()
            AdFormatType.NATIVE, AdFormatType.NATIVE_BANNER, AdFormatType.REWARDED_INTERSTITIAL, AdFormatType.APP_OPEN -> ""
        }
        AdNetworkType.META -> when (format) {
            AdFormatType.BANNER -> settings.metaPlacementBanner.trim()
            AdFormatType.MEDIUM_RECTANGLE -> settings.metaPlacementMediumRectangle.trim()
            AdFormatType.NATIVE -> settings.metaPlacementNative.trim()
            AdFormatType.NATIVE_BANNER -> settings.metaPlacementNativeBanner.trim()
            AdFormatType.INTERSTITIAL -> settings.metaPlacementInterstitial.trim()
            AdFormatType.REWARDED -> settings.metaPlacementRewarded.trim()
            AdFormatType.REWARDED_INTERSTITIAL -> settings.metaPlacementRewardedInterstitial.trim()
            AdFormatType.APP_OPEN -> ""
        }
    }

    fun resolvePlacementUnitId(
        placement: AdPlacementConfig,
        network: AdNetworkType,
        format: AdFormatType,
        settings: AdMobSettingsPayload
    ): String {
        val placementUnit = placement.adUnitId.trim()
        // Use placement-specific Ad Unit ID when targeting the placement's selected network
        if (placementUnit.isNotBlank() && placement.networkEnum() == network) {
            return placementUnit
        }
        return defaultUnitIdForNetworkFormat(network, format, settings)
    }

    fun isUnitConfigured(
        network: AdNetworkType,
        format: AdFormatType,
        settings: AdMobSettingsPayload,
        explicitUnitId: String = ""
    ): Boolean {
        if (!isFormatSupportedByNetwork(network, format)) return false
        val unit = explicitUnitId.trim().ifBlank { defaultUnitIdForNetworkFormat(network, format, settings) }
        return when (network) {
            AdNetworkType.ADMOB -> settings.admobTestMode || unit.isNotBlank()
            AdNetworkType.UNITY -> settings.unityGameId.isNotBlank() && unit.isNotBlank()
            AdNetworkType.META -> unit.isNotBlank()
        }
    }

    fun isNetworkServerVerifiedForTasks(
        network: AdNetworkType,
        unityS2sVerified: Boolean = false,
        metaSsvVerified: Boolean = false
    ): Boolean = isNetworkServerVerifiedForReward(
        network = network,
        unityS2sVerified = unityS2sVerified,
        metaSsvVerified = metaSsvVerified,
        isTaskClaim = false
    )

    /**
     * Exact server-side verification capability matching the Cloudflare Worker:
     * - AdMob: Always ECDSA P-256 verified (/api/admob/ssv), including TASKS submission binding.
     * - Unity: Verified when UNITY_S2S_SECRET is configured (/api/unity/ssv), including TASKS.
     * - Meta: Verified for general rewarded claims when META_SSV_TOKEN is configured (/api/meta/ssv),
     *   but NEVER for TASKS because handleMetaSsvCallback does not bind submissionId.
     */
    fun isNetworkServerVerifiedForReward(
        network: AdNetworkType,
        unityS2sVerified: Boolean = false,
        metaSsvVerified: Boolean = false,
        isTaskClaim: Boolean = false
    ): Boolean = when (network) {
        AdNetworkType.ADMOB -> true
        AdNetworkType.UNITY -> unityS2sVerified
        AdNetworkType.META -> !isTaskClaim && metaSsvVerified
    }

    private fun resolveEffectiveFormatForNetwork(
        network: AdNetworkType,
        requestedFormat: AdFormatType,
        placement: AdPlacementConfig
    ): AdFormatType {
        if (network == AdNetworkType.META &&
            requestedFormat == AdFormatType.REWARDED &&
            placement.networkEnum() == AdNetworkType.META &&
            placement.formatEnum() == AdFormatType.REWARDED_INTERSTITIAL
        ) {
            return AdFormatType.REWARDED_INTERSTITIAL
        }
        return requestedFormat
    }

    fun resolveUnitStatusLabel(
        placement: AdPlacementConfig,
        settings: AdMobSettingsPayload,
        isCashRewardPlacement: Boolean = placement.category == "REWARD",
        verifiedOnly: Boolean = placement.key == AdPlacementKeys.TASKS,
        unityS2sVerified: Boolean = false,
        metaSsvVerified: Boolean = false,
        forceTestMode: Boolean = false
    ): String {
        val network = placement.networkEnum()
        val format = placement.formatEnum()
        val isTaskClaim = AdMobSettingsPayload.normalizePlacementKey(placement.key) == AdPlacementKeys.TASKS
        if (!settings.adsEnabled || !placement.enabled) return "Disabled"
        if (!isFormatSupportedByNetwork(network, format)) return "Unsupported"
        if (!settings.isNetworkEnabled(network) || !placement.isNetworkEnabledForPlacement(network)) return "Network OFF"
        if ((format == AdFormatType.REWARDED || format == AdFormatType.REWARDED_INTERSTITIAL) &&
            (verifiedOnly || isTaskClaim) &&
            !isNetworkServerVerifiedForReward(network, unityS2sVerified, metaSsvVerified, isTaskClaim = isTaskClaim)
        ) {
            return "Needs SSV"
        }
        val unit = placement.adUnitId.trim()
        val fallback = defaultUnitIdForNetworkFormat(network, format, settings)
        val effectiveUnit = unit.ifBlank { fallback }
        val networkTestMode = forceTestMode || settings.isNetworkTestMode(network)
        return when {
            network == AdNetworkType.ADMOB && !networkTestMode && isGoogleTestUnitId(effectiveUnit) -> "Test ID in Prod"
            network == AdNetworkType.ADMOB && networkTestMode -> "Test Mode"
            network == AdNetworkType.UNITY && settings.unityGameId.isBlank() -> "Missing ID"
            unit.isNotBlank() -> "Configured"
            fallback.isNotBlank() -> "Default ID"
            else -> "Missing ID"
        }
    }

    fun resolvePlacementWithDiagnostics(
        placementKey: String,
        settings: AdMobSettingsPayload,
        formatOverride: AdFormatType? = null,
        isCashRewardPlacement: Boolean = false,
        verifiedOnly: Boolean = false,
        userRemoveAdsUnlocked: Boolean = false,
        forceTestMode: Boolean = false,
        unityS2sVerified: Boolean = false,
        metaSsvVerified: Boolean = false
    ): AdPlacementResolution {
        val normalizedKey = AdMobSettingsPayload.normalizePlacementKey(placementKey)
        val placement = settings.placementConfigFor(normalizedKey)
        val format = formatOverride ?: placement.formatEnum()

        if (!settings.adsEnabled) {
            return AdPlacementResolution(
                candidates = emptyList(),
                diagnosticCode = AdResolutionDiagnosticCode.PLACEMENT_DISABLED,
                message = "Global Ads toggle is disabled in Admin Panel."
            )
        }
        if (format in PASSIVE_FORMATS && userRemoveAdsUnlocked) {
            return AdPlacementResolution(
                candidates = emptyList(),
                diagnosticCode = AdResolutionDiagnosticCode.PLACEMENT_DISABLED,
                message = "Passive ads are hidden because Remove Ads is unlocked."
            )
        }
        if (!placement.enabled) {
            return AdPlacementResolution(
                candidates = emptyList(),
                diagnosticCode = AdResolutionDiagnosticCode.PLACEMENT_DISABLED,
                message = "${placement.displayName} placement is disabled in Admin Panel."
            )
        }

        val formatGloballyEnabled = when (format) {
            AdFormatType.REWARDED, AdFormatType.REWARDED_INTERSTITIAL -> settings.rewardedEnabled
            AdFormatType.INTERSTITIAL -> settings.interstitialEnabled &&
                (normalizedKey != AdPlacementKeys.LUDO || settings.ludoInterstitialEnabled)
            AdFormatType.BANNER,
            AdFormatType.MEDIUM_RECTANGLE,
            AdFormatType.NATIVE,
            AdFormatType.NATIVE_BANNER -> settings.bannerEnabled
            AdFormatType.APP_OPEN -> settings.appOpenEnabled
        }
        val explicitlyConfigured = settings.placementConfigs.containsKey(normalizedKey)
        if (!explicitlyConfigured && !formatGloballyEnabled) {
            return AdPlacementResolution(
                candidates = emptyList(),
                diagnosticCode = AdResolutionDiagnosticCode.PLACEMENT_DISABLED,
                message = "${format.name} format is disabled in Admin Panel."
            )
        }
        if (!explicitlyConfigured && placementKey.isNotBlank() && !settings.isScreenPlacementEnabled(placementKey)) {
            return AdPlacementResolution(
                candidates = emptyList(),
                diagnosticCode = AdResolutionDiagnosticCode.PLACEMENT_DISABLED,
                message = "Screen placement '$normalizedKey' is disabled in Admin Panel."
            )
        }

        val preferredNetwork = placement.networkEnum()
        // Never silently override Admin's selected network when automatic fallback is OFF.
        val orderedNetworks = if (settings.fallbackEnabled) {
            listOf(preferredNetwork) + settings.resolvedPriorityOrder().filterNot { it == preferredNetwork }
        } else {
            listOf(preferredNetwork)
        }

        val isTaskClaim = normalizedKey == AdPlacementKeys.TASKS
        val candidates = mutableListOf<ResolvedAdCandidate>()
        val reasons = linkedMapOf<AdNetworkType, AdResolutionDiagnosticCode>()

        orderedNetworks.forEach { network ->
            if (!settings.isNetworkEnabled(network) || !placement.isNetworkEnabledForPlacement(network)) {
                reasons[network] = AdResolutionDiagnosticCode.NETWORK_DISABLED
                return@forEach
            }
            val effectiveFormat = resolveEffectiveFormatForNetwork(
                network = network,
                requestedFormat = format,
                placement = placement
            )
            if (!isFormatSupportedByNetwork(network, effectiveFormat)) {
                reasons[network] = AdResolutionDiagnosticCode.INVALID_CONFIGURATION
                return@forEach
            }
            if ((effectiveFormat == AdFormatType.REWARDED || effectiveFormat == AdFormatType.REWARDED_INTERSTITIAL) &&
                (verifiedOnly || isTaskClaim) &&
                !isNetworkServerVerifiedForReward(network, unityS2sVerified, metaSsvVerified, isTaskClaim = isTaskClaim)
            ) {
                reasons[network] = AdResolutionDiagnosticCode.SERVER_VERIFICATION_REQUIRED
                return@forEach
            }
            val effectiveTestMode = forceTestMode || settings.isNetworkTestMode(network)
            val unitId = resolvePlacementUnitId(placement, network, effectiveFormat, settings)
            // When debug forces test mode on AdMob, allow candidate even if Admin left production unit blank
            if (network == AdNetworkType.ADMOB && !effectiveTestMode && isGoogleTestUnitId(unitId)) {
                reasons[network] = AdResolutionDiagnosticCode.INVALID_CONFIGURATION
                return@forEach
            }
            if (network == AdNetworkType.UNITY && settings.unityGameId.isBlank()) {
                reasons[network] = AdResolutionDiagnosticCode.MISSING_AD_UNIT_ID
                return@forEach
            }
            val configured = if (forceTestMode && network == AdNetworkType.ADMOB) {
                true
            } else {
                isUnitConfigured(network, effectiveFormat, settings, unitId)
            }
            if (!configured) {
                reasons[network] = AdResolutionDiagnosticCode.MISSING_AD_UNIT_ID
                return@forEach
            }
            candidates += ResolvedAdCandidate(
                network = network,
                format = effectiveFormat,
                unitId = unitId,
                useTestMode = effectiveTestMode,
                placementKey = normalizedKey
            )
        }

        if (candidates.isNotEmpty()) {
            return AdPlacementResolution(
                candidates = candidates,
                diagnosticCode = null,
                message = "",
                networkReasons = reasons
            )
        }

        val distinctReasons = reasons.values.toSet()
        val finalCode = when {
            distinctReasons.size == 1 -> distinctReasons.first()
            !settings.fallbackEnabled && reasons[preferredNetwork] != null -> reasons.getValue(preferredNetwork)
            AdResolutionDiagnosticCode.SERVER_VERIFICATION_REQUIRED in distinctReasons &&
                reasons.keys.all { it != AdNetworkType.ADMOB || reasons[it] == AdResolutionDiagnosticCode.NETWORK_DISABLED } ->
                AdResolutionDiagnosticCode.SERVER_VERIFICATION_REQUIRED
            else -> AdResolutionDiagnosticCode.NO_ELIGIBLE_NETWORK
        }
        val finalMsg = buildDiagnosticMessage(
            code = finalCode,
            placement = placement,
            preferredNetwork = preferredNetwork,
            fallbackEnabled = settings.fallbackEnabled,
            reasons = reasons
        )
        return AdPlacementResolution(
            candidates = emptyList(),
            diagnosticCode = finalCode,
            message = finalMsg,
            networkReasons = reasons
        )
    }

    private fun buildDiagnosticMessage(
        code: AdResolutionDiagnosticCode,
        placement: AdPlacementConfig,
        preferredNetwork: AdNetworkType,
        fallbackEnabled: Boolean,
        reasons: Map<AdNetworkType, AdResolutionDiagnosticCode>
    ): String {
        val target = if (fallbackEnabled) "enabled networks" else preferredNetwork.label
        return when (code) {
            AdResolutionDiagnosticCode.NETWORK_DISABLED ->
                "${preferredNetwork.label} is disabled in Admin Panel."
            AdResolutionDiagnosticCode.PLACEMENT_DISABLED ->
                "${placement.displayName} is disabled in Admin Panel."
            AdResolutionDiagnosticCode.MISSING_AD_UNIT_ID ->
                "Missing Ad Unit / Placement ID for ${placement.displayName} ($target)."
            AdResolutionDiagnosticCode.INVALID_CONFIGURATION ->
                "Invalid format or test Ad Unit ID configuration for ${placement.displayName} ($target)."
            AdResolutionDiagnosticCode.SERVER_VERIFICATION_REQUIRED ->
                if (placement.key == AdPlacementKeys.TASKS) {
                    "Task claims require server-verified AdMob SSV (or Unity S2S when configured). Meta SSV does not bind task submission IDs."
                } else {
                    "This rewarded claim requires server-side verification (AdMob SSV is active; Unity S2S / Meta SSV require backend secrets)."
                }
            AdResolutionDiagnosticCode.NO_ELIGIBLE_NETWORK -> {
                val breakdown = reasons.entries.joinToString(", ") { "${it.key.label}: ${it.value.name}" }
                if (breakdown.isNotBlank()) "No eligible network ($breakdown)."
                else "No eligible network configured for ${placement.displayName}."
            }
        }
    }

    fun resolvePlacementCandidates(
        placementKey: String,
        settings: AdMobSettingsPayload,
        formatOverride: AdFormatType? = null,
        isCashRewardPlacement: Boolean = false,
        userRemoveAdsUnlocked: Boolean = false,
        forceTestMode: Boolean = false
    ): List<ResolvedAdCandidate> = resolvePlacementWithDiagnostics(
        placementKey = placementKey,
        settings = settings,
        formatOverride = formatOverride,
        isCashRewardPlacement = isCashRewardPlacement,
        verifiedOnly = false,
        userRemoveAdsUnlocked = userRemoveAdsUnlocked,
        forceTestMode = forceTestMode
    ).candidates

    fun eligibleNetworksFor(
        format: AdFormatType,
        screenKey: String,
        settings: AdMobSettingsPayload,
        isCashRewardPlacement: Boolean = false,
        userRemoveAdsUnlocked: Boolean = false,
        forceTestMode: Boolean = false
    ): List<AdNetworkType> {
        if (!settings.adsEnabled) return emptyList()
        if (format in PASSIVE_FORMATS && userRemoveAdsUnlocked) return emptyList()

        val normalizedKey = AdMobSettingsPayload.normalizePlacementKey(screenKey)
        val hasExplicitPlacement = settings.placementConfigs.containsKey(normalizedKey)
        if (hasExplicitPlacement) {
            return resolvePlacementCandidates(
                placementKey = normalizedKey,
                settings = settings,
                formatOverride = format,
                isCashRewardPlacement = isCashRewardPlacement,
                userRemoveAdsUnlocked = userRemoveAdsUnlocked,
                forceTestMode = forceTestMode
            ).map { it.network }
        }

        val formatEnabled = when (format) {
            AdFormatType.REWARDED, AdFormatType.REWARDED_INTERSTITIAL -> settings.rewardedEnabled
            AdFormatType.INTERSTITIAL -> settings.interstitialEnabled &&
                (screenKey.lowercase(Locale.US) != "ludo" || settings.ludoInterstitialEnabled)
            AdFormatType.BANNER,
            AdFormatType.MEDIUM_RECTANGLE,
            AdFormatType.NATIVE,
            AdFormatType.NATIVE_BANNER -> settings.bannerEnabled
            AdFormatType.APP_OPEN -> settings.appOpenEnabled
        }
        if (!formatEnabled) return emptyList()

        if (screenKey.isNotBlank() && !settings.isScreenPlacementEnabled(screenKey)) {
            return emptyList()
        }

        val ordered = settings.resolvedPriorityOrder()
        val eligible = ordered.filter { network ->
            if (!settings.isNetworkEnabled(network)) return@filter false
            isUnitConfigured(network, format, settings)
        }
        return if (settings.fallbackEnabled) eligible else eligible.take(1)
    }

    fun computeBackoffDelayMs(attemptIndex: Int, baseDelaySeconds: Long): Long {
        val safeBase = baseDelaySeconds.coerceIn(1L, 30L)
        val factor = 2.0.pow(attemptIndex.coerceIn(0, 4).toDouble()).toLong()
        return min(safeBase * factor * 1000L, 30_000L)
    }
}

/**
 * Canonical client mirror of Worker `isEligibleWithdrawalEarningTx`.
 * Excludes Referral BCP (REFERRAL*) and Fixed BCP (FIXED_*) earning sources
 * — does NOT affect fixed withdrawal amount boxes.
 */
object WithdrawalEligibilitySourcePolicy {
    val ELIGIBLE_EARNING_SOURCES: Set<String> = setOf(
        "SCRATCH_CARD",
        "SPIN_WHEEL",
        "DAILY_CHECKIN",
        "TASK_REWARD",
        "QUIZ_REWARD",
        "ADMOB_REWARD",
        "UNITY_AD_REWARD",
        "META_AD_REWARD",
        "MINI_GAME_REWARD",
        "WINNER_AD_BONUS",
        "LUDO_MATCH",
        "CHAMPION_BONUS",
        "GAME_POINTS_BONUS",
        "CAMPAIGN",
        "ADMIN_ADJUSTMENT"
    )

    fun isExcludedSource(sourceRaw: String): Boolean {
        val src = sourceRaw.trim().uppercase(Locale.US)
        if (src.isEmpty()) return false
        if (src.startsWith("REFERRAL")) return true
        return src.startsWith("FIXED_") ||
            src == "FIXED" ||
            src == "FIXED_BCP" ||
            src == "FIXED_REWARD" ||
            src == "FIXED_BONUS"
    }

    fun isEligibleEarningTx(
        type: String,
        source: String,
        status: String,
        withdrawableEligible: Boolean,
        currencyBucket: String = "BCP",
        ssvVerified: Boolean = false,
        verificationMode: String = ""
    ): Boolean {
        if (!type.equals("CREDIT", ignoreCase = true)) return false
        if (!status.equals("COMPLETED", ignoreCase = true)) return false
        if (!currencyBucket.equals("BCP", ignoreCase = true)) return false
        val src = source.trim().uppercase(Locale.US)
        if (src.isEmpty()) return false
        if (isExcludedSource(src)) return false
        if (src !in ELIGIBLE_EARNING_SOURCES) return false
        if (verificationMode.equals("CLIENT_CALLBACK", ignoreCase = true) && !ssvVerified) return false
        return true
    }
}


