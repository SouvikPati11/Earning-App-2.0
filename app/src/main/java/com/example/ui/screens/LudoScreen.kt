package com.example.ui.screens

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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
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
import com.example.ui.theme.GamePointsSkirt
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GamePointsTealBright
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.WalletNavyStart
import com.example.ui.viewmodel.LocalLudoState

private enum class LudoTab(val label: String) {
    PLAY("Play & Rooms"),
    HISTORY("Match History"),
    LEADERBOARD("Leaderboard")
}

@Composable
fun LudoScreen(
    currentUserId: String,
    ludoSettings: LudoSettingsPayload,
    ludoEnabled: Boolean = true,
    gamePointsBalance: Long = 0L,
    publicRooms: List<LudoRoom>,
    myRooms: List<LudoRoom>,
    matchHistory: List<LudoMatchRecord>,
    leaderboard: List<LeaderboardEntry>,
    localLudo: LocalLudoState,
    soundEnabled: Boolean,
    hapticsEnabled: Boolean,
    onToggleSound: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onClaimStarterGp: () -> Unit = {},
    onCreateRoom: (LudoMode, LudoVisibility, Boolean, Long, (String) -> Unit) -> Unit,
    onJoinByCode: (String, (String) -> Unit) -> Unit,
    onJoinPublicRoom: (LudoRoom, (String) -> Unit) -> Unit,
    onOpenOnlineRoom: (String) -> Unit,
    onStartLocalPractice: (LudoMode) -> Unit,
    onStartLocalMultiplayer: (LudoMode) -> Unit,
    onRollLocalDice: () -> Unit,
    onMoveLocalToken: (Int) -> Unit,
    onExitLocalPractice: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(LudoTab.PLAY) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var joinCode by remember { mutableStateOf("") }

    if (localLudo.active) {
        val winnerName = localLudo.winnerId?.let { localLudo.playerNames[it] ?: it }
        val activeId = localLudo.playerIds.getOrNull(localLudo.currentTurnIndex)
        val isMyTurn = (localLudo.isPassAndPlay && activeId != null) || activeId == "YOU"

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
                            text = if (localLudo.isPassAndPlay) "Pass & Play Ludo" else "Play vs AI Bots",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        StatusPill(
                            text = if (localLudo.isPassAndPlay) {
                                "LOCAL FRIENDS PASS & PLAY (${localLudo.mode.label})"
                            } else {
                                "OFFLINE FREE-PLAY VS BOTS"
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
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 3D Ludo Contest Hero Banner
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
                    contentDescription = "Ludo 3D Contest Arena",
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
                    ArenaOverlayChipBox {
                        Text(
                            text = if (ludoSettings.contestModeEnabled && ludoSettings.entryFeesEnabled) {
                                "3D CONTEST ARENA • GAME POINTS"
                            } else {
                                "3D FREE-PLAY & ONLINE ARENA"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = GamePointsTealBright,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column {
                        Text(
                            text = "Ludo 3D Arena",
                            style = MaterialTheme.typography.headlineLarge,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Compete with classmates using non-cashable Game Points or practice offline.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        // Isolated Game Points Contest Pool Card
        item {
            Arena3dCard(
                accentColor = GamePointsTeal,
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Arena3dIconBadge(
                            icon = Icons.Filled.Casino,
                            accent = GamePointsTeal,
                            contentDescription = "Game Points Wallet",
                            size = 46.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Contest Game Points",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${formatBcp(gamePointsBalance)} GP",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = GamePointsTeal,
                                modifier = Modifier.testTag("ludo_game_points_balance")
                            )
                        }
                    }
                    StatusPill(
                        text = "NON-CASHABLE",
                        containerColor = GamePointsTeal.copy(alpha = 0.14f),
                        contentColor = GamePointsTeal
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(id = R.string.game_points_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Tactile3dButton(
                    text = "Claim +${ludoSettings.dailyStarterGamePoints} Daily Starter GP",
                    icon = Icons.Filled.Bolt,
                    onClick = onClaimStarterGp,
                    containerColor = GamePointsTeal,
                    contentColor = Color.White,
                    skirtColor = GamePointsSkirt,
                    height = 46.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ludo_claim_starter_gp_button")
                )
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
                        text = "Online Ludo rooms are temporarily paused by Admin. Offline Pass & Play and AI Bot practice remain active.",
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
            LudoTab.PLAY -> {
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

                // Play vs AI Bots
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
                                contentDescription = "AI Bot Practice"
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Play vs AI (Free-Play Bots)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    "Practice offline anytime against smart arena bots.",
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

                item { SectionHeader(title = "Public Matchmaking Rooms", subtitle = "Real-time synchronized contest & free-play rooms") }
                if (publicRooms.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No Public Rooms Waiting",
                            message = "Create a public contest or free-play room above, or start Pass & Play / Play vs AI immediately."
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
                            title = "No Completed Online Matches",
                            message = "Finish an online multiplayer Ludo match to record your wins and Game Points here."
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
                                        text = "${m.mode} • ${if (m.freePlay) "Free-Play" else "Entry ${m.entryFeeBcp} GP"} • ${formatTimestamp(m.createdAt)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                StatusPill(
                                    text = if (m.winnerUserId == currentUserId && m.rewardBcp > 0L) "WON +${m.rewardBcp} GP" else if (m.winnerUserId == currentUserId) "WON" else "PLAYED",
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
                            message = "Win multiplayer Ludo matches to climb the seasonal rankings!"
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
        val feeGp = if (freePlay) 0L else ludoSettings.defaultEntryFeeBcp
        val prizeGp = GamePointsPolicy.computeContestPrize(mode, feeGp, ludoSettings)

        Arena3dDialog(
            title = "Create 3D Ludo Room",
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
                        onCreateRoom(mode, visibility, freePlay, ludoSettings.defaultEntryFeeBcp, onOpenOnlineRoom)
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
                    title = if (freePlay) "Free-Play Mode (0 GP)" else "Contest Mode (Entry: ${ludoSettings.defaultEntryFeeBcp} GP)",
                    subtitle = if (freePlay) "Zero GP entry • Non-cashable practice"
                    else "Winner Prize: $prizeGp GP (Available: $gamePointsBalance GP)",
                    icon = Icons.Filled.EmojiEvents,
                    accentColor = GamePointsTeal,
                    checked = !freePlay,
                    onCheckedChange = { useContest -> freePlay = !useContest }
                )
            } else {
                Text(
                    text = "Free-Play mode active (0 GP entry • Non-cashable).",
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
                    Text("Room ${room.roomCode} (${mode.label})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (room.freePlay || room.entryFeeBcp <= 0L) {
                            "${room.playerUids.size}/${mode.playerCount} Players • Free-Play (0 GP)"
                        } else {
                            "${room.playerUids.size}/${mode.playerCount} Players • Entry ${room.entryFeeBcp} GP -> Win ${room.rewardBcp} GP"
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
