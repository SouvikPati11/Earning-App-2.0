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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.model.ChampionMilestone
import com.example.data.remote.SaveChampionRequest
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.DiamondCyan
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private fun parseIsoDateMillis(raw: String, endOfDay: Boolean = false): Long {
    val clean = raw.trim()
    if (clean.isBlank()) return 0L
    return try {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
        val d = fmt.parse(clean) ?: return 0L
        if (endOfDay) d.time + (24L * 60L * 60L * 1000L - 1L) else d.time
    } catch (_: Exception) {
        0L
    }
}

private fun formatIsoDate(millis: Long): String {
    if (millis <= 0L) return ""
    return try {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        fmt.format(Date(millis))
    } catch (_: Exception) {
        ""
    }
}

/**
 * Admin CRUD management for multiple Champion Milestones.
 * Zero hardcoded example champions — all values are entered and saved server-side.
 */
@Composable
fun AdminChampionsSection(
    champions: List<ChampionMilestone>,
    inFlightActions: Set<String>,
    onSave: (SaveChampionRequest) -> Unit,
    onToggle: (id: String, active: Boolean) -> Unit,
    onDelete: (id: String) -> Unit
) {
    var editing by remember { mutableStateOf<ChampionMilestone?>(null) }
    var deleteConfirm by remember { mutableStateOf<ChampionMilestone?>(null) }

    var name by remember(editing?.id) { mutableStateOf(editing?.name ?: "") }
    var description by remember(editing?.id) { mutableStateOf(editing?.description ?: "") }
    var imageUrl by remember(editing?.id) { mutableStateOf(editing?.imageUrl ?: "") }
    var reqTaskBcpText by remember(editing?.id) { mutableStateOf((editing?.requiredTaskBcp ?: 0L).toString()) }
    var reqDiamondsText by remember(editing?.id) { mutableStateOf((editing?.requiredDiamonds ?: 0L).toString()) }
    var bonusBcpText by remember(editing?.id) { mutableStateOf((editing?.bonusBcp ?: 0L).takeIf { it > 0L }?.toString() ?: "") }
    var startDateText by remember(editing?.id) { mutableStateOf(formatIsoDate(editing?.startAtMillis ?: 0L)) }
    var endDateText by remember(editing?.id) { mutableStateOf(formatIsoDate(editing?.endAtMillis ?: 0L)) }
    var claimFrequency by remember(editing?.id) { mutableStateOf(editing?.claimFrequency?.ifBlank { "ONCE" } ?: "ONCE") }
    var eligibilityNote by remember(editing?.id) { mutableStateOf(editing?.eligibilityRuleNote ?: "") }
    var active by remember(editing?.id) { mutableStateOf(editing?.active ?: true) }
    var formError by remember(editing?.id) { mutableStateOf<String?>(null) }

    val isSaving = inFlightActions.any { it.startsWith("save_champ_") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Arena3dCard(
            cornerRadius = 20.dp,
            elevation = 2.dp,
            accentColor = EmeraldPrimary,
            contentPadding = PaddingValues(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeader(
                    title = if (editing == null) "Create Champion Milestone" else "Edit Champion: ${editing!!.name}",
                    subtitle = "Atomically redeems Diamonds and credits BCP bonus when eligible",
                    actionText = if (editing != null) "Cancel" else null,
                    onActionClick = if (editing != null) { { editing = null } } else null
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Champion Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_champion_name_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = imageUrl,
                    onValueChange = { imageUrl = it },
                    label = { Text("Image URL (https://..., optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = reqTaskBcpText,
                        onValueChange = { reqTaskBcpText = it.filter(Char::isDigit).take(7) },
                        label = { Text("Task BCP Goal") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = reqDiamondsText,
                        onValueChange = { reqDiamondsText = it.filter(Char::isDigit).take(7) },
                        label = { Text("Req. Diamonds") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = bonusBcpText,
                    onValueChange = { bonusBcpText = it.filter(Char::isDigit).take(7) },
                    label = { Text("BCP Bonus Reward *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_champion_bonus_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = startDateText,
                        onValueChange = { startDateText = it.take(10) },
                        label = { Text("Start (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endDateText,
                        onValueChange = { endDateText = it.take(10) },
                        label = { Text("End (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Claim Frequency", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("ONCE", "DAILY", "MONTHLY")) { freq ->
                        Arena3dPillTab(
                            selected = claimFrequency == freq,
                            label = freq,
                            onClick = { claimFrequency = freq },
                            modifier = Modifier.testTag("admin_champion_freq_${freq.lowercase()}")
                        )
                    }
                }

                OutlinedTextField(
                    value = eligibilityNote,
                    onValueChange = { eligibilityNote = it },
                    label = { Text("Eligibility Note (shown to users)") },
                    singleLine = false,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Active (visible to users)", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = active, onCheckedChange = { active = it })
                }

                if (formError != null) {
                    Text(formError!!, style = MaterialTheme.typography.bodySmall, color = CoralDanger)
                }

                Tactile3dButton(
                    text = if (isSaving) "Saving..." else if (editing == null) "Create Champion" else "Update Champion",
                    icon = if (editing == null) Icons.Filled.Add else Icons.Filled.Save,
                    enabled = !isSaving,
                    isLoading = isSaving,
                    containerColor = if (editing == null) EmeraldPrimary else MaterialTheme.colorScheme.primary,
                    skirtColor = if (editing == null) EmeraldSkirt else BrandBlueSkirt,
                    height = 48.dp,
                    modifier = Modifier.fillMaxWidth().testTag("admin_champion_save_button"),
                    onClick = {
                        val bonus = bonusBcpText.toLongOrNull() ?: 0L
                        val reqTask = reqTaskBcpText.toLongOrNull() ?: 0L
                        val reqDia = reqDiamondsText.toLongOrNull() ?: 0L
                        when {
                            name.trim().length < 2 -> formError = "Enter a Champion name (min 2 characters)."
                            bonus <= 0L -> formError = "Bonus BCP must be greater than 0."
                            else -> {
                                formError = null
                                onSave(
                                    SaveChampionRequest(
                                        id = editing?.id ?: "",
                                        name = name.trim(),
                                        description = description.trim(),
                                        imageUrl = imageUrl.trim(),
                                        requiredTaskBcp = reqTask,
                                        requiredDiamonds = reqDia,
                                        bonusBcp = bonus,
                                        startAtMillis = parseIsoDateMillis(startDateText, endOfDay = false),
                                        endAtMillis = parseIsoDateMillis(endDateText, endOfDay = true),
                                        active = active,
                                        claimFrequency = claimFrequency,
                                        eligibilityRuleNote = eligibilityNote.trim()
                                    )
                                )
                                editing = null
                                name = ""
                                description = ""
                                imageUrl = ""
                                reqTaskBcpText = "0"
                                reqDiamondsText = "0"
                                bonusBcpText = ""
                                startDateText = ""
                                endDateText = ""
                                claimFrequency = "ONCE"
                                eligibilityNote = ""
                                active = true
                            }
                        }
                    }
                )
            }
        }

        SectionHeader(
            title = "Configured Champions (${champions.size})",
            subtitle = "Toggle visibility, edit milestones, or delete"
        )

        if (champions.isEmpty()) {
            EmptyStateCard(
                title = "No Champions Configured",
                message = "Create your first Champion milestone above. No example values are hardcoded."
            )
        } else {
            champions.forEach { ch ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (ch.active) EmeraldPrimary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().testTag("admin_champion_card_${ch.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                androidx.compose.material3.Icon(
                                    Icons.Filled.EmojiEvents,
                                    contentDescription = null,
                                    tint = if (ch.active) EmeraldPrimary else MaterialTheme.colorScheme.outline
                                )
                                Column {
                                    Text(ch.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "${ch.claimFrequency} • +${ch.bonusBcp} BCP bonus",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmeraldPrimary
                                    )
                                }
                            }
                            Switch(
                                checked = ch.active,
                                onCheckedChange = { onToggle(ch.id, it) },
                                modifier = Modifier.testTag("admin_champion_toggle_${ch.id}")
                            )
                        }
                        if (ch.description.isNotBlank()) {
                            Text(ch.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(
                                text = "Task BCP: ${ch.requiredTaskBcp}",
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            StatusPill(
                                text = "💎 ${ch.requiredDiamonds}",
                                containerColor = DiamondCyan.copy(alpha = 0.14f),
                                contentColor = DiamondCyan
                            )
                        }
                        if (ch.startAtMillis > 0L || ch.endAtMillis > 0L) {
                            Text(
                                text = "Window: ${formatIsoDate(ch.startAtMillis).ifBlank { "Open" }} → ${formatIsoDate(ch.endAtMillis).ifBlank { "Ongoing" }} (UTC)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Arena3dCompactButton(
                                text = "Edit",
                                icon = Icons.Filled.Edit,
                                filled = false,
                                onClick = { editing = ch }
                            )
                            Spacer(Modifier.width(2.dp))
                            Arena3dCompactButton(
                                text = "Delete",
                                icon = Icons.Filled.Delete,
                                filled = false,
                                containerColor = CoralDanger,
                                onClick = { deleteConfirm = ch }
                            )
                        }
                    }
                }
            }
        }
    }

    deleteConfirm?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirm = null },
            title = { Text("Delete Champion?") },
            text = { Text("Delete \"${target.name}\"? Existing claim history remains preserved in the ledger.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(target.id)
                    deleteConfirm = null
                }) { Text("Delete", color = CoralDanger) }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirm = null }) { Text("Cancel") }
            }
        )
    }
}
