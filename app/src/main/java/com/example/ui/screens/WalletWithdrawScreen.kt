package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AnalyticsManager
import com.example.core.UiState
import com.example.data.model.BcpWallet
import com.example.data.model.CmsPageConfig
import com.example.data.model.DiamondConfigPayload
import com.example.data.model.DiamondLedgerEntry
import com.example.data.model.DiamondWallet
import com.example.data.model.PaymentMethodRule
import com.example.data.model.WalletTransaction
import com.example.data.model.WithdrawalMethod
import com.example.data.model.WithdrawalRequest
import com.example.data.model.WithdrawalSettingsPayload
import com.example.data.model.WithdrawalStatus
import com.example.data.model.WithdrawalSystemStatus
import com.example.data.model.safeEnumValueOf
import com.example.data.remote.WithdrawalEligibilityResponse
import com.example.domain.WithdrawalPolicy
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.BcpToDiamondConvertDialog
import com.example.ui.components.BcpWalletHeroCard
import com.example.ui.components.DiamondBalanceCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.PaymentMethodLogo
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatBcp
import com.example.ui.components.formatStatusLabel
import com.example.ui.components.formatTimestamp
import com.example.ui.components.formatUserTransactionSource
import com.example.ui.components.sanitizeUserTransactionDescription
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldDeepLight
import com.example.ui.theme.IndigoAccent
import java.util.Locale

private fun methodVisuals(method: WithdrawalMethod): Pair<ImageVector, String> = when (method) {
    WithdrawalMethod.UPI -> Icons.Filled.Payments to "UPI Transfer"
    WithdrawalMethod.IMPS -> Icons.Filled.AccountBalance to "IMPS Bank"
    WithdrawalMethod.GIFT_CARD -> Icons.Filled.CardGiftcard to "Gift Voucher"
    WithdrawalMethod.BINANCE -> Icons.Filled.CurrencyExchange to "Binance Pay"
    WithdrawalMethod.USDT -> Icons.Filled.CurrencyExchange to "USDT Transfer"
}

@Composable
fun WalletWithdrawScreen(
    initialShowWithdraw: Boolean,
    withdrawTrigger: Int = 0,
    cmsPage: CmsPageConfig = CmsPageConfig(),
    walletState: UiState<BcpWallet>,
    transactionsState: UiState<List<WalletTransaction>>,
    diamondWallet: DiamondWallet = DiamondWallet(),
    diamondLedger: List<DiamondLedgerEntry> = emptyList(),
    diamondConfig: DiamondConfigPayload = DiamondConfigPayload(),
    withdrawalSettings: WithdrawalSettingsPayload,
    withdrawals: List<WithdrawalRequest>,
    todayWithdrawalDaily: com.example.data.repository.WithdrawalDailyUsage = com.example.data.repository.WithdrawalDailyUsage(),
    withdrawalEligibility: WithdrawalEligibilityResponse? = null,
    withdrawalEligibilityLoading: Boolean = false,
    withdrawalEligibilityError: String? = null,
    onRefreshEligibility: () -> Unit = {},
    withdrawalsEnabled: Boolean = true,
    isSubmittingWithdrawal: Boolean = false,
    isConverting: Boolean = false,
    onConvertBcpToDiamond: (Long, (Result<String>) -> Unit) -> Unit = { _, _ -> },
    onNavigateEarn: () -> Unit,
    onRequestWithdrawal: (PaymentMethodRule, Long, String, () -> Unit) -> Unit,
    onCancelWithdrawal: (WithdrawalRequest) -> Unit
) {
    var showWithdrawTab by remember { mutableStateOf(initialShowWithdraw) }
    var showDiamondLedgerTab by remember { mutableStateOf(false) }
    var isWithdrawalOpenFormVisible by remember { mutableStateOf(initialShowWithdraw) }
    var showConvertDialog by remember { mutableStateOf(false) }
    var txFilter by remember { mutableStateOf("ALL") }

    LaunchedEffect(initialShowWithdraw, withdrawTrigger) {
        showWithdrawTab = initialShowWithdraw
        isWithdrawalOpenFormVisible = initialShowWithdraw
    }

    val wallet = (walletState as? UiState.Success)?.data ?: BcpWallet()
    val allTransactions = (transactionsState as? UiState.Success)?.data ?: emptyList()
    val filteredTx = when (txFilter) {
        "CREDITS" -> allTransactions.filter { it.type == "CREDIT" || it.type == "ADJUSTMENT" }
        "ADS" -> allTransactions.filter {
            it.source == "ADMOB_REWARD" ||
                it.source == "UNITY_AD_REWARD" ||
                it.source == "META_AD_REWARD" ||
                it.source == "WINNER_AD_BONUS"
        }
        "CONTESTS" -> allTransactions.filter { it.source == "LUDO_MATCH" || it.type == "LUDO_ENTRY" || it.type == "LUDO_REWARD" }
        "WITHDRAWALS" -> allTransactions.filter { it.source == "WITHDRAWAL" }
        else -> allTransactions
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            BcpWalletHeroCard(
                wallet = wallet,
                onEarnClick = onNavigateEarn,
                onWithdrawClick = {
                    showWithdrawTab = true
                    isWithdrawalOpenFormVisible = true
                },
                onHistoryClick = { showWithdrawTab = false }
            )
        }

        item {
            DiamondBalanceCard(
                diamondWallet = diamondWallet,
                taskFeeDiamonds = diamondConfig.taskCreationFeeDiamonds,
                secondaryActionLabel = if (diamondConfig.conversionEnabled) "Convert BCP → 💎" else null,
                onSecondaryActionClick = if (diamondConfig.conversionEnabled) {
                    { showConvertDialog = true }
                } else null
            )
        }

        if (cmsPage.description.isNotBlank()) {
            item {
                Text(
                    text = cmsPage.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Arena3dPillTab(
                        selected = !showWithdrawTab && !showDiamondLedgerTab,
                        label = "Transaction Ledger",
                        onClick = { showWithdrawTab = false; showDiamondLedgerTab = false },
                        modifier = Modifier.testTag("wallet_ledger_tab")
                    )
                }
                item {
                    Arena3dPillTab(
                        selected = showDiamondLedgerTab && !showWithdrawTab,
                        label = "💎 Ledger (${diamondLedger.size})",
                        onClick = { showWithdrawTab = false; showDiamondLedgerTab = true },
                        modifier = Modifier.testTag("wallet_diamond_ledger_tab")
                    )
                }
                item {
                    Arena3dPillTab(
                        selected = showWithdrawTab,
                        label = "Withdraw (${withdrawals.size})",
                        onClick = {
                            showWithdrawTab = true
                            showDiamondLedgerTab = false
                            isWithdrawalOpenFormVisible = true
                        },
                        modifier = Modifier.testTag("wallet_withdraw_tab")
                    )
                }
            }
        }

        if (showDiamondLedgerTab && !showWithdrawTab) {
            if (diamondLedger.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No Diamond Activity Yet",
                        message = "Complete verified rewarded ads to earn bonus Diamonds for creating tasks. Diamonds are never withdrawable."
                    )
                }
            } else {
                items(diamondLedger, key = { it.id.ifBlank { it.transactionId } }) { entry ->
                    val isCredit = entry.type == "CREDIT" || entry.type == "REFUND"
                    val accent = when (entry.type) {
                        "DEBIT" -> CoralDanger
                        "REFUND" -> GoldDeepLight
                        else -> com.example.ui.theme.DiamondCyan
                    }
                    Arena3dCard(
                        cornerRadius = 18.dp,
                        elevation = 0.dp,
                        accentColor = accent,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.description.ifBlank { entry.source },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${entry.type} • ${entry.source} • ${formatTimestamp(entry.createdAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                StatusPill(
                                    text = "${if (isCredit) "+" else "-"}${entry.amount} 💎",
                                    containerColor = accent.copy(alpha = 0.14f),
                                    contentColor = accent
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Bal ${entry.balanceAfter} 💎",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        } else if (!showWithdrawTab) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("ALL", "CREDITS", "ADS", "CONTESTS", "WITHDRAWALS")) { f ->
                        Arena3dPillTab(
                            selected = txFilter == f,
                            label = f,
                            onClick = { txFilter = f },
                            modifier = Modifier.testTag("wallet_filter_${f.lowercase()}")
                        )
                    }
                }
            }

            if (filteredTx.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No Transactions Yet",
                        message = "All check-in, scratch, spin, task, ad, Ludo, and withdrawal activity appears here.",
                        showArtwork = true
                    )
                }
            } else {
                items(filteredTx, key = { it.id }) { tx ->
                    val isDebit = tx.type.contains("DEBIT") || tx.type.contains("RESERVE") || tx.type.contains("ENTRY") || tx.type == "REVERSAL"
                    val (txIcon, txAccent) = when {
                        isDebit -> Icons.AutoMirrored.Filled.CallMade to CoralDanger
                        tx.source == "DAILY_CHECKIN" -> Icons.Filled.CalendarToday to EmeraldPrimary
                        tx.source == "SCRATCH_CARD" -> Icons.Filled.TouchApp to GoldDeepLight
                        tx.source == "SPIN_WHEEL" -> Icons.Filled.AutoAwesome to MaterialTheme.colorScheme.tertiary
                        tx.source == "ADMOB_REWARD" || tx.source == "UNITY_AD_REWARD" || tx.source == "WINNER_AD_BONUS" ->
                            Icons.Filled.OndemandVideo to MaterialTheme.colorScheme.primary
                        tx.source == "TASK_REWARD" -> Icons.Filled.Assignment to CoralDanger
                        tx.source == "LUDO_MATCH" -> Icons.Filled.Casino to GamePointsTeal
                        tx.source == "REFERRAL_BONUS" -> Icons.Filled.CardGiftcard to GoldDeepLight
                        else -> Icons.AutoMirrored.Filled.CallReceived to EmeraldPrimary
                    }

                    Arena3dCard(
                        cornerRadius = 18.dp,
                        elevation = 0.dp,
                        accentColor = txAccent,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Arena3dIconBadge(
                                    icon = txIcon,
                                    accent = txAccent,
                                    contentDescription = formatUserTransactionSource(tx.source),
                                    size = 42.dp,
                                    iconSize = 20.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sanitizeUserTransactionDescription(tx.description, tx.source),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = buildString {
                                            append(formatUserTransactionSource(tx.source))
                                            append(" • ")
                                            append(formatTimestamp(tx.createdAt))
                                            if (tx.verificationMode.isNotBlank()) {
                                                append(" • ")
                                                append(tx.verificationMode)
                                            }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                StatusPill(
                                    text = "${if (isDebit) "-" else "+"}${formatBcp(tx.amount)} BCP",
                                    containerColor = (if (isDebit) CoralDanger else EmeraldPrimary).copy(alpha = 0.14f),
                                    contentColor = if (isDebit) CoralDanger else EmeraldPrimary
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Bal ${formatBcp(tx.balanceAfter)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // 1. Modern "Withdrawal Open" summary card with quick metrics + toggle
            item {
                val systemStatus = withdrawalSettings.systemStatusEnum()
                val systemAllowsWithdraw = withdrawalsEnabled && systemStatus == WithdrawalSystemStatus.ACTIVE
                val processingText = withdrawalSettings.processingTime.ifBlank { "24–48 hours" }
                val accent = if (systemAllowsWithdraw) EmeraldPrimary else CoralDanger

                Arena3dCard(
                    cornerRadius = 24.dp,
                    elevation = 4.dp,
                    accentColor = accent,
                    contentPadding = PaddingValues(16.dp),
                    onClick = { isWithdrawalOpenFormVisible = !isWithdrawalOpenFormVisible },
                    modifier = Modifier.testTag("withdrawal_open_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Arena3dIconBadge(
                                icon = Icons.Filled.AccountBalanceWallet,
                                accent = accent,
                                contentDescription = "Withdrawal Desk",
                                size = 46.dp,
                                iconSize = 23.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Withdrawal Open",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Schedule,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Payout in $processingText",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusPill(
                                text = if (!withdrawalsEnabled) "PAUSED" else systemStatus.label.uppercase(),
                                containerColor = accent.copy(alpha = 0.14f),
                                contentColor = accent
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (isWithdrawalOpenFormVisible) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = if (isWithdrawalOpenFormVisible) "Collapse Withdrawal Form" else "Open Withdrawal Form",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(6.dp).size(18.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(
                                    text = "Available Balance",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "${formatBcp(wallet.totalBalance)} BCP",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldPrimary
                                )
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            val globalLimit = withdrawalSettings.dailyWithdrawalLimitCount
                            val usedToday = todayWithdrawalDaily.count
                            val remainingToday = if (globalLimit > 0) (globalLimit - usedToday).coerceAtLeast(0) else -1
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(
                                    text = "Daily Left (UTC)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (globalLimit <= 0) "Unlimited" else "$remainingToday / $globalLimit",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (globalLimit > 0 && remainingToday == 0) CoralDanger else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.testTag("wallet_daily_withdrawal_remaining")
                                )
                            }
                        }
                    }
                }
            }

            item {
                WithdrawalEligibilityCard(
                    eligibility = withdrawalEligibility,
                    walletTotalBalance = wallet.totalBalance,
                    configuredFixedAmounts = withdrawalSettings.fixedWithdrawalAmounts,
                    isLoading = withdrawalEligibilityLoading,
                    errorMessage = withdrawalEligibilityError,
                    onRefresh = onRefreshEligibility
                )
            }

            item {
                AnimatedVisibility(visible = isWithdrawalOpenFormVisible) {
                    WithdrawalRequestForm(
                        totalBalance = wallet.totalBalance,
                        withdrawalSettings = withdrawalSettings,
                        todayWithdrawalDaily = todayWithdrawalDaily,
                        withdrawalEligibility = withdrawalEligibility,
                        withdrawalsEnabled = withdrawalsEnabled,
                        isSubmitting = isSubmittingWithdrawal,
                        onRequestWithdrawal = { rule, amt, details, onDone ->
                            onRequestWithdrawal(rule, amt, details) {
                                onDone()
                                isWithdrawalOpenFormVisible = false
                            }
                        }
                    )
                }
            }

            // 2. Separated Withdrawal History below
            item {
                SectionHeader(
                    title = "Withdrawal History",
                    subtitle = "Track status, payout value, and payment reference"
                )
            }

            if (withdrawals.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No Withdrawals Yet",
                        message = "Submit a withdrawal request above once you are ready to redeem BCP Points."
                    )
                }
            } else {
                items(withdrawals, key = { it.id }) { req ->
                    WithdrawalHistoryCard(req = req, onCancel = { onCancelWithdrawal(req) })
                }
            }
        }
    }

    if (showConvertDialog) {
        BcpToDiamondConvertDialog(
            availableBcp = wallet.totalBalance,
            diamondBalance = diamondWallet.balance,
            diamondConfig = diamondConfig,
            isSubmitting = isConverting,
            onDismiss = { showConvertDialog = false },
            onConfirm = { amountBcp ->
                onConvertBcpToDiamond(amountBcp) { result ->
                    if (result.isSuccess) showConvertDialog = false
                }
            }
        )
    }
}

@Composable
private fun WithdrawalEligibilityCard(
    eligibility: WithdrawalEligibilityResponse?,
    walletTotalBalance: Long,
    configuredFixedAmounts: List<com.example.data.model.FixedWithdrawalAmountOption>,
    isLoading: Boolean,
    errorMessage: String?,
    onRefresh: () -> Unit
) {
    val rules = eligibility?.eligibilityRules
    val enabledBoxes = remember(eligibility, configuredFixedAmounts) {
        val fromServer = eligibility?.enabledFixedAmounts.orEmpty()
        if (fromServer.isNotEmpty()) fromServer.map { it.amountBcp }.sorted()
        else configuredFixedAmounts.filter { it.enabled && it.amountBcp > 0L }.map { it.amountBcp }.sorted()
    }
    val hasFixedBoxes = enabledBoxes.isNotEmpty()
    val isEligible = (eligibility?.eligible == true) && hasFixedBoxes
    val accent = when {
        eligibility == null && isLoading -> MaterialTheme.colorScheme.primary
        isEligible -> EmeraldPrimary
        else -> CoralDanger
    }
    val withdrawableDisplay = eligibility?.withdrawableBcpBalance?.takeIf { it > 0L || walletTotalBalance == 0L }
        ?: walletTotalBalance

    Arena3dCard(
        cornerRadius = 20.dp,
        elevation = 2.dp,
        accentColor = accent,
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.testTag("withdrawal_eligibility_card")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Withdrawal Eligibility",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (eligibility != null) {
                            "Period: ${(rules?.periodMode ?: "DAILY").replace('_', ' ')} • UTC ${eligibility.utcDateKey}"
                        } else {
                            "Server-verified eligibility & daily limits"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPill(
                        text = when {
                            eligibility == null && isLoading -> "CHECKING"
                            eligibility == null -> "UNVERIFIED"
                            isEligible -> "ELIGIBLE"
                            else -> "NOT ELIGIBLE"
                        },
                        containerColor = accent.copy(alpha = 0.14f),
                        contentColor = accent
                    )
                    Arena3dCompactButton(
                        text = "Refresh",
                        filled = false,
                        enabled = !isLoading,
                        onClick = onRefresh,
                        modifier = Modifier.testTag("withdrawal_eligibility_refresh_button")
                    )
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CoralDanger.copy(alpha = 0.10f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = CoralDanger,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Withdrawable BCP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "${formatBcp(withdrawableDisplay)} BCP",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Your Daily Left", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = when {
                                eligibility == null -> "—"
                                eligibility.userDailyRemainingCount < 0 -> "Unlimited"
                                else -> "${eligibility.userDailyRemainingCount} / ${eligibility.userDailyLimitCount}"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Platform Budget", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = when {
                                eligibility == null -> "—"
                                eligibility.dailyTotalWithdrawalBudgetBcp <= 0L -> "Unlimited"
                                else -> "${formatBcp(eligibility.platformRemainingBudgetBcp.coerceAtLeast(0L))} BCP"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Available Fixed Amounts",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (hasFixedBoxes) {
                            enabledBoxes.joinToString(" • ") { "${formatBcp(it)} BCP" }
                        } else {
                            "Withdrawal temporarily unavailable"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (hasFixedBoxes) MaterialTheme.colorScheme.onSurface else CoralDanger
                    )
                    Text(
                        text = "Eligible BCP includes verified earnings from Scratch Card, Spin Wheel, Reward Ads, Daily Check-in, Quiz, Tasks, and Games. Referral BCP and Fixed BCP bonuses remain excluded.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (eligibility != null && rules != null && rules.enabled) {
                if (rules.requiredTaskBcp > 0L) {
                    val prog = (eligibility.taskBcpEarnedInPeriod.toFloat() / rules.requiredTaskBcp.toFloat()).coerceIn(0f, 1f)
                    val remaining = (rules.requiredTaskBcp - eligibility.taskBcpEarnedInPeriod).coerceAtLeast(0L)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Task BCP Required", style = MaterialTheme.typography.labelSmall)
                            Text(
                                text = if (remaining == 0L) "Done (${formatBcp(eligibility.taskBcpEarnedInPeriod)}/${formatBcp(rules.requiredTaskBcp)})"
                                else "${formatBcp(eligibility.taskBcpEarnedInPeriod)}/${formatBcp(rules.requiredTaskBcp)} (${formatBcp(remaining)} more)",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        LinearProgressIndicator(
                            progress = { prog },
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp))
                        )
                    }
                }
                if (rules.requiredDiamondsEarned > 0L) {
                    val prog = (eligibility.diamondsEarnedInPeriod.toFloat() / rules.requiredDiamondsEarned.toFloat()).coerceIn(0f, 1f)
                    val remainingDia = (rules.requiredDiamondsEarned - eligibility.diamondsEarnedInPeriod).coerceAtLeast(0L)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Diamonds Earned Required", style = MaterialTheme.typography.labelSmall)
                            Text(
                                text = if (remainingDia == 0L) "Done (${eligibility.diamondsEarnedInPeriod}/${rules.requiredDiamondsEarned})"
                                else "${eligibility.diamondsEarnedInPeriod}/${rules.requiredDiamondsEarned} ($remainingDia more)",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        LinearProgressIndicator(
                            progress = { prog },
                            color = com.example.ui.theme.DiamondCyan,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp))
                        )
                    }
                }
                if (rules.manualAdminApprovalRequired) {
                    Text(
                        text = "• Payouts require manual Admin review and approval before settlement.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val reasons = buildList {
                if (!hasFixedBoxes) add("Withdrawal temporarily unavailable")
                eligibility?.lockReasons?.forEach { if (it !in this) add(it) }
            }
            if (!isEligible && reasons.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CoralDanger.copy(alpha = 0.10f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        reasons.forEach { reason ->
                            Text(
                                text = "• $reason",
                                style = MaterialTheme.typography.labelSmall,
                                color = CoralDanger
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WithdrawalRequestForm(
    totalBalance: Long,
    withdrawalSettings: WithdrawalSettingsPayload,
    todayWithdrawalDaily: com.example.data.repository.WithdrawalDailyUsage,
    withdrawalEligibility: WithdrawalEligibilityResponse? = null,
    withdrawalsEnabled: Boolean,
    isSubmitting: Boolean,
    onRequestWithdrawal: (PaymentMethodRule, Long, String, () -> Unit) -> Unit
) {
    val methods = remember(withdrawalSettings.methods) {
        withdrawalSettings.methods.ifEmpty { WithdrawalSettingsPayload.defaultMethods() }
    }
    var selectedMethodKey by remember(methods) {
        mutableStateOf((methods.firstOrNull { it.enabled } ?: methods.first()).method)
    }
    val selectedMethod = methods.firstOrNull { it.method == selectedMethodKey } ?: methods.first()
    val methodEnum = safeEnumValueOf(selectedMethod.method, WithdrawalMethod.UPI)
    val systemStatus = withdrawalSettings.systemStatusEnum()
    val systemAllowsWithdraw = withdrawalsEnabled && systemStatus == WithdrawalSystemStatus.ACTIVE
    val processingTime = withdrawalSettings.processingTime.ifBlank { "24–48 hours" }

    var amountText by remember(selectedMethod.method) { mutableStateOf("") }
    // UPI fields
    var upiName by remember { mutableStateOf("") }
    var upiId by remember { mutableStateOf("") }
    // IMPS fields
    var impsHolder by remember { mutableStateOf("") }
    var impsBank by remember { mutableStateOf("") }
    var impsAccount by remember { mutableStateOf("") }
    var impsIfsc by remember { mutableStateOf("") }
    // Gift voucher fields (explicit BCP -> INR options)
    val vouchers = remember(withdrawalSettings) {
        withdrawalSettings.resolvedGiftVouchers()
    }
    var selectedVoucherId by remember(vouchers) {
        mutableStateOf(vouchers.firstOrNull()?.id ?: "")
    }
    val selectedVoucher = vouchers.firstOrNull { it.id == selectedVoucherId } ?: vouchers.first()
    var giftEmail by remember { mutableStateOf("") }
    // Fallback / Binance / USDT
    var rawDetails by remember(selectedMethod.method) { mutableStateOf("") }

    val effectiveRate = when {
        methodEnum == WithdrawalMethod.GIFT_CARD ->
            selectedVoucher.inrAmount.toDouble() / selectedVoucher.bcpAmount.coerceAtLeast(1L).toDouble()
        selectedMethod.currencyCode.equals("USD", true) || selectedMethod.currencyCode.equals("USDT", true) ->
            withdrawalSettings.bcpToUsdRate.takeIf { it > 0.0 } ?: selectedMethod.exchangeRatePerBcp
        else ->
            withdrawalSettings.bcpToInrRate.takeIf { it > 0.0 } ?: selectedMethod.exchangeRatePerBcp
    }

    val effectiveFeePercent = if (methodEnum == WithdrawalMethod.GIFT_CARD) 0.0 else selectedMethod.feePercent

    val effectiveAmountBcp = when (methodEnum) {
        WithdrawalMethod.GIFT_CARD -> selectedVoucher.bcpAmount
        else -> amountText.toLongOrNull() ?: 0L
    }

    val effectiveMinBcp = if (methodEnum == WithdrawalMethod.GIFT_CARD) {
        minOf(selectedMethod.minBcp, selectedVoucher.bcpAmount)
    } else {
        selectedMethod.minBcp
    }
    val effectiveMaxBcp = if (methodEnum == WithdrawalMethod.GIFT_CARD) {
        maxOf(selectedMethod.maxBcp, selectedVoucher.bcpAmount)
    } else {
        selectedMethod.maxBcp
    }

    val effectiveFixedFeeBcp = if (methodEnum == WithdrawalMethod.GIFT_CARD) 0L else selectedMethod.fixedFeeBcp

    val breakdown = remember(
        effectiveAmountBcp,
        effectiveRate,
        effectiveFeePercent,
        effectiveFixedFeeBcp,
        selectedMethod.currencyCode
    ) {
        WithdrawalPolicy.calculateBreakdown(
            amountBcp = effectiveAmountBcp,
            exchangeRatePerBcp = effectiveRate,
            feePercent = effectiveFeePercent,
            currencyCode = selectedMethod.currencyCode,
            fixedFeeBcp = effectiveFixedFeeBcp
        )
    }

    val detailsValidation = remember(
        methodEnum, rawDetails, upiName, upiId, impsHolder, impsBank, impsAccount, impsIfsc,
        selectedVoucher, selectedMethod.currencyCode, giftEmail
    ) {
        WithdrawalPolicy.validateAndFormatDetails(
            method = methodEnum,
            rawDetails = rawDetails,
            upiHolderName = upiName,
            upiId = upiId,
            impsHolderName = impsHolder,
            impsBankName = impsBank,
            impsAccountNumber = impsAccount,
            impsIfscCode = impsIfsc,
            giftDenomination = selectedVoucher.inrAmount,
            giftCurrencyCode = selectedMethod.currencyCode,
            giftEmail = giftEmail
        )
    }

    val currencySymbol = if (selectedMethod.currencyCode.equals("USD", true) || selectedMethod.currencyCode.equals("USDT", true)) "$" else "₹"

    Arena3dCard(
        cornerRadius = 24.dp,
        elevation = 4.dp,
        accentColor = MaterialTheme.colorScheme.primary,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Redeem BCP Points",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Choose a payout channel and enter your details",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusPill(
                    text = if (!withdrawalsEnabled) "PAUSED" else systemStatus.label.uppercase(),
                    containerColor = (if (systemAllowsWithdraw) EmeraldPrimary else CoralDanger).copy(alpha = 0.14f),
                    contentColor = if (systemAllowsWithdraw) EmeraldPrimary else CoralDanger
                )
            }

            if (!systemAllowsWithdraw) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = when (systemStatus) {
                            WithdrawalSystemStatus.HOLD -> "Withdrawals are temporarily on HOLD by Admin."
                            WithdrawalSystemStatus.DEACTIVATED -> "Withdrawals are currently DEACTIVATED by Admin."
                            else -> "Withdrawals are paused by Admin."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Step 1: Gift Card-Style Payout Method Selector Boxes
            Text(
                text = "1. Select Payout Method",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            val orderedMethods = remember(methods) {
                val priority = mapOf("UPI" to 0, "BINANCE" to 1, "GIFT_CARD" to 2, "IMPS" to 3, "USDT" to 4)
                methods.sortedBy { priority[it.method.uppercase()] ?: 99 }
            }

            fun formatFeeChip(rule: PaymentMethodRule): String {
                val isUsd = rule.currencyCode.equals("USD", true) || rule.currencyCode.equals("USDT", true)
                val sym = if (isUsd) "$" else "₹"
                val rate = if (isUsd) {
                    withdrawalSettings.bcpToUsdRate.takeIf { it > 0.0 } ?: rule.exchangeRatePerBcp
                } else {
                    withdrawalSettings.bcpToInrRate.takeIf { it > 0.0 } ?: rule.exchangeRatePerBcp
                }
                val parts = buildList {
                    if (rule.feePercent > 0.0) {
                        val pctStr = if (rule.feePercent % 1.0 == 0.0) "${rule.feePercent.toInt()}%" else "${rule.feePercent}%"
                        add(pctStr)
                    }
                    if (rule.fixedFeeBcp > 0L) {
                        if (isUsd) {
                            add(String.format(Locale.US, "%s%.2f", sym, rule.fixedFeeBcp * rate))
                        } else {
                            add("${formatBcp(rule.fixedFeeBcp)} pt${if (rule.fixedFeeBcp == 1L) "" else "s"}")
                        }
                    }
                }
                return if (parts.isEmpty()) "Free" else parts.joinToString(" + ")
            }

            fun formatMethodMinMaxLine(rule: PaymentMethodRule): String {
                val isUsd = rule.currencyCode.equals("USD", true) || rule.currencyCode.equals("USDT", true)
                val rate = if (isUsd) {
                    withdrawalSettings.bcpToUsdRate.takeIf { it > 0.0 } ?: rule.exchangeRatePerBcp
                } else {
                    withdrawalSettings.bcpToInrRate.takeIf { it > 0.0 } ?: rule.exchangeRatePerBcp
                }
                val fixedCount = withdrawalSettings.fixedWithdrawalAmounts.count { it.enabled && it.amountBcp > 0L }
                return if (isUsd) {
                    val ptsPerDollar = if (rate > 0.0) (1.0 / rate).toLong() else 10000L
                    "${formatBcp(ptsPerDollar)} pts = $1 • Fixed boxes"
                } else {
                    if (fixedCount > 0) "$fixedCount fixed amount${if (fixedCount == 1) "" else "s"}" else "Unavailable"
                }
            }

            // Two-column compact Gift Card-style grid (highlights UPI & Binance side by side)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                orderedMethods.chunked(2).forEach { rowRules ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowRules.forEach { rule ->
                            val isSelected = selectedMethod.method == rule.method
                            val ruleEnum = safeEnumValueOf(rule.method, WithdrawalMethod.UPI)
                            val cardAccent = when {
                                !rule.enabled -> MaterialTheme.colorScheme.outline
                                isSelected -> EmeraldPrimary
                                ruleEnum == WithdrawalMethod.UPI -> MaterialTheme.colorScheme.primary
                                ruleEnum == WithdrawalMethod.BINANCE -> GoldDeepLight
                                ruleEnum == WithdrawalMethod.GIFT_CARD -> IndigoAccent
                                else -> GamePointsTeal
                            }
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = when {
                                    isSelected -> EmeraldPrimary.copy(alpha = 0.14f)
                                    !rule.enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.56f)
                                },
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable {
                                        selectedMethodKey = rule.method
                                        AnalyticsManager.logWithdrawalEvent(
                                            eventName = AnalyticsManager.EVENT_WITHDRAWAL_METHOD_SELECTED,
                                            method = rule.method,
                                            status = if (rule.enabled) "enabled" else "disabled"
                                        )
                                    }
                                    .testTag("withdraw_method_${rule.method}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            PaymentMethodLogo(method = ruleEnum, size = 32.dp)
                                            Text(
                                                text = rule.displayName.ifBlank { rule.method },
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Filled.CheckCircle,
                                                contentDescription = "Selected",
                                                tint = EmeraldPrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    if (rule.enabled) {
                                        Text(
                                            text = formatMethodMinMaxLine(rule),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Surface(
                                            color = cardAccent.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(
                                                text = "Fee ${formatFeeChip(rule)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = cardAccent,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = "Disabled",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CoralDanger,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                        if (rowRules.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // Limits & Fee Strip for selected method
            val selectedFeeSummary = remember(selectedMethod, effectiveFeePercent, effectiveFixedFeeBcp, withdrawalSettings.bcpToUsdRate, withdrawalSettings.bcpToInrRate) {
                if (methodEnum == WithdrawalMethod.GIFT_CARD) "Free" else formatFeeChip(selectedMethod)
            }
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LimitStatColumn(
                        "Amounts",
                        withdrawalSettings.fixedWithdrawalAmounts.count { it.enabled && it.amountBcp > 0L }
                            .let { if (it > 0) "$it fixed box${if (it == 1) "" else "es"}" else "Unavailable" }
                    )
                    LimitStatColumn("Fee", selectedFeeSummary)
                    if (selectedMethod.dailyLimitCount > 0) {
                        val methodUsed = todayWithdrawalDaily.methodCounts[selectedMethod.method.uppercase()] ?: 0
                        val methodRem = (selectedMethod.dailyLimitCount - methodUsed).coerceAtLeast(0)
                        LimitStatColumn("Left", "$methodRem/${selectedMethod.dailyLimitCount}")
                    } else {
                        LimitStatColumn("Speed", processingTime)
                    }
                }
            }

            // Step 2: Amount & Recipient Details
            Text(
                text = "2. Amount & Recipient",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            when (methodEnum) {
                WithdrawalMethod.UPI -> {
                    QuickAmountFieldBlock(
                        amountText = amountText,
                        onAmountChange = { amountText = it },
                        minBcp = selectedMethod.minBcp,
                        maxBcp = selectedMethod.maxBcp,
                        totalBalance = totalBalance,
                        withdrawalSettings = withdrawalSettings
                    )
                    Arena3dTextField(
                        value = upiName,
                        onValueChange = { upiName = it },
                        label = "Account Holder Name *",
                        leadingIcon = Icons.Filled.Person,
                        modifier = Modifier.testTag("withdraw_upi_name_input")
                    )
                    Arena3dTextField(
                        value = upiId,
                        onValueChange = { upiId = it },
                        label = "UPI ID (e.g., name@upi) *",
                        leadingIcon = Icons.Filled.AlternateEmail,
                        modifier = Modifier.testTag("withdraw_upi_id_input")
                    )
                }

                WithdrawalMethod.IMPS -> {
                    QuickAmountFieldBlock(
                        amountText = amountText,
                        onAmountChange = { amountText = it },
                        minBcp = selectedMethod.minBcp,
                        maxBcp = selectedMethod.maxBcp,
                        totalBalance = totalBalance,
                        withdrawalSettings = withdrawalSettings
                    )
                    Arena3dTextField(
                        value = impsHolder,
                        onValueChange = { impsHolder = it },
                        label = "Account Holder Name *",
                        leadingIcon = Icons.Filled.Person,
                        modifier = Modifier.testTag("withdraw_imps_holder_input")
                    )
                    Arena3dTextField(
                        value = impsBank,
                        onValueChange = { impsBank = it },
                        label = "Bank Name *",
                        leadingIcon = Icons.Filled.AccountBalance,
                        modifier = Modifier.testTag("withdraw_imps_bank_input")
                    )
                    Arena3dTextField(
                        value = impsAccount,
                        onValueChange = { if (it.all { ch -> ch.isDigit() }) impsAccount = it },
                        label = "Account Number *",
                        leadingIcon = Icons.Filled.Numbers,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.testTag("withdraw_imps_account_input")
                    )
                    Arena3dTextField(
                        value = impsIfsc,
                        onValueChange = { impsIfsc = it.uppercase(Locale.US).take(11) },
                        label = "IFSC Code (11 chars) *",
                        leadingIcon = Icons.Filled.Tag,
                        modifier = Modifier.testTag("withdraw_imps_ifsc_input")
                    )
                }

                WithdrawalMethod.GIFT_CARD -> {
                    Text(
                        text = "Choose Gift Voucher",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(vouchers, key = { it.id }) { voucher ->
                            val isSelected = selectedVoucher.id == voucher.id
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) {
                                    EmeraldPrimary.copy(alpha = 0.14f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f)
                                },
                                border = BorderStroke(
                                    width = if (isSelected) 1.75.dp else 1.dp,
                                    color = if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .widthIn(min = 128.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { selectedVoucherId = voucher.id }
                                    .testTag("withdraw_gift_denom_${voucher.bcpAmount}_${voucher.inrAmount}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "$currencySymbol${voucher.inrAmount}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.onSurface
                                        )
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Filled.CheckCircle,
                                                contentDescription = null,
                                                tint = EmeraldPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${formatBcp(voucher.bcpAmount)} BCP",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                    Arena3dTextField(
                        value = giftEmail,
                        onValueChange = { giftEmail = it },
                        label = "Delivery Email ID *",
                        leadingIcon = Icons.Filled.Email,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.testTag("withdraw_gift_email_input")
                    )
                }

                WithdrawalMethod.BINANCE, WithdrawalMethod.USDT -> {
                    QuickAmountFieldBlock(
                        amountText = amountText,
                        onAmountChange = { amountText = it },
                        minBcp = selectedMethod.minBcp,
                        maxBcp = selectedMethod.maxBcp,
                        totalBalance = totalBalance,
                        withdrawalSettings = withdrawalSettings
                    )
                    Arena3dTextField(
                        value = rawDetails,
                        onValueChange = { rawDetails = it },
                        label = selectedMethod.hint,
                        leadingIcon = Icons.Filled.CurrencyExchange,
                        modifier = Modifier.testTag("withdraw_details_input")
                    )
                }
            }

            if (effectiveAmountBcp > 0L) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("withdraw_breakdown_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Payout Summary",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        BreakdownRow("Required BCP", "${formatBcp(breakdown.requiredBcp)} BCP")
                        if (breakdown.feeBcp > 0L) {
                            BreakdownRow(
                                "Processing Fee ($selectedFeeSummary)",
                                String.format(Locale.US, "-%d BCP (%s%.2f)", breakdown.feeBcp, currencySymbol, breakdown.feeValue)
                            )
                        }
                        BreakdownRow("Estimated Delivery", processingTime)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                        BreakdownRow(
                            "Final Payout",
                            if (methodEnum == WithdrawalMethod.GIFT_CARD) {
                                "$currencySymbol${selectedVoucher.inrAmount} ${selectedMethod.currencyCode}"
                            } else {
                                String.format(Locale.US, "%s%.2f %s", currencySymbol, breakdown.finalPayable, breakdown.currencyCode)
                            },
                            highlight = true
                        )
                    }
                }
            }

            val enabledFixedAmounts = remember(withdrawalSettings) {
                withdrawalSettings.fixedWithdrawalAmounts
                    .filter { it.enabled && it.amountBcp > 0L }
                    .map { it.amountBcp }
            }
            val fixedBoxesAvailable = enabledFixedAmounts.isNotEmpty()
            val fixedBoxOk = fixedBoxesAvailable && effectiveAmountBcp in enabledFixedAmounts
            val eligibilityOk = withdrawalEligibility?.eligible != false

            val canSubmit = systemAllowsWithdraw &&
                eligibilityOk &&
                fixedBoxOk &&
                !isSubmitting &&
                selectedMethod.enabled &&
                effectiveAmountBcp > 0L &&
                effectiveAmountBcp <= totalBalance &&
                detailsValidation.isSuccess

            if (!fixedBoxesAvailable) {
                Surface(
                    color = CoralDanger.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("withdrawal_unavailable_banner")
                ) {
                    Text(
                        text = "Withdrawal temporarily unavailable",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = CoralDanger,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else if (effectiveAmountBcp > 0L && effectiveAmountBcp > totalBalance) {
                Surface(
                    color = CoralDanger.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Insufficient balance (Need ${formatBcp(effectiveAmountBcp)} BCP, available ${formatBcp(totalBalance)} BCP).",
                        style = MaterialTheme.typography.labelMedium,
                        color = CoralDanger,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            } else if (effectiveAmountBcp > 0L && effectiveAmountBcp !in enabledFixedAmounts) {
                Surface(
                    color = CoralDanger.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Please select one of the enabled fixed withdrawal amount boxes.",
                        style = MaterialTheme.typography.labelMedium,
                        color = CoralDanger,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Tactile3dButton(
                text = when {
                    !systemAllowsWithdraw -> "Withdrawals Unavailable (${systemStatus.label})"
                    !fixedBoxesAvailable -> "Withdrawal temporarily unavailable"
                    isSubmitting -> "Submitting..."
                    else -> "Submit Withdrawal Request"
                },
                icon = Icons.Filled.Send,
                onClick = {
                    val formatted = detailsValidation.getOrNull() ?: return@Tactile3dButton
                    val ruleWithRate = selectedMethod.copy(
                        exchangeRatePerBcp = effectiveRate,
                        feePercent = effectiveFeePercent,
                        minBcp = effectiveMinBcp,
                        maxBcp = effectiveMaxBcp
                    )
                    onRequestWithdrawal(ruleWithRate, effectiveAmountBcp, formatted) {
                        amountText = ""
                        rawDetails = ""
                        upiName = ""
                        upiId = ""
                        impsHolder = ""
                        impsBank = ""
                        impsAccount = ""
                        impsIfsc = ""
                        giftEmail = ""
                    }
                },
                enabled = canSubmit,
                isLoading = isSubmitting,
                containerColor = if (canSubmit) EmeraldPrimary else MaterialTheme.colorScheme.primary,
                skirtColor = if (canSubmit) EmeraldSkirt else BrandBlueSkirt,
                height = 50.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("submit_withdrawal_button")
            )
        }
    }
}

@Composable
private fun QuickAmountFieldBlock(
    amountText: String,
    onAmountChange: (String) -> Unit,
    minBcp: Long,
    maxBcp: Long,
    totalBalance: Long,
    withdrawalSettings: WithdrawalSettingsPayload = WithdrawalSettingsPayload()
) {
    val fixedBoxes = remember(withdrawalSettings) {
        withdrawalSettings.fixedWithdrawalAmounts
            .filter { it.enabled && it.amountBcp > 0L }
            .sortedBy { it.amountBcp }
    }

    if (fixedBoxes.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Select a Fixed Withdrawal Amount",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            fixedBoxes.chunked(3).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { opt ->
                        val isSelected = amountText == opt.amountBcp.toString()
                        val affordable = totalBalance >= opt.amountBcp
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = when {
                                isSelected -> EmeraldPrimary.copy(alpha = 0.16f)
                                affordable -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.60f)
                                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
                            },
                            border = BorderStroke(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onAmountChange(opt.amountBcp.toString()) }
                                .testTag("withdraw_box_${opt.amountBcp}")
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "${formatBcp(opt.amountBcp)} BCP",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (opt.label.isNotBlank() && opt.label != "${opt.amountBcp} BCP") {
                                    Text(
                                        text = opt.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    repeat(3 - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CoralDanger.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, CoralDanger.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().testTag("withdraw_no_fixed_boxes_card")
    ) {
        Text(
            text = "Withdrawal temporarily unavailable",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = CoralDanger,
            modifier = Modifier.padding(14.dp)
        )
    }
}

@Composable
private fun LimitStatColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BreakdownRow(label: String, value: String, highlight: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (highlight) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Normal,
            color = if (highlight) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = if (highlight) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (highlight) EmeraldPrimary else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun WithdrawalHistoryCard(
    req: WithdrawalRequest,
    onCancel: () -> Unit
) {
    val canCancel = req.status == WithdrawalStatus.REQUESTED.name || req.status == WithdrawalStatus.PENDING.name
    val (bg, fg, accentColor) = when (req.status) {
        WithdrawalStatus.PAID.name, WithdrawalStatus.APPROVED.name ->
            Triple(EmeraldPrimary.copy(alpha = 0.14f), EmeraldPrimary, EmeraldPrimary)
        WithdrawalStatus.REJECTED.name, WithdrawalStatus.FAILED.name, WithdrawalStatus.CANCELLED.name ->
            Triple(CoralDanger.copy(alpha = 0.14f), CoralDanger, CoralDanger)
        else ->
            Triple(GoldDeepLight.copy(alpha = 0.16f), GoldDeepLight, GoldAccent)
    }
    val methodEnum = safeEnumValueOf(req.method, WithdrawalMethod.UPI)
    val (methodIcon, methodTitle) = methodVisuals(methodEnum)
    val currencySymbol = if (req.currencyCode.equals("USD", true) || req.currencyCode.equals("USDT", true)) "$" else "₹"

    Arena3dCard(
        cornerRadius = 20.dp,
        elevation = 2.dp,
        accentColor = accentColor,
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    PaymentMethodLogo(
                        method = methodEnum,
                        size = 44.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = methodTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = formatTimestamp(req.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                StatusPill(
                    text = formatStatusLabel(req.status),
                    containerColor = bg,
                    contentColor = fg
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "BCP Redeemed",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "-${formatBcp(req.amountBcp)} BCP",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "Payout Value",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = String.format(Locale.US, "%s%.2f %s", currencySymbol, req.estimatedPayoutAmount, req.currencyCode),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldPrimary
                        )
                    }
                }
            }

            if (req.paymentDetails.isNotBlank() || req.paymentReference.isNotBlank() || req.adminNote.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (req.paymentDetails.isNotBlank()) {
                        Text(
                            text = req.paymentDetails,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (req.paymentReference.isNotBlank()) {
                        Text(
                            text = "Payment Ref: ${req.paymentReference}",
                            style = MaterialTheme.typography.labelMedium,
                            color = IndigoAccent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (req.adminNote.isNotBlank()) {
                        Text(
                            text = "Admin Note: ${req.adminNote}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (canCancel) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Arena3dCompactButton(
                        text = "Cancel & Release",
                        onClick = onCancel,
                        filled = false,
                        containerColor = CoralDanger,
                        modifier = Modifier.testTag("cancel_withdrawal_${req.id}")
                    )
                }
            }
        }
    }
}

