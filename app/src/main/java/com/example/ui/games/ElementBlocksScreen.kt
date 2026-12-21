package com.example.ui.games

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.UnifiedAdsManager
import com.example.core.findActivity
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.MiniGameRule
import com.example.domain.MiniGamePolicy
import com.example.ui.components.Arena3dCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent
import kotlinx.coroutines.delay
import java.util.UUID

private const val GRID_SIZE = 8

private data class ElementPiece(
    val name: String,
    val cells: List<Pair<Int, Int>>,
    val color: Color
)

private val ElementShapes = listOf(
    ElementPiece("Spark", listOf(0 to 0), CoralDanger),
    ElementPiece("Duo-H", listOf(0 to 0, 0 to 1), Color(0xFF0EA5E9)),
    ElementPiece("Duo-V", listOf(0 to 0, 1 to 0), EmeraldPrimary),
    ElementPiece("Trio-H", listOf(0 to 0, 0 to 1, 0 to 2), GoldAccent),
    ElementPiece("Trio-V", listOf(0 to 0, 1 to 0, 2 to 0), IndigoAccent),
    ElementPiece("Cube", listOf(0 to 0, 0 to 1, 1 to 0, 1 to 1), Color(0xFF2563EB)),
    ElementPiece("L-Gem", listOf(0 to 0, 1 to 0, 1 to 1), Color(0xFFE11D48)),
    ElementPiece("J-Gem", listOf(0 to 1, 1 to 0, 1 to 1), Color(0xFF14B8A6))
)

private fun dealThreePieces(): List<ElementPiece?> =
    List(3) { ElementShapes.random() }

private fun canPlacePiece(grid: List<Color?>, piece: ElementPiece, anchorRow: Int, anchorCol: Int): Boolean {
    return piece.cells.all { (dr, dc) ->
        val r = anchorRow + dr
        val c = anchorCol + dc
        r in 0 until GRID_SIZE && c in 0 until GRID_SIZE && grid[r * GRID_SIZE + c] == null
    }
}

private fun anyPieceFits(grid: List<Color?>, tray: List<ElementPiece?>): Boolean {
    val active = tray.filterNotNull()
    if (active.isEmpty()) return false
    for (p in active) {
        for (r in 0 until GRID_SIZE) {
            for (c in 0 until GRID_SIZE) {
                if (canPlacePiece(grid, p, r, c)) return true
            }
        }
    }
    return false
}

@Composable
fun ElementBlocksScreen(
    rule: MiniGameRule,
    currentUserId: String,
    adsGloballyEnabled: Boolean,
    adMobSettings: AdMobSettingsPayload,
    unifiedAdsManager: UnifiedAdsManager?,
    onClaimReward: (sessionId: String, verifiedAdClaimId: String?, network: AdNetworkType, onDone: (Result<Long>) -> Unit) -> Unit,
    onExit: () -> Unit
) {
    val totalSeconds = MiniGamePolicy.resolveTimeLimitSeconds(rule).toInt().coerceAtLeast(10)
    var sessionId by remember { mutableStateOf(UUID.randomUUID().toString().take(12)) }
    var timeLeft by remember(sessionId) { mutableIntStateOf(totalSeconds) }
    var score by remember(sessionId) { mutableIntStateOf(0) }
    var linesCleared by remember(sessionId) { mutableIntStateOf(0) }
    var grid by remember(sessionId) { mutableStateOf<List<Color?>>(List(GRID_SIZE * GRID_SIZE) { null }) }
    var tray by remember(sessionId) { mutableStateOf(dealThreePieces()) }
    var selectedSlot by remember(sessionId) { mutableIntStateOf(0) }
    var hintMsg by remember(sessionId) { mutableStateOf("Pick an element block below, then tap the 8x8 grid!") }
    var showCompletionPopup by remember(sessionId) { mutableStateOf(false) }
    var rerollUsesLeft by remember(sessionId) { mutableIntStateOf(2) }
    var isLoadingRerollAd by remember(sessionId) { mutableStateOf(false) }
    var perkNotice by remember(sessionId) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val unityRerollAvailable = GameOnlyPerkPolicy.isUnityPerkAvailable(
        adsGloballyEnabled = adsGloballyEnabled,
        settings = adMobSettings,
        placementKey = "games"
    )

    val resetRound: () -> Unit = {
        sessionId = UUID.randomUUID().toString().take(12)
    }

    LaunchedEffect(sessionId, isLoadingRerollAd, showCompletionPopup) {
        if (isLoadingRerollAd || showCompletionPopup) return@LaunchedEffect
        while (timeLeft > 0) {
            delay(1000L)
            if (isLoadingRerollAd || showCompletionPopup) break
            timeLeft -= 1
        }
        if (timeLeft <= 0 && !isLoadingRerollAd) {
            showCompletionPopup = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MiniGameTopHeader(
            title = rule.title,
            subtitle = "Fill full rows or columns inside 60s",
            accentColor = GoldAccent,
            timeLeftSeconds = timeLeft,
            hasTimeLimit = true,
            isPaused = isLoadingRerollAd,
            scoreText = "Score: $score",
            onExit = onExit
        )

        Arena3dCard(
            cornerRadius = 24.dp,
            elevation = 6.dp,
            accentColor = GoldAccent,
            contentPadding = PaddingValues(14.dp),
            modifier = Modifier.widthIn(max = 420.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    text = "Lines Cleared: $linesCleared",
                    containerColor = GoldAccent.copy(alpha = 0.16f),
                    contentColor = GoldAccent
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = hintMsg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))

            // 8x8 Grid
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (r in 0 until GRID_SIZE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (c in 0 until GRID_SIZE) {
                            val cellColor = grid[r * GRID_SIZE + c]
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        cellColor ?: MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                                    )
                                    .border(
                                        1.dp,
                                        if (cellColor != null) Color.White.copy(alpha = 0.35f)
                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                        RoundedCornerShape(6.dp)
                                    )
                                    .clickable(enabled = timeLeft > 0) {
                                        val piece = tray.getOrNull(selectedSlot) ?: return@clickable
                                        if (!canPlacePiece(grid, piece, r, c)) {
                                            hintMsg = "Won't fit at (${r + 1}, ${c + 1}) — try another spot!"
                                            return@clickable
                                        }
                                        val nextGrid = grid.toMutableList()
                                        piece.cells.forEach { (dr, dc) ->
                                            nextGrid[(r + dr) * GRID_SIZE + (c + dc)] = piece.color
                                        }
                                        val fullRows = (0 until GRID_SIZE).filter { row ->
                                            (0 until GRID_SIZE).all { col -> nextGrid[row * GRID_SIZE + col] != null }
                                        }
                                        val fullCols = (0 until GRID_SIZE).filter { col ->
                                            (0 until GRID_SIZE).all { row -> nextGrid[row * GRID_SIZE + col] != null }
                                        }
                                        fullRows.forEach { row ->
                                            for (col in 0 until GRID_SIZE) nextGrid[row * GRID_SIZE + col] = null
                                        }
                                        fullCols.forEach { col ->
                                            for (row in 0 until GRID_SIZE) nextGrid[row * GRID_SIZE + col] = null
                                        }
                                        val cleared = fullRows.size + fullCols.size
                                        val earned = piece.cells.size * 10 + cleared * 100
                                        score += earned
                                        linesCleared += cleared

                                        val nextTray = tray.toMutableList()
                                        nextTray[selectedSlot] = null
                                        val dealtTray = if (nextTray.all { it == null }) dealThreePieces() else nextTray
                                        val firstAvailable = dealtTray.indexOfFirst { it != null }.coerceAtLeast(0)

                                        if (!anyPieceFits(nextGrid, dealtTray)) {
                                            // Auto-refresh board so the 60s arcade loop never dead-ends
                                            grid = List(GRID_SIZE * GRID_SIZE) { null }
                                            tray = dealThreePieces()
                                            selectedSlot = 0
                                            hintMsg = "Grid full — Fresh board bonus! (+$earned pts)"
                                        } else {
                                            grid = nextGrid
                                            tray = dealtTray
                                            selectedSlot = firstAvailable
                                            hintMsg = if (cleared > 0) "Line Clear x$cleared! +$earned pts" else "Placed ${piece.name}! +$earned pts"
                                        }
                                    }
                                    .testTag("element_cell_${r}_$c")
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("Next Element Pieces", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                tray.forEachIndexed { slotIdx, piece ->
                    val isSelected = selectedSlot == slotIdx && piece != null
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(78.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable(enabled = piece != null && timeLeft > 0) { selectedSlot = slotIdx }
                            .padding(8.dp)
                            .testTag("element_piece_slot_$slotIdx"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (piece == null) {
                            Text("Used", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val maxR = piece.cells.maxOf { it.first }
                                val maxC = piece.cells.maxOf { it.second }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    for (pr in 0..maxR) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            for (pc in 0..maxC) {
                                                val filled = (pr to pc) in piece.cells
                                                Box(
                                                    modifier = Modifier
                                                        .size(12.dp)
                                                        .clip(RoundedCornerShape(3.dp))
                                                        .background(if (filled) piece.color else Color.Transparent)
                                                )
                                            }
                                        }
                                    }
                                }
                                Text(piece.name, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
            if (unityRerollAvailable) {
                Spacer(Modifier.height(12.dp))
                UnityGamePerkButton(
                    label = "Unlock Easy Pieces",
                    usesRemaining = rerollUsesLeft,
                    isLoading = isLoadingRerollAd,
                    enabled = timeLeft > 0 && rerollUsesLeft > 0,
                    accentColor = GoldAccent,
                    icon = Icons.Filled.Autorenew,
                    testTag = "element_unity_reroll_button",
                    onClick = {
                        perkNotice = null
                        playUnityGameOnlyPerk(
                            activity = context.findActivity(),
                            settings = adMobSettings,
                            unifiedAdsManager = unifiedAdsManager,
                            placementTag = "games",
                            onLoadingChanged = { isLoadingRerollAd = it },
                            onGranted = {
                                tray = listOf(ElementShapes[0], ElementShapes[1], ElementShapes[2])
                                selectedSlot = 0
                                rerollUsesLeft = (rerollUsesLeft - 1).coerceAtLeast(0)
                                hintMsg = "Easy tray unlocked! Place Spark or Duo blocks."
                                perkNotice = "Easy piece tray unlocked (game perk only, no BCP)."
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
        }
    }

    if (showCompletionPopup) {
        GameCompletionRewardPopup(
            rule = rule,
            sessionId = sessionId,
            resultHeadline = "Time's Up!",
            resultDetail = "You scored $score points and cleared $linesCleared full lines!",
            currentUserId = currentUserId,
            adsGloballyEnabled = adsGloballyEnabled,
            adMobSettings = adMobSettings,
            unifiedAdsManager = unifiedAdsManager,
            onClaimReward = onClaimReward,
            onPlayAgain = resetRound,
            onExitToGames = onExit
        )
    }
}
