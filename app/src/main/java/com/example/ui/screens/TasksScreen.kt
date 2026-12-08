package com.example.ui.screens

import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.CheckCircle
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
import com.example.data.model.TaskLifecycleStatus
import com.example.data.model.TaskSubmission
import com.example.domain.TaskFilterLogic
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.ShimmerPlaceholder
import com.example.ui.components.StatusPill
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.EmeraldPrimary

private enum class TaskFilter(val label: String) {
    AVAILABLE("Available"),
    PENDING("Pending"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    COMPLETED("Completed")
}

@Composable
fun TasksScreen(
    tasksState: UiState<List<EarningTask>>,
    submissions: List<TaskSubmission>,
    tasksEnabled: Boolean = true,
    inFlightActions: Set<String> = emptySet(),
    onSubmitTask: (EarningTask, String, String, String, () -> Unit) -> Unit
) {
    var selectedFilter by remember { mutableStateOf(TaskFilter.AVAILABLE) }
    var activeTask by remember { mutableStateOf<EarningTask?>(null) }
    val uriHandler = LocalUriHandler.current

    val allTasks = (tasksState as? UiState.Success)?.data ?: emptyList()

    val availableTasks = remember(allTasks, submissions) {
        allTasks.filter { task ->
            val status = TaskFilterLogic.classifyTaskStatus(task.id, submissions)
            status == TaskLifecycleStatus.AVAILABLE || status == TaskLifecycleStatus.REJECTED
        }
    }
    val completedTasks = remember(allTasks, submissions) {
        allTasks.filter { task ->
            TaskFilterLogic.classifyTaskStatus(task.id, submissions) == TaskLifecycleStatus.COMPLETED
        }
    }

    val pendingSubmissions = remember(submissions) {
        submissions.filter { it.status == SubmissionStatus.PENDING.name }
    }
    val approvedSubmissions = remember(submissions) {
        submissions.filter { it.status == SubmissionStatus.APPROVED.name }
    }
    val rejectedSubmissions = remember(submissions) {
        submissions.filter { it.status == SubmissionStatus.REJECTED.name }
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
            if (!tasksEnabled) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Task submissions are temporarily paused by Admin.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(TaskFilter.entries) { filter ->
                    val count = when (filter) {
                        TaskFilter.AVAILABLE -> availableTasks.size
                        TaskFilter.PENDING -> pendingSubmissions.size
                        TaskFilter.APPROVED -> approvedSubmissions.size
                        TaskFilter.REJECTED -> rejectedSubmissions.size
                        TaskFilter.COMPLETED -> completedTasks.size.coerceAtLeast(approvedSubmissions.size)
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

        when (selectedFilter) {
            TaskFilter.AVAILABLE -> {
                if (tasksState is UiState.Loading) {
                    items(3) { ShimmerPlaceholder(height = 120.dp) }
                } else if (availableTasks.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No Open Tasks Available",
                            message = "All current missions are completed or under review. Check Completed or Pending tabs for updates."
                        )
                    }
                } else {
                    items(availableTasks, key = { it.id }) { task ->
                        val lifecycleStatus = TaskFilterLogic.classifyTaskStatus(task.id, submissions)
                        val wasRejected = lifecycleStatus == TaskLifecycleStatus.REJECTED
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            tonalElevation = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                                .clickable(enabled = tasksEnabled) { activeTask = task }
                                .testTag("task_card_${task.id}")
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        StatusPill(
                                            text = task.category,
                                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                        if (wasRejected) {
                                            StatusPill(
                                                text = "RETRY ALLOWED",
                                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                                            )
                                        }
                                    }
                                    StatusPill(
                                        text = "+${task.rewardBcp} BCP",
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(task.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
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
                                        color = EmeraldPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Button(
                                        onClick = { activeTask = task },
                                        enabled = tasksEnabled,
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text(if (wasRejected) "Resubmit" else "View & Submit")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            TaskFilter.COMPLETED -> {
                if (approvedSubmissions.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No Completed Tasks Yet",
                            message = "Once an admin approves your task submission, it moves here as Completed & Credited and cannot be re-submitted."
                        )
                    }
                } else {
                    items(approvedSubmissions, key = { it.id }) { sub ->
                        SubmissionCard(sub = sub, completedBanner = true)
                    }
                }
            }

            else -> {
                val filteredSubmissions = when (selectedFilter) {
                    TaskFilter.PENDING -> pendingSubmissions
                    TaskFilter.APPROVED -> approvedSubmissions
                    TaskFilter.REJECTED -> rejectedSubmissions
                    else -> emptyList()
                }
                if (filteredSubmissions.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No ${selectedFilter.label} Submissions",
                            message = "Complete available tasks to track review progress, approvals, or rejection notes here."
                        )
                    }
                } else {
                    items(filteredSubmissions, key = { it.id }) { sub ->
                        val matchingTask = allTasks.firstOrNull { it.id == sub.taskId }
                        SubmissionCard(
                            sub = sub,
                            completedBanner = sub.status == SubmissionStatus.APPROVED.name,
                            onRetryRejected = if (sub.status == SubmissionStatus.REJECTED.name && matchingTask != null && TaskFilterLogic.canSubmitTask(matchingTask, submissions).isSuccess && tasksEnabled) {
                                { activeTask = matchingTask }
                            } else null
                        )
                    }
                }
            }
        }
    }

    activeTask?.let { task ->
        var answer by remember { mutableStateOf("") }
        var refNumber by remember { mutableStateOf("") }
        var proofUrl by remember { mutableStateOf("") }
        val isSubmitting = "task_${task.id}" in inFlightActions

        AlertDialog(
            onDismissRequest = { if (!isSubmitting) activeTask = null },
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
                    enabled = !isSubmitting,
                    modifier = Modifier.testTag("submit_task_confirm_button")
                ) {
                    Text(
                        text = if (isSubmitting) "Submitting..." else "Submit (+${task.rewardBcp} BCP)",
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { activeTask = null }, enabled = !isSubmitting) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SubmissionCard(
    sub: TaskSubmission,
    completedBanner: Boolean,
    onRetryRejected: (() -> Unit)? = null
) {
    val (bg, fg) = when (sub.status) {
        SubmissionStatus.APPROVED.name -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        SubmissionStatus.REJECTED.name -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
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
                Text(sub.taskTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                StatusPill(text = sub.status, containerColor = bg, contentColor = fg)
            }
            if (completedBanner) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = EmeraldPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Completed & Credited (+${sub.rewardBcp} BCP)",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "+${sub.rewardBcp} BCP • ${formatTimestamp(sub.createdAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (onRetryRejected != null) {
                    OutlinedButton(onClick = onRetryRejected) {
                        Text("Resubmit")
                    }
                }
            }
        }
    }
}
