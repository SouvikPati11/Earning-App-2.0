package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Vibration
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.UnifiedAdsManager
import com.example.core.findActivity
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.CmsPageConfig
import com.example.data.model.GameContestConfig
import com.example.data.model.LeaderboardEntry
import com.example.data.model.LudoMatchRecord
import com.example.data.model.LudoMode
import com.example.data.model.LudoRoom
import com.example.data.model.LudoSettingsPayload
import com.example.data.model.LudoVisibility
import com.example.domain.GamePointsPolicy
import com.example.ludo.LudoBoardView
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dDialog
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dSecondaryButton
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.Arena3dToggleRow
import com.example.ui.components.ArenaOverlayChipBox
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatBcp
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GamePointsTealBright
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldDeepLight
import com.example.ui.theme.GoldSkirt
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.WalletNavyStart
import com.example.ui.viewmodel.LocalLudoState

private enum class LudoTab(val label: String) {
    CONTESTS("Contests & Play"),
    HISTORY("Match History"),
    LEADERBOARD("Leaderboard")
}

@Composable
fun LudoScreen(
    currentUserId: String,
    cmsPage: CmsPageConfig = CmsPageConfig(),
    ludoSettings: LudoSettingsPayload,
    contests: List<GameContestConfig> = emptyList(),
    ludoEnabled: Boolean = true,
    bcpBalance: Long = 0L,
    publicRooms: List<LudoRoom>,
    myRooms: List<LudoRoom>,
    matchHistory: List<LudoMatchRecord>,
    leaderboard: List<LeaderboardEntry>,
    localLudo: LocalLudoState,
    adsGloballyEnabled: Boolean = true,
    adMobSettings: AdMobSettingsPayload = AdMobSettingsPayload(),
    unifiedAdsManager: UnifiedAdsManager? = null,
    soundEnabled: Boolean,
    hapticsEnabled: Boolean,
    onToggleSound: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onStartContestMatch: (GameContestConfig) -> Unit = {},
    onCreateRoom: (LudoMode, LudoVisibility, Boolean, Long, GameContestConfig?, (String) -> Unit) -> Unit,
    onJoinByCode: (String, (String) -> Unit) -> Unit,
    onJoinPublicRoom: (LudoRoom, (String) -> Unit) -> Unit,
    onOpenOnlineRoom: (String) -> Unit,
    onStartLocalPractice: (LudoMode) -> Unit,
    onStartLocalMultiplayer: (LudoMode) -> Unit,
    onRollLocalDice: () -> Unit,
    onMoveLocalToken: (Int) -> Unit,
    onClaimLocalWinnerAdBonus: (AdNetworkType, String, String) -> Unit = { _, _, _ -> },
    onExitLocalPractice: () -> Unit,
    onShowMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(LudoTab.CONTESTS) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var selectedContestRules by remember { mutableStateOf<GameContestConfig?>(null) }
    var joinCode by remember { mutableStateOf("") }

    if (localLudo.active) {
        BackHandler { onExitLocalPractice() }
        val winnerName = localLudo.winnerId?.let { localLudo.playerNames[it] ?: it }
        val activeId = localLudo.playerIds.getOrNull(localLudo.currentTurnIndex)
        val isMyTurn = (localLudo.isPassAndPlay && activeId != null) || activeId == "YOU"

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
                            text = localLudo.contestTitle.ifBlank {
                                if (localLudo.isPassAndPlay) "Pass & Play Ludo" else "Play vs Bot"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        StatusPill(
                            text = when {
                                localLudo.isPassAndPlay -> "PASS & PLAY (${localLudo.mode.label})"
                                localLudo.entryFeeBcp > 0L -> "CONTEST (${localLudo.entryFeeBcp} BCP -> ${localLudo.rewardBcp} BCP)"
                                else -> "VS BOT (${localLudo.mode.label})"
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
                            onClick = onExitLocalPractice,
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
                    .shadow(10.dp, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(24.dp))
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
                                text = if (ludoSettings.contestModeEnabled) "CONTESTS • BOT • PASS & PLAY" else "FREE PLAY & ONLINE",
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
                            text = cmsPage.heading.ifBlank { "Ludo Game Contests" },
                            style = MaterialTheme.typography.headlineLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = cmsPage.description.ifBlank { "Compete using your unified BCP Points or practice free." },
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
                        text = "Online contests are temporarily paused by Admin. Local Pass & Play and Bot practice remain active.",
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
                if (contests.isNotEmpty()) {
                    item {
                        SectionHeader(
                            title = "Ludo Contests",
                            subtitle = "Entry fees & prizes settle directly in BCP Points"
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Tactile3dButton(
                                    text = "Play vs Bot",
                                    icon = Icons.Filled.SmartToy,
                                    onClick = { onStartContestMatch(contest) },
                                    enabled = ludoEnabled,
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    skirtColor = BrandBlueSkirt,
                                    height = 44.dp,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("contest_bot_${contest.id}")
                                )
                                Arena3dSecondaryButton(
                                    text = "Online Room",
                                    icon = Icons.Filled.Group,
                                    onClick = {
                                        onCreateRoom(
                                            contestMode,
                                            LudoVisibility.PUBLIC,
                                            contest.entryFeeBcp == 0L,
                                            contest.entryFeeBcp,
                                            contest,
                                            onOpenOnlineRoom
                                        )
                                    },
                                    enabled = ludoEnabled,
                                    accentColor = GamePointsTeal,
                                    height = 44.dp,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("contest_online_${contest.id}")
                                )
                            }
                        }
                    }
                }

                // Online Multiplayer Rooms
                item {
                    Arena3dCard(
                        accentColor = MaterialTheme.colorScheme.primary,
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Text("Online Multiplayer Rooms", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Arena3dTextField(
                                value = joinCode,
                                onValueChange = { joinCode = it.uppercase().take(8) },
                                label = "Room Code",
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ludo_join_code_input")
                            )
                            Arena3dCompactButton(
                                text = "Join",
                                onClick = { onJoinByCode(joinCode, onOpenOnlineRoom) },
                                enabled = ludoEnabled && joinCode.length >= 4,
                                modifier = Modifier.testTag("ludo_join_code_button")
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Tactile3dButton(
                            text = "Create Online Room",
                            icon = Icons.Filled.Add,
                            onClick = { showCreateDialog = true },
                            enabled = ludoEnabled,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            skirtColor = BrandBlueSkirt,
                            height = 48.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ludo_create_room_button")
                        )
                    }
                }

                // Local Pass & Play
                item {
                    Arena3dCard(
                        accentColor = IndigoAccent,
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Arena3dIconBadge(
                                icon = Icons.Filled.Groups,
                                accent = IndigoAccent,
                                contentDescription = "Pass and Play"
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Local Pass & Play (Friends)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "Play together on one phone — 2, 3, or 4 human players.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (ludoSettings.twoPlayerEnabled) {
                                Arena3dSecondaryButton(
                                    text = "2P Friends",
                                    onClick = { onStartLocalMultiplayer(LudoMode.TWO_PLAYER) },
                                    accentColor = IndigoAccent,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ludo_pass_play_2p")
                                )
                            }
                            if (ludoSettings.threePlayerEnabled) {
                                Arena3dSecondaryButton(
                                    text = "3P Friends",
                                    onClick = { onStartLocalMultiplayer(LudoMode.THREE_PLAYER) },
                                    accentColor = IndigoAccent,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ludo_pass_play_3p")
                                )
                            }
                            if (ludoSettings.fourPlayerEnabled) {
                                Arena3dSecondaryButton(
                                    text = "4P Friends",
                                    onClick = { onStartLocalMultiplayer(LudoMode.FOUR_PLAYER) },
                                    accentColor = IndigoAccent,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ludo_pass_play_4p")
                                )
                            }
                        }
                    }
                }

                // Play vs Bot Free Practice
                item {
                    Arena3dCard(
                        accentColor = GoldAccent,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Arena3dIconBadge(
                                icon = Icons.Filled.SmartToy,
                                accent = GoldAccent,
                                contentDescription = "Bot Practice"
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Play vs Bot (Free Practice)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "Practice offline anytime against automated bots.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (ludoSettings.twoPlayerEnabled) {
                                Arena3dSecondaryButton(
                                    text = "2P Bot",
                                    onClick = { onStartLocalPractice(LudoMode.TWO_PLAYER) },
                                    accentColor = GoldAccent,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ludo_local_2p")
                                )
                            }
                            if (ludoSettings.threePlayerEnabled) {
                                Arena3dSecondaryButton(
                                    text = "3P Bot",
                                    onClick = { onStartLocalPractice(LudoMode.THREE_PLAYER) },
                                    accentColor = GoldAccent,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ludo_local_3p")
                                )
                            }
                            if (ludoSettings.fourPlayerEnabled) {
                                Arena3dSecondaryButton(
                                    text = "4P Bot",
                                    onClick = { onStartLocalPractice(LudoMode.FOUR_PLAYER) },
                                    accentColor = GoldAccent,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ludo_local_4p")
                                )
                            }
                        }
                    }
                }

                if (myRooms.isNotEmpty()) {
                    item { SectionHeader(title = "My Rooms", subtitle = "Reconnect to active or waiting rooms") }
                    items(myRooms.take(5), key = { it.id }) { room ->
                        RoomCard(
                            room = room,
                            isMember = currentUserId in room.playerUids,
                            onAction = { onOpenOnlineRoom(room.id) }
                        )
                    }
                }

                item { SectionHeader(title = "Public Matchmaking Rooms", subtitle = "Join active student contest & free-play rooms") }
                if (publicRooms.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No Public Rooms Waiting",
                            message = "Join any contest above, create a public room, or start Pass & Play / Bot practice right away."
                        )
                    }
                } else {
                    items(publicRooms, key = { it.id }) { room ->
                        RoomCard(
                            room = room,
                            isMember = currentUserId in room.playerUids,
                            onAction = {
                                if (currentUserId in room.playerUids) onOpenOnlineRoom(room.id)
                                else onJoinPublicRoom(room, onOpenOnlineRoom)
                            }
                        )
                    }
                }
            }

            LudoTab.HISTORY -> {
                if (matchHistory.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No Completed Matches",
                            message = "Finish an online or contest match to record your wins and BCP Points here."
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

            LudoTab.LEADERBOARD -> {
                if (leaderboard.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "Leaderboard Empty",
                            message = "Win Ludo matches to climb the seasonal rankings!"
                        )
                    }
                } else {
                    items(leaderboard, key = { it.userId }) { entry ->
                        val rank = leaderboard.indexOf(entry) + 1
                        Arena3dCard(
                            accentColor = if (rank <= 3) GoldAccent else MaterialTheme.colorScheme.primary,
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (rank <= 3) GoldAccent.copy(alpha = 0.22f)
                                            else MaterialTheme.colorScheme.secondaryContainer
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("#$rank", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text("${entry.ludoWins} Wins • ${entry.ludoMatchesPlayed} Matches", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("${entry.ludoScore}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                }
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

    if (showCreateDialog) {
        val allowedModes = remember(ludoSettings) {
            listOfNotNull(
                if (ludoSettings.twoPlayerEnabled) LudoMode.TWO_PLAYER else null,
                if (ludoSettings.threePlayerEnabled) LudoMode.THREE_PLAYER else null,
                if (ludoSettings.fourPlayerEnabled) LudoMode.FOUR_PLAYER else null
            ).ifEmpty { listOf(LudoMode.TWO_PLAYER) }
        }
        var mode by remember(allowedModes) { mutableStateOf(allowedModes.first()) }
        var visibility by remember { mutableStateOf(LudoVisibility.PUBLIC) }
        val contestAllowed = ludoSettings.contestModeEnabled && ludoSettings.entryFeesEnabled
        var freePlay by remember(contestAllowed) { mutableStateOf(!contestAllowed) }
        val feeBcp = if (freePlay) 0L else ludoSettings.defaultEntryFeeBcp
        val prizeBcp = GamePointsPolicy.computeContestPrize(mode, feeBcp, ludoSettings)

        Arena3dDialog(
            title = "Create Ludo Room",
            subtitle = "Choose format, visibility & contest rules",
            icon = Icons.Filled.Casino,
            accentColor = GamePointsTeal,
            onDismissRequest = { showCreateDialog = false },
            dismissContent = {
                Arena3dSecondaryButton(
                    text = "Cancel",
                    onClick = { showCreateDialog = false }
                )
            },
            confirmContent = {
                Tactile3dButton(
                    text = "Create & Enter",
                    onClick = {
                        showCreateDialog = false
                        onCreateRoom(mode, visibility, freePlay, ludoSettings.defaultEntryFeeBcp, null, onOpenOnlineRoom)
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    skirtColor = BrandBlueSkirt,
                    height = 44.dp,
                    modifier = Modifier
                        .widthIn(min = 148.dp)
                        .testTag("confirm_create_room_button")
                )
            }
        ) {
            Text("Players", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                allowedModes.forEach { m ->
                    Arena3dPillTab(
                        selected = mode == m,
                        label = "${m.playerCount}P",
                        onClick = { mode = m }
                    )
                }
            }
            Text("Visibility", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dPillTab(
                    selected = visibility == LudoVisibility.PUBLIC,
                    label = "Public",
                    onClick = { visibility = LudoVisibility.PUBLIC }
                )
                Arena3dPillTab(
                    selected = visibility == LudoVisibility.PRIVATE,
                    label = "Private",
                    onClick = { visibility = LudoVisibility.PRIVATE }
                )
            }
            if (contestAllowed) {
                Arena3dToggleRow(
                    title = if (freePlay) "Free-Play Mode (0 BCP)" else "Contest Mode (Entry: ${ludoSettings.defaultEntryFeeBcp} BCP)",
                    subtitle = if (freePlay) "Zero entry fee practice"
                    else "Winner Prize: $prizeBcp BCP (Available: $bcpBalance BCP)",
                    icon = Icons.Filled.EmojiEvents,
                    accentColor = GamePointsTeal,
                    checked = !freePlay,
                    onCheckedChange = { useContest -> freePlay = !useContest }
                )
            } else {
                Text(
                    text = "Free-Play mode active (0 BCP entry).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RoomCard(
    room: LudoRoom,
    isMember: Boolean,
    onAction: () -> Unit
) {
    val mode = LudoMode.entries.firstOrNull { it.name == room.mode } ?: LudoMode.TWO_PLAYER
    Arena3dCard(
        accentColor = if (room.freePlay) MaterialTheme.colorScheme.primary else GamePointsTeal,
        contentPadding = PaddingValues(14.dp),
        onClick = onAction
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Arena3dIconBadge(
                    icon = Icons.Filled.Group,
                    accent = if (room.freePlay) MaterialTheme.colorScheme.primary else GamePointsTeal,
                    contentDescription = null
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = if (room.contestTitle.isNotBlank()) "${room.contestTitle} (${room.roomCode})" else "Room ${room.roomCode} (${mode.label})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (room.freePlay || room.entryFeeBcp <= 0L) {
                            "${room.playerUids.size}/${mode.playerCount} Players • Free-Play (0 BCP)"
                        } else {
                            "${room.playerUids.size}/${mode.playerCount} Players • Entry ${room.entryFeeBcp} BCP -> Win ${room.rewardBcp} BCP"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (room.freePlay) MaterialTheme.colorScheme.onSurfaceVariant else GamePointsTeal
                    )
                }
            }
            Arena3dCompactButton(
                text = if (isMember) "Open" else "Join",
                onClick = onAction,
                containerColor = if (room.freePlay) MaterialTheme.colorScheme.primary else GamePointsTeal
            )
        }
    }
}
