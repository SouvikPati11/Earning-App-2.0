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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AuditLog
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldDeepLight
import com.example.ui.theme.IndigoAccent
import java.util.Locale

private data class AuditVisualMeta(
    val title: String,
    val category: String,
    val icon: ImageVector,
    val accent: Color
)

private fun auditVisualMeta(action: String, targetType: String): AuditVisualMeta {
    val cleanAction = action.trim().uppercase(Locale.US)
    val readableTitle = when (cleanAction) {
        "WALLET_CREDIT" -> "Wallet Credited"
        "WALLET_REVERSAL" -> "Wallet Reversed"
        "WITHDRAWAL_PAID" -> "Withdrawal Marked Paid"
        "WITHDRAWAL_APPROVED" -> "Withdrawal Approved"
        "WITHDRAWAL_REJECTED" -> "Withdrawal Rejected"
        "SAVE_HTML_GAME" -> "Saved HTML Game"
        "DELETE_HTML_GAME" -> "Deleted HTML Game"
        "UPDATE_MINI_GAMES" -> "Updated Skill Games"
        "UPDATE_QUIZ_CONFIG" -> "Updated Quiz Config"
        "UPDATE_ADMOB_SETTINGS" -> "Updated Ad Settings"
        "UPDATE_APP_CONFIG" -> "Updated App Config"
        "UPDATE_WITHDRAWAL_SETTINGS" -> "Updated Payout Settings"
        "UPDATE_CMS_CONFIG" -> "Updated CMS Content"
        "UPDATE_LUDO_SETTINGS" -> "Updated Ludo Settings"
        "UPDATE_USER_STATUS" -> "Updated User Status"
        else -> cleanAction
            .split('_')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.lowercase(Locale.US).replaceFirstChar { it.titlecase(Locale.US) }
            }
            .ifBlank { "Admin Action" }
    }

    val typeUpper = targetType.trim().uppercase(Locale.US)
    val (category, icon, accent) = when {
        cleanAction.contains("REVERS") || cleanAction.contains("DELETE") || cleanAction.contains("REJECT") || cleanAction.contains("BAN") || cleanAction.contains("SUSPEND") ->
            Triple(typeUpper.ifBlank { "SECURITY" }, Icons.Filled.Shield, CoralDanger)
        cleanAction.contains("WALLET") || typeUpper == "WALLET" ->
            Triple("WALLET", Icons.Filled.AccountBalanceWallet, EmeraldPrimary)
        cleanAction.contains("WITHDRAW") || typeUpper.contains("WITHDRAW") || typeUpper == "PAYOUT" ->
            Triple("PAYOUT", Icons.Filled.Payments, IndigoAccent)
        cleanAction.contains("GAME") || cleanAction.contains("LUDO") || cleanAction.contains("QUIZ") ->
            Triple("GAMES", Icons.Filled.SportsEsports, GamePointsTeal)
        cleanAction.contains("AD") || typeUpper.contains("AD") ->
            Triple("ADS", Icons.Filled.OndemandVideo, GoldDeepLight)
        cleanAction.contains("USER") || typeUpper == "USER" ->
            Triple("USER", Icons.Filled.People, Color(0xFF2563EB))
        cleanAction.contains("ANNOUNCE") || cleanAction.contains("CAMPAIGN") ->
            Triple("CMS", Icons.Filled.Campaign, GoldDeepLight)
        cleanAction.contains("CONFIG") || cleanAction.contains("SETTING") || cleanAction.contains("CMS") ->
            Triple("CONFIG", Icons.Filled.Tune, Color(0xFF6366F1))
        else -> Triple(typeUpper.ifBlank { "ADMIN" }, Icons.Filled.AdminPanelSettings, Color(0xFF64748B))
    }

    return AuditVisualMeta(
        title = readableTitle,
        category = category,
        icon = icon,
        accent = accent
    )
}

@Composable
fun ImmutableAuditBadge(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = "Immutable record",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = "IMMUTABLE",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun AuditTrailCard(log: AuditLog) {
    val meta = auditVisualMeta(log.action, log.targetType)
    val shortTarget = if (log.targetId.length > 18) "${log.targetId.take(18)}…" else log.targetId

    Arena3dCard(
        cornerRadius = 18.dp,
        elevation = 2.dp,
        accentColor = meta.accent,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Arena3dIconBadge(
                    icon = meta.icon,
                    accent = meta.accent,
                    contentDescription = meta.title,
                    size = 40.dp,
                    iconSize = 20.dp
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = meta.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = formatTimestamp(log.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = meta.accent.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = meta.category,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = meta.accent,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            // Target & Admin Metadata Box
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Target",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = listOf(log.targetType.ifBlank { "SYSTEM" }, shortTarget)
                                .filter { it.isNotBlank() }
                                .joinToString(" • "),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PersonOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Admin",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = log.actorEmail.ifBlank { "Unknown Admin" },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (log.reason.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Text(
                            text = "Reason",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = log.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
