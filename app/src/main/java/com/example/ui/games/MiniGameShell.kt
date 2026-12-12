package com.example.ui.games

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dDialog
import com.example.ui.components.Arena3dSecondaryButton
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldDeepLight
import com.example.ui.theme.GoldSkirt

@Composable
fun MiniGameTopHeader(
    title: String,
    subtitle: String,
    accentColor: Color,
    timeLeftSeconds: Int?,
    hasTimeLimit: Boolean,
    scoreText: String,
    onExit: () -> Unit
) {
    BackHandler { onExit() }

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
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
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
            val timerUrgent = hasTimeLimit && (timeLeftSeconds ?: 0) <= 10
            StatusPill(
                text = if (hasTimeLimit) "Time: ${timeLeftSeconds ?: 0}s" else "No Time Limit",
                containerColor = if (timerUrgent) CoralDanger.copy(alpha = 0.16f) else accentColor.copy(alpha = 0.14f),
                contentColor = if (timerUrgent) CoralDanger else accentColor,
                modifier = Modifier.testTag("minigame_timer_pill")
            )
            StatusPill(
                text = scoreText,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.testTag("minigame_score_pill")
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
    adsGloballyEnabled: Boolean,
    adMobSettings: AdMobSettingsPayload,
    unifiedAdsManager: UnifiedAdsManager?,
    onClaimReward: (sessionId: String, verifiedAdClaimId: String?, network: AdNetworkType, onDone: (Result<Long>) -> Unit) -> Unit,
    onPlayAgain: () -> Unit,
    onExitToGames: () -> Unit
) {
    val context = LocalContext.current
    var claimedBcp by remember(sessionId) { mutableStateOf<Long?>(null) }
    var isClaiming by remember(sessionId) { mutableStateOf(false) }
    var isShowingAd by remember(sessionId) { mutableStateOf(false) }
    var statusNotice by remember(sessionId) { mutableStateOf<String?>(null) }

    val rewardBcp = rule.rewardBcp.coerceAtLeast(0L)
    val adsReady = adsGloballyEnabled && adMobSettings.adsEnabled && unifiedAdsManager != null
    val idleStateFlow = remember { kotlinx.coroutines.flow.MutableStateFlow<com.example.core.AdLoadState>(com.example.core.AdLoadState.Idle) }
    val adLoadState by (unifiedAdsManager?.rewardedState ?: idleStateFlow).collectAsState()

    androidx.compose.runtime.LaunchedEffect(sessionId, adsReady, rule.rewardedAdEnabled) {
        if (adsReady && rule.rewardedAdEnabled) {
            unifiedAdsManager?.loadRewardedAd(adMobSettings)
        }
    }
    androidx.compose.runtime.DisposableEffect(sessionId) {
        onDispose { unifiedAdsManager?.cancelPendingRewardedShow() }
    }

    Arena3dDialog(
        title = resultHeadline,
        subtitle = rule.title,
        icon = if (claimedBcp != null) Icons.Filled.CheckCircle else Icons.Filled.EmojiEvents,
        accentColor = if (claimedBcp != null) EmeraldPrimary else GoldAccent,
        onDismissRequest = { if (!isClaiming && !isShowingAd) onExitToGames() },
        confirmContent = {
            if (claimedBcp != null || rewardBcp <= 0L) {
                Tactile3dButton(
                    text = "Play Again",
                    icon = Icons.Filled.Replay,
                    onClick = onPlayAgain,
                    containerColor = MaterialTheme.colorScheme.primary,
                    skirtColor = BrandBlueSkirt,
                    height = 46.dp,
                    modifier = Modifier
                        .widthIn(min = 132.dp)
                        .testTag("minigame_play_again_button")
                )
            } else if (!rule.rewardedAdEnabled) {
                Tactile3dButton(
                    text = if (isClaiming) "Claiming..." else "Claim +$rewardBcp",
                    enabled = !isClaiming,
                    onClick = {
                        if (isClaiming || claimedBcp != null) return@Tactile3dButton
                        isClaiming = true
                        statusNotice = null
                        onClaimReward(sessionId, null, AdNetworkType.ADMOB) { res ->
                            isClaiming = false
                            res.onSuccess { credited -> claimedBcp = credited }
                                .onFailure { statusNotice = it.localizedMessage ?: "Failed to claim." }
                        }
                    },
                    containerColor = EmeraldPrimary,
                    skirtColor = EmeraldSkirt,
                    height = 46.dp,
                    modifier = Modifier
                        .widthIn(min = 148.dp)
                        .testTag("minigame_direct_claim_button")
                )
            } else {
                Tactile3dButton(
                    text = when {
                        isClaiming -> "Verifying..."
                        isShowingAd -> "Loading Ad..."
                        else -> "Watch Ad +$rewardBcp"
                    },
                    icon = Icons.Filled.OndemandVideo,
                    enabled = !isClaiming && !isShowingAd && adsReady,
                    isLoading = isClaiming || isShowingAd,
                    onClick = {
                        if (isClaiming || isShowingAd || claimedBcp != null) return@Tactile3dButton
                        val act = context.findActivity()
                        if (act == null || unifiedAdsManager == null) {
                            statusNotice = "Ad player unavailable right now. 0 BCP awarded."
                            return@Tactile3dButton
                        }
                        isShowingAd = true
                        statusNotice = null
                        unifiedAdsManager.showRewardedAd(
                            activity = act,
                            userId = currentUserId,
                            settings = adMobSettings,
                            onEarnedReward = { network, _, claimId ->
                                isShowingAd = false
                                isClaiming = true
                                onClaimReward(sessionId, claimId, network) { res ->
                                    isClaiming = false
                                    res.onSuccess { credited ->
                                        claimedBcp = credited
                                        statusNotice = null
                                    }.onFailure { err ->
                                        statusNotice = err.localizedMessage ?: "Verification failed. 0 BCP awarded."
                                    }
                                }
                            },
                            onDismissedWithoutReward = {
                                isShowingAd = false
                                statusNotice = "Ad closed early — 0 BCP awarded. Watch full ad to claim."
                            },
                            onFailedToShow = { msg ->
                                isShowingAd = false
                                statusNotice = "$msg (0 BCP awarded)"
                            }
                        )
                    },
                    containerColor = GoldDeepLight,
                    skirtColor = GoldSkirt,
                    height = 46.dp,
                    modifier = Modifier
                        .widthIn(min = 160.dp)
                        .testTag("minigame_watch_ad_claim_button")
                )
            }
        },
        dismissContent = {
            Arena3dSecondaryButton(
                text = if (claimedBcp == null && rewardBcp > 0L) "Skip" else "Games Lobby",
                enabled = !isClaiming && !isShowingAd,
                onClick = onExitToGames,
                modifier = Modifier
                    .widthIn(min = 96.dp)
                    .testTag("minigame_back_lobby_button")
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = resultDetail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (claimedBcp != null) {
                StatusPill(
                    text = "CREDITED +$claimedBcp BCP TO WALLET",
                    containerColor = EmeraldPrimary.copy(alpha = 0.16f),
                    contentColor = EmeraldPrimary,
                    modifier = Modifier.testTag("minigame_claimed_pill")
                )
            } else if (rewardBcp > 0L) {
                StatusPill(
                    text = if (rule.rewardedAdEnabled) {
                        "Reward: +$rewardBcp BCP (Full ad required)"
                    } else {
                        "Reward: +$rewardBcp BCP"
                    },
                    containerColor = GoldAccent.copy(alpha = 0.18f),
                    contentColor = GoldDeepLight
                )
                if (rule.rewardedAdEnabled) {
                    if (!adsReady) {
                        Text(
                            text = "Rewarded Ads are currently paused — 0 BCP can be claimed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CoralDanger
                        )
                    } else {
                        val currentAdState = adLoadState
                        val adStatusText = when (currentAdState) {
                            com.example.core.AdLoadState.Ready -> "Ad ready — tap Watch Ad to claim."
                            com.example.core.AdLoadState.Loading -> "Preparing Rewarded Ad..."
                            is com.example.core.AdLoadState.Failed -> "Ad failed to preload (${currentAdState.reason}). Tap Watch Ad to retry."
                            com.example.core.AdLoadState.Idle -> "Tap Watch Ad to load & claim points."
                        }
                        Text(
                            text = adStatusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (adLoadState is com.example.core.AdLoadState.Ready) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            statusNotice?.let { notice ->
                Text(
                    text = notice,
                    style = MaterialTheme.typography.bodySmall,
                    color = CoralDanger,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
