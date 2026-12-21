package com.example.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.OndemandVideo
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
import com.example.core.UnifiedAdsManager
import com.example.core.findActivity
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.LudoMode
import com.example.data.model.LudoRoom
import com.example.data.model.LudoRoomStatus
import com.example.data.remote.BackendClientProvider
import com.example.domain.AdRewardFlowPolicy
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
import com.example.ui.theme.GoldDeepLight
import com.example.ui.theme.GoldSkirt

@Composable
fun OnlineLudoMatchScreen(
    currentUserId: String,
    room: LudoRoom?,
    soundEnabled: Boolean,
    hapticsEnabled: Boolean,
    adsGloballyEnabled: Boolean = true,
    adMobSettings: AdMobSettingsPayload = AdMobSettingsPayload(),
    unifiedAdsManager: UnifiedAdsManager? = null,
    onToggleSound: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onStartRoom: (LudoRoom) -> Unit,
    onCancelRoom: (LudoRoom) -> Unit = {},
    onRollDice: (LudoRoom) -> Unit,
    onMoveToken: (LudoRoom, Int) -> Unit,
    onClaimWinnerAdBonus: (LudoRoom, AdNetworkType, String) -> Unit = { _, _, _ -> },
    winClaimError: String? = null,
    onRetryWinClaim: (LudoRoom) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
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
                    Text("Syncing Ludo Room...", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    ShimmerPlaceholder(height = 54.dp, cornerRadius = 14.dp)
                    Arena3dSecondaryButton(
                        text = "Back to Game Lobby",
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

    val allowLudoInterstitial = adsGloballyEnabled &&
        adMobSettings.adsEnabled &&
        adMobSettings.interstitialEnabled &&
        adMobSettings.ludoInterstitialEnabled

    var interstitialShown by remember(room.id) { mutableStateOf(false) }

    LaunchedEffect(room.status, allowLudoInterstitial) {
        if (allowLudoInterstitial && room.status == LudoRoomStatus.ACTIVE.name) {
            unifiedAdsManager?.preloadPlacementInterstitial(adMobSettings, "ludo")
        }
    }

    LaunchedEffect(winnerName, allowLudoInterstitial) {
        if (winnerName != null && allowLudoInterstitial && !interstitialShown) {
            interstitialShown = true
            context.findActivity()?.let { activity ->
                unifiedAdsManager?.showInterstitialIfReady(
                    activity = activity,
                    settings = adMobSettings,
                    placementTag = "ludo"
                )
            }
        }
    }

    val shareInviteCode: () -> Unit = {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                "Join my ${mode.label} Ludo match in BCP Reward! Room Code: ${room.roomCode}"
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
                    Text(
                        text = if (room.contestTitle.isNotBlank()) "${room.contestTitle} • ${room.roomCode}" else "Room ${room.roomCode}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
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

        // Contest HUD Bar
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
                            "Contest: Entry ${room.entryFeeBcp} BCP -> Prize ${room.rewardBcp} BCP"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (room.freePlay) MaterialTheme.colorScheme.onSurface else GamePointsTeal
                    )
                    StatusPill(
                        text = if (room.freePlay) "0 BCP" else "CONTEST",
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
                    if (room.hostUserId == currentUserId) {
                        Spacer(Modifier.height(8.dp))
                        Arena3dSecondaryButton(
                            text = if (!room.freePlay && room.entryFeeBcp > 0L) "Cancel & Refund Entry" else "Cancel Room",
                            onClick = { onCancelRoom(room) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ludo_cancel_room_button")
                        )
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
                                    text = if (room.winnerUserId == currentUserId) {
                                        if (winClaimError != null) "Reward Claim Pending" else "Victory Credited!"
                                    } else "$winnerName Won!",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = when {
                                        winClaimError != null -> winClaimError
                                        !room.freePlay && room.rewardBcp > 0L -> "+${room.rewardBcp} BCP Points awarded to winner."
                                        else -> "Free-play match finished. Leaderboard stats updated!"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (winClaimError != null) MaterialTheme.colorScheme.error else GoldSkirt
                                )
                            }
                        }

                        if (room.winnerUserId == currentUserId && winClaimError != null && room.rewardBcp > 0L) {
                            Spacer(Modifier.height(12.dp))
                            Tactile3dButton(
                                text = "Retry Reward Claim",
                                onClick = { onRetryWinClaim(room) },
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                                skirtColor = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                                height = 46.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("online_retry_win_claim_button")
                            )
                        }

                        if (room.winnerUserId == currentUserId && room.winnerAdBonusBcp > 0L && adsGloballyEnabled && adMobSettings.adsEnabled) {
                            Spacer(Modifier.height(12.dp))
                            if (room.winnerAdBonusClaimed) {
                                StatusPill(
                                    text = "WINNER AD BONUS CLAIMED (+${room.winnerAdBonusBcp} BCP)",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.testTag("online_winner_bonus_claimed_pill")
                                )
                            } else {
                                Tactile3dButton(
                                    text = "Watch Ad for +${room.winnerAdBonusBcp} Bonus BCP",
                                    icon = Icons.Filled.OndemandVideo,
                                    onClick = {
                                        val act = context.findActivity()
                                        if (!BackendClientProvider.isConfigured()) {
                                            onShowMessage(AdRewardFlowPolicy.BACKEND_NOT_CONFIGURED_MESSAGE)
                                        } else if (act == null || unifiedAdsManager == null) {
                                            onShowMessage("Ad player unavailable right now.")
                                        } else {
                                            unifiedAdsManager.showRewardedAd(
                                                activity = act,
                                                userId = currentUserId,
                                                settings = adMobSettings,
                                                placementTag = "ludo",
                                                isCashRewardPlacement = room.winnerAdBonusBcp > 0L,
                                                onEarnedReward = { net, _, claimId ->
                                                    onClaimWinnerAdBonus(room, net, claimId)
                                                },
                                                onDismissedWithoutReward = {
                                                    onShowMessage("Ad closed early — watch the full video for Winner Bonus.")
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
                                        .testTag("online_winner_ad_bonus_button")
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Tactile3dButton(
                            text = "Back to Game Lobby",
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
