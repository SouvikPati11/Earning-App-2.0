package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.UiState
import com.example.data.model.EarningTask
import com.example.data.model.SubmissionStatus
import com.example.data.model.TaskSubmission
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.ShimmerPlaceholder
import com.example.ui.components.StatusPill
import com.example.ui.components.formatTimestamp

private enum class TaskFilter(val label: String) {
    AVAILABLE("Available"),
    PENDING("Pending"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    ALL_HISTORY("All Submissions")
}

@Composable
fun TasksScreen(
    tasksState: UiState<List<EarningTask>>,
    submissions: List<TaskSubmission>,
    onSubmitTask: (EarningTask, String, String, String, () -> Unit) -> Unit
) {
    var selectedFilter by remember { mutableStateOf(TaskFilter.AVAILABLE) }
    var activeTask by remember { mutableStateOf<EarningTask?>(null) }
    val uriHandler = LocalUriHandler.current

    val tasks = (tasksState as? UiState.Success)?.data ?: emptyList()
    val filteredSubmissions = when (selectedFilter) {
        TaskFilter.PENDING -> submissions.filter { it.status == SubmissionStatus.PENDING.name }
        TaskFilter.APPROVED -> submissions.filter { it.status == SubmissionStatus.APPROVED.name }
        TaskFilter.REJECTED -> submissions.filter { it.status == SubmissionStatus.REJECTED.name }
        TaskFilter.ALL_HISTORY -> submissions
        TaskFilter.AVAILABLE -> emptyList()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(
                title = "Tasks & Missions",
                subtitle = "Verified tasks reward withdrawal-eligible BCP"
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(TaskFilter.entries) { filter ->
                    val count = when (filter) {
                        TaskFilter.AVAILABLE -> tasks.size
                        TaskFilter.PENDING -> submissions.count { it.status == SubmissionStatus.PENDING.name }
                        TaskFilter.APPROVED -> submissions.count { it.status == SubmissionStatus.APPROVED.name }
                        TaskFilter.REJECTED -> submissions.count { it.status == SubmissionStatus.REJECTED.name }
                        TaskFilter.ALL_HISTORY -> submissions.size
                    }
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text("${filter.label} ($count)") },
                        modifier = Modifier.testTag("tasks_filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        if (selectedFilter == TaskFilter.AVAILABLE) {
            if (tasksState is UiState.Loading) {
                items(3) { ShimmerPlaceholder(height = 120.dp) }
            } else if (tasks.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No Active Tasks",
                        message = "Admins can create sponsored tasks in the Admin Panel. Approved submissions credit your BCP Wallet automatically."
                    )
                }
            } else {
                items(tasks, key = { it.id }) { task ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(18.dp),
                        tonalElevation = 2.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { activeTask = task }
                            .testTag("task_card_${task.id}")
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(
                                    text = task.category,
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                StatusPill(
                                    text = "+${task.rewardBcp} BCP",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(task.title, style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = task.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (task.withdrawableEligible) "Withdrawal Eligible" else "In-App Bonus",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Button(
                                    onClick = { activeTask = task },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("View & Submit")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (filteredSubmissions.isEmpty()) {
                item {
                    EmptyStateCard(
                        title = "No ${selectedFilter.label} Submissions",
                        message = "Complete available tasks to track review progress, approvals, or feedback here."
                    )
                }
            } else {
                items(filteredSubmissions, key = { it.id }) { sub ->
                    val (bg, fg) = when (sub.status) {
                        SubmissionStatus.APPROVED.name -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                        SubmissionStatus.REJECTED.name -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
                        else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(sub.taskTitle, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                StatusPill(text = sub.status, containerColor = bg, contentColor = fg)
                            }
                            Text("Answer: ${sub.answerText}", style = MaterialTheme.typography.bodyMedium)
                            if (sub.referenceNumber.isNotBlank()) {
                                Text("Ref: ${sub.referenceNumber}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (sub.reviewNote.isNotBlank()) {
                                Surface(
                                    color = if (sub.status == SubmissionStatus.REJECTED.name) {
                                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Info,
                                            contentDescription = null,
                                            tint = if (sub.status == SubmissionStatus.REJECTED.name) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = if (sub.status == SubmissionStatus.REJECTED.name) {
                                                "Rejection Reason: ${sub.reviewNote}"
                                            } else {
                                                "Admin Note: ${sub.reviewNote}"
                                            },
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "+${sub.rewardBcp} BCP • ${formatTimestamp(sub.createdAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    activeTask?.let { task ->
        var answer by remember { mutableStateOf("") }
        var refNumber by remember { mutableStateOf("") }
        var proofUrl by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { activeTask = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Assignment, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(task.title)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(task.instructions, style = MaterialTheme.typography.bodyMedium)
                    if (task.externalUrl.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                try { uriHandler.openUri(task.externalUrl) } catch (_: Exception) { }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Open Task Link")
                        }
                    }
                    OutlinedTextField(
                        value = answer,
                        onValueChange = { answer = it },
                        label = { Text("Your Answer / Completion Notes *") },
                        modifier = Modifier.fillMaxWidth().testTag("task_answer_input"),
                        minLines = 2
                    )
                    if (task.requiresReference) {
                        OutlinedTextField(
                            value = refNumber,
                            onValueChange = { refNumber = it },
                            label = { Text("Reference / Confirmation Number *") },
                            modifier = Modifier.fillMaxWidth().testTag("task_ref_input")
                        )
                    }
                    if (task.requiresUrl) {
                        OutlinedTextField(
                            value = proofUrl,
                            onValueChange = { proofUrl = it },
                            label = { Text("External Proof URL *") },
                            modifier = Modifier.fillMaxWidth().testTag("task_url_input")
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSubmitTask(task, answer, refNumber, proofUrl) {
                            activeTask = null
                            selectedFilter = TaskFilter.PENDING
                        }
                    },
                    modifier = Modifier.testTag("submit_task_confirm_button")
                ) {
                    Text("Submit (+${task.rewardBcp} BCP)", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { activeTask = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
