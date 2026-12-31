package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AssignmentTurnedIn
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Rule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Web
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.UnifiedAdsManager
import com.example.core.findActivity
import com.example.data.model.AccountStatus
import com.example.data.model.AdNetworkType
import com.example.data.model.AdminPermissionArea
import com.example.data.model.AdminRbacHelper
import com.example.data.model.AdminRoleType
import com.example.data.model.BcpWallet
import com.example.data.model.safeEnumValueOf
import com.example.data.model.EarningTask
import com.example.data.model.RewardConfig
import com.example.data.model.SubmissionStatus
import com.example.data.model.TaskSubmission
import com.example.data.model.TaskVerificationMode
import com.example.data.model.TransactionSource
import com.example.data.model.UserProfile
import com.example.data.model.WithdrawalRequest
import com.example.data.model.WithdrawalSettingsPayload
import com.example.data.model.WithdrawalStatus
import com.example.domain.AdminDateFilter
import com.example.domain.AdminStatsCalculator
import com.example.domain.DateRangeMillis
import com.example.domain.WithdrawalDetailsParser
import com.example.ui.components.AdminScreenshotViewerDialog
import com.example.ui.components.AdminTaskProofPreview
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPageHeroHeader
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dSecondaryButton
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatBcp
import com.example.ui.components.formatStatusLabel
import com.example.ui.components.formatTimestamp
import com.example.ui.components.formatTransactionSource
import com.example.ui.theme.AuthGoldBright
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent
import com.example.ui.viewmodel.AdminViewModel
import com.example.ui.viewmodel.AdminWithdrawalsState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow

private enum class AdminTab(val label: String, val icon: ImageVector) {
    OVERVIEW("Dashboard", Icons.Filled.Dashboard),
    USERS("Users", Icons.Filled.People),
    ADS("Ads", Icons.Filled.PlayCircle),
    REWARDS("Rewards", Icons.Filled.CardGiftcard),
    DIAMONDS("Convert", Icons.Filled.SwapHoriz),
    TASKS("Tasks", Icons.Filled.AssignmentTurnedIn),
    YOUTUBE("YouTube", Icons.Filled.OndemandVideo),
    CHAMPIONS("Champions", Icons.Filled.EmojiEvents),
    WITHDRAW_RULES("Withdraw Rules", Icons.Filled.Rule),
    WITHDRAWALS("Payouts", Icons.Filled.Payments),
    AUDIT_LOGS("Audit Logs", Icons.Filled.History),
    CONTESTS("Games", Icons.Filled.SportsEsports),
    CMS("CMS & RBAC", Icons.Filled.AdminPanelSettings)
}

private fun AdminTab.permissionArea(): AdminPermissionArea = when (this) {
    AdminTab.OVERVIEW -> AdminPermissionArea.DASHBOARD
    AdminTab.USERS -> AdminPermissionArea.USERS
    AdminTab.ADS -> AdminPermissionArea.ADS
    AdminTab.REWARDS -> AdminPermissionArea.REWARDS
    AdminTab.DIAMONDS -> AdminPermissionArea.CONVERSION
    AdminTab.TASKS -> AdminPermissionArea.TASKS
    AdminTab.YOUTUBE -> AdminPermissionArea.YOUTUBE
    AdminTab.CHAMPIONS -> AdminPermissionArea.CHAMPIONS
    AdminTab.WITHDRAW_RULES -> AdminPermissionArea.WITHDRAW_RULES
    AdminTab.WITHDRAWALS -> AdminPermissionArea.WITHDRAW_PAYOUTS
    AdminTab.AUDIT_LOGS -> AdminPermissionArea.AUDIT_LOGS
    AdminTab.CONTESTS -> AdminPermissionArea.GAMES
    AdminTab.CMS -> AdminPermissionArea.RBAC
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminPanelScreen(
    adminViewModel: AdminViewModel,
    rewardConfigs: Map<String, RewardConfig>,
    withdrawalSettings: WithdrawalSettingsPayload,
    unifiedAdsManager: UnifiedAdsManager? = null,
    unityS2sVerified: Boolean = false,
    metaSsvVerified: Boolean = false,
    currentAdminRole: String = "SUPER_ADMIN",
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val clipboard = LocalClipboardManager.current
    var selectedTab by remember { mutableStateOf(AdminTab.OVERVIEW) }
    var selectedDateFilter by remember { mutableStateOf(AdminDateFilter.LIFETIME) }
    var customDateRange by remember { mutableStateOf<DateRangeMillis?>(null) }
    var showCustomStartPicker by remember { mutableStateOf(false) }
    var showCustomEndPicker by remember { mutableStateOf(false) }
    var pendingCustomStartMillis by remember { mutableStateOf<Long?>(null) }
    var pendingLimit by remember { mutableIntStateOf(20) }
    var historyLimit by remember { mutableIntStateOf(20) }

    val users by adminViewModel.users.collectAsState()
    val adminUserEarnings by adminViewModel.adminUserEarnings.collectAsState()
    val wallets by adminViewModel.wallets.collectAsState()
    val diamondWallets by adminViewModel.diamondWallets.collectAsState()
    val diamondLedger by adminViewModel.diamondLedger.collectAsState()
    val diamondConfig by adminViewModel.diamondConfig.collectAsState()
    val allTransactions by adminViewModel.allTransactions.collectAsState()
    val allAdClaims by adminViewModel.allAdClaims.collectAsState()
    val recentTransactions by adminViewModel.recentTransactions.collectAsState()
    val tasks by adminViewModel.tasks.collectAsState()
    val champions by adminViewModel.champions.collectAsState()
    val submissions by adminViewModel.submissions.collectAsState()
    val withdrawalsState by adminViewModel.withdrawalsState.collectAsState()
    val withdrawals by adminViewModel.withdrawals.collectAsState()
    val ludoRooms by adminViewModel.ludoRooms.collectAsState()
    val supportRequests by adminViewModel.supportRequests.collectAsState()
    val adminRoles by adminViewModel.adminRoles.collectAsState()
    val auditLogs by adminViewModel.auditLogs.collectAsState()
    val adMobSettings by adminViewModel.adMobSettings.collectAsState()
    val adMobAppIdConfig by adminViewModel.adMobAppIdConfig.collectAsState()
    val adCooldownConfig by adminViewModel.adCooldownConfig.collectAsState()
    val ludoSettings by adminViewModel.ludoSettings.collectAsState()
    val gameContests by adminViewModel.gameContests.collectAsState()
    val miniGamesConfig by adminViewModel.miniGamesConfig.collectAsState()
    val quizConfig by adminViewModel.quizConfig.collectAsState()
    val taskCategoriesConfig by adminViewModel.taskCategoriesConfig.collectAsState()
    val htmlGames by adminViewModel.htmlGames.collectAsState()
    val appConfig by adminViewModel.appConfig.collectAsState()
    val cmsConfig by adminViewModel.cmsConfig.collectAsState()
    val referralSettings by adminViewModel.referralSettings.collectAsState()
    val allReferrals by adminViewModel.allReferrals.collectAsState()
    val allReferralPayouts by adminViewModel.allReferralPayouts.collectAsState()
    val announcements by adminViewModel.announcements.collectAsState()
    val campaigns by adminViewModel.campaigns.collectAsState()
    val inFlightActions by adminViewModel.inFlightActions.collectAsState()
    val analyticsEvents by adminViewModel.analyticsEvents.collectAsState()
    val revenueReports by adminViewModel.revenueReports.collectAsState()
    val networkHealth by remember(unifiedAdsManager) {
        unifiedAdsManager?.networkHealth ?: MutableStateFlow(emptyMap<AdNetworkType, String>())
    }.collectAsState()
    val networkStatus by remember(unifiedAdsManager) {
        unifiedAdsManager?.networkStatus ?: MutableStateFlow(emptyMap<AdNetworkType, com.example.core.AdNetworkStatusSnapshot>())
    }.collectAsState()

    val usersById = remember(users) { users.associateBy { it.userId } }

    var adjustTargetUser by remember { mutableStateOf<UserProfile?>(null) }
    var inspectTargetUser by remember { mutableStateOf<UserProfile?>(null) }
    var editNameTargetUser by remember { mutableStateOf<UserProfile?>(null) }
    var editingTask by remember { mutableStateOf<EarningTask?>(null) }
    var deleteTaskConfirm by remember { mutableStateOf<EarningTask?>(null) }
    var fullScreenProof by remember { mutableStateOf<TaskSubmission?>(null) }
    var showGlobalLedger by remember { mutableStateOf(false) }

    val customDateFormatter = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }

    val overviewStats = remember(
        selectedDateFilter, customDateRange, users, wallets, withdrawals, allTransactions,
        allAdClaims, supportRequests, submissions
    ) {
        AdminStatsCalculator.compute(
            filter = selectedDateFilter,
            users = users,
            wallets = wallets,
            withdrawals = withdrawals,
            transactions = allTransactions,
            adClaims = allAdClaims,
            supportRequests = supportRequests,
            submissions = submissions,
            customRange = customDateRange
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Arena3dCompactButton(
                    text = "Back to App",
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    filled = false,
                    onClick = onBack,
                    modifier = Modifier.testTag("admin_back_button")
                )
                StatusPill(
                    text = if (appConfig.maintenanceMode) "MAINTENANCE ON" else "SYSTEM LIVE",
                    containerColor = if (appConfig.maintenanceMode) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        EmeraldPrimary.copy(alpha = 0.14f)
                    },
                    contentColor = if (appConfig.maintenanceMode) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        EmeraldPrimary
                    }
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dPageHeroHeader(
                title = "BCP Reward Admin",
                subtitle = "Operations, Rewards, Ads & CMS",
                icon = Icons.Filled.Shield,
                badgeText = "${users.size} Users",
                badgeColor = AuthGoldBright,
                logoResId = com.example.R.drawable.ic_launcher_art
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    text = "ROLE: $currentAdminRole",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.testTag("admin_role_badge")
                )
            }
            Spacer(Modifier.height(10.dp))
            val resolvedRole = remember(currentAdminRole) {
                safeEnumValueOf(currentAdminRole, AdminRoleType.MODERATOR)
            }
            val visibleTabs = remember(resolvedRole) {
                AdminTab.entries.filter { tab ->
                    AdminRbacHelper.canPerform(resolvedRole, tab.permissionArea())
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visibleTabs) { tab ->
                    Arena3dPillTab(
                        selected = selectedTab == tab,
                        label = tab.label,
                        icon = tab.icon,
                        onClick = { selectedTab = tab },
                        modifier = Modifier.testTag("admin_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        when (selectedTab) {
            AdminTab.OVERVIEW -> {
                val stats = overviewStats
                val totalEligible = wallets.values.sumOf { it.eligibleBalance }
                val totalAdBcp = wallets.values.sumOf { it.nonCashableBalance }
                val totalPending = wallets.values.sumOf { it.pendingReserved }
                val approvedTasks = submissions.count { it.status == SubmissionStatus.APPROVED.name }
                val pendingSubs = submissions.count { it.status == SubmissionStatus.PENDING.name }
                val activeContestsCount = gameContests.contests.count { it.enabled }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val filterSubtitle = if (selectedDateFilter == AdminDateFilter.CUSTOM &&
                            customDateRange?.startInclusive != null &&
                            customDateRange?.endInclusive != null
                        ) {
                            "${customDateFormatter.format(Date(customDateRange!!.startInclusive!!))} – ${customDateFormatter.format(Date(customDateRange!!.endInclusive!!))}"
                        } else {
                            selectedDateFilter.subtitle
                        }
                        SectionHeader(
                            title = "Overview Statistics",
                            subtitle = "Filter: $filterSubtitle"
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(AdminDateFilter.entries) { filter ->
                                Arena3dPillTab(
                                    selected = selectedDateFilter == filter,
                                    label = filter.label,
                                    onClick = {
                                        selectedDateFilter = filter
                                        if (filter == AdminDateFilter.CUSTOM) {
                                            pendingCustomStartMillis = customDateRange?.startInclusive
                                            showCustomStartPicker = true
                                        }
                                    },
                                    modifier = Modifier.testTag("admin_date_filter_${filter.name.lowercase()}")
                                )
                            }
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            AdminMetricCard(
                                title = if (selectedDateFilter == AdminDateFilter.LIFETIME) "Total Users" else "New Users",
                                value = "${stats.totalUsers}",
                                icon = Icons.Filled.People,
                                accent = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_stat_total_users")
                            )
                            AdminMetricCard(
                                title = "Active Users",
                                value = "${stats.activeUsers}",
                                icon = Icons.Filled.CheckCircle,
                                accent = EmeraldPrimary,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_stat_active_users")
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            AdminMetricCard(
                                title = "Total BCP Available",
                                value = formatBcp(stats.totalBcpAvailable),
                                icon = Icons.Filled.AccountBalanceWallet,
                                accent = EmeraldPrimary,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_stat_bcp_available")
                            )
                            AdminMetricCard(
                                title = "Total BCP Withdrawn",
                                value = formatBcp(stats.totalBcpWithdrawn),
                                icon = Icons.Filled.Payments,
                                accent = IndigoAccent,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_stat_bcp_withdrawn")
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            AdminMetricCard(
                                title = "Total Withdrawals",
                                value = "${stats.totalWithdrawals} (${stats.paidWithdrawals} paid)",
                                icon = Icons.Filled.ReceiptLong,
                                accent = GoldAccent,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_stat_total_withdrawals")
                            )
                            AdminMetricCard(
                                title = "Pending Withdrawals",
                                value = "${stats.pendingWithdrawals}",
                                icon = Icons.Filled.History,
                                accent = CoralDanger,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_stat_pending_withdrawals")
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            AdminMetricCard(
                                title = "Pending Support Tickets",
                                value = "${stats.pendingSupportTickets}",
                                icon = Icons.Filled.SupportAgent,
                                accent = CoralDanger,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_stat_pending_support_tickets")
                            )
                            AdminMetricCard(
                                title = "Pending Tasks",
                                value = "${stats.pendingTasks}",
                                icon = Icons.Filled.AssignmentTurnedIn,
                                accent = GoldAccent,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_stat_pending_tasks")
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            AdminMetricCard(
                                title = "Reward Ads Watched",
                                value = "${stats.totalRewardAdsWatched}",
                                icon = Icons.Filled.PlayCircle,
                                accent = IndigoAccent,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_stat_reward_ads_watched")
                            )
                            AdminMetricCard(
                                title = "Reward Ads BCP",
                                value = "+${formatBcp(stats.totalRewardAdsBcp)}",
                                icon = Icons.Filled.AutoAwesome,
                                accent = GamePointsTeal,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_stat_reward_ads_bcp")
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            AdminMetricCard(
                                title = "Approved Tasks",
                                value = "$approvedTasks",
                                icon = Icons.Filled.CheckCircle,
                                accent = EmeraldPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            AdminMetricCard(
                                title = "Ludo Rooms",
                                value = "${ludoRooms.size}",
                                icon = Icons.Filled.SportsEsports,
                                accent = GamePointsTeal,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item {
                    AdminEconomyOverviewCanvasCard(
                        totalEligibleBcp = totalEligible,
                        totalNonCashableBcp = totalAdBcp,
                        totalPendingReservedBcp = totalPending,
                        totalReferrals = allReferrals.size,
                        activeContestsCount = activeContestsCount
                    )
                }

                item {
                    Arena3dCard(accentColor = EmeraldPrimary, contentPadding = PaddingValues(14.dp)) {
                        SectionHeader(title = "BCP Distribution by Source", subtitle = "Latest ${recentTransactions.size} ledger events")
                        Spacer(Modifier.height(6.dp))
                        val sourceOrder = listOf(
                            TransactionSource.DAILY_CHECKIN.name,
                            TransactionSource.SCRATCH_CARD.name,
                            TransactionSource.SPIN_WHEEL.name,
                            TransactionSource.TASK_REWARD.name,
                            TransactionSource.ADMOB_REWARD.name,
                            TransactionSource.UNITY_AD_REWARD.name,
                            TransactionSource.WINNER_AD_BONUS.name,
                            TransactionSource.REFERRAL_BONUS.name,
                            TransactionSource.LUDO_MATCH.name
                        )
                        sourceOrder.forEach { src ->
                            val matching = recentTransactions.filter {
                                it.source == src && !it.type.contains("DEBIT") && !it.type.contains("RESERVE")
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(formatTransactionSource(src), style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "${matching.size} tx • ${formatBcp(matching.sumOf { it.amount })} BCP",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            SectionHeader(
                                title = "Immutable Audit Trail",
                                subtitle = "Read-only history of admin actions"
                            )
                        }
                        ImmutableAuditBadge(modifier = Modifier.testTag("admin_audit_immutable_badge"))
                    }
                }
                if (auditLogs.isEmpty()) {
                    item { EmptyStateCard("No Audit Events", "Admin wallet adjustments, payouts, and config edits appear here.") }
                } else {
                    items(auditLogs.take(30), key = { it.id }) { log ->
                        AuditTrailCard(log = log)
                    }
                }
            }

            AdminTab.USERS -> {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Arena3dPillTab(
                            selected = !showGlobalLedger,
                            label = "Users (${users.size})",
                            icon = Icons.Filled.People,
                            onClick = { showGlobalLedger = false },
                            modifier = Modifier.weight(1f)
                        )
                        Arena3dPillTab(
                            selected = showGlobalLedger,
                            label = "Global Ledger (${recentTransactions.size})",
                            icon = Icons.Filled.ReceiptLong,
                            onClick = { showGlobalLedger = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (!showGlobalLedger) {
                    item {
                        var query by remember { mutableStateOf("") }
                        var sortByEligibleBcp by remember { mutableStateOf(false) }

                        LaunchedEffect(sortByEligibleBcp, query) {
                            if (sortByEligibleBcp) {
                                adminViewModel.loadAdminUserEarnings(search = query, refresh = true)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Arena3dPillTab(
                                selected = !sortByEligibleBcp,
                                label = "All Users",
                                icon = Icons.Filled.People,
                                onClick = { sortByEligibleBcp = false },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_users_sort_default")
                            )
                            Arena3dPillTab(
                                selected = sortByEligibleBcp,
                                label = "Highest Eligible BCP",
                                icon = Icons.Filled.TrendingUp,
                                onClick = { sortByEligibleBcp = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_users_sort_eligible_bcp")
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Arena3dTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = "Search users by name, email, or UID",
                            leadingIcon = Icons.Filled.Search
                        )
                        Spacer(Modifier.height(10.dp))

                        if (sortByEligibleBcp) {
                            when {
                                adminUserEarnings.isLoading && adminUserEarnings.entries.isEmpty() -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        androidx.compose.material3.CircularProgressIndicator()
                                    }
                                }
                                !adminUserEarnings.error.isNullOrBlank() && adminUserEarnings.entries.isEmpty() -> {
                                    Arena3dCard(
                                        accentColor = CoralDanger,
                                        contentPadding = PaddingValues(14.dp)
                                    ) {
                                        Text(
                                            text = adminUserEarnings.error.orEmpty(),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = CoralDanger
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        Arena3dCompactButton(
                                            text = "Retry",
                                            icon = Icons.Filled.Refresh,
                                            onClick = { adminViewModel.loadAdminUserEarnings(search = query, refresh = true) },
                                            modifier = Modifier.testTag("admin_users_earnings_retry_button")
                                        )
                                    }
                                }
                                adminUserEarnings.entries.isEmpty() -> {
                                    EmptyStateCard(
                                        "No Matching Users",
                                        "No verified eligible BCP earning records match your filter."
                                    )
                                }
                                else -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = "Sorted by verified eligible BCP transactions (excludes referrals, fixed bonuses, pending/reversed/duplicate entries). Showing ${adminUserEarnings.entries.size} of ${adminUserEarnings.totalCount}.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        adminUserEarnings.entries.forEachIndexed { idx, entry ->
                                            val matchedUser = usersById[entry.userId]
                                            Arena3dCard(
                                                accentColor = EmeraldPrimary,
                                                contentPadding = PaddingValues(14.dp),
                                                modifier = Modifier.testTag("admin_earning_user_row_${entry.userId}")
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = "#${idx + 1} • ${entry.displayName}",
                                                            style = MaterialTheme.typography.titleMedium,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                        if (entry.email.isNotBlank()) {
                                                            Text(
                                                                text = entry.email,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                        Text(
                                                            text = "UID: ${entry.userId}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    StatusPill(
                                                        text = "+${formatBcp(entry.eligibleBcpEarned)} BCP",
                                                        containerColor = EmeraldPrimary.copy(alpha = 0.14f),
                                                        contentColor = EmeraldPrimary
                                                    )
                                                }
                                                Spacer(Modifier.height(6.dp))
                                                Text(
                                                    text = "Eligible Earned: ${formatBcp(entry.eligibleBcpEarned)} BCP (${entry.txCount} verified txs)",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = EmeraldPrimary
                                                )
                                                Text(
                                                    text = "Wallet Balance (separate): ${formatBcp(entry.walletBalance)} BCP • Status: ${entry.accountStatus}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                if (matchedUser != null) {
                                                    Spacer(Modifier.height(8.dp))
                                                    Arena3dCompactButton(
                                                        text = "Activity",
                                                        icon = Icons.Filled.History,
                                                        filled = false,
                                                        onClick = { inspectTargetUser = matchedUser }
                                                    )
                                                }
                                            }
                                        }
                                        if (adminUserEarnings.hasMore) {
                                            Arena3dSecondaryButton(
                                                text = if (adminUserEarnings.isLoading) "Loading..." else "Load More Users",
                                                enabled = !adminUserEarnings.isLoading,
                                                onClick = { adminViewModel.loadAdminUserEarnings(search = query, refresh = false, loadMore = true) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("admin_users_earnings_load_more")
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                        val filtered = users.filter {
                            query.isBlank() ||
                                it.displayName.contains(query, ignoreCase = true) ||
                                it.email.contains(query, ignoreCase = true) ||
                                it.userId.contains(query, ignoreCase = true)
                        }
                        if (filtered.isEmpty()) {
                            EmptyStateCard("No Matching Users", "Try a different student name, email, or Firebase UID.")
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                filtered.forEach { user ->
                                    val w = wallets[user.userId] ?: BcpWallet()
                                    Arena3dCard(
                                        accentColor = MaterialTheme.colorScheme.primary,
                                        contentPadding = PaddingValues(14.dp)
                                    ) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(user.displayName.ifBlank { "Unnamed" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                                Text(user.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text("UID: ${user.userId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            StatusPill(user.accountStatus, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = "Wallet Balance: ${formatBcp(w.totalBalance)} BCP",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "Game Wins: ${user.ludoWins} • Invites: ${user.referralCount}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = GamePointsTeal
                                        )
                                        Spacer(Modifier.height(10.dp))
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            item {
                                                Arena3dCompactButton(
                                                    text = "Activity",
                                                    icon = Icons.Filled.History,
                                                    filled = false,
                                                    onClick = { inspectTargetUser = user }
                                                )
                                            }
                                            item {
                                                Arena3dCompactButton(
                                                    text = "Edit Name",
                                                    icon = Icons.Filled.Edit,
                                                    filled = false,
                                                    onClick = { editNameTargetUser = user }
                                                )
                                            }
                                            item {
                                                Arena3dCompactButton(
                                                    text = "Adjust BCP",
                                                    icon = Icons.Filled.AccountBalanceWallet,
                                                    filled = false,
                                                    containerColor = EmeraldPrimary,
                                                    onClick = { adjustTargetUser = user }
                                                )
                                            }
                                            item {
                                                val nextStatus = if (user.accountStatus == AccountStatus.ACTIVE.name) AccountStatus.SUSPENDED else AccountStatus.ACTIVE
                                                Arena3dCompactButton(
                                                    text = if (nextStatus == AccountStatus.SUSPENDED) "Suspend" else "Activate",
                                                    icon = Icons.Filled.PowerSettingsNew,
                                                    filled = false,
                                                    containerColor = if (nextStatus == AccountStatus.SUSPENDED) CoralDanger else EmeraldPrimary,
                                                    onClick = {
                                                        adminViewModel.updateUserStatus(user.userId, nextStatus, "Admin status toggle")
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }
                } else {
                    if (recentTransactions.isEmpty()) {
                        item { EmptyStateCard("No Ledger Entries", "Global reward, contest, and payout events appear here in real time.") }
                    } else {
                        items(recentTransactions.take(40), key = { "${it.userId}_${it.id}" }) { tx ->
                            val isDebit = tx.type.contains("DEBIT", ignoreCase = true) ||
                                tx.type.contains("RESERVE", ignoreCase = true) ||
                                tx.type.contains("FEE", ignoreCase = true)
                            val signedAmount = if (isDebit) "-${formatBcp(tx.amount)} BCP" else "+${formatBcp(tx.amount)} BCP"
                            val amountColor = if (isDebit) CoralDanger else EmeraldPrimary
                            Arena3dCard(accentColor = amountColor, contentPadding = PaddingValues(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = tx.description.ifBlank { formatTransactionSource(tx.source) },
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "${formatTransactionSource(tx.source)} • User ${tx.userId.take(10)} • ${formatTimestamp(tx.createdAt)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = signedAmount,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = amountColor,
                                            fontWeight = FontWeight.Bold
                                        )
                                        StatusPill(
                                            text = formatStatusLabel(tx.type),
                                            containerColor = amountColor.copy(alpha = 0.12f),
                                            contentColor = amountColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AdminTab.TASKS -> {
                item {
                    AdminTaskCategoriesSection(
                        config = taskCategoriesConfig,
                        saving = "save_task_categories" in inFlightActions,
                        onSave = { adminViewModel.saveTaskCategoriesConfig(it) }
                    )
                }
                item {
                    AdminTaskModerationSection(
                        tasks = tasks,
                        youtubeOnly = false,
                        inFlightActions = inFlightActions,
                        onModerate = { id, action, reason -> adminViewModel.moderateTask(id, action, reason) },
                        onCloseAndRefund = { id, reason -> adminViewModel.closeTaskAndRefund(id, reason) }
                    )
                }
                item {
                    var title by remember(editingTask?.id) { mutableStateOf(editingTask?.title ?: "") }
                    var desc by remember(editingTask?.id) { mutableStateOf(editingTask?.description ?: "") }
                    var reward by remember(editingTask?.id) { mutableStateOf((editingTask?.rewardBcp ?: 100L).toString()) }
                    var url by remember(editingTask?.id) { mutableStateOf(editingTask?.externalUrl ?: "") }
                    var verificationMode by remember(editingTask?.id) {
                        mutableStateOf(editingTask?.verificationModeEnum() ?: TaskVerificationMode.MANUAL)
                    }
                    var proofOption by remember(editingTask?.id) {
                        mutableStateOf(
                            when {
                                editingTask == null -> "SCREENSHOT"
                                editingTask!!.requiresScreenshot && editingTask!!.requiresText -> "BOTH"
                                editingTask!!.requiresText -> "TEXT"
                                else -> "SCREENSHOT"
                            }
                        )
                    }

                    val reqScreenshot = verificationMode == TaskVerificationMode.MANUAL &&
                        (proofOption == "SCREENSHOT" || proofOption == "BOTH")
                    val reqText = verificationMode == TaskVerificationMode.MANUAL &&
                        (proofOption == "TEXT" || proofOption == "BOTH")

                    val parsedReward = reward.toLongOrNull() ?: 0L
                    val taskFormValid = title.trim().length >= 2 &&
                        desc.trim().length >= 2 &&
                        parsedReward in 1L..1_000_000L

                    Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(16.dp)) {
                        SectionHeader(
                            title = if (editingTask == null) "Create Earning Task" else "Edit Task: ${editingTask!!.title}",
                            actionText = if (editingTask != null) "Cancel Edit" else null,
                            onActionClick = if (editingTask != null) { { editingTask = null } } else null
                        )
                        Spacer(Modifier.height(8.dp))
                        Arena3dTextField(value = title, onValueChange = { title = it }, label = "Task Title (min 2 chars)")
                        Spacer(Modifier.height(8.dp))
                        Arena3dTextField(value = desc, onValueChange = { desc = it }, label = "Description", singleLine = false, minLines = 2)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Arena3dTextField(
                                value = reward,
                                onValueChange = { reward = it },
                                label = "Reward BCP",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                            Arena3dTextField(
                                value = url,
                                onValueChange = { url = it },
                                label = "Task Link URL (optional)",
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Verification Mode",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Arena3dPillTab(
                                selected = verificationMode == TaskVerificationMode.MANUAL,
                                label = "Manual Review",
                                icon = Icons.Filled.AssignmentTurnedIn,
                                onClick = { verificationMode = TaskVerificationMode.MANUAL },
                                modifier = Modifier.weight(1f)
                            )
                            Arena3dPillTab(
                                selected = verificationMode == TaskVerificationMode.AUTOMATIC,
                                label = "Automatic",
                                icon = Icons.Filled.AutoAwesome,
                                selectedColor = EmeraldPrimary,
                                selectedSecondaryColor = EmeraldPrimary,
                                onClick = { verificationMode = TaskVerificationMode.AUTOMATIC },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (verificationMode == TaskVerificationMode.MANUAL) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Required User Proof",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "SCREENSHOT" to "Screenshot",
                                    "TEXT" to "Text / Answer",
                                    "BOTH" to "Both"
                                ).forEach { (key, label) ->
                                    Arena3dPillTab(
                                        selected = proofOption == key,
                                        label = label,
                                        onClick = { proofOption = key },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Tactile3dButton(
                            text = if (editingTask == null) "Publish Task" else "Update Task",
                            enabled = taskFormValid,
                            onClick = {
                                if (taskFormValid) {
                                    adminViewModel.saveTask(
                                        existingId = editingTask?.id,
                                        title = title,
                                        description = desc,
                                        instructions = desc,
                                        category = editingTask?.category ?: "SPONSORED",
                                        rewardBcp = parsedReward,
                                        withdrawableEligible = true,
                                        verificationMode = verificationMode.name,
                                        requiresScreenshot = reqScreenshot,
                                        requiresText = reqText,
                                        requiresReference = false,
                                        requiresUrl = false,
                                        externalUrl = url,
                                        active = editingTask?.active ?: true
                                    )
                                    editingTask = null
                                    title = ""
                                    desc = ""
                                    reward = "100"
                                    url = ""
                                    verificationMode = TaskVerificationMode.MANUAL
                                    proofOption = "SCREENSHOT"
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            skirtColor = BrandBlueSkirt,
                            height = 46.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("admin_create_task_button")
                        )
                    }
                }

                item { SectionHeader(title = "Manage All Tasks (${tasks.size})", subtitle = "Edit, toggle, or delete") }
                if (tasks.isEmpty()) {
                    item { EmptyStateCard("No Tasks Created", "Publish your first task above.") }
                } else {
                    items(tasks, key = { it.id }) { task ->
                        Arena3dCard(accentColor = if (task.active) EmeraldPrimary else MaterialTheme.colorScheme.outline, contentPadding = PaddingValues(14.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("${task.title} (+${task.rewardBcp} BCP)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                StatusPill(
                                    text = if (task.active) "ACTIVE" else "INACTIVE",
                                    containerColor = if (task.active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (task.active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(task.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            val modeTag = if (task.verificationModeEnum() == TaskVerificationMode.AUTOMATIC) {
                                "Automatic Credit"
                            } else {
                                val parts = buildList {
                                    if (task.requiresScreenshot) add("Screenshot")
                                    if (task.requiresText) add("Text")
                                }.ifEmpty { listOf("Manual Review") }
                                "Manual (${parts.joinToString(" + ")})"
                            }
                            Text(modeTag, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Arena3dCompactButton(text = "Edit", icon = Icons.Filled.Edit, filled = false, onClick = { editingTask = task })
                                Arena3dCompactButton(
                                    text = if (task.active) "Deactivate" else "Activate",
                                    icon = Icons.Filled.PowerSettingsNew,
                                    filled = false,
                                    containerColor = if (task.active) GoldAccent else EmeraldPrimary,
                                    onClick = {
                                        adminViewModel.saveTask(
                                            existingId = task.id,
                                            title = task.title,
                                            description = task.description,
                                            instructions = task.instructions,
                                            category = task.category,
                                            rewardBcp = task.rewardBcp,
                                            withdrawableEligible = true,
                                            verificationMode = task.verificationMode,
                                            requiresScreenshot = task.requiresScreenshot,
                                            requiresText = task.requiresText,
                                            requiresReference = false,
                                            requiresUrl = false,
                                            externalUrl = task.externalUrl,
                                            active = !task.active
                                        )
                                    }
                                )
                                Arena3dCompactButton(
                                    text = "Delete",
                                    icon = Icons.Filled.Delete,
                                    filled = false,
                                    containerColor = CoralDanger,
                                    onClick = { deleteTaskConfirm = task }
                                )
                            }
                        }
                    }
                }

                item {
                    SectionHeader(
                        title = "Submission Review Queue (${submissions.count { it.status == SubmissionStatus.PENDING.name || it.status == SubmissionStatus.APPROVED.name }})"
                    )
                }
                if (submissions.isEmpty()) {
                    item { EmptyStateCard("Review Queue Clear", "Task submissions waiting for review appear here.") }
                } else {
                    items(submissions.take(40), key = { it.id }) { sub ->
                        var reviewNote by remember(sub.id) { mutableStateOf("") }
                        val reviewing = "sub_${sub.id}" in inFlightActions
                        val parentTask = remember(tasks, sub.taskId) { tasks.firstOrNull { it.id == sub.taskId } }
                        val categoryLabel = parentTask?.category?.ifBlank { "Task" } ?: "Task"
                        val catVisual = com.example.ui.components.TaskCategoryVisuals.forCategory(categoryLabel)
                        val statusAccent = when (sub.status) {
                            SubmissionStatus.CLAIMED.name -> EmeraldPrimary
                            SubmissionStatus.APPROVED.name -> IndigoAccent
                            SubmissionStatus.REJECTED.name -> CoralDanger
                            else -> GoldAccent
                        }
                        Arena3dCard(accentColor = statusAccent, contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        catVisual.icon,
                                        contentDescription = categoryLabel,
                                        tint = catVisual.tint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column {
                                        Text(
                                            "${sub.taskTitle} (+${sub.rewardBcp} BCP)",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            "$categoryLabel • User: ${sub.userId.take(12)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                StatusPill(
                                    text = if (sub.status == SubmissionStatus.CLAIMED.name) "CREDITED" else sub.status,
                                    containerColor = statusAccent.copy(alpha = 0.14f),
                                    contentColor = statusAccent
                                )
                            }
                            if (parentTask != null) {
                                Spacer(Modifier.height(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        if (parentTask.description.isNotBlank()) {
                                            Text("Task: ${parentTask.description}", style = MaterialTheme.typography.bodySmall)
                                        }
                                        if (parentTask.instructions.isNotBlank()) {
                                            Text(
                                                "Instructions: ${parentTask.instructions}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (parentTask.externalUrl.isNotBlank()) {
                                            Text(
                                                "Link: ${parentTask.externalUrl}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = IndigoAccent
                                            )
                                        }
                                        if (parentTask.paidWithDiamonds) {
                                            Text(
                                                "Diamond Task • ${parentTask.diamondCostPerParticipant} 💎/participant • Creator: ${parentTask.createdByUserId.take(10)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                            if (sub.answerText.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text("Answer: ${sub.answerText}", style = MaterialTheme.typography.bodyMedium)
                            }
                            if (sub.referenceNumber.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text("Reference ID: ${sub.referenceNumber}", style = MaterialTheme.typography.bodySmall)
                            }
                            if (sub.proofUrl.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                AdminTaskProofPreview(
                                    proofUrl = sub.proofUrl,
                                    onOpenFullScreen = { fullScreenProof = sub }
                                )
                            }
                            if (sub.reviewNote.isNotBlank() && sub.status != SubmissionStatus.PENDING.name) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Note: ${sub.reviewNote}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (sub.status == SubmissionStatus.APPROVED.name) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Legacy APPROVED — BCP not yet auto-credited. Retry to credit safely.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = IndigoAccent
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Arena3dCompactButton(
                                        text = if (reviewing) "Crediting..." else "Retry Credit (+${sub.rewardBcp} BCP)",
                                        icon = Icons.Filled.CheckCircle,
                                        filled = true,
                                        enabled = !reviewing,
                                        containerColor = EmeraldPrimary,
                                        contentColor = Color.White,
                                        onClick = { adminViewModel.reviewSubmission(sub, true, reviewNote.ifBlank { "Reconciled auto-credit" }) },
                                        modifier = Modifier.weight(1f).testTag("admin_retry_credit_sub_${sub.id}")
                                    )
                                    Arena3dCompactButton(
                                        text = "Reject",
                                        icon = Icons.Filled.Close,
                                        filled = false,
                                        enabled = !reviewing,
                                        containerColor = CoralDanger,
                                        onClick = { adminViewModel.reviewSubmission(sub, false, reviewNote.ifBlank { "Rejected during review" }) },
                                        modifier = Modifier.weight(1f).testTag("admin_reject_sub_${sub.id}")
                                    )
                                }
                            }
                            if (sub.status == SubmissionStatus.PENDING.name) {
                                Spacer(Modifier.height(8.dp))
                                Arena3dTextField(
                                    value = reviewNote,
                                    onValueChange = { reviewNote = it },
                                    label = "Review Note / Rejection Reason"
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Arena3dCompactButton(
                                        text = if (reviewing) "Crediting..." else "Approve & Credit (+${sub.rewardBcp} BCP)",
                                        icon = Icons.Filled.CheckCircle,
                                        filled = true,
                                        enabled = !reviewing,
                                        containerColor = EmeraldPrimary,
                                        contentColor = Color.White,
                                        onClick = { adminViewModel.reviewSubmission(sub, true, reviewNote.ifBlank { "Verified & auto-credited" }) },
                                        modifier = Modifier.weight(1f).testTag("admin_approve_sub_${sub.id}")
                                    )
                                    Arena3dCompactButton(
                                        text = "Reject",
                                        icon = Icons.Filled.Close,
                                        filled = false,
                                        enabled = !reviewing,
                                        containerColor = CoralDanger,
                                        onClick = { adminViewModel.reviewSubmission(sub, false, reviewNote.ifBlank { "Insufficient proof" }) },
                                        modifier = Modifier.weight(1f).testTag("admin_reject_sub_${sub.id}")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AdminTab.REWARDS -> {
                item {
                    AdminRewardsConfigSection(
                        rewardConfigs = rewardConfigs,
                        onSaveRewardConfig = { adminViewModel.saveRewardConfig(it) }
                    )
                }
                item {
                    AdminReferralMultiLevelSection(
                        referralSettings = referralSettings,
                        allReferrals = allReferrals,
                        allReferralPayouts = allReferralPayouts,
                        onSaveReferralSettings = { adminViewModel.saveReferralSettings(it) }
                    )
                }
            }

            AdminTab.ADS -> {
                item {
                    AdminAdsMediationSection(
                        adMobSettings = adMobSettings,
                        adMobAppIdConfig = adMobAppIdConfig,
                        adCooldownConfig = adCooldownConfig,
                        networkHealth = networkHealth,
                        networkStatus = networkStatus,
                        unityS2sVerified = unityS2sVerified,
                        metaSsvVerified = metaSsvVerified,
                        inFlightActions = inFlightActions,
                        onSaveAdMob = { adminViewModel.saveAdMobSettings(it) },
                        onSaveAdMobAppId = { adminViewModel.saveAdMobAppIdConfig(it) },
                        onSaveAdCooldown = { adminViewModel.saveAdCooldownConfig(it) }
                    )
                }
                item {
                    AdminAdsAnalyticsSection(
                        analyticsEvents = analyticsEvents,
                        revenueReports = revenueReports,
                        inFlightActions = inFlightActions,
                        onSaveRevenueReport = { entry, onDone -> adminViewModel.saveRevenueReport(entry, onDone) },
                        onDeleteRevenueReport = { id -> adminViewModel.deleteRevenueReport(id) }
                    )
                }
            }

            AdminTab.YOUTUBE -> {
                item {
                    AdminTaskModerationSection(
                        tasks = tasks,
                        youtubeOnly = true,
                        inFlightActions = inFlightActions,
                        onModerate = { id, action, reason -> adminViewModel.moderateTask(id, action, reason) },
                        onCloseAndRefund = { id, reason -> adminViewModel.closeTaskAndRefund(id, reason) },
                        onSaveYouTubeTask = { title, desc, instr, url, rewardBcp, withdrawable, reqText, active ->
                            adminViewModel.saveTask(
                                existingId = null,
                                title = title,
                                description = desc,
                                instructions = instr,
                                category = "YouTube Video",
                                rewardBcp = rewardBcp,
                                withdrawableEligible = withdrawable,
                                verificationMode = "MANUAL",
                                requiresScreenshot = false,
                                requiresText = reqText,
                                requiresReference = false,
                                requiresUrl = false,
                                externalUrl = url,
                                active = active
                            )
                        }
                    )
                }
            }

            AdminTab.CHAMPIONS -> {
                item {
                    AdminChampionsSection(
                        champions = champions,
                        inFlightActions = inFlightActions,
                        onSave = { adminViewModel.saveChampion(it) },
                        onToggle = { id, active -> adminViewModel.toggleChampion(id, active) },
                        onDelete = { id -> adminViewModel.deleteChampion(id) }
                    )
                }
            }

            AdminTab.WITHDRAW_RULES -> {
                item {
                    AdminWithdrawalRulesSection(
                        settings = withdrawalSettings,
                        onSave = { adminViewModel.saveWithdrawalSettings(it) }
                    )
                }
                item {
                    AdminPaymentRailsEditor(
                        settings = withdrawalSettings,
                        onSave = { adminViewModel.saveWithdrawalSettings(it) }
                    )
                }
            }

            AdminTab.AUDIT_LOGS -> {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionHeader(
                            title = "Admin Audit & Verification Logs",
                            subtitle = "Immutable history • Honest SSV vs CLIENT_CALLBACK labels",
                            modifier = Modifier.weight(1f)
                        )
                        ImmutableAuditBadge(modifier = Modifier.testTag("admin_audit_tab_badge"))
                    }
                }
                if (auditLogs.isEmpty()) {
                    item { EmptyStateCard("No Audit Events", "Admin wallet adjustments, payouts, Champion edits, and moderation actions appear here.") }
                } else {
                    items(auditLogs, key = { "audit_tab_${it.id}" }) { log ->
                        AuditTrailCard(log = log)
                    }
                }
                item {
                    SectionHeader(
                        title = "Recent Ledger Verification Status",
                        subtitle = "Last ${recentTransactions.size.coerceAtMost(50)} transactions"
                    )
                }
                items(recentTransactions.take(50), key = { "vtx_${it.userId}_${it.id}" }) { tx ->
                    val modeLabel = tx.verificationMode.ifBlank { if (tx.ssvVerified == true) "SSV" else "SYSTEM" }
                    val modeColor = when (modeLabel.uppercase()) {
                        "SSV" -> EmeraldPrimary
                        "CLIENT_CALLBACK" -> GoldAccent
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Arena3dCard(accentColor = modeColor, contentPadding = PaddingValues(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = formatTransactionSource(tx.source),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${tx.userId.take(10)} • ${formatBcp(tx.amount)} BCP • ${formatTimestamp(tx.createdAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            StatusPill(
                                text = modeLabel,
                                containerColor = modeColor.copy(alpha = 0.14f),
                                contentColor = modeColor
                            )
                        }
                    }
                }
            }

            AdminTab.CONTESTS -> {
                item {
                    AdminGameManagementSection(
                        miniGamesConfig = miniGamesConfig,
                        quizConfig = quizConfig,
                        htmlGames = htmlGames,
                        onSaveMiniGamesConfig = { adminViewModel.saveMiniGamesConfig(it) },
                        onSaveQuizConfig = { adminViewModel.saveQuizConfig(it) },
                        onSaveHtmlGame = { game, cb -> adminViewModel.saveHtmlGame(game, cb) },
                        onDeleteHtmlGame = { game -> adminViewModel.deleteHtmlGame(game) }
                    )
                }
                item {
                    AdminGameContestsSection(
                        gameContests = gameContests,
                        ludoSettings = ludoSettings,
                        ludoRooms = ludoRooms,
                        onSaveContests = { adminViewModel.saveGameContests(it) },
                        onSaveLudoSettings = { adminViewModel.saveLudoSettings(it) }
                    )
                }
            }

            AdminTab.WITHDRAWALS -> {
                val terminalStatuses = setOf(
                    WithdrawalStatus.PAID.name,
                    WithdrawalStatus.REJECTED.name,
                    WithdrawalStatus.CANCELLED.name,
                    WithdrawalStatus.FAILED.name
                )
                val activeWithdrawals = withdrawals.filter { it.status !in terminalStatuses }
                val historyWithdrawals = withdrawals.filter { it.status in terminalStatuses }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionHeader(
                            title = "Pending & Active Withdrawals (${activeWithdrawals.size})",
                            subtitle = "Showing all active requests (${withdrawals.size} total loaded)",
                            modifier = Modifier.weight(1f)
                        )
                        Arena3dCompactButton(
                            text = "Refresh",
                            icon = Icons.Filled.Refresh,
                            filled = false,
                            onClick = { adminViewModel.retryWithdrawals() },
                            modifier = Modifier.testTag("admin_withdrawals_refresh_button")
                        )
                    }
                }

                if (withdrawalsState is AdminWithdrawalsState.Loading && withdrawals.isEmpty()) {
                    item {
                        Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(20.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                Text("Loading withdrawal requests...", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                } else if (withdrawalsState is AdminWithdrawalsState.Error) {
                    val errorMsg = (withdrawalsState as AdminWithdrawalsState.Error).message
                    item {
                        Arena3dCard(accentColor = CoralDanger, contentPadding = PaddingValues(16.dp)) {
                            Text(
                                text = "Could not load withdrawals",
                                style = MaterialTheme.typography.titleMedium,
                                color = CoralDanger,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            Arena3dCompactButton(
                                text = "Retry",
                                icon = Icons.Filled.Refresh,
                                filled = true,
                                containerColor = CoralDanger,
                                contentColor = Color.White,
                                onClick = { adminViewModel.retryWithdrawals() },
                                modifier = Modifier.testTag("admin_withdrawals_retry_button")
                            )
                        }
                    }
                }

                if (activeWithdrawals.isEmpty() && withdrawalsState !is AdminWithdrawalsState.Loading && withdrawalsState !is AdminWithdrawalsState.Error) {
                    item {
                        EmptyStateCard(
                            "No Pending Withdrawals",
                            "All active payout requests have been processed."
                        )
                    }
                } else if (activeWithdrawals.isNotEmpty()) {
                    // Never cap the underlying Firestore query; paginate client-side for smooth rendering.
                    items(activeWithdrawals.take(pendingLimit), key = { "active_${it.id}" }) { req ->
                        AdminWithdrawalCard(
                            req = req,
                            reqUser = usersById[req.userId],
                            updatingWd = "wd_${req.id}" in inFlightActions,
                            onCopyField = { label, value ->
                                if (value.isNotBlank()) {
                                    clipboard.setText(AnnotatedString(value))
                                    adminViewModel.emitAdminEvent("$label copied")
                                }
                            },
                            onAdvance = { target, status, ref, note ->
                                adminViewModel.advanceWithdrawal(target, status, ref, note)
                            }
                        )
                    }
                    if (activeWithdrawals.size > pendingLimit) {
                        item {
                            Arena3dCompactButton(
                                text = "Show more pending (${activeWithdrawals.size - pendingLimit} remaining)",
                                filled = false,
                                onClick = { pendingLimit += 20 },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("admin_pending_withdrawals_show_more_button")
                            )
                        }
                    }
                }

                item {
                    Spacer(Modifier.height(6.dp))
                    SectionHeader(
                        title = "Withdrawal History (${historyWithdrawals.size})",
                        subtitle = "Paid, rejected, cancelled, and failed payouts"
                    )
                }

                if (historyWithdrawals.isEmpty()) {
                    item {
                        EmptyStateCard("No Completed History", "Processed payouts will appear here.")
                    }
                } else {
                    items(historyWithdrawals.take(historyLimit), key = { "history_${it.id}" }) { req ->
                        AdminWithdrawalCard(
                            req = req,
                            reqUser = usersById[req.userId],
                            updatingWd = false,
                            onCopyField = { label, value ->
                                if (value.isNotBlank()) {
                                    clipboard.setText(AnnotatedString(value))
                                    adminViewModel.emitAdminEvent("$label copied")
                                }
                            },
                            onAdvance = { target, status, ref, note ->
                                adminViewModel.advanceWithdrawal(target, status, ref, note)
                            }
                        )
                    }
                    if (historyWithdrawals.size > historyLimit) {
                        item {
                            Arena3dCompactButton(
                                text = "Show more (${historyWithdrawals.size - historyLimit} remaining)",
                                filled = false,
                                onClick = { historyLimit += 20 },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("admin_withdrawals_show_more_button")
                            )
                        }
                    }
                }
            }

            AdminTab.DIAMONDS -> {
                item {
                    AdminDiamondSection(
                        config = diamondConfig,
                        diamondWallets = diamondWallets,
                        diamondLedger = diamondLedger,
                        users = users,
                        isSaving = "save_diamond_config" in inFlightActions,
                        onSaveConfig = { adminViewModel.saveDiamondConfig(it) }
                    )
                }
            }

            AdminTab.CMS -> {
                item {
                    AdminAppAndCmsSection(
                        appConfig = appConfig,
                        cmsConfig = cmsConfig,
                        onSaveAppConfig = { adminViewModel.saveAppConfig(it) },
                        onSaveCmsConfig = { adminViewModel.saveCmsConfig(it) }
                    )
                }
                item {
                    AdminOpsSection(
                        supportRequests = supportRequests,
                        adminRoles = adminRoles,
                        announcements = announcements,
                        campaigns = campaigns,
                        inFlightActions = inFlightActions,
                        onPublishAnnouncement = { t, b, p, onDone -> adminViewModel.publishAnnouncement(t, b, p, onDone) },
                        onToggleAnnouncementActive = { id, active -> adminViewModel.toggleAnnouncementActive(id, active) },
                        onDeleteAnnouncement = { id -> adminViewModel.deleteAnnouncement(id) },
                        onSaveCampaign = { existingId, t, d, u, act, imgUrl, rewardInfo, startMs, endMs ->
                            adminViewModel.saveCampaign(existingId, t, d, u, act, imgUrl, rewardInfo, startMs, endMs)
                        },
                        onToggleCampaignActive = { id, active -> adminViewModel.toggleCampaignActive(id, active) },
                        onDeleteCampaign = { id -> adminViewModel.deleteCampaign(id) },
                        onReplySupport = { id, st, reply, onDone -> adminViewModel.replySupport(id, st, reply, onDone) },
                        onGrantAdminRole = { uid, email, role -> adminViewModel.grantAdminRole(uid, email, role) },
                        onToggleAdminRoleActive = { uid, active -> adminViewModel.toggleAdminRoleActive(uid, active) }
                    )
                }
            }
        }
    }

    inspectTargetUser?.let { target ->
        val userTx by remember(target.userId) {
            adminViewModel.observeUserTransactions(target.userId)
        }.collectAsState(initial = emptyList())
        val userSubs = submissions.filter { it.userId == target.userId }
        val userWithdrawals = withdrawals.filter { it.userId == target.userId }
        val userReferrals = allReferrals.filter {
            it.referrerUserId == target.userId || it.referredUserId == target.userId
        }
        val userSupport = supportRequests.filter { it.userId == target.userId }

        AdminUserDetailsDialog(
            target = target,
            wallet = wallets[target.userId] ?: BcpWallet(),
            userTransactions = userTx,
            userSubmissions = userSubs,
            userWithdrawals = userWithdrawals,
            userReferrals = userReferrals,
            userSupportRequests = userSupport,
            onCopyFeedback = { adminViewModel.emitAdminEvent(it) },
            onEditName = {
                inspectTargetUser = null
                editNameTargetUser = target
            },
            onAdjustWallet = {
                inspectTargetUser = null
                adjustTargetUser = target
            },
            onToggleStatus = { nextStatus ->
                adminViewModel.updateUserStatus(target.userId, nextStatus, "Admin quick action")
            },
            onToggleRemoveAds = { unlocked ->
                adminViewModel.setUserRemoveAds(target.userId, unlocked, "Admin quick action")
            },
            onDismiss = { inspectTargetUser = null }
        )
    }

    fullScreenProof?.let { sub ->
        AdminScreenshotViewerDialog(
            proofUrl = sub.proofUrl,
            title = "${sub.taskTitle} (${sub.userId.take(8)})",
            onShowMessage = { adminViewModel.emitAdminEvent(it) },
            onDismiss = { fullScreenProof = null }
        )
    }

    adjustTargetUser?.let { target ->
        AdminAdjustBcpDialog(
            target = target,
            onDismiss = { adjustTargetUser = null },
            onConfirm = { amt, isCredit, withdrawable, reason ->
                adminViewModel.adjustWallet(target.userId, amt, isCredit, withdrawable, reason)
                adjustTargetUser = null
            }
        )
    }

    editNameTargetUser?.let { target ->
        AdminEditUserNameDialog(
            target = target,
            onDismiss = { editNameTargetUser = null },
            onConfirm = { newName, reason ->
                adminViewModel.updateUserDisplayName(target.userId, newName, reason)
                editNameTargetUser = null
            }
        )
    }

    deleteTaskConfirm?.let { task ->
        AdminDeleteTaskDialog(
            task = task,
            onDismiss = { deleteTaskConfirm = null },
            onConfirmDelete = {
                adminViewModel.deleteOrDeactivateTask(task.id, permanentDelete = true)
                deleteTaskConfirm = null
            }
        )
    }

    if (showCustomStartPicker) {
        val startState = rememberDatePickerState(initialSelectedDateMillis = pendingCustomStartMillis)
        DatePickerDialog(
            onDismissRequest = { showCustomStartPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingCustomStartMillis = startState.selectedDateMillis
                        showCustomStartPicker = false
                        if (pendingCustomStartMillis != null) {
                            showCustomEndPicker = true
                        }
                    }
                ) {
                    Text("Next: End Date")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomStartPicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(
                state = startState,
                title = { Text("Select Start Date", modifier = Modifier.padding(start = 24.dp, top = 16.dp)) }
            )
        }
    }

    if (showCustomEndPicker) {
        val endState = rememberDatePickerState(
            initialSelectedDateMillis = customDateRange?.endInclusive ?: pendingCustomStartMillis
        )
        DatePickerDialog(
            onDismissRequest = { showCustomEndPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val start = pendingCustomStartMillis
                        val end = endState.selectedDateMillis
                        if (start != null && end != null) {
                            customDateRange = DateRangeMillis(
                                startInclusive = minOf(start, end),
                                endInclusive = maxOf(start, end)
                            )
                            selectedDateFilter = AdminDateFilter.CUSTOM
                        }
                        showCustomEndPicker = false
                    }
                ) {
                    Text("Apply Range")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomEndPicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(
                state = endState,
                title = { Text("Select End Date", modifier = Modifier.padding(start = 24.dp, top = 16.dp)) }
            )
        }
    }
}

@Composable
private fun AdminWithdrawalCard(
    req: WithdrawalRequest,
    reqUser: UserProfile?,
    updatingWd: Boolean,
    onCopyField: (label: String, value: String) -> Unit,
    onAdvance: (req: WithdrawalRequest, status: WithdrawalStatus, ref: String, note: String) -> Unit
) {
    var payoutRef by remember(req.id) { mutableStateOf(req.paymentReference) }
    var adminNote by remember(req.id) { mutableStateOf(req.adminNote) }
    val parsed = remember(req.id, req.method, req.paymentDetails) {
        WithdrawalDetailsParser.parse(req.method, req.paymentDetails)
    }

    Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(14.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = "${req.method.replace("_", " ")} • ${formatBcp(req.amountBcp)} BCP",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            StatusPill(
                text = formatStatusLabel(req.status),
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
        Text(
            text = "Est. Payout: ${"%.2f".format(req.estimatedPayoutAmount)} ${req.currencyCode} • Fee: ${req.feeBcp} BCP • Net: ${req.netBcp} BCP",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
        if (req.amountFromEligible > 0L || req.amountFromNonCashable > 0L) {
            Text(
                text = "Bucket Split: Eligible ${formatBcp(req.amountFromEligible)} BCP • Reward/Bonus ${formatBcp(req.amountFromNonCashable)} BCP",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            text = "User: ${reqUser?.displayName?.ifBlank { reqUser.email } ?: req.userId.take(12)} • ${formatTimestamp(req.createdAt)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (parsed.holderName.isNotBlank()) Text("Holder: ${parsed.holderName}", style = MaterialTheme.typography.bodySmall)
            if (parsed.upiId.isNotBlank()) Text("UPI ID: ${parsed.upiId}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            if (parsed.bankName.isNotBlank()) Text("Bank: ${parsed.bankName}", style = MaterialTheme.typography.bodySmall)
            if (parsed.accountNumber.isNotBlank()) Text("Account #: ${parsed.accountNumber}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            if (parsed.ifscCode.isNotBlank()) Text("IFSC: ${parsed.ifscCode}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            if (parsed.giftDenomination.isNotBlank()) Text("Voucher: ${parsed.giftDenomination}", style = MaterialTheme.typography.bodySmall)
            if (parsed.giftEmail.isNotBlank()) Text("Delivery Email: ${parsed.giftEmail}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            if (parsed.upiId.isBlank() && parsed.accountNumber.isBlank() && parsed.giftEmail.isBlank()) {
                Text("Destination: ${req.paymentDetails}", style = MaterialTheme.typography.bodySmall)
            }
            if (req.paymentReference.isNotBlank()) {
                Text("Tx Ref / UTR: ${req.paymentReference}", style = MaterialTheme.typography.bodySmall, color = EmeraldPrimary)
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (parsed.upiId.isNotBlank()) {
                item {
                    Arena3dCompactButton(
                        text = "Copy UPI",
                        icon = Icons.Filled.ContentCopy,
                        filled = false,
                        onClick = { onCopyField("UPI ID", parsed.upiId) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }
            if (parsed.accountNumber.isNotBlank()) {
                item {
                    Arena3dCompactButton(
                        text = "Copy Account",
                        icon = Icons.Filled.ContentCopy,
                        filled = false,
                        onClick = { onCopyField("Account number", parsed.accountNumber) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }
            if (parsed.ifscCode.isNotBlank()) {
                item {
                    Arena3dCompactButton(
                        text = "Copy IFSC",
                        icon = Icons.Filled.ContentCopy,
                        filled = false,
                        onClick = { onCopyField("IFSC code", parsed.ifscCode) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }
            if (parsed.holderName.isNotBlank()) {
                item {
                    Arena3dCompactButton(
                        text = "Copy Holder",
                        icon = Icons.Filled.ContentCopy,
                        filled = false,
                        onClick = { onCopyField("Account holder", parsed.holderName) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }
            if (parsed.giftEmail.isNotBlank()) {
                item {
                    Arena3dCompactButton(
                        text = "Copy Email",
                        icon = Icons.Filled.ContentCopy,
                        filled = false,
                        onClick = { onCopyField("Gift email", parsed.giftEmail) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }
            if (req.paymentReference.isNotBlank()) {
                item {
                    Arena3dCompactButton(
                        text = "Copy Tx ID",
                        icon = Icons.Filled.ContentCopy,
                        filled = false,
                        onClick = { onCopyField("Tx ID", req.paymentReference) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }
            item {
                Arena3dCompactButton(
                    text = "Copy Full Request",
                    icon = Icons.Filled.ContentCopy,
                    filled = false,
                    containerColor = IndigoAccent,
                    onClick = {
                        val summary = WithdrawalDetailsParser.formatFullRequestSummary(
                            req = req,
                            userName = reqUser?.displayName.orEmpty(),
                            userEmail = reqUser?.email.orEmpty()
                        )
                        onCopyField("Full payout request", summary)
                    },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
        }

        val terminal = req.status in listOf(
            WithdrawalStatus.PAID.name,
            WithdrawalStatus.REJECTED.name,
            WithdrawalStatus.CANCELLED.name,
            WithdrawalStatus.FAILED.name
        )
        if (!terminal) {
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = payoutRef, onValueChange = { payoutRef = it }, label = "Payout Reference / UTR")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = adminNote, onValueChange = { adminNote = it }, label = "Admin Note")
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (req.status != WithdrawalStatus.UNDER_REVIEW.name && req.status != WithdrawalStatus.APPROVED.name) {
                    item {
                        Arena3dCompactButton(
                            text = "Review",
                            filled = false,
                            enabled = !updatingWd,
                            containerColor = MaterialTheme.colorScheme.primary,
                            onClick = { onAdvance(req, WithdrawalStatus.UNDER_REVIEW, payoutRef, adminNote) }
                        )
                    }
                }
                if (req.status != WithdrawalStatus.APPROVED.name) {
                    item {
                        Arena3dCompactButton(
                            text = "Approve",
                            filled = false,
                            enabled = !updatingWd,
                            containerColor = IndigoAccent,
                            onClick = { onAdvance(req, WithdrawalStatus.APPROVED, payoutRef, adminNote.ifBlank { "Approved for payout" }) }
                        )
                    }
                }
                item {
                    Arena3dCompactButton(
                        text = if (updatingWd) "Saving..." else "Mark Paid",
                        icon = Icons.Filled.CheckCircle,
                        filled = true,
                        enabled = !updatingWd,
                        containerColor = EmeraldPrimary,
                        contentColor = Color.White,
                        onClick = { onAdvance(req, WithdrawalStatus.PAID, payoutRef.ifBlank { "TXN-${System.currentTimeMillis()}" }, adminNote) }
                    )
                }
                item {
                    Arena3dCompactButton(
                        text = "Reject",
                        icon = Icons.Filled.Close,
                        filled = false,
                        enabled = !updatingWd,
                        containerColor = CoralDanger,
                        onClick = { onAdvance(req, WithdrawalStatus.REJECTED, "", adminNote.ifBlank { "Rejected by admin" }) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AdminMetricCard(
    title: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Arena3dCard(
        accentColor = accent,
        contentPadding = PaddingValues(14.dp),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Arena3dIconBadge(
                icon = icon,
                accent = accent,
                size = 32.dp,
                iconSize = 17.dp
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = accent,
            fontWeight = FontWeight.Bold
        )
    }
}
