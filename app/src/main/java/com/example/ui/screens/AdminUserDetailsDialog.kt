package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.AccountStatus
import com.example.data.model.BcpWallet
import com.example.data.model.ReferralRecord
import com.example.data.model.SubmissionStatus
import com.example.data.model.SupportRequest
import com.example.data.model.TaskSubmission
import com.example.data.model.TransactionSource
import com.example.data.model.UserProfile
import com.example.data.model.WalletTransaction
import com.example.data.model.WithdrawalRequest
import com.example.data.model.WithdrawalStatus
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatBcp
import com.example.ui.components.formatStatusLabel
import com.example.ui.components.formatTimestamp
import com.example.ui.components.formatTransactionSource
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent

private enum class UserActivityFilter(val label: String) {
    ALL("All"),
    TASKS("Tasks"),
    ADS("Ad Rewards"),
    WITHDRAWALS("Withdrawals"),
    REFERRALS("Referrals"),
    LUDO("Ludo"),
    QUIZ("Quiz"),
    SPIN("Spin"),
    SCRATCH("Scratch"),
    SUPPORT("Support")
}

@Composable
fun AdminUserDetailsDialog(
    target: UserProfile,
    wallet: BcpWallet,
    userTransactions: List<WalletTransaction>,
    userSubmissions: List<TaskSubmission>,
    userWithdrawals: List<WithdrawalRequest>,
    userReferrals: List<ReferralRecord>,
    userSupportRequests: List<SupportRequest>,
    onCopyFeedback: (String) -> Unit,
    onEditName: () -> Unit,
    onAdjustWallet: () -> Unit,
    onToggleStatus: (AccountStatus) -> Unit,
    onToggleRemoveAds: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var selectedFilter by remember(target.userId) { mutableStateOf(UserActivityFilter.ALL) }

    val uniqueTransactions = remember(userTransactions) {
        userTransactions.distinctBy { tx ->
            tx.id.ifBlank { "${tx.idempotencyKey}_${tx.createdAt?.seconds ?: 0L}" }
        }
    }

    val filteredTransactions = remember(uniqueTransactions, selectedFilter) {
        when (selectedFilter) {
            UserActivityFilter.ALL -> uniqueTransactions
            UserActivityFilter.TASKS -> uniqueTransactions.filter { it.source == TransactionSource.TASK_REWARD.name }
            UserActivityFilter.ADS -> uniqueTransactions.filter {
                it.source in setOf(
                    TransactionSource.ADMOB_REWARD.name,
                    TransactionSource.UNITY_AD_REWARD.name,
                    TransactionSource.META_AD_REWARD.name,
                    TransactionSource.WINNER_AD_BONUS.name
                )
            }
            UserActivityFilter.WITHDRAWALS -> uniqueTransactions.filter { it.source == TransactionSource.WITHDRAWAL.name }
            UserActivityFilter.REFERRALS -> uniqueTransactions.filter { it.source == TransactionSource.REFERRAL_BONUS.name }
            UserActivityFilter.LUDO -> uniqueTransactions.filter { it.source == TransactionSource.LUDO_MATCH.name }
            UserActivityFilter.QUIZ -> uniqueTransactions.filter { it.source == TransactionSource.QUIZ_REWARD.name }
            UserActivityFilter.SPIN -> uniqueTransactions.filter { it.source == TransactionSource.SPIN_WHEEL.name }
            UserActivityFilter.SCRATCH -> uniqueTransactions.filter { it.source == TransactionSource.SCRATCH_CARD.name }
            UserActivityFilter.SUPPORT -> emptyList()
        }
    }

    val paidWithdrawalsBcp = userWithdrawals
        .filter { it.status == WithdrawalStatus.PAID.name }
        .sumOf { it.amountBcp }
    val pendingWithdrawalsBcp = userWithdrawals
        .filter {
            it.status in setOf(
                WithdrawalStatus.REQUESTED.name,
                WithdrawalStatus.PENDING.name,
                WithdrawalStatus.UNDER_REVIEW.name,
                WithdrawalStatus.APPROVED.name
            )
        }
        .sumOf { it.amountBcp }
    val rejectedWithdrawalsCount = userWithdrawals.count {
        it.status in setOf(WithdrawalStatus.REJECTED.name, WithdrawalStatus.FAILED.name, WithdrawalStatus.CANCELLED.name)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(10.dp)
                .widthIn(max = 660.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Arena3dIconBadge(icon = Icons.Filled.Person, accent = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = target.displayName.ifBlank { "Unnamed Student" },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = target.email.ifBlank { target.userId },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("admin_user_details_close")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Close user details")
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Identity & Status Card
                    item {
                        Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(
                                    text = target.accountStatus,
                                    containerColor = if (target.accountStatus == AccountStatus.ACTIVE.name) {
                                        EmeraldPrimary.copy(alpha = 0.14f)
                                    } else {
                                        CoralDanger.copy(alpha = 0.14f)
                                    },
                                    contentColor = if (target.accountStatus == AccountStatus.ACTIVE.name) {
                                        EmeraldPrimary
                                    } else {
                                        CoralDanger
                                    }
                                )
                                StatusPill(
                                    text = if (target.removeAdsUnlocked) "AD-FREE ACTIVE" else "STANDARD ADS",
                                    containerColor = if (target.removeAdsUnlocked) GoldAccent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (target.removeAdsUnlocked) GoldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            CopyableMetaRow(
                                label = "Firebase UID",
                                value = target.userId,
                                onCopy = {
                                    clipboard.setText(AnnotatedString(target.userId))
                                    onCopyFeedback("UID copied")
                                }
                            )
                            if (target.referralCode.isNotBlank()) {
                                CopyableMetaRow(
                                    label = "Referral Code",
                                    value = target.referralCode,
                                    onCopy = {
                                        clipboard.setText(AnnotatedString(target.referralCode))
                                        onCopyFeedback("Referral code copied")
                                    }
                                )
                            }
                            if (target.referredByCode.isNotBlank()) {
                                Text("Referred By Code: ${target.referredByCode}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (target.phone.isNotBlank()) {
                                Text("Phone: ${target.phone}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                text = "Joined: ${formatTimestamp(target.createdAt)} • Last Active: ${formatTimestamp(target.lastActiveAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    Arena3dCompactButton(
                                        text = "Adjust BCP",
                                        icon = Icons.Filled.AccountBalanceWallet,
                                        filled = true,
                                        containerColor = EmeraldPrimary,
                                        onClick = onAdjustWallet
                                    )
                                }
                                item {
                                    Arena3dCompactButton(
                                        text = "Edit Name",
                                        icon = Icons.Filled.Edit,
                                        filled = false,
                                        onClick = onEditName
                                    )
                                }
                                item {
                                    val nextStatus = if (target.accountStatus == AccountStatus.ACTIVE.name) {
                                        AccountStatus.SUSPENDED
                                    } else {
                                        AccountStatus.ACTIVE
                                    }
                                    Arena3dCompactButton(
                                        text = if (nextStatus == AccountStatus.SUSPENDED) "Suspend" else "Activate",
                                        icon = Icons.Filled.PowerSettingsNew,
                                        filled = false,
                                        containerColor = if (nextStatus == AccountStatus.SUSPENDED) CoralDanger else EmeraldPrimary,
                                        onClick = { onToggleStatus(nextStatus) }
                                    )
                                }
                                item {
                                    Arena3dCompactButton(
                                        text = if (target.removeAdsUnlocked) "Revoke Ad-Free" else "Grant Ad-Free",
                                        icon = Icons.Filled.Block,
                                        filled = false,
                                        containerColor = GoldAccent,
                                        onClick = { onToggleRemoveAds(!target.removeAdsUnlocked) }
                                    )
                                }
                            }
                        }
                    }

                    // Wallet & Withdrawal Breakdown
                    item {
                        Arena3dCard(accentColor = EmeraldPrimary, contentPadding = PaddingValues(14.dp)) {
                            SectionHeader(
                                title = "Wallet & Payout Breakdown",
                                subtitle = "${userSubmissions.size} submissions (${userSubmissions.count { it.status == SubmissionStatus.APPROVED.name }} approved) • ${userWithdrawals.size} withdrawals"
                            )
                            Spacer(Modifier.height(8.dp))
                            DetailMetricLine("Available Balance (Withdrawable)", "${formatBcp(wallet.totalBalance)} BCP", EmeraldPrimary)
                            DetailMetricLine("Primary / Task Balance", "${formatBcp(wallet.eligibleBalance)} BCP", MaterialTheme.colorScheme.primary)
                            DetailMetricLine("Reward / Bonus Balance", "${formatBcp(wallet.nonCashableBalance)} BCP", GoldAccent)
                            DetailMetricLine("Pending Hold", "${formatBcp(wallet.pendingReserved)} BCP", CoralDanger)
                            DetailMetricLine("Lifetime Earned", "${formatBcp(maxOf(wallet.lifetimeEarned, target.totalBcpEarned))} BCP", MaterialTheme.colorScheme.onSurface)
                            DetailMetricLine("Total Paid Withdrawals", "${formatBcp(paidWithdrawalsBcp)} BCP", IndigoAccent)
                            DetailMetricLine("Pending Withdrawals", "${formatBcp(pendingWithdrawalsBcp)} BCP", GoldAccent)
                            DetailMetricLine("Rejected/Cancelled Payouts", "$rejectedWithdrawalsCount", MaterialTheme.colorScheme.onSurfaceVariant)
                            DetailMetricLine("Ludo Stats", "${target.ludoWins} Wins / ${target.ludoMatchesPlayed} Matches", GamePointsTeal)
                        }
                    }

                    // Referral Tree / Referred Users
                    item {
                        Arena3dCard(accentColor = IndigoAccent, contentPadding = PaddingValues(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Arena3dIconBadge(icon = Icons.Filled.People, accent = IndigoAccent, size = 34.dp, iconSize = 18.dp)
                                Spacer(Modifier.width(10.dp))
                                SectionHeader(
                                    title = "Referrals (${maxOf(userReferrals.size, target.referralCount.toInt())})",
                                    subtitle = "Invited users & commission levels",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            if (userReferrals.isEmpty()) {
                                Text(
                                    text = "No referral records linked to this user yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    userReferrals.take(20).forEach { ref ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "L${ref.level} • ${ref.referredUserName.ifBlank { ref.referredUserId.take(12) }}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "Status: ${ref.status} • ${formatTimestamp(ref.createdAt)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                text = "+${ref.referrerRewardBcp} BCP",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = EmeraldPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Categorized Activity History Filter Tabs
                    item {
                        SectionHeader(
                            title = "Categorized Activity History",
                            subtitle = "Deduplicated ledger & ticket events"
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(UserActivityFilter.entries) { filter ->
                                Arena3dPillTab(
                                    selected = selectedFilter == filter,
                                    label = filter.label,
                                    icon = Icons.Filled.History,
                                    onClick = { selectedFilter = filter }
                                )
                            }
                        }
                    }

                    if (selectedFilter == UserActivityFilter.SUPPORT) {
                        if (userSupportRequests.isEmpty()) {
                            item {
                                EmptyStateCard("No Support Tickets", "This student has not opened any support tickets.")
                            }
                        } else {
                            items(userSupportRequests, key = { it.id }) { req ->
                                Arena3dCard(accentColor = IndigoAccent, contentPadding = PaddingValues(12.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(req.subject, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                        StatusPill(req.status, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                                    }
                                    Text("${req.resolvedMessages().size} messages • ${formatTimestamp(req.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    } else if (filteredTransactions.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No ${selectedFilter.label} Activity",
                                message = "No matching ledger entries recorded for this filter."
                            )
                        }
                    } else {
                        items(filteredTransactions.take(40), key = { "${it.userId}_${it.id}" }) { tx ->
                            val isDebit = tx.type.contains("DEBIT", ignoreCase = true) ||
                                tx.type.contains("RESERVE", ignoreCase = true) ||
                                tx.type.contains("REVERSAL", ignoreCase = true)
                            Arena3dCard(
                                accentColor = if (isDebit) CoralDanger else EmeraldPrimary,
                                elevation = 2.dp,
                                cornerRadius = 14.dp,
                                contentPadding = PaddingValues(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = tx.description.ifBlank { formatTransactionSource(tx.source) },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "${formatTransactionSource(tx.source)} • ${formatStatusLabel(tx.type)} • ${formatTimestamp(tx.createdAt)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = "${if (isDebit) "-" else "+"}${formatBcp(tx.amount)} BCP",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isDebit) CoralDanger else EmeraldPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CopyableMetaRow(
    label: String,
    value: String,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onCopy) {
            Icon(
                imageVector = Icons.Filled.ContentCopy,
                contentDescription = "Copy $label",
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun DetailMetricLine(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = valueColor)
    }
}
