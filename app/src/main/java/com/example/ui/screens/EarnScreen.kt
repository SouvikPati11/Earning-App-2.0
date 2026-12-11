package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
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
    onPlaySpin: (verifiedAdClaimId: String?, preferredSegmentIndex: Int?, (Result<SpinSession>) -> Unit) -> Unit,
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
    val uriHandler = LocalUriHandler.current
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

    var scratchCooldownSec by remember { mutableLongStateOf(0L) }
    var spinCooldownSec by remember { mutableLongStateOf(0L) }
    var watchCooldownSec by remember { mutableLongStateOf(0L) }

    LaunchedEffect(adCooldowns, adCooldownConfig, serverClockOffsetMillis) {
        while (true) {
            val serverNow = System.currentTimeMillis() + serverClockOffsetMillis
            val scratchUntil = adCooldowns["scratch"]?.cooldownUntilMillis ?: 0L
            scratchCooldownSec = if (adCooldownConfig.scratchCooldownEnabled && scratchUntil > 0L) {
                (AdCooldownPolicy.remainingCooldownMillis(scratchUntil, serverNow) + 999L) / 1000L
            } else 0L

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

    val runWithOptionalAdGate: (
        requireAd: Boolean,
        onAbortedOrFailed: () -> Unit,
        onUnlocked: (String?) -> Unit
    ) -> Unit = { requireAd, onAbortedOrFailed, onUnlocked ->
        if (!requireAd) {
            onUnlocked(null)
        } else if (activity == null) {
            onShowMessage("Screen not ready to show ad.")
            onAbortedOrFailed()
        } else {
            unifiedAdsManager.showRewardedAd(
                activity = activity,
                userId = currentUserId,
                settings = adMobSettings,
                onEarnedReward = { _, _, claimId ->
                    onUnlocked(claimId)
                },
                onDismissedWithoutReward = {
                    onAdDismissedWithoutReward()
                    onAbortedOrFailed()
                },
                onFailedToShow = { msg ->
                    onAdFailedToShow(msg)
                    onAbortedOrFailed()
                }
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Arena3dPageHeroHeader(
                title = cmsPage.heading.ifBlank { "Earn BCP Points" },
                subtitle = cmsPage.description.ifBlank { "Check-in, Scratch, Spin & Watch Ads" },
                icon = Icons.Filled.AutoAwesome,
                badgeColor = GoldAccent
            )
            Spacer(Modifier.height(10.dp))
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

        // Single prominent Banner Ad at top above active Earn module (visible without scrolling)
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
                            runWithOptionalAdGate(requireAd, {}) { claimId ->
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
                    cooldownSecondsRemaining = scratchCooldownSec,
                    adCooldownConfig = adCooldownConfig,
                    config = cfg,
                    sessions = scratchSessions,
                    onReloadAd = { unifiedAdsManager.loadRewardedAd(adMobSettings, forceReload = true) },
                    onShowMessage = onShowMessage,
                    onVerifyAndClaimScratch = { onAdAborted, cb ->
                        if (scratchCooldownSec > 0L) {
                            onShowMessage("Wait ${AdCooldownPolicy.formatCooldownSeconds(scratchCooldownSec)}")
                            onAdAborted()
                        } else if (requireAd && adState !is AdLoadState.Ready) {
                            unifiedAdsManager.loadRewardedAd(adMobSettings, forceReload = true)
                            onShowMessage("Loading rewarded ad...")
                            onAdAborted()
                        } else {
                            runWithOptionalAdGate(requireAd, onAdAborted) { claimId ->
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
                    adCooldownConfig = adCooldownConfig,
                    config = cfg,
                    segments = spinSegments,
                    sessions = spinSessions,
                    onReloadAd = { unifiedAdsManager.loadRewardedAd(adMobSettings, forceReload = true) },
                    onShowMessage = onShowMessage,
                    onSpinCompletedVerifyAndCredit = { chosenSegIndex, onAdAborted, cb ->
                        if (spinCooldownSec > 0L) {
                            onShowMessage("Wait ${AdCooldownPolicy.formatCooldownSeconds(spinCooldownSec)}")
                            onAdAborted()
                        } else if (requireAd && adState !is AdLoadState.Ready) {
                            unifiedAdsManager.loadRewardedAd(adMobSettings, forceReload = true)
                            onShowMessage("Loading rewarded ad...")
                            onAdAborted()
                        } else {
                            runWithOptionalAdGate(requireAd, onAdAborted) { claimId ->
                                onPlaySpin(claimId, chosenSegIndex) { res ->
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
                    adCooldownConfig = adCooldownConfig,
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
                            onShowMessage("Wait ${AdCooldownPolicy.formatCooldownSeconds(watchCooldownSec)}")
                        } else if (activity == null) {
                            onShowMessage("Screen not ready to show ad.")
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
                SectionHeader(title = "Sponsored Campaigns")
            }
            items(campaigns, key = { it.id }) { cmp ->
                Arena3dCard(
                    cornerRadius = 18.dp,
                    elevation = 2.dp,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Text(
                        text = cmp.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (cmp.description.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = cmp.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (cmp.externalUrl.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Arena3dCompactButton(
                            text = "Open Link",
                            icon = Icons.AutoMirrored.Filled.OpenInNew,
                            onClick = {
                                runCatching { uriHandler.openUri(cmp.externalUrl.trim()) }
                                    .onFailure { onShowMessage("Unable to open link.") }
                            },
                            filled = false,
                            modifier = Modifier.testTag("campaign_open_${cmp.id}")
                        )
                    }
                }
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
        cornerRadius = 22.dp,
        elevation = 2.dp,
        accentColor = EmeraldPrimary,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Arena3dIconBadge(icon = Icons.Filled.CalendarToday, accent = EmeraldPrimary)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Daily Check-In", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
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
                        is AdLoadState.Loading -> "LOADING AD"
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

        Spacer(Modifier.height(14.dp))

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
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (completed) EmeraldPrimary else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        if (completed) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.weight(1f)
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
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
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

        Spacer(Modifier.height(14.dp))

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
            Spacer(Modifier.height(14.dp))
            Text("Recent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            checkins.take(4).forEach { rec ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("${rec.dateKey} • Day ${rec.streakDay}", style = MaterialTheme.typography.bodyMedium)
                    Text("+${rec.rewardBcp} BCP", style = MaterialTheme.typography.labelLarge, color = EmeraldPrimary, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private data class ScratchStroke(val points: List<Offset>)

@Composable
private fun ScratchCardModule(
    todayKey: String,
    featureEnabled: Boolean,
    isInFlight: Boolean,
    requireAd: Boolean,
    adState: AdLoadState,
    cooldownSecondsRemaining: Long,
    adCooldownConfig: AdCooldownConfigPayload,
    config: RewardConfig?,
    sessions: List<ScratchSession>,
    onReloadAd: () -> Unit,
    onShowMessage: (String) -> Unit,
    onVerifyAndClaimScratch: (onAdAborted: () -> Unit, (Result<ScratchSession>) -> Unit) -> Unit
) {
    val limit = (config?.dailyLimit ?: 3L).toInt()
    val totalLimit = (config?.perUserTotalLimit ?: 0L).toInt()
    val todayCount = sessions.count { it.dateKey == todayKey }
    val remainingToday = (limit - todayCount).coerceAtLeast(0)
    val lifetimeExhausted = totalLimit > 0 && sessions.size >= totalLimit
    val inCooldown = cooldownSecondsRemaining > 0L

    val canAttempt = featureEnabled && todayCount < limit && !lifetimeExhausted && !inCooldown
    val nextTierReward = AdCooldownPolicy.rewardBcpForAdNumber(
        adNumber = (todayCount + 1).toLong(),
        tiers = adCooldownConfig.scratchTiers,
        fallbackRewardBcp = config?.baseRewardBcp ?: 10L
    )

    val completedStrokes = remember { mutableStateListOf<ScratchStroke>() }
    val currentStroke = remember { mutableStateListOf<Offset>() }
    val scratchedCells = remember { mutableStateListOf<Int>() }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }
    var foilScratchedEnough by remember { mutableStateOf(false) }
    var adNeededRetry by remember { mutableStateOf(false) }
    var claimStarted by remember { mutableStateOf(false) }
    var revealedSession by remember { mutableStateOf<ScratchSession?>(null) }

    val totalGridCols = 8
    val totalGridRows = 4
    val requiredCells = 14 // ~44% scratched threshold

    val markPositionScratched: (Offset) -> Unit = { pos ->
        val w = cardSize.width.toFloat().coerceAtLeast(1f)
        val h = cardSize.height.toFloat().coerceAtLeast(1f)
        val col = ((pos.x / w) * totalGridCols).toInt().coerceIn(0, totalGridCols - 1)
        val row = ((pos.y / h) * totalGridRows).toInt().coerceIn(0, totalGridRows - 1)
        for (dc in -1..1) {
            for (dr in -1..1) {
                val c = (col + dc).coerceIn(0, totalGridCols - 1)
                val r = (row + dr).coerceIn(0, totalGridRows - 1)
                val cellId = r * totalGridCols + c
                if (cellId !in scratchedCells) {
                    scratchedCells.add(cellId)
                }
            }
        }
        if (scratchedCells.size >= requiredCells) {
            foilScratchedEnough = true
        }
    }

    val startClaimAfterScratch: () -> Unit = {
        if (!isInFlight && revealedSession == null && canAttempt && !claimStarted) {
            claimStarted = true
            adNeededRetry = false
            onVerifyAndClaimScratch(
                {
                    // Ad skipped, failed, or not ready -> NEVER credit; allow retry
                    claimStarted = false
                    adNeededRetry = true
                },
                { res ->
                    claimStarted = false
                    res.onSuccess { session ->
                        revealedSession = session
                        adNeededRetry = false
                    }.onFailure {
                        adNeededRetry = true
                    }
                }
            )
        }
    }

    LaunchedEffect(foilScratchedEnough) {
        if (foilScratchedEnough && revealedSession == null && !claimStarted && canAttempt) {
            if (!requireAd || adState is AdLoadState.Ready) {
                startClaimAfterScratch()
            } else {
                adNeededRetry = true
                onReloadAd()
            }
        }
    }

    val textMeasurer = rememberTextMeasurer()

    Arena3dCard(
        cornerRadius = 22.dp,
        elevation = 2.dp,
        accentColor = GoldDeepLight,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Arena3dIconBadge(icon = Icons.Filled.TouchApp, accent = GoldDeepLight)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Scratch Card", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    text = "Next prize: +$nextTierReward BCP",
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

        if (inCooldown) {
            Spacer(Modifier.height(10.dp))
            StatusPill(
                text = "NEXT SCRATCH IN ${AdCooldownPolicy.formatCooldownSeconds(cooldownSecondsRemaining)}",
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.testTag("scratch_cooldown_pill")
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

        Spacer(Modifier.height(14.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(186.dp)
                .onSizeChanged { cardSize = it }
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.linearGradient(colors = listOf(WalletNavyStart, WalletNavyMid))
                )
                .pointerInput(canAttempt, revealedSession, isInFlight, foilScratchedEnough) {
                    detectDragGestures(
                        onDragStart = { startOffset ->
                            if (canAttempt && revealedSession == null && !isInFlight) {
                                currentStroke.clear()
                                currentStroke.add(startOffset)
                                markPositionScratched(startOffset)
                            }
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            if (canAttempt && revealedSession == null && !isInFlight) {
                                currentStroke.add(change.position)
                                markPositionScratched(change.position)
                            }
                        },
                        onDragEnd = {
                            if (currentStroke.isNotEmpty()) {
                                completedStrokes.add(ScratchStroke(currentStroke.toList()))
                                currentStroke.clear()
                            }
                        },
                        onDragCancel = {
                            if (currentStroke.isNotEmpty()) {
                                completedStrokes.add(ScratchStroke(currentStroke.toList()))
                                currentStroke.clear()
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            // Underlying Revealed Card Layer
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(16.dp)
            ) {
                val reward = revealedSession?.rewardBcp
                Text(
                    text = when {
                        reward != null -> "+$reward BCP"
                        isInFlight -> "VERIFYING..."
                        foilScratchedEnough && requireAd -> "+$nextTierReward BCP UNLOCKED"
                        !canAttempt -> "LOCKED"
                        else -> "+$nextTierReward BCP"
                    },
                    style = if (reward != null) MaterialTheme.typography.displayLarge else MaterialTheme.typography.headlineMedium,
                    color = GoldAccent,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = when {
                        !featureEnabled -> "Paused by Admin"
                        reward != null -> "Added to BCP Wallet"
                        inCooldown -> "Wait ${AdCooldownPolicy.formatCooldownSeconds(cooldownSecondsRemaining)}"
                        lifetimeExhausted -> "Limit reached"
                        todayCount >= limit -> "Daily limit ($limit) reached"
                        foilScratchedEnough && requireAd -> "Watch rewarded ad to claim"
                        else -> "Scratch foil to reveal"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
            }

            // GPay-style Opaque Metallic Foil Canvas erased with BlendMode.Clear
            if (revealedSession == null && canAttempt && !foilScratchedEnough) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                ) {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(FoilSlateStart, FoilSlateMid, VaultTextLight, FoilSlateEnd)
                        )
                    )
                    // Subtle metallic diagonal sheen stripes
                    val stripeCount = 6
                    for (i in 0 until stripeCount) {
                        val x = size.width * (i / stripeCount.toFloat())
                        drawLine(
                            color = Color.White.copy(alpha = 0.09f),
                            start = Offset(x, 0f),
                            end = Offset(x + size.height * 0.45f, size.height),
                            strokeWidth = 24f
                        )
                    }

                    val prompt = textMeasurer.measure(
                        text = "SCRATCH HERE",
                        style = TextStyle(
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.5.sp
                        )
                    )
                    drawText(
                        textLayoutResult = prompt,
                        topLeft = Offset(
                            x = (size.width - prompt.size.width) / 2f,
                            y = (size.height - prompt.size.height) / 2f
                        )
                    )

                    val eraseStroke = Stroke(
                        width = 68f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                    completedStrokes.forEach { stroke ->
                        if (stroke.points.size == 1) {
                            drawCircle(
                                color = Color.Transparent,
                                radius = 34f,
                                center = stroke.points.first(),
                                blendMode = BlendMode.Clear
                            )
                        } else if (stroke.points.size > 1) {
                            val p = Path().apply {
                                moveTo(stroke.points.first().x, stroke.points.first().y)
                                stroke.points.drop(1).forEach { lineTo(it.x, it.y) }
                            }
                            drawPath(path = p, color = Color.Transparent, style = eraseStroke, blendMode = BlendMode.Clear)
                        }
                    }
                    if (currentStroke.size == 1) {
                        drawCircle(
                            color = Color.Transparent,
                            radius = 34f,
                            center = currentStroke.first(),
                            blendMode = BlendMode.Clear
                        )
                    } else if (currentStroke.size > 1) {
                        val p = Path().apply {
                            moveTo(currentStroke.first().x, currentStroke.first().y)
                            currentStroke.drop(1).forEach { lineTo(it.x, it.y) }
                        }
                        drawPath(path = p, color = Color.Transparent, style = eraseStroke, blendMode = BlendMode.Clear)
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Tactile3dButton(
            text = when {
                !featureEnabled -> "Paused by Admin"
                revealedSession != null -> "Next Scratch Card"
                inCooldown -> "Wait ${AdCooldownPolicy.formatCooldownSeconds(cooldownSecondsRemaining)}"
                lifetimeExhausted -> "Limit Reached"
                todayCount >= limit -> "Daily Limit Reached"
                isInFlight -> "Processing..."
                !foilScratchedEnough -> "Scratch Card Above"
                requireAd && adState is AdLoadState.Ready -> "Watch Ad & Claim +$nextTierReward BCP"
                requireAd && adState is AdLoadState.Loading -> "Loading Ad..."
                requireAd -> "Load Ad to Claim"
                else -> "Claim +$nextTierReward BCP"
            },
            onClick = {
                when {
                    revealedSession != null -> {
                        revealedSession = null
                        foilScratchedEnough = false
                        adNeededRetry = false
                        claimStarted = false
                        completedStrokes.clear()
                        currentStroke.clear()
                        scratchedCells.clear()
                    }
                    !foilScratchedEnough -> {
                        onShowMessage("Scratch the card above to reveal.")
                    }
                    requireAd && adState !is AdLoadState.Ready -> {
                        onReloadAd()
                        onShowMessage("Loading rewarded ad...")
                    }
                    else -> {
                        startClaimAfterScratch()
                    }
                }
            },
            enabled = !isInFlight && (revealedSession != null || canAttempt) && !(requireAd && foilScratchedEnough && revealedSession == null && adState is AdLoadState.Loading),
            isLoading = isInFlight || (requireAd && foilScratchedEnough && revealedSession == null && adState is AdLoadState.Loading),
            containerColor = GoldDeepLight,
            skirtColor = GoldSkirt,
            height = 48.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("scratch_action_button")
        )

        if (adNeededRetry && requireAd && revealedSession == null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Watch the full rewarded ad to credit BCP Points.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (sessions.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text("Recent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            sessions.take(4).forEach { s ->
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
    adCooldownConfig: AdCooldownConfigPayload,
    config: RewardConfig?,
    segments: List<SpinSegment>,
    sessions: List<SpinSession>,
    onReloadAd: () -> Unit,
    onShowMessage: (String) -> Unit,
    onSpinCompletedVerifyAndCredit: (
        chosenSegIndex: Int,
        onAdAborted: () -> Unit,
        (Result<SpinSession>) -> Unit
    ) -> Unit
) {
    val limit = (config?.dailyLimit ?: 3L).toInt()
    val totalLimit = (config?.perUserTotalLimit ?: 0L).toInt()
    val todayCount = sessions.count { it.dateKey == todayKey }
    val lifetimeExhausted = totalLimit > 0 && sessions.size >= totalLimit
    val inCooldown = cooldownSecondsRemaining > 0L
    val canSpin = featureEnabled && todayCount < limit && !lifetimeExhausted && !inCooldown && segments.isNotEmpty()

    val nextSpinTierBcp = AdCooldownPolicy.rewardBcpForAdNumber(
        adNumber = (todayCount + 1).toLong(),
        tiers = adCooldownConfig.spinTiers,
        fallbackRewardBcp = 0L
    )

    val motionEnabled = rememberMotionEnabled()
    var targetRotation by remember { mutableFloatStateOf(0f) }
    var isWheelAnimating by remember { mutableStateOf(false) }
    var pendingSpinSegmentIdx by remember { mutableIntStateOf(-1) }
    var lastResult by remember { mutableStateOf<SpinSession?>(null) }
    val textMeasurer = rememberTextMeasurer()

    val completeSpinAndGateAd: (Int) -> Unit = { idx ->
        if (idx in segments.indices) {
            onSpinCompletedVerifyAndCredit(
                idx,
                {
                    pendingSpinSegmentIdx = -1
                },
                { res ->
                    pendingSpinSegmentIdx = -1
                    res.onSuccess { session ->
                        lastResult = session
                    }
                }
            )
        } else {
            pendingSpinSegmentIdx = -1
        }
    }

    val animatedRotation by animateFloatAsState(
        targetValue = targetRotation,
        animationSpec = tween(
            durationMillis = if (motionEnabled) 2400 else 0,
            easing = FastOutSlowInEasing
        ),
        finishedListener = {
            if (isWheelAnimating) {
                isWheelAnimating = false
                val idx = pendingSpinSegmentIdx
                if (idx >= 0) {
                    completeSpinAndGateAd(idx)
                }
            }
        },
        label = "spin_wheel_rotation"
    )

    val busy = isInFlight || isWheelAnimating

    Arena3dCard(
        cornerRadius = 22.dp,
        elevation = 2.dp,
        accentColor = MaterialTheme.colorScheme.tertiary,
        contentPadding = PaddingValues(16.dp)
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
                    if (nextSpinTierBcp > 0L) {
                        Text(
                            text = "Tier reward: +$nextSpinTierBcp BCP",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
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
                modifier = Modifier.size(264.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val count = segments.size.coerceAtLeast(1)
                    val sweep = 360f / count
                    val outerRadius = size.minDimension / 2f
                    val wheelInset = 14f
                    val wheelRadius = outerRadius - wheelInset

                    drawCircle(
                        color = WalletNavyStart,
                        radius = outerRadius,
                        center = center
                    )

                    rotate(degrees = animatedRotation) {
                        segments.forEachIndexed { idx, seg ->
                            val wedgeColor = Color(seg.colorHex)
                            val startAngle = idx * sweep - 90f - sweep / 2f
                            drawArc(
                                color = wedgeColor,
                                startAngle = startAngle,
                                sweepAngle = sweep,
                                useCenter = true,
                                topLeft = Offset(wheelInset, wheelInset),
                                size = Size(wheelRadius * 2f, wheelRadius * 2f)
                            )
                            drawArc(
                                color = Color.White.copy(alpha = 0.25f),
                                startAngle = startAngle,
                                sweepAngle = sweep,
                                useCenter = true,
                                topLeft = Offset(wheelInset, wheelInset),
                                size = Size(wheelRadius * 2f, wheelRadius * 2f),
                                style = Stroke(width = 2f)
                            )

                            val midAngleRad = Math.toRadians((idx * sweep - 90f).toDouble())
                            val pegX = center.x + ((wheelRadius - 9f) * cos(midAngleRad)).toFloat()
                            val pegY = center.y + ((wheelRadius - 9f) * sin(midAngleRad)).toFloat()
                            drawCircle(color = Color.White, radius = 4.5f, center = Offset(pegX, pegY))

                            // Crisp, high-contrast BCP amount directly on each wheel segment
                            val labelInk = if (wedgeColor.luminance() > 0.52f) WalletNavyStart else Color.White
                            val labelText = if (nextSpinTierBcp > 0L) "+$nextSpinTierBcp" else "+${seg.rewardBcp}"
                            val measured = textMeasurer.measure(
                                text = labelText,
                                style = TextStyle(
                                    color = labelInk,
                                    fontSize = if (count > 8) 11.sp else 14.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            )
                            rotate(degrees = idx * sweep, pivot = center) {
                                drawText(
                                    textLayoutResult = measured,
                                    topLeft = Offset(
                                        x = center.x - measured.size.width / 2f,
                                        y = center.y - wheelRadius * 0.62f - measured.size.height / 2f
                                    )
                                )
                            }
                        }
                    }

                    drawCircle(
                        color = GoldAccent,
                        radius = wheelRadius,
                        center = center,
                        style = Stroke(width = 4f)
                    )
                    drawCircle(color = WalletNavyStart, radius = 30f, center = center)
                    drawCircle(color = GoldAccent, radius = 18f, center = center)
                }

                // Top Pointer Arrow pointing down at winning wedge (-90 deg)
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
                    drawPath(path, color = GoldAccent)
                }
            }

            AnimatedVisibility(visible = lastResult != null && !isWheelAnimating, enter = fadeIn() + scaleIn()) {
                lastResult?.let { res ->
                    StatusPill(
                        text = "WON +${res.rewardBcp} BCP",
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
                    isWheelAnimating -> "Spinning..."
                    isInFlight -> "Verifying..."
                    lifetimeExhausted -> "Limit Reached"
                    todayCount >= limit -> "Daily Limit Reached"
                    inCooldown -> "Wait ${AdCooldownPolicy.formatCooldownSeconds(cooldownSecondsRemaining)}"
                    requireAd && adState is AdLoadState.Loading -> "Loading Ad..."
                    requireAd && adState !is AdLoadState.Ready -> "Load Ad to Spin"
                    requireAd -> "Spin & Watch Ad"
                    else -> "Spin Wheel"
                },
                onClick = {
                    if (!busy && canSpin) {
                        if (requireAd && adState !is AdLoadState.Ready) {
                            onReloadAd()
                            onShowMessage("Loading rewarded ad...")
                        } else {
                            val chosenSeg = SpinWheelPolicy.selectWeightedSegment(
                                segments = segments,
                                fraction01 = kotlin.random.Random.nextDouble()
                            ).segment
                            val chosenIdx = segments.indexOfFirst { it.id == chosenSeg.id }
                                .takeIf { it >= 0 } ?: 0
                            lastResult = null
                            pendingSpinSegmentIdx = chosenIdx
                            if (motionEnabled) {
                                isWheelAnimating = true
                                targetRotation = SpinWheelPolicy.computeTargetSpinAngle(
                                    currentAngle = targetRotation,
                                    segmentIndex = chosenIdx,
                                    totalSegments = segments.size.coerceAtLeast(1)
                                )
                            } else {
                                targetRotation = SpinWheelPolicy.computeTargetSpinAngle(
                                    currentAngle = targetRotation,
                                    segmentIndex = chosenIdx,
                                    totalSegments = segments.size.coerceAtLeast(1)
                                )
                                completeSpinAndGateAd(chosenIdx)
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
        }
    }
}

@Composable
private fun WatchAdModule(
    todayKey: String,
    adsEnabled: Boolean,
    adMobSettings: AdMobSettingsPayload,
    adCooldownConfig: AdCooldownConfigPayload,
    adState: AdLoadState,
    adShowPhase: AdShowPhase,
    adVerificationState: AdRewardVerificationState,
    cooldownSecondsRemaining: Long,
    adRewards: List<AdRewardRecord>,
    onLoadAd: () -> Unit,
    onWatchAd: () -> Unit,
    onRetryVerification: () -> Unit
) {
    val watchRecords = adRewards.filter { it.featureKey.isBlank() || it.featureKey == "watch_ad" }
    val todayCount = watchRecords.count { it.dateKey == todayKey }
    val totalLimit = adMobSettings.perUserTotalAdLimit.toInt()
    val lifetimeExhausted = totalLimit > 0 && watchRecords.size >= totalLimit
    val isVerifying = adVerificationState is AdRewardVerificationState.Verifying
    val inCooldown = cooldownSecondsRemaining > 0L

    val nextTierReward = AdCooldownPolicy.rewardBcpForAdNumber(
        adNumber = (todayCount + 1).toLong(),
        tiers = adCooldownConfig.watchAdTiers,
        fallbackRewardBcp = adMobSettings.rewardBcpPerAd
    )

    Arena3dCard(
        cornerRadius = 22.dp,
        elevation = 2.dp,
        accentColor = MaterialTheme.colorScheme.primary,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Arena3dIconBadge(icon = Icons.Filled.OndemandVideo, accent = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Watch Rewarded Ad", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    text = "+$nextTierReward BCP per video",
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
                shape = RoundedCornerShape(12.dp),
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
                        text = "Next ad in ${AdCooldownPolicy.formatCooldownSeconds(cooldownSecondsRemaining)}",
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
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Verified, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Watch complete video to earn +$nextTierReward BCP",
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
                    adShowPhase is AdShowPhase.Skipped -> "Ad closed early — no reward credited."
                    adShowPhase is AdShowPhase.Failed -> "Ad error: ${adShowPhase.message}"
                    adState is AdLoadState.Idle -> "Tap Load Ad"
                    adState is AdLoadState.Loading -> "Loading ad..."
                    adState is AdLoadState.Ready -> "Ad ready (+$nextTierReward BCP)"
                    adState is AdLoadState.Failed -> "Ad unavailable"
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
                    !adsEnabled -> "Ads Paused"
                    lifetimeExhausted -> "Limit Reached"
                    todayCount >= adMobSettings.dailyAdLimit -> "Daily Limit Reached"
                    inCooldown -> "Wait ${AdCooldownPolicy.formatCooldownSeconds(cooldownSecondsRemaining)}"
                    isVerifying -> "Verifying..."
                    adShowPhase is AdShowPhase.Playing || adShowPhase is AdShowPhase.Loading -> "Playing Ad..."
                    adState is AdLoadState.Ready -> "Watch Video (+$nextTierReward BCP)"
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

        if (watchRecords.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text("Recent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            watchRecords.take(4).forEach { rec ->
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
