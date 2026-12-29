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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import com.example.ui.components.Arena3dSecondaryButton
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.DiamondCyan
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent
import com.example.ui.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeaderboardsScreen(
    leaderboardStates: Map<LeaderboardType, MainViewModel.LeaderboardTabState>,
    currentUserId: String,
    onLoadLeaderboard: (type: LeaderboardType, refresh: Boolean, loadMore: Boolean) -> Unit,
    onBack: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(LeaderboardType.HIGH_BCP) }
    val state = leaderboardStates[selectedTab] ?: MainViewModel.LeaderboardTabState()

    LaunchedEffect(selectedTab) {
        onLoadLeaderboard(selectedTab, false, false)
    }

    val tabSubtitle = when (selectedTab) {
        LeaderboardType.HIGH_BCP -> "Ranked by current total BCP balance."
        LeaderboardType.MOST_REFER -> "Ranked by verified, completed referrals (self-referrals excluded)."
        LeaderboardType.TODAY_EARNING -> "UTC today verified earnings — excludes Referral BCP & Fixed BCP."
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = GoldAccent)
                        Text("Leaderboards", fontWeight = FontWeight.Bold)
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("leaderboards_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onLoadLeaderboard(selectedTab, true, false) },
                        modifier = Modifier.testTag("leaderboards_refresh_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh Leaderboard")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TabRow(
                selectedTabIndex = selectedTab.ordinal,
                modifier = Modifier.fillMaxWidth().testTag("leaderboards_tabs")
            ) {
                LeaderboardType.entries.forEach { tab ->
                    val icon = when (tab) {
                        LeaderboardType.HIGH_BCP -> Icons.Filled.WorkspacePremium
                        LeaderboardType.MOST_REFER -> Icons.Filled.GroupAdd
                        LeaderboardType.TODAY_EARNING -> Icons.Filled.TrendingUp
                    }
                    Tab(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        text = {
                            Text(
                                tab.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (selectedTab == tab) FontWeight.Bold else FontWeight.Medium
                            )
                        },
                        icon = { Icon(icon, contentDescription = tab.label, modifier = Modifier.size(18.dp)) },
                        modifier = Modifier.testTag("leaderboard_tab_${tab.apiKey.lowercase()}")
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        tabSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.utcDateKey.isNotBlank() && selectedTab == LeaderboardType.TODAY_EARNING) {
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
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator()
                            Text("Loading rankings...", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                !state.errorMessage.isNullOrBlank() && state.entries.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            EmptyStateCard(
                                title = "Could Not Load Leaderboard",
                                message = state.errorMessage.orEmpty()
                            )
                            Arena3dSecondaryButton(
                                text = "Retry",
                                onClick = { onLoadLeaderboard(selectedTab, true, false) },
                                modifier = Modifier.testTag("leaderboards_retry_button")
                            )
                        }
                    }
                }

                state.entries.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        EmptyStateCard(
                            title = "No Rankings Yet",
                            message = when (selectedTab) {
                                LeaderboardType.HIGH_BCP -> "Players with BCP balances will appear here."
                                LeaderboardType.MOST_REFER -> "Invite friends to appear on the referral leaderboard."
                                LeaderboardType.TODAY_EARNING -> "Complete eligible tasks or quizzes today (UTC) to rank #1."
                            }
                        )
                    }
                }

                else -> {
                    val topThree = state.entries.take(3)
                    val remaining = state.entries.drop(3)

                    LazyColumn(
                        modifier = Modifier.fillMaxSize().testTag("leaderboards_list"),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item(key = "podium") {
                            LeaderboardPodiumRow(topThree = topThree, currentUserId = currentUserId)
                        }

                        if (state.currentUserEntry != null) {
                            item(key = "my_rank") {
                                val me = state.currentUserEntry
                                Arena3dCard(
                                    accentColor = EmeraldPrimary,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        StatusPill(
                                            text = "YOU #${me.rank}",
                                            containerColor = EmeraldPrimary.copy(alpha = 0.16f),
                                            contentColor = EmeraldPrimary
                                        )
                                        LeaderboardAvatar(
                                            name = me.displayName,
                                            photoUrl = me.photoUrl,
                                            size = 36.dp,
                                            ringColor = EmeraldPrimary
                                        )
                                        Text(
                                            me.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            me.metricLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = EmeraldPrimary
                                        )
                                    }
                                }
                            }
                        }

                        items(remaining, key = { "${selectedTab.apiKey}_${it.userId}" }) { item ->
                            val isMe = item.userId == currentUserId
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isMe) EmeraldPrimary.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (isMe) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier.fillMaxWidth().testTag("leaderboard_row_${item.rank}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = "#${item.rank}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.width(36.dp)
                                    )
                                    LeaderboardAvatar(
                                        name = item.displayName,
                                        photoUrl = item.photoUrl,
                                        size = 40.dp,
                                        ringColor = if (isMe) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isMe) "${item.displayName} (You)" else item.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = item.metricLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = when (selectedTab) {
                                            LeaderboardType.HIGH_BCP -> EmeraldPrimary
                                            LeaderboardType.MOST_REFER -> DiamondCyan
                                            LeaderboardType.TODAY_EARNING -> IndigoAccent
                                        }
                                    )
                                }
                            }
                        }

                        if (state.hasMore) {
                            item(key = "load_more") {
                                Arena3dSecondaryButton(
                                    text = if (state.loadingMore) "Loading..." else "Load More (${state.entries.size}/${state.totalCount})",
                                    enabled = !state.loadingMore,
                                    onClick = { onLoadLeaderboard(selectedTab, false, true) },
                                    modifier = Modifier.fillMaxWidth().testTag("leaderboards_load_more_button")
                                )
                            }
                        }
                        item(key = "bottom_spacer") {
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LeaderboardPodiumRow(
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
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        ordered.forEach { (item, medalColor, rank) ->
            val isMe = item.userId == currentUserId
            val isChampion = rank == 1
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    if (isChampion) 2.dp else 1.dp,
                    if (isMe) EmeraldPrimary else medalColor.copy(alpha = 0.7f)
                ),
                tonalElevation = if (isChampion) 6.dp else 2.dp,
                modifier = Modifier
                    .weight(1f)
                    .testTag("leaderboard_podium_$rank")
            ) {
                Column(
                    modifier = Modifier
                        .background(
                            Brush.verticalGradient(
                                listOf(medalColor.copy(alpha = 0.16f), Color.Transparent)
                            )
                        )
                        .padding(horizontal = 8.dp, vertical = if (isChampion) 14.dp else 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPill(
                        text = "#$rank",
                        containerColor = medalColor.copy(alpha = 0.22f),
                        contentColor = medalColor
                    )
                    LeaderboardAvatar(
                        name = item.displayName,
                        photoUrl = item.photoUrl,
                        size = if (isChampion) 54.dp else 44.dp,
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
private fun LeaderboardAvatar(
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
                modifier = Modifier.fillMaxSize().clip(CircleShape)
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
