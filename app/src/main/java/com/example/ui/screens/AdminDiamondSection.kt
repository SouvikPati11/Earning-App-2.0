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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import com.example.data.model.DiamondConfigPayload
import com.example.data.model.DiamondLedgerEntry
import com.example.data.model.DiamondWallet
import com.example.data.model.UserProfile
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.DiamondCyan
import com.example.ui.theme.DiamondSkirt
import com.example.ui.theme.GoldDeepLight

/**
 * Independent Admin Diamond Management section rendered inside AdminPanelScreen's LazyColumn.
 * Displays Diamond-only issuance/spend/balance totals, config toggles,
 * per-placement reward settings, task fee, user balances, and Diamond ledger history.
 * Completely isolated from BCP reports and withdrawal flows.
 */
@Composable
fun AdminDiamondSection(
    config: DiamondConfigPayload,
    diamondWallets: Map<String, DiamondWallet>,
    diamondLedger: List<DiamondLedgerEntry>,
    users: List<UserProfile>,
    isSaving: Boolean,
    onSaveConfig: (DiamondConfigPayload) -> Unit
) {
    var taskFeeText by remember { mutableStateOf(config.taskCreationFeeDiamonds.toString()) }
    var conversionEnabled by remember { mutableStateOf(config.conversionEnabled) }
    var conversionRateText by remember { mutableStateOf(config.conversionRateDiamondsPerBcp.toString()) }
    var minConvertText by remember { mutableStateOf(config.minConversionBcp.toString()) }
    var maxConvertText by remember { mutableStateOf(config.maxConversionBcp.toString()) }
    var subTab by remember { mutableStateOf("CONFIG") }
    val placementDrafts = remember { mutableStateMapOf<String, String>() }

    LaunchedEffect(config) {
        taskFeeText = config.taskCreationFeeDiamonds.toString()
        conversionEnabled = config.conversionEnabled
        conversionRateText = config.conversionRateDiamondsPerBcp.toString()
        minConvertText = config.minConversionBcp.toString()
        maxConvertText = config.maxConversionBcp.toString()
        DiamondConfigPayload.eligiblePlacements.forEach { meta ->
            val current = config.rewardByPlacement[meta.key] ?: 0L
            placementDrafts[meta.key] = (if (current > 0L) current else meta.defaultReward).toString()
        }
    }

    val totalIssued = remember(diamondWallets) { diamondWallets.values.sumOf { it.totalEarned.coerceAtLeast(0L) } }
    val totalSpent = remember(diamondWallets) { diamondWallets.values.sumOf { it.totalSpent.coerceAtLeast(0L) } }
    val totalOutstanding = remember(diamondWallets) { diamondWallets.values.sumOf { it.safeBalance() } }
    val totalRefunded = remember(diamondWallets) { diamondWallets.values.sumOf { it.totalRefunded.coerceAtLeast(0L) } }
    val usersById = remember(users) { users.associateBy { it.userId.ifBlank { it.id } } }
    val sortedWallets = remember(diamondWallets) {
        diamondWallets.values.sortedByDescending { it.safeBalance() }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Overview Metrics Card
        Arena3dCard(
            cornerRadius = 20.dp,
            elevation = 2.dp,
            accentColor = DiamondCyan,
            contentPadding = PaddingValues(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "💎 Diamond Economy (Non-Withdrawable)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = DiamondCyan
                )
                Text(
                    text = "Task creation utility currency • Completely separate from BCP Points & withdrawals",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DiamondStatTile("Issued", totalIssued, Modifier.weight(1f))
                    DiamondStatTile("Spent", totalSpent, Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DiamondStatTile("Outstanding", totalOutstanding, Modifier.weight(1f))
                    DiamondStatTile("Refunded", totalRefunded, Modifier.weight(1f))
                }
            }
        }

        // Sub-tabs
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Arena3dPillTab(
                selected = subTab == "CONFIG",
                label = "Settings",
                onClick = { subTab = "CONFIG" },
                modifier = Modifier.testTag("admin_diamond_tab_config")
            )
            Arena3dPillTab(
                selected = subTab == "USERS",
                label = "Users (${sortedWallets.size})",
                onClick = { subTab = "USERS" },
                modifier = Modifier.testTag("admin_diamond_tab_users")
            )
            Arena3dPillTab(
                selected = subTab == "LEDGER",
                label = "Ledger (${diamondLedger.size})",
                onClick = { subTab = "LEDGER" },
                modifier = Modifier.testTag("admin_diamond_tab_ledger")
            )
        }

        when (subTab) {
            "CONFIG" -> {
                Arena3dCard(
                    cornerRadius = 18.dp,
                    elevation = 1.dp,
                    accentColor = DiamondCyan,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Verified rewarded ads automatically credit both BCP Points and the configured Diamond bonus below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        HorizontalDivider()

                        OutlinedTextField(
                            value = taskFeeText,
                            onValueChange = { taskFeeText = it.filter { c -> c.isDigit() }.take(6) },
                            label = { Text("Task Creation Fee (Diamonds)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("admin_diamond_task_fee_input")
                        )

                        HorizontalDivider()

                        Text(
                            "Per-Placement Diamond Rewards (Verified Rewarded Ads Only)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )

                        DiamondConfigPayload.eligiblePlacements.forEach { meta ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = meta.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = meta.key,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedTextField(
                                    value = placementDrafts[meta.key] ?: meta.defaultReward.toString(),
                                    onValueChange = { raw ->
                                        placementDrafts[meta.key] = raw.filter { c -> c.isDigit() }.take(5)
                                    },
                                    label = { Text("💎") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier
                                        .width(104.dp)
                                        .testTag("admin_diamond_reward_${meta.key}")
                                )
                            }
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "One-Way BCP → Diamond Conversion",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    "Diamonds can NEVER convert back into BCP",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = conversionEnabled,
                                onCheckedChange = { conversionEnabled = it },
                                modifier = Modifier.testTag("admin_diamond_convert_switch")
                            )
                        }

                        OutlinedTextField(
                            value = conversionRateText,
                            onValueChange = { raw ->
                                conversionRateText = raw.filter { it.isDigit() || it == '.' }.take(8)
                            },
                            label = { Text("Rate (Diamonds per 1 BCP)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("admin_diamond_convert_rate_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = minConvertText,
                                onValueChange = { minConvertText = it.filter(Char::isDigit).take(6) },
                                label = { Text("Min BCP") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("admin_diamond_convert_min_input")
                            )
                            OutlinedTextField(
                                value = maxConvertText,
                                onValueChange = { maxConvertText = it.filter(Char::isDigit).take(7) },
                                label = { Text("Max BCP") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("admin_diamond_convert_max_input")
                            )
                        }

                        Tactile3dButton(
                            text = if (isSaving) "Saving..." else "Save Diamond Settings",
                            icon = Icons.Filled.Save,
                            enabled = !isSaving,
                            isLoading = isSaving,
                            containerColor = DiamondCyan,
                            skirtColor = DiamondSkirt,
                            height = 48.dp,
                            modifier = Modifier.fillMaxWidth().testTag("admin_diamond_save_button"),
                            onClick = {
                                val fee = taskFeeText.toLongOrNull()?.coerceIn(1L, 100_000L)
                                    ?: config.taskCreationFeeDiamonds
                                val rate = (conversionRateText.toDoubleOrNull() ?: config.conversionRateDiamondsPerBcp).coerceIn(0.1, 1000.0)
                                val minBcp = (minConvertText.toLongOrNull() ?: config.minConversionBcp).coerceAtLeast(1L)
                                val maxBcp = (maxConvertText.toLongOrNull() ?: config.maxConversionBcp).coerceAtLeast(minBcp)
                                val map = DiamondConfigPayload.eligiblePlacements.associate { meta ->
                                    val parsed = placementDrafts[meta.key]?.toLongOrNull() ?: 0L
                                    val v = (if (parsed > 0L) parsed else meta.defaultReward).coerceIn(1L, 10_000L)
                                    meta.key to v
                                }
                                onSaveConfig(
                                    config.copy(
                                        enabled = true,
                                        taskCreationFeeDiamonds = fee,
                                        conversionEnabled = conversionEnabled,
                                        conversionRateDiamondsPerBcp = rate,
                                        minConversionBcp = minBcp,
                                        maxConversionBcp = maxBcp,
                                        rewardByPlacement = map
                                    )
                                )
                            }
                        )
                    }
                }
            }

            "USERS" -> {
                if (sortedWallets.isEmpty()) {
                    Text(
                        "No user Diamond wallets yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    sortedWallets.forEach { dw ->
                        val uid = dw.userId.ifBlank { dw.id }
                        val profile = usersById[uid]
                        Arena3dCard(
                            cornerRadius = 16.dp,
                            elevation = 0.dp,
                            accentColor = DiamondCyan,
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = profile?.displayName?.ifBlank { uid } ?: uid,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Earned ${dw.totalEarned} • Spent ${dw.totalSpent} • Refunded ${dw.totalRefunded}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                StatusPill(
                                    text = "💎 ${dw.safeBalance()}",
                                    containerColor = DiamondCyan.copy(alpha = 0.14f),
                                    contentColor = DiamondCyan
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                if (diamondLedger.isEmpty()) {
                    Text(
                        "No Diamond transactions recorded yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    diamondLedger.take(150).forEach { entry ->
                        val isCredit = entry.type == "CREDIT" || entry.type == "REFUND"
                        val accent = when (entry.type) {
                            "DEBIT" -> CoralDanger
                            "REFUND" -> GoldDeepLight
                            else -> DiamondCyan
                        }
                        val profile = usersById[entry.userId]
                        Arena3dCard(
                            cornerRadius = 16.dp,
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
                                        text = "${profile?.displayName?.ifBlank { entry.userId } ?: entry.userId} • ${entry.type} • ${entry.source} • ${formatTimestamp(entry.createdAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    StatusPill(
                                        text = "${if (isCredit) "+" else "-"}${entry.amount} 💎",
                                        containerColor = accent.copy(alpha = 0.14f),
                                        contentColor = accent
                                    )
                                    Spacer(Modifier.height(2.dp))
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
            }
        }
    }
}

@Composable
private fun DiamondStatTile(
    label: String,
    value: Long,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = DiamondCyan.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, DiamondCyan.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "💎 $value",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = DiamondCyan
            )
        }
    }
}
