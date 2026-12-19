package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Web
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.AppConfigPayload
import com.example.data.model.CmsConfigPayload
import com.example.data.model.CmsFaqItem
import com.example.data.model.CmsPageConfig
import com.example.data.model.CustomCmsPage
import com.example.data.model.GiftVoucherOption
import com.example.data.model.WithdrawalSettingsPayload
import com.example.data.model.WithdrawalSystemStatus
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.Arena3dToggleRow
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.theme.AccentThemePreset
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.IndigoSkirt
import java.util.UUID

@Composable
fun AdminPaymentRailsEditor(
    settings: WithdrawalSettingsPayload,
    onSave: (WithdrawalSettingsPayload) -> Unit
) {
    var systemStatus by remember(settings) { mutableStateOf(settings.systemStatusEnum()) }
    var processingTimeText by remember(settings) {
        mutableStateOf(settings.processingTime.ifBlank { "24–48 hours" })
    }
    var inrRateText by remember(settings) { mutableStateOf(settings.bcpToInrRate.toString()) }
    var usdRateText by remember(settings) { mutableStateOf(settings.bcpToUsdRate.toString()) }
    var dailyEligibilityEnabled by remember(settings) { mutableStateOf(settings.dailyWithdrawalEligibilityEnabled) }
    var globalDailyCountText by remember(settings) { mutableStateOf(settings.dailyWithdrawalLimitCount.toString()) }
    var globalDailyBcpText by remember(settings) { mutableStateOf(settings.dailyWithdrawalLimitBcp.toString()) }
    var giftVouchers by remember(settings) {
        mutableStateOf(settings.resolvedGiftVouchers())
    }
    var editingVoucherId by remember { mutableStateOf<String?>(null) }
    var voucherBcpText by remember { mutableStateOf("") }
    var voucherInrText by remember { mutableStateOf("") }

    var rules by remember(settings) { mutableStateOf(settings.methods) }
    var selectedIdx by remember { mutableStateOf(0) }
    val current = rules.getOrNull(selectedIdx)

    val parsedInrRate = inrRateText.toDoubleOrNull() ?: 0.0
    val parsedUsdRate = usdRateText.toDoubleOrNull() ?: 0.0
    val parsedGlobalDailyCount = globalDailyCountText.toIntOrNull() ?: -1
    val parsedGlobalDailyBcp = globalDailyBcpText.toLongOrNull() ?: -1L
    val parsedVoucherBcp = voucherBcpText.toLongOrNull() ?: 0L
    val parsedVoucherInr = voucherInrText.toLongOrNull() ?: 0L
    val voucherDraftValid = parsedVoucherBcp in 1L..1_000_000L && parsedVoucherInr in 1L..100_000L

    Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Arena3dIconBadge(
                icon = Icons.Filled.AccountBalance,
                accent = MaterialTheme.colorScheme.primary,
                contentDescription = null
            )
            Spacer(Modifier.width(12.dp))
            SectionHeader(
                title = "Payouts, Processing & Gift Vouchers",
                subtitle = "Status, processing time, vouchers & payment rails",
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        Text("Withdrawal System Status", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WithdrawalSystemStatus.entries.forEach { st ->
                val pillColor = when (st) {
                    WithdrawalSystemStatus.ACTIVE -> EmeraldPrimary
                    WithdrawalSystemStatus.HOLD -> GoldAccent
                    WithdrawalSystemStatus.DEACTIVATED -> CoralDanger
                }
                Arena3dPillTab(
                    selected = systemStatus == st,
                    label = st.label,
                    selectedColor = pillColor,
                    selectedSecondaryColor = pillColor,
                    onClick = { systemStatus = st },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Arena3dTextField(
            value = processingTimeText,
            onValueChange = { processingTimeText = it },
            label = "Withdrawal Processing Time (e.g. 24–48 hours)",
            modifier = Modifier.testTag("admin_processing_time_input")
        )

        Spacer(Modifier.height(10.dp))
        Text("Global BCP Exchange Rates", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Arena3dTextField(
                value = inrRateText,
                onValueChange = { inrRateText = it },
                label = "INR / 1 BCP (₹)",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f)
            )
            Arena3dTextField(
                value = usdRateText,
                onValueChange = { usdRateText = it },
                label = "USD / 1 BCP ($)",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f)
            )
        }
        if (parsedUsdRate > 0.0) {
            val ptsPerDollar = (1.0 / parsedUsdRate).toLong()
            Text(
                text = "Binance/USD Rate: $ptsPerDollar Points = $1.00",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(Modifier.height(10.dp))
        Arena3dToggleRow(
            title = "Daily Withdrawal Eligibility",
            subtitle = "Allow users to submit withdrawals every day (UTC reset)",
            icon = Icons.Filled.EventAvailable,
            accentColor = if (dailyEligibilityEnabled) EmeraldPrimary else GoldAccent,
            checked = dailyEligibilityEnabled,
            onCheckedChange = { dailyEligibilityEnabled = it }
        )
        Spacer(Modifier.height(8.dp))
        val configuredGlobalLimit = globalDailyCountText.toIntOrNull() ?: 0
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Arena3dTextField(
                value = globalDailyCountText,
                onValueChange = { if (it.all(Char::isDigit)) globalDailyCountText = it },
                label = "Daily Total Withdrawal Count Limit (0 = Unlimited)",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .weight(1f)
                    .testTag("admin_daily_total_withdrawal_limit_input")
            )
            Arena3dTextField(
                value = globalDailyBcpText,
                onValueChange = { if (it.all(Char::isDigit)) globalDailyBcpText = it },
                label = "Daily Points Limit (0=∞)",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = (if (configuredGlobalLimit <= 0) {
                "Active limit: Unlimited/day across all methods (UTC). "
            } else {
                "Active limit: $configuredGlobalLimit/day across all methods (UTC). "
            }) +
                "Works independently alongside per-method daily limits. " +
                "REQUESTED, PENDING, UNDER_REVIEW, APPROVED, PAID, REJECTED, and FAILED count toward the UTC daily limit; " +
                "CANCELLED restores count once when cancelled on the same server UTC day.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Gift Voucher Denominations", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "Configure exact BCP = ₹ pairs (${giftVouchers.size} saved)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (editingVoucherId != null) {
                Arena3dCompactButton(
                    text = "Cancel",
                    filled = false,
                    onClick = {
                        editingVoucherId = null
                        voucherBcpText = ""
                        voucherInrText = ""
                    }
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            giftVouchers.forEach { voucher ->
                val isEditingThis = editingVoucherId == voucher.id
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = "${voucher.bcpAmount} BCP = ₹${voucher.inrAmount}",
                        containerColor = if (isEditingThis) GoldAccent.copy(alpha = 0.24f) else MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = if (isEditingThis) GoldAccent else MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Arena3dCompactButton(
                            text = "Edit",
                            icon = Icons.Filled.Edit,
                            filled = false,
                            onClick = {
                                editingVoucherId = voucher.id
                                voucherBcpText = voucher.bcpAmount.toString()
                                voucherInrText = voucher.inrAmount.toString()
                            }
                        )
                        if (giftVouchers.size > 1) {
                            IconButton(
                                onClick = {
                                    if (editingVoucherId == voucher.id) {
                                        editingVoucherId = null
                                        voucherBcpText = ""
                                        voucherInrText = ""
                                    }
                                    giftVouchers = giftVouchers.filterNot { it.id == voucher.id }
                                }
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete Gift Voucher", tint = CoralDanger)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Arena3dTextField(
                value = voucherBcpText,
                onValueChange = { voucherBcpText = it },
                label = "BCP (e.g. 100)",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
            Arena3dTextField(
                value = voucherInrText,
                onValueChange = { voucherInrText = it },
                label = "INR ₹ (e.g. 10)",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
            Arena3dCompactButton(
                text = if (editingVoucherId == null) "Add" else "Update",
                icon = if (editingVoucherId == null) Icons.Filled.Add else Icons.Filled.Edit,
                filled = true,
                enabled = voucherDraftValid,
                containerColor = EmeraldPrimary,
                contentColor = Color.White,
                onClick = {
                    val targetId = editingVoucherId ?: "gv_${parsedVoucherBcp}_${parsedVoucherInr}_${UUID.randomUUID().toString().take(4)}"
                    val draft = GiftVoucherOption(
                        id = targetId,
                        bcpAmount = parsedVoucherBcp,
                        inrAmount = parsedVoucherInr
                    )
                    giftVouchers = if (editingVoucherId != null) {
                        giftVouchers.map { if (it.id == editingVoucherId) draft else it }
                    } else {
                        (giftVouchers.filterNot { it.bcpAmount == parsedVoucherBcp && it.inrAmount == parsedVoucherInr } + draft)
                    }.sortedBy { it.bcpAmount }
                    editingVoucherId = null
                    voucherBcpText = ""
                    voucherInrText = ""
                },
                modifier = Modifier.testTag("admin_voucher_save_button")
            )
        }

        Spacer(Modifier.height(12.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            items(rules.indices.toList()) { idx ->
                val rule = rules[idx]
                Arena3dPillTab(
                    selected = idx == selectedIdx,
                    label = rule.method,
                    onClick = { selectedIdx = idx }
                )
            }
        }
        if (current != null) {
            var enabled by remember(selectedIdx, current) { mutableStateOf(current.enabled) }
            var displayNameText by remember(selectedIdx, current) { mutableStateOf(current.displayName) }
            var noteText by remember(selectedIdx, current) { mutableStateOf(current.complianceNote) }
            var feeText by remember(selectedIdx, current) { mutableStateOf(current.feePercent.toString()) }
            var fixedFeeText by remember(selectedIdx, current) { mutableStateOf(current.fixedFeeBcp.toString()) }
            var minText by remember(selectedIdx, current) { mutableStateOf(current.minBcp.toString()) }
            var maxText by remember(selectedIdx, current) { mutableStateOf(current.maxBcp.toString()) }
            var methodDailyCountText by remember(selectedIdx, current) { mutableStateOf(current.dailyLimitCount.toString()) }
            var methodDailyBcpText by remember(selectedIdx, current) { mutableStateOf(current.dailyLimitBcp.toString()) }

            val parsedFee = feeText.toDoubleOrNull() ?: -1.0
            val parsedFixedFee = fixedFeeText.toLongOrNull() ?: -1L
            val parsedMin = minText.toLongOrNull() ?: 0L
            val parsedMax = maxText.toLongOrNull() ?: 0L
            val parsedMethodDailyCount = methodDailyCountText.toIntOrNull() ?: -1
            val parsedMethodDailyBcp = methodDailyBcpText.toLongOrNull() ?: -1L
            val effectiveRate = if (current.currencyCode.equals("USD", true) || current.currencyCode.equals("USDT", true)) {
                parsedUsdRate
            } else {
                parsedInrRate
            }
            val validRail = displayNameText.trim().length >= 2 &&
                processingTimeText.trim().isNotBlank() &&
                parsedInrRate > 0.0 &&
                parsedUsdRate > 0.0 &&
                parsedGlobalDailyCount in 0..100 &&
                parsedGlobalDailyBcp >= 0L &&
                giftVouchers.isNotEmpty() &&
                parsedFee in 0.0..50.0 &&
                parsedFixedFee >= 0L &&
                parsedMin >= 10L &&
                parsedMax >= parsedMin &&
                parsedMethodDailyCount >= 0 &&
                parsedMethodDailyBcp >= 0L

            Spacer(Modifier.height(10.dp))
            Arena3dToggleRow(
                title = displayNameText.ifBlank { current.displayName },
                subtitle = noteText.ifBlank { current.complianceNote },
                icon = Icons.Filled.Payments,
                accentColor = if (enabled) EmeraldPrimary else MaterialTheme.colorScheme.primary,
                checked = enabled,
                onCheckedChange = { enabled = it }
            )

            Spacer(Modifier.height(10.dp))
            Arena3dTextField(
                value = displayNameText,
                onValueChange = { displayNameText = it },
                label = "Display Name"
            )
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(
                value = noteText,
                onValueChange = { noteText = it },
                label = "Payout Note"
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = feeText,
                    onValueChange = { feeText = it },
                    label = "Fee % (0-50)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = fixedFeeText,
                    onValueChange = { if (it.all(Char::isDigit)) fixedFeeText = it },
                    label = "Flat Fee (pts)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = minText,
                    onValueChange = { if (it.all(Char::isDigit)) minText = it },
                    label = "Min BCP (>=10)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = maxText,
                    onValueChange = { if (it.all(Char::isDigit)) maxText = it },
                    label = "Max BCP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = methodDailyCountText,
                    onValueChange = { if (it.all(Char::isDigit)) methodDailyCountText = it },
                    label = "Method Daily Count (0=Global)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = methodDailyBcpText,
                    onValueChange = { if (it.all(Char::isDigit)) methodDailyBcpText = it },
                    label = "Method Daily Pts (0=Global)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Save ${current.method} & Voucher Settings",
                enabled = validRail,
                onClick = {
                    val updated = rules.mapIndexed { idx, r ->
                        val syncedRate = if (r.currencyCode.equals("USD", true) || r.currencyCode.equals("USDT", true)) {
                            parsedUsdRate
                        } else {
                            parsedInrRate
                        }
                        if (idx == selectedIdx) {
                            r.copy(
                                displayName = displayNameText.trim().ifBlank { r.displayName },
                                enabled = enabled,
                                complianceNote = noteText.trim(),
                                exchangeRatePerBcp = effectiveRate,
                                feePercent = parsedFee,
                                fixedFeeBcp = parsedFixedFee,
                                minBcp = parsedMin,
                                maxBcp = parsedMax,
                                dailyLimitCount = parsedMethodDailyCount,
                                dailyLimitBcp = parsedMethodDailyBcp
                            )
                        } else {
                            r.copy(exchangeRatePerBcp = syncedRate)
                        }
                    }
                    rules = updated
                    val sortedVouchers = giftVouchers.sortedBy { it.bcpAmount }
                    onSave(
                        WithdrawalSettingsPayload(
                            withdrawalStatus = systemStatus.name,
                            processingTime = processingTimeText.trim().ifBlank { "24–48 hours" },
                            bcpToInrRate = parsedInrRate,
                            bcpToUsdRate = parsedUsdRate,
                            dailyWithdrawalLimitCount = parsedGlobalDailyCount,
                            dailyWithdrawalLimitBcp = parsedGlobalDailyBcp,
                            dailyWithdrawalEligibilityEnabled = dailyEligibilityEnabled,
                            giftVouchers = sortedVouchers,
                            giftCardDenominations = sortedVouchers.map { it.inrAmount }.distinct().sorted(),
                            methods = updated
                        )
                    )
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                skirtColor = BrandBlueSkirt,
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_rail_button")
            )
        }
    }
}

@Composable
fun AdminAppAndCmsSection(
    appConfig: AppConfigPayload,
    cmsConfig: CmsConfigPayload,
    onSaveAppConfig: (AppConfigPayload) -> Unit,
    onSaveCmsConfig: (CmsConfigPayload) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // 1. Global App Config & Maintenance Mode
        var maintenanceMode by remember(appConfig) { mutableStateOf(appConfig.maintenanceMode) }
        var maintenanceMsg by remember(appConfig) { mutableStateOf(appConfig.maintenanceMessage) }
        var accentPreset by remember(appConfig) { mutableStateOf(appConfig.accentThemePreset) }
        var checkinEn by remember(appConfig) { mutableStateOf(appConfig.checkinEnabled) }
        var scratchEn by remember(appConfig) { mutableStateOf(appConfig.scratchEnabled) }
        var spinEn by remember(appConfig) { mutableStateOf(appConfig.spinEnabled) }
        var tasksEn by remember(appConfig) { mutableStateOf(appConfig.tasksEnabled) }
        var adsEn by remember(appConfig) { mutableStateOf(appConfig.adsEnabled) }
        var withdrawalsEn by remember(appConfig) { mutableStateOf(appConfig.withdrawalsEnabled) }
        var ludoEn by remember(appConfig) { mutableStateOf(appConfig.ludoEnabled) }
        var referralsEn by remember(appConfig) { mutableStateOf(appConfig.referralsEnabled) }

        Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.Tune, accent = MaterialTheme.colorScheme.primary, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "App Config & Maintenance",
                    subtitle = "Feature toggles, maintenance mode & theme",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dToggleRow(
                title = "Maintenance Mode",
                subtitle = "Blocks users; Admins retain full access",
                icon = Icons.Filled.Build,
                accentColor = CoralDanger,
                checked = maintenanceMode,
                onCheckedChange = { maintenanceMode = it }
            )
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(
                value = maintenanceMsg,
                onValueChange = { maintenanceMsg = it },
                label = "Maintenance Banner Message",
                singleLine = false,
                minLines = 2
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.Palette, accent = IndigoAccent, size = 32.dp, iconSize = 17.dp)
                Spacer(Modifier.width(8.dp))
                Text("Accent Theme Preset", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AccentThemePreset.entries) { preset ->
                    Arena3dPillTab(
                        selected = accentPreset == preset.id,
                        label = preset.label,
                        onClick = { accentPreset = preset.id }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dToggleRow("Daily Check-In Enabled", checkinEn, { checkinEn = it }, icon = Icons.Filled.EventAvailable)
                Arena3dToggleRow("Scratch Card Enabled", scratchEn, { scratchEn = it }, icon = Icons.Filled.AutoAwesome)
                Arena3dToggleRow("Spin Wheel Enabled", spinEn, { spinEn = it }, icon = Icons.Filled.Casino)
                Arena3dToggleRow("Tasks Enabled", tasksEn, { tasksEn = it }, icon = Icons.Filled.TaskAlt)
                Arena3dToggleRow("Rewarded Ads Enabled", adsEn, { adsEn = it }, icon = Icons.Filled.PlayCircle)
                Arena3dToggleRow("Withdrawals Enabled", withdrawalsEn, { withdrawalsEn = it }, icon = Icons.Filled.Payments)
                Arena3dToggleRow("Game / Ludo Contests Enabled", ludoEn, { ludoEn = it }, icon = Icons.Filled.SportsEsports, accentColor = GamePointsTeal)
                Arena3dToggleRow("Referral Program Enabled", referralsEn, { referralsEn = it }, icon = Icons.Filled.CardGiftcard)
            }
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Save Global App Config",
                onClick = {
                    onSaveAppConfig(
                        AppConfigPayload(
                            maintenanceMode = maintenanceMode,
                            maintenanceMessage = maintenanceMsg.trim().ifBlank { "BCP Reward is undergoing scheduled upgrades." },
                            accentThemePreset = accentPreset,
                            checkinEnabled = checkinEn,
                            scratchEnabled = scratchEn,
                            spinEnabled = spinEn,
                            tasksEnabled = tasksEn,
                            adsEnabled = adsEn,
                            withdrawalsEnabled = withdrawalsEn,
                            ludoEnabled = ludoEn,
                            referralsEnabled = referralsEn
                        )
                    )
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                skirtColor = BrandBlueSkirt,
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_app_config_button")
            )
        }

        // 2. Built-In Pages & User Panel CMS
        var pagesState by remember(cmsConfig) {
            mutableStateOf(
                CmsConfigPayload.defaultPages().toMutableMap().apply {
                    cmsConfig.pages.forEach { (k, v) -> put(k, v) }
                }.toMap()
            )
        }
        var navOrderState by remember(cmsConfig) {
            mutableStateOf(
                cmsConfig.navOrder.ifEmpty { listOf("home", "earn", "ludo", "wallet", "profile") }
            )
        }
        var customPages by remember(cmsConfig) { mutableStateOf(cmsConfig.customPages) }
        var supportEmail by remember(cmsConfig) { mutableStateOf(cmsConfig.supportEmail) }
        var supportSubtitle by remember(cmsConfig) { mutableStateOf(cmsConfig.supportSubtitle) }
        var termsText by remember(cmsConfig) { mutableStateOf(cmsConfig.termsText) }
        var privacyText by remember(cmsConfig) { mutableStateOf(cmsConfig.privacyText) }
        var faqItems by remember(cmsConfig) { mutableStateOf(cmsConfig.faqItems) }

        fun saveAllCms(
            pages: Map<String, CmsPageConfig> = pagesState,
            custom: List<CustomCmsPage> = customPages,
            navOrder: List<String> = navOrderState
        ) {
            onSaveCmsConfig(
                cmsConfig.copy(
                    pages = pages,
                    customPages = custom,
                    navOrder = navOrder,
                    supportEmail = supportEmail.trim(),
                    supportSubtitle = supportSubtitle.trim(),
                    termsText = termsText.trim(),
                    privacyText = privacyText.trim(),
                    faqItems = faqItems
                )
            )
        }

        val pageKeys = remember { listOf("home", "earn", "tasks", "ludo", "wallet", "referral", "profile") }
        var selectedPageKey by remember { mutableStateOf("home") }
        val activePage = pagesState[selectedPageKey] ?: CmsPageConfig(pageKey = selectedPageKey, title = selectedPageKey)

        var pTitle by remember(selectedPageKey, activePage) { mutableStateOf(activePage.title) }
        var pHeading by remember(selectedPageKey, activePage) { mutableStateOf(activePage.heading) }
        var pDesc by remember(selectedPageKey, activePage) { mutableStateOf(activePage.description) }
        var pBtnLabel by remember(selectedPageKey, activePage) { mutableStateOf(activePage.buttonLabel) }
        var pBtnVisible by remember(selectedPageKey, activePage) { mutableStateOf(activePage.buttonVisible) }
        var pBannerTitle by remember(selectedPageKey, activePage) { mutableStateOf(activePage.bannerTitle) }
        var pBannerSub by remember(selectedPageKey, activePage) { mutableStateOf(activePage.bannerSubtitle) }
        var pEnabled by remember(selectedPageKey, activePage) { mutableStateOf(activePage.enabled) }

        Arena3dCard(accentColor = IndigoAccent, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.Web, accent = IndigoAccent, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "User Panel Page CMS",
                    subtitle = "Edit titles, headings, buttons & tab order",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text("Bottom Navigation Order", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(navOrderState.size) { index ->
                    val navKey = navOrderState[index]
                    Arena3dCard(
                        accentColor = IndigoAccent,
                        elevation = 2.dp,
                        cornerRadius = 12.dp,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (index > 0) {
                                IconButton(onClick = {
                                    val mutable = navOrderState.toMutableList()
                                    val moved = mutable.removeAt(index)
                                    mutable.add(index - 1, moved)
                                    navOrderState = mutable
                                }) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Move $navKey left")
                                }
                            }
                            Text(
                                text = (pagesState[navKey]?.title ?: navKey).ifBlank { navKey },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            if (index < navOrderState.lastIndex) {
                                IconButton(onClick = {
                                    val mutable = navOrderState.toMutableList()
                                    val moved = mutable.removeAt(index)
                                    mutable.add(index + 1, moved)
                                    navOrderState = mutable
                                }) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Move $navKey right")
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(pageKeys) { key ->
                    Arena3dPillTab(
                        selected = selectedPageKey == key,
                        label = (pagesState[key]?.title ?: key).ifBlank { key },
                        selectedColor = IndigoAccent,
                        selectedSecondaryColor = IndigoAccent,
                        onClick = { selectedPageKey = key }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Arena3dToggleRow("Screen Enabled", pEnabled, { pEnabled = it }, icon = Icons.Filled.PowerSettingsNew, accentColor = IndigoAccent)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(value = pTitle, onValueChange = { pTitle = it }, label = "Nav / Title", modifier = Modifier.weight(1f))
                Arena3dTextField(value = pBtnLabel, onValueChange = { pBtnLabel = it }, label = "CTA Button Label", modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = pHeading, onValueChange = { pHeading = it }, label = "Page Heading")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = pDesc, onValueChange = { pDesc = it }, label = "Description", singleLine = false, minLines = 2)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(value = pBannerTitle, onValueChange = { pBannerTitle = it }, label = "Banner Title", modifier = Modifier.weight(1f))
                Arena3dTextField(value = pBannerSub, onValueChange = { pBannerSub = it }, label = "Banner Subtitle", modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Arena3dToggleRow("Show Primary CTA Button", pBtnVisible, { pBtnVisible = it }, accentColor = IndigoAccent)
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Save ${selectedPageKey.uppercase()} CMS Page",
                onClick = {
                    val updatedMap = pagesState.toMutableMap()
                    updatedMap[selectedPageKey] = activePage.copy(
                        pageKey = selectedPageKey,
                        title = pTitle.trim().ifBlank { activePage.title },
                        heading = pHeading.trim(),
                        description = pDesc.trim(),
                        buttonLabel = pBtnLabel.trim(),
                        buttonVisible = pBtnVisible,
                        bannerTitle = pBannerTitle.trim(),
                        bannerSubtitle = pBannerSub.trim(),
                        enabled = pEnabled
                    )
                    pagesState = updatedMap
                    saveAllCms(pages = updatedMap)
                },
                containerColor = IndigoAccent,
                contentColor = Color.White,
                skirtColor = IndigoSkirt,
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_cms_page_button")
            )
        }

        // 3. Custom Pages CRUD
        var editCustomId by remember { mutableStateOf<String?>(null) }
        val editCustomItem = remember(editCustomId, customPages) { customPages.firstOrNull { it.id == editCustomId } }
        var cpTitle by remember(editCustomId, editCustomItem) { mutableStateOf(editCustomItem?.title ?: "") }
        var cpHeading by remember(editCustomId, editCustomItem) { mutableStateOf(editCustomItem?.heading ?: "") }
        var cpBody by remember(editCustomId, editCustomItem) { mutableStateOf(editCustomItem?.body ?: "") }
        var cpBtn by remember(editCustomId, editCustomItem) { mutableStateOf(editCustomItem?.buttonLabel ?: "Explore") }
        var cpRoute by remember(editCustomId, editCustomItem) { mutableStateOf(editCustomItem?.targetRoute ?: "earn") }
        var cpShowInNav by remember(editCustomId, editCustomItem) { mutableStateOf(editCustomItem?.showInNav ?: true) }

        Arena3dCard(accentColor = GoldAccent, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.Description, accent = GoldAccent, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = if (editCustomId == null) "Custom User Panel Pages (${customPages.size})" else "Edit Custom Page",
                    subtitle = "Create info, promo, or guide pages",
                    actionText = if (editCustomId != null) "Cancel" else null,
                    onActionClick = if (editCustomId != null) { { editCustomId = null } } else null,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(value = cpTitle, onValueChange = { cpTitle = it }, label = "Page Title", modifier = Modifier.weight(1f))
                Arena3dTextField(value = cpBtn, onValueChange = { cpBtn = it }, label = "Button Label", modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = cpHeading, onValueChange = { cpHeading = it }, label = "Hero Heading")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = cpBody, onValueChange = { cpBody = it }, label = "Page Content Body", singleLine = false, minLines = 3)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf("home", "earn", "tasks", "ludo", "wallet", "referral", "support")) { route ->
                    Arena3dPillTab(
                        selected = cpRoute == route,
                        label = "Route: $route",
                        selectedColor = GoldAccent,
                        selectedSecondaryColor = GoldAccent,
                        onClick = { cpRoute = route }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Arena3dToggleRow("Show Quick Card on Home Carousel", cpShowInNav, { cpShowInNav = it }, accentColor = GoldAccent)
            Spacer(Modifier.height(10.dp))
            Tactile3dButton(
                text = if (editCustomId == null) "Add & Publish Custom Page" else "Update Custom Page",
                enabled = cpTitle.trim().length >= 2 && cpBody.isNotBlank(),
                onClick = {
                    val draft = CustomCmsPage(
                        id = editCustomId ?: "cms_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                        title = cpTitle.trim(),
                        heading = cpHeading.trim().ifBlank { cpTitle.trim() },
                        body = cpBody.trim(),
                        buttonLabel = cpBtn.trim().ifBlank { "Explore" },
                        targetRoute = cpRoute,
                        showInNav = cpShowInNav,
                        enabled = true,
                        displayOrder = editCustomItem?.displayOrder ?: customPages.size
                    )
                    val updated = if (editCustomId == null) customPages + draft else customPages.map { if (it.id == editCustomId) draft else it }
                    customPages = updated
                    editCustomId = null
                    cpTitle = ""
                    cpHeading = ""
                    cpBody = ""
                    cpBtn = "Explore"
                    saveAllCms(custom = updated)
                },
                containerColor = GoldAccent,
                contentColor = Color.White,
                skirtColor = com.example.ui.theme.GoldSkirt,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            )
            if (customPages.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    customPages.forEach { cp ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cp.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("Target: ${cp.targetRoute} • ${if (cp.enabled) "Live" else "Hidden"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Arena3dCompactButton(text = "Edit", icon = Icons.Filled.Edit, filled = false, onClick = { editCustomId = cp.id })
                                Arena3dCompactButton(
                                    text = "Delete",
                                    icon = Icons.Filled.Delete,
                                    filled = false,
                                    containerColor = CoralDanger,
                                    onClick = {
                                        if (editCustomId == cp.id) editCustomId = null
                                        val updated = customPages.filterNot { it.id == cp.id }
                                        customPages = updated
                                        saveAllCms(custom = updated)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Support, FAQs & Legal Policies
        var newFaqQ by remember { mutableStateOf("") }
        var newFaqA by remember { mutableStateOf("") }

        Arena3dCard(accentColor = EmeraldPrimary, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.HelpOutline, accent = EmeraldPrimary, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Support, FAQs & Legal",
                    subtitle = "Synced to Profile & Support screens",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dTextField(value = supportEmail, onValueChange = { supportEmail = it }, label = "Support Email")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = supportSubtitle, onValueChange = { supportSubtitle = it }, label = "Support Subtitle", singleLine = false, minLines = 2)
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = termsText, onValueChange = { termsText = it }, label = "Terms of Service Copy", singleLine = false, minLines = 3)
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = privacyText, onValueChange = { privacyText = it }, label = "Privacy Policy Copy", singleLine = false, minLines = 3)

            Spacer(Modifier.height(10.dp))
            Text("FAQs (${faqItems.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            faqItems.forEach { faq ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(faq.question, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { faqItems = faqItems.filterNot { it.id == faq.id } }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete FAQ", tint = CoralDanger)
                    }
                }
            }
            Arena3dTextField(value = newFaqQ, onValueChange = { newFaqQ = it }, label = "New FAQ Question")
            Spacer(Modifier.height(6.dp))
            Arena3dTextField(value = newFaqA, onValueChange = { newFaqA = it }, label = "New FAQ Answer", singleLine = false, minLines = 2)
            Spacer(Modifier.height(6.dp))
            Arena3dCompactButton(
                text = "Add FAQ Item",
                icon = Icons.Filled.Add,
                filled = false,
                containerColor = EmeraldPrimary,
                onClick = {
                    if (newFaqQ.isNotBlank() && newFaqA.isNotBlank()) {
                        faqItems = faqItems + CmsFaqItem(
                            id = "faq_${UUID.randomUUID().toString().take(6)}",
                            question = newFaqQ.trim(),
                            answer = newFaqA.trim()
                        )
                        newFaqQ = ""
                        newFaqA = ""
                    }
                }
            )
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Save Support, FAQ & Legal",
                onClick = { saveAllCms() },
                containerColor = EmeraldPrimary,
                contentColor = Color.White,
                skirtColor = com.example.ui.theme.EmeraldSkirt,
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_cms_legal_button")
            )
        }
    }
}
