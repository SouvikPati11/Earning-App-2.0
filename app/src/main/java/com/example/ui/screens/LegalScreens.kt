package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CmsConfigPayload
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.StatusPill
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.InterFontFamily

private data class LegalSection(
    val title: String,
    val paragraphs: List<String> = emptyList(),
    val bullets: List<String> = emptyList()
)

@Composable
fun TermsOfUseScreen(
    cmsConfig: CmsConfigPayload = CmsConfigPayload(),
    onBack: () -> Unit
) {
    val supportEmail = cmsConfig.supportEmail.trim()
    val customNotice = cmsConfig.termsText.trim()
    val sections = remember(supportEmail, customNotice) {
        buildList {
            add(
                LegalSection(
                    title = "Acceptance of Terms",
                    paragraphs = listOf(
                        "By signing in to or using BCP Reward, you agree to these Terms of Use and our Privacy Policy. If you do not agree, please discontinue use of the app.",
                        "BCP Reward is operated as a rewards and casual skill-game platform. You must be at least 13 years old to use the app, and at least 18 years old (or have verifiable parental consent where required by local law) to submit payout or voucher redemption requests."
                    )
                )
            )
            add(
                LegalSection(
                    title = "Account & Fair Play Rules",
                    bullets = listOf(
                        "Sign-in uses Google Account authentication via Android Credential Manager and Firebase Authentication.",
                        "Each person may maintain only one BCP Reward account. Creating duplicate accounts, emulators, bots, scripts, VPN/proxy abuse, or automated ad viewing is prohibited.",
                        "Admin reserves the right to suspend accounts and hold or reverse invalid BCP credits connected to fraud, policy abuse, or automated tampering."
                    )
                )
            )
            add(
                LegalSection(
                    title = "BCP Points, Tasks & Skill Games",
                    bullets = listOf(
                        "BCP Points are virtual platform points tracked in your unified BCP Wallet. They are not legal tender, bank deposits, or guaranteed income.",
                        "Rewards from Daily Check-In, Scratch Card, Spin Wheel, Watch Ad, Quizzes, Tic Tac Toe, HTML5 Games, and Tasks are credited only after required completion and verification checks pass.",
                        "Contests and casual games are for entertainment and skill engagement — BCP Reward does not offer real-money gambling, betting, or wagering.",
                        "Admin may adjust reward values, daily limits, cooldown timers, available tasks, or active games at any time to keep the platform fair and sustainable."
                    )
                )
            )
            add(
                LegalSection(
                    title = "Advertisements & Rewarded Videos",
                    paragraphs = listOf(
                        "BCP Reward displays banner, interstitial, and optional rewarded video advertisements served by Google AdMob or Unity Ads depending on active platform configuration."
                    ),
                    bullets = listOf(
                        "You are never required or instructed to click advertisements. Only genuinely watching a rewarded ad to completion qualifies for rewarded BCP points.",
                        "Skipping, closing early, or failing to load/verify a rewarded ad awards zero BCP points.",
                        "During development and testing, official test ad modes may be enabled and strictly separated from live ads."
                    )
                )
            )
            add(
                LegalSection(
                    title = "Third-Party HTML5 Games",
                    paragraphs = listOf(
                        "Optional HTML5 games hosted on external HTTPS websites open inside an in-app WebView. Those third-party pages are governed by their own terms and privacy practices. We disable local file access, content provider access, and pop-up windows inside the WebView for your safety."
                    )
                )
            )
            add(
                LegalSection(
                    title = "Withdrawals & Gift Vouchers",
                    bullets = listOf(
                        "Redemption methods (such as UPI, Bank Transfer, Gift Vouchers, or other enabled options) are controlled in the app and subject to minimum thresholds, daily limits, and availability.",
                        "All redemption requests undergo manual or automated compliance review. Processing times shown in the Withdrawal screen are estimates, not guarantees.",
                        "Requests with incorrect payout details, incomplete verification, or suspicious activity may be rejected, and reserved BCP points may be returned to your wallet where appropriate."
                    )
                )
            )
            add(
                LegalSection(
                    title = "Account Deletion & Suspension",
                    paragraphs = listOf(
                        "You may request permanent deletion of your account at any time from Profile → Delete Account. Deleting your account removes sign-in access, clears personal profile identifiers, submits a deletion request for remaining records, and forfeits any unclaimed BCP balance."
                    )
                )
            )
            add(
                LegalSection(
                    title = "Limitation of Liability & Changes",
                    paragraphs = listOf(
                        "BCP Reward is provided on an \"as is\" and \"as available\" basis without warranties of uninterrupted availability, specific reward amounts, or payout speed. We may update these Terms from time to time; continued use after updates means you accept the revised Terms."
                    )
                )
            )
            if (customNotice.isNotBlank()) {
                add(
                    LegalSection(
                        title = "Additional Platform Terms",
                        paragraphs = listOf(customNotice)
                    )
                )
            }
            add(
                LegalSection(
                    title = "Contact",
                    paragraphs = listOf(
                        if (supportEmail.isNotBlank()) {
                            "For questions about these Terms of Use, open Support & Help inside the app or email $supportEmail."
                        } else {
                            "For questions about these Terms of Use, open Profile → Support & Help inside the app."
                        }
                    )
                )
            )
        }
    }

    LegalDocumentScaffold(
        pageTitle = "Terms of Use",
        heroSubtitle = "Rules for fair play, BCP Points, ads, games & redemptions",
        effectiveLabel = "Last updated: December 2026",
        icon = Icons.Filled.Description,
        sections = sections,
        supportEmail = supportEmail,
        testTagPrefix = "terms_screen",
        onBack = onBack
    )
}

@Composable
fun PrivacyPolicyScreen(
    cmsConfig: CmsConfigPayload = CmsConfigPayload(),
    onBack: () -> Unit
) {
    val supportEmail = cmsConfig.supportEmail.trim()
    val customNotice = cmsConfig.privacyText.trim()
    val sections = remember(supportEmail, customNotice) {
        buildList {
            add(
                LegalSection(
                    title = "Overview",
                    paragraphs = listOf(
                        "This Privacy Policy explains what information BCP Reward collects, how it is used and protected, which third-party SDKs process data, and how you can delete your account and personal information."
                    )
                )
            )
            add(
                LegalSection(
                    title = "Information We Collect",
                    bullets = listOf(
                        "Google Account Basics: Display name, email address, profile photo URL, and Firebase User ID provided when you sign in with Google.",
                        "App Activity & Wallet Records: BCP Wallet balance, immutable transaction history, daily check-ins, scratch/spin/watch-ad reward claims, task submissions, quiz attempts, referral records, and game match history.",
                        "Support & Payout Details: Messages submitted in Support & Help and payout identifiers (such as UPI ID, bank details, or delivery email) that you voluntarily enter when requesting a redemption.",
                        "Device & Messaging Identifiers: Firebase Cloud Messaging (FCM) push token for alerts you choose to receive, plus technical diagnostics and advertising identifiers processed by our ad SDKs."
                    )
                )
            )
            add(
                LegalSection(
                    title = "How We Use Information",
                    bullets = listOf(
                        "Authenticate your account and maintain your unified BCP Wallet ledger.",
                        "Verify task completions, rewarded ad completions, quiz/game results, referrals, and redemption requests.",
                        "Prevent duplicate claims, multi-account abuse, and fraudulent activity through immutable audit logs.",
                        "Deliver transactional notifications (reward updates, withdrawal statuses, announcements) and customer support replies."
                    )
                )
            )
            add(
                LegalSection(
                    title = "Permissions We Request",
                    bullets = listOf(
                        "Internet & Network State: Required to connect to Firebase services, load games, and serve advertisements.",
                        "Notifications (Optional, Android 13+): Requested so we can send optional reward, match, and withdrawal updates. You can decline or revoke it anytime in system settings.",
                        "Vibration: Used for subtle tactile feedback during gameplay and reward actions.",
                        "Photo Selection: When uploading task proofs or game images, we use Android's zero-permission Photo Picker rather than requesting broad storage or gallery permissions."
                    )
                )
            )
            add(
                LegalSection(
                    title = "Third-Party Services & SDKs",
                    paragraphs = listOf(
                        "BCP Reward integrates the following trusted third-party services, each governed by its own privacy policy:"
                    ),
                    bullets = listOf(
                        "Google Sign-In & Credential Manager — secure account login.",
                        "Firebase Authentication, Cloud Firestore, App Check & Cloud Messaging — account management, encrypted cloud storage, abuse protection, and push alerts.",
                        "Google AdMob & Unity Ads — serving banner, interstitial, and rewarded advertisements (may collect device info, IP address, app interactions, and Advertising ID as permitted by your device settings)."
                    )
                )
            )
            add(
                LegalSection(
                    title = "In-App WebView & HTML5 Games",
                    paragraphs = listOf(
                        "Admin-configured HTML5 games load external HTTPS pages inside an in-app WebView. Those external game providers may set cookies or browser localStorage to save game progress. Local file access and arbitrary intent schemes are blocked for security."
                    )
                )
            )
            add(
                LegalSection(
                    title = "Data Security & Retention",
                    paragraphs = listOf(
                        "All network communication with Firebase and external services uses TLS/HTTPS encryption. Firestore Security Rules restrict personal profiles, wallets, support tickets, and payout records to the owning user and verified administrators.",
                        "We retain account data while your account is active. Minimal anonymized financial or anti-fraud audit records may be retained briefly where legally required or necessary to resolve disputes."
                    )
                )
            )
            add(
                LegalSection(
                    title = "Your Choices & Account Deletion",
                    bullets = listOf(
                        "Edit your display name, theme, sound, haptics, and notification preferences anytime inside the app.",
                        "Reset or limit your Advertising ID via your Android device's Privacy → Ads settings.",
                        "Delete your account anytime from Profile → Delete Account. This removes your Firebase sign-in account, clears personal profile identifiers (name, email, photo, push token), and files an account deletion ticket for cleanup of any remaining backend records."
                    )
                )
            )
            add(
                LegalSection(
                    title = "Children's Privacy",
                    paragraphs = listOf(
                        "BCP Reward is not directed toward children under 13 years of age. If you believe a child under 13 has provided personal information, please contact support immediately so we can remove the account."
                    )
                )
            )
            if (customNotice.isNotBlank()) {
                add(
                    LegalSection(
                        title = "Additional Privacy Notice",
                        paragraphs = listOf(customNotice)
                    )
                )
            }
            add(
                LegalSection(
                    title = "Contact Us",
                    paragraphs = listOf(
                        if (supportEmail.isNotBlank()) {
                            "For privacy inquiries or data access/deletion assistance, contact us via Profile → Support & Help or email $supportEmail."
                        } else {
                            "For privacy inquiries or data access/deletion assistance, please submit a ticket via Profile → Support & Help."
                        }
                    )
                )
            )
        }
    }

    LegalDocumentScaffold(
        pageTitle = "Privacy Policy",
        heroSubtitle = "How BCP Reward collects, protects & lets you control your data",
        effectiveLabel = "Last updated: December 2026",
        icon = Icons.Filled.PrivacyTip,
        sections = sections,
        supportEmail = supportEmail,
        testTagPrefix = "privacy_screen",
        onBack = onBack
    )
}

@Composable
private fun LegalDocumentScaffold(
    pageTitle: String,
    heroSubtitle: String,
    effectiveLabel: String,
    icon: ImageVector,
    sections: List<LegalSection>,
    supportEmail: String,
    testTagPrefix: String,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .testTag(testTagPrefix)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
        ) {
            // Sticky Full-Screen Top Bar with Back Action
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("${testTagPrefix}_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pageTitle,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                lineHeight = 22.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "BCP Reward Legal Document",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Editorial Hero Card
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 680.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Arena3dIconBadge(
                                    icon = icon,
                                    accent = MaterialTheme.colorScheme.primary,
                                    size = 46.dp,
                                    iconSize = 23.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = pageTitle,
                                        fontFamily = InterFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 22.sp,
                                        lineHeight = 28.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = heroSubtitle,
                                        fontFamily = InterFontFamily,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(
                                    text = effectiveLabel,
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    contentColor = MaterialTheme.colorScheme.primary
                                )
                                StatusPill(
                                    text = "BCP Reward",
                                    containerColor = EmeraldPrimary.copy(alpha = 0.14f),
                                    contentColor = EmeraldPrimary
                                )
                            }
                        }
                    }
                }

                // Structured Numbered Legal Sections
                itemsIndexed(sections) { index, section ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 680.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        fontFamily = InterFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    text = section.title,
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    lineHeight = 22.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            section.paragraphs.forEach { para ->
                                Text(
                                    text = para,
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 14.sp,
                                    lineHeight = 22.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (section.bullets.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    section.bullets.forEach { bullet ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Text(
                                                text = "•",
                                                fontFamily = InterFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                lineHeight = 22.sp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = bullet,
                                                fontFamily = InterFontFamily,
                                                fontWeight = FontWeight.Normal,
                                                fontSize = 14.sp,
                                                lineHeight = 22.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Footer Transparency Card
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 680.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = if (supportEmail.isNotBlank()) Icons.Filled.Email else Icons.Filled.VerifiedUser,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = if (supportEmail.isNotBlank()) {
                                    "Need help or want to report a concern? Contact $supportEmail or open Support & Help in your Profile."
                                } else {
                                    "Need help or want to report a concern? Open Support & Help in your Profile anytime."
                                },
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}
