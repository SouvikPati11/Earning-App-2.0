package com.example.ui.auth

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AssignmentTurnedIn
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.Arena3dDialog
import com.example.ui.components.Tactile3dButton
import com.example.ui.theme.AuthCardBorderLight
import com.example.ui.theme.AuthCardDividerLight
import com.example.ui.theme.AuthGoldRich
import com.example.ui.theme.AuthRoyalBlue
import com.example.ui.theme.AuthRoyalBlueBright
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.InterFontFamily

private enum class LegalDocType { TERMS, PRIVACY }

@Composable
fun AuthScreen(
    loginViewModel: LoginViewModel,
    onAuthenticated: (isNewUser: Boolean) -> Unit
) {
    val context = LocalContext.current
    val uiState by loginViewModel.uiState.collectAsState()
    var legalDialog by remember { mutableStateOf<LegalDocType?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Continue login flow regardless of permission grant or denial
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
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
    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.3f

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val viewportHeight = maxHeight

        AuthTopAtmosphere(isDarkTheme = isDarkTheme)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = viewportHeight)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Brand, Headline, Hero Wave, Card, and Legal Section
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AuthBrandHeader(
                    isDarkTheme = isDarkTheme,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )

                Spacer(Modifier.height(10.dp))

                AuthHeadlineBlock(
                    isDarkTheme = isDarkTheme,
                    modifier = Modifier
                        .widthIn(max = 540.dp)
                        .padding(horizontal = 20.dp)
                )

                Spacer(Modifier.height(6.dp))

                // Layered Hero + Wave + Overlapping White Login Card
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    AuthHeroStage(isDarkTheme = isDarkTheme)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 540.dp)
                            .padding(top = 258.dp, start = 18.dp, end = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AuthMainLoginCard(
                            uiState = uiState,
                            isLoading = isLoading,
                            errorState = errorState,
                            isDarkTheme = isDarkTheme,
                            onGoogleSignIn = { loginViewModel.signInWithGoogle(context) }
                        )

                        Spacer(Modifier.height(14.dp))

                        AuthLegalFooterLinks(
                            onOpenTerms = { legalDialog = LegalDocType.TERMS },
                            onOpenPrivacy = { legalDialog = LegalDocType.PRIVACY }
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            AuthFooterBanner()
        }
    }

    legalDialog?.let { doc ->
        Arena3dDialog(
            title = if (doc == LegalDocType.TERMS) {
                stringResource(R.string.auth_legal_terms)
            } else {
                stringResource(R.string.auth_legal_privacy)
            },
            subtitle = "BCP Arena Student Rewards Platform",
            icon = Icons.Filled.VerifiedUser,
            accentColor = AuthRoyalBlueBright,
            onDismissRequest = { legalDialog = null },
            confirmContent = {
                Tactile3dButton(
                    text = stringResource(R.string.auth_legal_close),
                    onClick = { legalDialog = null },
                    containerColor = AuthRoyalBlue,
                    contentColor = Color.White,
                    skirtColor = BrandBlueSkirt,
                    height = 44.dp,
                    modifier = Modifier.widthIn(min = 120.dp)
                )
            }
        ) {
            Text(
                text = if (doc == LegalDocType.TERMS) {
                    "• One Google account per student player; multi-account farming is prohibited.\n\n" +
                        "• Approved tasks, daily rewards, and contest wins credit your unified BCP Wallet.\n\n" +
                        "• Withdrawals require meeting minimum thresholds and admin review."
                } else {
                    "• BCP Arena uses Google Sign-In and Firebase Authentication to secure your account.\n\n" +
                        "• We store your display name, profile photo URL, email, wallet ledger, tasks, and Ludo history in Firebase Firestore.\n\n" +
                        "• Support tickets and payout details are accessible only to you and verified admins."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AuthMainLoginCard(
    uiState: AuthUiState,
    isLoading: Boolean,
    errorState: AuthUiState.Error?,
    isDarkTheme: Boolean,
    onGoogleSignIn: () -> Unit
) {
    val cardColor = if (isDarkTheme) MaterialTheme.colorScheme.surface else Color.White
    val borderColor = if (isDarkTheme) MaterialTheme.colorScheme.outline else AuthCardBorderLight
    val dividerColor = if (isDarkTheme) MaterialTheme.colorScheme.outline else AuthCardDividerLight

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = cardColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 14.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(
                visible = errorState != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                errorState?.let { err ->
                    AuthErrorBanner(
                        err = err,
                        onRetry = onGoogleSignIn
                    )
                }
            }

            GoogleContinuePillButton(
                text = when {
                    uiState is AuthUiState.CheckingSession -> stringResource(R.string.auth_checking_session)
                    isLoading -> stringResource(R.string.auth_opening_google)
                    else -> stringResource(R.string.sign_in_with_google)
                },
                isLoading = isLoading,
                enabled = !isLoading,
                onClick = onGoogleSignIn
            )

            Spacer(Modifier.height(18.dp))

            // 4 Student Feature Highlights separated by hairline dividers
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AuthFeatureHighlightItem(
                    icon = Icons.Filled.CardGiftcard,
                    label = stringResource(R.string.auth_feature_daily_rewards),
                    iconTint = AuthGoldRich,
                    modifier = Modifier.weight(1f)
                )
                VerticalDivider(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(vertical = 6.dp),
                    thickness = 1.dp,
                    color = dividerColor
                )
                AuthFeatureHighlightItem(
                    icon = Icons.Filled.SportsEsports,
                    label = stringResource(R.string.auth_feature_fun_games),
                    iconTint = AuthRoyalBlueBright,
                    modifier = Modifier.weight(1f)
                )
                VerticalDivider(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(vertical = 6.dp),
                    thickness = 1.dp,
                    color = dividerColor
                )
                AuthFeatureHighlightItem(
                    icon = Icons.Filled.AssignmentTurnedIn,
                    label = stringResource(R.string.auth_feature_exciting_tasks),
                    iconTint = AuthRoyalBlue,
                    modifier = Modifier.weight(1f)
                )
                VerticalDivider(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(vertical = 6.dp),
                    thickness = 1.dp,
                    color = dividerColor
                )
                AuthFeatureHighlightItem(
                    icon = Icons.Filled.AccountBalanceWallet,
                    label = stringResource(R.string.auth_feature_your_wallet),
                    iconTint = AuthRoyalBlueBright,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(16.dp))

            // Trust & Security Indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.VerifiedUser,
                    contentDescription = null,
                    tint = EmeraldPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = stringResource(R.string.auth_security_note),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun AuthFeatureHighlightItem(
    icon: ImageVector,
    label: String,
    iconTint: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(28.dp)
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}

@Composable
private fun AuthLegalFooterLinks(
    onOpenTerms: () -> Unit,
    onOpenPrivacy: () -> Unit
) {
    val lineColor = MaterialTheme.colorScheme.outlineVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                thickness = 1.dp,
                color = lineColor
            )
            Text(
                text = stringResource(R.string.auth_legal_prefix),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                thickness = 1.dp,
                color = lineColor
            )
        }

        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenTerms)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.auth_legal_terms),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    textDecoration = TextDecoration.Underline,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = stringResource(R.string.auth_legal_and),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenPrivacy)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.auth_legal_privacy),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    textDecoration = TextDecoration.Underline,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun AuthErrorBanner(
    err: AuthUiState.Error,
    onRetry: () -> Unit
) {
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
                        onClick = onRetry,
                        modifier = Modifier.testTag("auth_retry_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.auth_retry))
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
