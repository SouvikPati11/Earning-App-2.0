package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.AdMobManager
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.LudoMode
import com.example.data.model.LudoRoom
import com.example.data.model.LudoRoomStatus
import com.example.domain.RemoveAdsPolicy
import com.example.ludo.LudoBoardView
import com.example.ludo.LudoEngine
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dSecondaryButton
import com.example.ui.components.ShimmerPlaceholder
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldSkirt

private tailrec fun Context.findLudoActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findLudoActivity()
    else -> null
}

@Composable
fun OnlineLudoMatchScreen(
    currentUserId: String,
    room: LudoRoom?,
    soundEnabled: Boolean,
    hapticsEnabled: Boolean,
    adsGloballyEnabled: Boolean = true,
    adMobSettings: AdMobSettingsPayload = AdMobSettingsPayload(),
    removeAdsUnlocked: Boolean = false,
    adMobManager: AdMobManager? = null,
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
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Arena3dCard(
                cornerRadius = 24.dp,
                elevation = 8.dp,
                accentColor = GamePointsTeal,
                contentPadding = PaddingValues(20.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Arena3dIconBadge(
                        icon = Icons.Filled.Casino,
                        accent = GamePointsTeal,
                        size = 54.dp,
                        iconSize = 28.dp
                    )
                    Text("Syncing 3D Ludo Room...", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    ShimmerPlaceholder(height = 54.dp, cornerRadius = 14.dp)
                    Arena3dSecondaryButton(
                        text = "Back to Lobby",
                        onClick = onBack,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        return
    }

    val mode = LudoMode.entries.firstOrNull { it.name == room.mode } ?: LudoMode.TWO_PLAYER
    val tokens = LudoEngine.decodeTokens(room.tokensJson, room.playerUids)
    val activeUid = room.playerUids.getOrNull(room.currentTurnIndex.toInt())
    val isMyTurn = activeUid == currentUserId
    val winnerName = room.winnerUserId.takeIf { it.isNotBlank() }?.let { room.playerNames[it] ?: it }

    val allowLudoInterstitial = RemoveAdsPolicy.shouldShowPassiveAds(
        placementEnabled = adsGloballyEnabled &&
            adMobSettings.adsEnabled &&
            adMobSettings.interstitialEnabled &&
            adMobSettings.ludoInterstitialEnabled,
        userRemoveAdsUnlocked = removeAdsUnlocked
    )

    var interstitialShown by remember(room.id) { mutableStateOf(false) }

    LaunchedEffect(room.status, allowLudoInterstitial) {
        if (allowLudoInterstitial && room.status == LudoRoomStatus.ACTIVE.name) {
            adMobManager?.loadInterstitialAd(adMobSettings.interstitialUnitId)
        }
    }

    LaunchedEffect(winnerName, allowLudoInterstitial) {
        if (winnerName != null && allowLudoInterstitial && !interstitialShown) {
            interstitialShown = true
            context.findLudoActivity()?.let { activity ->
                adMobManager?.showInterstitialIfReady(activity, adMobSettings.interstitialUnitId)
            }
        }
    }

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
                    Arena3dCompactButton(
                        text = "Lobby",
                        onClick = onBack,
                        filled = false
                    )
                }
            }
        }

        // Contest / Game Points Mode HUD Bar
        item {
            Arena3dCard(
                accentColor = if (room.freePlay) MaterialTheme.colorScheme.primary else GamePointsTeal,
                contentPadding = PaddingValues(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (room.freePlay || room.entryFeeBcp <= 0L) {
                            "Free-Play Online Match (${mode.label})"
                        } else {
                            "Contest: Entry ${room.entryFeeBcp} GP -> Prize ${room.rewardBcp} GP"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (room.freePlay) MaterialTheme.colorScheme.onSurface else GamePointsTeal
                    )
                    StatusPill(
                        text = if (room.freePlay) "0 GP" else "CONTEST GP",
                        containerColor = GamePointsTeal.copy(alpha = 0.16f),
                        contentColor = GamePointsTeal
                    )
                }
            }
        }

        if (room.status == LudoRoomStatus.WAITING.name) {
            item {
                Arena3dCard(
                    accentColor = MaterialTheme.colorScheme.primary,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Text("Waiting for Players (${room.playerUids.size}/${mode.playerCount})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Players joined: ${room.playerUids.joinToString { room.playerNames[it] ?: it }}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Arena3dSecondaryButton(
                            text = "Invite Friend",
                            icon = Icons.Filled.Share,
                            onClick = shareInviteCode,
                            modifier = Modifier.weight(1f)
                        )
                        if (room.hostUserId == currentUserId && room.playerUids.size >= 2) {
                            Tactile3dButton(
                                text = "Start Match",
                                icon = Icons.Filled.PlayArrow,
                                onClick = { onStartRoom(room) },
                                containerColor = MaterialTheme.colorScheme.primary,
                                skirtColor = BrandBlueSkirt,
                                height = 46.dp,
                                modifier = Modifier.weight(1f)
                            )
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

            if (winnerName != null) {
                item {
                    Arena3dCard(
                        accentColor = GoldAccent,
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Arena3dIconBadge(
                                icon = Icons.Filled.EmojiEvents,
                                accent = GoldAccent,
                                contentDescription = "Match Result"
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (room.winnerUserId == currentUserId) "Victory Credited!" else "$winnerName Won!",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (!room.freePlay && room.rewardBcp > 0L) {
                                        "+${room.rewardBcp} Game Points awarded to winner (Non-Cashable Contest Pool)."
                                    } else {
                                        "Free-play match finished. Leaderboard stats updated!"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GoldSkirt
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Tactile3dButton(
                            text = "Back to Arena",
                            onClick = onBack,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            skirtColor = BrandBlueSkirt,
                            height = 46.dp,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
