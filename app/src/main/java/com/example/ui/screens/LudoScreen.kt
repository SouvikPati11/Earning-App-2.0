package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UnifiedAdsManager
import com.example.core.findActivity
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.CmsPageConfig
import com.example.data.model.GameContestConfig
import com.example.data.model.LudoMatchRecord
import com.example.data.model.LudoMode
import com.example.data.model.LudoSettingsPayload
import com.example.data.model.MiniGameKeys
import com.example.data.model.MiniGamesConfigPayload
import com.example.domain.MiniGamePolicy
import com.example.ludo.LudoBoardView
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dDialog
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dSecondaryButton
import com.example.ui.components.ArenaOverlayChipBox
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatBcp
import com.example.ui.components.formatTimestamp
import com.example.ui.games.ArcheryWorldTourScreen
import com.example.ui.games.ElementBlocksScreen
import com.example.ui.games.TicTacToeGameScreen
import com.example.ui.games.TowerCrash3DScreen
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GamePointsTealBright
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldDeepLight
import com.example.ui.theme.GoldSkirt
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.IndigoSkirt
import com.example.ui.theme.WalletNavyStart
import com.example.ui.viewmodel.LocalLudoState

private enum class LudoTab(val label: String) {
    CONTESTS("Games & Contests"),
    HISTORY("Match History")
}

@Composable
fun LudoScreen(
    currentUserId: String,
    cmsPage: CmsPageConfig = CmsPageConfig(),
    ludoSettings: LudoSettingsPayload,
    contests: List<GameContestConfig> = emptyList(),
    ludoEnabled: Boolean = true,
    bcpBalance: Long = 0L,
    matchHistory: List<LudoMatchRecord>,
    miniGamesConfig: MiniGamesConfigPayload = MiniGamesConfigPayload(),
    localLudo: LocalLudoState,
    adsGloballyEnabled: Boolean = true,
    adMobSettings: AdMobSettingsPayload = AdMobSettingsPayload(),
    unifiedAdsManager: UnifiedAdsManager? = null,
    soundEnabled: Boolean,
    hapticsEnabled: Boolean,
    onToggleSound: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onStartContestMatch: (GameContestConfig) -> Unit = {},
    onRollLocalDice: () -> Unit,
    onMoveLocalToken: (Int) -> Unit,
    onClaimLocalWinnerAdBonus: (AdNetworkType, String, String) -> Unit = { _, _, _ -> },
    onExitLocalPractice: () -> Unit,
    onClaimMiniGameReward: (gameKey: String, sessionId: String, verifiedAdClaimId: String?, onDone: (Result<Long>) -> Unit) -> Unit = { _, _, _, cb -> cb(Result.success(0L)) },
    onMiniGameActiveChanged: (Boolean) -> Unit = {},
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(LudoTab.CONTESTS) }
    var selectedContestRules by remember { mutableStateOf<GameContestConfig?>(null) }
    var activeMiniGameKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(activeMiniGameKey) {
        onMiniGameActiveChanged(activeMiniGameKey != null)
    }
    DisposableEffect(Unit) {
        onDispose { onMiniGameActiveChanged(false) }
    }

    val openMiniGame: (String) -> Unit = { key ->
        val rule = miniGamesConfig.ruleFor(key)
        if (!ludoEnabled || !rule.enabled) {
            onShowMessage("${rule.title} is currently disabled by Admin.")
        } else {
            context.findActivity()?.let { act ->
                unifiedAdsManager?.showInterstitialIfReady(
                    activity = act,
                    settings = adMobSettings,
                    placementEnabled = adsGloballyEnabled && adMobSettings.adsEnabled && rule.interstitialEnabled
                )
            }
            activeMiniGameKey = key
        }
    }

    if (activeMiniGameKey != null && !localLudo.active) {
        val rule = miniGamesConfig.ruleFor(activeMiniGameKey!!)
        when (activeMiniGameKey) {
            MiniGameKeys.TIC_TAC_TOE -> TicTacToeGameScreen(
                rule = rule,
                currentUserId = currentUserId,
                adsGloballyEnabled = adsGloballyEnabled,
                adMobSettings = adMobSettings,
                unifiedAdsManager = unifiedAdsManager,
                onClaimReward = { sid, claimId, _, done ->
                    onClaimMiniGameReward(MiniGameKeys.TIC_TAC_TOE, sid, claimId, done)
                },
                onExit = { activeMiniGameKey = null }
            )
            MiniGameKeys.ARCHERY_WORLD_TOUR -> ArcheryWorldTourScreen(
                rule = rule,
                currentUserId = currentUserId,
                adsGloballyEnabled = adsGloballyEnabled,
                adMobSettings = adMobSettings,
                unifiedAdsManager = unifiedAdsManager,
                onClaimReward = { sid, claimId, _, done ->
                    onClaimMiniGameReward(MiniGameKeys.ARCHERY_WORLD_TOUR, sid, claimId, done)
                },
                onExit = { activeMiniGameKey = null }
            )
            MiniGameKeys.TOWER_CRASH_3D -> TowerCrash3DScreen(
                rule = rule,
                currentUserId = currentUserId,
                adsGloballyEnabled = adsGloballyEnabled,
                adMobSettings = adMobSettings,
                unifiedAdsManager = unifiedAdsManager,
                onClaimReward = { sid, claimId, _, done ->
                    onClaimMiniGameReward(MiniGameKeys.TOWER_CRASH_3D, sid, claimId, done)
                },
                onExit = { activeMiniGameKey = null }
            )
            MiniGameKeys.ELEMENT_BLOCKS -> ElementBlocksScreen(
                rule = rule,
                currentUserId = currentUserId,
                adsGloballyEnabled = adsGloballyEnabled,
                adMobSettings = adMobSettings,
                unifiedAdsManager = unifiedAdsManager,
                onClaimReward = { sid, claimId, _, done ->
                    onClaimMiniGameReward(MiniGameKeys.ELEMENT_BLOCKS, sid, claimId, done)
                },
                onExit = { activeMiniGameKey = null }
            )
            else -> activeMiniGameKey = null
        }
        return
    }

    if (localLudo.active) {
        val hasActiveMatch = localLudo.winnerId == null
        var showExitConfirmDialog by remember(localLudo.matchSessionId) { mutableStateOf(false) }
        val attemptExit: () -> Unit = {
            if (hasActiveMatch) {
                showExitConfirmDialog = true
            } else {
                onExitLocalPractice()
            }
        }
        BackHandler { attemptExit() }
        val winnerName = localLudo.winnerId?.let { localLudo.playerNames[it] ?: it }
        val activeId = localLudo.playerIds.getOrNull(localLudo.currentTurnIndex)
        val isMyTurn = (localLudo.isPassAndPlay && activeId != null) || activeId == "YOU"
        val isComputerTurn = !localLudo.isPassAndPlay && activeId != null && activeId != "YOU"

        var interstitialShownForSession by remember(localLudo.matchSessionId) { mutableStateOf(false) }
        val allowInterstitial = adsGloballyEnabled &&
            adMobSettings.adsEnabled &&
            adMobSettings.interstitialEnabled &&
            adMobSettings.ludoInterstitialEnabled

        LaunchedEffect(localLudo.winnerId, allowInterstitial) {
            if (localLudo.winnerId != null && allowInterstitial && !interstitialShownForSession) {
                interstitialShownForSession = true
                context.findActivity()?.let { act ->
                    unifiedAdsManager?.showInterstitialIfReady(act, adMobSettings)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = localLudo.contestTitle.ifBlank { "Ludo Contest" },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        StatusPill(
                            text = if (localLudo.entryFeeBcp > 0L) {
                                "Entry ${localLudo.entryFeeBcp} BCP • Win ${localLudo.rewardBcp} BCP"
                            } else {
                                "Free Contest • Win ${localLudo.rewardBcp} BCP"
                            },
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onToggleSound(!soundEnabled) }) {
                            Icon(
                                imageVector = if (soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                                contentDescription = if (soundEnabled) "Mute sound" else "Enable sound"
                            )
                        }
                        IconButton(onClick = { onToggleHaptics(!hapticsEnabled) }) {
                            Icon(
                                imageVector = Icons.Filled.Vibration,
                                contentDescription = "Toggle vibration",
                                tint = if (hapticsEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Arena3dCompactButton(
                            text = "Exit",
                            onClick = attemptExit,
                            filled = false,
                            containerColor = CoralDanger,
                            modifier = Modifier.testTag("ludo_exit_local_button")
                        )
                    }
                }
            }

            item {
                LudoBoardView(
                    mode = localLudo.mode,
                    playerIds = localLudo.playerIds,
                    playerNames = localLudo.playerNames,
                    tokens = localLudo.tokens,
                    currentTurnIndex = localLudo.currentTurnIndex,
                    lastDiceValue = localLudo.lastDiceValue,
                    awaitingMove = localLudo.awaitingMove,
                    isMyTurn = isMyTurn,
                    isComputerTurn = isComputerTurn,
                    winnerName = winnerName,
                    statusMessage = localLudo.statusLog,
                    soundEnabled = soundEnabled,
                    hapticsEnabled = hapticsEnabled,
                    onRollDice = onRollLocalDice,
                    onSelectToken = onMoveLocalToken
                )
            }

            if (localLudo.winnerId != null) {
                item {
                    val userWon = localLudo.winnerId == "YOU"
                    Arena3dCard(
                        cornerRadius = 22.dp,
                        elevation = 6.dp,
                        accentColor = GoldAccent,
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Arena3dIconBadge(icon = Icons.Filled.EmojiEvents, accent = GoldAccent)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (userWon) "Victory!" else "${winnerName ?: "Player"} Won!",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (userWon && localLudo.rewardBcp > 0L) {
                                        "+${localLudo.rewardBcp} BCP Points credited to your wallet."
                                    } else {
                                        "Match complete."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (userWon && !localLudo.isPassAndPlay && localLudo.winnerAdBonusBcp > 0L && adsGloballyEnabled && adMobSettings.adsEnabled) {
                            Spacer(Modifier.height(12.dp))
                            if (localLudo.winnerAdBonusClaimed) {
                                StatusPill(
                                    text = "WINNER AD BONUS CLAIMED (+${localLudo.winnerAdBonusBcp} BCP)",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.testTag("local_winner_bonus_claimed_pill")
                                )
                            } else {
                                Tactile3dButton(
                                    text = "Watch Ad for +${localLudo.winnerAdBonusBcp} Bonus BCP",
                                    icon = Icons.Filled.OndemandVideo,
                                    onClick = {
                                        val act = context.findActivity()
                                        if (act == null || unifiedAdsManager == null) {
                                            onShowMessage("Ad player unavailable right now.")
                                        } else {
                                            unifiedAdsManager.showRewardedAd(
                                                activity = act,
                                                userId = currentUserId,
                                                settings = adMobSettings,
                                                onEarnedReward = { network, unitId, claimId ->
                                                    onClaimLocalWinnerAdBonus(network, unitId, claimId)
                                                },
                                                onDismissedWithoutReward = {
                                                    onShowMessage("Ad closed early — watch the complete video for Winner Bonus.")
                                                },
                                                onFailedToShow = { msg -> onShowMessage(msg) }
                                            )
                                        }
                                    },
                                    containerColor = GoldDeepLight,
                                    skirtColor = GoldSkirt,
                                    height = 46.dp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("local_winner_ad_bonus_button")
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Arena3dSecondaryButton(
                            text = "Back to Game Lobby",
                            onClick = onExitLocalPractice,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
        if (showExitConfirmDialog) {
            Arena3dDialog(
                title = "Leave Active Match?",
                subtitle = if (localLudo.entryFeeBcp > 0L) {
                    "Entry points will NOT be refunded"
                } else {
                    "Current match progress will be lost"
                },
                icon = Icons.Filled.Warning,
                accentColor = CoralDanger,
                onDismissRequest = { showExitConfirmDialog = false },
                confirmContent = {
                    Tactile3dButton(
                        text = "Exit Match",
                        onClick = {
                            showExitConfirmDialog = false
                            onExitLocalPractice()
                        },
                        containerColor = CoralDanger,
                        contentColor = Color.White,
                        skirtColor = CoralDanger,
                        height = 44.dp,
                        modifier = Modifier
                            .widthIn(min = 124.dp)
                            .testTag("ludo_confirm_exit_button")
                    )
                },
                dismissContent = {
                    Arena3dSecondaryButton(
                        text = "Keep Playing",
                        onClick = { showExitConfirmDialog = false },
                        modifier = Modifier.widthIn(min = 124.dp)
                    )
                }
            ) {
                Text(
                    text = if (localLudo.entryFeeBcp > 0L) {
                        "Exiting now forfeits this match. Your ${localLudo.entryFeeBcp} BCP entry points will NOT be refunded."
                    } else {
                        "Exiting now will end your current match and return you to the contest lobby."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Game Hero Banner
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(166.dp)
                    .clip(RoundedCornerShape(24.dp))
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
                                colors = listOf(WalletNavyStart.copy(alpha = 0.25f), WalletNavyStart.copy(alpha = 0.88f))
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
                        ArenaOverlayChipBox {
                            Text(
                                text = if (ludoSettings.contestModeEnabled) "CONTESTS" else "LUDO ARENA",
                                style = MaterialTheme.typography.labelSmall,
                                color = GamePointsTealBright,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        StatusPill(
                            text = "${formatBcp(bcpBalance)} BCP",
                            containerColor = GamePointsTeal,
                            contentColor = Color.White,
                            modifier = Modifier.testTag("game_bcp_balance")
                        )
                    }
                    Column {
                        Text(
                            text = cmsPage.heading.ifBlank { "Ludo Contests" },
                            style = MaterialTheme.typography.headlineLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = cmsPage.description.ifBlank { "Join Ludo contests to win BCP Points." },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        if (!ludoEnabled) {
            item {
                Arena3dCard(
                    accentColor = GoldAccent,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Text(
                        text = "Ludo contests are temporarily paused by Admin.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(LudoTab.entries) { tab ->
                    Arena3dPillTab(
                        selected = selectedTab == tab,
                        label = tab.label,
                        onClick = { selectedTab = tab },
                        modifier = Modifier.testTag("ludo_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        when (selectedTab) {
            LudoTab.CONTESTS -> {
                val orderedMiniKeys = listOf(
                    MiniGameKeys.TIC_TAC_TOE,
                    MiniGameKeys.ARCHERY_WORLD_TOUR,
                    MiniGameKeys.TOWER_CRASH_3D,
                    MiniGameKeys.ELEMENT_BLOCKS
                )
                val enabledMiniGames = orderedMiniKeys.map { miniGamesConfig.ruleFor(it) }.filter { it.enabled }

                item {
                    SectionHeader(
                        title = "Skill Games",
                        subtitle = "Complete a game & watch a Rewarded Ad to claim BCP Points"
                    )
                }

                if (enabledMiniGames.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Skill Games Paused",
                            message = "All skill mini-games are currently disabled by Admin."
                        )
                    }
                } else {
                    items(enabledMiniGames, key = { it.gameKey }) { gameRule ->
                        val (icon, accent, skirt) = when (gameRule.gameKey) {
                            MiniGameKeys.TIC_TAC_TOE -> Triple(Icons.Filled.GridOn, MaterialTheme.colorScheme.primary, BrandBlueSkirt)
                            MiniGameKeys.ARCHERY_WORLD_TOUR -> Triple(Icons.Filled.GpsFixed, EmeraldPrimary, EmeraldSkirt)
                            MiniGameKeys.TOWER_CRASH_3D -> Triple(Icons.Filled.Apartment, IndigoAccent, IndigoSkirt)
                            else -> Triple(Icons.Filled.ViewModule, GoldDeepLight, GoldSkirt)
                        }
                        val resolvedSec = MiniGamePolicy.resolveTimeLimitSeconds(gameRule)
                        val timeLimitText = if (gameRule.gameKey == MiniGameKeys.TIC_TAC_TOE || resolvedSec <= 0L) {
                            "No Limit"
                        } else {
                            "${resolvedSec}s"
                        }

                        Arena3dCard(
                            cornerRadius = 22.dp,
                            elevation = 5.dp,
                            accentColor = accent,
                            contentPadding = PaddingValues(16.dp),
                            modifier = Modifier.testTag("minigame_card_${gameRule.gameKey}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Arena3dIconBadge(
                                        icon = icon,
                                        accent = accent,
                                        contentDescription = gameRule.title,
                                        size = 44.dp,
                                        iconSize = 22.dp
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = gameRule.title,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = gameRule.subtitle.ifBlank { "Watch Rewarded Ad after game to claim BCP" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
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
                                            text = "Time Limit",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = timeLimitText,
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
                                            text = "+${gameRule.rewardBcp} BCP",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = EmeraldPrimary
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Tactile3dButton(
                                text = "Play Now",
                                icon = Icons.Filled.PlayArrow,
                                enabled = ludoEnabled && gameRule.enabled,
                                onClick = { openMiniGame(gameRule.gameKey) },
                                containerColor = accent,
                                skirtColor = skirt,
                                height = 46.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("play_minigame_${gameRule.gameKey}")
                            )
                        }
                    }
                }

                if (contests.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No Active Ludo Contests",
                            message = "New Ludo contests will appear here as soon as they are published by Admin."
                        )
                    }
                } else {
                    item {
                        SectionHeader(
                            title = "Ludo Contests",
                            subtitle = "Entry fees & prizes settle in BCP"
                        )
                    }
                    items(contests, key = { it.id }) { contest ->
                        val contestMode = LudoMode.entries.firstOrNull { it.name == contest.mode } ?: LudoMode.TWO_PLAYER
                        Arena3dCard(
                            cornerRadius = 22.dp,
                            elevation = 5.dp,
                            accentColor = GamePointsTeal,
                            contentPadding = PaddingValues(16.dp),
                            modifier = Modifier.testTag("contest_card_${contest.id}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(contest.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "${contestMode.label} • ${contest.winningChanceLabel}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { selectedContestRules = contest }) {
                                    Icon(Icons.Filled.Info, contentDescription = "Contest Rules", tint = MaterialTheme.colorScheme.primary)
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
                                        Text("Entry Fee", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            text = if (contest.entryFeeBcp <= 0L) "FREE" else "${contest.entryFeeBcp} BCP",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text("Win Prize", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                        Text(
                                            text = "${contest.winningPrizeBcp} BCP",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = EmeraldPrimary
                                        )
                                    }
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text("Ad Bonus", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                                        Text(
                                            text = "+${contest.winnerAdBonusBcp} BCP",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = GoldDeepLight
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Tactile3dButton(
                                text = "Join Contest",
                                icon = Icons.Filled.EmojiEvents,
                                onClick = {
                                    context.findActivity()?.let { act ->
                                        unifiedAdsManager?.showInterstitialIfReady(
                                            activity = act,
                                            settings = adMobSettings,
                                            placementEnabled = adsGloballyEnabled &&
                                                adMobSettings.adsEnabled &&
                                                adMobSettings.interstitialEnabled &&
                                                adMobSettings.ludoInterstitialEnabled
                                        )
                                    }
                                    onStartContestMatch(contest)
                                },
                                enabled = ludoEnabled,
                                containerColor = MaterialTheme.colorScheme.primary,
                                skirtColor = BrandBlueSkirt,
                                height = 44.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("contest_bot_${contest.id}")
                            )
                        }
                    }
                }
            }

            LudoTab.HISTORY -> {
                if (matchHistory.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No Completed Matches",
                            message = "Finish a contest match to record your wins and BCP Points here."
                        )
                    }
                } else {
                    items(matchHistory, key = { it.id }) { m ->
                        Arena3dCard(
                            accentColor = if (m.winnerUserId == currentUserId) GamePointsTeal else MaterialTheme.colorScheme.outline,
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Winner: ${m.winnerName}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "${m.mode} • ${if (m.freePlay) "Free-Play" else "Entry ${m.entryFeeBcp} BCP"} • ${formatTimestamp(m.createdAt)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                StatusPill(
                                    text = if (m.winnerUserId == currentUserId && m.rewardBcp > 0L) "WON +${m.rewardBcp} BCP" else if (m.winnerUserId == currentUserId) "WON" else "PLAYED",
                                    containerColor = if (m.winnerUserId == currentUserId) GamePointsTeal.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (m.winnerUserId == currentUserId) GamePointsTeal else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    selectedContestRules?.let { c ->
        Arena3dDialog(
            title = c.title,
            subtitle = "${c.mode} • ${c.winningChanceLabel}",
            icon = Icons.Filled.EmojiEvents,
            accentColor = GamePointsTeal,
            onDismissRequest = { selectedContestRules = null },
            confirmContent = {
                Tactile3dButton(
                    text = "Got It",
                    onClick = { selectedContestRules = null },
                    containerColor = MaterialTheme.colorScheme.primary,
                    skirtColor = BrandBlueSkirt,
                    height = 44.dp,
                    modifier = Modifier.widthIn(min = 120.dp)
                )
            }
        ) {
            Text(c.rules.ifBlank { "Bring all 4 tokens home first to win the contest prize." }, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Entry: ${c.entryFeeBcp} BCP • Winner Prize: ${c.winningPrizeBcp} BCP • Optional Winner Ad Bonus: +${c.winnerAdBonusBcp} BCP",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
