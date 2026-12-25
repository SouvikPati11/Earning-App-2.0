package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.FixedWithdrawalAmountOption
import com.example.data.model.WithdrawalEligibilityRules
import com.example.data.model.WithdrawalSettingsPayload
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.SectionHeader
import com.example.ui.components.Tactile3dButton
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt

/**
 * Admin configuration section for fixed withdrawal amount boxes,
 * daily platform withdrawal budget, per-user daily limits, and task/Diamond eligibility rules.
 */
@Composable
fun AdminWithdrawalRulesSection(
    settings: WithdrawalSettingsPayload,
    onSave: (WithdrawalSettingsPayload) -> Unit
) {
    var requireFixed by remember { mutableStateOf(settings.requireFixedAmountSelection) }
    var platformBudgetText by remember { mutableStateOf(settings.dailyTotalWithdrawalBudgetBcp.toString()) }
    var perUserDailyCountText by remember { mutableStateOf(settings.dailyWithdrawalLimitCount.toString()) }

    var eligEnabled by remember { mutableStateOf(settings.eligibilityRules.enabled) }
    var eligPeriod by remember { mutableStateOf(settings.eligibilityRules.periodMode.ifBlank { "DAILY" }) }
    var reqTaskBcpText by remember { mutableStateOf(settings.eligibilityRules.requiredTaskBcp.toString()) }
    var reqDiaEarnedText by remember { mutableStateOf(settings.eligibilityRules.requiredDiamondsEarned.toString()) }
    var manualApproval by remember { mutableStateOf(settings.eligibilityRules.manualAdminApprovalRequired) }

    val amountBoxes = remember { mutableStateListOf<FixedWithdrawalAmountOption>() }
    var newBoxAmountText by remember { mutableStateOf("") }
    var newBoxLabelText by remember { mutableStateOf("") }

    LaunchedEffect(settings) {
        requireFixed = settings.requireFixedAmountSelection
        platformBudgetText = settings.dailyTotalWithdrawalBudgetBcp.toString()
        perUserDailyCountText = settings.dailyWithdrawalLimitCount.toString()
        eligEnabled = settings.eligibilityRules.enabled
        eligPeriod = settings.eligibilityRules.periodMode.ifBlank { "DAILY" }
        reqTaskBcpText = settings.eligibilityRules.requiredTaskBcp.toString()
        reqDiaEarnedText = settings.eligibilityRules.requiredDiamondsEarned.toString()
        manualApproval = settings.eligibilityRules.manualAdminApprovalRequired
        amountBoxes.clear()
        amountBoxes.addAll(settings.fixedWithdrawalAmounts)
    }

    Arena3dCard(
        cornerRadius = 20.dp,
        elevation = 2.dp,
        accentColor = EmeraldPrimary,
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionHeader(
                title = "Withdrawal Boxes, Budget & Eligibility",
                subtitle = "Enforced atomically by the server on every withdrawal request"
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = platformBudgetText,
                    onValueChange = { platformBudgetText = it.filter(Char::isDigit).take(9) },
                    label = { Text("Daily Platform Budget (BCP, 0=Unl.)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("admin_wd_platform_budget_input")
                )
                OutlinedTextField(
                    value = perUserDailyCountText,
                    onValueChange = { perUserDailyCountText = it.filter(Char::isDigit).take(3) },
                    label = { Text("User Daily Limit") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(0.75f).testTag("admin_wd_user_daily_input")
                )
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Require Fixed Amount Boxes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("When ON, users pick one enabled box instead of typing any amount", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = requireFixed,
                    onCheckedChange = { requireFixed = it },
                    modifier = Modifier.testTag("admin_wd_require_fixed_switch")
                )
            }

            amountBoxes.forEachIndexed { idx, opt ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${opt.amountBcp} BCP", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            if (opt.label.isNotBlank()) {
                                Text(opt.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = opt.enabled,
                                onCheckedChange = { checked ->
                                    amountBoxes[idx] = opt.copy(enabled = checked)
                                }
                            )
                            IconButton(
                                onClick = { amountBoxes.removeAt(idx) },
                                modifier = Modifier.testTag("admin_wd_remove_box_${opt.amountBcp}")
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Remove amount box", tint = CoralDanger)
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newBoxAmountText,
                    onValueChange = { newBoxAmountText = it.filter(Char::isDigit).take(7) },
                    label = { Text("Box BCP") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(0.8f).testTag("admin_wd_new_box_amount")
                )
                OutlinedTextField(
                    value = newBoxLabelText,
                    onValueChange = { newBoxLabelText = it.take(24) },
                    label = { Text("Label (opt.)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Arena3dCompactButton(
                    text = "Add",
                    icon = Icons.Filled.Add,
                    filled = true,
                    containerColor = EmeraldPrimary,
                    onClick = {
                        val amt = newBoxAmountText.toLongOrNull() ?: 0L
                        if (amt > 0L && amountBoxes.none { it.amountBcp == amt }) {
                            amountBoxes.add(
                                FixedWithdrawalAmountOption(
                                    amountBcp = amt,
                                    label = newBoxLabelText.trim().ifBlank { "$amt BCP" },
                                    enabled = true
                                )
                            )
                            amountBoxes.sortBy { it.amountBcp }
                            newBoxAmountText = ""
                            newBoxLabelText = ""
                        }
                    },
                    modifier = Modifier.testTag("admin_wd_add_box_button")
                )
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Eligibility Requirements", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("Require task BCP & Diamond earnings before withdrawal unlocks", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = eligEnabled,
                    onCheckedChange = { eligEnabled = it },
                    modifier = Modifier.testTag("admin_wd_elig_switch")
                )
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("DAILY", "LAST_7_DAYS", "LAST_30_DAYS", "LIFETIME")) { period ->
                    Arena3dPillTab(
                        selected = eligPeriod == period,
                        label = period.replace('_', ' '),
                        onClick = { eligPeriod = period },
                        modifier = Modifier.testTag("admin_wd_period_${period.lowercase()}")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = reqTaskBcpText,
                    onValueChange = { reqTaskBcpText = it.filter(Char::isDigit).take(7) },
                    label = { Text("Min Task BCP") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = reqDiaEarnedText,
                    onValueChange = { reqDiaEarnedText = it.filter(Char::isDigit).take(7) },
                    label = { Text("Min Diamonds Earned") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Require manual Admin payout approval", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = manualApproval, onCheckedChange = { manualApproval = it })
            }

            Spacer(Modifier.height(2.dp))
            Tactile3dButton(
                text = "Save Withdrawal Rules",
                icon = Icons.Filled.Save,
                containerColor = EmeraldPrimary,
                skirtColor = EmeraldSkirt,
                height = 48.dp,
                modifier = Modifier.fillMaxWidth().testTag("admin_wd_rules_save_button"),
                onClick = {
                    onSave(
                        settings.copy(
                            dailyTotalWithdrawalBudgetBcp = platformBudgetText.toLongOrNull() ?: 0L,
                            dailyWithdrawalLimitCount = perUserDailyCountText.toIntOrNull() ?: settings.dailyWithdrawalLimitCount,
                            requireFixedAmountSelection = requireFixed,
                            fixedWithdrawalAmounts = amountBoxes.toList().sortedBy { it.amountBcp },
                            eligibilityRules = WithdrawalEligibilityRules(
                                enabled = eligEnabled,
                                periodMode = eligPeriod,
                                requiredTaskBcp = reqTaskBcpText.toLongOrNull() ?: 0L,
                                requiredDiamondsEarned = reqDiaEarnedText.toLongOrNull() ?: 0L,
                                manualAdminApprovalRequired = manualApproval
                            )
                        )
                    )
                }
            )
        }
    }
}
