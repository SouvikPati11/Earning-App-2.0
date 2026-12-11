package com.example.ludo

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.LudoMode
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.ArenaFeedback
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.rememberMotionEnabled
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldSkirt
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldSkirt
import com.example.ui.theme.LudoBlue
import com.example.ui.theme.LudoBoardFrameBottom
import com.example.ui.theme.LudoBoardFrameTop
import com.example.ui.theme.LudoBoardTrimGold
import com.example.ui.theme.LudoDiceBottom
import com.example.ui.theme.LudoDiceTop
import com.example.ui.theme.LudoGreen
import com.example.ui.theme.LudoPipInk
import com.example.ui.theme.LudoRed
import com.example.ui.theme.LudoTileDark
import com.example.ui.theme.LudoTileHighlight
import com.example.ui.theme.LudoYellow
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private val SEAT_COLORS = listOf(LudoRed, LudoGreen, LudoYellow, LudoBlue)

@Composable
fun LudoBoardView(
    mode: LudoMode,
    playerIds: List<String>,
    playerNames: Map<String, String>,
    tokens: Map<String, List<Int>>,
    currentTurnIndex: Int,
    lastDiceValue: Int,
    awaitingMove: Boolean,
    isMyTurn: Boolean,
    isComputerTurn: Boolean = !isMyTurn,
    winnerName: String?,
    statusMessage: String,
    soundEnabled: Boolean = true,
    hapticsEnabled: Boolean = true,
    onRollDice: () -> Unit,
    onSelectToken: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val motionEnabled = rememberMotionEnabled()
    val textMeasurer = rememberTextMeasurer()
    val seats = LudoEngine.seatIndicesForMode(mode)
    val activeUid = playerIds.getOrNull(currentTurnIndex)
    val activeTokens = tokens[activeUid] ?: emptyList()
    val legalIndices = if (isMyTurn && awaitingMove) LudoEngine.legalTokenIndices(activeTokens, lastDiceValue) else emptyList()

    LaunchedEffect(winnerName) {
        if (!winnerName.isNullOrBlank()) {
            ArenaFeedback.playTone(context, soundEnabled, ArenaFeedback.CueType.WIN)
            ArenaFeedback.vibrate(context, hapticsEnabled, heavy = true)
        }
    }

    val pulse = if (motionEnabled) {
        val infiniteTransition = rememberInfiniteTransition(label = "ludo_pulse")
        infiniteTransition.animateFloat(
            initialValue = 0.88f,
            targetValue = 1.24f,
            animationSpec = infiniteRepeatable(tween(620), RepeatMode.Reverse),
            label = "pulse_scale"
        ).value
    } else 1f

    val animatedCoords: Map<Pair<Int, Int>, Pair<Float, Float>> = buildMap {
        playerIds.forEachIndexed { pIdx, uid ->
            val seat = seats.getOrElse(pIdx) { pIdx }
            val pTokens = tokens[uid] ?: emptyList()
            pTokens.forEachIndexed { tIdx, step ->
                val (gx, gy) = LudoEngine.gridCoordinate(seat, step, tIdx)
                val animX by animateFloatAsState(
                    targetValue = gx,
                    animationSpec = if (motionEnabled) spring(dampingRatio = 0.72f, stiffness = 260f) else tween(0),
                    label = "tok_x_${pIdx}_$tIdx"
                )
                val animY by animateFloatAsState(
                    targetValue = gy,
                    animationSpec = if (motionEnabled) spring(dampingRatio = 0.72f, stiffness = 260f) else tween(0),
                    label = "tok_y_${pIdx}_$tIdx"
                )
                put(pIdx to tIdx, animX to animY)
            }
        }
    }

    val isCaptureOrBonusEvent = statusMessage.contains("CAPTURED", ignoreCase = true) ||
        statusMessage.contains("HOME", ignoreCase = true) ||
        (lastDiceValue == 6 && awaitingMove)

    val activeSeatColor = SEAT_COLORS[seats.getOrElse(currentTurnIndex) { 0 } % 4]
    val activePlayerName = activeUid?.let { playerNames[it] } ?: "Player"

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (winnerName == null) {
            val turnBannerColor = if (isMyTurn) EmeraldBright else activeSeatColor
            val turnHeadline = when {
                isMyTurn && awaitingMove -> "YOUR TURN • TAP A TOKEN"
                isMyTurn -> "YOUR TURN • ROLL DICE"
                isComputerTurn -> "COMPUTER PLAYING"
                else -> "${activePlayerName.uppercase()} PLAYING"
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(turnBannerColor.copy(alpha = 0.14f))
                    .border(1.25.dp, turnBannerColor.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 9.dp)
                    .testTag("ludo_turn_banner")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(turnBannerColor)
                        )
                        Text(
                            text = turnHeadline,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (!isMyTurn) {
                        Text(
                            text = activePlayerName,
                            style = MaterialTheme.typography.labelMedium,
                            color = activeSeatColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Minimal Player Roster + Home Progress Pips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            playerIds.forEachIndexed { idx, uid ->
                val seatColor = SEAT_COLORS[seats.getOrElse(idx) { idx } % 4]
                val isTurn = idx == currentTurnIndex && winnerName == null
                val homeCount = (tokens[uid] ?: emptyList()).count { it == LudoEngine.HOME_GOAL }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (isTurn) seatColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface
                        )
                        .border(
                            width = if (isTurn) 1.5.dp else 0.75.dp,
                            color = if (isTurn) seatColor else MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 7.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = playerNames[uid] ?: "P${idx + 1}",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isTurn) seatColor else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (isTurn) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            repeat(4) { pip ->
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (pip < homeCount) seatColor else MaterialTheme.colorScheme.surfaceVariant
                                        )
                                        .border(
                                            0.5.dp,
                                            if (pip < homeCount) seatColor else MaterialTheme.colorScheme.outline,
                                            CircleShape
                                        )
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3D Victory Podium Banner
        AnimatedVisibility(visible = !winnerName.isNullOrBlank(), enter = fadeIn(), exit = fadeOut()) {
            Arena3dCard(
                accentColor = GoldAccent,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Arena3dIconBadge(
                        icon = Icons.Filled.EmojiEvents,
                        accent = GoldAccent,
                        contentDescription = "Winner Trophy",
                        size = 48.dp,
                        iconSize = 26.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "MATCH WINNER",
                            style = MaterialTheme.typography.labelSmall,
                            color = GoldSkirt,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${winnerName ?: "Winner"} claimed victory!",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        // 3D Sculpted Ludo Tabletop Board
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .shadow(
                    elevation = 8.dp,
                    shape = RoundedCornerShape(26.dp),
                    ambientColor = Color.Black.copy(alpha = 0.18f),
                    spotColor = Color.Black.copy(alpha = 0.22f)
                )
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(LudoBoardFrameTop, LudoBoardFrameBottom)
                    )
                )
                .border(
                    width = 2.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            LudoBoardTrimGold.copy(alpha = 0.75f),
                            LudoBoardTrimGold.copy(alpha = 0.30f),
                            LudoBoardTrimGold.copy(alpha = 0.65f)
                        )
                    ),
                    shape = RoundedCornerShape(26.dp)
                )
                .padding(10.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(LudoBoardFrameBottom)
                .padding(4.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(legalIndices, tokens, isMyTurn, awaitingMove) {
                        detectTapGestures { tap ->
                            if (!isMyTurn || !awaitingMove || legalIndices.isEmpty()) return@detectTapGestures
                            val cellSize = size.width / 15f
                            val activeTurnSeat = seats.getOrElse(currentTurnIndex) { currentTurnIndex }
                            var bestToken: Int? = null
                            var bestDist = cellSize * 1.35f
                            legalIndices.forEach { tIdx ->
                                val step = activeTokens.getOrNull(tIdx) ?: return@forEach
                                val (gx, gy) = LudoEngine.gridCoordinate(activeTurnSeat, step, tIdx)
                                val cx = (gx + 0.5f) * cellSize
                                val cy = (gy + 0.5f) * cellSize
                                val d = hypot(tap.x - cx, tap.y - cy)
                                if (d < bestDist) {
                                    bestDist = d
                                    bestToken = tIdx
                                }
                            }
                            bestToken?.let { chosen ->
                                ArenaFeedback.playTone(context, soundEnabled, ArenaFeedback.CueType.MOVE)
                                ArenaFeedback.vibrate(context, hapticsEnabled)
                                onSelectToken(chosen)
                            }
                        }
                    }
            ) {
                val cell = size.width / 15f
                drawBoardBase(cell)
                drawYards(cell)
                drawHomeTriangles(cell)
                drawSafeStars(cell)

                // Group tokens occupying the exact same active track/home-column tile so only shared tiles fan out
                val tileGroups = mutableMapOf<String, MutableList<Pair<Int, Int>>>()
                playerIds.forEachIndexed { pIdx, uid ->
                    val seat = seats.getOrElse(pIdx) { pIdx }
                    val pTokens = tokens[uid] ?: emptyList()
                    pTokens.forEachIndexed { tIdx, step ->
                        if (step in 0 until LudoEngine.HOME_GOAL) {
                            val key = if (step <= LudoEngine.OUTER_LAST_STEP) {
                                "track_${LudoEngine.toGlobalTrackIndex(seat, step) ?: -1}"
                            } else {
                                "homecol_${seat}_$step"
                            }
                            tileGroups.getOrPut(key) { mutableListOf() }.add(pIdx to tIdx)
                        }
                    }
                }

                // Draw all players' interpolated tokens
                playerIds.forEachIndexed { pIdx, uid ->
                    val seat = seats.getOrElse(pIdx) { pIdx }
                    val baseColor = SEAT_COLORS[seat % 4]
                    val pTokens = tokens[uid] ?: emptyList()
                    pTokens.forEachIndexed { tIdx, step ->
                        val (gx, gy) = animatedCoords[pIdx to tIdx]
                            ?: LudoEngine.gridCoordinate(seat, step, tIdx)
                        val group = if (step in 0 until LudoEngine.HOME_GOAL) {
                            val key = if (step <= LudoEngine.OUTER_LAST_STEP) {
                                "track_${LudoEngine.toGlobalTrackIndex(seat, step) ?: -1}"
                            } else {
                                "homecol_${seat}_$step"
                            }
                            tileGroups[key].orEmpty()
                        } else {
                            emptyList()
                        }
                        val stackIdx = group.indexOf(pIdx to tIdx).coerceAtLeast(0)
                        val (offX, offY, tokenRadius) = when {
                            group.size <= 1 -> Triple(0f, 0f, if (step >= LudoEngine.HOME_GOAL) cell * 0.28f else cell * 0.39f)
                            group.size == 2 -> {
                                val dx = if (stackIdx == 0) -cell * 0.17f else cell * 0.17f
                                Triple(dx, 0f, cell * 0.29f)
                            }
                            group.size == 3 -> {
                                val offsets = listOf(
                                    -cell * 0.17f to -cell * 0.11f,
                                    cell * 0.17f to -cell * 0.11f,
                                    0f to cell * 0.16f
                                )
                                val (dx, dy) = offsets[stackIdx % 3]
                                Triple(dx, dy, cell * 0.26f)
                            }
                            else -> {
                                val angle = (2.0 * Math.PI * stackIdx) / group.size
                                val dx = (cos(angle) * cell * 0.19f).toFloat()
                                val dy = (sin(angle) * cell * 0.19f).toFloat()
                                Triple(dx, dy, cell * 0.24f)
                            }
                        }
                        val center = Offset(
                            x = (gx + 0.5f) * cell + offX,
                            y = (gy + 0.5f) * cell + offY
                        )
                        val isLegal = (pIdx == currentTurnIndex) && (tIdx in legalIndices)
                        draw3dToken(
                            center = center,
                            radius = tokenRadius,
                            color = baseColor,
                            tokenNumber = tIdx + 1,
                            isLegal = isLegal,
                            pulse = pulse,
                            textMeasurer = textMeasurer
                        )
                    }
                }
            }
        }

        // Clean 3D Dice & Action Controls
        Arena3dCard(
            accentColor = activeSeatColor,
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AnimatedVisibility(visible = isCaptureOrBonusEvent && winnerName == null, enter = fadeIn(), exit = fadeOut()) {
                    StatusPill(
                        text = if (statusMessage.contains("CAPTURED", ignoreCase = true)) {
                            "CAPTURE • EXTRA TURN"
                        } else if (statusMessage.contains("HOME", ignoreCase = true)) {
                            "TOKEN HOME"
                        } else {
                            "ROLLED 6 • BONUS TURN"
                        },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Dice3DView(
                        value = lastDiceValue,
                        enabled = isMyTurn && !awaitingMove && winnerName == null,
                        motionEnabled = motionEnabled,
                        onClick = {
                            ArenaFeedback.playTone(context, soundEnabled, ArenaFeedback.CueType.DICE)
                            ArenaFeedback.vibrate(context, hapticsEnabled)
                            onRollDice()
                        }
                    )

                    Spacer(Modifier.width(12.dp))

                    if (winnerName == null) {
                        if (isMyTurn && awaitingMove && legalIndices.isNotEmpty()) {
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                legalIndices.forEach { tIdx ->
                                    Tactile3dButton(
                                        text = "#${tIdx + 1}",
                                        onClick = {
                                            ArenaFeedback.playTone(context, soundEnabled, ArenaFeedback.CueType.MOVE)
                                            ArenaFeedback.vibrate(context, hapticsEnabled)
                                            onSelectToken(tIdx)
                                        },
                                        containerColor = EmeraldBright,
                                        contentColor = LudoPipInk,
                                        skirtColor = EmeraldSkirt,
                                        height = 46.dp,
                                        cornerRadius = 12.dp,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("ludo_move_token_$tIdx")
                                    )
                                }
                            }
                        } else {
                            Tactile3dButton(
                                text = when {
                                    isMyTurn -> "Roll Dice"
                                    isComputerTurn -> "Computer Playing..."
                                    else -> "${activePlayerName} Playing..."
                                },
                                icon = if (isMyTurn) Icons.Filled.Casino else null,
                                onClick = {
                                    ArenaFeedback.playTone(context, soundEnabled, ArenaFeedback.CueType.DICE)
                                    ArenaFeedback.vibrate(context, hapticsEnabled)
                                    onRollDice()
                                },
                                enabled = isMyTurn && !awaitingMove,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                skirtColor = BrandBlueSkirt,
                                height = 48.dp,
                                cornerRadius = 14.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("ludo_roll_dice_button")
                            )
                        }
                    } else {
                        Text(
                            text = "$winnerName won the match!",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldBright,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Dice3DView(
    value: Int,
    enabled: Boolean,
    motionEnabled: Boolean,
    onClick: () -> Unit
) {
    val spin by animateFloatAsState(
        targetValue = if (value == 0) 0f else (value * 90f),
        animationSpec = if (motionEnabled) spring(dampingRatio = 0.45f, stiffness = 240f) else tween(0),
        label = "dice_spin"
    )
    val bounce by animateFloatAsState(
        targetValue = if (enabled) 1.07f else 1f,
        animationSpec = if (motionEnabled) spring(dampingRatio = 0.55f, stiffness = 320f) else tween(0),
        label = "dice_scale"
    )

    Box(
        modifier = Modifier
            .size(62.dp)
            .scale(bounce)
            .rotate(spin)
            .shadow(4.dp, RoundedCornerShape(16.dp), ambientColor = Color.Black.copy(alpha = 0.2f))
            .clip(RoundedCornerShape(16.dp))
            .background(LudoDiceBottom)
            .padding(bottom = 3.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color.White, LudoDiceTop, LudoDiceBottom.copy(alpha = 0.92f))
                )
            )
            .border(
                1.25.dp,
                if (enabled) LudoBoardTrimGold else MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(14.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .testTag("ludo_dice_box"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            val r = size.minDimension * 0.13f
            val l = size.width * 0.2f
            val c = size.width * 0.5f
            val ri = size.width * 0.8f
            val t = size.height * 0.2f
            val m = size.height * 0.5f
            val b = size.height * 0.8f

            val pips = when (value) {
                1 -> listOf(Offset(c, m))
                2 -> listOf(Offset(l, t), Offset(ri, b))
                3 -> listOf(Offset(l, t), Offset(c, m), Offset(ri, b))
                4 -> listOf(Offset(l, t), Offset(ri, t), Offset(l, b), Offset(ri, b))
                5 -> listOf(Offset(l, t), Offset(ri, t), Offset(c, m), Offset(l, b), Offset(ri, b))
                6 -> listOf(Offset(l, t), Offset(ri, t), Offset(l, m), Offset(ri, m), Offset(l, b), Offset(ri, b))
                else -> listOf(Offset(c, m))
            }
            pips.forEach { pt ->
                drawCircle(
                    color = Color.White.copy(alpha = 0.85f),
                    radius = r,
                    center = Offset(pt.x + 0.8f, pt.y + 1.4f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(LudoPipInk, Color.Black),
                        center = Offset(pt.x - r * 0.2f, pt.y - r * 0.2f),
                        radius = r * 1.3f
                    ),
                    radius = r,
                    center = pt
                )
            }
        }
    }
}

private fun DrawScope.drawBoardBase(cell: Float) {
    val neutralTop = Color(0xFFF8FAFC)
    val neutralBottom = Color(0xFFE2E8F0)
    val neutralSkirt = Color(0xFF94A3B8)

    for (row in 0 until 15) {
        for (col in 0 until 15) {
            val inYard = (row < 6 && col < 6) || (row < 6 && col >= 9) ||
                (row >= 9 && col < 6) || (row >= 9 && col >= 9)
            val inCenter = row in 6..8 && col in 6..8
            if (inYard || inCenter) continue

            val seatTileColor: Color? = when {
                (row == 7 && col in 1..5) || (row == 6 && col == 1) -> LudoRed
                (col == 7 && row in 1..5) || (col == 8 && row == 1) -> LudoGreen
                (row == 7 && col in 9..13) || (row == 8 && col == 13) -> LudoYellow
                (col == 7 && row in 9..13) || (col == 6 && row == 13) -> LudoBlue
                else -> null
            }

            val topLeft = Offset(col * cell + 1.1f, row * cell + 1.1f)
            val tileSize = Size(cell - 2.2f, cell - 2.2f)
            val radius = CornerRadius(cell * 0.16f, cell * 0.16f)

            // 3D extruded tile skirt
            drawRoundRect(
                color = seatTileColor?.copy(alpha = 0.55f) ?: neutralSkirt,
                topLeft = Offset(topLeft.x, topLeft.y + 1.9f),
                size = tileSize,
                cornerRadius = radius
            )
            // Sculpted tile top face
            drawRoundRect(
                brush = if (seatTileColor != null) {
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.22f),
                            seatTileColor
                        )
                    )
                } else {
                    Brush.verticalGradient(listOf(neutralTop, neutralBottom))
                },
                topLeft = topLeft,
                size = tileSize,
                cornerRadius = radius
            )
            if (seatTileColor != null) {
                drawRoundRect(
                    color = seatTileColor.copy(alpha = 0.94f),
                    topLeft = topLeft,
                    size = tileSize,
                    cornerRadius = radius
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.34f), Color.Transparent)
                    ),
                    topLeft = topLeft,
                    size = Size(tileSize.width, tileSize.height * 0.48f),
                    cornerRadius = radius
                )
            }
            // Crisp specular rim border
            drawRoundRect(
                color = if (seatTileColor != null) Color.White.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.85f),
                topLeft = topLeft,
                size = tileSize,
                cornerRadius = radius,
                style = Stroke(width = 1f)
            )
        }
    }

    // Home-column entry directional arrows on (0,7), (7,0), (14,7), (7,14)
    drawDirectionArrow(Offset(0.5f * cell, 7.5f * cell), cell * 0.22f, 0f, LudoRed)
    drawDirectionArrow(Offset(7.5f * cell, 0.5f * cell), cell * 0.22f, 90f, LudoGreen)
    drawDirectionArrow(Offset(14.5f * cell, 7.5f * cell), cell * 0.22f, 180f, LudoYellow)
    drawDirectionArrow(Offset(7.5f * cell, 14.5f * cell), cell * 0.22f, 270f, LudoBlue)
}

private fun DrawScope.drawDirectionArrow(
    center: Offset,
    radius: Float,
    angleDeg: Float,
    color: Color
) {
    val rad = Math.toRadians(angleDeg.toDouble())
    val tip = Offset(
        center.x + (radius * cos(rad)).toFloat(),
        center.y + (radius * sin(rad)).toFloat()
    )
    val left = Offset(
        center.x + (radius * 0.9f * cos(rad + 2.35)).toFloat(),
        center.y + (radius * 0.9f * sin(rad + 2.35)).toFloat()
    )
    val right = Offset(
        center.x + (radius * 0.9f * cos(rad - 2.35)).toFloat(),
        center.y + (radius * 0.9f * sin(rad - 2.35)).toFloat()
    )
    val path = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(left.x, left.y)
        lineTo(right.x, right.y)
        close()
    }
    drawPath(path, color = color.copy(alpha = 0.88f))
}

private fun DrawScope.drawYards(cell: Float) {
    val yards = listOf(
        Triple(0f, 0f, LudoRed),
        Triple(9f * cell, 0f, LudoGreen),
        Triple(9f * cell, 9f * cell, LudoYellow),
        Triple(0f, 9f * cell, LudoBlue)
    )
    yards.forEach { (x, y, col) ->
        val inset = 2.5f
        val yardSize = 6f * cell - inset * 2f
        // 3D base skirt shadow
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.45f),
            topLeft = Offset(x + inset, y + inset + 3.5f),
            size = Size(yardSize, yardSize),
            cornerRadius = CornerRadius(cell * 0.48f, cell * 0.48f)
        )
        // Main 3D sculpted corner block
        drawRoundRect(
            brush = Brush.linearGradient(
                listOf(col, col.copy(alpha = 0.78f)),
                start = Offset(x, y),
                end = Offset(x + 6f * cell, y + 6f * cell)
            ),
            topLeft = Offset(x + inset, y + inset),
            size = Size(yardSize, yardSize),
            cornerRadius = CornerRadius(cell * 0.48f, cell * 0.48f)
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.42f),
            topLeft = Offset(x + inset, y + inset),
            size = Size(yardSize, yardSize),
            cornerRadius = CornerRadius(cell * 0.48f, cell * 0.48f),
            style = Stroke(width = 1.6f)
        )
        // Recessed white inner tray
        val trayOffset = cell * 0.72f
        val traySize = cell * 4.56f
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.25f),
            topLeft = Offset(x + trayOffset, y + trayOffset + 2f),
            size = Size(traySize, traySize),
            cornerRadius = CornerRadius(cell * 0.36f, cell * 0.36f)
        )
        drawRoundRect(
            brush = Brush.verticalGradient(
                listOf(Color.White, Color(0xFFF1F5F9))
            ),
            topLeft = Offset(x + trayOffset, y + trayOffset),
            size = Size(traySize, traySize),
            cornerRadius = CornerRadius(cell * 0.36f, cell * 0.36f)
        )
        // 4 3D sunken circular token pads (aligned at 1.9 / 3.7 matching LudoEngine)
        val spots = listOf(1.9f to 1.9f, 3.7f to 1.9f, 1.9f to 3.7f, 3.7f to 3.7f)
        spots.forEach { (sx, sy) ->
            val padCenter = Offset(x + sx * cell, y + sy * cell)
            drawCircle(
                color = Color.Black.copy(alpha = 0.14f),
                radius = cell * 0.68f,
                center = Offset(padCenter.x, padCenter.y + 1.8f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(col.copy(alpha = 0.14f), col.copy(alpha = 0.28f)),
                    center = padCenter,
                    radius = cell * 0.66f
                ),
                radius = cell * 0.66f,
                center = padCenter
            )
            drawCircle(
                color = col,
                radius = cell * 0.66f,
                center = padCenter,
                style = Stroke(width = 2.4f)
            )
        }
    }
}

private fun DrawScope.drawHomeTriangles(cell: Float) {
    val left = 6f * cell
    val top = 6f * cell
    val right = 9f * cell
    val bottom = 9f * cell
    val cx = 7.5f * cell
    val cy = 7.5f * cell

    val triangles = listOf(
        Pair(listOf(Offset(left, top), Offset(cx, cy), Offset(left, bottom)), LudoRed),
        Pair(listOf(Offset(left, top), Offset(right, top), Offset(cx, cy)), LudoGreen),
        Pair(listOf(Offset(right, top), Offset(right, bottom), Offset(cx, cy)), LudoYellow),
        Pair(listOf(Offset(left, bottom), Offset(right, bottom), Offset(cx, cy)), LudoBlue)
    )
    triangles.forEach { (pts, col) ->
        val p = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            lineTo(pts[1].x, pts[1].y)
            lineTo(pts[2].x, pts[2].y)
            close()
        }
        drawPath(
            p,
            brush = Brush.radialGradient(
                colors = listOf(col.copy(alpha = 0.98f), col.copy(alpha = 0.72f)),
                center = Offset(cx, cy),
                radius = cell * 2.2f
            )
        )
        drawPath(p, color = Color.White.copy(alpha = 0.42f), style = Stroke(width = 1.4f))
    }
    // 3D Faceted Gold Crown Center Medallion
    drawCircle(color = Color.Black.copy(alpha = 0.48f), radius = cell * 0.56f, center = Offset(cx, cy + 2.5f))
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color(0xFFFFFBEB), LudoBoardTrimGold, Color(0xFFB45309)),
            center = Offset(cx - cell * 0.12f, cy - cell * 0.12f),
            radius = cell * 0.65f
        ),
        radius = cell * 0.54f,
        center = Offset(cx, cy)
    )
    drawCircle(color = LudoBoardFrameBottom, radius = cell * 0.34f, center = Offset(cx, cy))
    drawCircle(
        color = LudoBoardTrimGold,
        radius = cell * 0.34f,
        center = Offset(cx, cy),
        style = Stroke(width = 1.4f)
    )
    // Inner gold star crest
    val crownStar = Path()
    val outerR = cell * 0.21f
    val innerR = cell * 0.09f
    for (i in 0 until 8) {
        val angle = Math.toRadians((i * 45.0) - 90.0)
        val r = if (i % 2 == 0) outerR else innerR
        val px = cx + (r * cos(angle)).toFloat()
        val py = cy + (r * sin(angle)).toFloat()
        if (i == 0) crownStar.moveTo(px, py) else crownStar.lineTo(px, py)
    }
    crownStar.close()
    drawPath(crownStar, color = LudoBoardTrimGold)
}

private fun DrawScope.drawSafeStars(cell: Float) {
    LudoEngine.SAFE_GLOBAL_INDICES.forEach { gIdx ->
        val (col, row) = LudoEngine.OUTER_TRACK_COORDS[gIdx]
        val center = Offset((col + 0.5f) * cell, (row + 0.5f) * cell)
        val isColoredStart = gIdx in setOf(0, 13, 26, 39)
        val starPath = Path()
        val outerR = cell * 0.31f
        val innerR = cell * 0.135f
        for (i in 0 until 10) {
            val angle = Math.toRadians((i * 36.0) - 90.0)
            val r = if (i % 2 == 0) outerR else innerR
            val px = center.x + (r * cos(angle)).toFloat()
            val py = center.y + (r * sin(angle)).toFloat()
            if (i == 0) starPath.moveTo(px, py) else starPath.lineTo(px, py)
        }
        starPath.close()
        drawPath(
            starPath,
            color = if (isColoredStart) Color.White.copy(alpha = 0.88f) else LudoTileDark.copy(alpha = 0.32f)
        )
        drawPath(
            starPath,
            color = if (isColoredStart) Color.White else LudoTileHighlight.copy(alpha = 0.72f),
            style = Stroke(width = 1f)
        )
    }
}

private fun DrawScope.draw3dToken(
    center: Offset,
    radius: Float,
    color: Color,
    tokenNumber: Int,
    isLegal: Boolean,
    pulse: Float,
    textMeasurer: TextMeasurer
) {
    if (isLegal) {
        drawCircle(
            color = LudoBoardTrimGold.copy(alpha = 0.48f),
            radius = radius * 1.48f * pulse,
            center = center
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.82f),
            radius = radius * 1.24f * pulse,
            center = center,
            style = Stroke(width = 1.8f)
        )
    }
    // Soft tabletop drop shadow
    drawCircle(
        color = Color.Black.copy(alpha = 0.45f),
        radius = radius * 1.05f,
        center = Offset(center.x + 2f, center.y + 4.8f)
    )
    // Lower 3D colored pedestal skirt
    drawCircle(
        color = color.copy(alpha = 0.78f),
        radius = radius,
        center = Offset(center.x, center.y + radius * 0.18f)
    )
    // Crisp porcelain collar rim
    drawCircle(
        color = Color.White,
        radius = radius,
        center = center
    )
    // Jewel glossy 3D dome
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.95f), color, color.copy(alpha = 0.72f)),
            center = Offset(center.x - radius * 0.28f, center.y - radius * 0.28f),
            radius = radius * 1.15f
        ),
        radius = radius * 0.84f,
        center = center
    )
    // Specular inner jewel ring
    drawCircle(
        color = Color.White.copy(alpha = 0.75f),
        radius = radius * 0.52f,
        center = center,
        style = Stroke(width = 1.2f)
    )
    val labelLayout = textMeasurer.measure(
        text = tokenNumber.toString(),
        style = TextStyle(
            color = Color.White,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold
        )
    )
    drawText(
        textLayoutResult = labelLayout,
        topLeft = Offset(
            x = center.x - labelLayout.size.width / 2f,
            y = center.y - labelLayout.size.height / 2f
        )
    )
}
