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
import androidx.compose.material.icons.filled.AddAlarm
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

private data class ArrowHitMark(val nx: Float, val ny: Float, val pts: Int)

@Composable
fun ArcheryWorldTourScreen(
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
    var shotsTaken by remember(sessionId) { mutableIntStateOf(0) }
    var bullseyes by remember(sessionId) { mutableIntStateOf(0) }
    var windX by remember(sessionId) { mutableFloatStateOf(0.02f) }
    var targetPhase by remember(sessionId) { mutableFloatStateOf(0f) }
    var lastHitLabel by remember(sessionId) { mutableStateOf("Tap target to shoot arrows!") }
    var arrowHits by remember(sessionId) { mutableStateOf(emptyList<ArrowHitMark>()) }
    var showCompletionPopup by remember(sessionId) { mutableStateOf(false) }
    var continueUsesLeft by remember(sessionId) { mutableIntStateOf(1) }
    var isLoadingContinueAd by remember(sessionId) { mutableStateOf(false) }
    var perkNotice by remember(sessionId) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val unityContinueAvailable = GameOnlyPerkPolicy.isUnityPerkAvailable(
        adsGloballyEnabled = adsGloballyEnabled,
        settings = adMobSettings,
        placementKey = "games"
    )

    val resetRound: () -> Unit = {
        sessionId = UUID.randomUUID().toString().take(12)
    }

    LaunchedEffect(sessionId, isLoadingContinueAd, showCompletionPopup) {
        if (isLoadingContinueAd || showCompletionPopup) return@LaunchedEffect
        while (timeLeft > 0) {
            delay(1000L)
            if (isLoadingContinueAd || showCompletionPopup) break
            timeLeft -= 1
            if (timeLeft % 5 == 0 && timeLeft > 0) {
                windX = (Random.nextFloat() - 0.5f) * 0.08f
            }
        }
        if (timeLeft <= 0 && !isLoadingContinueAd) {
            showCompletionPopup = true
        }
    }

    LaunchedEffect(sessionId, timeLeft > 0, isLoadingContinueAd) {
        while (timeLeft > 0 && !isLoadingContinueAd) {
            targetPhase += 0.055f
            delay(16L)
        }
    }

    val targetCenterXNorm = 0.5f + sin(targetPhase) * 0.24f
    val targetCenterYNorm = 0.44f + sin(targetPhase * 0.65f) * 0.11f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MiniGameTopHeader(
            title = rule.title,
            subtitle = "Hit the moving target rings before 60s runs out",
            accentColor = EmeraldPrimary,
            timeLeftSeconds = timeLeft,
            hasTimeLimit = true,
            isPaused = isLoadingContinueAd,
            scoreText = "Score: $score",
            onExit = onExit
        )

        Arena3dCard(
            cornerRadius = 24.dp,
            elevation = 6.dp,
            accentColor = EmeraldPrimary,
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
                val windText = String.format(Locale.US, "Wind: %+.1f", windX * 25f)
                StatusPill(
                    text = windText,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
                StatusPill(
                    text = "Arrows: $shotsTaken • Bullseyes: $bullseyes",
                    containerColor = EmeraldPrimary.copy(alpha = 0.14f),
                    contentColor = EmeraldPrimary
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = lastHitLabel,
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
                        detectTapGestures { offset ->
                            if (timeLeft <= 0) return@detectTapGestures
                            val nx = (offset.x / size.width.toFloat()) + windX * 0.45f
                            val ny = (offset.y / size.height.toFloat())
                            val tx = 0.5f + sin(targetPhase) * 0.24f
                            val ty = 0.44f + sin(targetPhase * 0.65f) * 0.11f
                            val maxRadiusNorm = 0.20f
                            val dist = hypot((nx - tx).toDouble(), ((ny - ty) * (size.height.toFloat() / size.width.toFloat())).toDouble()).toFloat()
                            val hitPts = when {
                                dist <= maxRadiusNorm * 0.22f -> 100
                                dist <= maxRadiusNorm * 0.48f -> 60
                                dist <= maxRadiusNorm * 0.74f -> 30
                                dist <= maxRadiusNorm -> 15
                                else -> 0
                            }
                            shotsTaken += 1
                            if (hitPts == 100) bullseyes += 1
                            score += hitPts
                            lastHitLabel = when (hitPts) {
                                100 -> "BULLSEYE! +100 pts"
                                60 -> "Inner Gold! +60 pts"
                                30 -> "Blue Ring! +30 pts"
                                15 -> "Outer Ring! +15 pts"
                                else -> "Missed! Watch the wind & motion"
                            }
                            arrowHits = (arrowHits + ArrowHitMark(nx - tx, ny - ty, hitPts)).takeLast(6)
                        }
                    }
                    .testTag("archery_range_canvas")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Sky & turf gradient
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFF0F2942), Color(0xFF1A4B6E), Color(0xFF1F6E43))
                        )
                    )
                    // Horizon turf
                    drawRect(
                        color = Color(0xFF165734),
                        topLeft = Offset(0f, size.height * 0.68f),
                        size = androidx.compose.ui.geometry.Size(size.width, size.height * 0.32f)
                    )

                    val cx = size.width * targetCenterXNorm
                    val cy = size.height * targetCenterYNorm
                    val radius = size.width * 0.20f

                    // Target stand
                    drawLine(
                        color = Color(0xFF8D6E63),
                        start = Offset(cx, cy + radius * 0.85f),
                        end = Offset(cx - radius * 0.35f, size.height * 0.86f),
                        strokeWidth = 10f
                    )
                    drawLine(
                        color = Color(0xFF8D6E63),
                        start = Offset(cx, cy + radius * 0.85f),
                        end = Offset(cx + radius * 0.35f, size.height * 0.86f),
                        strokeWidth = 10f
                    )

                    // Concentric 3D rings
                    drawCircle(color = Color.Black.copy(alpha = 0.22f), radius = radius * 1.06f, center = Offset(cx + 6f, cy + 8f))
                    drawCircle(color = Color.White, radius = radius, center = Offset(cx, cy))
                    drawCircle(color = Color(0xFF2563EB), radius = radius * 0.74f, center = Offset(cx, cy))
                    drawCircle(color = Color(0xFFEF4444), radius = radius * 0.48f, center = Offset(cx, cy))
                    drawCircle(color = GoldAccent, radius = radius * 0.22f, center = Offset(cx, cy))
                    drawCircle(color = Color(0xFF1E293B), radius = radius, center = Offset(cx, cy), style = Stroke(width = 3f))

                    // Recent stuck arrows relative to target
                    arrowHits.forEach { hit ->
                        val ax = cx + hit.nx * size.width
                        val ay = cy + hit.ny * size.height
                        drawLine(
                            color = Color(0xFFE2E8F0),
                            start = Offset(ax, ay),
                            end = Offset(ax + 18f, ay - 26f),
                            strokeWidth = 4f
                        )
                        drawCircle(
                            color = if (hit.pts > 0) EmeraldPrimary else CoralDanger,
                            radius = 6f,
                            center = Offset(ax, ay)
                        )
                    }
                }
            }
            if (unityContinueAvailable) {
                Spacer(Modifier.height(10.dp))
                UnityGamePerkButton(
                    label = "+15s Continue & Calm Wind",
                    usesRemaining = continueUsesLeft,
                    isLoading = isLoadingContinueAd,
                    enabled = timeLeft > 0 && continueUsesLeft > 0,
                    accentColor = EmeraldPrimary,
                    icon = Icons.Filled.AddAlarm,
                    testTag = "archery_unity_continue_button",
                    onClick = {
                        perkNotice = null
                        playUnityGameOnlyPerk(
                            activity = context.findActivity(),
                            settings = adMobSettings,
                            unifiedAdsManager = unifiedAdsManager,
                            placementTag = "games",
                            onLoadingChanged = { isLoadingContinueAd = it },
                            onGranted = {
                                timeLeft = GameOnlyPerkPolicy.applyExtraContinueTime(timeLeft, bonusSeconds = 15)
                                windX = 0f
                                continueUsesLeft = (continueUsesLeft - 1).coerceAtLeast(0)
                                lastHitLabel = "+15s bonus & calm wind unlocked!"
                                perkNotice = "Continue time added (game perk only, no BCP)."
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
            resultDetail = "You scored $score points across $shotsTaken arrows ($bullseyes bullseyes).",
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
