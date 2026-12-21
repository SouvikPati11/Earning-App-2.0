package com.example.ui.games

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.UnifiedAdsManager
import com.example.core.findActivity
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.AdPlacementKeys
import com.example.data.model.MiniGameRule
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Tactile3dButton
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import kotlinx.coroutines.delay
import java.util.UUID

private val WinLines = listOf(
    listOf(0, 1, 2),
    listOf(3, 4, 5),
    listOf(6, 7, 8),
    listOf(0, 3, 6),
    listOf(1, 4, 7),
    listOf(2, 5, 8),
    listOf(0, 4, 8),
    listOf(2, 4, 6)
)

private fun findWinningLine(board: List<String>): Pair<String, List<Int>>? {
    for (line in WinLines) {
        val a = board[line[0]]
        if (a.isNotEmpty() && a == board[line[1]] && a == board[line[2]]) {
            return a to line
        }
    }
    return null
}

private fun pickCpuMove(board: List<String>): Int {
    val empty = board.indices.filter { board[it].isEmpty() }
    if (empty.isEmpty()) return -1
    // 1. Win if possible
    for (idx in empty) {
        val copy = board.toMutableList().apply { this[idx] = "O" }
        if (findWinningLine(copy)?.first == "O") return idx
    }
    // 2. Block player win
    for (idx in empty) {
        val copy = board.toMutableList().apply { this[idx] = "X" }
        if (findWinningLine(copy)?.first == "X") return idx
    }
    // 3. Center or corners
    if (4 in empty) return 4
    val corners = listOf(0, 2, 6, 8).filter { it in empty }
    if (corners.isNotEmpty()) return corners.random()
    return empty.random()
}

@Composable
fun TicTacToeGameScreen(
    rule: MiniGameRule,
    currentUserId: String,
    availableBalanceBcp: Long? = null,
    adsGloballyEnabled: Boolean,
    adMobSettings: AdMobSettingsPayload,
    unifiedAdsManager: UnifiedAdsManager?,
    onClaimReward: (sessionId: String, verifiedAdClaimId: String?, network: AdNetworkType, onDone: (Result<Long>) -> Unit) -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    var sessionId by remember { mutableStateOf(UUID.randomUUID().toString().take(12)) }
    var board by remember(sessionId) { mutableStateOf(List(9) { "" }) }
    var isPlayerTurn by remember(sessionId) { mutableStateOf(true) }
    var winResult by remember(sessionId) { mutableStateOf<Pair<String, List<Int>>?>(null) }
    var isDraw by remember(sessionId) { mutableStateOf(false) }
    var showCompletionPopup by remember(sessionId) { mutableStateOf(false) }
    var isRequestingReplayAd by remember { mutableStateOf(false) }
    var previousBoard by remember(sessionId) { mutableStateOf<List<String>?>(null) }
    var extraMovesLeft by remember(sessionId) { mutableIntStateOf(2) }
    var isLoadingExtraMoveAd by remember(sessionId) { mutableStateOf(false) }
    var perkNotice by remember(sessionId) { mutableStateOf<String?>(null) }
    var playerWins by remember { mutableIntStateOf(0) }
    var draws by remember { mutableIntStateOf(0) }
    var cpuWins by remember { mutableIntStateOf(0) }
    val unityExtraMoveAvailable = GameOnlyPerkPolicy.isUnityPerkAvailable(
        adsGloballyEnabled = adsGloballyEnabled,
        settings = adMobSettings,
        placementKey = AdPlacementKeys.TIC_TAC_TOE
    )

    val resetMatch: () -> Unit = {
        sessionId = UUID.randomUUID().toString().take(12)
    }

    val requestReplayWithAd: () -> Unit = {
        if (!isRequestingReplayAd) {
            val matchFinished = winResult != null || isDraw
            val act = context.findActivity()
            if (matchFinished && adsGloballyEnabled && adMobSettings.adsEnabled && rule.interstitialEnabled && unifiedAdsManager != null && act != null) {
                isRequestingReplayAd = true
                unifiedAdsManager.showPlacementInterstitialForTransition(
                    activity = act,
                    settings = adMobSettings,
                    placementKey = AdPlacementKeys.TIC_TAC_TOE,
                    placementEnabled = rule.interstitialEnabled,
                    onProceed = {
                        isRequestingReplayAd = false
                        resetMatch()
                    }
                )
            } else {
                resetMatch()
            }
        }
    }

    LaunchedEffect(adsGloballyEnabled, adMobSettings, rule.rewardedAdEnabled, rule.interstitialEnabled) {
        if (adsGloballyEnabled && adMobSettings.adsEnabled) {
            if (rule.rewardedAdEnabled) {
                unifiedAdsManager?.loadRewardedAd(adMobSettings, placementTag = AdPlacementKeys.TIC_TAC_TOE)
            }
            if (rule.interstitialEnabled) {
                unifiedAdsManager?.preloadPlacementInterstitial(
                    settings = adMobSettings,
                    placementKey = AdPlacementKeys.TIC_TAC_TOE
                )
            }
        }
    }

    LaunchedEffect(board, isPlayerTurn, winResult, isDraw) {
        if (!isPlayerTurn && winResult == null && !isDraw) {
            delay(360)
            val cpuIdx = pickCpuMove(board)
            if (cpuIdx in 0..8) {
                val updated = board.toMutableList().apply { this[cpuIdx] = "O" }
                board = updated
                val win = findWinningLine(updated)
                if (win != null) {
                    winResult = win
                    cpuWins += 1
                } else if (updated.none { it.isEmpty() }) {
                    isDraw = true
                    draws += 1
                } else {
                    isPlayerTurn = true
                }
            }
        }
    }

    LaunchedEffect(winResult, isDraw, sessionId) {
        if (winResult != null || isDraw) {
            delay(450)
            showCompletionPopup = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        MiniGameTopHeader(
            title = rule.title,
            subtitle = "You (X) vs Arena Bot (O)",
            accentColor = MaterialTheme.colorScheme.primary,
            timeLeftSeconds = null,
            hasTimeLimit = false,
            scoreText = "W $playerWins • D $draws • L $cpuWins",
            onExit = onExit
        )

        Arena3dCard(
            cornerRadius = 24.dp,
            elevation = 6.dp,
            accentColor = MaterialTheme.colorScheme.primary,
            contentPadding = PaddingValues(16.dp),
            modifier = Modifier.widthIn(max = 420.dp)
        ) {
            val statusLine = when {
                winResult?.first == "X" -> "You Won the Match!"
                winResult?.first == "O" -> "Arena Bot Won!"
                isDraw -> "Match Drawn!"
                isPlayerTurn -> "Your Turn — Tap any cell to place X"
                else -> "Arena Bot is thinking..."
            }
            Text(
                text = statusLine,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = when (winResult?.first) {
                    "X" -> EmeraldPrimary
                    "O" -> CoralDanger
                    else -> MaterialTheme.colorScheme.onSurface
                }
            )
            Spacer(Modifier.height(14.dp))

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (r in 0..2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        for (c in 0..2) {
                            val idx = r * 3 + c
                            val mark = board[idx]
                            val isWinningCell = winResult?.second?.contains(idx) == true
                            val scale by animateFloatAsState(
                                targetValue = if (mark.isNotEmpty()) 1f else 0.96f,
                                animationSpec = tween(180),
                                label = "ttt_cell"
                            )
                            val borderColor = when {
                                isWinningCell && winResult?.first == "X" -> EmeraldPrimary
                                isWinningCell -> CoralDanger
                                mark == "X" -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                mark == "O" -> GoldAccent.copy(alpha = 0.55f)
                                else -> MaterialTheme.colorScheme.outlineVariant
                            }
                            val bgBrush = when {
                                isWinningCell && winResult?.first == "X" -> Brush.verticalGradient(
                                    listOf(EmeraldPrimary.copy(alpha = 0.22f), EmeraldPrimary.copy(alpha = 0.1f))
                                )
                                isWinningCell -> Brush.verticalGradient(
                                    listOf(CoralDanger.copy(alpha = 0.22f), CoralDanger.copy(alpha = 0.1f))
                                )
                                else -> Brush.verticalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.surface,
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                    )
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .scale(scale)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(bgBrush)
                                    .border(2.dp, borderColor, RoundedCornerShape(18.dp))
                                    .clickable(enabled = mark.isEmpty() && isPlayerTurn && winResult == null && !isDraw && !isLoadingExtraMoveAd) {
                                        previousBoard = board
                                        perkNotice = null
                                        val updated = board.toMutableList().apply { this[idx] = "X" }
                                        board = updated
                                        val win = findWinningLine(updated)
                                        if (win != null) {
                                            winResult = win
                                            playerWins += 1
                                        } else if (updated.none { it.isEmpty() }) {
                                            isDraw = true
                                            draws += 1
                                        } else {
                                            isPlayerTurn = false
                                        }
                                    }
                                    .testTag("ttt_cell_$idx"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mark,
                                    fontSize = 36.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (mark == "X") MaterialTheme.colorScheme.primary else CoralDanger
                                )
                            }
                        }
                    }
                }
            }

            if (unityExtraMoveAvailable && !showCompletionPopup) {
                Spacer(Modifier.height(10.dp))
                UnityGamePerkButton(
                    label = "Extra Move (Undo Turn)",
                    usesRemaining = extraMovesLeft,
                    isLoading = isLoadingExtraMoveAd,
                    enabled = GameOnlyPerkPolicy.canUseExtraMove(previousBoard != null, extraMovesLeft) &&
                        (isPlayerTurn || winResult?.first == "O" || isDraw),
                    accentColor = EmeraldPrimary,
                    icon = Icons.AutoMirrored.Filled.Undo,
                    testTag = "ttt_unity_extra_move_button",
                    onClick = {
                        val snap = previousBoard ?: return@UnityGamePerkButton
                        perkNotice = null
                        playUnityGameOnlyPerk(
                            activity = context.findActivity(),
                            settings = adMobSettings,
                            unifiedAdsManager = unifiedAdsManager,
                            placementTag = AdPlacementKeys.TIC_TAC_TOE,
                            onLoadingChanged = { isLoadingExtraMoveAd = it },
                            onGranted = {
                                if (winResult?.first == "O") cpuWins = (cpuWins - 1).coerceAtLeast(0)
                                if (isDraw) draws = (draws - 1).coerceAtLeast(0)
                                board = snap
                                previousBoard = null
                                winResult = null
                                isDraw = false
                                isPlayerTurn = true
                                extraMovesLeft = (extraMovesLeft - 1).coerceAtLeast(0)
                                perkNotice = "Last turn undone — take your extra move!"
                            },
                            onMessage = { perkNotice = it }
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                perkNotice?.let { msg ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Tactile3dButton(
                text = if (isRequestingReplayAd) "Loading Ad..." else "New Round",
                onClick = requestReplayWithAd,
                enabled = !isRequestingReplayAd && !isLoadingExtraMoveAd,
                isLoading = isRequestingReplayAd,
                containerColor = MaterialTheme.colorScheme.primary,
                skirtColor = BrandBlueSkirt,
                height = 48.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ttt_new_round_button")
            )
        }
    }

    if (showCompletionPopup) {
        val headline = when {
            winResult?.first == "X" -> "Victory!"
            winResult?.first == "O" -> "Match Complete!"
            else -> "Draw Game!"
        }
        val detail = when {
            winResult?.first == "X" -> "You beat Arena Bot! Claim your reward below."
            winResult?.first == "O" -> "Arena Bot took this round. Watch the Rewarded Ad to still claim your completion points!"
            else -> "Well played draw! Claim your round reward below."
        }
        GameCompletionRewardPopup(
            rule = rule,
            sessionId = sessionId,
            resultHeadline = headline,
            resultDetail = detail,
            currentUserId = currentUserId,
            availableBalanceBcp = availableBalanceBcp,
            adsGloballyEnabled = adsGloballyEnabled,
            adMobSettings = adMobSettings,
            unifiedAdsManager = unifiedAdsManager,
            placementKey = AdPlacementKeys.TIC_TAC_TOE,
            playAgainLoading = isRequestingReplayAd,
            onClaimReward = onClaimReward,
            onPlayAgain = requestReplayWithAd,
            onExitToGames = onExit
        )
    }
}
