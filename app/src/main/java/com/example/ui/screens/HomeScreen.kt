package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.UiState
import com.example.data.model.Announcement
import com.example.data.model.BcpWallet
import com.example.data.model.EarningTask
import com.example.data.model.UserProfile
import com.example.data.model.WalletTransaction
import com.example.ui.components.BcpWalletHeroCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.ShimmerPlaceholder
import com.example.ui.components.StatusPill
import com.example.ui.components.StudentTipBanner
import com.example.ui.components.formatBcp
import com.example.ui.components.formatTimestamp
import com.example.ui.components.pressableScale
import com.example.ui.components.rememberMotionEnabled
import java.util.Calendar

private fun greetingForHour(hour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): String = when {
    hour < 12 -> "Good morning,"
    hour < 17 -> "Good afternoon,"
    else -> "Good evening,"
}

@Composable
fun HomeScreen(
    profileState: UiState<UserProfile?>,
    walletState: UiState<BcpWallet>,
    transactionsState: UiState<List<WalletTransaction>>,
    tasksState: UiState<List<EarningTask>>,
    announcements: List<Announcement>,
    checkedInToday: Boolean,
    scratchUsedToday: Int,
    spinUsedToday: Int,
    adsWatchedToday: Int,
    unreadNotifications: Int,
    onNavigateEarnTab: (EarnTab) -> Unit,
    onNavigateTasks: () -> Unit,
    onNavigateWithdraw: () -> Unit,
    onNavigateLudo: () -> Unit,
    onNavigateWallet: () -> Unit,
    onNavigateNotifications: () -> Unit,
    onQuickCheckin: () -> Unit
) {
    val profile = (profileState as? UiState.Success)?.data
    val wallet = (walletState as? UiState.Success)?.data ?: BcpWallet()
    val recentTx = ((transactionsState as? UiState.Success)?.data ?: emptyList()).take(4)
    val featuredTasks = ((tasksState as? UiState.Success)?.data ?: emptyList()).take(3)
    val displayName = profile?.displayName?.ifBlank { "Arena Player" } ?: "Arena Player"
    val dailyActivitiesCompleted = listOf(
        checkedInToday,
        scratchUsedToday > 0,
        spinUsedToday > 0,
        adsWatchedToday > 0
    ).count { it }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Personalized Student Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!profile?.photoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = profile?.photoUrl,
                            contentDescription = "Profile Avatar",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = displayName.firstOrNull()?.uppercase() ?: "B",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = greetingForHour(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = displayName,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onNavigateNotifications)
                        .testTag("home_notifications_shortcut")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Notifications,
                            contentDescription = "Notifications",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        if (unreadNotifications > 0) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "$unreadNotifications",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Single BCP Wallet Hero Card
        item {
            if (walletState is UiState.Loading) {
                ShimmerPlaceholder(height = 200.dp, cornerRadius = 26.dp)
            } else {
                BcpWalletHeroCard(
                    wallet = wallet,
                    onEarnClick = { onNavigateEarnTab(EarnTab.CHECKIN) },
                    onWithdrawClick = onNavigateWithdraw
                )
            }
        }

        // Daily Earning Progress Card
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Daily Activity Progress", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (dailyActivitiesCompleted == 4) "All daily earning modules touched today!"
                                else "Complete check-in, scratch, spin & ads daily",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(
                            text = "$dailyActivitiesCompleted / 4",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { dailyActivitiesCompleted / 4f },
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                    )
                }
            }
        }

        // Announcements Banner
        if (announcements.isNotEmpty()) {
            item {
                val ann = announcements.first()
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Campaign,
                                contentDescription = "Announcement",
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ann.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = ann.body,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Quick Launch Grid (All 6 Core Activities)
        item {
            SectionHeader(title = "Quick Launch", subtitle = "Jump straight into earning or Ludo")
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionTile(
                        icon = Icons.Filled.CalendarToday,
                        label = if (checkedInToday) "Checked In" else "Check-In",
                        badge = if (checkedInToday) "Done" else "Daily",
                        accent = Color(0xFF00D084),
                        modifier = Modifier.weight(1f).testTag("home_checkin_tile"),
                        onClick = { if (checkedInToday) onNavigateEarnTab(EarnTab.CHECKIN) else onQuickCheckin() }
                    )
                    QuickActionTile(
                        icon = Icons.Filled.TouchApp,
                        label = "Scratch",
                        badge = "$scratchUsedToday played",
                        accent = Color(0xFFF5B700),
                        modifier = Modifier.weight(1f).testTag("home_scratch_tile"),
                        onClick = { onNavigateEarnTab(EarnTab.SCRATCH) }
                    )
                    QuickActionTile(
                        icon = Icons.Filled.AutoAwesome,
                        label = "Spin Wheel",
                        badge = "$spinUsedToday spun",
                        accent = Color(0xFF6366F1),
                        modifier = Modifier.weight(1f).testTag("home_spin_tile"),
                        onClick = { onNavigateEarnTab(EarnTab.SPIN) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionTile(
                        icon = Icons.Filled.Assignment,
                        label = "Tasks",
                        badge = "${featuredTasks.size} open",
                        accent = Color(0xFFF43F5E),
                        modifier = Modifier.weight(1f).testTag("home_tasks_tile"),
                        onClick = onNavigateTasks
                    )
                    QuickActionTile(
                        icon = Icons.Filled.OndemandVideo,
                        label = "Watch Ads",
                        badge = "Bonus BCP",
                        accent = Color(0xFF0EA5E9),
                        modifier = Modifier.weight(1f).testTag("home_ads_tile"),
                        onClick = { onNavigateEarnTab(EarnTab.WATCH_AD) }
                    )
                    QuickActionTile(
                        icon = Icons.Filled.Casino,
                        label = "Ludo Arena",
                        badge = "${profile?.ludoWins ?: 0} wins",
                        accent = Color(0xFF10B981),
                        modifier = Modifier.weight(1f).testTag("home_ludo_tile"),
                        onClick = onNavigateLudo
                    )
                }
            }
        }

        // Ludo Arena Feature Banner
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onNavigateLudo)
                    .testTag("home_ludo_banner")
            ) {
                Box(modifier = Modifier.fillMaxWidth().height(156.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.img_ludo_arena_banner),
                        contentDescription = "Ludo Arena",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF080D1A).copy(alpha = 0.65f))
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatusPill(
                            text = "2P • 3P • 4P ROOMS & BOT PRACTICE",
                            containerColor = Color(0xFF00D084).copy(alpha = 0.25f),
                            contentColor = Color(0xFF7DF7C4)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Play Ludo Arena",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Color.White
                                )
                                Text(
                                    text = "Share room codes with classmates, win matches, or practice offline.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFFCBD5E1)
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.PlayCircle,
                                contentDescription = "Open Ludo",
                                tint = Color(0xFFF5B700),
                                modifier = Modifier.size(40.dp)
                            )
                        }
                    }
                }
            }
        }

        // Featured Tasks
        item {
            SectionHeader(
                title = "Approved Tasks",
                subtitle = "Verified tasks reward withdrawal-eligible BCP",
                actionText = "See All",
                onActionClick = onNavigateTasks
            )
        }

        if (tasksState is UiState.Loading) {
            item { ShimmerPlaceholder(height = 78.dp) }
        } else if (featuredTasks.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Active Tasks Right Now",
                    message = "Check back soon for new campus or partner tasks, or complete today's Check-in, Scratch & Spin."
                )
            }
        } else {
            items(featuredTasks, key = { it.id }) { task ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onNavigateTasks)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Assignment,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(task.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = task.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusPill(
                            text = "+${task.rewardBcp} BCP",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        // Recent Transactions
        item {
            SectionHeader(
                title = "Recent Transactions",
                subtitle = "Latest BCP credits & debits",
                actionText = "Full Ledger",
                onActionClick = onNavigateWallet
            )
        }

        if (recentTx.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "Your Ledger Is Fresh",
                    message = "Claim your Daily Check-in or play a Scratch Card to create your first auditable ledger entry.",
                    showArtwork = true
                )
            }
        } else {
            items(recentTx, key = { it.id }) { tx ->
                val isDebit = tx.type.contains("DEBIT") || tx.type.contains("RESERVE") || tx.type.contains("ENTRY") || tx.type == "REVERSAL"
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isDebit) MaterialTheme.colorScheme.errorContainer
                                    else MaterialTheme.colorScheme.primaryContainer
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isDebit) Icons.AutoMirrored.Filled.CallMade else Icons.AutoMirrored.Filled.CallReceived,
                                contentDescription = if (isDebit) "Debit" else "Credit",
                                tint = if (isDebit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tx.description, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "${tx.source} • ${formatTimestamp(tx.createdAt)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "${if (isDebit) "-" else "+"}${formatBcp(tx.amount)} BCP",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isDebit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Student Tip Banner
        item {
            StudentTipBanner(
                title = "Smart Student Tip",
                tip = "Prioritize Approved Tasks for withdrawal-eligible BCP, keep your 7-day check-in streak alive for rising daily bonuses, and double-check reference IDs before submitting."
            )
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    badge: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val motionEnabled = rememberMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 2.dp,
        modifier = modifier
            .height(106.dp)
            .pressableScale(interaction, motionEnabled = motionEnabled)
            .clip(RoundedCornerShape(18.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
