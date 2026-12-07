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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.LudoMode
import com.example.ui.components.ArenaFeedback
import com.example.ui.components.StatusPill
import com.example.ui.components.rememberMotionEnabled
import com.example.ui.theme.LudoBlue
import com.example.ui.theme.LudoGreen
import com.example.ui.theme.LudoRed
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
    val seats = LudoEngine.seatIndicesForMode(mode)
    val activeUid = playerIds.getOrNull(currentTurnIndex)
    val activeTokens = tokens[activeUid] ?: emptyList()
    val legalIndices = if (isMyTurn && awaitingMove) LudoEngine.legalTokenIndices(activeTokens, lastDiceValue) else emptyList()

    // Trigger subtle audio/vibration feedback on match win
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

    // Smoothly interpolated visual grid coordinates for every token on the board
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

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Player Turn Roster
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            playerIds.forEachIndexed { idx, uid ->
                val seatColor = SEAT_COLORS[seats.getOrElse(idx) { idx } % 4]
                val isTurn = idx == currentTurnIndex && winnerName == null
                Surface(
                    color = if (isTurn) seatColor.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .border(
                            width = if (isTurn) 1.5.dp else 0.5.dp,
                            color = if (isTurn) seatColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(12.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = playerNames[uid] ?: "P${idx + 1}",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isTurn) seatColor else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        val homeCount = (tokens[uid] ?: emptyList()).count { it == LudoEngine.HOME_GOAL }
                        Text(
                            text = "$homeCount/4 Home",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Ludo Board Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .shadow(14.dp, RoundedCornerShape(22.dp))
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF151E33), Color(0xFF0A101E))
                    )
                )
                .border(2.dp, Color(0xFFF5B700).copy(alpha = 0.48f), RoundedCornerShape(22.dp))
                .padding(8.dp)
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

                // Draw all players' interpolated 3D tokens
                playerIds.forEachIndexed { pIdx, uid ->
                    val seat = seats.getOrElse(pIdx) { pIdx }
                    val baseColor = SEAT_COLORS[seat % 4]
                    val pTokens = tokens[uid] ?: emptyList()
                    pTokens.forEachIndexed { tIdx, step ->
                        val (gx, gy) = animatedCoords[pIdx to tIdx]
                            ?: LudoEngine.gridCoordinate(seat, step, tIdx)
                        val stackOffset = if (step in 0..55) ((tIdx - 1.5f) * cell * 0.08f) else 0f
                        val center = Offset(
                            x = (gx + 0.5f) * cell + stackOffset,
                            y = (gy + 0.5f) * cell + stackOffset * 0.6f
                        )
                        val isLegal = (pIdx == currentTurnIndex) && (tIdx in legalIndices)
                        draw3dToken(
                            center = center,
                            radius = cell * 0.38f,
                            color = baseColor,
                            isLegal = isLegal,
                            pulse = pulse
                        )
                    }
                }
            }
        }

        // Capture / Extra-Turn Callout & 3D Dice Controls
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AnimatedVisibility(visible = isCaptureOrBonusEvent && winnerName == null, enter = fadeIn(), exit = fadeOut()) {
                    StatusPill(
                        text = if (statusMessage.contains("CAPTURED", ignoreCase = true)) {
                            "CAPTURE BONUS • EXTRA TURN"
                        } else if (statusMessage.contains("HOME", ignoreCase = true)) {
                            "TOKEN HOME"
                        } else {
                            "ROLLED A 6 • BONUS TURN"
                        },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }

                Text(
                    text = winnerName?.let { "$it won the match!" } ?: statusMessage,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (winnerName != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
                )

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
                                    Button(
                                        onClick = {
                                            ArenaFeedback.playTone(context, soundEnabled, ArenaFeedback.CueType.MOVE)
                                            ArenaFeedback.vibrate(context, hapticsEnabled)
                                            onSelectToken(tIdx)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("ludo_move_token_$tIdx")
                                    ) {
                                        Text("#${tIdx + 1}", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        } else {
                            Button(
                                onClick = {
                                    ArenaFeedback.playTone(context, soundEnabled, ArenaFeedback.CueType.DICE)
                                    ArenaFeedback.vibrate(context, hapticsEnabled)
                                    onRollDice()
                                },
                                enabled = isMyTurn && !awaitingMove,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("ludo_roll_dice_button")
                            ) {
                                Text(
                                    text = if (isMyTurn) "Roll Dice" else "Waiting for Turn...",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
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
        targetValue = if (enabled) 1.05f else 1f,
        animationSpec = if (motionEnabled) spring(dampingRatio = 0.55f, stiffness = 320f) else tween(0),
        label = "dice_scale"
    )

    Box(
        modifier = Modifier
            .size(56.dp)
            .scale(bounce)
            .rotate(spin)
            .shadow(8.dp, RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFFFFFBEB), Color(0xFFE2E8F0))
                )
            )
            .border(
                2.dp,
                if (enabled) Color(0xFFF5B700) else Color(0xFF94A3B8),
                RoundedCornerShape(14.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .testTag("ludo_dice_box"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            val pipColor = Color(0xFF0F172A)
            val r = size.minDimension * 0.12f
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
                drawCircle(color = pipColor, radius = r, center = pt)
            }
        }
    }
}

private fun DrawScope.drawBoardBase(cell: Float) {
    for (row in 0 until 15) {
        for (col in 0 until 15) {
            val inYard = (row < 6 && col < 6) || (row < 6 && col >= 9) ||
                (row >= 9 && col < 6) || (row >= 9 && col >= 9)
            val inCenter = row in 6..8 && col in 6..8
            if (inYard || inCenter) continue

            val tileColor = when {
                (row == 7 && col in 1..5) || (row == 6 && col == 1) -> LudoRed.copy(alpha = 0.85f)
                (col == 7 && row in 1..5) || (col == 8 && row == 1) -> LudoGreen.copy(alpha = 0.85f)
                (row == 7 && col in 9..13) || (row == 8 && col == 13) -> LudoYellow.copy(alpha = 0.85f)
                (col == 7 && row in 9..13) || (col == 6 && row == 13) -> LudoBlue.copy(alpha = 0.85f)
                else -> Color(0xFF1E293B)
            }

            drawRoundRect(
                color = tileColor,
                topLeft = Offset(col * cell + 1f, row * cell + 1f),
                size = Size(cell - 2f, cell - 2f),
                cornerRadius = CornerRadius(4f, 4f)
            )
            drawRoundRect(
                color = Color(0xFF334155),
                topLeft = Offset(col * cell + 1f, row * cell + 1f),
                size = Size(cell - 2f, cell - 2f),
                cornerRadius = CornerRadius(4f, 4f),
                style = Stroke(width = 1f)
            )
        }
    }
}

private fun DrawScope.drawYards(cell: Float) {
    val yards = listOf(
        Triple(0f, 0f, LudoRed),
        Triple(9f * cell, 0f, LudoGreen),
        Triple(9f * cell, 9f * cell, LudoYellow),
        Triple(0f, 9f * cell, LudoBlue)
    )
    yards.forEach { (x, y, col) ->
        drawRoundRect(
            brush = Brush.linearGradient(
                listOf(col.copy(alpha = 0.9f), col.copy(alpha = 0.65f)),
                start = Offset(x, y),
                end = Offset(x + 6f * cell, y + 6f * cell)
            ),
            topLeft = Offset(x + 2f, y + 2f),
            size = Size(6f * cell - 4f, 6f * cell - 4f),
            cornerRadius = CornerRadius(18f, 18f)
        )
        drawRoundRect(
            color = Color(0xFF0F172A),
            topLeft = Offset(x + cell * 0.75f, y + cell * 0.75f),
            size = Size(cell * 4.5f, cell * 4.5f),
            cornerRadius = CornerRadius(14f, 14f)
        )
        val spots = listOf(1.9f to 1.9f, 3.7f to 1.9f, 1.9f to 3.7f, 3.7f to 3.7f)
        spots.forEach { (sx, sy) ->
            drawCircle(
                color = col.copy(alpha = 0.28f),
                radius = cell * 0.65f,
                center = Offset(x + sx * cell, y + sy * cell)
            )
            drawCircle(
                color = col,
                radius = cell * 0.65f,
                center = Offset(x + sx * cell, y + sy * cell),
                style = Stroke(width = 2f)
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
        drawPath(p, color = col.copy(alpha = 0.88f))
    }
    drawCircle(color = Color(0xFFF5B700), radius = cell * 0.42f, center = Offset(cx, cy))
    drawCircle(color = Color(0xFF0F172A), radius = cell * 0.25f, center = Offset(cx, cy))
}

private fun DrawScope.drawSafeStars(cell: Float) {
    LudoEngine.SAFE_GLOBAL_INDICES.forEach { gIdx ->
        val (col, row) = LudoEngine.OUTER_TRACK_COORDS[gIdx]
        val center = Offset((col + 0.5f) * cell, (row + 0.5f) * cell)
        val starPath = Path()
        val outerR = cell * 0.30f
        val innerR = cell * 0.13f
        for (i in 0 until 10) {
            val angle = Math.toRadians((i * 36.0) - 90.0)
            val r = if (i % 2 == 0) outerR else innerR
            val px = center.x + (r * cos(angle)).toFloat()
            val py = center.y + (r * sin(angle)).toFloat()
            if (i == 0) starPath.moveTo(px, py) else starPath.lineTo(px, py)
        }
        starPath.close()
        drawPath(starPath, color = Color.White.copy(alpha = 0.65f))
    }
}

private fun DrawScope.draw3dToken(
    center: Offset,
    radius: Float,
    color: Color,
    isLegal: Boolean,
    pulse: Float
) {
    if (isLegal) {
        drawCircle(
            color = Color(0xFFF5B700).copy(alpha = 0.4f),
            radius = radius * 1.45f * pulse,
            center = center
        )
    }
    drawCircle(
        color = Color.Black.copy(alpha = 0.55f),
        radius = radius,
        center = Offset(center.x + 2.5f, center.y + 4f)
    )
    drawCircle(
        color = Color.White,
        radius = radius,
        center = center
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.85f), color, color.copy(alpha = 0.7f)),
            center = Offset(center.x - radius * 0.25f, center.y - radius * 0.25f),
            radius = radius * 1.1f
        ),
        radius = radius * 0.84f,
        center = center
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.7f),
        radius = radius * 0.36f,
        center = center,
        style = Stroke(width = 1.5f)
    )
}
