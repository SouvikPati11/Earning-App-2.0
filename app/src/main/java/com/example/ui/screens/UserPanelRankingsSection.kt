package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.LeaderboardItem
import com.example.data.model.LeaderboardType
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dSecondaryButton
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.DiamondCyan
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldDeepLight
import com.example.ui.theme.IndigoAccent
import com.example.ui.viewmodel.MainViewModel

private val RANKING_FILTER_ORDER = listOf(
    LeaderboardType.TODAY_EARNING,
    LeaderboardType.HIGH_BCP,
    LeaderboardType.MOST_REFER
)

/**
 * Integrated Community Rankings section inside the User Panel (`ProfileScreen`).
 * Replaces the standalone Leaderboards screen while preserving backend-authoritative,
 * PII-safe ranking filters, top-3 podium highlight, current-user rank summary, and pagination.
 */
@Composable
fun UserPanelRankingsSection(
    leaderboardStates: Map<LeaderboardType, MainViewModel.LeaderboardTabState>,
    currentUserId: String,
    onLoadLeaderboard: (type: LeaderboardType, refresh: Boolean, loadMore: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableStateOf(LeaderboardType.TODAY_EARNING) }
    val state = leaderboardStates[selectedTab] ?: MainViewModel.LeaderboardTabState()

    LaunchedEffect(selectedTab) {
        onLoadLeaderboard(selectedTab, false, false)
    }

    val subtitle = when (selectedTab) {
        LeaderboardType.TODAY_EARNING -> "Server UTC today eligible earned BCP — excludes Referral BCP & Fixed BCP."
        LeaderboardType.HIGH_BCP -> "Ranked by current total BCP wallet balance."
        LeaderboardType.MOST_REFER -> "Ranked by verified, credited referrals (self-referrals excluded)."
    }

    val accentColor = when (selectedTab) {
        LeaderboardType.TODAY_EARNING -> IndigoAccent
        LeaderboardType.HIGH_BCP -> EmeraldPrimary
        LeaderboardType.MOST_REFER -> DiamondCyan
    }

    Arena3dCard(
        cornerRadius = 22.dp,
        elevation = 5.dp,
        accentColor = GoldDeepLight,
        contentPadding = PaddingValues(16.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("user_panel_rankings_section")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Arena3dIconBadge(
                        icon = Icons.Filled.EmojiEvents,
                        accent = GoldDeepLight,
                        contentDescription = "Community Rankings",
                        size = 40.dp,
                        iconSize = 20.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Rankings",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Live verified standings",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = { onLoadLeaderboard(selectedTab, true, false) },
                    modifier = Modifier.testTag("user_panel_rankings_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh rankings"
                    )
                }
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("user_panel_rankings_filters")
            ) {
                items(RANKING_FILTER_ORDER, key = { it.apiKey }) { filter ->
                    Arena3dPillTab(
                        selected = selectedTab == filter,
                        label = filter.label,
                        onClick = { selectedTab = filter },
                        modifier = Modifier.testTag("ranking_filter_${filter.apiKey.lowercase()}")
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (selectedTab == LeaderboardType.TODAY_EARNING && state.utcDateKey.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        StatusPill(
                            text = "${state.utcDateKey} UTC",
                            containerColor = IndigoAccent.copy(alpha = 0.14f),
                            contentColor = IndigoAccent
                        )
                    }
                }
            }

            when {
                state.loading && state.entries.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                            Text(
                                "Loading rankings...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                !state.errorMessage.isNullOrBlank() && state.entries.isEmpty() -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        EmptyStateCard(
                            title = "Could Not Load Rankings",
                            message = state.errorMessage.orEmpty()
                        )
                        Arena3dSecondaryButton(
                            text = "Retry",
                            onClick = { onLoadLeaderboard(selectedTab, true, false) },
                            modifier = Modifier.testTag("user_panel_rankings_retry_button")
                        )
                    }
                }

                state.entries.isEmpty() -> {
                    EmptyStateCard(
                        title = "No Rankings Yet",
                        message = when (selectedTab) {
                            LeaderboardType.TODAY_EARNING -> "Complete eligible tasks, quizzes, ads, or games today (UTC) to rank #1."
                            LeaderboardType.HIGH_BCP -> "Players with BCP balances will appear here."
                            LeaderboardType.MOST_REFER -> "Invite friends to appear on the referral ranking."
                        }
                    )
                }

                else -> {
                    val topThree = state.entries.take(3)
                    val remaining = state.entries.drop(3)

                    RankingPodiumRow(topThree = topThree, currentUserId = currentUserId)

                    state.currentUserEntry?.let { me ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = EmeraldPrimary.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("user_panel_my_rank_card")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                StatusPill(
                                    text = "YOU #${me.rank}",
                                    containerColor = EmeraldPrimary.copy(alpha = 0.18f),
                                    contentColor = EmeraldPrimary
                                )
                                RankingAvatar(
                                    name = me.displayName,
                                    photoUrl = me.photoUrl,
                                    size = 34.dp,
                                    ringColor = EmeraldPrimary
                                )
                                Text(
                                    text = me.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = me.metricLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = EmeraldPrimary
                                )
                            }
                        }
                    }

                    if (remaining.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            remaining.forEach { item ->
                                val isMe = item.userId == currentUserId
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isMe) EmeraldPrimary.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (isMe) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ranking_row_${item.rank}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "#${item.rank}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.width(34.dp)
                                        )
                                        RankingAvatar(
                                            name = item.displayName,
                                            photoUrl = item.photoUrl,
                                            size = 36.dp,
                                            ringColor = if (isMe) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant
                                        )
                                        Text(
                                            text = if (isMe) "${item.displayName} (You)" else item.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = item.metricLabel,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = accentColor
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (state.hasMore) {
                        Arena3dSecondaryButton(
                            text = if (state.loadingMore) "Loading..." else "Load More (${state.entries.size}/${state.totalCount})",
                            enabled = !state.loadingMore,
                            onClick = { onLoadLeaderboard(selectedTab, false, true) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("user_panel_rankings_load_more_button")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RankingPodiumRow(
    topThree: List<LeaderboardItem>,
    currentUserId: String
) {
    val first = topThree.getOrNull(0)
    val second = topThree.getOrNull(1)
    val third = topThree.getOrNull(2)

    val ordered = listOfNotNull(
        second?.let { Triple(it, Color(0xFF94A3B8), 2) },
        first?.let { Triple(it, GoldAccent, 1) },
        third?.let { Triple(it, Color(0xFFCD7F32), 3) }
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        ordered.forEach { (item, medalColor, rank) ->
            val isMe = item.userId == currentUserId
            val isChampion = rank == 1
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    if (isChampion) 2.dp else 1.dp,
                    if (isMe) EmeraldPrimary else medalColor.copy(alpha = 0.7f)
                ),
                tonalElevation = if (isChampion) 5.dp else 2.dp,
                modifier = Modifier
                    .weight(1f)
                    .testTag("ranking_podium_$rank")
            ) {
                Column(
                    modifier = Modifier
                        .background(
                            Brush.verticalGradient(
                                listOf(medalColor.copy(alpha = 0.16f), Color.Transparent)
                            )
                        )
                        .padding(horizontal = 6.dp, vertical = if (isChampion) 12.dp else 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    StatusPill(
                        text = "#$rank",
                        containerColor = medalColor.copy(alpha = 0.22f),
                        contentColor = medalColor
                    )
                    RankingAvatar(
                        name = item.displayName,
                        photoUrl = item.photoUrl,
                        size = if (isChampion) 48.dp else 40.dp,
                        ringColor = medalColor
                    )
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.metricLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = medalColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun RankingAvatar(
    name: String,
    photoUrl: String,
    size: Dp,
    ringColor: Color
) {
    val initials = remember(name) {
        name.trim().split(Regex("\\s+")).take(2).mapNotNull { it.firstOrNull()?.uppercaseChar() }
            .joinToString("").ifBlank { "B" }
    }
    Surface(
        shape = CircleShape,
        color = ringColor.copy(alpha = 0.14f),
        border = BorderStroke(1.5.dp, ringColor),
        modifier = Modifier.size(size)
    ) {
        if (photoUrl.startsWith("https://", ignoreCase = true)) {
            AsyncImage(
                model = photoUrl,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        } else {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Text(
                    initials,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = ringColor
                )
            }
        }
    }
}
