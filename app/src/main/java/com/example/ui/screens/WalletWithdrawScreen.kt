package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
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
import com.example.ui.components.formatStatusLabel
import com.example.ui.components.formatTimestamp
import com.example.ui.components.formatTransactionSource
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldDeepLight
import java.util.Locale

@Composable
fun WalletWithdrawScreen(
    initialShowWithdraw: Boolean,
    withdrawTrigger: Int = 0,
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
    var showWithdrawTab by remember { mutableStateOf(initialShowWithdraw) }
    var isWithdrawalOpenFormVisible by remember { mutableStateOf(initialShowWithdraw) }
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
                onWithdrawClick = {
                    showWithdrawTab = true
                    isWithdrawalOpenFormVisible = true
                },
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
                    onClick = {
                        showWithdrawTab = true
                        isWithdrawalOpenFormVisible = true
                    },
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
                                    contentDescription = formatTransactionSource(tx.source),
                                    size = 42.dp,
                                    iconSize = 20.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tx.description.ifBlank { formatTransactionSource(tx.source) },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = "${formatTransactionSource(tx.source)} • ${formatTimestamp(tx.createdAt)}",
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
            // 1. Direct "Withdrawal Open" header & expanded Withdrawal Request Form
            item {
                val systemStatus = withdrawalSettings.systemStatusEnum()
                val systemAllowsWithdraw = withdrawalsEnabled && systemStatus == WithdrawalSystemStatus.ACTIVE
                val processingText = withdrawalSettings.processingTime.ifBlank { "24–48 hours" }

                Arena3dCard(
                    cornerRadius = 22.dp,
                    elevation = 0.dp,
                    accentColor = if (systemAllowsWithdraw) EmeraldPrimary else CoralDanger,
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
                                accent = if (systemAllowsWithdraw) EmeraldPrimary else CoralDanger,
                                size = 44.dp,
                                iconSize = 22.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Withdrawal Open",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Processing Time: $processingText",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StatusPill(
                                text = if (!withdrawalsEnabled) "PAUSED" else systemStatus.label.uppercase(),
                                containerColor = (if (systemAllowsWithdraw) EmeraldPrimary else CoralDanger).copy(alpha = 0.14f),
                                contentColor = if (systemAllowsWithdraw) EmeraldPrimary else CoralDanger
                            )
                            Icon(
                                imageVector = if (isWithdrawalOpenFormVisible) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (isWithdrawalOpenFormVisible) "Collapse Withdrawal Form" else "Open Withdrawal Form",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                AnimatedVisibility(visible = isWithdrawalOpenFormVisible) {
                    WithdrawalRequestForm(
                        totalBalance = wallet.totalBalance,
                        withdrawalSettings = withdrawalSettings,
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
                    subtitle = "Track status, amount, and payout details"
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

    val breakdown = remember(effectiveAmountBcp, effectiveRate, effectiveFeePercent, selectedMethod.currencyCode) {
        WithdrawalPolicy.calculateBreakdown(
            amountBcp = effectiveAmountBcp,
            exchangeRatePerBcp = effectiveRate,
            feePercent = effectiveFeePercent,
            currencyCode = selectedMethod.currencyCode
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
        cornerRadius = 22.dp,
        elevation = 0.dp,
        accentColor = EmeraldPrimary,
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Redeem BCP Points", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                StatusPill(
                    text = if (!withdrawalsEnabled) "PAUSED" else systemStatus.label.uppercase(),
                    containerColor = (if (systemAllowsWithdraw) EmeraldPrimary else CoralDanger).copy(alpha = 0.14f),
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = processingTime,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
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
                    val feeSummary = if (effectiveFeePercent > 0.0) " • Fee: $effectiveFeePercent%" else ""
                    Text(
                        text = "Min: ${formatBcp(effectiveMinBcp)} BCP • Max: ${formatBcp(effectiveMaxBcp)} BCP$feeSummary • Est: $processingTime",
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
                        text = "Select Gift Voucher",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(vouchers, key = { it.id }) { voucher ->
                            Arena3dPillTab(
                                selected = selectedVoucher.id == voucher.id,
                                label = "${formatBcp(voucher.bcpAmount)} BCP = $currencySymbol${voucher.inrAmount}",
                                onClick = { selectedVoucherId = voucher.id },
                                modifier = Modifier.testTag("withdraw_gift_denom_${voucher.bcpAmount}_${voucher.inrAmount}")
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
                        if (effectiveFeePercent > 0.0) {
                            BreakdownRow(
                                "Fee ($effectiveFeePercent%)",
                                String.format(Locale.US, "-%d BCP (%s%.2f)", breakdown.feeBcp, currencySymbol, breakdown.feeValue)
                            )
                        }
                        BreakdownRow(
                            "Payout Amount",
                            if (methodEnum == WithdrawalMethod.GIFT_CARD) {
                                "$currencySymbol${selectedVoucher.inrAmount} ${selectedMethod.currencyCode}"
                            } else {
                                String.format(Locale.US, "%s%.2f %s", currencySymbol, breakdown.finalPayable, breakdown.currencyCode)
                            },
                            highlight = true
                        )
                        BreakdownRow("Processing Time", processingTime)
                    }
                }
            }

            val canSubmit = systemAllowsWithdraw &&
                !isSubmitting &&
                selectedMethod.enabled &&
                effectiveAmountBcp in effectiveMinBcp..effectiveMaxBcp &&
                effectiveAmountBcp <= totalBalance &&
                detailsValidation.isSuccess

            if (effectiveAmountBcp > 0L && effectiveAmountBcp > totalBalance) {
                Text(
                    text = "Insufficient balance (Need ${formatBcp(effectiveAmountBcp)} BCP, available ${formatBcp(totalBalance)} BCP).",
                    style = MaterialTheme.typography.labelSmall,
                    color = CoralDanger
                )
            } else if (effectiveAmountBcp > 0L && effectiveAmountBcp < effectiveMinBcp) {
                Text(
                    text = "Minimum required for ${selectedMethod.displayName} is ${formatBcp(effectiveMinBcp)} BCP.",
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
    val (bg, fg, accentColor) = when (req.status) {
        WithdrawalStatus.PAID.name, WithdrawalStatus.APPROVED.name ->
            Triple(EmeraldPrimary.copy(alpha = 0.14f), EmeraldPrimary, EmeraldPrimary)
        WithdrawalStatus.REJECTED.name, WithdrawalStatus.FAILED.name, WithdrawalStatus.CANCELLED.name ->
            Triple(CoralDanger.copy(alpha = 0.14f), CoralDanger, CoralDanger)
        else ->
            Triple(GoldDeepLight.copy(alpha = 0.16f), GoldDeepLight, GoldDeepLight)
    }
    val methodEnum = safeEnumValueOf(req.method, WithdrawalMethod.UPI)
    val (methodIcon, methodTitle) = when (methodEnum) {
        WithdrawalMethod.UPI -> Icons.Filled.Payments to "UPI Transfer"
        WithdrawalMethod.IMPS -> Icons.Filled.AccountBalance to "IMPS Bank"
        WithdrawalMethod.GIFT_CARD -> Icons.Filled.CardGiftcard to "Gift Voucher"
        WithdrawalMethod.BINANCE -> Icons.Filled.CurrencyExchange to "Binance Pay"
        WithdrawalMethod.USDT -> Icons.Filled.CurrencyExchange to "USDT Transfer"
    }
    val currencySymbol = if (req.currencyCode.equals("USD", true) || req.currencyCode.equals("USDT", true)) "$" else "₹"

    Arena3dCard(
        cornerRadius = 20.dp,
        elevation = 0.dp,
        accentColor = accentColor,
        contentPadding = PaddingValues(15.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                        icon = methodIcon,
                        accent = accentColor,
                        size = 42.dp,
                        iconSize = 20.dp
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
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "BCP Redeemed",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "-${formatBcp(req.amountBcp)} BCP",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "Payout Value",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = String.format(Locale.US, "%s%.2f %s", currencySymbol, req.estimatedPayoutAmount, req.currencyCode),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldPrimary
                        )
                    }
                }
            }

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
                    text = "Ref: ${req.paymentReference}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (req.adminNote.isNotBlank()) {
                Text(
                    text = "Note: ${req.adminNote}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
