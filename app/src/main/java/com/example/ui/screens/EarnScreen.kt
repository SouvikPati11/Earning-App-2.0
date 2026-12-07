package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.AdLoadState
import com.example.core.AdMobManager
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdRewardRecord
import com.example.data.model.Campaign
import com.example.data.model.DailyCheckinRecord
import com.example.data.model.RewardConfig
import com.example.data.model.ScratchSession
import com.example.data.model.SpinSegment
import com.example.data.model.SpinSession
import com.example.ui.auth.findActivity
import com.example.ui.components.AdMobBannerBar
import com.example.ui.components.ArenaFeedback
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatTimestamp
import com.example.ui.components.rememberMotionEnabled
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

enum class EarnTab(val label: String) {
    CHECKIN("Check-In"),
    SCRATCH("Scratch"),
    SPIN("Spin Wheel"),
    WATCH_AD("Watch Ad")
}

internal fun millisUntilNextLocalMidnight(nowMillis: Long = System.currentTimeMillis()): Long {
    val cal = Calendar.getInstance().apply {
        timeInMillis = nowMillis
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return (cal.timeInMillis - nowMillis).coerceAtLeast(0L)
}

internal fun formatCountdown(millis: Long): String {
    val totalSec = (millis / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02dh %02dm %02ds", hrs, mins, secs)
}

@Composable
fun EarnScreen(
    initialTab: EarnTab = EarnTab.CHECKIN,
    todayKey: String,
    rewardConfigs: Map<String, RewardConfig>,
    checkins: List<DailyCheckinRecord>,
    scratchSessions: List<ScratchSession>,
    spinSessions: List<SpinSession>,
    adRewards: List<AdRewardRecord>,
    campaigns: List<Campaign>,
    adMobSettings: AdMobSettingsPayload,
    adMobManager: AdMobManager,
    spinSegments: List<SpinSegment>,
    soundEnabled: Boolean,
    hapticsEnabled: Boolean,
    onClaimCheckin: () -> Unit,
    onPlayScratch: ((Result<ScratchSession>) -> Unit) -> Unit,
    onPlaySpin: ((Result<SpinSession>) -> Unit) -> Unit,
    onAdRewardEarned: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val adState by adMobManager.rewardedState.collectAsState()

    LaunchedEffect(adMobSettings.rewardedUnitId) {
        if (adMobSettings.adsEnabled) {
            adMobManager.loadRewardedAd(adMobSettings.rewardedUnitId)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            SectionHeader(
                title = "Earn BCP",
                subtitle = "Daily streaks, scratch cards, transparent spin & rewarded video"
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EarnTab.entries) { tab ->
                    FilterChip(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        label = { Text(tab.label) },
                        modifier = Modifier.testTag("earn_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        when (selectedTab) {
            EarnTab.CHECKIN -> item {
                DailyCheckinModule(
                    todayKey = todayKey,
                    config = rewardConfigs["daily_checkin"],
                    checkins = checkins,
                    onClaimCheckin = {
                        ArenaFeedback.playTone(context, soundEnabled, ArenaFeedback.CueType.REWARD)
                        ArenaFeedback.vibrate(context, hapticsEnabled)
                        onClaimCheckin()
                    }
                )
            }

            EarnTab.SCRATCH -> item {
                ScratchCardModule(
                    todayKey = todayKey,
                    config = rewardConfigs["scratch_card"],
                    sessions = scratchSessions,
                    onPlayScratch = { cb ->
                        onPlayScratch { res ->
                            res.onSuccess {
                                ArenaFeedback.playTone(context, soundEnabled, ArenaFeedback.CueType.REWARD)
                                ArenaFeedback.vibrate(context, hapticsEnabled)
                            }
                            cb(res)
                        }
                    }
                )
            }

            EarnTab.SPIN -> item {
                SpinWheelModule(
                    todayKey = todayKey,
                    config = rewardConfigs["spin_wheel"],
                    segments = spinSegments,
                    sessions = spinSessions,
                    onPlaySpin = { cb ->
                        onPlaySpin { res ->
                            res.onSuccess {
                                ArenaFeedback.playTone(context, soundEnabled, ArenaFeedback.CueType.REWARD)
                                ArenaFeedback.vibrate(context, hapticsEnabled)
                            }
                            cb(res)
                        }
                    }
                )
            }

            EarnTab.WATCH_AD -> item {
                WatchAdModule(
                    todayKey = todayKey,
                    adMobSettings = adMobSettings,
                    adState = adState,
                    adRewards = adRewards,
                    onLoadAd = { adMobManager.loadRewardedAd(adMobSettings.rewardedUnitId) },
                    onWatchAd = {
                        if (activity == null) {
                            onShowMessage("Unable to present ad without an active screen.")
                        } else {
                            val resolvedUnit = adMobManager.resolveRewardedUnitId(adMobSettings.rewardedUnitId)
                            adMobManager.showRewardedAd(
                                activity = activity,
                                configuredUnitId = adMobSettings.rewardedUnitId,
                                onEarnedReward = {
                                    ArenaFeedback.playTone(context, soundEnabled, ArenaFeedback.CueType.REWARD)
                                    onAdRewardEarned(resolvedUnit)
                                },
                                onDismissedWithoutReward = { onShowMessage("Ad closed before completion; no reward granted.") },
                                onFailedToShow = { msg -> onShowMessage(msg) }
                            )
                        }
                    }
                )
            }
        }

        if (campaigns.isNotEmpty()) {
            item {
                SectionHeader(title = "Sponsored Campaigns", subtitle = "Independently funded partner promotions")
            }
            items(campaigns, key = { it.id }) { cmp ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(cmp.title, style = MaterialTheme.typography.titleMedium)
                            StatusPill(
                                text = "+${cmp.rewardPerUserBcp} BCP",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Sponsor: ${cmp.sponsorName} • ${cmp.description}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item {
            AdMobBannerBar(
                unitId = adMobManager.resolveBannerUnitId(adMobSettings.bannerUnitId),
                enabled = adMobSettings.adsEnabled && adMobSettings.bannerEnabled
            )
        }
    }
}

@Composable
private fun DailyCheckinModule(
    todayKey: String,
    config: RewardConfig?,
    checkins: List<DailyCheckinRecord>,
    onClaimCheckin: () -> Unit
) {
    val claimedToday = checkins.any { it.dateKey == todayKey }
    val currentStreak = (checkins.firstOrNull()?.streakDay ?: 0L).toInt()
    val base = config?.baseRewardBcp ?: 20L
    val bonus = config?.streakBonusBcp ?: 5L

    var remainingMs by remember { mutableLongStateOf(millisUntilNextLocalMidnight()) }
    LaunchedEffect(claimedToday) {
        if (claimedToday) {
            while (true) {
                remainingMs = millisUntilNextLocalMidnight()
                delay(1000L)
            }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CalendarToday, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Daily Check-In Streak", style = MaterialTheme.typography.titleLarge)
                    Text("7-day consecutive bonus ladder", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPill(
                    text = "STREAK: $currentStreak DAYS",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                (1..7).forEach { day ->
                    val dayReward = base + (day - 1) * bonus
                    val completed = day <= (currentStreak % 7).let { if (it == 0 && currentStreak > 0 && claimedToday) 7 else it }
                    Surface(
                        color = if (completed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("D$day", style = MaterialTheme.typography.labelSmall)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "+$dayReward",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (completed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = claimedToday, enter = fadeIn() + scaleIn()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Next check-in unlocks in ${formatCountdown(remainingMs)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Button(
                onClick = onClaimCheckin,
                enabled = !claimedToday && (config?.enabled ?: true),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("claim_checkin_button")
            ) {
                if (claimedToday) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Checked In Today ($todayKey)")
                } else {
                    Text("Claim Today's Check-In Bonus", fontWeight = FontWeight.Bold)
                }
            }

            if (checkins.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text("Recent Check-Ins", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                checkins.take(5).forEach { rec ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${rec.dateKey} (Day ${rec.streakDay})", style = MaterialTheme.typography.bodyMedium)
                        Text("+${rec.rewardBcp} BCP", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScratchCardModule(
    todayKey: String,
    config: RewardConfig?,
    sessions: List<ScratchSession>,
    onPlayScratch: ((Result<ScratchSession>) -> Unit) -> Unit
) {
    val limit = (config?.dailyLimit ?: 3L).toInt()
    val todayCount = sessions.count { it.dateKey == todayKey }
    val scratchPoints = remember { mutableStateListOf<Offset>() }
    var revealedSession by remember { mutableStateOf<ScratchSession?>(null) }
    var isClaiming by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.TouchApp, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Interactive Scratch Card", style = MaterialTheme.typography.titleLarge)
                    Text("Free daily attempts • No paid scratches", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPill(
                    text = "$todayCount / $limit TODAY",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            Spacer(Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF102446), Color(0xFF0A382B))
                        )
                    )
                    .border(1.5.dp, Color(0xFFF5B700).copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                    .pointerInput(todayCount, limit, revealedSession) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            if (todayCount < limit && revealedSession == null && !isClaiming) {
                                scratchPoints.add(change.position)
                                if (scratchPoints.size >= 22) {
                                    isClaiming = true
                                    onPlayScratch { res ->
                                        isClaiming = false
                                        res.onSuccess { revealedSession = it }
                                    }
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val reward = revealedSession?.rewardBcp
                    Text(
                        text = if (reward != null) "+$reward BCP" else "SCRATCH HERE",
                        style = MaterialTheme.typography.displayLarge,
                        color = Color(0xFFF5B700)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = when {
                            reward != null -> "Credited to your BCP Wallet!"
                            todayCount >= limit -> "Daily scratch limit reached."
                            else -> "Swipe finger across foil to reveal"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White
                    )
                }

                if (revealedSession == null && todayCount < limit) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRect(
                            brush = Brush.linearGradient(
                                listOf(Color(0xFF475569), Color(0xFF64748B), Color(0xFF334155))
                            ),
                            alpha = (1f - (scratchPoints.size / 24f)).coerceIn(0.15f, 0.94f)
                        )
                        scratchPoints.forEach { pt ->
                            drawCircle(
                                color = Color(0xFF00D084).copy(alpha = 0.45f),
                                radius = 34f,
                                center = pt
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Button(
                onClick = {
                    if (revealedSession != null) {
                        revealedSession = null
                        scratchPoints.clear()
                    } else if (todayCount < limit && !isClaiming) {
                        isClaiming = true
                        onPlayScratch { res ->
                            isClaiming = false
                            res.onSuccess { revealedSession = it }
                        }
                    }
                },
                enabled = !isClaiming && (revealedSession != null || (todayCount < limit && (config?.enabled ?: true))),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("scratch_action_button")
            ) {
                Text(
                    text = when {
                        revealedSession != null -> "Prepare Next Scratch Card"
                        todayCount >= limit -> "Daily Limit Reached"
                        isClaiming -> "Revealing Reward..."
                        else -> "Instant Reveal Scratch Card"
                    },
                    fontWeight = FontWeight.Bold
                )
            }

            if (sessions.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("Scratch History", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                sessions.take(5).forEach { s ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(formatTimestamp(s.createdAt), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("+${s.rewardBcp} BCP", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun SpinWheelModule(
    todayKey: String,
    config: RewardConfig?,
    segments: List<SpinSegment>,
    sessions: List<SpinSession>,
    onPlaySpin: ((Result<SpinSession>) -> Unit) -> Unit
) {
    val limit = (config?.dailyLimit ?: 3L).toInt()
    val todayCount = sessions.count { it.dateKey == todayKey }
    val motionEnabled = rememberMotionEnabled()
    var targetRotation by remember { mutableFloatStateOf(0f) }
    var isSpinning by remember { mutableStateOf(false) }
    var lastResult by remember { mutableStateOf<SpinSession?>(null) }

    val animatedRotation by animateFloatAsState(
        targetValue = targetRotation,
        animationSpec = tween(
            durationMillis = if (motionEnabled) 2200 else 0,
            easing = FastOutSlowInEasing
        ),
        label = "spin_wheel_rotation"
    )

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Lucky Spin Wheel", style = MaterialTheme.typography.titleLarge)
                    Text("Free daily spins • Disclosed odds", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPill(
                    text = "$todayCount / $limit TODAY",
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }

            Spacer(Modifier.height(18.dp))

            Box(
                modifier = Modifier.size(230.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val sweep = 360f / segments.size.coerceAtLeast(1)
                    val radius = size.minDimension / 2f
                    rotate(degrees = animatedRotation) {
                        segments.forEachIndexed { idx, seg ->
                            drawArc(
                                color = Color(seg.colorHex),
                                startAngle = idx * sweep - 90f,
                                sweepAngle = sweep,
                                useCenter = true,
                                topLeft = Offset.Zero,
                                size = Size(radius * 2f, radius * 2f)
                            )
                            val midAngleRad = Math.toRadians((idx * sweep - 90f + sweep / 2f).toDouble())
                            val dotX = center.x + (radius * 0.65f * cos(midAngleRad)).toFloat()
                            val dotY = center.y + (radius * 0.65f * sin(midAngleRad)).toFloat()
                            drawCircle(color = Color.White, radius = 6f, center = Offset(dotX, dotY))
                        }
                    }
                    drawCircle(color = Color(0xFF0F172A), radius = 34f, center = center)
                    drawCircle(color = Color(0xFFF5B700), radius = 24f, center = center)
                }

                Canvas(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .size(26.dp)
                ) {
                    val path = Path().apply {
                        moveTo(size.width / 2f, size.height)
                        lineTo(0f, 0f)
                        lineTo(size.width, 0f)
                        close()
                    }
                    drawPath(path, color = Color(0xFFF5B700))
                }
            }

            AnimatedVisibility(visible = lastResult != null, enter = fadeIn() + scaleIn()) {
                lastResult?.let { res ->
                    StatusPill(
                        text = "LANDED: ${res.segmentLabel} (+${res.rewardBcp} BCP)",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Button(
                onClick = {
                    if (!isSpinning && todayCount < limit) {
                        isSpinning = true
                        onPlaySpin { res ->
                            isSpinning = false
                            res.onSuccess { session ->
                                lastResult = session
                                val idx = segments.indexOfFirst { it.label == session.segmentLabel }.coerceAtLeast(0)
                                val sweep = 360f / segments.size.coerceAtLeast(1)
                                targetRotation += 1440f + (360f - (idx * sweep + sweep / 2f))
                            }
                        }
                    }
                },
                enabled = !isSpinning && todayCount < limit && (config?.enabled ?: true),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("spin_wheel_button")
            ) {
                Text(
                    text = when {
                        isSpinning -> "Spinning..."
                        todayCount >= limit -> "Daily Spin Limit Reached"
                        else -> "Spin Wheel Now"
                    },
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(14.dp))
            Text("Disclosed Reward Probabilities", style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.Start))
            Spacer(Modifier.height(6.dp))
            segments.forEach { seg ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(Color(seg.colorHex)))
                        Spacer(Modifier.width(8.dp))
                        Text(seg.label, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("${seg.probabilityPercent}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun WatchAdModule(
    todayKey: String,
    adMobSettings: AdMobSettingsPayload,
    adState: AdLoadState,
    adRewards: List<AdRewardRecord>,
    onLoadAd: () -> Unit,
    onWatchAd: () -> Unit
) {
    val todayCount = adRewards.count { it.dateKey == todayKey }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.OndemandVideo, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Watch Rewarded Ad", style = MaterialTheme.typography.titleLarge)
                    Text("Google AdMob • +${adMobSettings.rewardBcpPerAd} Non-Cashable BCP", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPill(
                    text = "$todayCount / ${adMobSettings.dailyAdLimit}",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Spacer(Modifier.height(12.dp))

            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Verified, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Policy Notice: AdMob rewarded ads grant non-transferable, non-cashable in-app BCP for entertainment only and are never eligible for withdrawal.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            val statusLabel = when (adState) {
                AdLoadState.Idle -> "Tap Load Ad to prepare rewarded video."
                AdLoadState.Loading -> "Loading Google AdMob rewarded video..."
                AdLoadState.Ready -> "Rewarded Ad ready to watch!"
                is AdLoadState.Failed -> "Ad unavailable right now (${adState.reason}). Tap below to retry."
            }
            Text(statusLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = if (adState is AdLoadState.Ready) onWatchAd else onLoadAd,
                enabled = adMobSettings.adsEnabled && todayCount < adMobSettings.dailyAdLimit && adState !is AdLoadState.Loading,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("watch_ad_button")
            ) {
                Text(
                    text = when {
                        !adMobSettings.adsEnabled -> "Ads Paused by Admin"
                        todayCount >= adMobSettings.dailyAdLimit -> "Daily Ad Limit Reached"
                        adState is AdLoadState.Ready -> "Watch Video (+${adMobSettings.rewardBcpPerAd} In-App BCP)"
                        adState is AdLoadState.Loading -> "Loading Ad..."
                        adState is AdLoadState.Failed -> "Retry Loading Ad"
                        else -> "Load Rewarded Ad"
                    },
                    fontWeight = FontWeight.Bold
                )
            }

            if (adRewards.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("Ad Reward History", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                adRewards.take(5).forEach { rec ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${rec.dateKey} • Non-Cashable", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("+${rec.rewardBcp} BCP", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }
        }
    }
}
