package com.example.domain

import com.example.data.model.AccountStatus
import com.example.data.model.BcpWallet
import com.example.data.model.TransactionSource
import com.example.data.model.UserProfile
import com.example.data.model.WalletTransaction
import com.example.data.model.WithdrawalRequest
import com.example.data.model.WithdrawalStatus
import java.util.Calendar
import java.util.TimeZone

enum class AdminDateFilter(val label: String, val subtitle: String) {
    ONE_DAY("1 Day", "Today"),
    SEVEN_DAYS("7 Days", "Last 7 days"),
    CURRENT_MONTH("Current Month", "This calendar month"),
    ONE_MONTH("1 Month", "Last 30 days"),
    LAST_MONTH("Last Month", "Previous calendar month"),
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
    val totalRewardAdsWatched: Int = 0,
    val totalRewardAdsBcp: Long = 0L
)

object AdminStatsCalculator {
    private val AD_REWARD_SOURCES = setOf(
        TransactionSource.ADMOB_REWARD.name,
        TransactionSource.UNITY_AD_REWARD.name,
        TransactionSource.WINNER_AD_BONUS.name
    )

    private val OPEN_WITHDRAWAL_STATUSES = setOf(
        WithdrawalStatus.REQUESTED.name,
        WithdrawalStatus.PENDING.name,
        WithdrawalStatus.UNDER_REVIEW.name,
        WithdrawalStatus.APPROVED.name
    )

    fun dateRangeFor(
        filter: AdminDateFilter,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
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

            AdminDateFilter.LIFETIME -> DateRangeMillis(startInclusive = null, endInclusive = null)
        }
    }

    fun compute(
        filter: AdminDateFilter,
        users: List<UserProfile>,
        wallets: Map<String, BcpWallet>,
        withdrawals: List<WithdrawalRequest>,
        transactions: List<WalletTransaction>,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): AdminOverviewStats {
        val range = dateRangeFor(filter, nowMillis, timeZone)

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

        val adTransactions = transactions.filter { tx ->
            if (tx.source !in AD_REWARD_SOURCES) return@filter false
            if (tx.type.contains("DEBIT") || tx.type.contains("REVERSAL")) return@filter false
            if (filter == AdminDateFilter.LIFETIME) return@filter true
            range.contains(tx.createdAt?.toDate()?.time)
        }

        return AdminOverviewStats(
            totalUsers = filteredUsers.size,
            activeUsers = filteredUsers.count { it.accountStatus == AccountStatus.ACTIVE.name },
            totalBcpAvailable = totalBcpAvailable,
            totalBcpWithdrawn = paidWithdrawalsInRange.sumOf { it.amountBcp.coerceAtLeast(0L) },
            totalWithdrawals = filteredWithdrawals.size,
            paidWithdrawals = paidWithdrawalsInRange.size,
            pendingWithdrawals = filteredWithdrawals.count { it.status in OPEN_WITHDRAWAL_STATUSES },
            totalRewardAdsWatched = adTransactions.size,
            totalRewardAdsBcp = adTransactions.sumOf { it.amount.coerceAtLeast(0L) }
        )
    }
}
