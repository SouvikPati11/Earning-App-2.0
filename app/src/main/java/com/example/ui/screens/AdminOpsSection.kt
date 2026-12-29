package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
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
    inFlightActions: Set<String> = emptySet(),
    onPublishAnnouncement: (String, String, String, () -> Unit) -> Unit,
    onToggleAnnouncementActive: (String, Boolean) -> Unit,
    onDeleteAnnouncement: (String) -> Unit,
    onSaveCampaign: (
        existingId: String?,
        title: String,
        description: String,
        externalUrl: String,
        active: Boolean,
        imageUrl: String,
        rewardInfo: String,
        startAtMillis: Long,
        endAtMillis: Long
    ) -> Unit,
    onToggleCampaignActive: (String, Boolean) -> Unit,
    onDeleteCampaign: (String) -> Unit,
    onReplySupport: (String, SupportStatus, String, () -> Unit) -> Unit,
    onGrantAdminRole: (String, String, AdminRoleType) -> Unit,
    onToggleAdminRoleActive: (String, Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        var annTitle by remember { mutableStateOf("") }
        var annBody by remember { mutableStateOf("") }
        var annPriority by remember { mutableStateOf("INFO") }
        var deleteConfirmCampaign by remember { mutableStateOf<Campaign?>(null) }
        var editingCampaignId by remember { mutableStateOf<String?>(null) }
        val publishingAnn = "publish_announcement" in inFlightActions

        deleteConfirmCampaign?.let { target ->
            AlertDialog(
                onDismissRequest = { deleteConfirmCampaign = null },
                title = { Text("Delete Campaign?") },
                text = {
                    Text("Are you sure you want to permanently delete \"${target.title}\"? It will be immediately removed from the User Home page.")
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (editingCampaignId == target.id) editingCampaignId = null
                            onDeleteCampaign(target.id)
                            deleteConfirmCampaign = null
                        },
                        modifier = Modifier.testTag("confirm_delete_campaign_button")
                    ) {
                        Text("Delete", color = CoralDanger)
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { deleteConfirmCampaign = null },
                        modifier = Modifier.testTag("cancel_delete_campaign_button")
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }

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
                text = if (publishingAnn) "Publishing..." else "Publish Announcement",
                icon = Icons.Filled.NotificationsActive,
                isLoading = publishingAnn,
                onClick = {
                    if (annTitle.isNotBlank() && annBody.isNotBlank()) {
                        onPublishAnnouncement(annTitle, annBody, annPriority) {
                            annTitle = ""
                            annBody = ""
                        }
                    }
                },
                enabled = !publishingAnn && annTitle.isNotBlank() && annBody.isNotBlank(),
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
                                val togglingAnn = "ann_toggle_${ann.id}" in inFlightActions
                                val deletingAnn = "ann_del_${ann.id}" in inFlightActions
                                Arena3dCompactButton(
                                    text = if (ann.active) "Pause" else "Activate",
                                    filled = false,
                                    enabled = !togglingAnn,
                                    containerColor = if (ann.active) GoldAccent else EmeraldPrimary,
                                    onClick = { onToggleAnnouncementActive(ann.id, !ann.active) }
                                )
                                Arena3dCompactButton(
                                    text = "Delete",
                                    filled = false,
                                    enabled = !deletingAnn,
                                    containerColor = CoralDanger,
                                    onClick = { onDeleteAnnouncement(ann.id) }
                                )
                            }
                        }
                    }
                }
            }
        }

        val editingCampaign = remember(editingCampaignId, campaigns) {
            campaigns.firstOrNull { it.id == editingCampaignId }
        }
        val dateFmt = remember {
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
        }
        var campTitle by remember(editingCampaignId, editingCampaign) { mutableStateOf(editingCampaign?.title ?: "") }
        var campDesc by remember(editingCampaignId, editingCampaign) { mutableStateOf(editingCampaign?.description ?: "") }
        var campUrl by remember(editingCampaignId, editingCampaign) { mutableStateOf(editingCampaign?.externalUrl ?: "") }
        var campImageUrl by remember(editingCampaignId, editingCampaign) { mutableStateOf(editingCampaign?.imageUrl ?: "") }
        var campRewardInfo by remember(editingCampaignId, editingCampaign) { mutableStateOf(editingCampaign?.rewardInfo ?: "") }
        var campStartDate by remember(editingCampaignId, editingCampaign) {
            mutableStateOf(editingCampaign?.startAtMillis?.takeIf { it > 0L }?.let { dateFmt.format(java.util.Date(it)) } ?: "")
        }
        var campEndDate by remember(editingCampaignId, editingCampaign) {
            mutableStateOf(editingCampaign?.endAtMillis?.takeIf { it > 0L }?.let { dateFmt.format(java.util.Date(it)) } ?: "")
        }
        val savingCampaign = "save_campaign_${editingCampaignId ?: "new"}" in inFlightActions

        Arena3dCard(accentColor = GoldAccent, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.Star, accent = GoldAccent, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = if (editingCampaignId == null) "Sponsored Campaigns" else "Edit Campaign",
                    subtitle = "Title, banner, reward info, dates & link",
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
            Arena3dTextField(value = campUrl, onValueChange = { campUrl = it }, label = "External Link URL (optional)")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = campImageUrl, onValueChange = { campImageUrl = it }, label = "Banner Image URL (optional)")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = campRewardInfo, onValueChange = { campRewardInfo = it }, label = "Reward Badge / Info (optional)")
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Arena3dTextField(
                    value = campStartDate,
                    onValueChange = { campStartDate = it.take(10) },
                    label = "Start (YYYY-MM-DD)",
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = campEndDate,
                    onValueChange = { campEndDate = it.take(10) },
                    label = "End (YYYY-MM-DD)",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = if (editingCampaignId == null) "Publish Campaign" else "Update Campaign",
                isLoading = savingCampaign,
                onClick = {
                    if (campTitle.isNotBlank() && campDesc.isNotBlank()) {
                        val startMs = campStartDate.trim().takeIf { it.length == 10 }?.let {
                            runCatching { dateFmt.parse(it)?.time ?: 0L }.getOrDefault(0L)
                        } ?: 0L
                        val endMs = campEndDate.trim().takeIf { it.length == 10 }?.let {
                            runCatching { (dateFmt.parse(it)?.time ?: 0L) + 86_399_999L }.getOrDefault(0L)
                        } ?: 0L
                        onSaveCampaign(
                            editingCampaignId,
                            campTitle.trim(),
                            campDesc.trim(),
                            campUrl.trim(),
                            editingCampaign?.active ?: true,
                            campImageUrl.trim(),
                            campRewardInfo.trim(),
                            startMs,
                            endMs
                        )
                        editingCampaignId = null
                        campTitle = ""
                        campDesc = ""
                        campUrl = ""
                        campImageUrl = ""
                        campRewardInfo = ""
                        campStartDate = ""
                        campEndDate = ""
                    }
                },
                enabled = !savingCampaign && campTitle.isNotBlank() && campDesc.isNotBlank(),
                containerColor = GoldAccent,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                skirtColor = GoldSkirt,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth().testTag("admin_save_campaign_button")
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
                                    enabled = "cmp_toggle_${camp.id}" !in inFlightActions,
                                    containerColor = if (camp.active) GoldAccent else EmeraldPrimary,
                                    onClick = { onToggleCampaignActive(camp.id, !camp.active) }
                                )
                                Arena3dCompactButton(
                                    text = "Delete",
                                    filled = false,
                                    enabled = "cmp_del_${camp.id}" !in inFlightActions,
                                    containerColor = CoralDanger,
                                    onClick = { deleteConfirmCampaign = camp },
                                    modifier = Modifier.testTag("admin_delete_campaign_button_${camp.id}")
                                )
                            }
                        }
                    }
                }
            }
        }

        val pendingTickets = remember(supportRequests) {
            supportRequests.filter {
                it.status == SupportStatus.PENDING.name || it.status == SupportStatus.OPEN.name
            }
        }
        val repliedTickets = remember(supportRequests) {
            supportRequests.filter {
                it.status == SupportStatus.REPLIED.name || it.status == SupportStatus.IN_PROGRESS.name
            }
        }
        val closedTickets = remember(supportRequests) {
            supportRequests.filter {
                it.status == SupportStatus.RESOLVED.name || it.status == SupportStatus.CLOSED.name
            }
        }
        var showRepliedSection by remember { mutableStateOf(false) }
        var showClosedSection by remember { mutableStateOf(false) }

        SectionHeader(
            title = "Pending Support Tickets (${pendingTickets.size})",
            subtitle = "Awaiting admin reply — replying moves tickets to Replied Tickets"
        )
        if (pendingTickets.isEmpty()) {
            EmptyStateCard(
                title = "No Pending Tickets",
                message = "All new student support tickets have been answered."
            )
        } else {
            pendingTickets.forEach { req ->
                AdminSupportTicketCard(
                    req = req,
                    isReplying = "support_${req.id}" in inFlightActions,
                    onReplySupport = onReplySupport
                )
            }
        }

        // Compact collapsible Replied Tickets section
        Arena3dCard(
            accentColor = IndigoAccent,
            elevation = 2.dp,
            cornerRadius = 16.dp,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            onClick = { showRepliedSection = !showRepliedSection },
            modifier = Modifier.testTag("admin_replied_tickets_toggle")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Replied Tickets",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    StatusPill(
                        text = "${repliedTickets.size}",
                        containerColor = IndigoAccent.copy(alpha = 0.16f),
                        contentColor = IndigoAccent
                    )
                }
                Icon(
                    imageVector = if (showRepliedSection) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (showRepliedSection) "Collapse Replied Tickets" else "Expand Replied Tickets",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        AnimatedVisibility(visible = showRepliedSection) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (repliedTickets.isEmpty()) {
                    EmptyStateCard(
                        title = "No Replied Tickets",
                        message = "Tickets answered by Admin appear here with their full conversation history."
                    )
                } else {
                    repliedTickets.forEach { req ->
                        AdminSupportTicketCard(
                            req = req,
                            isReplying = "support_${req.id}" in inFlightActions,
                            onReplySupport = onReplySupport
                        )
                    }
                }
            }
        }

        if (closedTickets.isNotEmpty()) {
            Arena3dCard(
                accentColor = MaterialTheme.colorScheme.outline,
                elevation = 1.dp,
                cornerRadius = 16.dp,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                onClick = { showClosedSection = !showClosedSection },
                modifier = Modifier.testTag("admin_closed_tickets_toggle")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Resolved & Closed",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        StatusPill(
                            text = "${closedTickets.size}",
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = if (showClosedSection) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (showClosedSection) "Collapse Closed Tickets" else "Expand Closed Tickets",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            AnimatedVisibility(visible = showClosedSection) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    closedTickets.take(30).forEach { req ->
                        AdminSupportTicketCard(
                            req = req,
                            isReplying = "support_${req.id}" in inFlightActions,
                            onReplySupport = onReplySupport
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
                contentColor = MaterialTheme.colorScheme.onPrimary,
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

@Composable
private fun AdminSupportTicketCard(
    req: SupportRequest,
    isReplying: Boolean,
    onReplySupport: (String, SupportStatus, String, () -> Unit) -> Unit
) {
    val thread = remember(req.id, req.messages, req.message, req.adminReply, req.lastRepliedAtMillis) {
        req.resolvedMessages()
    }
    var replyText by remember(req.id) { mutableStateOf("") }
    val statusAccent = when (req.status) {
        SupportStatus.REPLIED.name, SupportStatus.IN_PROGRESS.name -> IndigoAccent
        SupportStatus.RESOLVED.name -> EmeraldPrimary
        SupportStatus.CLOSED.name -> MaterialTheme.colorScheme.outline
        else -> GoldAccent
    }

    Arena3dCard(accentColor = statusAccent, contentPadding = PaddingValues(14.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(req.subject, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            StatusPill(req.status, statusAccent.copy(alpha = 0.16f), statusAccent)
        }
        Text("${req.category} • User: ${req.userId.take(10)} • ${formatTimestamp(req.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            thread.forEach { msg ->
                val isAdminMsg = msg.senderRole.equals("ADMIN", ignoreCase = true)
                val bubbleBg = if (isAdminMsg) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isAdminMsg) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        color = bubbleBg,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.widthIn(max = 310.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = if (isAdminMsg) "Admin" else "Student",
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
        }
        Spacer(Modifier.height(8.dp))
        Arena3dTextField(
            value = replyText,
            onValueChange = { replyText = it },
            label = "Write Admin Reply",
            singleLine = false,
            minLines = 2,
            modifier = Modifier.testTag("admin_support_reply_input_${req.id}")
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tactile3dButton(
                text = if (isReplying) "Sending..." else "Send Reply",
                enabled = !isReplying && replyText.trim().length >= 2,
                isLoading = isReplying,
                onClick = {
                    onReplySupport(req.id, SupportStatus.REPLIED, replyText) {
                        replyText = ""
                    }
                },
                height = 44.dp,
                modifier = Modifier
                    .weight(1f)
                    .testTag("admin_support_send_reply_${req.id}")
            )
            if (req.status != SupportStatus.RESOLVED.name && req.status != SupportStatus.CLOSED.name) {
                Arena3dCompactButton(
                    text = "Resolve",
                    filled = false,
                    enabled = !isReplying,
                    containerColor = EmeraldPrimary,
                    onClick = {
                        onReplySupport(req.id, SupportStatus.RESOLVED, replyText) {
                            replyText = ""
                        }
                    }
                )
            }
            if (req.status != SupportStatus.CLOSED.name) {
                Arena3dCompactButton(
                    text = "Close",
                    filled = false,
                    enabled = !isReplying,
                    containerColor = CoralDanger,
                    onClick = {
                        onReplySupport(req.id, SupportStatus.CLOSED, replyText) {
                            replyText = ""
                        }
                    }
                )
            }
        }
    }
}
