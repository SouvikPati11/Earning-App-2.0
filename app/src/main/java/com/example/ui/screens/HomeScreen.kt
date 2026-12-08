package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import com.example.data.model.AppConfigPayload
import com.example.data.model.BcpWallet
import com.example.data.model.Campaign
import com.example.data.model.EarningTask
import com.example.data.model.LudoMode
import com.example.data.model.RewardConfig
import com.example.data.model.TaskLifecycleStatus
import com.example.data.model.TaskSubmission
import com.example.data.model.UserProfile
import com.example.data.model.WalletTransaction
import com.example.domain.TaskFilterLogic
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
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldDeepLight
import com.example.ui.theme.WalletNavyStart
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
    submissions: List<TaskSubmission>,
    campaigns: List<Campaign>,
    announcements: List<Announcement>,
    appConfig: AppConfigPayload,
    rewardConfigs: Map<String, RewardConfig>,
    checkedInToday: Boolean,
    scratchUsedToday: Int,
    spinUsedToday: Int,
    adsWatchedToday: Int,
    unreadNotifications: Int,
    onNavigateEarnTab: (EarnTab) -> Unit,
    onNavigateTasks: () -> Unit,
    onNavigateWithdraw: () -> Unit,
    onNavigateLudo: () -> Unit,
    onStartLocalPractice: (LudoMode) -> Unit,
    onStartLocalPassAndPlay: (LudoMode) -> Unit,
    onNavigateWallet: () -> Unit,
    onNavigateNotifications: () -> Unit,
    onQuickCheckin: () -> Unit
) {
    val profile = (profileState as? UiState.Success)?.data
    val wallet = (walletState as? UiState.Success)?.data ?: BcpWallet()
    val recentTx = ((transactionsState as? UiState.Success)?.data ?: emptyList()).take(4)
    val allActiveTasks = (tasksState as? UiState.Success)?.data ?: emptyList()

    val openTasks = remember(allActiveTasks, submissions) {
        allActiveTasks.filter { task ->
            val st = TaskFilterLogic.classifyTaskStatus(task.id, submissions)
            st == TaskLifecycleStatus.AVAILABLE || st == TaskLifecycleStatus.REJECTED
        }
    }
    val featuredTasks = openTasks.take(3)

    val displayName = profile?.displayName?.ifBlank { "Student Player" } ?: "Student Player"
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
        // Welcome Header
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
                                .size(48.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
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
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(999.dp))
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onNavigateNotifications)
                        .testTag("home_notifications_shortcut")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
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

        // Unified BCP Wallet Hero Card
        item {
            if (walletState is UiState.Loading) {
                ShimmerPlaceholder(height = 200.dp, cornerRadius = 26.dp)
            } else {
                BcpWalletHeroCard(
                    wallet = wallet,
                    onEarnClick = { onNavigateEarnTab(EarnTab.CHECKIN) },
                    onWithdrawClick = onNavigateWithdraw,
                    onHistoryClick = onNavigateWallet
                )
            }
        }

        // Daily Earning Strip & Progress
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(20.dp),
                tonalElevation = 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Daily Activity Progress", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (dailyActivitiesCompleted == 4) "All 4 daily earning modules completed today!"
                                else "Keep your streak going — check-in, scratch, spin & ads",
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
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Campaign,
                                contentDescription = "Announcement",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ann.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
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

        // Quick Launch Grid (6 Core Modules)
        item {
            val scratchLimit = rewardConfigs["scratch_card"]?.dailyLimit ?: 3L
            val spinLimit = rewardConfigs["spin_wheel"]?.dailyLimit ?: 3L
            SectionHeader(title = "Daily Earning Hub", subtitle = "Consistent student rewards across all modules")
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionTile(
                        icon = if (checkedInToday) Icons.Filled.CheckCircle else Icons.Filled.CalendarToday,
                        label = if (checkedInToday) "Checked In" else "Check-In",
                        badge = when {
                            !appConfig.checkinEnabled -> "Paused"
                            checkedInToday -> "Done"
                            else -> "Claim Daily"
                        },
                        accent = EmeraldPrimary,
                        modifier = Modifier.weight(1f).testTag("home_checkin_tile"),
                        onClick = { if (checkedInToday) onNavigateEarnTab(EarnTab.CHECKIN) else onQuickCheckin() }
                    )
                    QuickActionTile(
                        icon = Icons.Filled.TouchApp,
                        label = "Scratch",
                        badge = if (!appConfig.scratchEnabled) "Paused" else "$scratchUsedToday/$scratchLimit left",
                        accent = GoldDeepLight,
                        modifier = Modifier.weight(1f).testTag("home_scratch_tile"),
                        onClick = { onNavigateEarnTab(EarnTab.SCRATCH) }
                    )
                    QuickActionTile(
                        icon = Icons.Filled.AutoAwesome,
                        label = "Spin Wheel",
                        badge = if (!appConfig.spinEnabled) "Paused" else "$spinUsedToday/$spinLimit spun",
                        accent = MaterialTheme.colorScheme.tertiary,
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
                        badge = if (!appConfig.tasksEnabled) "Paused" else "${openTasks.size} open",
                        accent = Color(0xFFE11D48),
                        modifier = Modifier.weight(1f).testTag("home_tasks_tile"),
                        onClick = onNavigateTasks
                    )
                    QuickActionTile(
                        icon = Icons.Filled.OndemandVideo,
                        label = "Watch Ads",
                        badge = if (!appConfig.adsEnabled) "Paused" else "$adsWatchedToday watched",
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f).testTag("home_ads_tile"),
                        onClick = { onNavigateEarnTab(EarnTab.WATCH_AD) }
                    )
                    QuickActionTile(
                        icon = Icons.Filled.Casino,
                        label = "Ludo Arena",
                        badge = "${profile?.ludoWins ?: 0} wins",
                        accent = EmeraldPrimary,
                        modifier = Modifier.weight(1f).testTag("home_ludo_tile"),
                        onClick = onNavigateLudo
                    )
                }
            }
        }

        // Featured Campaigns Carousel (when present)
        if (campaigns.isNotEmpty()) {
            item {
                SectionHeader(title = "Featured Opportunities", subtitle = "Sponsored student campaigns")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(campaigns, key = { it.id }) { cmp ->
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            tonalElevation = 1.dp,
                            modifier = Modifier
                                .width(260.dp)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
                                .clickable { onNavigateEarnTab(EarnTab.CHECKIN) }
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusPill(
                                        text = cmp.sponsorName.uppercase(),
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    StatusPill(
                                        text = "+${cmp.rewardPerUserBcp} BCP",
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                                Text(cmp.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = cmp.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Gaming Arena Banner + Quick Mode Chips
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(22.dp))
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(148.dp)
                            .clickable(onClick = onNavigateLudo)
                            .testTag("home_ludo_banner")
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_ludo_arena_banner),
                            contentDescription = "Ludo Arena",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            WalletNavyStart.copy(alpha = 0.25f),
                                            WalletNavyStart.copy(alpha = 0.85f)
                                        )
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            StatusPill(
                                text = "AI PRACTICE • PASS & PLAY • ONLINE ROOMS",
                                containerColor = Color(0xFF10B981).copy(alpha = 0.28f),
                                contentColor = Color(0xFFA7F3D0)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Gaming Arena — Ludo",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Challenge bots, pass-and-play with friends, or host 2P–4P rooms.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color(0xFFE2E8F0)
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Filled.PlayCircle,
                                    contentDescription = "Open Ludo",
                                    tint = Color(0xFFFBBF24),
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onStartLocalPractice(LudoMode.TWO_PLAYER)
                                onNavigateLudo()
                            },
                            modifier = Modifier.weight(1f).testTag("home_quick_ai_ludo")
                        ) {
                            Icon(Icons.Filled.SmartToy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Play vs AI", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                onStartLocalPassAndPlay(LudoMode.TWO_PLAYER)
                                onNavigateLudo()
                            },
                            modifier = Modifier.weight(1f).testTag("home_quick_pass_play_ludo")
                        ) {
                            Icon(Icons.Filled.Group, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pass & Play", maxLines = 1)
                        }
                    }
                }
            }
        }

        // Featured Available Tasks (excludes already completed/pending tasks!)
        item {
            SectionHeader(
                title = "Open Missions",
                subtitle = "Verified tasks reward withdrawal-eligible BCP",
                actionText = "All Tasks",
                onActionClick = onNavigateTasks
            )
        }

        if (tasksState is UiState.Loading) {
            item { ShimmerPlaceholder(height = 78.dp) }
        } else if (featuredTasks.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "You're All Caught Up on Tasks",
                    message = "All current missions are completed or under review. Check back soon or earn daily via Check-in, Scratch & Spin."
                )
            }
        } else {
            items(featuredTasks, key = { it.id }) { task ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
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
                            Text(task.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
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
                title = "Recent Activity",
                subtitle = "Latest verified BCP credits & debits",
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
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
                            color = if (isDebit) MaterialTheme.colorScheme.error else EmeraldPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        item {
            StudentTipBanner(
                title = "Smart Student Tip",
                tip = "Prioritize Approved Tasks for withdrawal-eligible BCP, protect your 7-day check-in streak, and double-check reference IDs before submitting."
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
        tonalElevation = 1.dp,
        modifier = modifier
            .height(108.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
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
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
