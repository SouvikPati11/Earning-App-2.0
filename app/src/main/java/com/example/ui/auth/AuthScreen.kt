package com.example.ui.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.StatusPill
import com.example.ui.components.pressableScale
import com.example.ui.components.rememberMotionEnabled

private enum class LegalDocType { TERMS, PRIVACY }

@Composable
fun AuthScreen(
    loginViewModel: LoginViewModel,
    onAuthenticated: (isNewUser: Boolean) -> Unit
) {
    val context = LocalContext.current
    val uiState by loginViewModel.uiState.collectAsState()
    val motionEnabled = rememberMotionEnabled()
    var legalDialog by remember { mutableStateOf<LegalDocType?>(null) }

    LaunchedEffect(Unit) {
        loginViewModel.checkExistingOrSilentSession(context)
    }

    LaunchedEffect(uiState) {
        val state = uiState
        if (state is AuthUiState.Authenticated) {
            onAuthenticated(state.isNewUser)
        }
    }

    val isLoading = uiState is AuthUiState.SigningIn || uiState is AuthUiState.CheckingSession
    val errorState = uiState as? AuthUiState.Error

    val glowProgress = if (motionEnabled) {
        val inf = rememberInfiniteTransition(label = "auth_ambient")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(4200), RepeatMode.Reverse),
            label = "auth_glow"
        ).value
    } else 0.5f

    val buttonInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f + 0.12f * glowProgress),
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.28f),
                        MaterialTheme.colorScheme.background
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(900f, 1600f)
                )
            )
            .safeDrawingPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .widthIn(max = 560.dp)
                .align(Alignment.Center),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.Start
            ) {
                // Hero Branding Banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(214.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            RoundedCornerShape(26.dp)
                        )
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_auth_hero),
                        contentDescription = "BCP Arena Hero Illustration",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.15f),
                                        Color(0xFF080D1A).copy(alpha = 0.88f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatusPill(
                            text = "EARN, PLAY & ACHIEVE",
                            containerColor = Color(0xFF00D084).copy(alpha = 0.24f),
                            contentColor = Color(0xFF7DF7C4)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF00D084).copy(alpha = 0.22f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Casino,
                                    contentDescription = null,
                                    tint = Color(0xFF00D084),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "BCP ARENA",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFFF5B700)
                                )
                                Text(
                                    text = "Campus Rewards & Ludo",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))

                Text(
                    text = "Your Skills. Your Rewards.\nYour Arena.",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Built for students who value fair rewards and clean competition. Earn BCP through daily streaks, verified micro-tasks, and skill-based Ludo matches.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(22.dp))

                AuthFeatureRow(
                    icon = Icons.Filled.School,
                    title = "Student-Friendly Daily Rewards",
                    subtitle = "Daily check-in streaks, interactive scratch cards, transparent spin odds, and approved tasks."
                )
                Spacer(Modifier.height(10.dp))
                AuthFeatureRow(
                    icon = Icons.Filled.AccountBalanceWallet,
                    title = "One Auditable BCP Wallet",
                    subtitle = "Clear split between withdrawal-eligible BCP and in-app bonus rewards—no hidden balances."
                )
                Spacer(Modifier.height(10.dp))
                AuthFeatureRow(
                    icon = Icons.Filled.Casino,
                    title = "Real-Time Ludo & Bot Practice",
                    subtitle = "Create 2P/3P/4P rooms with friends, climb seasonal leaderboards, or practice offline."
                )
            }

            Spacer(Modifier.height(24.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AnimatedVisibility(
                    visible = errorState != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    errorState?.let { err ->
                        val isCancelBanner = err.isCancellation
                        val containerColor = if (isCancelBanner) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        }
                        val accentColor = if (isCancelBanner) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.error
                        }
                        val textColor = if (isCancelBanner) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        }

                        Surface(
                            color = containerColor,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 14.dp)
                                .testTag("auth_error_banner")
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ErrorOutline,
                                        contentDescription = null,
                                        tint = accentColor
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = err.category.displayTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = accentColor,
                                            modifier = Modifier.testTag("auth_error_category")
                                        )
                                        if (err.diagnosticCode.isNotBlank()) {
                                            Text(
                                                text = "${err.category.badgeLabel} • ${err.diagnosticCode}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = textColor.copy(alpha = 0.78f),
                                                modifier = Modifier.testTag("auth_error_diagnostic_code")
                                            )
                                        }
                                    }
                                    if (err.canRetry) {
                                        TextButton(
                                            onClick = { loginViewModel.signInWithGoogle(context) },
                                            modifier = Modifier.testTag("auth_retry_button")
                                        ) {
                                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Retry")
                                        }
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = err.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = textColor
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = { loginViewModel.signInWithGoogle(context) },
                    enabled = !isLoading,
                    interactionSource = buttonInteraction,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .pressableScale(buttonInteraction, enabled = !isLoading, motionEnabled = motionEnabled)
                        .testTag("google_sign_in_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.5.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = if (uiState is AuthUiState.CheckingSession) "Checking Google session..." else "Opening Google Account...",
                            fontWeight = FontWeight.SemiBold
                        )
                    } else {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Continue with Google",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "By continuing, you agree to our ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Terms",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = TextDecoration.Underline
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable { legalDialog = LegalDocType.TERMS }
                            .padding(horizontal = 2.dp, vertical = 4.dp)
                    )
                    Text(
                        text = " & ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Privacy Policy",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = TextDecoration.Underline
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable { legalDialog = LegalDocType.PRIVACY }
                            .padding(horizontal = 2.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }

    legalDialog?.let { doc ->
        AlertDialog(
            onDismissRequest = { legalDialog = null },
            title = {
                Text(if (doc == LegalDocType.TERMS) "Terms of Service" else "Privacy Policy")
            },
            text = {
                Text(
                    text = if (doc == LegalDocType.TERMS) {
                        "• One Google account per student/player; automated farming or multi-account abuse results in suspension.\n\n" +
                            "• Approved task rewards credit your Withdrawal-Eligible BCP balance. Rewarded Ad BCP is strictly non-cashable and for in-app entertainment only.\n\n" +
                            "• Withdrawals require meeting minimum thresholds and admin verification."
                    } else {
                        "• BCP Arena uses Google Sign-In via Android Credential Manager and Firebase Authentication to secure your account.\n\n" +
                            "• We store your display name, profile photo URL, email, wallet ledger, task submissions, and Ludo match history in Firebase Firestore.\n\n" +
                            "• Support tickets and withdrawal details are accessible only to you and verified administrators."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(onClick = { legalDialog = null }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun AuthFeatureRow(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
