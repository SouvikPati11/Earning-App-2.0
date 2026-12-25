package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import com.example.data.model.EarningTask
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.DiamondCyan
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldDeepLight

/**
 * Moderation queue for user-created Task Marketplace items and YouTube Video Tasks.
 * Enforces manual Admin review before tasks go live and supports atomic unused-Diamond refunds.
 */
@Composable
fun AdminTaskModerationSection(
    tasks: List<EarningTask>,
    youtubeOnly: Boolean,
    inFlightActions: Set<String>,
    onModerate: (taskId: String, action: String, rejectionReason: String) -> Unit,
    onCloseAndRefund: (taskId: String, reason: String) -> Unit
) {
    var statusFilter by remember { mutableStateOf("ALL") }
    var rejectTarget by remember { mutableStateOf<EarningTask?>(null) }
    var rejectReason by remember { mutableStateOf("") }
    var closeTarget by remember { mutableStateOf<EarningTask?>(null) }
    var closeReason by remember { mutableStateOf("") }

    val baseList = remember(tasks, youtubeOnly) {
        if (youtubeOnly) {
            tasks.filter { it.isYoutubeTask || it.category.equals("YouTube Video", ignoreCase = true) }
        } else {
            tasks.filter { it.paidWithDiamonds || !it.moderationStatus.equals("", ignoreCase = true) }
        }
    }

    val filtered = remember(baseList, statusFilter) {
        if (statusFilter == "ALL") baseList
        else baseList.filter { it.moderationStatus.equals(statusFilter, ignoreCase = true) }
    }

    val pendingCount = remember(baseList) {
        baseList.count { it.moderationStatus.equals("PENDING_REVIEW", ignoreCase = true) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            title = if (youtubeOnly) {
                "YouTube Video Tasks (${baseList.size})"
            } else {
                "Task Marketplace Moderation ($pendingCount pending)"
            },
            subtitle = if (youtubeOnly) {
                "Official privacy-enhanced embeds only • 60s timer is never proof of a genuine view"
            } else {
                "Approve compliant tasks or reject/close to atomically refund unused Diamonds"
            }
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(listOf("ALL", "PENDING_REVIEW", "APPROVED", "REJECTED", "CLOSED")) { st ->
                Arena3dPillTab(
                    selected = statusFilter == st,
                    label = st.replace('_', ' '),
                    onClick = { statusFilter = st },
                    modifier = Modifier.testTag("admin_mod_filter_${st.lowercase()}")
                )
            }
        }

        if (filtered.isEmpty()) {
            EmptyStateCard(
                title = if (youtubeOnly) "No YouTube Tasks" else "No Tasks in Queue",
                message = if (youtubeOnly) {
                    "User-submitted and Admin YouTube Video tasks appear here."
                } else {
                    "No tasks match the selected moderation filter."
                }
            )
        } else {
            filtered.forEach { task ->
                val modStatus = task.moderationStatus.ifBlank { if (task.active) "APPROVED" else "CLOSED" }
                val busy = "mod_task_${task.id}" in inFlightActions || "close_task_${task.id}" in inFlightActions
                val statusColor = when (modStatus.uppercase()) {
                    "APPROVED" -> EmeraldPrimary
                    "REJECTED", "CLOSED" -> CoralDanger
                    else -> GoldDeepLight
                }
                val unusedBudget = task.unusedDiamondBudget()

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.40f)),
                    modifier = Modifier.fillMaxWidth().testTag("admin_mod_task_${task.id}")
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(task.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${task.category} • +${task.rewardBcp} BCP/claim • Creator: ${task.createdByUserId.ifBlank { "Admin" }.take(12)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                text = modStatus.replace('_', ' '),
                                containerColor = statusColor.copy(alpha = 0.14f),
                                contentColor = statusColor
                            )
                        }

                        if (task.description.isNotBlank()) {
                            Text(task.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        if (task.isYoutubeTask || task.resolvedYouTubeVideoId().isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                androidx.compose.material3.Icon(
                                    Icons.Filled.OndemandVideo,
                                    contentDescription = null,
                                    tint = CoralDanger
                                )
                                Text(
                                    text = "YouTube ID: ${task.resolvedYouTubeVideoId().ifBlank { "Invalid URL" }} • ${task.externalUrl}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (task.paidWithDiamonds || task.diamondBudgetLocked > 0L) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPill(
                                    text = "${task.completedParticipants}/${task.requiredParticipants} filled",
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                StatusPill(
                                    text = "Locked 💎${task.diamondBudgetLocked}",
                                    containerColor = DiamondCyan.copy(alpha = 0.12f),
                                    contentColor = DiamondCyan
                                )
                                if (task.diamondBudgetRefunded > 0L) {
                                    StatusPill(
                                        text = "Refunded 💎${task.diamondBudgetRefunded}",
                                        containerColor = GoldDeepLight.copy(alpha = 0.14f),
                                        contentColor = GoldDeepLight
                                    )
                                }
                            }
                        }

                        if (task.rejectionReason.isNotBlank()) {
                            Text(
                                text = "Reason: ${task.rejectionReason}",
                                style = MaterialTheme.typography.labelSmall,
                                color = CoralDanger
                            )
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (modStatus.equals("PENDING_REVIEW", ignoreCase = true) || modStatus.equals("REJECTED", ignoreCase = true)) {
                                item {
                                    Arena3dCompactButton(
                                        text = "Approve",
                                        icon = Icons.Filled.CheckCircle,
                                        filled = true,
                                        containerColor = EmeraldPrimary,
                                        enabled = !busy,
                                        onClick = { onModerate(task.id, "APPROVE", "") },
                                        modifier = Modifier.testTag("admin_mod_approve_${task.id}")
                                    )
                                }
                            }
                            if (!modStatus.equals("REJECTED", ignoreCase = true) && !modStatus.equals("CLOSED", ignoreCase = true)) {
                                item {
                                    Arena3dCompactButton(
                                        text = "Reject",
                                        icon = Icons.Filled.Close,
                                        filled = false,
                                        containerColor = CoralDanger,
                                        enabled = !busy,
                                        onClick = {
                                            rejectReason = ""
                                            rejectTarget = task
                                        },
                                        modifier = Modifier.testTag("admin_mod_reject_${task.id}")
                                    )
                                }
                            }
                            if (unusedBudget > 0L && !modStatus.equals("CLOSED", ignoreCase = true)) {
                                item {
                                    Arena3dCompactButton(
                                        text = "Close & Refund 💎$unusedBudget",
                                        icon = Icons.Filled.LockOpen,
                                        filled = false,
                                        containerColor = GoldDeepLight,
                                        enabled = !busy,
                                        onClick = {
                                            closeReason = ""
                                            closeTarget = task
                                        },
                                        modifier = Modifier.testTag("admin_mod_close_${task.id}")
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    rejectTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { rejectTarget = null },
            title = { Text("Reject Task") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Rejecting \"${target.title}\" pauses it and atomically refunds unused locked Diamonds to the creator.")
                    OutlinedTextField(
                        value = rejectReason,
                        onValueChange = { rejectReason = it },
                        label = { Text("Rejection reason *") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = rejectReason.trim().length >= 3,
                    onClick = {
                        onModerate(target.id, "REJECT", rejectReason.trim())
                        rejectTarget = null
                    }
                ) { Text("Reject & Refund", color = CoralDanger) }
            },
            dismissButton = {
                TextButton(onClick = { rejectTarget = null }) { Text("Cancel") }
            }
        )
    }

    closeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { closeTarget = null },
            title = { Text("Close Task & Refund Unused?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Closes \"${target.title}\" and refunds 💎${target.unusedDiamondBudget()} unused Diamonds back to the creator.")
                    OutlinedTextField(
                        value = closeReason,
                        onValueChange = { closeReason = it },
                        label = { Text("Close note (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCloseAndRefund(target.id, closeReason.trim())
                        closeTarget = null
                    }
                ) { Text("Close & Refund", color = GoldDeepLight) }
            },
            dismissButton = {
                TextButton(onClick = { closeTarget = null }) { Text("Cancel") }
            }
        )
    }
}
