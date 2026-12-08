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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.ThemePreference
import com.example.core.UiState
import com.example.core.UserPreferences
import com.example.data.model.RemoveAdsSettingsPayload
import com.example.data.model.SupportRequest
import com.example.data.model.UserProfile
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatBcp
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt
import com.example.ui.theme.GoldDeepLight
import com.example.ui.theme.GoldSkirt

private enum class ProfileLegalDoc { TERMS, PRIVACY }

@Composable
fun ProfileScreen(
    profileState: UiState<UserProfile?>,
    isAdmin: Boolean,
    preferences: UserPreferences,
    removeAdsSettings: RemoveAdsSettingsPayload = RemoveAdsSettingsPayload(),
    inFlightActions: Set<String> = emptySet(),
    onUpdateName: (String) -> Unit,
    onSetTheme: (ThemePreference) -> Unit,
    onSetHaptics: (Boolean) -> Unit,
    onSetSoundEffects: (Boolean) -> Unit,
    onUnlockRemoveAds: () -> Unit = {},
    onOpenReferral: () -> Unit = {},
    onOpenSupport: () -> Unit,
    onOpenAdminPanel: () -> Unit,
    onSignOut: () -> Unit
) {
    val profile = (profileState as? UiState.Success)?.data
    var editingName by remember(profile?.displayName) { mutableStateOf(profile?.displayName ?: "") }
    var legalDoc by remember { mutableStateOf<ProfileLegalDoc?>(null) }
    val isUnlockingAds = "unlock_remove_ads" in inFlightActions

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 3D Student Passport Card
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
                                    .size(64.dp)
                                    .shadow(6.dp, CircleShape)
                                    .clip(CircleShape)
                                    .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), CircleShape)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .shadow(6.dp, CircleShape)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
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
                        ProfileStatBadge("Ludo Wins", "${profile?.ludoWins ?: 0L}", Modifier.weight(1f))
                        ProfileStatBadge("Invites", "${profile?.referralCount ?: 0L}", Modifier.weight(1f))
                    }

                    Text(
                        text = "Member since: ${formatTimestamp(profile?.createdAt)} • Code: ${profile?.referralCode ?: "--"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = editingName,
                            onValueChange = { editingName = it },
                            label = { Text("Display Name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { onUpdateName(editingName) }, shape = RoundedCornerShape(14.dp), modifier = Modifier.height(54.dp)) {
                            Text("Save")
                        }
                    }
                }
            }
        }

        // Referral Hub 3D Card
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
                            Text("Referral & Invite Hub", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("Share code ${profile?.referralCode ?: "--"} or redeem a friend's invite", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

        // Remove Ads / Ad-Free Experience Card
        if (removeAdsSettings.enabled || profile?.removeAdsUnlocked == true) {
            item {
                val unlocked = profile?.removeAdsUnlocked == true
                Arena3dCard(
                    cornerRadius = 20.dp,
                    elevation = 5.dp,
                    accentColor = if (unlocked) EmeraldPrimary else GoldDeepLight,
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Arena3dIconBadge(
                            icon = if (unlocked) Icons.Filled.CheckCircle else Icons.Filled.Block,
                            accent = if (unlocked) EmeraldPrimary else GoldDeepLight
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (unlocked) "Ad-Free Mode Unlocked" else "Remove Passive Ads",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = removeAdsSettings.featureDescription,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(
                            text = if (unlocked) "ACTIVE" else "${formatBcp(removeAdsSettings.unlockCostBcp)} BCP",
                            containerColor = if (unlocked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = if (unlocked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    if (!unlocked && removeAdsSettings.allowSelfUnlockWithBcp) {
                        Spacer(Modifier.height(12.dp))
                        Tactile3dButton(
                            text = if (isUnlockingAds) "Unlocking Ad-Free..." else "Unlock Ad-Free (${formatBcp(removeAdsSettings.unlockCostBcp)} BCP)",
                            onClick = onUnlockRemoveAds,
                            enabled = !isUnlockingAds,
                            isLoading = isUnlockingAds,
                            containerColor = GoldDeepLight,
                            skirtColor = GoldSkirt,
                            height = 46.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("unlock_remove_ads_button")
                        )
                    }
                }
            }
        }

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

        item {
            Arena3dCard(
                cornerRadius = 20.dp,
                elevation = 4.dp,
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Appearance & Controls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemePreference.entries.forEach { t ->
                            FilterChip(
                                selected = preferences.themePreference == t,
                                onClick = { onSetTheme(t) },
                                label = { Text(t.name) },
                                modifier = Modifier.testTag("theme_chip_${t.name.lowercase()}")
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Sound Effects (Ludo & Rewards)")
                        Switch(checked = preferences.soundEffectsEnabled, onCheckedChange = onSetSoundEffects)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Haptic & Dice Vibration")
                        Switch(checked = preferences.hapticsEnabled, onCheckedChange = onSetHaptics)
                    }
                }
            }
        }

        item {
            Arena3dCard(
                cornerRadius = 20.dp,
                elevation = 4.dp,
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Legal & Transparency", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { legalDoc = ProfileLegalDoc.TERMS },
                            modifier = Modifier.weight(1f).testTag("profile_terms_button")
                        ) {
                            Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Terms of Use")
                        }
                        OutlinedButton(
                            onClick = { legalDoc = ProfileLegalDoc.PRIVACY },
                            modifier = Modifier.weight(1f).testTag("profile_privacy_button")
                        ) {
                            Icon(Icons.Filled.PrivacyTip, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Privacy Policy")
                        }
                    }
                }
            }
        }

        item {
            OutlinedButton(
                onClick = onOpenSupport,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("open_support_button")
            ) {
                Icon(Icons.Filled.SupportAgent, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Support & Help Center")
            }
        }

        item {
            Button(
                onClick = onSignOut,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Sign Out", fontWeight = FontWeight.Bold)
            }
        }
    }

    legalDoc?.let { doc ->
        AlertDialog(
            onDismissRequest = { legalDoc = null },
            title = {
                Text(if (doc == ProfileLegalDoc.TERMS) "Terms of Service" else "Privacy Policy")
            },
            text = {
                Text(
                    text = if (doc == ProfileLegalDoc.TERMS) {
                        "• One verified Google account per student/player; automated farming or multi-account abuse results in suspension.\n\n" +
                            "• Approved task rewards credit Withdrawal-Eligible BCP. Google AdMob rewarded video points & Ludo Game Points are strictly non-cashable and for in-app entertainment only.\n\n" +
                            "• Withdrawals require meeting minimum thresholds and admin verification."
                    } else {
                        "• BCP Arena authenticates via Google Sign-In and Firebase Authentication.\n\n" +
                            "• Your profile details, immutable wallet ledger, task submissions, and Ludo match history are stored securely in Firebase Firestore.\n\n" +
                            "• Private wallet and support records are visible only to you and verified administrators."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(onClick = { legalDoc = null }) { Text("Close") }
            }
        )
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
    onSubmitSupport: (String, String, String, () -> Unit) -> Unit
) {
    var subject by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("WALLET") }
    var message by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeader(title = "Support Center", subtitle = "Submit a ticket directly to the Admin team")
        }

        item {
            Arena3dCard(
                cornerRadius = 20.dp,
                elevation = 5.dp,
                contentPadding = PaddingValues(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("WALLET", "WITHDRAWAL", "TASKS", "LUDO", "ACCOUNT")) { cat ->
                            FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
                        }
                    }
                    OutlinedTextField(
                        value = subject,
                        onValueChange = { subject = it },
                        label = { Text("Subject") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = message,
                        onValueChange = { message = it },
                        label = { Text("Describe your issue") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Tactile3dButton(
                        text = "Submit Support Ticket",
                        onClick = {
                            onSubmitSupport(subject, category, message) {
                                subject = ""
                                message = ""
                            }
                        },
                        containerColor = EmeraldPrimary,
                        skirtColor = EmeraldSkirt,
                        height = 46.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item { SectionHeader(title = "My Tickets") }

        if (requests.isEmpty()) {
            item { EmptyStateCard(title = "No Tickets", message = "Your submitted support requests and admin replies will appear here.") }
        } else {
            items(requests, key = { it.id }) { req ->
                Arena3dCard(
                    cornerRadius = 18.dp,
                    elevation = 3.dp,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(req.subject, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            StatusPill(
                                text = req.status,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Text(req.message, style = MaterialTheme.typography.bodyMedium)
                        if (req.adminReply.isNotBlank()) {
                            Text("Admin Reply: ${req.adminReply}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        Text("${req.category} • ${formatTimestamp(req.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
