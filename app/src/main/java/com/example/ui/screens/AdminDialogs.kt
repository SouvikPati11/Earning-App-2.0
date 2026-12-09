package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.EarningTask
import com.example.data.model.UserProfile
import com.example.data.model.WalletTransaction
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dDialog
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dSecondaryButton
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.Arena3dToggleRow
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.CoralSkirt
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GamePointsSkirt
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GamePointsTealBright

@Composable
fun AdminInspectUserDialog(
    target: UserProfile,
    userTransactions: List<WalletTransaction>,
    submissionsCount: Int,
    approvedSubmissionsCount: Int,
    withdrawalsCount: Int,
    onDismiss: () -> Unit
) {
    Arena3dDialog(
        title = "Activity: ${target.displayName.ifBlank { target.email }}",
        subtitle = "Submissions: $submissionsCount ($approvedSubmissionsCount approved) • Withdrawals: $withdrawalsCount",
        icon = Icons.Filled.History,
        accentColor = MaterialTheme.colorScheme.primary,
        onDismissRequest = onDismiss,
        confirmContent = {
            Arena3dSecondaryButton(
                text = "Close",
                onClick = onDismiss,
                modifier = Modifier.width(120.dp)
            )
        }
    ) {
        if (userTransactions.isEmpty()) {
            EmptyStateCard(
                title = "No Transactions Yet",
                message = "User ledger entries will appear here once they earn or spend points."
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                userTransactions.take(25).forEach { tx ->
                    val unit = if (tx.currencyBucket == "GAME_POINTS") "GP" else "BCP"
                    val isDebit = tx.type.contains("DEBIT") || tx.type.contains("RESERVE")
                    Arena3dCard(
                        accentColor = if (unit == "GP") GamePointsTeal else MaterialTheme.colorScheme.primary,
                        elevation = 3.dp,
                        cornerRadius = 16.dp,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${tx.type} ${tx.amount} $unit",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isDebit) CoralDanger else if (unit == "GP") GamePointsTeal else EmeraldPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            StatusPill(
                                text = tx.source.replace("_", " "),
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Text(
                            text = "${tx.description} • ${if (tx.withdrawableEligible) "Eligible" else "Non-Cashable"} • ${formatTimestamp(tx.createdAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AdminAdjustBcpDialog(
    target: UserProfile,
    onDismiss: () -> Unit,
    onConfirm: (amount: Long, isCredit: Boolean, withdrawable: Boolean, reason: String) -> Unit
) {
    var amountText by remember(target.userId) { mutableStateOf("50") }
    var isCredit by remember(target.userId) { mutableStateOf(true) }
    var withdrawable by remember(target.userId) { mutableStateOf(false) }
    var reason by remember(target.userId) { mutableStateOf("") }
    val valid = (amountText.toLongOrNull() ?: 0L) > 0L && reason.trim().length >= 3

    Arena3dDialog(
        title = "Adjust BCP Wallet",
        subtitle = target.displayName.ifBlank { target.email },
        icon = Icons.Filled.AccountBalanceWallet,
        accentColor = MaterialTheme.colorScheme.primary,
        onDismissRequest = onDismiss,
        dismissContent = {
            Arena3dSecondaryButton(
                text = "Cancel",
                onClick = onDismiss,
                modifier = Modifier.width(110.dp)
            )
        },
        confirmContent = {
            Tactile3dButton(
                text = "Execute",
                onClick = {
                    val amt = amountText.toLongOrNull() ?: 0L
                    if (amt > 0 && reason.trim().length >= 3) {
                        onConfirm(amt, isCredit, withdrawable, reason.trim())
                    }
                },
                enabled = valid,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                skirtColor = BrandBlueSkirt,
                height = 46.dp,
                modifier = Modifier.width(146.dp)
            )
        }
    ) {
        Arena3dCard(
            accentColor = CoralDanger,
            containerColor = CoralDanger.copy(alpha = 0.08f),
            elevation = 2.dp,
            cornerRadius = 14.dp,
            contentPadding = PaddingValues(12.dp)
        ) {
            Text(
                text = "Policy Guard: AdMob, Game Points, and non-cashable rewards can never be converted or credited as withdrawable balance.",
                style = MaterialTheme.typography.labelSmall,
                color = CoralDanger,
                fontWeight = FontWeight.Medium
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Arena3dPillTab(
                selected = isCredit,
                label = "Credit (+)",
                icon = Icons.Filled.AddCircle,
                selectedColor = EmeraldPrimary,
                selectedSecondaryColor = EmeraldPrimary,
                onClick = { isCredit = true },
                modifier = Modifier.weight(1f)
            )
            Arena3dPillTab(
                selected = !isCredit,
                label = "Debit (-)",
                icon = Icons.Filled.RemoveCircle,
                selectedColor = CoralDanger,
                selectedSecondaryColor = CoralDanger,
                onClick = { isCredit = false },
                modifier = Modifier.weight(1f)
            )
        }
        Arena3dTextField(
            value = amountText,
            onValueChange = { amountText = it },
            label = "Amount (BCP)",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
        Arena3dToggleRow(
            title = "Withdrawable-eligible",
            subtitle = "Only enable for verified cashable credits",
            icon = Icons.Filled.VerifiedUser,
            checked = withdrawable,
            onCheckedChange = { withdrawable = it }
        )
        Arena3dTextField(
            value = reason,
            onValueChange = { reason = it },
            label = "Mandatory Audit Reason *",
            placeholder = "Minimum 3 characters",
            singleLine = false,
            minLines = 2
        )
    }
}

@Composable
fun AdminAdjustGpDialog(
    target: UserProfile,
    onDismiss: () -> Unit,
    onConfirm: (amount: Long, isCredit: Boolean, reason: String) -> Unit
) {
    var amountGpText by remember(target.userId) { mutableStateOf("25") }
    var isCredit by remember(target.userId) { mutableStateOf(true) }
    var reason by remember(target.userId) { mutableStateOf("") }
    val valid = (amountGpText.toLongOrNull() ?: 0L) > 0L && reason.trim().length >= 3

    Arena3dDialog(
        title = "Adjust Contest GP",
        subtitle = target.displayName.ifBlank { target.email },
        icon = Icons.Filled.SportsEsports,
        accentColor = GamePointsTeal,
        onDismissRequest = onDismiss,
        dismissContent = {
            Arena3dSecondaryButton(
                text = "Cancel",
                onClick = onDismiss,
                accentColor = GamePointsTeal,
                modifier = Modifier.width(110.dp)
            )
        },
        confirmContent = {
            Tactile3dButton(
                text = "Update GP",
                onClick = {
                    val amt = amountGpText.toLongOrNull() ?: 0L
                    if (amt > 0 && reason.trim().length >= 3) {
                        onConfirm(amt, isCredit, reason.trim())
                    }
                },
                enabled = valid,
                containerColor = GamePointsTeal,
                contentColor = Color.White,
                skirtColor = GamePointsSkirt,
                height = 46.dp,
                modifier = Modifier.width(146.dp)
            )
        }
    ) {
        Arena3dCard(
            accentColor = GamePointsTeal,
            containerColor = GamePointsTeal.copy(alpha = 0.08f),
            elevation = 2.dp,
            cornerRadius = 14.dp,
            contentPadding = PaddingValues(12.dp)
        ) {
            Text(
                text = "Isolated Contest Pool: Game Points are strictly non-cashable and can never convert into withdrawable BCP.",
                style = MaterialTheme.typography.labelSmall,
                color = GamePointsTeal,
                fontWeight = FontWeight.Medium
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Arena3dPillTab(
                selected = isCredit,
                label = "Grant (+GP)",
                icon = Icons.Filled.AddCircle,
                selectedColor = GamePointsTeal,
                selectedSecondaryColor = GamePointsTealBright,
                onClick = { isCredit = true },
                modifier = Modifier.weight(1f)
            )
            Arena3dPillTab(
                selected = !isCredit,
                label = "Deduct (-GP)",
                icon = Icons.Filled.RemoveCircle,
                selectedColor = CoralDanger,
                selectedSecondaryColor = CoralDanger,
                onClick = { isCredit = false },
                modifier = Modifier.weight(1f)
            )
        }
        Arena3dTextField(
            value = amountGpText,
            onValueChange = { amountGpText = it },
            label = "Amount (GP)",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
        Arena3dTextField(
            value = reason,
            onValueChange = { reason = it },
            label = "Mandatory Audit Reason *",
            placeholder = "Minimum 3 characters",
            singleLine = false,
            minLines = 2
        )
    }
}

@Composable
fun AdminDeleteTaskDialog(
    task: EarningTask,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    Arena3dDialog(
        title = "Delete Task?",
        subtitle = task.title,
        icon = Icons.Filled.DeleteForever,
        accentColor = CoralDanger,
        onDismissRequest = onDismiss,
        dismissContent = {
            Arena3dSecondaryButton(
                text = "Cancel",
                onClick = onDismiss,
                modifier = Modifier.width(110.dp)
            )
        },
        confirmContent = {
            Tactile3dButton(
                text = "Delete",
                onClick = onConfirmDelete,
                containerColor = CoralDanger,
                contentColor = Color.White,
                skirtColor = CoralSkirt,
                height = 46.dp,
                modifier = Modifier.width(140.dp)
            )
        }
    ) {
        Text(
            text = "Permanently remove \"${task.title}\" from Firestore? Past user submissions and reward ledger records remain safely preserved.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
