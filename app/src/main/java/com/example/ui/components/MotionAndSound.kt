package com.example.ui.components

import android.animation.ValueAnimator
import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Respects device-level reduced motion settings (`ANIMATOR_DURATION_SCALE == 0` / ValueAnimator disabled).
 */
@Composable
fun rememberMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val scale = try {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        } catch (_: Exception) {
            1f
        }
        scale > 0f && ValueAnimator.areAnimatorsEnabled()
    }
}

fun Modifier.pressableScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    motionEnabled: Boolean = true
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val targetScale = if (enabled && motionEnabled && pressed) 0.965f else 1f
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 420f),
        label = "press_scale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun ShimmerPlaceholder(
    modifier: Modifier = Modifier,
    height: Dp = 76.dp,
    cornerRadius: Dp = 18.dp
) {
    val motionEnabled = rememberMotionEnabled()
    val baseColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val highlightColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)

    val brush = if (motionEnabled) {
        val transition = rememberInfiniteTransition(label = "shimmer_transition")
        val offset by transition.animateFloat(
            initialValue = 0f,
            targetValue = 900f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "shimmer_offset"
        )
        Brush.linearGradient(
            colors = listOf(baseColor, highlightColor, baseColor),
            start = Offset(offset - 300f, 0f),
            end = Offset(offset, 240f)
        )
    } else {
        Brush.linearGradient(listOf(baseColor, baseColor))
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(cornerRadius))
            .background(brush)
    )
}

object ArenaFeedback {
    fun playTone(context: Context, enabled: Boolean, type: CueType) {
        if (!enabled) return
        try {
            val tone = when (type) {
                CueType.DICE -> ToneGenerator.TONE_PROP_BEEP
                CueType.MOVE -> ToneGenerator.TONE_PROP_ACK
                CueType.REWARD -> ToneGenerator.TONE_PROP_BEEP2
                CueType.WIN -> ToneGenerator.TONE_PROP_PROMPT
            }
            val duration = when (type) {
                CueType.WIN -> 240
                CueType.REWARD -> 160
                else -> 75
            }
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audio?.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                val generator = ToneGenerator(AudioManager.STREAM_MUSIC, 38)
                generator.startTone(tone, duration)
                android.os.Handler(context.mainLooper).postDelayed({
                    try { generator.release() } catch (_: Exception) {}
                }, (duration + 80).toLong())
            }
        } catch (_: Exception) {
            // Audio feedback is non-critical; never crash if device audio is unavailable.
        }
    }

    fun vibrate(context: Context, enabled: Boolean, heavy: Boolean = false) {
        if (!enabled) return
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                mgr?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                val ms = if (heavy) 55L else 22L
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(ms)
                }
            }
        } catch (_: Exception) {
        }
    }

    enum class CueType { DICE, MOVE, REWARD, WIN }
}
