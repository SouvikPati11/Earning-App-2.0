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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import com.example.data.model.TaskCategoriesConfigPayload
import com.example.data.model.TaskCategoryConfig
import com.example.ui.components.Arena3dCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.TaskCategoryVisuals
import com.example.ui.theme.DiamondCyan
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt

@Composable
fun AdminTaskCategoriesSection(
    config: TaskCategoriesConfigPayload,
    saving: Boolean,
    onSave: (TaskCategoriesConfigPayload) -> Unit
) {
    val normalized = remember(config) { config.normalized() }
    var draft by remember(normalized) { mutableStateOf(normalized.categories) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(normalized) {
        draft = normalized.categories
    }

    Arena3dCard(accentColor = DiamondCyan, contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Filled.Category,
                contentDescription = null,
                tint = DiamondCyan,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Task Category Rewards & Proof Rules",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Users cannot override Diamond rewards or proof types. All settings are enforced server-side.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            draft.forEachIndexed { idx, cat ->
                val visual = TaskCategoryVisuals.forCategory(cat.key)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                    border = BorderStroke(
                        1.dp,
                        if (cat.enabled) visual.tint.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("admin_category_card_${cat.key}")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = visual.tint.copy(alpha = 0.14f),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    visual.icon,
                                    contentDescription = cat.name,
                                    tint = visual.tint,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    cat.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                StatusPill(
                                    text = cat.displayProofLabel(),
                                    containerColor = visual.tint.copy(alpha = 0.12f),
                                    contentColor = visual.tint
                                )
                            }
                            Switch(
                                checked = cat.enabled,
                                onCheckedChange = { checked ->
                                    draft = draft.toMutableList().also {
                                        it[idx] = cat.copy(enabled = checked)
                                    }
                                },
                                modifier = Modifier.testTag("admin_category_switch_${cat.key}")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = cat.diamondRewardPerParticipant.toString(),
                                onValueChange = { raw ->
                                    val num = raw.filter { it.isDigit() }.take(5).toLongOrNull() ?: 0L
                                    draft = draft.toMutableList().also {
                                        it[idx] = cat.copy(diamondRewardPerParticipant = num)
                                    }
                                    errorMsg = null
                                },
                                label = { Text("Diamonds") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f).testTag("admin_category_dia_${cat.key}")
                            )
                            OutlinedTextField(
                                value = cat.rewardBcp.toString(),
                                onValueChange = { raw ->
                                    val num = raw.filter { it.isDigit() }.take(3).toLongOrNull() ?: 0L
                                    draft = draft.toMutableList().also {
                                        it[idx] = cat.copy(rewardBcp = num)
                                    }
                                    errorMsg = null
                                },
                                label = { Text("BCP Reward") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f).testTag("admin_category_bcp_${cat.key}")
                            )
                            if (cat.isAutoView()) {
                                OutlinedTextField(
                                    value = (if (cat.autoViewSeconds <= 0) 60 else cat.autoViewSeconds).toString(),
                                    onValueChange = { raw ->
                                        val sec = raw.filter { it.isDigit() }.take(3).toIntOrNull() ?: 60
                                        draft = draft.toMutableList().also {
                                            it[idx] = cat.copy(autoViewSeconds = sec)
                                        }
                                        errorMsg = null
                                    },
                                    label = { Text("View Secs") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f).testTag("admin_category_secs_${cat.key}")
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!errorMsg.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                errorMsg.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        Spacer(Modifier.height(12.dp))
        Tactile3dButton(
            text = if (saving) "Saving Categories..." else "Save Category Settings",
            icon = Icons.Filled.Save,
            isLoading = saving,
            enabled = !saving,
            containerColor = EmeraldPrimary,
            skirtColor = EmeraldSkirt,
            height = 48.dp,
            modifier = Modifier.fillMaxWidth().testTag("admin_save_categories_button"),
            onClick = {
                val invalid = draft.firstOrNull {
                    it.diamondRewardPerParticipant !in 1L..10_000L ||
                        it.rewardBcp !in 1L..500L ||
                        (it.isAutoView() && it.autoViewSeconds !in 15..600)
                }
                if (invalid != null) {
                    errorMsg = "Check ${invalid.name}: Diamonds (1-10000), BCP (1-500), View secs (15-600)."
                } else {
                    errorMsg = null
                    onSave(TaskCategoriesConfigPayload(categories = draft).normalized())
                }
            }
        )
    }
}
