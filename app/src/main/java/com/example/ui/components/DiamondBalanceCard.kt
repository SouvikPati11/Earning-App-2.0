package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.DiamondConfigPayload
import com.example.data.model.DiamondWallet
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.DiamondCyan
import com.example.ui.theme.DiamondSkirt
import java.util.UUID

/**
 * Distinct non-withdrawable Diamond utility balance card.
 * Explicitly states Diamonds are exclusively for creating tasks and never cashable.
 */
@Composable
fun DiamondBalanceCard(
    diamondWallet: DiamondWallet,
    taskFeeDiamonds: Long,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    actionTestTag: String? = null,
    onActionClick: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryActionClick: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("diamond_balance_card"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, DiamondCyan.copy(alpha = 0.40f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            DiamondCyan.copy(alpha = 0.14f),
                            DiamondCyan.copy(alpha = 0.04f),
                            Color.Transparent
                        )
                    )
                )
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = DiamondCyan.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, DiamondCyan.copy(alpha = 0.35f)),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "💎",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Diamond Balance",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${diamondWallet.safeBalance()} Diamonds",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = DiamondCyan,
                        modifier = Modifier.testTag("diamond_balance_value")
                    )
                    val lockedNote = if (diamondWallet.safeLockedBalance() > 0L) " • Locked: ${diamondWallet.safeLockedBalance()} 💎" else ""
                    Text(
                        text = "Non-withdrawable • Task creation only • Fee: $taskFeeDiamonds 💎$lockedNote",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (secondaryActionLabel != null && onSecondaryActionClick != null) {
                        androidx.compose.material3.TextButton(
                            onClick = onSecondaryActionClick,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("diamond_convert_button")
                        ) {
                            Text(
                                text = secondaryActionLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = DiamondCyan
                            )
                        }
                    }
                }
                if (actionLabel != null && onActionClick != null) {
                    Tactile3dButton(
                        text = actionLabel,
                        onClick = onActionClick,
                        containerColor = DiamondCyan,
                        skirtColor = DiamondSkirt,
                        height = 48.dp,
                        modifier = Modifier.let { mod ->
                            if (actionTestTag != null) mod.testTag(actionTestTag) else mod
                        }
                    )
                }
            }
        }
    }
}

/**
 * Compact pill showing Diamond balance without mixing it with BCP Points.
 */
@Composable
fun DiamondBalancePill(
    balance: Long,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = DiamondCyan.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, DiamondCyan.copy(alpha = 0.35f))
    ) {
        Text(
            text = "💎 ${balance.coerceAtLeast(0L)}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = DiamondCyan,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

/**
 * Dialog allowing users to create a new task paid strictly with Diamonds (never BCP).
 * Displays required fee, current balance, remaining balance, and insufficient-balance guidance.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateTaskWithDiamondDialog(
    diamondWallet: DiamondWallet,
    diamondConfig: DiamondConfigPayload,
    isSubmitting: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (
        idempotencyKey: String,
        title: String,
        description: String,
        instructions: String,
        category: String,
        requiredParticipants: Long,
        diamondCostPerParticipant: Long,
        externalUrl: String,
        isYoutubeTask: Boolean,
        requiresScreenshot: Boolean,
        requiresText: Boolean,
        requiresReference: Boolean,
        requiresUrl: Boolean
    ) -> Unit
) {
    val available = diamondWallet.safeBalance()
    val idempotencyKey = remember { "utk_${UUID.randomUUID().toString().replace("-", "").take(24)}" }

    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var instructions by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Education") }
    var participantsText by remember { mutableStateOf("5") }
    var costPerParticipantText by remember { mutableStateOf("10") }
    var externalUrl by remember { mutableStateOf("") }
    var requiresText by remember { mutableStateOf(true) }
    var requiresScreenshot by remember { mutableStateOf(false) }
    var requiresReference by remember { mutableStateOf(false) }
    var requiresUrl by remember { mutableStateOf(false) }
    var categoryExpanded by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val participants = (participantsText.toLongOrNull() ?: 1L).coerceIn(1L, 1000L)
    val costPer = (costPerParticipantText.toLongOrNull() ?: 0L).coerceIn(0L, 10_000L)
    val fee = if (costPer > 0L) participants * costPer else diamondConfig.taskCreationFeeDiamonds.coerceAtLeast(1L)
    val canAfford = diamondConfig.enabled && available >= fee
    val remaining = (available - fee).coerceAtLeast(0L)
    val isYoutubeTask = category.equals("YouTube Video", ignoreCase = true)
    val proofPolicy = remember(category, isYoutubeTask) {
        com.example.data.model.TaskProofPolicies.forCategory(category, isYoutubeTask)
    }

    val categories = com.example.data.model.TaskComplianceHelper.COMPLIANT_CATEGORIES

    Dialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .widthIn(max = 460.dp)
                .heightIn(max = 680.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, DiamondCyan.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(text = "💎", style = MaterialTheme.typography.headlineSmall)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Create Task with Diamonds",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Paid strictly in Diamonds • Zero BCP deducted",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Fee Summary Card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (canAfford) DiamondCyan.copy(alpha = 0.12f) else CoralDanger.copy(alpha = 0.10f),
                    border = BorderStroke(
                        1.dp,
                        if (canAfford) DiamondCyan.copy(alpha = 0.40f) else CoralDanger.copy(alpha = 0.40f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Required Budget Lock", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("💎 $fee", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = DiamondCyan)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Available Balance", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("💎 $available", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Remaining After Creation", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = if (canAfford) "💎 $remaining" else "Insufficient",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (canAfford) DiamondCyan else CoralDanger
                            )
                        }
                    }
                }

                if (!diamondConfig.enabled) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CoralDanger.copy(alpha = 0.10f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Info, contentDescription = null, tint = CoralDanger, modifier = Modifier.size(18.dp))
                            Text(
                                "Diamond task creation is temporarily paused by Admin.",
                                style = MaterialTheme.typography.bodySmall,
                                color = CoralDanger
                            )
                        }
                    }
                } else if (!canAfford) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CoralDanger.copy(alpha = 0.10f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = CoralDanger, modifier = Modifier.size(18.dp))
                            Text(
                                "You need ${fee - available} more Diamonds. Watch verified rewarded ads to earn bonus Diamonds alongside BCP Points.",
                                style = MaterialTheme.typography.bodySmall,
                                color = CoralDanger
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120); validationError = null },
                    label = { Text("Task Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("create_task_title_input")
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(500); validationError = null },
                    label = { Text("Short Description") },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("create_task_desc_input")
                )

                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it.take(1500); validationError = null },
                    label = { Text("Step-by-step Instructions") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("create_task_instructions_input")
                )

                ExposedDropdownMenuBox(
                    expanded = categoryExpanded,
                    onExpandedChange = { categoryExpanded = it },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = category,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Category") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                            .testTag("create_task_category_input")
                    )
                    ExposedDropdownMenu(
                        expanded = categoryExpanded,
                        onDismissRequest = { categoryExpanded = false }
                    ) {
                        categories.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat) },
                                onClick = {
                                    category = cat
                                    val nextPolicy = com.example.data.model.TaskProofPolicies.forCategory(
                                        cat,
                                        cat.equals("YouTube Video", ignoreCase = true)
                                    )
                                    requiresText = nextPolicy.defaultText
                                    requiresScreenshot = nextPolicy.defaultScreenshot
                                    requiresReference = nextPolicy.defaultReference
                                    requiresUrl = nextPolicy.defaultUrl
                                    categoryExpanded = false
                                }
                            )
                        }
                    }
                }

                // Read-only Admin BCP reward policy notice (creators cannot set BCP rewards)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().testTag("create_task_reward_policy_notice")
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            Icons.Filled.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Participant BCP reward (${diamondConfig.defaultTaskRewardBcp} BCP default) and payout eligibility are set exclusively by Admin policy — creators only control the Diamond budget.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = participantsText,
                        onValueChange = { participantsText = it.filter { c -> c.isDigit() }.take(4); validationError = null },
                        label = { Text("Participants") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("create_task_participants_input")
                    )
                    OutlinedTextField(
                        value = costPerParticipantText,
                        onValueChange = { costPerParticipantText = it.filter { c -> c.isDigit() }.take(5); validationError = null },
                        label = { Text("💎 / Participant") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("create_task_cost_per_input")
                    )
                }

                OutlinedTextField(
                    value = externalUrl,
                    onValueChange = { externalUrl = it.take(500); validationError = null },
                    label = { Text(if (isYoutubeTask) "YouTube Video URL (required)" else "External Link (Optional, https://)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("create_task_url_input")
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            proofPolicy.title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            proofPolicy.guidance,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (proofPolicy.supportsText) {
                                Checkbox(checked = requiresText, onCheckedChange = { requiresText = it })
                                Text("Text Answer", style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.width(12.dp))
                            }
                            if (proofPolicy.supportsScreenshot) {
                                Checkbox(checked = requiresScreenshot, onCheckedChange = { requiresScreenshot = it })
                                Text("Screenshot", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (proofPolicy.supportsReference || proofPolicy.supportsUrl) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (proofPolicy.supportsReference) {
                                    Checkbox(checked = requiresReference, onCheckedChange = { requiresReference = it })
                                    Text("Reference ID", style = MaterialTheme.typography.bodySmall)
                                    Spacer(Modifier.width(12.dp))
                                }
                                if (proofPolicy.supportsUrl) {
                                    Checkbox(checked = requiresUrl, onCheckedChange = { requiresUrl = it })
                                    Text("Proof URL", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }

                if (!validationError.isNullOrBlank()) {
                    Text(
                        text = validationError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = CoralDanger
                    )
                }

                Tactile3dButton(
                    text = if (isSubmitting) "Publishing..." else "Pay 💎 $fee & Publish Task",
                    icon = Icons.Filled.AddTask,
                    enabled = canAfford && !isSubmitting,
                    isLoading = isSubmitting,
                    containerColor = DiamondCyan,
                    skirtColor = DiamondSkirt,
                    height = 50.dp,
                    modifier = Modifier.fillMaxWidth().testTag("confirm_create_task_diamond_button"),
                    onClick = {
                        val cleanUrl = externalUrl.trim()
                        val complianceError = com.example.data.model.TaskComplianceHelper.validateTaskText(title, description, instructions)
                        val ytVideoId = if (isYoutubeTask) com.example.data.model.TaskComplianceHelper.extractYouTubeVideoId(cleanUrl) else ""
                        when {
                            title.trim().length < 2 -> validationError = "Enter a task title (min 2 characters)."
                            description.trim().length < 2 -> validationError = "Enter a short description."
                            instructions.trim().length < 2 -> validationError = "Enter clear instructions."
                            complianceError != null -> validationError = complianceError
                            participants !in 1L..1000L -> validationError = "Participants must be between 1 and 1,000."
                            isYoutubeTask && ytVideoId.isBlank() -> validationError = "Enter a valid YouTube video URL (youtube.com/watch?v=, youtu.be/, /shorts/, or /live/)."
                            cleanUrl.isNotBlank() && !cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://") ->
                                validationError = "External URL must start with http:// or https://."
                            else -> {
                                validationError = null
                                onSubmit(
                                    idempotencyKey,
                                    title,
                                    description,
                                    instructions,
                                    category,
                                    participants,
                                    costPer,
                                    cleanUrl,
                                    isYoutubeTask,
                                    requiresScreenshot && proofPolicy.supportsScreenshot,
                                    requiresText && proofPolicy.supportsText,
                                    requiresReference && proofPolicy.supportsReference,
                                    requiresUrl && proofPolicy.supportsUrl
                                )
                            }
                        }
                    }
                )

                Arena3dSecondaryButton(
                    text = "Cancel",
                    enabled = !isSubmitting,
                    onClick = onDismiss,
                    height = 48.dp,
                    modifier = Modifier.fillMaxWidth().testTag("cancel_create_task_diamond_button")
                )

                Spacer(Modifier.height(2.dp))
            }
        }
    }
}
