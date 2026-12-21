package com.example.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.UnifiedAdsManager
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.ui.theme.EmeraldPrimary
import kotlin.random.Random

/**
 * Pure policy helpers for game-only Unity Rewarded perks (extra life, continue,
 * extra move, hints, and piece/tray unlocks). These perks NEVER grant or convert
 * into BCP Points and never touch wallet or server claim endpoints.
 */
object GameOnlyPerkPolicy {

    fun isUnityPerkAvailable(
        adsGloballyEnabled: Boolean,
        settings: AdMobSettingsPayload,
        placementKey: String
    ): Boolean {
        if (!adsGloballyEnabled || !settings.adsEnabled || !settings.unityEnabled || !settings.rewardedEnabled) {
            return false
        }
        val placement = settings.placementConfigFor(placementKey)
        return placement.enabled && placement.isNetworkEnabledForPlacement(AdNetworkType.UNITY)
    }

    fun pickEliminatedOptionIndices(
        correctIndex: Int,
        optionCount: Int,
        countToEliminate: Int = 2,
        random: Random = Random.Default
    ): Set<Int> {
        if (optionCount <= 1 || countToEliminate <= 0) return emptySet()
        val maxEliminate = (optionCount - 1).coerceAtMost(countToEliminate)
        val wrongIndices = (0 until optionCount).filter { it != correctIndex }
        return wrongIndices.shuffled(random).take(maxEliminate).toSet()
    }

    fun applyExtraContinueTime(
        timeLeftSeconds: Int,
        bonusSeconds: Int = 15,
        maxCapSeconds: Int = 180
    ): Int {
        if (bonusSeconds <= 0) return timeLeftSeconds.coerceAtLeast(0)
        return (timeLeftSeconds.coerceAtLeast(0) + bonusSeconds).coerceAtMost(maxCapSeconds)
    }

    fun applyTowerWidthRestore(
        currentWidth: Float,
        baseWidth: Float = 0.44f
    ): Float {
        return maxOf(currentWidth, baseWidth).coerceIn(0.1f, 0.6f)
    }

    fun canUseExtraMove(
        hasPreviousSnapshot: Boolean,
        usesRemaining: Int
    ): Boolean {
        return hasPreviousSnapshot && usesRemaining > 0
    }
}

/**
 * Compact Material 3 control that plays a Unity Rewarded Ad directly via the
 * official Unity Ads Android SDK (no S2S required) and unlocks a game-only perk
 * ONLY when `onCompleted` fires. Explicitly labeled "No BCP" so users never
 * confuse game-only perks with wallet rewards.
 */
@Composable
fun UnityGamePerkButton(
    label: String,
    usesRemaining: Int,
    isLoading: Boolean,
    enabled: Boolean,
    accentColor: Color = EmeraldPrimary,
    icon: ImageVector = Icons.Filled.OndemandVideo,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val active = enabled && usesRemaining > 0 && !isLoading
    val contentColor = if (active) accentColor else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (active) accentColor.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(
            width = 1.dp,
            color = if (active) accentColor.copy(alpha = 0.42f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = active, onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = accentColor
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f, fill = false)) {
                Text(
                    text = if (usesRemaining > 0) label else "$label (Used)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isLoading) "Playing Unity Ad..." else "Unity Ad • Game perk only • $usesRemaining left",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

internal fun playUnityGameOnlyPerk(
    activity: android.app.Activity?,
    settings: AdMobSettingsPayload,
    unifiedAdsManager: UnifiedAdsManager?,
    placementTag: String,
    onLoadingChanged: (Boolean) -> Unit,
    onGranted: () -> Unit,
    onMessage: (String) -> Unit
) {
    if (activity == null || unifiedAdsManager == null) {
        onMessage("Ad player unavailable right now.")
        return
    }
    onLoadingChanged(true)
    unifiedAdsManager.showUnityRewardedPlayback(
        activity = activity,
        settings = settings,
        placementTag = placementTag,
        onCompleted = {
            onLoadingChanged(false)
            onGranted()
        },
        onDismissedWithoutCompletion = {
            onLoadingChanged(false)
            onMessage("Ad closed early — watch the full ad to unlock this game perk.")
        },
        onFailedToShow = { err ->
            onLoadingChanged(false)
            onMessage(err)
        }
    )
}
