package com.example.ui.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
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
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent
import kotlinx.coroutines.delay
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private data class TowerBlock3D(
    val leftNorm: Float,
    val widthNorm: Float,
    val color: Color,
    val shadeColor: Color
)

private val TowerBlockPalette = listOf(
    Color(0xFF2563EB) to Color(0xFF1E40AF),
    Color(0xFF059669) to Color(0xFF065F46),
    Color(0xFF7C3AED) to Color(0xFF5B21B6),
    Color(0xFFD97706) to Color(0xFF92400E),
    Color(0xFF0EA5E9) to Color(0xFF0369A1),
    Color(0xFFE11D48) to Color(0xFF9F1239)
)

@Composable
fun TowerCrash3DScreen(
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
    var bestHeight by remember(sessionId) { mutableIntStateOf(1) }
    var combo by remember(sessionId) { mutableIntStateOf(0) }
    var statusText by remember(sessionId) { mutableStateOf("Tap anywhere to stack 3D blocks!") }
    var stack by remember(sessionId) {
        mutableStateOf(listOf(TowerBlock3D(0.28f, 0.44f, TowerBlockPalette[0].first, TowerBlockPalette[0].second)))
    }
    var movingLeft by remember(sessionId) { mutableFloatStateOf(0.05f) }
    var movingDir by remember(sessionId) { mutableFloatStateOf(1f) }
    var movingWidth by remember(sessionId) { mutableFloatStateOf(0.44f) }
    var showCompletionPopup by remember(sessionId) { mutableStateOf(false) }
    var extraLifeUsesLeft by remember(sessionId) { mutableIntStateOf(1) }
    var crashShieldActive by remember(sessionId) { mutableStateOf(false) }
    var isLoadingLifeAd by remember(sessionId) { mutableStateOf(false) }
    var perkNotice by remember(sessionId) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val unityExtraLifeAvailable = GameOnlyPerkPolicy.isUnityPerkAvailable(
        adsGloballyEnabled = adsGloballyEnabled,
        settings = adMobSettings,
        placementKey = "games"
    )

    val resetRound: () -> Unit = {
        sessionId = UUID.randomUUID().toString().take(12)
    }

    LaunchedEffect(sessionId, isLoadingLifeAd, showCompletionPopup) {
        if (isLoadingLifeAd || showCompletionPopup) return@LaunchedEffect
        while (timeLeft > 0) {
            delay(1000L)
            if (isLoadingLifeAd || showCompletionPopup) break
            timeLeft -= 1
        }
        if (timeLeft <= 0 && !isLoadingLifeAd) {
            showCompletionPopup = true
        }
    }

    LaunchedEffect(sessionId, timeLeft > 0, isLoadingLifeAd) {
        while (timeLeft > 0 && !isLoadingLifeAd) {
            val speed = (0.011f + (stack.size * 0.0007f)).coerceAtMost(0.025f)
            var next = movingLeft + movingDir * speed
            if (next <= 0.04f) {
                next = 0.04f
                movingDir = 1f
            } else if (next + movingWidth >= 0.96f) {
                next = 0.96f - movingWidth
                movingDir = -1f
            }
            movingLeft = next
            delay(16L)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MiniGameTopHeader(
            title = rule.title,
            subtitle = "Align each falling 3D block cleanly for 60s",
            accentColor = IndigoAccent,
            timeLeftSeconds = timeLeft,
            hasTimeLimit = true,
            isPaused = isLoadingLifeAd,
            scoreText = "Score: $score",
            onExit = onExit
        )

        Arena3dCard(
            cornerRadius = 24.dp,
            elevation = 6.dp,
            accentColor = IndigoAccent,
            contentPadding = PaddingValues(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    text = "Floors: ${stack.size} • Best: $bestHeight",
                    containerColor = IndigoAccent.copy(alpha = 0.14f),
                    contentColor = IndigoAccent
                )
                StatusPill(
                    text = "Combo: ${combo}x",
                    containerColor = GoldAccent.copy(alpha = 0.16f),
                    contentColor = GoldAccent
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = statusText,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .pointerInput(sessionId, timeLeft > 0) {
                        detectTapGestures {
                            if (timeLeft <= 0) return@detectTapGestures
                            val prev = stack.last()
                            val curLeft = movingLeft
                            val curRight = movingLeft + movingWidth
                            val prevRight = prev.leftNorm + prev.widthNorm
                            val overlapLeft = max(curLeft, prev.leftNorm)
                            val overlapRight = min(curRight, prevRight)
                            val overlapWidth = overlapRight - overlapLeft

                            if (overlapWidth <= 0.03f) {
                                if (crashShieldActive) {
                                    crashShieldActive = false
                                    movingWidth = GameOnlyPerkPolicy.applyTowerWidthRestore(movingWidth)
                                    movingLeft = prev.leftNorm
                                    statusText = "EXTRA LIFE SAVED TOWER! Keep stacking!"
                                } else {
                                    // Tower missed completely -> Crash & rebuild fresh base
                                    combo = 0
                                    statusText = "CRASH! Rebuilding new tower (+5 pts effort)"
                                    score += 5
                                    stack = listOf(
                                        TowerBlock3D(0.28f, 0.44f, TowerBlockPalette[0].first, TowerBlockPalette[0].second)
                                    )
                                    movingWidth = 0.44f
                                    movingLeft = 0.06f
                                }
                            } else {
                                val perfect = abs(curLeft - prev.leftNorm) <= 0.028f
                                val placedLeft = if (perfect) prev.leftNorm else overlapLeft
                                val placedWidth = if (perfect) prev.widthNorm else overlapWidth
                                combo = if (perfect) combo + 1 else 0
                                val gained = if (perfect) 30 + combo * 10 else 15
                                score += gained
                                val pal = TowerBlockPalette[stack.size % TowerBlockPalette.size]
                                val updated = stack + TowerBlock3D(placedLeft, placedWidth, pal.first, pal.second)
                                stack = updated
                                bestHeight = max(bestHeight, updated.size)
                                movingWidth = placedWidth
                                statusText = if (perfect) "PERFECT 3D ALIGN! +$gained pts" else "Stacked! +$gained pts"
                            }
                        }
                    }
                    .testTag("tower_crash_canvas")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFF141E30), Color(0xFF243B55))
                        )
                    )
                    val blockHeight = (size.height / 14f).coerceIn(22f, 36f)
                    val depthOffsetX = 12f
                    val depthOffsetY = 9f
                    val visibleCount = min(stack.size, 10)
                    val startIdx = stack.size - visibleCount
                    val visibleBlocks = stack.subList(startIdx, stack.size)
                    val baseBottomY = size.height * 0.88f

                    fun drawBlock3D(leftN: Float, widthN: Float, topY: Float, color: Color, shade: Color) {
                        val x = leftN * size.width
                        val w = widthN * size.width
                        // Top isometric 3D bevel
                        val topFace = Path().apply {
                            moveTo(x, topY)
                            lineTo(x + depthOffsetX, topY - depthOffsetY)
                            lineTo(x + w + depthOffsetX, topY - depthOffsetY)
                            lineTo(x + w, topY)
                            close()
                        }
                        drawPath(topFace, color = Color.White.copy(alpha = 0.25f))
                        drawPath(topFace, color = color.copy(alpha = 0.88f))

                        // Right 3D extruded face
                        val rightFace = Path().apply {
                            moveTo(x + w, topY)
                            lineTo(x + w + depthOffsetX, topY - depthOffsetY)
                            lineTo(x + w + depthOffsetX, topY + blockHeight - depthOffsetY)
                            lineTo(x + w, topY + blockHeight)
                            close()
                        }
                        drawPath(rightFace, color = shade)

                        // Front block face
                        drawRect(
                            color = color,
                            topLeft = Offset(x, topY),
                            size = Size(w, blockHeight)
                        )
                    }

                    visibleBlocks.forEachIndexed { idx, blk ->
                        val topY = baseBottomY - (idx + 1) * blockHeight
                        drawBlock3D(blk.leftNorm, blk.widthNorm, topY, blk.color, blk.shadeColor)
                    }

                    // Active swinging block right above top of visible tower
                    val nextPal = TowerBlockPalette[stack.size % TowerBlockPalette.size]
                    val activeTopY = baseBottomY - (visibleBlocks.size + 1.4f) * blockHeight
                    drawBlock3D(movingLeft, movingWidth, activeTopY, nextPal.first, nextPal.second)
                }
            }
            if (unityExtraLifeAvailable) {
                Spacer(Modifier.height(10.dp))
                UnityGamePerkButton(
                    label = if (crashShieldActive) "Extra Life Shield Active" else "Extra Life (Full Width + Shield)",
                    usesRemaining = extraLifeUsesLeft,
                    isLoading = isLoadingLifeAd,
                    enabled = timeLeft > 0 && extraLifeUsesLeft > 0 && !crashShieldActive,
                    accentColor = IndigoAccent,
                    icon = Icons.Filled.Favorite,
                    testTag = "tower_unity_extra_life_button",
                    onClick = {
                        perkNotice = null
                        playUnityGameOnlyPerk(
                            activity = context.findActivity(),
                            settings = adMobSettings,
                            unifiedAdsManager = unifiedAdsManager,
                            placementTag = "games",
                            onLoadingChanged = { isLoadingLifeAd = it },
                            onGranted = {
                                movingWidth = GameOnlyPerkPolicy.applyTowerWidthRestore(movingWidth)
                                crashShieldActive = true
                                extraLifeUsesLeft = (extraLifeUsesLeft - 1).coerceAtLeast(0)
                                statusText = "Extra life shield active & full width restored!"
                                perkNotice = "Extra life unlocked (game perk only, no BCP)."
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
            resultHeadline = "Tower Complete!",
            resultDetail = "You scored $score points and reached a $bestHeight-floor 3D tower!",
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
