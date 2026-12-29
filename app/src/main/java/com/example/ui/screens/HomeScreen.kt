package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.ArenaCompactAdSlot
import com.example.core.UiState
import com.example.core.UnifiedAdsManager
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.DiamondConfigPayload
import com.example.data.model.DiamondWallet
import com.example.data.model.AdPlacementKeys
import com.example.data.model.Announcement
import com.example.data.model.AppConfigPayload
import com.example.data.model.BcpWallet
import com.example.data.model.Campaign
import com.example.data.model.CmsPageConfig
import com.example.data.model.CustomCmsPage
import com.example.data.model.EarningTask
import com.example.data.model.MiniGameKeys
import com.example.data.model.MiniGameRule
import com.example.data.model.ReferralSettingsPayload
import com.example.data.model.RewardConfig
import com.example.data.model.TaskLifecycleStatus
import com.example.data.model.TaskSubmission
import com.example.data.model.UserProfile
import com.example.data.model.WalletTransaction
import com.example.domain.TaskFilterLogic
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.ArenaRadialRingCanvas
import com.example.ui.components.BcpWalletHeroCard
import com.example.ui.components.DiamondBalanceCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.ShimmerPlaceholder
import com.example.ui.components.StatusPill
import com.example.ui.components.StudentTipBanner
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatBcp
import com.example.ui.components.formatStatusLabel
import com.example.ui.components.formatTimestamp
import com.example.ui.components.formatUserTransactionSource
import com.example.ui.components.sanitizeUserTransactionDescription
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldDeepLight
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.IndigoSkirt
import com.example.ui.theme.VaultTextLight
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
    referralSettings: ReferralSettingsPayload = ReferralSettingsPayload(),
    adMobSettings: AdMobSettingsPayload = AdMobSettingsPayload(),
    diamondWallet: DiamondWallet = DiamondWallet(),
    diamondConfig: DiamondConfigPayload = DiamondConfigPayload(),
    unifiedAdsManager: UnifiedAdsManager? = null,
    cmsPage: CmsPageConfig = CmsPageConfig(),
    customPages: List<CustomCmsPage> = emptyList(),
    checkedInToday: Boolean,
    scratchUsedToday: Int,
    spinUsedToday: Int,
    adsWatchedToday: Int,
    unreadNotifications: Int,
    quizRule: MiniGameRule = MiniGameRule(
        gameKey = MiniGameKeys.QUIZ,
        title = "Quiz",
        subtitle = "Pick a category & earn BCP per question",
        rewardBcp = 5L
    ),
    quizCategoryCount: Int = 0,
    onNavigateEarnTab: (EarnTab) -> Unit,
    onNavigateTasks: () -> Unit,
    onNavigateReferral: () -> Unit = {},
    onNavigateWithdraw: () -> Unit,
    onNavigateLudo: () -> Unit,
    onNavigateQuiz: () -> Unit = {},
    onNavigateLeaderboards: () -> Unit = {},
    onNavigateWallet: () -> Unit,
    onNavigateNotifications: () -> Unit,
    onOpenCustomPage: (String) -> Unit = {},
    onQuickCheckin: () -> Unit,
    campaignsError: String? = null
) {
    val uriHandler = LocalUriHandler.current
    var selectedCampaign by remember { mutableStateOf<Campaign?>(null) }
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
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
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
                ShimmerPlaceholder(height = 200.dp, cornerRadius = 28.dp)
            } else {
                BcpWalletHeroCard(
                    wallet = wallet,
                    onEarnClick = { onNavigateEarnTab(EarnTab.CHECKIN) },
                    onWithdrawClick = onNavigateWithdraw,
                    onHistoryClick = onNavigateWallet
                )
            }
        }

        // Independent Diamond Utility Balance Card (Task Creation Only • Not Withdrawable)
        item {
            DiamondBalanceCard(
                diamondWallet = diamondWallet,
                taskFeeDiamonds = diamondConfig.taskCreationFeeDiamonds,
                actionLabel = "Tasks",
                actionTestTag = "home_diamond_tasks_button",
                onActionClick = onNavigateTasks
            )
        }

        // Asymmetric Bento Row: Daily Quest Ring + Invite & Earn Referral Card
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Arena3dCard(
                    modifier = Modifier.weight(1.1f),
                    cornerRadius = 22.dp,
                    elevation = 5.dp,
                    accentColor = EmeraldPrimary,
                    contentPadding = PaddingValues(14.dp),
                    onClick = { onNavigateEarnTab(EarnTab.CHECKIN) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ArenaRadialRingCanvas(
                            progress = dailyActivitiesCompleted / 4f,
                            centerLabel = "$dailyActivitiesCompleted/4",
                            centerSubLabel = "TODAY",
                            primaryColor = EmeraldBright,
                            size = 66.dp,
                            strokeWidth = 7.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Daily Quest",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = if (dailyActivitiesCompleted == 4) "Completed!" else "Check-in, scratch, spin & ad",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Arena3dCard(
                    modifier = Modifier
                        .weight(0.95f)
                        .testTag("home_referral_card"),
                    cornerRadius = 22.dp,
                    elevation = 5.dp,
                    accentColor = GoldDeepLight,
                    contentPadding = PaddingValues(14.dp),
                    onClick = onNavigateReferral
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Arena3dIconBadge(
                            icon = Icons.Filled.CardGiftcard,
                            accent = GoldDeepLight,
                            size = 38.dp,
                            iconSize = 20.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Invite",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = "+${referralSettings.referrerRewardBcp} BCP",
                                style = MaterialTheme.typography.labelLarge,
                                color = GoldDeepLight,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "${profile?.referralCount ?: 0} friends joined",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }

        // Announcements Banner
        if (announcements.isNotEmpty()) {
            item {
                val ann = announcements.first()
                Arena3dCard(
                    cornerRadius = 20.dp,
                    elevation = 4.dp,
                    accentColor = GoldAccent,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Arena3dIconBadge(
                            icon = Icons.Filled.Campaign,
                            accent = GoldDeepLight,
                            size = 40.dp,
                            iconSize = 20.dp
                        )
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
            SectionHeader(
                title = cmsPage.heading.ifBlank { "Daily Rewards" },
                subtitle = cmsPage.description.ifBlank { "Earn BCP Points daily" },
                actionText = if (cmsPage.buttonVisible && cmsPage.buttonLabel.isNotBlank()) cmsPage.buttonLabel else null,
                onActionClick = if (cmsPage.buttonVisible && cmsPage.buttonLabel.isNotBlank()) {
                    { onNavigateEarnTab(EarnTab.CHECKIN) }
                } else null
            )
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
                            rewardConfigs["daily_checkin"]?.requireRewardedAd == true -> "Ad Unlock"
                            else -> "Claim"
                        },
                        accent = EmeraldPrimary,
                        modifier = Modifier.weight(1f).testTag("home_checkin_tile"),
                        onClick = { if (checkedInToday) onNavigateEarnTab(EarnTab.CHECKIN) else onQuickCheckin() }
                    )
                    QuickActionTile(
                        icon = Icons.Filled.TouchApp,
                        label = "Scratch",
                        badge = if (!appConfig.scratchEnabled) "Paused" else "$scratchUsedToday/$scratchLimit used",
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
                        accent = CoralDanger,
                        modifier = Modifier.weight(1f).testTag("home_tasks_tile"),
                        onClick = onNavigateTasks
                    )
                    QuickActionTile(
                        icon = Icons.Filled.OndemandVideo,
                        label = "Watch Ads",
                        badge = if (!adMobSettings.adsEnabled) "Paused" else "$adsWatchedToday watched",
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f).testTag("home_ads_tile"),
                        onClick = { onNavigateEarnTab(EarnTab.WATCH_AD) }
                    )
                    QuickActionTile(
                        icon = Icons.Filled.Casino,
                        label = "Game",
                        badge = if (!appConfig.ludoEnabled) "Paused" else "Play & Win",
                        accent = GamePointsTeal,
                        modifier = Modifier.weight(1f).testTag("home_ludo_tile"),
                        onClick = onNavigateLudo
                    )
                }
            }
        }

        // Dedicated Quiz Challenge Section (Separate from Game Page)
        item {
            SectionHeader(
                title = "Quiz Challenge",
                subtitle = "Answer MCQs & watch a Rewarded Ad to earn BCP"
            )
            Spacer(Modifier.height(10.dp))
            Arena3dCard(
                cornerRadius = 22.dp,
                elevation = 5.dp,
                accentColor = IndigoAccent,
                contentPadding = PaddingValues(16.dp),
                modifier = Modifier.testTag("home_quiz_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Arena3dIconBadge(
                        icon = Icons.Filled.Quiz,
                        accent = IndigoAccent,
                        contentDescription = quizRule.title,
                        size = 46.dp,
                        iconSize = 23.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = quizRule.title.ifBlank { "BCP Quiz" },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = quizRule.subtitle.ifBlank { "Choose a category and answer questions to earn points." },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "Categories",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (quizCategoryCount > 0) "$quizCategoryCount Active" else "Available",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "Reward Points",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "+${quizRule.rewardBcp} BCP / Q",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = EmeraldPrimary
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Tactile3dButton(
                    text = if (quizRule.enabled) "Play Quiz" else "Quiz Paused",
                    icon = Icons.Filled.PlayArrow,
                    enabled = quizRule.enabled,
                    onClick = onNavigateQuiz,
                    containerColor = IndigoAccent,
                    skirtColor = IndigoSkirt,
                    height = 46.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_quiz_button")
                )
            }
        }

        // Leaderboards Entry Point Card
        item {
            Arena3dCard(
                cornerRadius = 22.dp,
                elevation = 5.dp,
                accentColor = GoldDeepLight,
                contentPadding = PaddingValues(16.dp),
                onClick = onNavigateLeaderboards,
                modifier = Modifier.testTag("home_leaderboards_button")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Arena3dIconBadge(
                        icon = Icons.Filled.EmojiEvents,
                        accent = GoldDeepLight,
                        contentDescription = "Leaderboards",
                        size = 46.dp,
                        iconSize = 23.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Leaderboards",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "High BCP • Most Refer • Today Earning",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    StatusPill(
                        text = "TOP 3",
                        containerColor = GoldAccent.copy(alpha = 0.2f),
                        contentColor = GoldDeepLight
                    )
                }
            }
        }

        // Admin-created Custom CMS Pages quick-access carousel
        val visibleCustomPages = customPages.filter { it.enabled && it.showInNav }
        if (visibleCustomPages.isNotEmpty()) {
            item {
                SectionHeader(title = "Explore Highlights", subtitle = "Guides, updates & campus events")
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(visibleCustomPages, key = { it.id }) { page ->
                        Arena3dCard(
                            modifier = Modifier
                                .width(236.dp)
                                .testTag("home_custom_page_${page.id}"),
                            cornerRadius = 18.dp,
                            elevation = 4.dp,
                            accentColor = MaterialTheme.colorScheme.primary,
                            contentPadding = PaddingValues(14.dp),
                            onClick = { onOpenCustomPage(page.id) }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Arena3dIconBadge(
                                    icon = Icons.Filled.Article,
                                    accent = MaterialTheme.colorScheme.primary,
                                    size = 36.dp,
                                    iconSize = 18.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = page.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (page.heading.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = page.heading,
                                    style = MaterialTheme.typography.bodySmall,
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

        // Active Campaigns Section (Firestore-backed, non-expired only)
        if (!campaignsError.isNullOrBlank() || campaigns.isNotEmpty()) {
            item {
                val dateFmt = remember {
                    java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.US).apply {
                        timeZone = java.util.TimeZone.getTimeZone("UTC")
                    }
                }
                SectionHeader(title = "Active Campaigns", subtitle = "Tap any campaign to view full details")
                Spacer(Modifier.height(10.dp))
                if (!campaignsError.isNullOrBlank() && campaigns.isEmpty()) {
                    EmptyStateCard(
                        title = "Campaigns Unavailable",
                        message = campaignsError
                    )
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.testTag("home_campaigns_carousel")
                    ) {
                        items(campaigns, key = { it.id }) { cmp ->
                            val rewardBadge = cmp.rewardInfo.ifBlank {
                                if (cmp.rewardPerUserBcp > 0L) "+${cmp.rewardPerUserBcp} BCP" else ""
                            }
                            Arena3dCard(
                                modifier = Modifier.width(272.dp).testTag("home_campaign_card_${cmp.id}"),
                                cornerRadius = 20.dp,
                                elevation = 4.dp,
                                accentColor = MaterialTheme.colorScheme.primary,
                                contentPadding = PaddingValues(14.dp),
                                onClick = { selectedCampaign = cmp }
                            ) {
                                if (cmp.imageUrl.isNotBlank()) {
                                    coil.compose.AsyncImage(
                                        model = cmp.imageUrl,
                                        contentDescription = cmp.title,
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(110.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                    Spacer(Modifier.height(10.dp))
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusPill(
                                        text = "ACTIVE",
                                        containerColor = EmeraldPrimary.copy(alpha = 0.14f),
                                        contentColor = EmeraldPrimary
                                    )
                                    if (rewardBadge.isNotBlank()) {
                                        StatusPill(
                                            text = rewardBadge,
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = cmp.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = cmp.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (cmp.endAtMillis > 0L) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "Ends ${dateFmt.format(java.util.Date(cmp.endAtMillis))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "View Details →",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Ludo Game Contest Hero Banner
        item {
            Arena3dCard(
                cornerRadius = 24.dp,
                elevation = 4.dp,
                accentColor = GamePointsTeal,
                contentPadding = PaddingValues(0.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(166.dp)
                        .clickable(onClick = onNavigateLudo)
                        .testTag("home_ludo_banner")
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_ludo_contest_3d_1796726237105),
                        contentDescription = "Ludo Game Contests",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        WalletNavyStart.copy(alpha = 0.18f),
                                        WalletNavyStart.copy(alpha = 0.88f)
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(
                                text = "CONTESTS",
                                containerColor = EmeraldBright.copy(alpha = 0.28f),
                                contentColor = Color.White
                            )
                            StatusPill(
                                text = "${formatBcp(wallet.totalBalance)} BCP",
                                containerColor = GamePointsTeal,
                                contentColor = Color.White
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cmsPage.bannerTitle.ifBlank { "Ludo Game" },
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = cmsPage.bannerSubtitle.ifBlank { "Join Ludo contests to win BCP Points." },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = VaultTextLight
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.PlayCircle,
                                contentDescription = "Open Game",
                                tint = GoldAccent,
                                modifier = Modifier.size(42.dp)
                            )
                        }
                    }
                }
            }
        }

        // Open Missions
        item {
            SectionHeader(
                title = "Tasks",
                subtitle = "Complete verified missions for BCP Points",
                actionText = "All Tasks",
                onActionClick = onNavigateTasks
            )
        }

        if (tasksState is UiState.Loading) {
            item { ShimmerPlaceholder(height = 78.dp) }
        } else if (featuredTasks.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Open Tasks",
                    message = "Check back soon or earn daily via Check-in, Scratch & Spin."
                )
            }
        } else {
            items(featuredTasks, key = { it.id }) { task ->
                Arena3dCard(
                    cornerRadius = 18.dp,
                    elevation = 4.dp,
                    accentColor = MaterialTheme.colorScheme.primary,
                    contentPadding = PaddingValues(14.dp),
                    onClick = onNavigateTasks
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Arena3dIconBadge(
                            icon = Icons.Filled.Assignment,
                            accent = MaterialTheme.colorScheme.primary,
                            size = 42.dp,
                            iconSize = 20.dp
                        )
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

        // Recent Activity
        item {
            SectionHeader(
                title = "Recent Activity",
                subtitle = "Latest BCP Wallet transactions",
                actionText = "View All",
                onActionClick = onNavigateWallet
            )
        }

        if (recentTx.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No Activity Yet",
                    message = "Claim a Daily Check-in or play Scratch Card to get started.",
                    showArtwork = true
                )
            }
        } else {
            items(recentTx, key = { it.id }) { tx ->
                val isDebit = tx.type.contains("DEBIT") || tx.type.contains("RESERVE") || tx.type.contains("ENTRY") || tx.type == "REVERSAL"
                val (txIcon, txAccent) = when {
                    isDebit -> Icons.AutoMirrored.Filled.CallMade to CoralDanger
                    tx.source == "DAILY_CHECKIN" -> Icons.Filled.CalendarToday to EmeraldPrimary
                    tx.source == "SCRATCH_CARD" -> Icons.Filled.TouchApp to GoldDeepLight
                    tx.source == "SPIN_WHEEL" -> Icons.Filled.AutoAwesome to MaterialTheme.colorScheme.tertiary
                    tx.source == "ADMOB_REWARD" || tx.source == "UNITY_AD_REWARD" || tx.source == "WINNER_AD_BONUS" ->
                        Icons.Filled.OndemandVideo to MaterialTheme.colorScheme.primary
                    tx.source == "TASK_REWARD" -> Icons.Filled.Assignment to CoralDanger
                    tx.source == "LUDO_MATCH" -> Icons.Filled.Casino to GamePointsTeal
                    tx.source == "REFERRAL_BONUS" -> Icons.Filled.CardGiftcard to GoldDeepLight
                    else -> Icons.AutoMirrored.Filled.CallReceived to EmeraldPrimary
                }
                Arena3dCard(
                    cornerRadius = 18.dp,
                    elevation = 0.dp,
                    accentColor = txAccent,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Arena3dIconBadge(
                            icon = txIcon,
                            accent = txAccent,
                            contentDescription = formatUserTransactionSource(tx.source),
                            size = 42.dp,
                            iconSize = 20.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sanitizeUserTransactionDescription(tx.description, tx.source),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(3.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = formatUserTransactionSource(tx.source),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = txAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "•",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatTimestamp(tx.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            StatusPill(
                                text = "${if (isDebit) "-" else "+"}${formatBcp(tx.amount)} BCP",
                                containerColor = (if (isDebit) CoralDanger else EmeraldPrimary).copy(alpha = 0.14f),
                                contentColor = if (isDebit) CoralDanger else EmeraldPrimary
                            )
                            if (tx.status.isNotBlank() && tx.status != "COMPLETED") {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = formatStatusLabel(tx.status),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            StudentTipBanner(
                title = "Tip",
                tip = "All rewards, tasks, referrals, and Ludo wins credit your unified BCP Wallet."
            )
        }

        if (unifiedAdsManager != null && adMobSettings.adsEnabled) {
            item(key = "home_banner_ad") {
                ArenaCompactAdSlot(
                    settings = adMobSettings,
                    unifiedAdsManager = unifiedAdsManager,
                    placementKey = AdPlacementKeys.HOME,
                    userRemoveAdsUnlocked = profile?.removeAdsUnlocked == true,
                    modifier = Modifier.testTag("home_banner_ad")
                )
            }
        }
    }

    selectedCampaign?.let { cmp ->
        val dateFmt = remember {
            java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
        }
        val rewardBadge = cmp.rewardInfo.ifBlank {
            if (cmp.rewardPerUserBcp > 0L) "+${cmp.rewardPerUserBcp} BCP" else ""
        }
        AlertDialog(
            onDismissRequest = { selectedCampaign = null },
            title = {
                Text(
                    text = cmp.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (cmp.imageUrl.isNotBlank()) {
                        AsyncImage(
                            model = cmp.imageUrl,
                            contentDescription = cmp.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(
                            text = "ACTIVE",
                            containerColor = EmeraldPrimary.copy(alpha = 0.14f),
                            contentColor = EmeraldPrimary
                        )
                        if (rewardBadge.isNotBlank()) {
                            StatusPill(
                                text = rewardBadge,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    if (cmp.description.isNotBlank()) {
                        Text(
                            text = cmp.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    val scheduleText = buildString {
                        if (cmp.startAtMillis > 0L) append("Starts ${dateFmt.format(java.util.Date(cmp.startAtMillis))}")
                        if (cmp.startAtMillis > 0L && cmp.endAtMillis > 0L) append(" • ")
                        if (cmp.endAtMillis > 0L) append("Ends ${dateFmt.format(java.util.Date(cmp.endAtMillis))}")
                    }
                    if (scheduleText.isNotBlank()) {
                        Text(
                            text = scheduleText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                if (cmp.externalUrl.isNotBlank() && (cmp.externalUrl.startsWith("https://") || cmp.externalUrl.startsWith("http://"))) {
                    TextButton(
                        onClick = {
                            try { uriHandler.openUri(cmp.externalUrl) } catch (_: Exception) { }
                            selectedCampaign = null
                        },
                        modifier = Modifier.testTag("campaign_detail_open_link")
                    ) {
                        Text("Open Link")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { selectedCampaign = null },
                    modifier = Modifier.testTag("campaign_detail_close")
                ) {
                    Text("Close")
                }
            }
        )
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
    Arena3dCard(
        modifier = modifier.height(114.dp),
        cornerRadius = 20.dp,
        elevation = 5.dp,
        accentColor = accent,
        contentPadding = PaddingValues(10.dp),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Arena3dIconBadge(
                icon = icon,
                accent = accent,
                contentDescription = label,
                size = 40.dp,
                iconSize = 20.dp
            )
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
