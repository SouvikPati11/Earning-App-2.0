package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.ChampionProgressItem
import com.example.ui.components.Tactile3dButton
import com.example.ui.theme.DiamondCyan
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Displays Admin-configured Champion Milestones with live server-verified progress.
 * Zero hardcoded example champions — renders an honest empty state if none are configured.
 */
@Composable
fun ChampionsSection(
    champions: List<ChampionProgressItem>,
    isLoading: Boolean,
    inFlightActions: Set<String>,
    onRefresh: () -> Unit,
    onClaim: (championId: String) -> Unit,
    errorMessage: String? = null,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) { onRefresh() }

    Column(
        modifier = modifier.fillMaxWidth().testTag("champions_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(24.dp))
                Column {
                    Text("Champion Milestones", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Verified task BCP + Diamond milestones",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.testTag("refresh_champions_button")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh Champions")
            }
        }

        val visibleChampions = champions.filter { it.active }
        if (isLoading && visibleChampions.isEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalArrangement = Arrangement.Center
            ) { CircularProgressIndicator(modifier = Modifier.size(28.dp)) }
        } else if (!errorMessage.isNullOrBlank() && visibleChampions.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth().testTag("champions_error_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    androidx.compose.material3.TextButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("retry_champions_button")
                    ) {
                        Text("Retry")
                    }
                }
            }
        } else if (visibleChampions.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "No active Champion milestones configured yet. Check back when Admin publishes a new challenge.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            visibleChampions.forEach { item ->
                ChampionMilestoneCard(
                    item = item,
                    isClaiming = inFlightActions.contains("claim_champ_${item.id}"),
                    onClaim = { onClaim(item.id) }
                )
            }
        }
    }
}

@Composable
private fun ChampionMilestoneCard(
    item: ChampionProgressItem,
    isClaiming: Boolean,
    onClaim: () -> Unit
) {
    val taskProgress = if (item.requiredTaskBcp > 0L) {
        (item.eligibleTaskBcpEarned.toFloat() / item.requiredTaskBcp.toFloat()).coerceIn(0f, 1f)
    } else 1f
    val diaProgress = if (item.requiredDiamonds > 0L) {
        (item.heldDiamonds.toFloat() / item.requiredDiamonds.toFloat()).coerceIn(0f, 1f)
    } else 1f
    val dateFmt = SimpleDateFormat("dd MMM yyyy", Locale.US)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (item.eligible) EmeraldPrimary.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth().testTag("champion_card_${item.id}")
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
                    Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (item.description.isNotBlank()) {
                        Text(item.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = EmeraldPrimary.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "+${item.bonusBcp} BCP",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = EmeraldPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                    Text(
                        text = item.claimFrequency,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                if (item.startAtMillis > 0L || item.endAtMillis > 0L) {
                    val startText = if (item.startAtMillis > 0L) dateFmt.format(Date(item.startAtMillis)) else "Open"
                    val endText = if (item.endAtMillis > 0L) dateFmt.format(Date(item.endAtMillis)) else "Ongoing"
                    Text(
                        text = "$startText – $endText",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                }
            }

            if (item.requiredTaskBcp > 0L) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Task BCP Earned", style = MaterialTheme.typography.labelSmall)
                        Text("${item.eligibleTaskBcpEarned} / ${item.requiredTaskBcp} BCP", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                    }
                    LinearProgressIndicator(
                        progress = { taskProgress },
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp))
                    )
                }
            }

            if (item.requiredDiamonds > 0L) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Required Diamonds (redeemed on claim)", style = MaterialTheme.typography.labelSmall)
                        Text("💎 ${item.heldDiamonds} / ${item.requiredDiamonds}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = DiamondCyan)
                    }
                    LinearProgressIndicator(
                        progress = { diaProgress },
                        color = DiamondCyan,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp))
                    )
                }
            }

            if (item.eligibilityRuleNote.isNotBlank()) {
                Text(
                    text = item.eligibilityRuleNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!item.eligible && item.reasons.isNotEmpty()) {
                Text(
                    text = item.reasons.joinToString("\n"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Tactile3dButton(
                text = when {
                    isClaiming -> "Claiming..."
                    item.alreadyClaimed -> "Already Claimed (${item.claimFrequency})"
                    item.eligible -> "Claim +${item.bonusBcp} BCP Bonus"
                    else -> "Locked"
                },
                enabled = item.eligible && !item.alreadyClaimed && !isClaiming,
                isLoading = isClaiming,
                containerColor = EmeraldPrimary,
                skirtColor = EmeraldSkirt,
                height = 48.dp,
                modifier = Modifier.fillMaxWidth().testTag("claim_champion_${item.id}_button"),
                onClick = onClaim
            )
        }
    }
}
