package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.UiState
import com.example.data.model.BcpWallet
import com.example.data.model.PaymentMethodRule
import com.example.data.model.WalletTransaction
import com.example.data.model.WithdrawalRequest
import com.example.data.model.WithdrawalSettingsPayload
import com.example.data.model.WithdrawalStatus
import com.example.ui.components.BcpWalletHeroCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatBcp
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.EmeraldPrimary
import java.util.Locale

@Composable
fun WalletWithdrawScreen(
    initialShowWithdraw: Boolean,
    walletState: UiState<BcpWallet>,
    transactionsState: UiState<List<WalletTransaction>>,
    withdrawalSettings: WithdrawalSettingsPayload,
    withdrawals: List<WithdrawalRequest>,
    withdrawalsEnabled: Boolean = true,
    isSubmittingWithdrawal: Boolean = false,
    onNavigateEarn: () -> Unit,
    onRequestWithdrawal: (PaymentMethodRule, Long, String, () -> Unit) -> Unit,
    onCancelWithdrawal: (WithdrawalRequest) -> Unit
) {
    var showWithdrawTab by remember(initialShowWithdraw) { mutableStateOf(initialShowWithdraw) }
    var txFilter by remember { mutableStateOf("ALL") }

    val wallet = (walletState as? UiState.Success)?.data ?: BcpWallet()
    val allTransactions = (transactionsState as? UiState.Success)?.data ?: emptyList()
    val filteredTx = when (txFilter) {
        "CREDITS" -> allTransactions.filter { it.type == "CREDIT" || it.type == "LUDO_REWARD" || it.type == "ADJUSTMENT" }
        "WITHDRAWALS" -> allTransactions.filter { it.source == "WITHDRAWAL" }
        "ADMOB" -> allTransactions.filter { it.source == "ADMOB_REWARD" }
        "LUDO" -> allTransactions.filter { it.source == "LUDO_MATCH" }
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
                onWithdrawClick = { showWithdrawTab = true },
                onHistoryClick = { showWithdrawTab = false }
            )
        }

        // Wallet Balance Transparency Card
        item {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f), RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Your unified BCP Wallet splits Withdrawal-Eligible BCP (${formatBcp(wallet.eligibleBalance)}) from approved tasks and Non-Cashable In-App BCP (${formatBcp(wallet.nonCashableBalance)}) from AdMob rewarded videos.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(
                    selected = !showWithdrawTab,
                    onClick = { showWithdrawTab = false },
                    label = { Text("Transaction Ledger") },
                    modifier = Modifier.testTag("wallet_ledger_tab")
                )
                FilterChip(
                    selected = showWithdrawTab,
                    onClick = { showWithdrawTab = true },
                    label = { Text("Withdrawals (${withdrawals.size})") },
                    modifier = Modifier.testTag("wallet_withdraw_tab")
                )
            }
        }

        if (!showWithdrawTab) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("ALL", "CREDITS", "WITHDRAWALS", "ADMOB", "LUDO")) { f ->
                        FilterChip(
                            selected = txFilter == f,
                            onClick = { txFilter = f },
                            label = { Text(f) }
                        )
                    }
                }
            }

            if (filteredTx.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No Ledger Entries",
                        message = "Every check-in, scratch, spin, task reward, AdMob reward, Ludo match, and withdrawal creates an immutable audit record here.",
                        showArtwork = true
                    )
                }
            } else {
                items(filteredTx, key = { it.id }) { tx ->
                    val isDebit = tx.type.contains("DEBIT") || tx.type.contains("RESERVE") || tx.type.contains("ENTRY") || tx.type == "REVERSAL"
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isDebit) MaterialTheme.colorScheme.errorContainer
                                                else MaterialTheme.colorScheme.primaryContainer
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isDebit) Icons.AutoMirrored.Filled.CallMade else Icons.AutoMirrored.Filled.CallReceived,
                                            contentDescription = if (isDebit) "Debit" else "Credit",
                                            tint = if (isDebit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = tx.description,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    text = "${if (isDebit) "-" else "+"}${formatBcp(tx.amount)} BCP",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (isDebit) MaterialTheme.colorScheme.error else EmeraldPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${tx.source} • ${tx.status}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                StatusPill(
                                    text = if (tx.withdrawableEligible) "ELIGIBLE" else "IN-APP ONLY",
                                    containerColor = if (tx.withdrawableEligible) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (tx.withdrawableEligible) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "ID: ${tx.idempotencyKey} • Bal: ${formatBcp(tx.balanceAfter)} BCP • ${formatTimestamp(tx.createdAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            item {
                WithdrawalRequestForm(
                    eligibleBalance = wallet.eligibleBalance,
                    methods = withdrawalSettings.methods,
                    withdrawalsEnabled = withdrawalsEnabled,
                    isSubmitting = isSubmittingWithdrawal,
                    onRequestWithdrawal = onRequestWithdrawal
                )
            }

            item {
                SectionHeader(
                    title = "Withdrawal History",
                    subtitle = "REQUESTED → PENDING → UNDER_REVIEW → APPROVED → PAID"
                )
            }

            if (withdrawals.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No Withdrawals Requested",
                        message = "Earn withdrawal-eligible BCP from verified tasks and eligible campaigns to request a payout."
                    )
                }
            } else {
                items(withdrawals, key = { it.id }) { req ->
                    WithdrawalHistoryCard(req = req, onCancel = { onCancelWithdrawal(req) })
                }
            }
        }
    }
}

@Composable
private fun WithdrawalRequestForm(
    eligibleBalance: Long,
    methods: List<PaymentMethodRule>,
    withdrawalsEnabled: Boolean,
    isSubmitting: Boolean,
    onRequestWithdrawal: (PaymentMethodRule, Long, String, () -> Unit) -> Unit
) {
    var selectedMethod by remember(methods) {
        mutableStateOf(methods.firstOrNull { it.enabled } ?: methods.first())
    }
    var amountText by remember { mutableStateOf("") }
    var detailsText by remember { mutableStateOf("") }

    val amountBcp = amountText.toLongOrNull() ?: 0L
    val feeBcp = ((amountBcp * selectedMethod.feePercent) / 100.0).toLong().coerceAtLeast(0L)
    val netBcp = (amountBcp - feeBcp).coerceAtLeast(0L)
    val estPayout = netBcp * selectedMethod.exchangeRatePerBcp

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Request Payout", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                text = "Available Withdrawable BCP: ${formatBcp(eligibleBalance)} BCP",
                style = MaterialTheme.typography.labelLarge,
                color = EmeraldPrimary,
                fontWeight = FontWeight.Bold
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(methods, key = { it.method }) { rule ->
                    FilterChip(
                        selected = selectedMethod.method == rule.method,
                        onClick = { selectedMethod = rule },
                        label = {
                            Text(if (rule.enabled) rule.displayName else "${rule.method} (Disabled)")
                        },
                        modifier = Modifier.testTag("withdraw_method_${rule.method}")
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = if (selectedMethod.enabled) "Active Rail • ${selectedMethod.complianceNote}"
                        else "Disabled by Admin • ${selectedMethod.complianceNote}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (selectedMethod.enabled) EmeraldPrimary else MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Minimum: ${selectedMethod.minBcp} BCP • Max: ${selectedMethod.maxBcp} BCP • Fee: ${selectedMethod.feePercent}% • Processing: 24–48 hrs review",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = amountText,
                onValueChange = { if (it.all { ch -> ch.isDigit() }) amountText = it },
                label = { Text("Amount (Min ${selectedMethod.minBcp} BCP)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().testTag("withdraw_amount_input"),
                singleLine = true
            )

            OutlinedTextField(
                value = detailsText,
                onValueChange = { detailsText = it },
                label = { Text(selectedMethod.hint) },
                modifier = Modifier.fillMaxWidth().testTag("withdraw_details_input"),
                singleLine = true
            )

            if (amountBcp > 0L) {
                Text(
                    text = String.format(
                        Locale.US,
                        "Net after %d BCP fee: %d BCP → Est. %.2f %s (locked at submission)",
                        feeBcp,
                        netBcp,
                        estPayout,
                        selectedMethod.currencyCode
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Button(
                onClick = {
                    onRequestWithdrawal(selectedMethod, amountBcp, detailsText) {
                        amountText = ""
                        detailsText = ""
                    }
                },
                enabled = withdrawalsEnabled && !isSubmitting && selectedMethod.enabled && amountBcp > 0L && detailsText.trim().length >= 3,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("submit_withdrawal_button")
            ) {
                Text(
                    text = when {
                        !withdrawalsEnabled -> "Withdrawals Paused by Admin"
                        isSubmitting -> "Reserving & Submitting..."
                        else -> "Submit Withdrawal Request"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun WithdrawalHistoryCard(
    req: WithdrawalRequest,
    onCancel: () -> Unit
) {
    val canCancel = req.status == WithdrawalStatus.REQUESTED.name || req.status == WithdrawalStatus.PENDING.name
    val (bg, fg) = when (req.status) {
        WithdrawalStatus.PAID.name, WithdrawalStatus.APPROVED.name ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        WithdrawalStatus.REJECTED.name, WithdrawalStatus.FAILED.name, WithdrawalStatus.CANCELLED.name ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${req.method} • ${formatBcp(req.amountBcp)} BCP", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                StatusPill(text = req.status, containerColor = bg, contentColor = fg)
            }
            Text(
                text = String.format(
                    Locale.US,
                    "Payout: %.2f %s (Fee %d BCP • Rate %.4f) → %s",
                    req.estimatedPayoutAmount,
                    req.currencyCode,
                    req.feeBcp,
                    req.exchangeRateAtRequest,
                    req.paymentDetails
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (req.paymentReference.isNotBlank()) {
                Text("Payment Ref: ${req.paymentReference}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            if (req.adminNote.isNotBlank()) {
                Text("Note: ${req.adminNote}", style = MaterialTheme.typography.bodyMedium)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(formatTimestamp(req.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (canCancel) {
                    OutlinedButton(onClick = onCancel, modifier = Modifier.testTag("cancel_withdrawal_${req.id}")) {
                        Text("Cancel & Release")
                    }
                }
            }
        }
    }
}
