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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.UiState
import com.example.data.model.BcpWallet
import com.example.data.model.CmsPageConfig
import com.example.data.model.PaymentMethodRule
import com.example.data.model.WalletTransaction
import com.example.data.model.WithdrawalMethod
import com.example.data.model.WithdrawalRequest
import com.example.data.model.WithdrawalSettingsPayload
import com.example.data.model.WithdrawalStatus
import com.example.data.model.WithdrawalSystemStatus
import com.example.data.model.safeEnumValueOf
import com.example.domain.WithdrawalPolicy
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.BcpWalletHeroCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatBcp
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import java.util.Locale

@Composable
fun WalletWithdrawScreen(
    initialShowWithdraw: Boolean,
    cmsPage: CmsPageConfig = CmsPageConfig(),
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
        "CREDITS" -> allTransactions.filter { it.type == "CREDIT" || it.type == "ADJUSTMENT" }
        "ADS" -> allTransactions.filter {
            it.source == "ADMOB_REWARD" || it.source == "UNITY_AD_REWARD" || it.source == "WINNER_AD_BONUS"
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
                onWithdrawClick = { showWithdrawTab = true },
                onHistoryClick = { showWithdrawTab = false }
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
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Arena3dPillTab(
                    selected = !showWithdrawTab,
                    label = "Transaction Ledger",
                    onClick = { showWithdrawTab = false },
                    modifier = Modifier.testTag("wallet_ledger_tab")
                )
                Arena3dPillTab(
                    selected = showWithdrawTab,
                    label = "Withdraw (${withdrawals.size})",
                    onClick = { showWithdrawTab = true },
                    modifier = Modifier.testTag("wallet_withdraw_tab")
                )
            }
        }

        if (!showWithdrawTab) {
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
                    Arena3dCard(
                        cornerRadius = 18.dp,
                        elevation = 3.dp,
                        accentColor = if (isDebit) MaterialTheme.colorScheme.error else EmeraldPrimary,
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
                                    icon = if (isDebit) Icons.AutoMirrored.Filled.CallMade else Icons.AutoMirrored.Filled.CallReceived,
                                    accent = if (isDebit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    contentDescription = if (isDebit) "Debit" else "Credit",
                                    size = 36.dp,
                                    iconSize = 16.dp
                                )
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
                            Text(
                                text = "Bal: ${formatBcp(tx.balanceAfter)} BCP",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = formatTimestamp(tx.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            item {
                WithdrawalRequestForm(
                    totalBalance = wallet.totalBalance,
                    withdrawalSettings = withdrawalSettings,
                    withdrawalsEnabled = withdrawalsEnabled,
                    isSubmitting = isSubmittingWithdrawal,
                    onRequestWithdrawal = onRequestWithdrawal
                )
            }

            item {
                SectionHeader(
                    title = "Withdrawal History",
                    subtitle = "Track payout status"
                )
            }

            if (withdrawals.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No Withdrawals Yet",
                        message = "Submit a withdrawal once you reach the minimum BCP amount."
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
    totalBalance: Long,
    withdrawalSettings: WithdrawalSettingsPayload,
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

    var amountText by remember(selectedMethod.method) { mutableStateOf("") }
    // UPI fields
    var upiName by remember { mutableStateOf("") }
    var upiId by remember { mutableStateOf("") }
    // IMPS fields
    var impsHolder by remember { mutableStateOf("") }
    var impsBank by remember { mutableStateOf("") }
    var impsAccount by remember { mutableStateOf("") }
    var impsIfsc by remember { mutableStateOf("") }
    // Gift card fields
    val denominations = remember(withdrawalSettings.giftCardDenominations) {
        withdrawalSettings.giftCardDenominations.filter { it > 0L }.ifEmpty { listOf(10L, 20L, 50L, 100L, 1000L) }
    }
    var selectedGiftDenom by remember(denominations) { mutableStateOf(denominations.first()) }
    var giftEmail by remember { mutableStateOf("") }
    // Fallback / Binance / USDT
    var rawDetails by remember(selectedMethod.method) { mutableStateOf("") }

    val effectiveRate = when (selectedMethod.currencyCode.uppercase(Locale.US)) {
        "USD", "USDT" -> withdrawalSettings.bcpToUsdRate.takeIf { it > 0.0 } ?: selectedMethod.exchangeRatePerBcp
        else -> withdrawalSettings.bcpToInrRate.takeIf { it > 0.0 } ?: selectedMethod.exchangeRatePerBcp
    }

    val effectiveAmountBcp = when (methodEnum) {
        WithdrawalMethod.GIFT_CARD -> WithdrawalPolicy.requiredBcpForFiatTarget(
            targetFiat = selectedGiftDenom,
            exchangeRatePerBcp = effectiveRate,
            feePercent = selectedMethod.feePercent
        )
        else -> amountText.toLongOrNull() ?: 0L
    }

    val breakdown = remember(effectiveAmountBcp, effectiveRate, selectedMethod.feePercent, selectedMethod.currencyCode) {
        WithdrawalPolicy.calculateBreakdown(
            amountBcp = effectiveAmountBcp,
            exchangeRatePerBcp = effectiveRate,
            feePercent = selectedMethod.feePercent,
            currencyCode = selectedMethod.currencyCode
        )
    }

    val detailsValidation = remember(
        methodEnum, rawDetails, upiName, upiId, impsHolder, impsBank, impsAccount, impsIfsc,
        selectedGiftDenom, selectedMethod.currencyCode, giftEmail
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
            giftDenomination = selectedGiftDenom,
            giftCurrencyCode = selectedMethod.currencyCode,
            giftEmail = giftEmail
        )
    }

    val currencySymbol = if (selectedMethod.currencyCode.equals("USD", true) || selectedMethod.currencyCode.equals("USDT", true)) "$" else "₹"

    Arena3dCard(
        cornerRadius = 22.dp,
        elevation = 4.dp,
        accentColor = EmeraldPrimary,
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Withdraw BCP", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                StatusPill(
                    text = if (!withdrawalsEnabled) "PAUSED" else systemStatus.label.uppercase(),
                    containerColor = if (systemAllowsWithdraw) EmeraldPrimary.copy(alpha = 0.14f) else CoralDanger.copy(alpha = 0.14f),
                    contentColor = if (systemAllowsWithdraw) EmeraldPrimary else CoralDanger
                )
            }

            if (!systemAllowsWithdraw) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = when {
                            systemStatus == WithdrawalSystemStatus.HOLD -> "Withdrawals are temporarily on HOLD by Admin."
                            systemStatus == WithdrawalSystemStatus.DEACTIVATED -> "Withdrawals are currently DEACTIVATED by Admin."
                            else -> "Withdrawals are paused by Admin."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = EmeraldPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Balance: ${formatBcp(totalBalance)} BCP",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(methods, key = { it.method }) { rule ->
                    Arena3dPillTab(
                        selected = selectedMethod.method == rule.method,
                        label = if (rule.enabled) rule.displayName else "${rule.method} (Off)",
                        onClick = { selectedMethodKey = rule.method },
                        modifier = Modifier.testTag("withdraw_method_${rule.method}")
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = if (selectedMethod.enabled) selectedMethod.displayName else "${selectedMethod.displayName} (Disabled)",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selectedMethod.enabled) EmeraldPrimary else MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Min: ${selectedMethod.minBcp} BCP • Max: ${selectedMethod.maxBcp} BCP • Fee: ${selectedMethod.feePercent}% • 1 BCP = $currencySymbol${String.format(Locale.US, "%.4f", effectiveRate)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            when (methodEnum) {
                WithdrawalMethod.UPI -> {
                    Arena3dTextField(
                        value = amountText,
                        onValueChange = { if (it.all { ch -> ch.isDigit() }) amountText = it },
                        label = "Amount in BCP (Min ${selectedMethod.minBcp})",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.testTag("withdraw_amount_input")
                    )
                    Arena3dTextField(
                        value = upiName,
                        onValueChange = { upiName = it },
                        label = "Account Holder Name *",
                        modifier = Modifier.testTag("withdraw_upi_name_input")
                    )
                    Arena3dTextField(
                        value = upiId,
                        onValueChange = { upiId = it },
                        label = "UPI ID (e.g., student@upi) *",
                        modifier = Modifier.testTag("withdraw_upi_id_input")
                    )
                }

                WithdrawalMethod.IMPS -> {
                    Arena3dTextField(
                        value = amountText,
                        onValueChange = { if (it.all { ch -> ch.isDigit() }) amountText = it },
                        label = "Amount in BCP (Min ${selectedMethod.minBcp})",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.testTag("withdraw_amount_input")
                    )
                    Arena3dTextField(
                        value = impsHolder,
                        onValueChange = { impsHolder = it },
                        label = "Account Holder Name *",
                        modifier = Modifier.testTag("withdraw_imps_holder_input")
                    )
                    Arena3dTextField(
                        value = impsBank,
                        onValueChange = { impsBank = it },
                        label = "Bank Name *",
                        modifier = Modifier.testTag("withdraw_imps_bank_input")
                    )
                    Arena3dTextField(
                        value = impsAccount,
                        onValueChange = { if (it.all { ch -> ch.isDigit() }) impsAccount = it },
                        label = "Account Number *",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.testTag("withdraw_imps_account_input")
                    )
                    Arena3dTextField(
                        value = impsIfsc,
                        onValueChange = { impsIfsc = it.uppercase(Locale.US).take(11) },
                        label = "IFSC Code (11 chars) *",
                        modifier = Modifier.testTag("withdraw_imps_ifsc_input")
                    )
                }

                WithdrawalMethod.GIFT_CARD -> {
                    Text(
                        text = "Select Gift Card Value (${selectedMethod.currencyCode})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(denominations) { denom ->
                            Arena3dPillTab(
                                selected = selectedGiftDenom == denom,
                                label = "$currencySymbol$denom",
                                onClick = { selectedGiftDenom = denom },
                                modifier = Modifier.testTag("withdraw_gift_denom_$denom")
                            )
                        }
                    }
                    Arena3dTextField(
                        value = giftEmail,
                        onValueChange = { giftEmail = it },
                        label = "Delivery Email ID *",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        modifier = Modifier.testTag("withdraw_gift_email_input")
                    )
                }

                WithdrawalMethod.BINANCE, WithdrawalMethod.USDT -> {
                    Arena3dTextField(
                        value = amountText,
                        onValueChange = { if (it.all { ch -> ch.isDigit() }) amountText = it },
                        label = "Amount in BCP (Min ${selectedMethod.minBcp})",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.testTag("withdraw_amount_input")
                    )
                    Arena3dTextField(
                        value = rawDetails,
                        onValueChange = { rawDetails = it },
                        label = selectedMethod.hint,
                        modifier = Modifier.testTag("withdraw_details_input")
                    )
                }
            }

            if (effectiveAmountBcp > 0L) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("withdraw_breakdown_card")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        BreakdownRow("Required BCP", "${formatBcp(breakdown.requiredBcp)} BCP")
                        BreakdownRow(
                            "Exchange Value (${selectedMethod.currencyCode})",
                            String.format(Locale.US, "%s%.2f %s", currencySymbol, breakdown.grossValue, breakdown.currencyCode)
                        )
                        BreakdownRow(
                            "Fee (${selectedMethod.feePercent}%)",
                            String.format(Locale.US, "-%d BCP (%s%.2f)", breakdown.feeBcp, currencySymbol, breakdown.feeValue)
                        )
                        BreakdownRow(
                            "Final Payable Amount",
                            String.format(Locale.US, "%s%.2f %s", currencySymbol, breakdown.finalPayable, breakdown.currencyCode),
                            highlight = true
                        )
                    }
                }
            }

            val canSubmit = systemAllowsWithdraw &&
                !isSubmitting &&
                selectedMethod.enabled &&
                effectiveAmountBcp in selectedMethod.minBcp..selectedMethod.maxBcp &&
                effectiveAmountBcp <= totalBalance &&
                detailsValidation.isSuccess

            if (effectiveAmountBcp > 0L && effectiveAmountBcp > totalBalance) {
                Text(
                    text = "Insufficient balance (Need ${formatBcp(effectiveAmountBcp)} BCP, available ${formatBcp(totalBalance)} BCP).",
                    style = MaterialTheme.typography.labelSmall,
                    color = CoralDanger
                )
            } else if (effectiveAmountBcp > 0L && effectiveAmountBcp < selectedMethod.minBcp) {
                Text(
                    text = "Minimum required for ${selectedMethod.displayName} is ${selectedMethod.minBcp} BCP.",
                    style = MaterialTheme.typography.labelSmall,
                    color = CoralDanger
                )
            }

            Tactile3dButton(
                text = when {
                    !systemAllowsWithdraw -> "Withdrawals Unavailable (${systemStatus.label})"
                    isSubmitting -> "Submitting..."
                    else -> "Submit Withdrawal Request"
                },
                onClick = {
                    val formatted = detailsValidation.getOrNull() ?: return@Tactile3dButton
                    val ruleWithRate = selectedMethod.copy(exchangeRatePerBcp = effectiveRate)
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
                containerColor = MaterialTheme.colorScheme.primary,
                skirtColor = BrandBlueSkirt,
                height = 48.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("submit_withdrawal_button")
            )
        }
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
            style = if (highlight) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge,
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
    val (bg, fg) = when (req.status) {
        WithdrawalStatus.PAID.name, WithdrawalStatus.APPROVED.name ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        WithdrawalStatus.REJECTED.name, WithdrawalStatus.FAILED.name, WithdrawalStatus.CANCELLED.name ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }

    Arena3dCard(
        cornerRadius = 18.dp,
        elevation = 3.dp,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                    "Payout: %.2f %s (Fee %d BCP • Rate %.4f) -> %s",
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
