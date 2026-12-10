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
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.AdLoadState
import com.example.core.AdShowPhase
import com.example.core.ArenaBannerAdSlot
import com.example.core.UnifiedAdsManager
import com.example.data.model.AdCooldownConfigPayload
import com.example.data.model.AdCooldownRecord
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.AdRewardRecord
import com.example.data.model.AppConfigPayload
import com.example.data.model.Campaign
import com.example.data.model.CheckinConfigPayload
import com.example.data.model.CmsPageConfig
import com.example.data.model.DailyCheckinRecord
import com.example.data.model.RewardConfig
import com.example.data.model.ScratchConfigPayload
import com.example.data.model.ScratchSession
import com.example.data.model.SpinSegment
import com.example.data.model.SpinSession
import com.example.domain.AdCooldownPolicy
import com.example.domain.RewardEngineLogic
import com.example.domain.SpinWheelPolicy
import com.example.ui.auth.findActivity
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPageHeroHeader
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dSecondaryButton
import com.example.ui.components.ArenaFeedback
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatTimestamp
import com.example.ui.components.rememberMotionEnabled
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt
import com.example.ui.theme.FoilSlateEnd
import com.example.ui.theme.FoilSlateMid
import com.example.ui.theme.FoilSlateStart
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldDeepLight
import com.example.ui.theme.GoldSkirt
import com.example.ui.theme.IndigoSkirt
import com.example.ui.theme.VaultTextLight
import com.example.ui.theme.WalletNavyMid
import com.example.ui.theme.WalletNavyStart
import com.example.ui.viewmodel.AdRewardVerificationState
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
    currentUserId: String,
    todayKey: String,
    appConfig: AppConfigPayload,
    cmsPage: CmsPageConfig = CmsPageConfig(),
    rewardConfigs: Map<String, RewardConfig>,
    checkinConfig: CheckinConfigPayload = CheckinConfigPayload(),
    adCooldownConfig: AdCooldownConfigPayload = AdCooldownConfigPayload(),
    adCooldowns: Map<String, AdCooldownRecord> = emptyMap(),
    serverClockOffsetMillis: Long = 0L,
    checkins: List<DailyCheckinRecord>,
    scratchSessions: List<ScratchSession>,
    spinSessions: List<SpinSession>,
    adRewards: List<AdRewardRecord>,
    campaigns: List<Campaign>,
    adMobSettings: AdMobSettingsPayload,
    unifiedAdsManager: UnifiedAdsManager,
    scratchConfig: ScratchConfigPayload,
    spinSegments: List<SpinSegment>,
    adVerificationState: AdRewardVerificationState,
    inFlightActions: Set<String>,
    soundEnabled: Boolean,
    hapticsEnabled: Boolean,
    onClaimCheckin: (verifiedAdClaimId: String?) -> Unit,
    onPlayScratch: (verifiedAdClaimId: String?, (Result<ScratchSession>) -> Unit) -> Unit,
    onPlaySpin: (verifiedAdClaimId: String?, (Result<SpinSession>) -> Unit) -> Unit,
    onAdRewardEarned: (AdNetworkType, String, String) -> Unit,
    onAdDismissedWithoutReward: () -> Unit,
    onAdFailedToShow: (String) -> Unit,
    onRetryAdVerification: () -> Unit,
    onResetAdVerification: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    var selectedTab by remember(initialTab) { mutableStateOf(initialTab) }
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val adState by unifiedAdsManager.rewardedState.collectAsState()
    val adShowPhase by unifiedAdsManager.adShowPhase.collectAsState()

    val anyAdRequired = (rewardConfigs["daily_checkin"]?.requireRewardedAd == true) ||
        (rewardConfigs["scratch_card"]?.requireRewardedAd == true) ||
        (rewardConfigs["spin_wheel"]?.requireRewardedAd == true)

    LaunchedEffect(
        adMobSettings.rewardedNetwork,
        adMobSettings.rewardedUnitId,
        adMobSettings.admobTestMode,
        adMobSettings.unityGameId,
        adMobSettings.unityTestMode,
        adMobSettings.unityRewardedPlacement,
        appConfig.adsEnabled,
        adMobSettings.adsEnabled,
        anyAdRequired,
        selectedTab
    ) {
        if ((appConfig.adsEnabled && adMobSettings.adsEnabled) || anyAdRequired) {
            unifiedAdsManager.loadRewardedAd(adMobSettings)
        }
    }

    var spinCooldownSec by remember { mutableLongStateOf(0L) }
    var watchCooldownSec by remember { mutableLongStateOf(0L) }

    LaunchedEffect(adCooldowns, adCooldownConfig, serverClockOffsetMillis) {
        while (true) {
            val serverNow = System.currentTimeMillis() + serverClockOffsetMillis
            val spinUntil = adCooldowns["spin"]?.cooldownUntilMillis ?: 0L
            spinCooldownSec = if (adCooldownConfig.spinCooldownEnabled && spinUntil > 0L) {
                (AdCooldownPolicy.remainingCooldownMillis(spinUntil, serverNow) + 999L) / 1000L
            } else 0L

            val watchUntil = adCooldowns["watch_ad"]?.cooldownUntilMillis ?: 0L
            watchCooldownSec = if (adCooldownConfig.watchAdCooldownEnabled && watchUntil > 0L) {
                (AdCooldownPolicy.remainingCooldownMillis(watchUntil, serverNow) + 999L) / 1000L
            } else 0L

            delay(1000L)
        }
    }

    val adPlaybackBusy = adShowPhase is AdShowPhase.Loading || adShowPhase is AdShowPhase.Playing

    val runWithOptionalAdGate: (requireAd: Boolean, onUnlocked: (String?) -> Unit) -> Unit = { requireAd, onUnlocked ->
        if (!requireAd) {
            onUnlocked(null)
        } else if (activity == null) {
            onShowMessage("Screen not ready to show ad.")
        } else {
            unifiedAdsManager.showRewardedAd(
                activity = activity,
                userId = currentUserId,
                settings = adMobSettings,
                onEarnedReward = { _, _, claimId ->
                    onUnlocked(claimId)
                },
                onDismissedWithoutReward = onAdDismissedWithoutReward,
                onFailedToShow = onAdFailedToShow
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Arena3dPageHeroHeader(
                title = cmsPage.heading.ifBlank { "Earn BCP Points" },
                subtitle = cmsPage.description.ifBlank { "Check-in, Scratch, Spin & Watch Ads" },
                icon = Icons.Filled.AutoAwesome,
                badgeColor = GoldAccent
            )
            Spacer(Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EarnTab.entries) { tab ->
                    val tabIcon = when (tab) {
                        EarnTab.CHECKIN -> Icons.Filled.CalendarToday
                        EarnTab.SCRATCH -> Icons.Filled.TouchApp
                        EarnTab.SPIN -> Icons.Filled.AutoAwesome
                        EarnTab.WATCH_AD -> Icons.Filled.OndemandVideo
                    }
                    Arena3dPillTab(
                        selected = selectedTab == tab,
                        label = tab.label,
                        icon = tabIcon,
                        onClick = { selectedTab = tab },
                        modifier = Modifier.testTag("earn_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        when (selectedTab) {
            EarnTab.CHECKIN -> item {
                val cfg = rewardConfigs["daily_checkin"]
                val requireAd = cfg?.requireRewardedAd == true
                DailyCheckinModule(
                    todayKey = todayKey,
                    featureEnabled = appConfig.checkinEnabled && (cfg?.enabled ?: true),
                    isInFlight = ("checkin" in inFlightActions) || adPlaybackBusy,
                    requireAd = requireAd,
                    adState = adState,
                    config = cfg,
                    checkinConfig = checkinConfig,
                    checkins = checkins,
                    onReloadAd = { unifiedAdsManager.loadRewardedAd(adMobSettings, forceReload = true) },
                    onClaimCheckin = {
                        if (requireAd && adState !is AdLoadState.Ready) {
                            unifiedAdsManager.loadRewardedAd(adMobSettings, forceReload = true)
                            onShowMessage("Loading rewarded ad...")
                        } else {
                            runWithOptionalAdGate(requireAd) { claimId ->
                                ArenaFeedback.playTone(context, soundEnabled, ArenaFeedback.CueType.REWARD)
                                ArenaFeedback.vibrate(context, hapticsEnabled)
                                onClaimCheckin(claimId)
                            }
                        }
                    }
                )
            }

            EarnTab.SCRATCH -> item {
                val cfg = rewardConfigs["scratch_card"]
                val requireAd = cfg?.requireRewardedAd == true
                ScratchCardModule(
                    todayKey = todayKey,
                    featureEnabled = appConfig.scratchEnabled && (cfg?.enabled ?: true),
                    isInFlight = ("scratch" in inFlightActions) || adPlaybackBusy,
                    requireAd = requireAd,
                    adState = adState,
                    config = cfg,
                    scratchConfig = scratchConfig,
                    sessions = scratchSessions,
                    onReloadAd = { unifiedAdsManager.loadRewardedAd(adMobSettings, forceReload = true) },
                    onPlayScratch = { cb ->
                        if (requireAd && adState !is AdLoadState.Ready) {
                            unifiedAdsManager.loadRewardedAd(adMobSettings, forceReload = true)
                            onShowMessage("Loading rewarded ad...")
                        } else {
                            runWithOptionalAdGate(requireAd) { claimId ->
                                onPlayScratch(claimId) { res ->
                                    res.onSuccess {
                                        ArenaFeedback.playTone(context, soundEnabled, ArenaFeedback.CueType.REWARD)
                                        ArenaFeedback.vibrate(context, hapticsEnabled)
                                    }
                                    cb(res)
                                }
                            }
                        }
                    }
                )
            }

            EarnTab.SPIN -> item {
                val cfg = rewardConfigs["spin_wheel"]
                val requireAd = cfg?.requireRewardedAd == true
                SpinWheelModule(
                    todayKey = todayKey,
                    featureEnabled = appConfig.spinEnabled && (cfg?.enabled ?: true),
                    isInFlight = ("spin" in inFlightActions) || adPlaybackBusy,
                    requireAd = requireAd,
                    adState = adState,
                    cooldownSecondsRemaining = spinCooldownSec,
                    config = cfg,
                    segments = spinSegments,
                    sessions = spinSessions,
                    onReloadAd = { unifiedAdsManager.loadRewardedAd(adMobSettings, forceReload = true) },
                    onPlaySpin = { cb ->
                        if (spinCooldownSec > 0L) {
                            onShowMessage("Please wait ${AdCooldownPolicy.formatCooldownSeconds(spinCooldownSec)}.")
                        } else if (requireAd && adState !is AdLoadState.Ready) {
                            unifiedAdsManager.loadRewardedAd(adMobSettings, forceReload = true)
                            onShowMessage("Loading rewarded ad...")
                        } else {
                            runWithOptionalAdGate(requireAd) { claimId ->
                                onPlaySpin(claimId) { res ->
                                    res.onSuccess {
                                        ArenaFeedback.playTone(context, soundEnabled, ArenaFeedback.CueType.REWARD)
                                        ArenaFeedback.vibrate(context, hapticsEnabled)
                                    }
                                    cb(res)
                                }
                            }
                        }
                    }
                )
            }

            EarnTab.WATCH_AD -> item {
                WatchAdModule(
                    todayKey = todayKey,
                    adsEnabled = appConfig.adsEnabled && adMobSettings.adsEnabled,
                    adMobSettings = adMobSettings,
                    adState = adState,
                    adShowPhase = adShowPhase,
                    adVerificationState = adVerificationState,
                    cooldownSecondsRemaining = watchCooldownSec,
                    adRewards = adRewards,
                    onLoadAd = {
                        onResetAdVerification()
                        unifiedAdsManager.resetAdShowPhase()
                        unifiedAdsManager.loadRewardedAd(adMobSettings, forceReload = true)
                    },
                    onWatchAd = {
                        if (watchCooldownSec > 0L) {
                            onShowMessage("Cooldown active: wait ${AdCooldownPolicy.formatCooldownSeconds(watchCooldownSec)}.")
                        } else if (activity == null) {
                            onShowMessage("Unable to present ad without an active screen.")
                        } else {
                            onResetAdVerification()
                            unifiedAdsManager.showRewardedAd(
                                activity = activity,
                                userId = currentUserId,
                                settings = adMobSettings,
                                onEarnedReward = { network, resolvedUnit, claimId ->
                                    ArenaFeedback.playTone(context, soundEnabled, ArenaFeedback.CueType.REWARD)
                                    onAdRewardEarned(network, resolvedUnit, claimId)
                                },
                                onDismissedWithoutReward = onAdDismissedWithoutReward,
                                onFailedToShow = onAdFailedToShow
                            )
                        }
                    },
                    onRetryVerification = onRetryAdVerification
                )
            }
        }

        if (campaigns.isNotEmpty()) {
            item {
                SectionHeader(title = "Sponsored Campaigns", subtitle = "Student partner promotions")
            }
            items(campaigns, key = { it.id }) { cmp ->
                Arena3dCard(
                    cornerRadius = 18.dp,
                    elevation = 4.dp,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(cmp.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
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

        if (appConfig.adsEnabled && adMobSettings.adsEnabled && adMobSettings.bannerEnabled && adMobSettings.earnBannerEnabled) {
            item(key = "earn_banner_ad") {
                ArenaBannerAdSlot(
                    settings = adMobSettings,
                    unifiedAdsManager = unifiedAdsManager,
                    placementTag = "earn_banner",
                    modifier = Modifier.testTag("earn_banner_ad")
                )
            }
        }
    }
}

@Composable
private fun DailyCheckinModule(
    todayKey: String,
    featureEnabled: Boolean,
    isInFlight: Boolean,
    requireAd: Boolean,
    adState: AdLoadState,
    config: RewardConfig?,
    checkinConfig: CheckinConfigPayload,
    checkins: List<DailyCheckinRecord>,
    onReloadAd: () -> Unit,
    onClaimCheckin: () -> Unit
) {
    val claimedToday = checkins.any { it.dateKey == todayKey }
    val currentStreak = (checkins.firstOrNull()?.streakDay ?: 0L).toInt()
    val base = config?.baseRewardBcp ?: 20L
    val bonus = config?.streakBonusBcp ?: 5L
    val budget = config?.dailyBudgetBcp ?: 1000L

    var remainingMs by remember { mutableLongStateOf(millisUntilNextLocalMidnight()) }
    LaunchedEffect(claimedToday) {
        if (claimedToday) {
            while (true) {
                remainingMs = millisUntilNextLocalMidnight()
                delay(1000L)
            }
        }
    }

    Arena3dCard(
        cornerRadius = 24.dp,
        elevation = 8.dp,
        accentColor = EmeraldPrimary,
        contentPadding = PaddingValues(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Arena3dIconBadge(icon = Icons.Filled.CalendarToday, accent = EmeraldPrimary)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Daily Check-In", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("7-day streak bonus", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            StatusPill(
                text = "STREAK $currentStreak",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }

        if (requireAd && !claimedToday) {
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusPill(
                    text = when (adState) {
                        is AdLoadState.Ready -> "AD READY"
                        is AdLoadState.Loading -> "LOADING AD..."
                        is AdLoadState.Failed -> "AD FAILED"
                        else -> "AD REQUIRED"
                    },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
                if (adState is AdLoadState.Failed) {
                    Arena3dCompactButton(
                        text = "Retry Ad",
                        icon = Icons.Filled.Refresh,
                        onClick = onReloadAd,
                        filled = false
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            (1..7).forEach { day ->
                val dayReward = RewardEngineLogic.computeCheckinRewardForDay(
                    streakDay = day.toLong(),
                    configPayload = checkinConfig,
                    baseRewardBcp = base,
                    streakBonusBcp = bonus,
                    dailyBudgetBcp = budget
                )
                val completed = day <= (currentStreak % 7).let { if (it == 0 && currentStreak > 0 && claimedToday) 7 else it }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .shadow(if (completed) 5.dp else 1.dp, RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (completed) {
                                Brush.verticalGradient(listOf(EmeraldBright, EmeraldPrimary))
                            } else {
                                Brush.verticalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.surfaceVariant,
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                    )
                                )
                            }
                        )
                        .border(
                            1.dp,
                            if (completed) Color.White.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline,
                            RoundedCornerShape(14.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "D$day",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (completed) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "+$dayReward",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (completed) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = claimedToday, enter = fadeIn() + scaleIn()) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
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
                        text = "Next in ${formatCountdown(remainingMs)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Tactile3dButton(
            text = when {
                isInFlight -> "Processing..."
                !featureEnabled -> "Paused by Admin"
                claimedToday -> "Checked In Today"
                requireAd && adState is AdLoadState.Ready -> "Watch Ad & Claim"
                requireAd && adState is AdLoadState.Loading -> "Loading Ad..."
                requireAd -> "Load Ad to Claim"
                else -> "Claim Check-In"
            },
            icon = if (claimedToday) Icons.Filled.CheckCircle else Icons.Filled.CalendarToday,
            onClick = onClaimCheckin,
            enabled = !claimedToday && featureEnabled && !isInFlight && !(requireAd && adState is AdLoadState.Loading),
            isLoading = isInFlight || (requireAd && adState is AdLoadState.Loading),
            containerColor = EmeraldPrimary,
            skirtColor = EmeraldSkirt,
            height = 48.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("claim_checkin_button")
        )

        if (checkins.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text("Recent Check-Ins", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            checkins.take(5).forEach { rec ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("${rec.dateKey} (Day ${rec.streakDay})", style = MaterialTheme.typography.bodyMedium)
                    Text("+${rec.rewardBcp} BCP", style = MaterialTheme.typography.labelLarge, color = EmeraldPrimary, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ScratchCardModule(
    todayKey: String,
    featureEnabled: Boolean,
    isInFlight: Boolean,
    requireAd: Boolean,
    adState: AdLoadState,
    config: RewardConfig?,
    scratchConfig: ScratchConfigPayload,
    sessions: List<ScratchSession>,
    onReloadAd: () -> Unit,
    onPlayScratch: ((Result<ScratchSession>) -> Unit) -> Unit
) {
    val limit = (config?.dailyLimit ?: 3L).toInt()
    val totalLimit = (config?.perUserTotalLimit ?: 0L).toInt()
    val todayCount = sessions.count { it.dateKey == todayKey }
    val remainingToday = (limit - todayCount).coerceAtLeast(0)
    val lifetimeExhausted = totalLimit > 0 && sessions.size >= totalLimit
    val scratchPoints = remember { mutableStateListOf<Offset>() }
    var revealedSession by remember { mutableStateOf<ScratchSession?>(null) }
    var foilScratchedEnough by remember { mutableStateOf(false) }

    val canAttempt = featureEnabled && todayCount < limit && !lifetimeExhausted

    val triggerScratch: () -> Unit = {
        if (!isInFlight && revealedSession == null && canAttempt) {
            onPlayScratch { res ->
                res.onSuccess {
                    revealedSession = it
                    foilScratchedEnough = true
                }
            }
        }
    }

    Arena3dCard(
        cornerRadius = 24.dp,
        elevation = 8.dp,
        accentColor = GoldDeepLight,
        contentPadding = PaddingValues(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Arena3dIconBadge(icon = Icons.Filled.TouchApp, accent = GoldDeepLight)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Scratch Card", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    text = if (requireAd) "Watch ad to reveal prize" else "Swipe card or tap below",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatusPill(
                text = "$remainingToday LEFT",
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }

        if (requireAd && canAttempt && revealedSession == null && adState is AdLoadState.Failed) {
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusPill(
                    text = "AD UNAVAILABLE",
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                )
                Arena3dCompactButton(
                    text = "Retry Ad",
                    icon = Icons.Filled.Refresh,
                    onClick = onReloadAd,
                    filled = false
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(178.dp)
                .shadow(10.dp, RoundedCornerShape(22.dp))
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(WalletNavyStart, WalletNavyMid)
                    )
                )
                .border(1.5.dp, GoldAccent.copy(alpha = 0.78f), RoundedCornerShape(22.dp))
                .pointerInput(todayCount, limit, lifetimeExhausted, revealedSession, isInFlight, featureEnabled, requireAd) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        if (!requireAd && canAttempt && revealedSession == null && !isInFlight) {
                            scratchPoints.add(change.position)
                            if (scratchPoints.size >= 18) {
                                foilScratchedEnough = true
                                triggerScratch()
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val reward = revealedSession?.rewardBcp
                Text(
                    text = if (reward != null) "+$reward BCP" else if (isInFlight) "VERIFYING..." else "SCRATCH & WIN",
                    style = if (reward != null) MaterialTheme.typography.displayLarge else MaterialTheme.typography.headlineMedium,
                    color = GoldAccent,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = when {
                        !featureEnabled -> "Paused by Admin"
                        reward != null -> "Added to BCP Wallet"
                        lifetimeExhausted -> "Limit reached"
                        todayCount >= limit -> "Daily limit ($limit) reached"
                        requireAd -> "Tap below to watch ad"
                        else -> "$todayCount / $limit used today"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White
                )
            }

            if (revealedSession == null && canAttempt && !requireAd) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(
                        brush = Brush.linearGradient(
                            listOf(FoilSlateStart, FoilSlateMid, VaultTextLight, FoilSlateEnd)
                        ),
                        alpha = (1f - (scratchPoints.size / 20f)).coerceIn(0.14f, 0.92f)
                    )
                    scratchPoints.forEach { pt ->
                        drawCircle(
                            color = EmeraldBright.copy(alpha = 0.45f),
                            radius = 36f,
                            center = pt
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Tactile3dButton(
            text = when {
                !featureEnabled -> "Paused by Admin"
                revealedSession != null -> "Next Scratch Card"
                lifetimeExhausted -> "Limit Reached"
                todayCount >= limit -> "Daily Limit Reached"
                isInFlight -> "Processing..."
                requireAd && adState is AdLoadState.Ready -> "Watch Ad & Scratch"
                requireAd && adState is AdLoadState.Loading -> "Loading Ad..."
                requireAd -> "Load Ad to Scratch"
                scratchConfig.revealBeforeClaim && !foilScratchedEnough -> "Reveal Card"
                else -> "Claim Reward"
            },
            onClick = {
                if (revealedSession != null) {
                    revealedSession = null
                    foilScratchedEnough = false
                    scratchPoints.clear()
                } else {
                    triggerScratch()
                }
            },
            enabled = !isInFlight && (revealedSession != null || canAttempt) && !(requireAd && revealedSession == null && adState is AdLoadState.Loading),
            isLoading = isInFlight || (requireAd && revealedSession == null && adState is AdLoadState.Loading),
            containerColor = GoldDeepLight,
            skirtColor = GoldSkirt,
            height = 48.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("scratch_action_button")
        )

        val weighted = scratchConfig.weightedPrizes.filter { it.enabled }
        if (weighted.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("Prizes", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(weighted, key = { it.id.ifBlank { "${it.rewardBcp}" } }) { opt ->
                    StatusPill(
                        text = "+${opt.rewardBcp} BCP",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        if (sessions.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text("Scratch History", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            sessions.take(5).forEach { s ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(formatTimestamp(s.createdAt), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("+${s.rewardBcp} BCP", style = MaterialTheme.typography.labelLarge, color = EmeraldPrimary, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SpinWheelModule(
    todayKey: String,
    featureEnabled: Boolean,
    isInFlight: Boolean,
    requireAd: Boolean,
    adState: AdLoadState,
    cooldownSecondsRemaining: Long,
    config: RewardConfig?,
    segments: List<SpinSegment>,
    sessions: List<SpinSession>,
    onReloadAd: () -> Unit,
    onPlaySpin: ((Result<SpinSession>) -> Unit) -> Unit
) {
    val limit = (config?.dailyLimit ?: 3L).toInt()
    val totalLimit = (config?.perUserTotalLimit ?: 0L).toInt()
    val todayCount = sessions.count { it.dateKey == todayKey }
    val lifetimeExhausted = totalLimit > 0 && sessions.size >= totalLimit
    val inCooldown = cooldownSecondsRemaining > 0L
    val canSpin = featureEnabled && todayCount < limit && !lifetimeExhausted && !inCooldown

    val motionEnabled = rememberMotionEnabled()
    var targetRotation by remember { mutableFloatStateOf(0f) }
    var isWheelAnimating by remember { mutableStateOf(false) }
    var lastResult by remember { mutableStateOf<SpinSession?>(null) }
    val textMeasurer = rememberTextMeasurer()

    val animatedRotation by animateFloatAsState(
        targetValue = targetRotation,
        animationSpec = tween(
            durationMillis = if (motionEnabled) 2400 else 0,
            easing = FastOutSlowInEasing
        ),
        finishedListener = { isWheelAnimating = false },
        label = "spin_wheel_rotation"
    )

    val busy = isInFlight || isWheelAnimating

    Arena3dCard(
        cornerRadius = 24.dp,
        elevation = 8.dp,
        accentColor = MaterialTheme.colorScheme.tertiary,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Arena3dIconBadge(icon = Icons.Filled.AutoAwesome, accent = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Spin Wheel", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (requireAd) "Watch ad to spin" else "Spin for instant BCP Points",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusPill(
                    text = "$todayCount / $limit",
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }

            if (requireAd && canSpin && adState is AdLoadState.Failed) {
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        text = "AD UNAVAILABLE",
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Arena3dCompactButton(
                        text = "Retry Ad",
                        icon = Icons.Filled.Refresh,
                        onClick = onReloadAd,
                        filled = false
                    )
                }
            }

            if (inCooldown) {
                Spacer(Modifier.height(10.dp))
                StatusPill(
                    text = "NEXT SPIN IN ${AdCooldownPolicy.formatCooldownSeconds(cooldownSecondsRemaining)}",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.testTag("spin_cooldown_pill")
                )
            }

            Spacer(Modifier.height(18.dp))

            Box(
                modifier = Modifier.size(258.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val count = segments.size.coerceAtLeast(1)
                    val sweep = 360f / count
                    val outerRadius = size.minDimension / 2f
                    val wheelInset = 16f
                    val wheelRadius = outerRadius - wheelInset

                    drawCircle(
                        color = WalletNavyStart.copy(alpha = 0.25f),
                        radius = outerRadius,
                        center = Offset(center.x, center.y + 8f)
                    )
                    drawCircle(
                        brush = Brush.linearGradient(listOf(GoldAccent, WalletNavyStart, GoldAccent)),
                        radius = outerRadius,
                        center = center
                    )

                    rotate(degrees = animatedRotation) {
                        segments.forEachIndexed { idx, seg ->
                            val startAngle = idx * sweep - 90f - sweep / 2f
                            drawArc(
                                color = Color(seg.colorHex),
                                startAngle = startAngle,
                                sweepAngle = sweep,
                                useCenter = true,
                                topLeft = Offset(wheelInset, wheelInset),
                                size = Size(wheelRadius * 2f, wheelRadius * 2f)
                            )
                            drawArc(
                                color = Color.White.copy(alpha = 0.28f),
                                startAngle = startAngle,
                                sweepAngle = sweep,
                                useCenter = true,
                                topLeft = Offset(wheelInset, wheelInset),
                                size = Size(wheelRadius * 2f, wheelRadius * 2f),
                                style = Stroke(width = 2f)
                            )

                            val midAngleRad = Math.toRadians((idx * sweep - 90f).toDouble())
                            val pegX = center.x + ((wheelRadius - 10f) * cos(midAngleRad)).toFloat()
                            val pegY = center.y + ((wheelRadius - 10f) * sin(midAngleRad)).toFloat()
                            drawCircle(color = Color.White, radius = 5.5f, center = Offset(pegX, pegY))

                            // Draw BCP point label centered inside each wedge
                            val labelText = seg.label.ifBlank { "${seg.rewardBcp} BCP" }
                            val measured = textMeasurer.measure(
                                text = labelText,
                                style = TextStyle(
                                    color = Color.White,
                                    fontSize = if (count > 6) 10.sp else 12.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            )
                            rotate(degrees = idx * sweep, pivot = center) {
                                drawText(
                                    textLayoutResult = measured,
                                    topLeft = Offset(
                                        x = center.x - measured.size.width / 2f,
                                        y = center.y - wheelRadius * 0.64f - measured.size.height / 2f
                                    )
                                )
                            }
                        }
                    }

                    drawCircle(
                        color = Color.White.copy(alpha = 0.28f),
                        radius = wheelRadius,
                        center = center,
                        style = Stroke(width = 4f)
                    )
                    drawCircle(color = WalletNavyStart, radius = 34f, center = center)
                    drawCircle(
                        brush = Brush.radialGradient(listOf(Color.White, GoldAccent)),
                        radius = 24f,
                        center = center
                    )
                }

                // Top Pointer Arrow pointing down at center (-90 deg)
                Canvas(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .size(28.dp)
                ) {
                    val path = Path().apply {
                        moveTo(size.width / 2f, size.height)
                        lineTo(0f, 0f)
                        lineTo(size.width, 0f)
                        close()
                    }
                    drawPath(path, color = GoldAccent)
                }
            }

            AnimatedVisibility(visible = lastResult != null && !isWheelAnimating, enter = fadeIn() + scaleIn()) {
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

            Tactile3dButton(
                text = when {
                    !featureEnabled -> "Paused by Admin"
                    busy -> "Spinning..."
                    lifetimeExhausted -> "Limit Reached"
                    todayCount >= limit -> "Daily Limit Reached"
                    inCooldown -> "Wait ${AdCooldownPolicy.formatCooldownSeconds(cooldownSecondsRemaining)}"
                    requireAd && adState is AdLoadState.Ready -> "Watch Ad & Spin"
                    requireAd && adState is AdLoadState.Loading -> "Loading Ad..."
                    requireAd -> "Load Ad to Spin"
                    else -> "Spin Wheel"
                },
                onClick = {
                    if (!busy && canSpin) {
                        onPlaySpin { res ->
                            res.onSuccess { session ->
                                lastResult = session
                                val idx = session.segmentIndex.toInt().takeIf { it in segments.indices }
                                    ?: segments.indexOfFirst { it.label == session.segmentLabel }.coerceAtLeast(0)
                                if (motionEnabled) isWheelAnimating = true
                                targetRotation = SpinWheelPolicy.computeTargetSpinAngle(
                                    currentAngle = targetRotation,
                                    segmentIndex = idx,
                                    totalSegments = segments.size.coerceAtLeast(1)
                                )
                            }
                        }
                    }
                },
                enabled = !busy && canSpin && !(requireAd && adState is AdLoadState.Loading),
                isLoading = busy || (requireAd && adState is AdLoadState.Loading),
                containerColor = MaterialTheme.colorScheme.tertiary,
                skirtColor = IndigoSkirt,
                height = 48.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("spin_wheel_button")
            )

            Spacer(Modifier.height(14.dp))
            Text("Prizes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.Start))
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
                        Text("${seg.label} (+${seg.rewardBcp} BCP)", style = MaterialTheme.typography.bodyMedium)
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
    adsEnabled: Boolean,
    adMobSettings: AdMobSettingsPayload,
    adState: AdLoadState,
    adShowPhase: AdShowPhase,
    adVerificationState: AdRewardVerificationState,
    cooldownSecondsRemaining: Long,
    adRewards: List<AdRewardRecord>,
    onLoadAd: () -> Unit,
    onWatchAd: () -> Unit,
    onRetryVerification: () -> Unit
) {
    val todayCount = adRewards.count { it.dateKey == todayKey }
    val totalLimit = adMobSettings.perUserTotalAdLimit.toInt()
    val lifetimeExhausted = totalLimit > 0 && adRewards.size >= totalLimit
    val isVerifying = adVerificationState is AdRewardVerificationState.Verifying
    val inCooldown = cooldownSecondsRemaining > 0L

    Arena3dCard(
        cornerRadius = 24.dp,
        elevation = 8.dp,
        accentColor = MaterialTheme.colorScheme.primary,
        contentPadding = PaddingValues(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Arena3dIconBadge(icon = Icons.Filled.OndemandVideo, accent = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Watch Rewarded Ad", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    text = "${adMobSettings.rewardedNetworkEnum().label} • +${adMobSettings.rewardBcpPerAd} BCP Points",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            StatusPill(
                text = "$todayCount / ${adMobSettings.dailyAdLimit}",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }

        Spacer(Modifier.height(12.dp))

        if (inCooldown) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("watch_ad_cooldown_banner")
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Next ad unlocks in ${AdCooldownPolicy.formatCooldownSeconds(cooldownSecondsRemaining)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Verified, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Watch the full ad to receive +${adMobSettings.rewardBcpPerAd} BCP Points.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        when (adVerificationState) {
            AdRewardVerificationState.Idle -> {
                val statusLabel = when {
                    adShowPhase is AdShowPhase.Loading -> "Preparing ad..."
                    adShowPhase is AdShowPhase.Playing -> "Playing ad..."
                    adShowPhase is AdShowPhase.Skipped -> "Ad closed early. Watch fully to earn."
                    adShowPhase is AdShowPhase.Failed -> "Ad error: ${adShowPhase.message}"
                    adState is AdLoadState.Idle -> "Tap Load Ad to begin."
                    adState is AdLoadState.Loading -> "Loading rewarded ad..."
                    adState is AdLoadState.Ready -> "Ad ready (+${adMobSettings.rewardBcpPerAd} BCP)"
                    adState is AdLoadState.Failed -> "Ad unavailable (${adState.reason})."
                    else -> "Ready"
                }
                Text(statusLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AdRewardVerificationState.Verifying -> {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("ad_verifying_banner")
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Verifying reward...", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            is AdRewardVerificationState.Credited -> {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("ad_credited_banner")
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = EmeraldPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "+${adVerificationState.amountBcp} BCP credited!",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
            is AdRewardVerificationState.Incomplete -> {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("ad_incomplete_banner")
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                        Spacer(Modifier.width(8.dp))
                        Text(adVerificationState.reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
            }
            is AdRewardVerificationState.Failed -> {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("ad_failed_banner")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Verification failed: ${adVerificationState.reason}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Arena3dSecondaryButton(
                            text = "Retry Verification",
                            icon = Icons.Filled.Refresh,
                            onClick = onRetryVerification,
                            accentColor = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("retry_ad_verification_button")
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        val adBusy = isVerifying || adState is AdLoadState.Loading || adShowPhase is AdShowPhase.Loading || adShowPhase is AdShowPhase.Playing
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Tactile3dButton(
                text = when {
                    !adsEnabled -> "Ads Paused by Admin"
                    lifetimeExhausted -> "Limit Reached"
                    todayCount >= adMobSettings.dailyAdLimit -> "Daily Limit Reached"
                    inCooldown -> "Wait ${AdCooldownPolicy.formatCooldownSeconds(cooldownSecondsRemaining)}"
                    isVerifying -> "Verifying..."
                    adShowPhase is AdShowPhase.Playing || adShowPhase is AdShowPhase.Loading -> "Playing Ad..."
                    adState is AdLoadState.Ready -> "Watch Video (+${adMobSettings.rewardBcpPerAd} BCP)"
                    adState is AdLoadState.Loading -> "Loading Ad..."
                    adState is AdLoadState.Failed -> "Reload Ad"
                    else -> "Load Ad"
                },
                onClick = if (adState is AdLoadState.Ready) onWatchAd else onLoadAd,
                enabled = adsEnabled && !lifetimeExhausted && todayCount < adMobSettings.dailyAdLimit && !inCooldown && !adBusy,
                isLoading = adBusy,
                containerColor = MaterialTheme.colorScheme.primary,
                skirtColor = BrandBlueSkirt,
                height = 48.dp,
                modifier = Modifier
                    .weight(1f)
                    .testTag("watch_ad_button")
            )
            if (adState is AdLoadState.Failed || adState is AdLoadState.Idle) {
                Arena3dCompactButton(
                    text = "Reload",
                    icon = Icons.Filled.Refresh,
                    onClick = onLoadAd,
                    filled = false
                )
            }
        }

        if (adRewards.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text("Ad Reward History", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            adRewards.take(5).forEach { rec ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("${rec.dateKey} • ${rec.adNetwork}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("+${rec.rewardBcp} BCP", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
