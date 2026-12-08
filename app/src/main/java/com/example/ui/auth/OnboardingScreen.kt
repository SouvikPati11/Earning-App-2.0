package com.example.ui.auth

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AssignmentTurnedIn
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldAccent

private data class OnboardingStep(
    val badge: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val accent: Color
)

private val onboardingSteps = listOf(
    OnboardingStep(
        badge = "STEP 1 • EARN",
        title = "Daily Streaks & Verified Tasks",
        description = "Build 7-day check-in streaks, reveal daily Scratch & Spin rewards, and submit verified tasks to grow your BCP balance.",
        icon = Icons.Filled.AssignmentTurnedIn,
        accent = EmeraldPrimary
    ),
    OnboardingStep(
        badge = "STEP 2 • VAULT",
        title = "Auditable BCP & Game Points",
        description = "Your 3D Vault strictly separates withdrawal-eligible BCP from in-app bonuses and non-cashable Ludo Game Points.",
        icon = Icons.Filled.AccountBalanceWallet,
        accent = GoldAccent
    ),
    OnboardingStep(
        badge = "STEP 3 • ARENA",
        title = "3D Ludo Contests & Practice",
        description = "Claim daily Starter Game Points, join 2P–4P Ludo contests, play Pass & Play locally, or challenge smart AI bots anytime.",
        icon = Icons.Filled.Casino,
        accent = GamePointsTeal
    )
)

@Composable
fun OnboardingScreen(
    onFinish: () -> Unit
) {
    var stepIndex by remember { mutableIntStateOf(0) }
    val step = onboardingSteps[stepIndex]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        step.accent.copy(alpha = 0.08f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .safeDrawingPadding()
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .align(Alignment.Center),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPill(
                    text = "WELCOME TO BCP ARENA",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                TextButton(
                    onClick = onFinish,
                    modifier = Modifier.testTag("onboarding_skip_button")
                ) {
                    Text("Skip", fontWeight = FontWeight.SemiBold)
                }
            }

            AnimatedContent(
                targetState = step,
                label = "onboarding_step"
            ) { current ->
                Arena3dCard(
                    cornerRadius = 28.dp,
                    elevation = 10.dp,
                    accentColor = current.accent,
                    contentPadding = PaddingValues(28.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Arena3dIconBadge(
                            icon = current.icon,
                            accent = current.accent,
                            size = 92.dp,
                            iconSize = 44.dp
                        )
                        Spacer(Modifier.height(20.dp))
                        StatusPill(
                            text = current.badge,
                            containerColor = current.accent.copy(alpha = 0.14f),
                            contentColor = current.accent
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = current.title,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = current.description,
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    onboardingSteps.indices.forEach { idx ->
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(if (idx == stepIndex) 28.dp else 8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (idx == stepIndex) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline
                                )
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
                Tactile3dButton(
                    text = if (stepIndex < onboardingSteps.lastIndex) "Next" else "Enter BCP Arena",
                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                    onClick = {
                        if (stepIndex < onboardingSteps.lastIndex) {
                            stepIndex++
                        } else {
                            onFinish()
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    skirtColor = BrandBlueSkirt,
                    height = 52.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("onboarding_next_button")
                )
            }
        }
    }
}
