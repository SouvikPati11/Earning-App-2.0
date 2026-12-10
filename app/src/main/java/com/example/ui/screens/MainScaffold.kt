package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.core.AdMobManager
import com.example.core.UiState
import com.example.core.UnifiedAdsManager
import com.example.data.model.BcpWallet
import com.example.data.model.CmsPageConfig
import com.example.data.model.CustomCmsPage
import com.example.ui.components.Arena3dAtmosphericBackground
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPageHeroHeader
import com.example.ui.components.BcpArenaCompactBrandMark
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatBcp
import com.example.ui.components.rememberMotionEnabled
import com.example.ui.navigation.AppRoute
import com.example.ui.theme.AuthCardBorderLight
import com.example.ui.theme.AuthRoyalBlue
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.GoldAccent
import com.example.ui.viewmodel.AdminViewModel
import com.example.ui.viewmodel.MainViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

private data class TopLevelNavItem(
    val key: String,
    val route: AppRoute,
    val label: String,
    val icon: ImageVector,
    val tag: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthenticatedAppScaffold(
    currentUserId: String,
    db: FirebaseFirestore,
    auth: FirebaseAuth,
    adMobManager: AdMobManager,
    unifiedAdsManager: UnifiedAdsManager? = null,
    mainViewModel: MainViewModel,
    initialDeepLink: String?,
    onClearDeepLink: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val activeAdsManager = unifiedAdsManager ?: remember(adMobManager, context) {
        UnifiedAdsManager(context.applicationContext, adMobManager)
    }
    val prefs by mainViewModel.userPreferences.collectAsState()
    val motionEnabled = rememberMotionEnabled()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val userProfileState by mainViewModel.userProfile.collectAsState()
    val adminRole by mainViewModel.adminRole.collectAsState()
    val walletState by mainViewModel.wallet.collectAsState()
    val transactionsState by mainViewModel.transactions.collectAsState()
    val rewardConfigs by mainViewModel.rewardConfigs.collectAsState()
    val adCooldownConfig by mainViewModel.adCooldownConfig.collectAsState()
    val adCooldowns by mainViewModel.adCooldowns.collectAsState()
    val serverClockOffsetMillis by mainViewModel.serverClockOffsetMillis.collectAsState()
    val appConfig by mainViewModel.appConfig.collectAsState()
    val cmsConfig by mainViewModel.cmsConfig.collectAsState()
    val checkins by mainViewModel.checkins.collectAsState()
    val scratchSessions by mainViewModel.scratchSessions.collectAsState()
    val spinSessions by mainViewModel.spinSessions.collectAsState()
    val adRewards by mainViewModel.adRewards.collectAsState()
    val activeTasksState by mainViewModel.activeTasks.collectAsState()
    val mySubmissions by mainViewModel.mySubmissions.collectAsState()
    val campaigns by mainViewModel.campaigns.collectAsState()
    val withdrawalSettings by mainViewModel.withdrawalSettings.collectAsState()
    val withdrawals by mainViewModel.withdrawals.collectAsState()
    val adMobSettings by mainViewModel.adMobSettings.collectAsState()
    val ludoSettings by mainViewModel.ludoSettings.collectAsState()
    val gameContests by mainViewModel.gameContests.collectAsState()
    val referralSettings by mainViewModel.referralSettings.collectAsState()
    val myReferrals by mainViewModel.myReferrals.collectAsState()
    val myReferralPayouts by mainViewModel.myReferralPayouts.collectAsState()
    val publicRooms by mainViewModel.publicRooms.collectAsState()
    val myRooms by mainViewModel.myRooms.collectAsState()
    val matchHistory by mainViewModel.matchHistory.collectAsState()
    val leaderboard by mainViewModel.leaderboard.collectAsState()
    val localLudo by mainViewModel.localLudo.collectAsState()
    val notifications by mainViewModel.notifications.collectAsState()
    val announcements by mainViewModel.announcements.collectAsState()
    val supportRequests by mainViewModel.supportRequests.collectAsState()
    val adVerificationState by mainViewModel.adVerificationState.collectAsState()
    val inFlightActions by mainViewModel.inFlightActions.collectAsState()

    var openWalletInWithdrawMode by remember { mutableStateOf(false) }
    var selectedEarnTab by remember { mutableStateOf(EarnTab.CHECKIN) }

    val userProfile = (userProfileState as? UiState.Success)?.data
    val isAdmin = mainViewModel.isBootstrapAdminEmail() || (adminRole?.active == true)
    val wallet = (walletState as? UiState.Success)?.data ?: BcpWallet()
    val unreadCount = notifications.count { !it.read }
    val today = mainViewModel.todayKey()
    val checkedInToday = checkins.any { it.dateKey == today }
    val scratchUsedToday = scratchSessions.count { it.dateKey == today }
    val spinUsedToday = spinSessions.count { it.dateKey == today }
    val adsWatchedToday = adRewards.count { it.dateKey == today }

    val topLevelNavItems = remember(cmsConfig) {
        val defaults = listOf(
            TopLevelNavItem("home", AppRoute.Home, cmsConfig.pages["home"]?.title?.ifBlank { "Home" } ?: "Home", Icons.Filled.Home, "nav_home"),
            TopLevelNavItem("earn", AppRoute.Earn, cmsConfig.pages["earn"]?.title?.ifBlank { "Earn" } ?: "Earn", Icons.Filled.AutoAwesome, "nav_earn"),
            TopLevelNavItem("ludo", AppRoute.Ludo, cmsConfig.pages["ludo"]?.title?.ifBlank { "Game" } ?: "Game", Icons.Filled.Casino, "nav_ludo"),
            TopLevelNavItem("wallet", AppRoute.Wallet, cmsConfig.pages["wallet"]?.title?.ifBlank { "Wallet" } ?: "Wallet", Icons.Filled.AccountBalanceWallet, "nav_wallet"),
            TopLevelNavItem("profile", AppRoute.Profile, cmsConfig.pages["profile"]?.title?.ifBlank { "Profile" } ?: "Profile", Icons.Filled.Person, "nav_profile")
        )
        val byKey = defaults.associateBy { it.key }
        val ordered = cmsConfig.navOrder.mapNotNull { key ->
            val item = byKey[key] ?: return@mapNotNull null
            val pageEnabled = cmsConfig.pages[key]?.enabled ?: true
            if (key == "home" || pageEnabled) item else null
        }
        val missing = defaults.filter { it.key !in ordered.map { o -> o.key } && (it.key == "home" || (cmsConfig.pages[it.key]?.enabled ?: true)) }
        (ordered + missing).ifEmpty { defaults }
    }

    LaunchedEffect(Unit) {
        mainViewModel.toastEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(appConfig.adsEnabled, adMobSettings) {
        if (appConfig.adsEnabled && adMobSettings.adsEnabled) {
            activeAdsManager.preloadConfiguredAds(adMobSettings)
        }
    }

    // Maintenance Mode Gate for non-admin users
    if (appConfig.maintenanceMode && !isAdmin) {
        Arena3dAtmosphericBackground {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Arena3dCard(
                    cornerRadius = 28.dp,
                    elevation = 12.dp,
                    accentColor = GoldAccent,
                    modifier = Modifier.widthIn(max = 480.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Arena3dIconBadge(
                            icon = Icons.Filled.Build,
                            accent = GoldAccent,
                            contentDescription = "Maintenance Mode",
                            size = 68.dp,
                            iconSize = 34.dp
                        )
                        Text(
                            text = "Scheduled Maintenance",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = appConfig.maintenanceMessage,
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Tactile3dButton(
                            text = "Sign Out",
                            icon = Icons.Filled.Logout,
                            onClick = onSignOut,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            skirtColor = BrandBlueSkirt,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("maintenance_sign_out_button")
                        )
                    }
                }
            }
        }
        return
    }

    val navigateTopLevel: (AppRoute) -> Unit = { route ->
        if (route == AppRoute.Wallet) openWalletInWithdrawMode = false
        if (route == AppRoute.Home) {
            if (localLudo.active) {
                mainViewModel.exitLocalPractice()
            }
            val popped = navController.popBackStack<AppRoute.Home>(inclusive = false)
            if (!popped) {
                navController.navigate(AppRoute.Home) {
                    popUpTo(navController.graph.findStartDestination().id) { inclusive = true }
                    launchSingleTop = true
                }
            }
        } else {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    val navigateDeepLink: (String) -> Unit = { routeStr ->
        when {
            routeStr.startsWith("ludo_room:") -> {
                val rid = routeStr.removePrefix("ludo_room:")
                if (rid.isNotBlank()) navController.navigate(AppRoute.LudoMatch(rid))
            }
            routeStr.startsWith("custom:") -> {
                val pageId = routeStr.removePrefix("custom:")
                if (pageId.isNotBlank()) navController.navigate(AppRoute.CustomCms(pageId))
            }
            routeStr == "wallet" -> {
                openWalletInWithdrawMode = false
                navigateTopLevel(AppRoute.Wallet)
            }
            routeStr == "withdraw" -> {
                openWalletInWithdrawMode = true
                navigateTopLevel(AppRoute.Wallet)
            }
            routeStr == "tasks" -> navController.navigate(AppRoute.Tasks)
            routeStr == "referral" -> navController.navigate(AppRoute.Referral)
            routeStr == "earn" -> {
                selectedEarnTab = EarnTab.CHECKIN
                navigateTopLevel(AppRoute.Earn)
            }
            routeStr == "ludo" || routeStr == "game" -> navigateTopLevel(AppRoute.Ludo)
            routeStr == "support" -> navController.navigate(AppRoute.Support)
            routeStr == "notifications" -> navController.navigate(AppRoute.Notifications)
            routeStr == "home" -> navigateTopLevel(AppRoute.Home)
        }
    }

    LaunchedEffect(initialDeepLink) {
        if (!initialDeepLink.isNullOrBlank()) {
            navigateDeepLink(initialDeepLink)
            onClearDeepLink()
        }
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val showPrimaryChrome = currentDestination?.hasRoute<AppRoute.Admin>() != true

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f

    Arena3dAtmosphericBackground {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (useRail && showPrimaryChrome) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        modifier = Modifier
                            .fillMaxHeight()
                            .border(
                                width = 1.dp,
                                color = if (isDark) MaterialTheme.colorScheme.outline else AuthCardBorderLight
                            )
                    ) {
                        Spacer(Modifier.weight(0.1f))
                        topLevelNavItems.forEach { item ->
                            val selected = currentDestination?.hasRoute(item.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = AuthRoyalBlue,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag(item.tag)
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }

                Scaffold(
                    modifier = Modifier.weight(1f),
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        if (showPrimaryChrome) {
                            Column {
                                TopAppBar(
                                    title = {
                                        BcpArenaCompactBrandMark(
                                            modifier = Modifier.clickable { navigateTopLevel(AppRoute.Home) }
                                        )
                                    },
                                    actions = {
                                        // Single unified BCP Points pill
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(999.dp),
                                            shadowElevation = 3.dp,
                                            modifier = Modifier
                                                .border(
                                                    1.dp,
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.32f),
                                                    RoundedCornerShape(999.dp)
                                                )
                                                .clip(RoundedCornerShape(999.dp))
                                                .clickable {
                                                    openWalletInWithdrawMode = false
                                                    navigateTopLevel(AppRoute.Wallet)
                                                }
                                                .testTag("topbar_wallet_chip")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.AccountBalanceWallet,
                                                    contentDescription = "BCP Points Wallet",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(5.dp))
                                                Text(
                                                    text = "${formatBcp(wallet.totalBalance)} BCP",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }

                                        Spacer(Modifier.width(4.dp))

                                        IconButton(
                                            onClick = { navController.navigate(AppRoute.Notifications) },
                                            modifier = Modifier
                                                .padding(end = 2.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surface)
                                                .border(
                                                    1.dp,
                                                    MaterialTheme.colorScheme.outline,
                                                    CircleShape
                                                )
                                                .size(40.dp)
                                                .testTag("topbar_notifications_button")
                                        ) {
                                            BadgedBox(
                                                badge = {
                                                    if (unreadCount > 0) {
                                                        Badge { Text(unreadCount.coerceAtMost(99).toString()) }
                                                    }
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Notifications,
                                                    contentDescription = "Notifications",
                                                    tint = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }

                                        if (isAdmin) {
                                            Spacer(Modifier.width(4.dp))
                                            IconButton(
                                                onClick = { navController.navigate(AppRoute.Admin) },
                                                modifier = Modifier
                                                    .padding(end = 6.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                                    .border(
                                                        1.dp,
                                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                                                        CircleShape
                                                    )
                                                    .size(40.dp)
                                                    .testTag("topbar_admin_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.AdminPanelSettings,
                                                    contentDescription = "Admin Panel",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    },
                                    colors = TopAppBarDefaults.topAppBarColors(
                                        containerColor = Color.Transparent,
                                        scrolledContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                                    )
                                )
                                if (appConfig.maintenanceMode && isAdmin) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "MAINTENANCE MODE ACTIVE (Admin Bypass Enabled)",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    },
                    bottomBar = {
                        if (!useRail && showPrimaryChrome) {
                            val navDockShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = navDockShape,
                                shadowElevation = 14.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = 1.dp,
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                if (isDark) MaterialTheme.colorScheme.outline else AuthCardBorderLight,
                                                Color.Transparent
                                            )
                                        ),
                                        shape = navDockShape
                                    )
                            ) {
                                NavigationBar(
                                    containerColor = Color.Transparent,
                                    tonalElevation = 0.dp
                                ) {
                                    topLevelNavItems.forEach { item ->
                                        val selected = currentDestination?.hasRoute(item.route::class) == true
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = { navigateTopLevel(item.route) },
                                            icon = { Icon(item.icon, contentDescription = item.label) },
                                            label = {
                                                Text(
                                                    item.label,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 1
                                                )
                                            },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                            ),
                                            modifier = Modifier.testTag(item.tag)
                                        )
                                    }
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        val animDuration = if (motionEnabled) 220 else 0
                        NavHost(
                            navController = navController,
                            startDestination = AppRoute.Home,
                            enterTransition = { fadeIn(tween(animDuration)) },
                            exitTransition = { fadeOut(tween(animDuration)) }
                        ) {
                            composable<AppRoute.Home> {
                                HomeScreen(
                                    profileState = userProfileState,
                                    walletState = walletState,
                                    transactionsState = transactionsState,
                                    tasksState = activeTasksState,
                                    submissions = mySubmissions,
                                    campaigns = campaigns,
                                    announcements = announcements,
                                    appConfig = appConfig,
                                    rewardConfigs = rewardConfigs,
                                    referralSettings = referralSettings,
                                    adMobSettings = adMobSettings,
                                    unifiedAdsManager = activeAdsManager,
                                    cmsPage = cmsConfig.pages["home"] ?: CmsPageConfig(),
                                    customPages = cmsConfig.customPages.filter { it.enabled }.sortedBy { it.displayOrder },
                                    checkedInToday = checkedInToday,
                                    scratchUsedToday = scratchUsedToday,
                                    spinUsedToday = spinUsedToday,
                                    adsWatchedToday = adsWatchedToday,
                                    unreadNotifications = unreadCount,
                                    onNavigateEarnTab = { tab ->
                                        selectedEarnTab = tab
                                        navigateTopLevel(AppRoute.Earn)
                                    },
                                    onNavigateTasks = { navController.navigate(AppRoute.Tasks) },
                                    onNavigateReferral = { navController.navigate(AppRoute.Referral) },
                                    onNavigateWithdraw = {
                                        openWalletInWithdrawMode = true
                                        navigateTopLevel(AppRoute.Wallet)
                                    },
                                    onNavigateLudo = { navigateTopLevel(AppRoute.Ludo) },
                                    onStartLocalPractice = { mode ->
                                        mainViewModel.startLocalPractice(mode)
                                        navigateTopLevel(AppRoute.Ludo)
                                    },
                                    onStartLocalPassAndPlay = { mode ->
                                        mainViewModel.startLocalMultiplayer(mode)
                                        navigateTopLevel(AppRoute.Ludo)
                                    },
                                    onNavigateWallet = {
                                        openWalletInWithdrawMode = false
                                        navigateTopLevel(AppRoute.Wallet)
                                    },
                                    onNavigateNotifications = { navController.navigate(AppRoute.Notifications) },
                                    onOpenCustomPage = { pageId -> navController.navigate(AppRoute.CustomCms(pageId)) },
                                    onQuickCheckin = {
                                        if (rewardConfigs["daily_checkin"]?.requireRewardedAd == true) {
                                            selectedEarnTab = EarnTab.CHECKIN
                                            navigateTopLevel(AppRoute.Earn)
                                            mainViewModel.emitMessage("Watch a short Rewarded Ad to unlock today's Check-In.")
                                        } else {
                                            mainViewModel.claimDailyCheckin()
                                        }
                                    }
                                )
                            }

                            composable<AppRoute.Earn> {
                                EarnScreen(
                                    initialTab = selectedEarnTab,
                                    currentUserId = currentUserId,
                                    todayKey = today,
                                    appConfig = appConfig,
                                    cmsPage = cmsConfig.pages["earn"] ?: CmsPageConfig(),
                                    rewardConfigs = rewardConfigs,
                                    checkinConfig = mainViewModel.parseCheckinConfig(),
                                    adCooldownConfig = adCooldownConfig,
                                    adCooldowns = adCooldowns,
                                    serverClockOffsetMillis = serverClockOffsetMillis,
                                    checkins = checkins,
                                    scratchSessions = scratchSessions,
                                    spinSessions = spinSessions,
                                    adRewards = adRewards,
                                    campaigns = campaigns,
                                    adMobSettings = adMobSettings,
                                    unifiedAdsManager = activeAdsManager,
                                    scratchConfig = mainViewModel.parseScratchConfig(),
                                    spinSegments = mainViewModel.parseSpinSegments(),
                                    adVerificationState = adVerificationState,
                                    inFlightActions = inFlightActions,
                                    soundEnabled = prefs.soundEffectsEnabled,
                                    hapticsEnabled = prefs.hapticsEnabled,
                                    onClaimCheckin = { claimId -> mainViewModel.claimDailyCheckin(claimId) },
                                    onPlayScratch = { claimId, cb -> mainViewModel.playScratchCard(claimId, cb) },
                                    onPlaySpin = { claimId, cb -> mainViewModel.playSpinWheel(claimId, cb) },
                                    onAdRewardEarned = { network, unitId, claimId ->
                                        mainViewModel.recordAdMobReward(unitId, claimId, network)
                                    },
                                    onAdDismissedWithoutReward = { mainViewModel.onAdDismissedWithoutReward() },
                                    onAdFailedToShow = { msg -> mainViewModel.onAdFailedToShow(msg) },
                                    onRetryAdVerification = { mainViewModel.retryPendingAdRewardVerification() },
                                    onResetAdVerification = { mainViewModel.resetAdVerificationState() },
                                    onShowMessage = { msg -> mainViewModel.emitMessage(msg) }
                                )
                            }

                            composable<AppRoute.Tasks> {
                                BackHandler { navController.popBackStack() }
                                TasksScreen(
                                    tasksState = activeTasksState,
                                    submissions = mySubmissions,
                                    tasksEnabled = appConfig.tasksEnabled,
                                    inFlightActions = inFlightActions,
                                    onSubmitTask = { task, ans, ref, url, onDone ->
                                        mainViewModel.submitTask(task, ans, ref, url, onDone)
                                    }
                                )
                            }

                            composable<AppRoute.Referral> {
                                BackHandler { navController.popBackStack() }
                                ReferralScreen(
                                    profile = userProfile,
                                    cmsPage = cmsConfig.pages["referral"] ?: CmsPageConfig(),
                                    referralSettings = referralSettings,
                                    referralsEnabled = appConfig.referralsEnabled,
                                    myReferrals = myReferrals,
                                    myReferralPayouts = myReferralPayouts,
                                    inFlightActions = inFlightActions,
                                    onRedeemCode = { code, onDone ->
                                        mainViewModel.redeemReferralCode(code, onDone)
                                    },
                                    onShowMessage = { msg -> mainViewModel.emitMessage(msg) }
                                )
                            }

                            composable<AppRoute.Wallet> {
                                WalletWithdrawScreen(
                                    initialShowWithdraw = openWalletInWithdrawMode,
                                    cmsPage = cmsConfig.pages["wallet"] ?: CmsPageConfig(),
                                    walletState = walletState,
                                    transactionsState = transactionsState,
                                    withdrawalSettings = withdrawalSettings,
                                    withdrawals = withdrawals,
                                    withdrawalsEnabled = appConfig.withdrawalsEnabled,
                                    isSubmittingWithdrawal = "withdraw" in inFlightActions,
                                    onNavigateEarn = {
                                        selectedEarnTab = EarnTab.CHECKIN
                                        navigateTopLevel(AppRoute.Earn)
                                    },
                                    onRequestWithdrawal = { methodRule, amt, details, onDone ->
                                        mainViewModel.requestWithdrawal(methodRule, amt, details, onDone)
                                    },
                                    onCancelWithdrawal = { req -> mainViewModel.cancelWithdrawal(req) }
                                )
                            }

                            composable<AppRoute.Ludo> {
                                LudoScreen(
                                    currentUserId = currentUserId,
                                    cmsPage = cmsConfig.pages["ludo"] ?: CmsPageConfig(),
                                    ludoSettings = ludoSettings,
                                    contests = gameContests.contests.filter { it.enabled }.sortedBy { it.displayOrder },
                                    ludoEnabled = appConfig.ludoEnabled,
                                    bcpBalance = wallet.totalBalance,
                                    publicRooms = publicRooms,
                                    myRooms = myRooms,
                                    matchHistory = matchHistory,
                                    leaderboard = leaderboard,
                                    localLudo = localLudo,
                                    adsGloballyEnabled = appConfig.adsEnabled,
                                    adMobSettings = adMobSettings,
                                    unifiedAdsManager = activeAdsManager,
                                    soundEnabled = prefs.soundEffectsEnabled,
                                    hapticsEnabled = prefs.hapticsEnabled,
                                    onToggleSound = { mainViewModel.setSoundEffectsEnabled(it) },
                                    onToggleHaptics = { mainViewModel.setHapticsEnabled(it) },
                                    onStartContestMatch = { contest -> mainViewModel.startLocalContestMatch(contest) },
                                    onCreateRoom = { mode, vis, freePlay, fee, contest, onCreated ->
                                        mainViewModel.createLudoRoom(mode, vis, freePlay, fee, contest, onCreated)
                                    },
                                    onJoinByCode = { code, onJoined ->
                                        mainViewModel.joinRoomByCode(code, onJoined)
                                    },
                                    onJoinPublicRoom = { room, onJoined ->
                                        mainViewModel.joinPublicRoom(room, onJoined)
                                    },
                                    onOpenOnlineRoom = { roomId ->
                                        navController.navigate(AppRoute.LudoMatch(roomId))
                                    },
                                    onStartLocalPractice = { mode -> mainViewModel.startLocalPractice(mode) },
                                    onStartLocalMultiplayer = { mode -> mainViewModel.startLocalMultiplayer(mode) },
                                    onRollLocalDice = { mainViewModel.rollLocalDice() },
                                    onMoveLocalToken = { idx -> mainViewModel.moveLocalToken(idx) },
                                    onClaimLocalWinnerAdBonus = { net, unitId, claimId ->
                                        mainViewModel.claimLocalWinnerAdBonus(net, unitId, claimId)
                                    },
                                    onExitLocalPractice = { mainViewModel.exitLocalPractice() },
                                    onShowMessage = { msg -> mainViewModel.emitMessage(msg) }
                                )
                            }

                            composable<AppRoute.LudoMatch> { entry ->
                                val args = entry.toRoute<AppRoute.LudoMatch>()
                                BackHandler { navController.popBackStack() }
                                val room by remember(args.roomId) {
                                    mainViewModel.observeRoom(args.roomId)
                                }.collectAsState(initial = null)
                                OnlineLudoMatchScreen(
                                    currentUserId = currentUserId,
                                    room = room,
                                    soundEnabled = prefs.soundEffectsEnabled,
                                    hapticsEnabled = prefs.hapticsEnabled,
                                    adsGloballyEnabled = appConfig.adsEnabled,
                                    adMobSettings = adMobSettings,
                                    unifiedAdsManager = activeAdsManager,
                                    onToggleSound = { mainViewModel.setSoundEffectsEnabled(it) },
                                    onToggleHaptics = { mainViewModel.setHapticsEnabled(it) },
                                    onStartRoom = { r -> mainViewModel.startWaitingRoom(r) },
                                    onRollDice = { r -> mainViewModel.rollDiceOnline(r) },
                                    onMoveToken = { r, idx -> mainViewModel.moveTokenOnline(r, idx) },
                                    onClaimWinnerAdBonus = { r, net, claimId ->
                                        mainViewModel.claimOnlineWinnerAdBonus(r, net, claimId)
                                    },
                                    onShowMessage = { msg -> mainViewModel.emitMessage(msg) },
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable<AppRoute.Notifications> {
                                BackHandler { navController.popBackStack() }
                                NotificationsScreen(
                                    notifications = notifications,
                                    announcements = announcements,
                                    preferences = prefs,
                                    onMarkRead = { id -> mainViewModel.markNotificationRead(id) },
                                    onMarkAllRead = { mainViewModel.markAllNotificationsRead() },
                                    onDeepLink = navigateDeepLink,
                                    onUpdatePrefs = { r, w, l, a, c ->
                                        mainViewModel.setNotificationPrefs(r, w, l, a, c)
                                    }
                                )
                            }

                            composable<AppRoute.Profile> {
                                ProfileScreen(
                                    profileState = userProfileState,
                                    isAdmin = isAdmin,
                                    preferences = prefs,
                                    cmsConfig = cmsConfig,
                                    onUpdateName = { name -> mainViewModel.updateDisplayName(name) },
                                    onSetTheme = { t -> mainViewModel.setThemePreference(t) },
                                    onSetHaptics = { h -> mainViewModel.setHapticsEnabled(h) },
                                    onSetSoundEffects = { s -> mainViewModel.setSoundEffectsEnabled(s) },
                                    onOpenReferral = { navController.navigate(AppRoute.Referral) },
                                    onOpenSupport = { navController.navigate(AppRoute.Support) },
                                    onOpenCustomPage = { pageId -> navController.navigate(AppRoute.CustomCms(pageId)) },
                                    onOpenAdminPanel = {
                                        if (isAdmin) navController.navigate(AppRoute.Admin)
                                    },
                                    onSignOut = onSignOut
                                )
                            }

                            composable<AppRoute.Support> {
                                BackHandler { navController.popBackStack() }
                                SupportScreen(
                                    requests = supportRequests,
                                    cmsConfig = cmsConfig,
                                    onSubmitSupport = { subj, cat, msg, onDone ->
                                        mainViewModel.submitSupportRequest(subj, cat, msg, onDone)
                                    }
                                )
                            }

                            composable<AppRoute.CustomCms> { entry ->
                                val args = entry.toRoute<AppRoute.CustomCms>()
                                val page = cmsConfig.customPages.firstOrNull { it.id == args.pageId && it.enabled }
                                BackHandler { navController.popBackStack() }
                                CustomCmsPageScreen(
                                    page = page,
                                    onActionRoute = navigateDeepLink,
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable<AppRoute.Admin> {
                                BackHandler { navController.popBackStack() }
                                if (isAdmin) {
                                    val adminVm: AdminViewModel = viewModel(
                                        key = "admin_$currentUserId",
                                        factory = object : ViewModelProvider.Factory {
                                            @Suppress("UNCHECKED_CAST")
                                            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                                return AdminViewModel(db, auth) as T
                                            }
                                        }
                                    )
                                    LaunchedEffect(adminVm) {
                                        adminVm.adminEvents.collect { msg ->
                                            snackbarHostState.showSnackbar(msg)
                                        }
                                    }
                                    AdminPanelScreen(
                                        adminViewModel = adminVm,
                                        rewardConfigs = rewardConfigs,
                                        withdrawalSettings = withdrawalSettings,
                                        onBack = { navController.popBackStack() }
                                    )
                                } else {
                                    LaunchedEffect(Unit) {
                                        snackbarHostState.showSnackbar("Admin privileges required.")
                                        navController.popBackStack()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomCmsPageScreen(
    page: CustomCmsPage?,
    onActionRoute: (String) -> Unit,
    onBack: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start
            ) {
                Arena3dCompactButton(
                    text = "Back",
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    onClick = onBack,
                    filled = false,
                    modifier = Modifier.testTag("custom_cms_back_button")
                )
            }
        }
        if (page == null) {
            item {
                EmptyStateCard(
                    title = "Page Unavailable",
                    message = "This page has been disabled or removed by an administrator."
                )
            }
        } else {
            item {
                Arena3dPageHeroHeader(
                    title = page.title,
                    subtitle = page.heading,
                    icon = Icons.Filled.Article,
                    badgeColor = GoldAccent
                )
            }
            item {
                Arena3dCard(
                    cornerRadius = 22.dp,
                    elevation = 5.dp,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    if (page.heading.isNotBlank()) {
                        Text(
                            text = page.heading,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    Text(
                        text = page.body.ifBlank { "No content added yet." },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (page.buttonLabel.isNotBlank()) {
                        Spacer(Modifier.height(16.dp))
                        Tactile3dButton(
                            text = page.buttonLabel,
                            onClick = { onActionRoute(page.targetRoute) },
                            containerColor = MaterialTheme.colorScheme.primary,
                            skirtColor = BrandBlueSkirt,
                            height = 48.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("custom_cms_cta_button")
                        )
                    }
                }
            }
        }
    }
}
