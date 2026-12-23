package com.example.ui.games

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.AdLoadState
import com.example.core.UnifiedAdsManager
import com.example.core.findActivity
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.MiniGameRule
import com.example.data.remote.BackendClientProvider
import com.example.data.repository.EarningRepository
import com.example.domain.AdRewardFlowPolicy
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.RewardedAdClaimDialog
import com.example.ui.components.StatusPill
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldDeepLight
import com.example.ui.theme.GoldSkirt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

private fun formatTimerMmSs(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return if (mins > 0) {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    } else {
        "${safe}s"
    }
}

@Composable
fun MiniGameTopHeader(
    title: String,
    subtitle: String,
    accentColor: Color,
    timeLeftSeconds: Int?,
    hasTimeLimit: Boolean,
    scoreText: String,
    totalTimeSeconds: Int? = null,
    isPaused: Boolean = false,
    onExit: () -> Unit
) {
    BackHandler { onExit() }

    val safeTimeLeft = (timeLeftSeconds ?: 0).coerceAtLeast(0)
    val safeTotal = (totalTimeSeconds ?: safeTimeLeft.coerceAtLeast(1)).coerceAtLeast(1)
    val rawProgress = if (hasTimeLimit) (safeTimeLeft.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f) else 1f
    val animatedProgress by animateFloatAsState(targetValue = rawProgress, label = "game_timer_progress")
    val targetTimerColor = when {
        !hasTimeLimit -> accentColor
        isPaused -> MaterialTheme.colorScheme.onSurfaceVariant
        safeTimeLeft <= 5 -> CoralDanger
        safeTimeLeft <= 15 -> GoldDeepLight
        else -> EmeraldPrimary
    }
    val timerColor by animateColorAsState(targetValue = targetTimerColor, label = "game_timer_color")

    Arena3dCard(
        cornerRadius = 20.dp,
        elevation = 4.dp,
        accentColor = accentColor,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Arena3dCompactButton(
                text = "Exit",
                onClick = onExit,
                filled = false,
                containerColor = CoralDanger,
                modifier = Modifier.testTag("minigame_exit_button")
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (hasTimeLimit) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = timerColor.copy(alpha = 0.14f),
                    modifier = Modifier.testTag("minigame_timer_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(26.dp)) {
                            CircularProgressIndicator(
                                progress = { animatedProgress },
                                modifier = Modifier.size(26.dp),
                                color = timerColor,
                                trackColor = timerColor.copy(alpha = 0.22f),
                                strokeWidth = 3.dp,
                                strokeCap = StrokeCap.Round
                            )
                            Icon(
                                imageVector = if (isPaused) Icons.Filled.PauseCircle else Icons.Filled.Timer,
                                contentDescription = if (isPaused) "Timer paused" else "Time remaining",
                                tint = timerColor,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Column {
                            Text(
                                text = if (isPaused) "PAUSED" else "TIME LEFT",
                                style = MaterialTheme.typography.labelSmall,
                                color = timerColor,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = formatTimerMmSs(safeTimeLeft),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                color = timerColor
                            )
                        }
                    }
                }
            } else {
                StatusPill(
                    text = "No Time Limit",
                    containerColor = accentColor.copy(alpha = 0.14f),
                    contentColor = accentColor,
                    modifier = Modifier.testTag("minigame_timer_pill")
                )
            }

            Spacer(Modifier.weight(1f))

            StatusPill(
                text = scoreText,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.testTag("minigame_score_pill")
            )
        }

        if (hasTimeLimit) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = timerColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                strokeCap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun GameCompletionRewardPopup(
    rule: MiniGameRule,
    sessionId: String,
    resultHeadline: String,
    resultDetail: String,
    currentUserId: String,
    availableBalanceBcp: Long? = null,
    diamondReward: Long = 0L,
    creditedDiamonds: Long? = null,
    backendConfigured: Boolean = BackendClientProvider.isConfigured(),
    adsGloballyEnabled: Boolean,
    adMobSettings: AdMobSettingsPayload,
    unifiedAdsManager: UnifiedAdsManager?,
    placementKey: String = "games",
    playAgainLoading: Boolean = false,
    onClaimReward: (sessionId: String, verifiedAdClaimId: String?, network: AdNetworkType, onDone: (Result<Long>) -> Unit) -> Unit,
    onPlayAgain: () -> Unit,
    onExitToGames: () -> Unit
) {
    val context = LocalContext.current
    var claimedBcp by remember(sessionId) { mutableStateOf<Long?>(null) }
    var isClaiming by remember(sessionId) { mutableStateOf(false) }
    var isShowingAd by remember(sessionId) { mutableStateOf(false) }
    var statusNotice by remember(sessionId) { mutableStateOf<String?>(null) }
    var pendingVerifyClaimId by remember(sessionId) { mutableStateOf<String?>(null) }
    var pendingVerifyNetwork by remember(sessionId) { mutableStateOf(AdNetworkType.ADMOB) }
    var pendingVerifyAttempt by remember(sessionId) { mutableIntStateOf(0) }

    val rewardBcp = rule.rewardBcp.coerceAtLeast(0L)
    val adsReady = adsGloballyEnabled && unifiedAdsManager != null
    val idleStateFlow = remember { MutableStateFlow<AdLoadState>(AdLoadState.Idle) }
    val adLoadState by (unifiedAdsManager?.rewardedState ?: idleStateFlow).collectAsState()

    LaunchedEffect(sessionId, adsReady, rule.rewardedAdEnabled, placementKey) {
        if (adsReady && rule.rewardedAdEnabled) {
            unifiedAdsManager?.loadRewardedAd(adMobSettings, placementTag = placementKey)
        }
    }
    LaunchedEffect(pendingVerifyClaimId, pendingVerifyAttempt) {
        val claimId = pendingVerifyClaimId
        if (!claimId.isNullOrBlank() && claimedBcp == null && !isClaiming) {
            val nextDelay = AdRewardFlowPolicy.pendingSsvRetryDelayMs(pendingVerifyAttempt)
            if (nextDelay != null) {
                delay(nextDelay)
                if (pendingVerifyClaimId == claimId && claimedBcp == null && !isClaiming) {
                    isClaiming = true
                    onClaimReward(sessionId, claimId, pendingVerifyNetwork) { res ->
                        isClaiming = false
                        res.onSuccess { credited ->
                            pendingVerifyClaimId = null
                            pendingVerifyAttempt = 0
                            claimedBcp = credited
                            statusNotice = null
                        }.onFailure { err ->
                            if (err is EarningRepository.AdRewardVerificationPendingException) {
                                statusNotice = err.message
                                pendingVerifyAttempt += 1
                            } else {
                                pendingVerifyClaimId = null
                                pendingVerifyAttempt = 0
                                statusNotice = err.localizedMessage ?: "Verification failed. 0 BCP awarded."
                            }
                        }
                    }
                }
            } else {
                pendingVerifyClaimId = null
                pendingVerifyAttempt = 0
                statusNotice = "Verification is still pending from ${pendingVerifyNetwork.name}. Please retry shortly."
            }
        }
    }
    DisposableEffect(sessionId) {
        onDispose { unifiedAdsManager?.cancelPendingRewardedShow() }
    }

    val isCredited = claimedBcp != null
    val pendingRetry = !pendingVerifyClaimId.isNullOrBlank()
    val shownDiamonds = AdRewardFlowPolicy.resolveDialogDiamondAmount(
        configuredDiamonds = if (rewardBcp > 0L) diamondReward else 0L,
        creditedDiamonds = creditedDiamonds,
        isCredited = isCredited
    )

    val primaryText = when {
        isCredited || rewardBcp <= 0L -> if (playAgainLoading) "Loading Ad..." else "Play Again"
        !rule.rewardedAdEnabled -> if (isClaiming) "Verifying..." else "Get +$rewardBcp BCP"
        isClaiming || pendingRetry -> "Verifying Reward..."
        isShowingAd -> "Showing Ad..."
        else -> "Watch Ad (+$rewardBcp BCP)"
    }

    val primaryTag = when {
        isCredited || rewardBcp <= 0L -> "minigame_play_again_button"
        !rule.rewardedAdEnabled -> "minigame_direct_claim_button"
        else -> "minigame_watch_ad_claim_button"
    }

    val primaryIcon = when {
        isCredited || rewardBcp <= 0L -> Icons.Filled.Replay
        !rule.rewardedAdEnabled -> Icons.Filled.CheckCircle
        else -> Icons.Filled.OndemandVideo
    }

    RewardedAdClaimDialog(
        title = if (isCredited) "Reward Credited!" else resultHeadline,
        subtitle = rule.title,
        rewardBcp = claimedBcp ?: rewardBcp,
        rewardDiamonds = shownDiamonds,
        availableBalanceBcp = availableBalanceBcp,
        description = if (isCredited) {
            AdRewardFlowPolicy.formatDualCreditMessage(
                "Reward Successful!",
                claimedBcp ?: rewardBcp,
                shownDiamonds
            )
        } else {
            resultDetail
        },
        icon = if (isCredited) Icons.Filled.CheckCircle else Icons.Filled.EmojiEvents,
        accentColor = if (isCredited) EmeraldPrimary else GoldDeepLight,
        primaryButtonText = primaryText,
        primaryButtonTag = primaryTag,
        primaryButtonEnabled = when {
            isCredited || rewardBcp <= 0L -> !playAgainLoading
            !rule.rewardedAdEnabled -> !isClaiming
            else -> !isClaiming && !pendingRetry && !isShowingAd && adsReady
        },
        primaryButtonLoading = isClaiming || pendingRetry || isShowingAd || playAgainLoading,
        primaryButtonColor = when {
            isCredited || rewardBcp <= 0L -> MaterialTheme.colorScheme.primary
            !rule.rewardedAdEnabled -> EmeraldPrimary
            else -> GoldDeepLight
        },
        primaryButtonSkirt = when {
            isCredited || rewardBcp <= 0L -> BrandBlueSkirt
            !rule.rewardedAdEnabled -> EmeraldSkirt
            else -> GoldSkirt
        },
        primaryButtonIcon = primaryIcon,
        secondaryButtonText = if (!isCredited && rewardBcp > 0L) "Skip & Back to Lobby" else "Back to Games Lobby",
        secondaryButtonTag = "minigame_back_lobby_button",
        secondaryButtonEnabled = !isClaiming && !isShowingAd && !playAgainLoading,
        isCredited = isCredited,
        creditedText = "CREDITED TO WALLET",
        creditedTag = "minigame_claimed_pill",
        adLoadState = adLoadState,
        adsReady = adsReady,
        requireAdStatus = rule.rewardedAdEnabled && rewardBcp > 0L,
        notice = statusNotice ?: if (!isCredited && rewardBcp > 0L && !backendConfigured) AdRewardFlowPolicy.BACKEND_NOT_CONFIGURED_MESSAGE else null,
        onPrimaryClick = {
            when {
                isCredited || rewardBcp <= 0L -> onPlayAgain()
                !rule.rewardedAdEnabled -> {
                    if (isClaiming || claimedBcp != null) return@RewardedAdClaimDialog
                    if (!backendConfigured) {
                        statusNotice = AdRewardFlowPolicy.BACKEND_NOT_CONFIGURED_MESSAGE
                        return@RewardedAdClaimDialog
                    }
                    isClaiming = true
                    statusNotice = null
                    onClaimReward(sessionId, null, AdNetworkType.ADMOB) { res ->
                        isClaiming = false
                        res.onSuccess { credited -> claimedBcp = credited }
                            .onFailure { statusNotice = it.localizedMessage ?: "Failed to claim." }
                    }
                }
                pendingRetry -> Unit
                else -> {
                    if (isClaiming || isShowingAd || claimedBcp != null) return@RewardedAdClaimDialog
                    if (!backendConfigured) {
                        statusNotice = AdRewardFlowPolicy.BACKEND_NOT_CONFIGURED_MESSAGE
                        return@RewardedAdClaimDialog
                    }
                    val act = context.findActivity()
                    if (act == null || unifiedAdsManager == null) {
                        statusNotice = "Ad player unavailable right now. 0 BCP awarded."
                        return@RewardedAdClaimDialog
                    }
                    isShowingAd = true
                    statusNotice = null
                    unifiedAdsManager.showRewardedAd(
                        activity = act,
                        userId = currentUserId,
                        settings = adMobSettings,
                        placementTag = placementKey,
                        isCashRewardPlacement = true,
                        onEarnedReward = { network, _, claimId ->
                            isShowingAd = false
                            isClaiming = true
                            onClaimReward(sessionId, claimId, network) { res ->
                                isClaiming = false
                                res.onSuccess { credited ->
                                    pendingVerifyClaimId = null
                                    pendingVerifyAttempt = 0
                                    claimedBcp = credited
                                    statusNotice = null
                                }.onFailure { err ->
                                    if (err is EarningRepository.AdRewardVerificationPendingException) {
                                        pendingVerifyClaimId = claimId
                                        pendingVerifyNetwork = network
                                        pendingVerifyAttempt = 0
                                        statusNotice = err.message
                                    } else {
                                        statusNotice = err.localizedMessage ?: "Verification failed. 0 BCP awarded."
                                    }
                                }
                            }
                        },
                        onDismissedWithoutReward = {
                            isShowingAd = false
                            statusNotice = "Ad closed early — 0 BCP awarded. Watch full ad to earn reward."
                        },
                        onFailedToShow = { msg ->
                            isShowingAd = false
                            statusNotice = "$msg (0 BCP awarded)"
                        }
                    )
                }
            }
        },
        onSecondaryClick = onExitToGames,
        onDismissRequest = { if (!isClaiming && !isShowingAd) onExitToGames() }
    )
}
