package com.example.domain

import com.example.data.model.AccountStatus
import com.example.data.model.AdAnalyticsEvent
import com.example.data.model.AdAnalyticsEventType
import com.example.data.model.AdClaimRecord
import com.example.data.model.AdRevenueReportEntry
import com.example.data.model.BcpWallet
import com.example.data.model.SubmissionStatus
import com.example.data.model.SupportRequest
import com.example.data.model.SupportStatus
import com.example.data.model.TaskSubmission
import com.example.data.model.TransactionSource
import com.example.data.model.UserProfile
import com.example.data.model.WalletTransaction
import com.example.data.model.WithdrawalRequest
import com.example.data.model.WithdrawalStatus
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class AdminDateFilter(val label: String, val subtitle: String) {
    ONE_DAY("Today", "Today"),
    YESTERDAY("Yesterday", "Previous day"),
    SEVEN_DAYS("Last 7 Days", "Last 7 days"),
    CURRENT_MONTH("Current Month", "This calendar month"),
    ONE_MONTH("Last 30 Days", "Last 30 days"),
    LAST_MONTH("Last Month", "Previous calendar month"),
    CUSTOM("Custom", "Custom date range"),
    LIFETIME("Lifetime", "All time")
}

data class DateRangeMillis(
    val startInclusive: Long?,
    val endInclusive: Long?
) {
    fun contains(timestampMillis: Long?): Boolean {
        if (startInclusive == null && endInclusive == null) return true
        if (timestampMillis == null) return false
        val afterStart = startInclusive == null || timestampMillis >= startInclusive
        val beforeEnd = endInclusive == null || timestampMillis <= endInclusive
        return afterStart && beforeEnd
    }
}

data class AdminOverviewStats(
    val totalUsers: Int = 0,
    val activeUsers: Int = 0,
    val totalBcpAvailable: Long = 0L,
    val totalBcpWithdrawn: Long = 0L,
    val totalWithdrawals: Int = 0,
    val paidWithdrawals: Int = 0,
    val pendingWithdrawals: Int = 0,
    val pendingSupportTickets: Int = 0,
    val pendingTasks: Int = 0,
    val totalRewardAdsWatched: Int = 0,
    val totalRewardAdsBcp: Long = 0L
)

object AdminStatsCalculator {
    private val REWARDED_AD_FEATURE_KEYS = setOf(
        "daily_checkin",
        "scratch_card",
        "spin_wheel",
        "watch_ad",
        "winner_ad_bonus",
        "mini_game",
        "quiz"
    )

    private val AD_REWARD_SOURCES = setOf(
        TransactionSource.ADMOB_REWARD.name,
        TransactionSource.UNITY_AD_REWARD.name,
        TransactionSource.META_AD_REWARD.name,
        TransactionSource.WINNER_AD_BONUS.name
    )

    private val OPEN_WITHDRAWAL_STATUSES = setOf(
        WithdrawalStatus.REQUESTED.name,
        WithdrawalStatus.PENDING.name,
        WithdrawalStatus.UNDER_REVIEW.name,
        WithdrawalStatus.APPROVED.name
    )

    private val OPEN_SUPPORT_STATUSES = setOf(
        SupportStatus.PENDING.name,
        SupportStatus.OPEN.name,
        SupportStatus.IN_PROGRESS.name
    )

    fun dateRangeFor(
        filter: AdminDateFilter,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
        customRange: DateRangeMillis? = null
    ): DateRangeMillis {
        fun startOfDay(cal: Calendar): Calendar = cal.apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        fun endOfDay(cal: Calendar): Calendar = cal.apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }

        return when (filter) {
            AdminDateFilter.ONE_DAY -> {
                val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
                startOfDay(cal)
                DateRangeMillis(startInclusive = cal.timeInMillis, endInclusive = nowMillis)
            }

            AdminDateFilter.YESTERDAY -> {
                val startCal = Calendar.getInstance(timeZone).apply {
                    timeInMillis = nowMillis
                    add(Calendar.DAY_OF_YEAR, -1)
                }
                startOfDay(startCal)
                val endCal = Calendar.getInstance(timeZone).apply {
                    timeInMillis = startCal.timeInMillis
                }
                endOfDay(endCal)
                DateRangeMillis(startInclusive = startCal.timeInMillis, endInclusive = endCal.timeInMillis)
            }

            AdminDateFilter.SEVEN_DAYS -> {
                val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
                startOfDay(cal)
                cal.add(Calendar.DAY_OF_YEAR, -6)
                DateRangeMillis(startInclusive = cal.timeInMillis, endInclusive = nowMillis)
            }

            AdminDateFilter.CURRENT_MONTH -> {
                val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
                cal.set(Calendar.DAY_OF_MONTH, 1)
                startOfDay(cal)
                DateRangeMillis(startInclusive = cal.timeInMillis, endInclusive = nowMillis)
            }

            AdminDateFilter.ONE_MONTH -> {
                val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
                startOfDay(cal)
                cal.add(Calendar.DAY_OF_YEAR, -29)
                DateRangeMillis(startInclusive = cal.timeInMillis, endInclusive = nowMillis)
            }

            AdminDateFilter.LAST_MONTH -> {
                val startCal = Calendar.getInstance(timeZone).apply {
                    timeInMillis = nowMillis
                    set(Calendar.DAY_OF_MONTH, 1)
                    add(Calendar.MONTH, -1)
                }
                startOfDay(startCal)
                val endCal = Calendar.getInstance(timeZone).apply {
                    timeInMillis = startCal.timeInMillis
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                }
                endOfDay(endCal)
                DateRangeMillis(startInclusive = startCal.timeInMillis, endInclusive = endCal.timeInMillis)
            }

            AdminDateFilter.CUSTOM -> {
                if (customRange?.startInclusive != null && customRange.endInclusive != null) {
                    val rawStart = minOf(customRange.startInclusive, customRange.endInclusive)
                    val rawEnd = maxOf(customRange.startInclusive, customRange.endInclusive)
                    val startCal = Calendar.getInstance(timeZone).apply { timeInMillis = rawStart }
                    startOfDay(startCal)
                    val endCal = Calendar.getInstance(timeZone).apply { timeInMillis = rawEnd }
                    endOfDay(endCal)
                    DateRangeMillis(startInclusive = startCal.timeInMillis, endInclusive = endCal.timeInMillis)
                } else {
                    customRange ?: DateRangeMillis(startInclusive = null, endInclusive = null)
                }
            }

            AdminDateFilter.LIFETIME -> DateRangeMillis(startInclusive = null, endInclusive = null)
        }
    }

    fun compute(
        filter: AdminDateFilter,
        users: List<UserProfile>,
        wallets: Map<String, BcpWallet>,
        withdrawals: List<WithdrawalRequest>,
        transactions: List<WalletTransaction>,
        adClaims: List<AdClaimRecord> = emptyList(),
        supportRequests: List<SupportRequest> = emptyList(),
        submissions: List<TaskSubmission> = emptyList(),
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
        customRange: DateRangeMillis? = null
    ): AdminOverviewStats {
        val range = dateRangeFor(filter, nowMillis, timeZone, customRange)

        val filteredUsers = if (filter == AdminDateFilter.LIFETIME) {
            users
        } else {
            users.filter { range.contains(it.createdAt?.toDate()?.time) }
        }

        val totalBcpAvailable = wallets.values.sumOf { it.totalBalance.coerceAtLeast(0L) }

        val filteredWithdrawals = if (filter == AdminDateFilter.LIFETIME) {
            withdrawals
        } else {
            withdrawals.filter { range.contains(it.createdAt?.toDate()?.time) }
        }

        val paidWithdrawalsInRange = withdrawals.filter { req ->
            if (req.status != WithdrawalStatus.PAID.name) return@filter false
            if (filter == AdminDateFilter.LIFETIME) return@filter true
            val ts = (req.paidAt ?: req.updatedAt ?: req.createdAt)?.toDate()?.time
            range.contains(ts)
        }

        val filteredSupport = if (filter == AdminDateFilter.LIFETIME) {
            supportRequests
        } else {
            supportRequests.filter { range.contains(it.createdAt?.toDate()?.time) }
        }

        val filteredSubmissions = if (filter == AdminDateFilter.LIFETIME) {
            submissions
        } else {
            submissions.filter { range.contains(it.createdAt?.toDate()?.time) }
        }

        // Exact deduplicated count of every verified Rewarded Ad across ALL placements
        // (Daily Check-In, Scratch Card, Spin Wheel, Watch Ad, Mini/HTML Games, Quiz, Winner Bonus).
        // Banner and Interstitial ads never write to ad_claims and are strictly excluded.
        val uniqueAdClaimsInRange = adClaims
            .filter { claim ->
                val feature = claim.featureKey.trim().lowercase()
                if (feature !in REWARDED_AD_FEATURE_KEYS) return@filter false
                if (filter == AdminDateFilter.LIFETIME) return@filter true
                range.contains(claim.createdAt?.toDate()?.time)
            }
            .distinctBy { claim ->
                val uid = claim.userId.trim()
                val key = claim.claimId.ifBlank { claim.id }.trim()
                if (key.isNotBlank()) "$uid::$key" else "${claim.id}::${claim.createdAt?.seconds ?: 0L}"
            }

        val legacyAdTransactions = if (adClaims.isEmpty()) {
            transactions.filter { tx ->
                if (tx.source !in AD_REWARD_SOURCES) return@filter false
                if (tx.type.contains("DEBIT") || tx.type.contains("REVERSAL")) return@filter false
                if (filter == AdminDateFilter.LIFETIME) return@filter true
                range.contains(tx.createdAt?.toDate()?.time)
            }.distinctBy { tx ->
                tx.idempotencyKey.ifBlank { tx.id }
            }
        } else emptyList()

        val rewardedAdsWatched = if (adClaims.isNotEmpty()) {
            uniqueAdClaimsInRange.size
        } else {
            legacyAdTransactions.size
        }

        val rewardedAdsBcp = if (adClaims.isNotEmpty()) {
            uniqueAdClaimsInRange.sumOf { it.rewardBcp.coerceAtLeast(0L) }
        } else {
            legacyAdTransactions.sumOf { it.amount.coerceAtLeast(0L) }
        }

        return AdminOverviewStats(
            totalUsers = filteredUsers.size,
            activeUsers = filteredUsers.count { it.accountStatus == AccountStatus.ACTIVE.name },
            totalBcpAvailable = totalBcpAvailable,
            totalBcpWithdrawn = paidWithdrawalsInRange.sumOf { it.amountBcp.coerceAtLeast(0L) },
            totalWithdrawals = filteredWithdrawals.size,
            paidWithdrawals = paidWithdrawalsInRange.size,
            pendingWithdrawals = filteredWithdrawals.count { it.status in OPEN_WITHDRAWAL_STATUSES },
            pendingSupportTickets = filteredSupport.count { it.status in OPEN_SUPPORT_STATUSES },
            pendingTasks = filteredSubmissions.count { it.status == SubmissionStatus.PENDING.name },
            totalRewardAdsWatched = rewardedAdsWatched,
            totalRewardAdsBcp = rewardedAdsBcp
        )
    }
}

data class AdAnalyticsGroupRow(
    val key: String,
    val requests: Int = 0,
    val loads: Int = 0,
    val impressions: Int = 0,
    val completions: Int = 0,
    val failures: Int = 0
) {
    val fillRatePercent: Double
        get() = if (requests <= 0) 0.0 else (loads.toDouble() / requests.toDouble()) * 100.0
    val showRatePercent: Double
        get() = if (loads <= 0) 0.0 else (impressions.toDouble() / loads.toDouble()) * 100.0
    val completionRatePercent: Double
        get() = if (impressions <= 0) 0.0 else (completions.toDouble() / impressions.toDouble()) * 100.0
    val failureRatePercent: Double
        get() = if (requests <= 0) 0.0 else (failures.toDouble() / requests.toDouble()) * 100.0
}

data class AdAnalyticsSummary(
    val totalRequests: Int = 0,
    val totalLoads: Int = 0,
    val totalImpressions: Int = 0,
    val totalCompletions: Int = 0,
    val totalFailures: Int = 0,
    val fillRatePercent: Double = 0.0,
    val showRatePercent: Double = 0.0,
    val completionRatePercent: Double = 0.0,
    val failureRatePercent: Double = 0.0,
    val byNetwork: List<AdAnalyticsGroupRow> = emptyList(),
    val byFormat: List<AdAnalyticsGroupRow> = emptyList(),
    val byPlacement: List<AdAnalyticsGroupRow> = emptyList(),
    val byCountry: List<AdAnalyticsGroupRow> = emptyList()
)

data class AdReportedRevenueSummary(
    val totalReportedImpressions: Long = 0L,
    val totalReportedRevenueUsd: Double = 0.0,
    val weightedAverageEcpmUsd: Double = 0.0,
    val entryCount: Int = 0
)

object AdAnalyticsCalculator {
    fun compute(
        filter: AdminDateFilter,
        events: List<AdAnalyticsEvent>,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
        customRange: DateRangeMillis? = null
    ): AdAnalyticsSummary {
        val range = AdminStatsCalculator.dateRangeFor(filter, nowMillis, timeZone, customRange)
        val filtered = if (filter == AdminDateFilter.LIFETIME) {
            events
        } else {
            events.filter { range.contains(it.createdAt?.toDate()?.time) }
        }

        val req = filtered.count { it.eventType == AdAnalyticsEventType.REQUEST.name }
        val load = filtered.count { it.eventType == AdAnalyticsEventType.LOAD.name }
        val imp = filtered.count { it.eventType == AdAnalyticsEventType.IMPRESSION.name }
        val comp = filtered.count { it.eventType == AdAnalyticsEventType.COMPLETE.name }
        val fail = filtered.count { it.eventType == AdAnalyticsEventType.FAILURE.name }

        fun groupByKey(selector: (AdAnalyticsEvent) -> String): List<AdAnalyticsGroupRow> {
            return filtered
                .groupBy { selector(it).ifBlank { "UNKNOWN" } }
                .map { (k, list) ->
                    AdAnalyticsGroupRow(
                        key = k,
                        requests = list.count { it.eventType == AdAnalyticsEventType.REQUEST.name },
                        loads = list.count { it.eventType == AdAnalyticsEventType.LOAD.name },
                        impressions = list.count { it.eventType == AdAnalyticsEventType.IMPRESSION.name },
                        completions = list.count { it.eventType == AdAnalyticsEventType.COMPLETE.name },
                        failures = list.count { it.eventType == AdAnalyticsEventType.FAILURE.name }
                    )
                }
                .sortedByDescending { it.requests + it.impressions }
        }

        return AdAnalyticsSummary(
            totalRequests = req,
            totalLoads = load,
            totalImpressions = imp,
            totalCompletions = comp,
            totalFailures = fail,
            fillRatePercent = if (req <= 0) 0.0 else (load.toDouble() / req.toDouble()) * 100.0,
            showRatePercent = if (load <= 0) 0.0 else (imp.toDouble() / load.toDouble()) * 100.0,
            completionRatePercent = if (imp <= 0) 0.0 else (comp.toDouble() / imp.toDouble()) * 100.0,
            failureRatePercent = if (req <= 0) 0.0 else (fail.toDouble() / req.toDouble()) * 100.0,
            byNetwork = groupByKey { it.network.uppercase(Locale.US) },
            byFormat = groupByKey { it.format.uppercase(Locale.US) },
            byPlacement = groupByKey { it.placement.lowercase(Locale.US) },
            byCountry = groupByKey { it.countryCode.ifBlank { "UNKNOWN" }.uppercase(Locale.US) }
        )
    }

    fun summarizeReportedRevenue(entries: List<AdRevenueReportEntry>): AdReportedRevenueSummary {
        if (entries.isEmpty()) return AdReportedRevenueSummary()
        val totalImp = entries.sumOf { it.reportedImpressions.coerceAtLeast(0L) }
        val totalRev = entries.sumOf { it.reportedRevenueUsd.coerceAtLeast(0.0) }
        val avgEcpm = if (totalImp > 0L) {
            (totalRev / totalImp.toDouble()) * 1000.0
        } else {
            entries.map { it.reportedEcpmUsd }.filter { it >= 0.0 }.average().takeIf { !it.isNaN() } ?: 0.0
        }
        return AdReportedRevenueSummary(
            totalReportedImpressions = totalImp,
            totalReportedRevenueUsd = totalRev,
            weightedAverageEcpmUsd = avgEcpm,
            entryCount = entries.size
        )
    }
}
