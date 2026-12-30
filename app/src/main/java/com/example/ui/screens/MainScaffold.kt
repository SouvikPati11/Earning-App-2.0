package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.core.AdMobManager
import com.example.core.AnalyticsManager
import com.example.core.AppOpenAdManager
import com.example.core.PlayReviewManager
import com.example.core.PreferencesManager
import com.example.core.UiState
import com.example.core.UnifiedAdsManager
import com.example.core.findActivity
import com.example.data.model.AdNetworkType
import com.example.data.model.BcpWallet
import com.example.data.model.CmsPageConfig
import com.example.data.model.CustomCmsPage
import com.example.data.model.MiniGameKeys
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
import com.example.ui.games.QuizGameScreen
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
    preferencesManager: PreferencesManager? = null,
    appOpenAdManager: AppOpenAdManager? = null,
    mainViewModel: MainViewModel,
    initialDeepLink: String?,
    onClearDeepLink: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val activeAdsManager = unifiedAdsManager ?: remember(adMobManager, context) {
        UnifiedAdsManager(context.applicationContext, adMobManager)
    }
    val playReviewManager = remember(context, preferencesManager) {
        preferencesManager?.let { PlayReviewManager(context.applicationContext, it) }
    }
    val prefs by mainViewModel.userPreferences.collectAsState()
    val motionEnabled = rememberMotionEnabled()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val userProfileState by mainViewModel.userProfile.collectAsState()
    val adminRole by mainViewModel.adminRole.collectAsState()
    val walletState by mainViewModel.wallet.collectAsState()
    val transactionsState by mainViewModel.transactions.collectAsState()
    val diamondWallet by mainViewModel.diamondWallet.collectAsState()
    val diamondLedger by mainViewModel.diamondLedger.collectAsState()
    val diamondConfig by mainViewModel.diamondConfig.collectAsState()
    val creditedDiamondsByKey by mainViewModel.creditedDiamondsByKey.collectAsState()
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
    val todayWithdrawalDaily by mainViewModel.todayWithdrawalDaily.collectAsState()
    val withdrawalEligibility by mainViewModel.withdrawalEligibility.collectAsState()
    val withdrawalEligibilityLoading by mainViewModel.withdrawalEligibilityLoading.collectAsState()
    val withdrawalEligibilityError by mainViewModel.withdrawalEligibilityError.collectAsState()
    val campaignsLoadError by mainViewModel.campaignsLoadError.collectAsState()
    val pendingTaskClaims by mainViewModel.pendingTaskClaims.collectAsState()
    val championsProgress by mainViewModel.championsProgress.collectAsState()
    val championsLoading by mainViewModel.championsLoading.collectAsState()
    val taskCategoriesConfig by mainViewModel.taskCategoriesConfig.collectAsState()
    val leaderboardStates by mainViewModel.leaderboardStates.collectAsState()
    val adMobSettings by mainViewModel.adMobSettings.collectAsState()
    val ludoSettings by mainViewModel.ludoSettings.collectAsState()
    val gameContests by mainViewModel.gameContests.collectAsState()
    val miniGamesConfig by mainViewModel.miniGamesConfig.collectAsState()
    val quizConfig by mainViewModel.quizConfig.collectAsState()
    val htmlGames by mainViewModel.htmlGames.collectAsState()
    val referralSettings by mainViewModel.referralSettings.collectAsState()
    val myReferrals by mainViewModel.myReferrals.collectAsState()
    val myReferralPayouts by mainViewModel.myReferralPayouts.collectAsState()
    val publicRooms by mainViewModel.publicRooms.collectAsState()
    val myRooms by mainViewModel.myRooms.collectAsState()
    val matchHistory by mainViewModel.matchHistory.collectAsState()
    val localLudo by mainViewModel.localLudo.collectAsState()
    val notifications by mainViewModel.notifications.collectAsState()
    val announcements by mainViewModel.announcements.collectAsState()
    val supportRequests by mainViewModel.supportRequests.collectAsState()
    val adVerificationState by mainViewModel.adVerificationState.collectAsState()
    val unityS2sVerifiedOnServer by mainViewModel.unityS2sVerifiedOnServer.collectAsState()
    val metaSsvVerifiedOnServer by mainViewModel.metaSsvVerifiedOnServer.collectAsState()
    val inFlightActions by mainViewModel.inFlightActions.collectAsState()

    var openWalletInWithdrawMode by remember { mutableStateOf(false) }
    var walletWithdrawTrigger by remember { mutableIntStateOf(0) }
    var isMiniGameActive by remember { mutableStateOf(false) }
    var selectedEarnTab by remember { mutableStateOf(EarnTab.CHECKIN) }

    val userProfile = (userProfileState as? UiState.Success)?.data
    val isAdmin = mainViewModel.isBootstrapAdminEmail() || (adminRole?.active == true)
    val wallet = (walletState as? UiState.Success)?.data ?: BcpWallet()
    val lifecycleOwner = LocalLifecycleOwner.current
    val scaffoldScope = rememberCoroutineScope()
    val backInterstitialTracker = remember(currentUserId) {
        com.example.domain.BackInterstitialSessionTracker(android.os.SystemClock.elapsedRealtime())
    }
    val actionInterstitialTracker = remember(currentUserId) {
        com.example.domain.ActionInterstitialSessionTracker()
    }
    DisposableEffect(lifecycleOwner, backInterstitialTracker) {
        val observer = LifecycleEventObserver { _, event ->
            val now = android.os.SystemClock.elapsedRealtime()
            when (event) {
                Lifecycle.Event.ON_RESUME -> backInterstitialTracker.onForegroundStart(now)
                Lifecycle.Event.ON_PAUSE -> backInterstitialTracker.onForegroundPause(now)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val runEligibleBackWithInterstitial: (routeKey: String, isExitConfirmation: Boolean, onProceed: () -> Unit) -> Unit = { routeKey, isExitConfirmation, onProceed ->
        val act = context.findActivity()
        val cfg = com.example.domain.BackInterstitialConfig(
            enabled = appConfig.adsEnabled && adMobSettings.adsEnabled && adMobSettings.interstitialEnabled && adMobSettings.backInterstitialEnabled,
            minSessionSeconds = adMobSettings.backInterstitialMinSessionSeconds,
            cooldownSeconds = adMobSettings.backInterstitialCooldownSeconds,
            maxPerSession = adMobSettings.backInterstitialMaxPerSession,
            showOnExit = adMobSettings.backInterstitialShowOnExit
        )
        val now = android.os.SystemClock.elapsedRealtime()
        val decision = backInterstitialTracker.evaluate(
            config = cfg,
            request = com.example.domain.BackInterstitialRequest(
                currentRoute = routeKey,
                isExitConfirmation = isExitConfirmation,
                removeAdsUnlocked = userProfile?.removeAdsUnlocked == true,
                hasInFlightTransactionOrClaim = inFlightActions.isNotEmpty(),
                nowMs = now
            )
        )
        if (!decision.shouldShow || act == null) {
            if (decision.reason != "ad_in_flight") {
                onProceed()
            }
        } else {
            backInterstitialTracker.markAdDisplayStarted()
            activeAdsManager.showInterstitialIfReady(
                activity = act,
                settings = adMobSettings,
                placementEnabled = cfg.enabled,
                placementTag = "back_navigation",
                userRemoveAdsUnlocked = userProfile?.removeAdsUnlocked == true,
                onClosed = { onProceed() },
                onShownResult = { shown ->
                    backInterstitialTracker.markAdDisplayCompleted(android.os.SystemClock.elapsedRealtime(), shown)
                }
            )
        }
    }
    val runEligibleActionInterstitial: (placementTag: String, onProceed: () -> Unit) -> Unit = { placementTag, onProceed ->
        val act = context.findActivity()
        val now = android.os.SystemClock.elapsedRealtime()
        val decision = actionInterstitialTracker.evaluate(
            request = com.example.domain.ActionInterstitialRequest(
                placementTag = placementTag,
                adsGloballyEnabled = appConfig.adsEnabled && adMobSettings.adsEnabled && adMobSettings.interstitialEnabled,
                removeAdsUnlocked = userProfile?.removeAdsUnlocked == true,
                hasInFlightTransactionOrClaim = inFlightActions.isNotEmpty() || isMiniGameActive,
                nowMs = now
            )
        )
        if (!decision.shouldShow || act == null) {
            if (decision.reason != "ad_in_flight") {
                onProceed()
            }
        } else {
            actionInterstitialTracker.markAdDisplayStarted(now)
            activeAdsManager.showInterstitialIfReady(
                activity = act,
                settings = adMobSettings,
                placementEnabled = appConfig.adsEnabled && adMobSettings.adsEnabled && adMobSettings.interstitialEnabled,
                placementTag = placementTag,
                userRemoveAdsUnlocked = userProfile?.removeAdsUnlocked == true,
                onClosed = { onProceed() },
                onShownResult = { shown ->
                    actionInterstitialTracker.markAdDisplayCompleted(android.os.SystemClock.elapsedRealtime(), shown)
                }
            )
        }
    }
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

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        AnalyticsManager.logFeatureUsage("notifications_permission", if (granted) "granted" else "denied")
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(unityS2sVerifiedOnServer, metaSsvVerifiedOnServer) {
        activeAdsManager.setUnityS2sVerifiedOnServer(unityS2sVerifiedOnServer)
        activeAdsManager.setMetaSsvVerifiedOnServer(metaSsvVerifiedOnServer)
    }

    LaunchedEffect(adMobSettings, userProfile?.removeAdsUnlocked, unityS2sVerifiedOnServer, metaSsvVerifiedOnServer, currentUserId) {
        val removeAds = userProfile?.removeAdsUnlocked == true
        activeAdsManager.setUnityS2sVerifiedOnServer(unityS2sVerifiedOnServer)
        activeAdsManager.setMetaSsvVerifiedOnServer(metaSsvVerifiedOnServer)
        activeAdsManager.preloadConfiguredAds(adMobSettings, userRemoveAdsUnlocked = removeAds, userId = currentUserId)
        appOpenAdManager?.preloadIfEligible(adMobSettings)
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

    fun navigateTopLevel(route: AppRoute, resetWalletWithdraw: Boolean = true) {
        isMiniGameActive = false
        if (route == AppRoute.Wallet && resetWalletWithdraw) {
            openWalletInWithdrawMode = false
        }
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

    val quizRule = miniGamesConfig.ruleFor(MiniGameKeys.QUIZ)
    val openQuizFromHome: () -> Unit = {
        if (!quizRule.enabled) {
            mainViewModel.emitMessage("${quizRule.title} is currently disabled by Admin.")
        } else {
            context.findActivity()?.let { act ->
                activeAdsManager.showInterstitialIfReady(
                    activity = act,
                    settings = adMobSettings,
                    placementEnabled = appConfig.adsEnabled && adMobSettings.adsEnabled && quizRule.interstitialEnabled,
                    placementTag = "quiz",
                    userRemoveAdsUnlocked = userProfile?.removeAdsUnlocked == true
                )
            }
            navController.navigate(AppRoute.Quiz) {
                launchSingleTop = true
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
                walletWithdrawTrigger++
                navigateTopLevel(AppRoute.Wallet, resetWalletWithdraw = false)
            }
            routeStr == "tasks" -> navController.navigate(AppRoute.Tasks)
            routeStr == "referral" -> navController.navigate(AppRoute.Referral)
            routeStr == "quiz" -> openQuizFromHome()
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
    val isAdminRoute = currentDestination?.hasRoute<AppRoute.Admin>() == true
    val isSupportRoute = currentDestination?.hasRoute<AppRoute.Support>() == true
    val isHomeRoute = currentDestination?.hasRoute<AppRoute.Home>() == true
    val isWithdrawRoute = currentDestination?.hasRoute<AppRoute.Wallet>() == true && openWalletInWithdrawMode
    val isQuizRoute = currentDestination?.hasRoute<AppRoute.Quiz>() == true
    val isLegalRoute = currentDestination?.hasRoute<AppRoute.TermsOfUse>() == true ||
        currentDestination?.hasRoute<AppRoute.PrivacyPolicy>() == true
    val showPrimaryChrome = !isAdminRoute && !isLegalRoute
    val showNavChrome = showPrimaryChrome && !localLudo.active && !isMiniGameActive && !isQuizRoute

    LaunchedEffect(currentDestination?.route) {
        val route = currentDestination?.route.orEmpty()
        if (route.isNotBlank()) {
            val screenLabel = route.substringAfterLast(".").substringBefore("/").substringBefore("?")
            if (screenLabel.isNotBlank()) {
                AnalyticsManager.logScreenView(screenLabel)
            }
        }
    }

    LaunchedEffect(
        adMobSettings,
        prefs,
        userProfile?.removeAdsUnlocked,
        isAdminRoute,
        isSupportRoute,
        isWithdrawRoute,
        inFlightActions
    ) {
        appOpenAdManager?.apply {
            latestSettings = adMobSettings
            latestPreferences = prefs
            isUserSignedIn = true
            userRemoveAdsUnlocked = userProfile?.removeAdsUnlocked == true
            isSuppressedContext = isAdminRoute || isSupportRoute || isWithdrawRoute || ("withdraw" in inFlightActions)
        }
    }

    LaunchedEffect(
        isHomeRoute,
        prefs.firstAppSeenAtMillis,
        prefs.lastReviewPromptAtMillis,
        prefs.withdrawalReviewPendingPriority,
        inFlightActions,
        localLudo.active
    ) {
        if (isHomeRoute && playReviewManager != null) {
            playReviewManager.maybeTriggerReview(
                activity = context.findActivity(),
                prefs = prefs,
                currentRoute = "home",
                isAnyDialogOpen = false,
                isBusyLoading = inFlightActions.isNotEmpty() || localLudo.active
            )
        }
    }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.3f

    Arena3dAtmosphericBackground {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (useRail && showNavChrome) {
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
                                            modifier = Modifier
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

                                        IconButton(
                                            onClick = { navController.navigate(AppRoute.Notifications) },
                                            modifier = Modifier.testTag("topbar_notifications_button")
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
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }

                                        if (isAdmin) {
                                            IconButton(
                                                onClick = { navController.navigate(AppRoute.Admin) },
                                                modifier = Modifier.testTag("topbar_admin_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.AdminPanelSettings,
                                                    contentDescription = "Admin Panel",
                                                    tint = MaterialTheme.colorScheme.primary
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
                        if (!useRail && showNavChrome) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                tonalElevation = 2.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    androidx.compose.material3.HorizontalDivider(
                                        thickness = 0.8.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant
                                    )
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
                                BackHandler(
                                    enabled = appConfig.adsEnabled &&
                                        adMobSettings.adsEnabled &&
                                        adMobSettings.interstitialEnabled &&
                                        adMobSettings.backInterstitialEnabled &&
                                        adMobSettings.backInterstitialShowOnExit
                                ) {
                                    runEligibleBackWithInterstitial("home", true) {
                                        context.findActivity()?.finish()
                                    }
                                }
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
                                    diamondWallet = diamondWallet,
                                    diamondConfig = diamondConfig,
                                    unifiedAdsManager = activeAdsManager,
                                    cmsPage = cmsConfig.pages["home"] ?: CmsPageConfig(),
                                    customPages = cmsConfig.customPages.filter { it.enabled }.sortedBy { it.displayOrder },
                                    checkedInToday = checkedInToday,
                                    scratchUsedToday = scratchUsedToday,
                                    spinUsedToday = spinUsedToday,
                                    adsWatchedToday = adsWatchedToday,
                                    unreadNotifications = unreadCount,
                                    quizRule = quizRule,
                                    quizCategoryCount = quizConfig.categories.count { it.enabled },
                                    onNavigateEarnTab = { tab ->
                                        selectedEarnTab = tab
                                        navigateTopLevel(AppRoute.Earn)
                                    },
                                    onNavigateTasks = { navController.navigate(AppRoute.Tasks) },
                                    onNavigateReferral = {
                                        runEligibleActionInterstitial("open_referral") {
                                            navController.navigate(AppRoute.Referral)
                                        }
                                    },
                                    onNavigateWithdraw = {
                                        openWalletInWithdrawMode = true
                                        walletWithdrawTrigger++
                                        navigateTopLevel(AppRoute.Wallet, resetWalletWithdraw = false)
                                    },
                                    onNavigateLudo = { navigateTopLevel(AppRoute.Ludo) },
                                    onNavigateQuiz = openQuizFromHome,
                                    onNavigateWallet = {
                                        runEligibleActionInterstitial("open_wallet_history") {
                                            openWalletInWithdrawMode = false
                                            navigateTopLevel(AppRoute.Wallet)
                                        }
                                    },
                                    onNavigateNotifications = {
                                        runEligibleActionInterstitial("open_notifications") {
                                            navController.navigate(AppRoute.Notifications)
                                        }
                                    },
                                    onOpenCustomPage = { pageId ->
                                        runEligibleActionInterstitial("open_custom_cms") {
                                            navController.navigate(AppRoute.CustomCms(pageId))
                                        }
                                    },
                                    onQuickCheckin = {
                                        if (rewardConfigs["daily_checkin"]?.requireRewardedAd == true) {
                                            selectedEarnTab = EarnTab.CHECKIN
                                            navigateTopLevel(AppRoute.Earn)
                                            mainViewModel.emitMessage("Watch a short Rewarded Ad to unlock today's Check-In.")
                                        } else {
                                            mainViewModel.claimDailyCheckin()
                                        }
                                    },
                                    campaignsError = campaignsLoadError
                                )
                            }

                            composable<AppRoute.Earn> {
                                EarnScreen(
                                    initialTab = selectedEarnTab,
                                    currentUserId = currentUserId,
                                    availableBalanceBcp = wallet.totalBalance,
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
                                    diamondConfig = diamondConfig,
                                    creditedDiamondsByKey = creditedDiamondsByKey,
                                    unifiedAdsManager = activeAdsManager,
                                    scratchConfig = mainViewModel.parseScratchConfig(),
                                    spinSegments = mainViewModel.parseSpinSegments(),
                                    adVerificationState = adVerificationState,
                                    inFlightActions = inFlightActions,
                                    userRemoveAdsUnlocked = userProfile?.removeAdsUnlocked == true,
                                    soundEnabled = prefs.soundEffectsEnabled,
                                    hapticsEnabled = prefs.hapticsEnabled,
                                    onClaimCheckin = { claimId, net -> mainViewModel.claimDailyCheckin(claimId, net) },
                                    onPreviewScratchReward = { mainViewModel.previewScratchRewardBcp() },
                                    onPreviewSpinOutcome = { mainViewModel.previewSpinOutcome() },
                                    onPlayScratch = { claimId, roundId, fixedBcp, net, cb ->
                                        mainViewModel.playScratchCard(claimId, roundId, fixedBcp, cb, adNetwork = net)
                                    },
                                    onPlaySpin = { claimId, preferredIdx, roundId, fixedBcp, net, cb ->
                                        mainViewModel.playSpinWheel(claimId, preferredIdx, roundId, fixedBcp, cb, adNetwork = net)
                                    },
                                    onAdRewardEarned = { network, unitId, claimId ->
                                        mainViewModel.recordAdMobReward(
                                            adUnitId = unitId,
                                            claimId = claimId,
                                            adNetwork = network,
                                            onVerificationEvent = { net, status, message ->
                                                val stage = when (status) {
                                                    "VERIFIED" -> com.example.core.AdDiagnosticStage.REWARD
                                                    "FAILED" -> com.example.core.AdDiagnosticStage.FAILED
                                                    else -> com.example.core.AdDiagnosticStage.POLICY
                                                }
                                                activeAdsManager.recordDiagnostic(
                                                    network = net,
                                                    stage = stage,
                                                    format = com.example.data.model.AdFormatType.REWARDED,
                                                    placement = "watch_ad",
                                                    errorCode = "SSV_$status",
                                                    message = message
                                                )
                                            }
                                        )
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
                                var claimingSubmissionId by remember { mutableStateOf<String?>(null) }
                                TasksScreen(
                                    tasksState = activeTasksState,
                                    submissions = mySubmissions,
                                    diamondWallet = diamondWallet,
                                    diamondConfig = diamondConfig,
                                    taskCategoriesConfig = taskCategoriesConfig,
                                    availableBcp = wallet.totalBalance,
                                    champions = championsProgress,
                                    championsLoading = championsLoading,
                                    cmsPage = cmsConfig.pages["tasks"] ?: CmsPageConfig(),
                                    tasksEnabled = appConfig.tasksEnabled,
                                    inFlightActions = inFlightActions,
                                    claimingSubmissionId = claimingSubmissionId,
                                    onSubmitTask = { task, ans, ref, url, onDone ->
                                        mainViewModel.submitTask(task, ans, ref, url, onDone)
                                    },
                                    onConvertBcpToDiamond = { amountBcp, onResult ->
                                        mainViewModel.convertBcpToDiamond(amountBcp, onResult)
                                    },
                                    onRefreshChampions = { mainViewModel.refreshChampions() },
                                    onClaimChampion = { championId -> mainViewModel.claimChampionBonus(championId) },
                                    onCreateTaskWithDiamond = { key, title, desc, instr, cat, participants, costPer, url, isYt, reqShot, reqText, reqRef, reqUrl, onResult ->
                                        mainViewModel.createTaskWithDiamond(
                                            idempotencyKey = key,
                                            title = title,
                                            description = desc,
                                            instructions = instr,
                                            category = cat,
                                            requiredParticipants = participants,
                                            diamondCostPerParticipant = costPer,
                                            externalUrl = url,
                                            isYoutubeTask = isYt,
                                            requiresScreenshot = reqShot,
                                            requiresText = reqText,
                                            requiresReference = reqRef,
                                            requiresUrl = reqUrl,
                                            onResult = onResult
                                        )
                                    },
                                    onClaimYouTubeViewsTask = { task, watchedSeconds, onResult ->
                                        val act = context.findActivity()
                                        if (!com.example.data.remote.BackendClientProvider.isConfigured()) {
                                            val msg = com.example.domain.AdRewardFlowPolicy.BACKEND_NOT_CONFIGURED_MESSAGE
                                            mainViewModel.emitMessage(msg)
                                            onResult(Result.failure(IllegalStateException(msg)))
                                        } else if (act == null) {
                                            val msg = "Unable to open rewarded ad right now. Please retry."
                                            mainViewModel.emitMessage(msg)
                                            onResult(Result.failure(IllegalStateException(msg)))
                                        } else {
                                            fun attemptYouTubeClaimWithRetry(
                                                network: com.example.data.model.AdNetworkType,
                                                claimId: String,
                                                attempt: Int
                                            ) {
                                                mainViewModel.claimYouTubeViewsTaskReward(
                                                    taskId = task.id,
                                                    watchedSeconds = watchedSeconds,
                                                    adNetwork = network,
                                                    verifiedAdClaimId = claimId,
                                                    onResult = { res ->
                                                        res.onSuccess { body ->
                                                            claimingSubmissionId = null
                                                            if (body.alreadyClaimed || body.rewardBcp > 0L) {
                                                                onResult(Result.success(body.rewardBcp.coerceAtLeast(0L)))
                                                            } else {
                                                                onResult(Result.failure(IllegalStateException("Reward returned 0 BCP. Please retry.")))
                                                            }
                                                        }.onFailure { err ->
                                                            val nextDelay = if (err is com.example.data.repository.EarningRepository.AdRewardVerificationPendingException) {
                                                                com.example.domain.AdRewardFlowPolicy.pendingSsvRetryDelayMs(attempt)
                                                            } else null
                                                            if (nextDelay != null) {
                                                                scaffoldScope.launch {
                                                                    delay(nextDelay)
                                                                    attemptYouTubeClaimWithRetry(network, claimId, attempt + 1)
                                                                }
                                                            } else {
                                                                claimingSubmissionId = null
                                                                onResult(Result.failure(err))
                                                            }
                                                        }
                                                    }
                                                )
                                            }
                                            claimingSubmissionId = task.id
                                            activeAdsManager.showRewardedAd(
                                                activity = act,
                                                userId = currentUserId,
                                                settings = adMobSettings,
                                                placementTag = "task_claim",
                                                isCashRewardPlacement = true,
                                                submissionId = "ytv_${task.id}",
                                                verifiedOnly = true,
                                                onEarnedReward = { network, _, claimId ->
                                                    if (claimId.isNullOrBlank()) {
                                                        claimingSubmissionId = null
                                                        val msg = "Server verification claim ID missing. Please retry."
                                                        mainViewModel.emitMessage(msg)
                                                        onResult(Result.failure(IllegalStateException(msg)))
                                                    } else {
                                                        attemptYouTubeClaimWithRetry(network, claimId, 0)
                                                    }
                                                },
                                                onDismissedWithoutReward = {
                                                    claimingSubmissionId = null
                                                    val msg = "Watch the full rewarded ad to earn your YouTube Views BCP reward."
                                                    mainViewModel.emitMessage(msg)
                                                    onResult(Result.failure(IllegalStateException(msg)))
                                                },
                                                onFailedToShow = { msg ->
                                                    claimingSubmissionId = null
                                                    val fullMsg = "$msg You can retry once an ad is available."
                                                    mainViewModel.emitMessage(fullMsg)
                                                    onResult(Result.failure(IllegalStateException(fullMsg)))
                                                }
                                            )
                                        }
                                    }
                                )
                            }

                            composable<AppRoute.Referral> {
                                BackHandler {
                                    runEligibleBackWithInterstitial("referral", false) {
                                        navController.popBackStack()
                                    }
                                }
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
                                LaunchedEffect(Unit) {
                                    mainViewModel.refreshWithdrawalQuota()
                                }
                                WalletWithdrawScreen(
                                    initialShowWithdraw = openWalletInWithdrawMode,
                                    withdrawTrigger = walletWithdrawTrigger,
                                    cmsPage = cmsConfig.pages["wallet"] ?: CmsPageConfig(),
                                    walletState = walletState,
                                    transactionsState = transactionsState,
                                    diamondWallet = diamondWallet,
                                    diamondLedger = diamondLedger,
                                    diamondConfig = diamondConfig,
                                    withdrawalSettings = withdrawalSettings,
                                    withdrawals = withdrawals,
                                    todayWithdrawalDaily = todayWithdrawalDaily,
                                    withdrawalEligibility = withdrawalEligibility,
                                    withdrawalEligibilityLoading = withdrawalEligibilityLoading,
                                    withdrawalEligibilityError = withdrawalEligibilityError,
                                    onRefreshEligibility = { mainViewModel.refreshWithdrawalQuota() },
                                    withdrawalsEnabled = appConfig.withdrawalsEnabled,
                                    isSubmittingWithdrawal = "withdraw" in inFlightActions,
                                    isConverting = "convert_bcp_diamond" in inFlightActions,
                                    onConvertBcpToDiamond = { amountBcp, onResult ->
                                        mainViewModel.convertBcpToDiamond(amountBcp, onResult)
                                    },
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
                                    matchHistory = matchHistory,
                                    miniGamesConfig = miniGamesConfig,
                                    htmlGames = htmlGames,
                                    localLudo = localLudo,
                                    adsGloballyEnabled = appConfig.adsEnabled,
                                    adMobSettings = adMobSettings,
                                    unifiedAdsManager = activeAdsManager,
                                    userRemoveAdsUnlocked = userProfile?.removeAdsUnlocked == true,
                                    soundEnabled = prefs.soundEffectsEnabled,
                                    hapticsEnabled = prefs.hapticsEnabled,
                                    onToggleSound = { mainViewModel.setSoundEffectsEnabled(it) },
                                    onToggleHaptics = { mainViewModel.setHapticsEnabled(it) },
                                    onStartContestMatch = { contest -> mainViewModel.startLocalContestMatch(contest) },
                                    onRollLocalDice = { mainViewModel.rollLocalDice() },
                                    onMoveLocalToken = { idx -> mainViewModel.moveLocalToken(idx) },
                                    onClaimLocalWinnerAdBonus = { net, unitId, claimId ->
                                        mainViewModel.claimLocalWinnerAdBonus(net, unitId, claimId)
                                    },
                                    onExitLocalPractice = { mainViewModel.exitLocalPractice() },
                                    onClaimMiniGameReward = { gameKey, sessionId, claimId, net, cb ->
                                        mainViewModel.claimMiniGameReward(gameKey, sessionId, claimId, cb, adNetwork = net)
                                    },
                                    onMiniGameActiveChanged = { isMiniGameActive = it },
                                    onShowMessage = { msg -> mainViewModel.emitMessage(msg) }
                                )
                            }

                            composable<AppRoute.Quiz> {
                                QuizGameScreen(
                                    rule = quizRule,
                                    quizConfig = quizConfig,
                                    currentUserId = currentUserId,
                                    availableBalanceBcp = wallet.totalBalance,
                                    diamondReward = diamondConfig.rewardFor("quiz"),
                                    creditedDiamondsByKey = creditedDiamondsByKey,
                                    adsGloballyEnabled = appConfig.adsEnabled,
                                    adMobSettings = adMobSettings,
                                    unifiedAdsManager = activeAdsManager,
                                    userRemoveAdsUnlocked = userProfile?.removeAdsUnlocked == true,
                                    onClaimQuestionReward = { questionId, attemptId, isCorrect, selectedOptionIndex, claimId, net, cb ->
                                        mainViewModel.claimQuizQuestionReward(
                                            questionId = questionId,
                                            attemptId = attemptId,
                                            isCorrect = isCorrect,
                                            verifiedAdClaimId = claimId,
                                            onResult = cb,
                                            selectedOptionIndex = selectedOptionIndex,
                                            adNetwork = net
                                        )
                                    },
                                    onExit = { navController.popBackStack() }
                                )
                            }

                            composable<AppRoute.LudoMatch> { entry ->
                                val args = entry.toRoute<AppRoute.LudoMatch>()
                                BackHandler { navController.popBackStack() }
                                val room by remember(args.roomId) {
                                    mainViewModel.observeRoom(args.roomId)
                                }.collectAsState(initial = null)
                                val winClaimErrors by mainViewModel.onlineWinClaimErrors.collectAsState()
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
                                    onCancelRoom = { r ->
                                        mainViewModel.cancelWaitingRoom(r) { navController.popBackStack() }
                                    },
                                    onRollDice = { r -> mainViewModel.rollDiceOnline(r) },
                                    onMoveToken = { r, idx -> mainViewModel.moveTokenOnline(r, idx) },
                                    onClaimWinnerAdBonus = { r, net, claimId ->
                                        mainViewModel.claimOnlineWinnerAdBonus(r, net, claimId)
                                    },
                                    winClaimError = winClaimErrors[args.roomId],
                                    onRetryWinClaim = { r -> mainViewModel.retryClaimOnlineLudoWin(r) },
                                    onShowMessage = { msg -> mainViewModel.emitMessage(msg) },
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable<AppRoute.Notifications> {
                                BackHandler {
                                    runEligibleBackWithInterstitial("notifications", false) {
                                        navController.popBackStack()
                                    }
                                }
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
                                    currentUserId = currentUserId,
                                    leaderboardStates = leaderboardStates,
                                    onLoadLeaderboard = { type, refresh, loadMore ->
                                        mainViewModel.loadLeaderboard(type, refresh, loadMore)
                                    },
                                    onUpdateName = { name -> mainViewModel.updateDisplayName(name) },
                                    onSetTheme = { t -> mainViewModel.setThemePreference(t) },
                                    onSetHaptics = { h -> mainViewModel.setHapticsEnabled(h) },
                                    onSetSoundEffects = { s -> mainViewModel.setSoundEffectsEnabled(s) },
                                    onOpenReferral = {
                                        runEligibleActionInterstitial("open_referral") {
                                            navController.navigate(AppRoute.Referral)
                                        }
                                    },
                                    onOpenSupport = {
                                        runEligibleActionInterstitial("open_support") {
                                            navController.navigate(AppRoute.Support)
                                        }
                                    },
                                    onOpenTerms = {
                                        runEligibleActionInterstitial("open_terms") {
                                            navController.navigate(AppRoute.TermsOfUse)
                                        }
                                    },
                                    onOpenPrivacy = {
                                        runEligibleActionInterstitial("open_privacy") {
                                            navController.navigate(AppRoute.PrivacyPolicy)
                                        }
                                    },
                                    onOpenCustomPage = { pageId ->
                                        runEligibleActionInterstitial("open_custom_cms") {
                                            navController.navigate(AppRoute.CustomCms(pageId))
                                        }
                                    },
                                    onOpenAdminPanel = {
                                        if (isAdmin) navController.navigate(AppRoute.Admin)
                                    },
                                    onDeleteAccount = { reason, onDone ->
                                        mainViewModel.deleteAccount(reason, onDone)
                                    },
                                    onSignOut = onSignOut
                                )
                            }

                            composable<AppRoute.Support> {
                                BackHandler {
                                    runEligibleBackWithInterstitial("support", false) {
                                        navController.popBackStack()
                                    }
                                }
                                SupportScreen(
                                    requests = supportRequests,
                                    cmsConfig = cmsConfig,
                                    inFlightActions = inFlightActions,
                                    onSubmitSupport = { subj, cat, msg, onDone ->
                                        mainViewModel.submitSupportRequest(subj, cat, msg, onDone)
                                    },
                                    onSendTicketReply = { req, reply, onDone ->
                                        mainViewModel.sendSupportReply(req, reply, onDone)
                                    }
                                )
                            }

                            composable<AppRoute.TermsOfUse> {
                                TermsOfUseScreen(
                                    cmsConfig = cmsConfig,
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable<AppRoute.PrivacyPolicy> {
                                PrivacyPolicyScreen(
                                    cmsConfig = cmsConfig,
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable<AppRoute.CustomCms> { entry ->
                                val args = entry.toRoute<AppRoute.CustomCms>()
                                val page = cmsConfig.customPages.firstOrNull { it.id == args.pageId && it.enabled }
                                BackHandler {
                                    runEligibleBackWithInterstitial("custom_cms", false) {
                                        navController.popBackStack()
                                    }
                                }
                                CustomCmsPageScreen(
                                    page = page,
                                    onActionRoute = navigateDeepLink,
                                    onBack = {
                                        runEligibleBackWithInterstitial("custom_cms", false) {
                                            navController.popBackStack()
                                        }
                                    }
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
                                        unifiedAdsManager = activeAdsManager,
                                        unityS2sVerified = unityS2sVerifiedOnServer,
                                        metaSsvVerified = metaSsvVerifiedOnServer,
                                        currentAdminRole = if (mainViewModel.isBootstrapAdminEmail()) "SUPER_ADMIN" else (adminRole?.role?.ifBlank { "MODERATOR" } ?: "MODERATOR"),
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
