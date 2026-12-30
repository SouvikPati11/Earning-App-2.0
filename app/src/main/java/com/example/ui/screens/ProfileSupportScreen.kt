package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.ThemePreference
import com.example.core.UiState
import com.example.core.UserPreferences
import com.example.data.model.CmsConfigPayload
import com.example.data.model.LeaderboardType
import com.example.data.model.SupportRequest
import com.example.data.model.UserProfile
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dDialog
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPageHeroHeader
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dSecondaryButton
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.Arena3dToggleRow
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatBcp
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.CoralSkirt
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt
import com.example.ui.theme.GoldDeepLight

@Composable
fun ProfileScreen(
    profileState: UiState<UserProfile?>,
    isAdmin: Boolean,
    preferences: UserPreferences,
    cmsConfig: CmsConfigPayload = CmsConfigPayload(),
    currentUserId: String = "",
    leaderboardStates: Map<LeaderboardType, MainViewModel.LeaderboardTabState> = emptyMap(),
    onLoadLeaderboard: (type: LeaderboardType, refresh: Boolean, loadMore: Boolean) -> Unit = { _, _, _ -> },
    onUpdateName: (String) -> Unit,
    onSetTheme: (ThemePreference) -> Unit,
    onSetHaptics: (Boolean) -> Unit,
    onSetSoundEffects: (Boolean) -> Unit,
    onOpenReferral: () -> Unit = {},
    onOpenSupport: () -> Unit,
    onOpenTerms: () -> Unit = {},
    onOpenPrivacy: () -> Unit = {},
    onOpenCustomPage: (String) -> Unit = {},
    onOpenAdminPanel: () -> Unit,
    onDeleteAccount: (reason: String, onDone: (Result<String>) -> Unit) -> Unit = { _, _ -> },
    onSignOut: () -> Unit
) {
    val profile = (profileState as? UiState.Success)?.data
    var editingName by remember(profile?.displayName) { mutableStateOf(profile?.displayName ?: "") }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var deleteReason by remember { mutableStateOf("") }
    var deletingAccount by remember { mutableStateOf(false) }
    val enabledCustomPages = remember(cmsConfig.customPages) {
        cmsConfig.customPages.filter { it.enabled }.sortedBy { it.displayOrder }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        val profileCms = cmsConfig.pages["profile"]
        if (profileCms != null && (profileCms.heading.isNotBlank() || profileCms.description.isNotBlank())) {
            item {
                SectionHeader(
                    title = profileCms.heading.ifBlank { "Account" },
                    subtitle = profileCms.description.ifBlank { null }
                )
            }
        }
        // Student Passport Card
        item {
            Arena3dCard(
                cornerRadius = 24.dp,
                elevation = 7.dp,
                accentColor = MaterialTheme.colorScheme.primary,
                contentPadding = PaddingValues(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!profile?.photoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = profile?.photoUrl,
                                contentDescription = "Profile photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(62.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(62.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(profile?.displayName ?: "Student Player", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(profile?.email ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPill(
                                    text = profile?.accountStatus ?: "ACTIVE",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                if (isAdmin) {
                                    StatusPill(
                                        text = "ADMIN",
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProfileStatBadge("Total Earned", "${formatBcp(profile?.totalBcpEarned ?: 0L)} BCP", Modifier.weight(1f))
                        ProfileStatBadge("Game Wins", "${profile?.ludoWins ?: 0L}", Modifier.weight(1f))
                        ProfileStatBadge("Invites", "${profile?.referralCount ?: 0L}", Modifier.weight(1f))
                    }

                    Text(
                        text = "Member since: ${formatTimestamp(profile?.createdAt)} • Code: ${profile?.referralCode ?: "--"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Arena3dTextField(
                            value = editingName,
                            onValueChange = { editingName = it },
                            label = "Display Name",
                            modifier = Modifier.weight(1f)
                        )
                        Arena3dCompactButton(
                            text = "Save",
                            onClick = { onUpdateName(editingName) }
                        )
                    }
                }
            }
        }

        // Referral Hub Card
        item {
            Arena3dCard(
                cornerRadius = 20.dp,
                elevation = 5.dp,
                accentColor = GoldDeepLight,
                contentPadding = PaddingValues(16.dp),
                onClick = onOpenReferral,
                modifier = Modifier.testTag("profile_referral_button")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Arena3dIconBadge(icon = Icons.Filled.CardGiftcard, accent = GoldDeepLight)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Invite Friends", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("Code: ${profile?.referralCode ?: "--"}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    StatusPill(
                        text = "${profile?.referralCount ?: 0} JOINED",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        // Community Rankings (Today Most Earning, Highest BCP, Most Refer)
        item {
            UserPanelRankingsSection(
                leaderboardStates = leaderboardStates,
                currentUserId = currentUserId,
                onLoadLeaderboard = onLoadLeaderboard
            )
        }

        // Admin Control Center Shortcut
        if (isAdmin) {
            item {
                Tactile3dButton(
                    text = "Open In-App Admin Control Center",
                    icon = Icons.Filled.AdminPanelSettings,
                    onClick = onOpenAdminPanel,
                    containerColor = MaterialTheme.colorScheme.primary,
                    skirtColor = BrandBlueSkirt,
                    height = 50.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_admin_panel_button")
                )
            }
        }

        // Appearance & Controls
        item {
            Arena3dCard(
                cornerRadius = 20.dp,
                elevation = 4.dp,
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Appearance & Controls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ThemePreference.entries) { t ->
                            Arena3dPillTab(
                                selected = preferences.themePreference == t,
                                label = t.name,
                                onClick = { onSetTheme(t) },
                                modifier = Modifier.testTag("theme_chip_${t.name.lowercase()}")
                            )
                        }
                    }
                    Arena3dToggleRow(
                        title = "Sound Effects",
                        subtitle = "Dice & reward audio",
                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                        checked = preferences.soundEffectsEnabled,
                        onCheckedChange = onSetSoundEffects
                    )
                    Arena3dToggleRow(
                        title = "Haptics",
                        subtitle = "Vibration on rolls and claims",
                        icon = Icons.Filled.Vibration,
                        checked = preferences.hapticsEnabled,
                        onCheckedChange = onSetHaptics
                    )
                }
            }
        }

        // Admin-Managed Custom CMS Pages
        if (enabledCustomPages.isNotEmpty()) {
            item {
                Arena3dCard(
                    cornerRadius = 20.dp,
                    elevation = 4.dp,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Guides & Extra Pages", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        enabledCustomPages.forEach { page ->
                            Arena3dSecondaryButton(
                                text = page.title,
                                icon = Icons.Filled.Article,
                                onClick = { onOpenCustomPage(page.id) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("profile_custom_page_${page.id}")
                            )
                        }
                    }
                }
            }
        }

        // Legal & Transparency
        item {
            Arena3dCard(
                cornerRadius = 20.dp,
                elevation = 4.dp,
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Legal & Transparency", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Arena3dSecondaryButton(
                            text = "Terms of Use",
                            icon = Icons.Filled.Description,
                            onClick = onOpenTerms,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("profile_terms_button")
                        )
                        Arena3dSecondaryButton(
                            text = "Privacy Policy",
                            icon = Icons.Filled.PrivacyTip,
                            onClick = onOpenPrivacy,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("profile_privacy_button")
                        )
                    }
                }
            }
        }

        if (cmsConfig.pages["profile"]?.buttonVisible != false) {
            item {
                Arena3dSecondaryButton(
                    text = cmsConfig.pages["profile"]?.buttonLabel?.ifBlank { "Support & Help" } ?: "Support & Help",
                    icon = Icons.Filled.SupportAgent,
                    onClick = onOpenSupport,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_support_button")
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Tactile3dButton(
                    text = "Sign Out",
                    icon = Icons.AutoMirrored.Filled.Logout,
                    onClick = onSignOut,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                    skirtColor = BrandBlueSkirt,
                    height = 50.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sign_out_button")
                )
                Arena3dSecondaryButton(
                    text = "Delete Account",
                    icon = Icons.Filled.DeleteForever,
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_delete_account_button")
                )
            }
        }
    }

    if (showDeleteConfirm) {
        Arena3dDialog(
            title = "Delete Account?",
            subtitle = "This action cannot be undone",
            icon = Icons.Filled.DeleteForever,
            accentColor = CoralDanger,
            onDismissRequest = { if (!deletingAccount) showDeleteConfirm = false },
            confirmContent = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Arena3dSecondaryButton(
                        text = "Cancel",
                        onClick = { showDeleteConfirm = false },
                        enabled = !deletingAccount,
                        height = 44.dp,
                        modifier = Modifier.weight(1f)
                    )
                    Tactile3dButton(
                        text = if (deletingAccount) "Deleting..." else "Delete Permanently",
                        onClick = {
                            deletingAccount = true
                            onDeleteAccount(deleteReason) { result ->
                                deletingAccount = false
                                showDeleteConfirm = false
                                if (result.isSuccess) {
                                    onSignOut()
                                }
                            }
                        },
                        enabled = !deletingAccount,
                        containerColor = CoralDanger,
                        contentColor = Color.White,
                        skirtColor = CoralSkirt,
                        height = 44.dp,
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("profile_confirm_delete_account_button")
                    )
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Deleting your account removes your sign-in access, clears personal profile identifiers (name, email, photo, push token), files a deletion request for remaining records, and forfeits any unclaimed BCP points.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Arena3dTextField(
                    value = deleteReason,
                    onValueChange = { deleteReason = it },
                    label = "Reason (optional)",
                    singleLine = false,
                    minLines = 2,
                    modifier = Modifier.testTag("profile_delete_reason_input")
                )
            }
        }
    }
}

@Composable
private fun ProfileStatBadge(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(2.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun SupportScreen(
    requests: List<SupportRequest>,
    cmsConfig: CmsConfigPayload = CmsConfigPayload(),
    inFlightActions: Set<String> = emptySet(),
    onSubmitSupport: (String, String, String, () -> Unit) -> Unit,
    onSendTicketReply: (SupportRequest, String, () -> Unit) -> Unit = { _, _, _ -> }
) {
    var subject by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("WALLET") }
    var message by remember { mutableStateOf("") }
    val submittingNew = "support_new" in inFlightActions

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Arena3dPageHeroHeader(
                title = "Support & Help",
                subtitle = cmsConfig.supportSubtitle.ifBlank { "Send a ticket to our support team" },
                icon = Icons.Filled.SupportAgent,
                badgeText = "${requests.size} TICKETS"
            )
        }

        if (cmsConfig.supportEmail.isNotBlank()) {
            item {
                Arena3dCard(
                    cornerRadius = 18.dp,
                    elevation = 3.dp,
                    accentColor = MaterialTheme.colorScheme.primary,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Arena3dIconBadge(icon = Icons.Filled.SupportAgent, accent = MaterialTheme.colorScheme.primary, size = 38.dp, iconSize = 19.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Official Support Email", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(cmsConfig.supportEmail, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item {
            Arena3dCard(
                cornerRadius = 22.dp,
                elevation = 5.dp,
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("WALLET", "WITHDRAWAL", "TASKS", "GAME", "ACCOUNT")) { cat ->
                            Arena3dPillTab(
                                selected = category == cat,
                                label = cat,
                                onClick = { category = cat }
                            )
                        }
                    }
                    Arena3dTextField(
                        value = subject,
                        onValueChange = { subject = it },
                        label = "Subject",
                        modifier = Modifier.testTag("support_subject_input")
                    )
                    Arena3dTextField(
                        value = message,
                        onValueChange = { message = it },
                        label = "Describe your issue",
                        singleLine = false,
                        minLines = 3,
                        modifier = Modifier.testTag("support_message_input")
                    )
                    Tactile3dButton(
                        text = if (submittingNew) "Submitting..." else "Submit Support Ticket",
                        onClick = {
                            onSubmitSupport(subject, category, message) {
                                subject = ""
                                message = ""
                            }
                        },
                        enabled = !submittingNew,
                        containerColor = EmeraldPrimary,
                        skirtColor = EmeraldSkirt,
                        height = 46.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("support_submit_button")
                    )
                }
            }
        }

        if (cmsConfig.faqItems.isNotEmpty()) {
            item { SectionHeader(title = "Frequently Asked Questions") }
            items(cmsConfig.faqItems, key = { it.id.ifBlank { it.question } }) { faq ->
                Arena3dCard(
                    cornerRadius = 18.dp,
                    elevation = 3.dp,
                    accentColor = GoldDeepLight,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        Arena3dIconBadge(icon = Icons.Filled.HelpOutline, accent = GoldDeepLight, size = 34.dp, iconSize = 18.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(faq.question, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(faq.answer, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item { SectionHeader(title = "My Tickets") }

        if (requests.isEmpty()) {
            item { EmptyStateCard(title = "No Tickets", message = "Your submitted support requests and admin replies will appear here.") }
        } else {
            items(requests, key = { it.id }) { req ->
                val thread = remember(req.id, req.messages, req.message, req.adminReply, req.lastRepliedAtMillis) {
                    req.resolvedMessages()
                }
                var followUpDraft by remember(req.id) { mutableStateOf("") }
                val sendingReply = "support_reply_${req.id}" in inFlightActions
                val isClosed = req.status == "CLOSED"

                Arena3dCard(
                    cornerRadius = 18.dp,
                    elevation = 3.dp,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                req.subject,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            StatusPill(
                                text = req.status,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }

                        thread.forEach { msg ->
                            val isAdminMsg = msg.senderRole.equals("ADMIN", ignoreCase = true)
                            val bubbleBg = if (isAdminMsg) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (isAdminMsg) Arrangement.Start else Arrangement.End
                            ) {
                                Surface(
                                    color = bubbleBg,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.widthIn(max = 310.dp)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = if (isAdminMsg) "Support Admin" else "You",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isAdminMsg) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = msg.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        if (!isClosed) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Arena3dTextField(
                                    value = followUpDraft,
                                    onValueChange = { followUpDraft = it },
                                    label = "Write a reply...",
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("support_followup_input_${req.id}")
                                )
                                Arena3dCompactButton(
                                    text = if (sendingReply) "..." else "Send",
                                    enabled = !sendingReply && followUpDraft.trim().length >= 2,
                                    onClick = {
                                        onSendTicketReply(req, followUpDraft) {
                                            followUpDraft = ""
                                        }
                                    },
                                    modifier = Modifier.testTag("support_followup_send_${req.id}")
                                )
                            }
                        } else {
                            Text(
                                text = "This ticket is closed.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Text(
                            "${req.category} • ${formatTimestamp(req.createdAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
