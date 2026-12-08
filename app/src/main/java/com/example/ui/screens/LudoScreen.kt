package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.LeaderboardEntry
import com.example.data.model.LudoMatchRecord
import com.example.data.model.LudoMode
import com.example.data.model.LudoRoom
import com.example.data.model.LudoRoomStatus
import com.example.data.model.LudoSettingsPayload
import com.example.data.model.LudoVisibility
import com.example.ludo.LudoBoardView
import com.example.ludo.LudoEngine
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatTimestamp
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
    publicRooms: List<LudoRoom>,
    myRooms: List<LudoRoom>,
    matchHistory: List<LudoMatchRecord>,
    leaderboard: List<LeaderboardEntry>,
    localLudo: LocalLudoState,
    soundEnabled: Boolean,
    hapticsEnabled: Boolean,
    onToggleSound: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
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
                        OutlinedButton(onClick = onExitLocalPractice, modifier = Modifier.testTag("ludo_exit_local_button")) {
                            Text("Exit")
                        }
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
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(22.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_ludo_arena_banner),
                    contentDescription = "Ludo Arena Banner",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(WalletNavyStart.copy(alpha = 0.28f), WalletNavyStart.copy(alpha = 0.85f))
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
                        text = if (ludoSettings.entryFeesEnabled) "FREE & ENTRY MODES" else "FREE-PLAY & ONLINE ARENA",
                        containerColor = Color(0xFF10B981).copy(alpha = 0.25f),
                        contentColor = Color(0xFFA7F3D0)
                    )
                    Text("Ludo Arena", style = MaterialTheme.typography.headlineLarge, color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }

        if (!ludoEnabled) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Online Ludo rooms are temporarily paused by Admin. Offline Pass & Play / AI practice remain available.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(LudoTab.entries) { tab ->
                    FilterChip(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        label = { Text(tab.label) },
                        modifier = Modifier.testTag("ludo_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        when (selectedTab) {
            LudoTab.PLAY -> {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(20.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Online Multiplayer Rooms", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = joinCode,
                                    onValueChange = { joinCode = it.uppercase().take(8) },
                                    label = { Text("Room Code") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("ludo_join_code_input")
                                )
                                Button(
                                    onClick = { onJoinByCode(joinCode, onOpenOnlineRoom) },
                                    enabled = ludoEnabled && joinCode.length >= 4,
                                    modifier = Modifier.height(56.dp).testTag("ludo_join_code_button")
                                ) {
                                    Text("Join")
                                }
                            }
                            Button(
                                onClick = { showCreateDialog = true },
                                enabled = ludoEnabled,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("ludo_create_room_button")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Create Online Room", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Local Pass & Play (Friends on Same Device)
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(20.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text("Local Pass & Play (Friends)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text("Play together on one phone — 2, 3, or 4 human players.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (ludoSettings.twoPlayerEnabled) {
                                    OutlinedButton(
                                        onClick = { onStartLocalMultiplayer(LudoMode.TWO_PLAYER) },
                                        modifier = Modifier.weight(1f).testTag("ludo_pass_play_2p")
                                    ) { Text("2P Friends") }
                                }
                                if (ludoSettings.threePlayerEnabled) {
                                    OutlinedButton(
                                        onClick = { onStartLocalMultiplayer(LudoMode.THREE_PLAYER) },
                                        modifier = Modifier.weight(1f).testTag("ludo_pass_play_3p")
                                    ) { Text("3P Friends") }
                                }
                                if (ludoSettings.fourPlayerEnabled) {
                                    OutlinedButton(
                                        onClick = { onStartLocalMultiplayer(LudoMode.FOUR_PLAYER) },
                                        modifier = Modifier.weight(1f).testTag("ludo_pass_play_4p")
                                    ) { Text("4P Friends") }
                                }
                            }
                        }
                    }
                }

                // Local Bot Practice (Play vs AI)
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.SmartToy, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text("Play vs AI (Free-Play Bots)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text("Practice offline anytime against smart arena bots.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (ludoSettings.twoPlayerEnabled) {
                                    OutlinedButton(
                                        onClick = { onStartLocalPractice(LudoMode.TWO_PLAYER) },
                                        modifier = Modifier.weight(1f).testTag("ludo_local_2p")
                                    ) { Text("2P Bot") }
                                }
                                if (ludoSettings.threePlayerEnabled) {
                                    OutlinedButton(
                                        onClick = { onStartLocalPractice(LudoMode.THREE_PLAYER) },
                                        modifier = Modifier.weight(1f).testTag("ludo_local_3p")
                                    ) { Text("3P Bot") }
                                }
                                if (ludoSettings.fourPlayerEnabled) {
                                    OutlinedButton(
                                        onClick = { onStartLocalPractice(LudoMode.FOUR_PLAYER) },
                                        modifier = Modifier.weight(1f).testTag("ludo_local_4p")
                                    ) { Text("4P Bot") }
                                }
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

                item { SectionHeader(title = "Public Matchmaking Rooms", subtitle = "Real-time synchronized Firestore rooms") }
                if (publicRooms.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No Public Rooms Waiting",
                            message = "Create a public room above so friends or online players can join, or start Pass & Play / Play vs AI immediately."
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
                            message = "Finish an online multiplayer Ludo match to record your wins and rewards here."
                        )
                    }
                } else {
                    items(matchHistory, key = { it.id }) { m ->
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
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Winner: ${m.winnerName}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    Text("${m.mode} • ${formatTimestamp(m.createdAt)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                StatusPill(
                                    text = if (m.winnerUserId == currentUserId) "WON +${m.rewardBcp} BCP" else "PLAYED",
                                    containerColor = if (m.winnerUserId == currentUserId) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (m.winnerUserId == currentUserId) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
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
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.secondaryContainer),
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
                                    Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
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
        var mode by remember { mutableStateOf(LudoMode.TWO_PLAYER) }
        var visibility by remember { mutableStateOf(LudoVisibility.PUBLIC) }
        var freePlay by remember { mutableStateOf(true) }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Ludo Room") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Players", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LudoMode.entries.forEach { m ->
                            FilterChip(
                                selected = mode == m,
                                onClick = { mode = m },
                                label = { Text(m.label) }
                            )
                        }
                    }
                    Text("Visibility", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = visibility == LudoVisibility.PUBLIC,
                            onClick = { visibility = LudoVisibility.PUBLIC },
                            label = { Text("Public") }
                        )
                        FilterChip(
                            selected = visibility == LudoVisibility.PRIVATE,
                            onClick = { visibility = LudoVisibility.PRIVATE },
                            label = { Text("Private") }
                        )
                    }
                    if (ludoSettings.entryFeesEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Free-Play Mode (${ludoSettings.defaultEntryFeeBcp} BCP entry if off)")
                            Switch(checked = freePlay, onCheckedChange = { freePlay = it })
                        }
                    } else {
                        Text(
                            text = "Free-Play mode enabled by Admin (0 BCP entry).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateDialog = false
                        onCreateRoom(mode, visibility, freePlay, ludoSettings.defaultEntryFeeBcp, onOpenOnlineRoom)
                    },
                    modifier = Modifier.testTag("confirm_create_room_button")
                ) { Text("Create & Enter") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun RoomCard(
    room: LudoRoom,
    isMember: Boolean,
    onAction: () -> Unit
) {
    val mode = LudoMode.entries.firstOrNull { it.name == room.mode } ?: LudoMode.TWO_PLAYER
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
            .clickable(onClick = onAction)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Group, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Room ${room.roomCode} (${mode.label})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "${room.playerUids.size}/${mode.playerCount} Players • ${if (room.freePlay) "Free-Play" else "${room.entryFeeBcp} BCP Entry"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Button(onClick = onAction, shape = RoundedCornerShape(12.dp)) {
                Text(if (isMember) "Open" else "Join")
            }
        }
    }
}

@Composable
fun OnlineLudoMatchScreen(
    currentUserId: String,
    room: LudoRoom?,
    soundEnabled: Boolean,
    hapticsEnabled: Boolean,
    onToggleSound: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onStartRoom: (LudoRoom) -> Unit,
    onRollDice: (LudoRoom) -> Unit,
    onMoveToken: (LudoRoom, Int) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current

    if (room == null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Loading room...", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onBack) { Text("Back to Lobby") }
        }
        return
    }

    val mode = LudoMode.entries.firstOrNull { it.name == room.mode } ?: LudoMode.TWO_PLAYER
    val tokens = LudoEngine.decodeTokens(room.tokensJson, room.playerUids)
    val activeUid = room.playerUids.getOrNull(room.currentTurnIndex.toInt())
    val isMyTurn = activeUid == currentUserId
    val winnerName = room.winnerUserId.takeIf { it.isNotBlank() }?.let { room.playerNames[it] ?: it }

    val shareInviteCode: () -> Unit = {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                "Join my ${mode.label} Ludo Arena match in BCP Arena! Room Code: ${room.roomCode}"
            )
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Ludo Room Code"))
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
                    Text("Room ${room.roomCode}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Invite friends with code ${room.roomCode}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = shareInviteCode, modifier = Modifier.testTag("ludo_share_code_button")) {
                        Icon(Icons.Filled.Share, contentDescription = "Share room code")
                    }
                    IconButton(onClick = { onToggleSound(!soundEnabled) }) {
                        Icon(
                            imageVector = if (soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = "Toggle sound"
                        )
                    }
                    IconButton(onClick = { onToggleHaptics(!hapticsEnabled) }) {
                        Icon(
                            imageVector = Icons.Filled.Vibration,
                            contentDescription = "Toggle vibration",
                            tint = if (hapticsEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(onClick = onBack) { Text("Lobby") }
                }
            }
        }

        if (room.status == LudoRoomStatus.WAITING.name) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Waiting for Players (${room.playerUids.size}/${mode.playerCount})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Players joined: ${room.playerUids.joinToString { room.playerNames[it] ?: it }}")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = shareInviteCode, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Invite Friend")
                            }
                            if (room.hostUserId == currentUserId && room.playerUids.size >= 2) {
                                Button(onClick = { onStartRoom(room) }, modifier = Modifier.weight(1f)) {
                                    Text("Start Match")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            item {
                val activeName = room.playerNames[activeUid] ?: "Player"
                val statusText = when {
                    winnerName != null -> "Match Complete"
                    isMyTurn && room.awaitingMove -> "Your turn! Pick a highlighted token (Rolled ${room.lastDiceValue})"
                    isMyTurn -> "Your turn! Tap Roll Dice."
                    else -> "Waiting for $activeName..."
                }
                LudoBoardView(
                    mode = mode,
                    playerIds = room.playerUids,
                    playerNames = room.playerNames,
                    tokens = tokens,
                    currentTurnIndex = room.currentTurnIndex.toInt(),
                    lastDiceValue = room.lastDiceValue.toInt(),
                    awaitingMove = room.awaitingMove,
                    isMyTurn = isMyTurn,
                    winnerName = winnerName,
                    statusMessage = statusText,
                    soundEnabled = soundEnabled,
                    hapticsEnabled = hapticsEnabled,
                    onRollDice = { onRollDice(room) },
                    onSelectToken = { idx -> onMoveToken(room, idx) }
                )
            }
        }
    }
}
