package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.AdminRole
import com.example.data.model.AdminRoleType
import com.example.data.model.Announcement
import com.example.data.model.Campaign
import com.example.data.model.SupportRequest
import com.example.data.model.SupportStatus
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldSkirt
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.IndigoSkirt

@Composable
fun AdminOpsSection(
    supportRequests: List<SupportRequest>,
    adminRoles: List<AdminRole>,
    announcements: List<Announcement>,
    campaigns: List<Campaign>,
    onPublishAnnouncement: (String, String, String) -> Unit,
    onToggleAnnouncementActive: (String, Boolean) -> Unit,
    onDeleteAnnouncement: (String) -> Unit,
    onSaveCampaign: (String?, String, String, String, Boolean) -> Unit,
    onToggleCampaignActive: (String, Boolean) -> Unit,
    onDeleteCampaign: (String) -> Unit,
    onReplySupport: (String, SupportStatus, String) -> Unit,
    onGrantAdminRole: (String, String, AdminRoleType) -> Unit,
    onToggleAdminRoleActive: (String, Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        var annTitle by remember { mutableStateOf("") }
        var annBody by remember { mutableStateOf("") }
        var annPriority by remember { mutableStateOf("INFO") }

        Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.Campaign, accent = MaterialTheme.colorScheme.primary, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Broadcast Announcement",
                    subtitle = "Notice banners on the Home feed",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("INFO", "PROMO", "ALERT").forEach { p ->
                    Arena3dPillTab(
                        selected = annPriority == p,
                        label = p,
                        selectedColor = when (p) {
                            "ALERT" -> CoralDanger
                            "PROMO" -> GoldAccent
                            else -> MaterialTheme.colorScheme.primary
                        },
                        selectedSecondaryColor = when (p) {
                            "ALERT" -> CoralDanger
                            "PROMO" -> GoldAccent
                            else -> MaterialTheme.colorScheme.primary
                        },
                        onClick = { annPriority = p },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Arena3dTextField(value = annTitle, onValueChange = { annTitle = it }, label = "Title")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = annBody, onValueChange = { annBody = it }, label = "Message", singleLine = false, minLines = 2)
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Publish Announcement",
                icon = Icons.Filled.NotificationsActive,
                onClick = {
                    if (annTitle.isNotBlank() && annBody.isNotBlank()) {
                        onPublishAnnouncement(annTitle, annBody, annPriority)
                        annTitle = ""
                        annBody = ""
                    }
                },
                enabled = annTitle.isNotBlank() && annBody.isNotBlank(),
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_publish_announcement_button")
            )
            if (announcements.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    announcements.take(10).forEach { ann ->
                        Arena3dCard(
                            accentColor = if (ann.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            elevation = 2.dp,
                            cornerRadius = 14.dp,
                            contentPadding = PaddingValues(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${ann.title} (${ann.priority})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(ann.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                }
                                StatusPill(
                                    text = if (ann.active) "LIVE" else "PAUSED",
                                    containerColor = if (ann.active) EmeraldPrimary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (ann.active) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Arena3dCompactButton(
                                    text = if (ann.active) "Pause" else "Activate",
                                    filled = false,
                                    containerColor = if (ann.active) GoldAccent else EmeraldPrimary,
                                    onClick = { onToggleAnnouncementActive(ann.id, !ann.active) }
                                )
                                Arena3dCompactButton(
                                    text = "Delete",
                                    filled = false,
                                    containerColor = CoralDanger,
                                    onClick = { onDeleteAnnouncement(ann.id) }
                                )
                            }
                        }
                    }
                }
            }
        }

        var editingCampaignId by remember { mutableStateOf<String?>(null) }
        val editingCampaign = remember(editingCampaignId, campaigns) {
            campaigns.firstOrNull { it.id == editingCampaignId }
        }
        var campTitle by remember(editingCampaignId, editingCampaign) { mutableStateOf(editingCampaign?.title ?: "") }
        var campDesc by remember(editingCampaignId, editingCampaign) { mutableStateOf(editingCampaign?.description ?: "") }
        var campUrl by remember(editingCampaignId, editingCampaign) { mutableStateOf(editingCampaign?.externalUrl ?: "") }

        Arena3dCard(accentColor = GoldAccent, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.Star, accent = GoldAccent, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = if (editingCampaignId == null) "Sponsored Campaigns" else "Edit Campaign",
                    subtitle = "Title, description & external link",
                    actionText = if (editingCampaignId != null) "Cancel" else null,
                    onActionClick = if (editingCampaignId != null) { { editingCampaignId = null } } else null,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dTextField(value = campTitle, onValueChange = { campTitle = it }, label = "Campaign Title")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(
                value = campDesc,
                onValueChange = { campDesc = it },
                label = "Description",
                singleLine = false,
                minLines = 2
            )
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = campUrl, onValueChange = { campUrl = it }, label = "External Link URL")
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = if (editingCampaignId == null) "Publish Campaign" else "Update Campaign",
                onClick = {
                    if (campTitle.isNotBlank() && campDesc.isNotBlank()) {
                        onSaveCampaign(
                            editingCampaignId,
                            campTitle.trim(),
                            campDesc.trim(),
                            campUrl.trim(),
                            editingCampaign?.active ?: true
                        )
                        editingCampaignId = null
                        campTitle = ""
                        campDesc = ""
                        campUrl = ""
                    }
                },
                enabled = campTitle.isNotBlank() && campDesc.isNotBlank(),
                containerColor = GoldAccent,
                contentColor = Color.White,
                skirtColor = GoldSkirt,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            )
            if (campaigns.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    campaigns.take(10).forEach { camp ->
                        Arena3dCard(
                            accentColor = if (camp.active) GoldAccent else MaterialTheme.colorScheme.outline,
                            elevation = 2.dp,
                            cornerRadius = 14.dp,
                            contentPadding = PaddingValues(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(camp.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = camp.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2
                                    )
                                    if (camp.externalUrl.isNotBlank()) {
                                        Text(
                                            text = camp.externalUrl,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                StatusPill(
                                    text = if (camp.active) "LIVE" else "PAUSED",
                                    containerColor = if (camp.active) EmeraldPrimary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (camp.active) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Arena3dCompactButton(
                                    text = "Edit",
                                    icon = Icons.Filled.Edit,
                                    filled = false,
                                    onClick = { editingCampaignId = camp.id }
                                )
                                Arena3dCompactButton(
                                    text = if (camp.active) "Pause" else "Activate",
                                    filled = false,
                                    containerColor = if (camp.active) GoldAccent else EmeraldPrimary,
                                    onClick = { onToggleCampaignActive(camp.id, !camp.active) }
                                )
                                Arena3dCompactButton(
                                    text = "Delete",
                                    filled = false,
                                    containerColor = CoralDanger,
                                    onClick = {
                                        if (editingCampaignId == camp.id) editingCampaignId = null
                                        onDeleteCampaign(camp.id)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        SectionHeader(title = "Support Tickets (${supportRequests.size})", subtitle = "Student help desk requests")
        if (supportRequests.isEmpty()) {
            EmptyStateCard(
                title = "No Support Tickets",
                message = "Student help desk requests will appear here as soon as they are submitted."
            )
        } else {
            supportRequests.take(15).forEach { req ->
                var replyText by remember(req.id) { mutableStateOf(req.adminReply) }
                Arena3dCard(accentColor = MaterialTheme.colorScheme.secondary, contentPadding = PaddingValues(14.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(req.subject, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        StatusPill(req.status, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                    Text("${req.category} • User: ${req.userId.take(10)} • ${formatTimestamp(req.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Text(req.message, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Arena3dTextField(
                        value = replyText,
                        onValueChange = { replyText = it },
                        label = "Admin Reply",
                        singleLine = false,
                        minLines = 2
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Arena3dCompactButton(
                            text = "In Progress",
                            filled = false,
                            containerColor = IndigoAccent,
                            onClick = { onReplySupport(req.id, SupportStatus.IN_PROGRESS, replyText) }
                        )
                        Tactile3dButton(
                            text = "Resolve & Reply",
                            onClick = { onReplySupport(req.id, SupportStatus.RESOLVED, replyText) },
                            height = 44.dp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        var newAdminUid by remember { mutableStateOf("") }
        var newAdminEmail by remember { mutableStateOf("") }
        var selectedRole by remember { mutableStateOf(AdminRoleType.MODERATOR) }
        Arena3dCard(accentColor = IndigoAccent, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.AdminPanelSettings, accent = IndigoAccent, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Admin Role Management (RBAC)",
                    subtitle = "Active delegated admins: ${adminRoles.count { it.active }}",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dTextField(value = newAdminUid, onValueChange = { newAdminUid = it }, label = "Target Firebase UID")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = newAdminEmail, onValueChange = { newAdminEmail = it }, label = "Target Google Email")
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AdminRoleType.entries) { r ->
                    Arena3dPillTab(
                        selected = selectedRole == r,
                        label = r.name,
                        selectedColor = IndigoAccent,
                        selectedSecondaryColor = IndigoAccent,
                        onClick = { selectedRole = r }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Grant Admin Role",
                onClick = {
                    if (newAdminUid.isNotBlank() && newAdminEmail.isNotBlank()) {
                        onGrantAdminRole(newAdminUid, newAdminEmail, selectedRole)
                        newAdminUid = ""
                        newAdminEmail = ""
                    }
                },
                enabled = newAdminUid.isNotBlank() && newAdminEmail.isNotBlank(),
                containerColor = IndigoAccent,
                contentColor = Color.White,
                skirtColor = IndigoSkirt,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            )
            if (adminRoles.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    adminRoles.forEach { role ->
                        Arena3dCard(
                            accentColor = if (role.active) IndigoAccent else MaterialTheme.colorScheme.outline,
                            elevation = 2.dp,
                            cornerRadius = 14.dp,
                            contentPadding = PaddingValues(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${role.email} (${role.userId.take(8)}...)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "${role.role} • ${if (role.active) "ACTIVE" else "PAUSED"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (role.active) EmeraldPrimary else CoralDanger
                                    )
                                }
                                Arena3dCompactButton(
                                    text = if (role.active) "Pause" else "Restore",
                                    filled = false,
                                    containerColor = if (role.active) CoralDanger else EmeraldPrimary,
                                    onClick = { onToggleAdminRoleActive(role.userId, !role.active) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
