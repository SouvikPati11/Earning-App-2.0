package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.AccountStatus
import com.example.data.model.BcpWallet
import com.example.data.model.RewardConfig
import com.example.data.model.SubmissionStatus
import com.example.data.model.UserProfile
import com.example.data.model.WithdrawalSettingsPayload
import com.example.data.model.WithdrawalStatus
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatTimestamp
import com.example.ui.viewmodel.AdminViewModel

private enum class AdminTab(val label: String) {
    OVERVIEW("Overview"),
    USERS("Users & Wallet"),
    TASKS("Tasks & Queue"),
    WITHDRAWALS("Withdrawals"),
    CONFIG("Config"),
    OPS("Ops & RBAC")
}

@Composable
fun AdminPanelScreen(
    adminViewModel: AdminViewModel,
    rewardConfigs: Map<String, RewardConfig>,
    withdrawalSettings: WithdrawalSettingsPayload,
    onBack: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(AdminTab.OVERVIEW) }

    val users by adminViewModel.users.collectAsState()
    val wallets by adminViewModel.wallets.collectAsState()
    val tasks by adminViewModel.tasks.collectAsState()
    val submissions by adminViewModel.submissions.collectAsState()
    val withdrawals by adminViewModel.withdrawals.collectAsState()
    val ludoRooms by adminViewModel.ludoRooms.collectAsState()
    val supportRequests by adminViewModel.supportRequests.collectAsState()
    val adminRoles by adminViewModel.adminRoles.collectAsState()
    val auditLogs by adminViewModel.auditLogs.collectAsState()
    val adMobSettings by adminViewModel.adMobSettings.collectAsState()
    val ludoSettings by adminViewModel.ludoSettings.collectAsState()

    var adjustTargetUser by remember { mutableStateOf<UserProfile?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("Admin Control Center", style = MaterialTheme.typography.titleLarge)
                        Text("Zero-Trust Operations & Audit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AdminTab.entries) { tab ->
                    FilterChip(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        label = { Text(tab.label) },
                        modifier = Modifier.testTag("admin_tab_${tab.name.lowercase()}")
                    )
                }
            }
        }

        when (selectedTab) {
            AdminTab.OVERVIEW -> {
                item {
                    val circulating = wallets.values.sumOf { it.totalBalance }
                    val pendingWithdrawals = withdrawals.count {
                        it.status in listOf(
                            WithdrawalStatus.REQUESTED.name,
                            WithdrawalStatus.PENDING.name,
                            WithdrawalStatus.UNDER_REVIEW.name,
                            WithdrawalStatus.APPROVED.name
                        )
                    }
                    val pendingSubs = submissions.count { it.status == SubmissionStatus.PENDING.name }

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            AdminMetricCard("Users", "${users.size}", Modifier.weight(1f))
                            AdminMetricCard("Total BCP", "$circulating", Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            AdminMetricCard("Pending Tasks", "$pendingSubs", Modifier.weight(1f))
                            AdminMetricCard("Open Payouts", "$pendingWithdrawals", Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            AdminMetricCard("Ludo Rooms", "${ludoRooms.size}", Modifier.weight(1f))
                            AdminMetricCard("Open Tickets", "${supportRequests.count { it.status != "RESOLVED" }}", Modifier.weight(1f))
                        }
                    }
                }
                item { SectionHeader(title = "Immutable Audit Trail", subtitle = "Every admin change is logged") }
                if (auditLogs.isEmpty()) {
                    item { EmptyStateCard("No Audit Events", "Admin wallet adjustments, payouts, and config edits appear here.") }
                } else {
                    items(auditLogs.take(20), key = { it.id }) { log ->
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            tonalElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(log.action, style = MaterialTheme.typography.titleMedium)
                                    Text(formatTimestamp(log.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text("Target: ${log.targetType} / ${log.targetId.take(12)} • By ${log.actorEmail}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                if (log.reason.isNotBlank()) {
                                    Text("Reason: ${log.reason}", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }

            AdminTab.USERS -> {
                item {
                    var query by remember { mutableStateOf("") }
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Search users by name, email, or UID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    val filtered = users.filter {
                        query.isBlank() ||
                            it.displayName.contains(query, ignoreCase = true) ||
                            it.email.contains(query, ignoreCase = true) ||
                            it.userId.contains(query, ignoreCase = true)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        filtered.forEach { user ->
                            val w = wallets[user.userId] ?: BcpWallet()
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(16.dp),
                                tonalElevation = 1.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(user.displayName.ifBlank { "Unnamed" }, style = MaterialTheme.typography.titleMedium)
                                            Text(user.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text("UID: ${user.userId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        StatusPill(user.accountStatus, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                                    }
                                    Text(
                                        "Wallet: ${w.totalBalance} BCP (Eligible: ${w.eligibleBalance} • Ad: ${w.nonCashableBalance} • Reserved: ${w.pendingReserved})",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = { adjustTargetUser = user }) {
                                            Text("Adjust Wallet")
                                        }
                                        val nextStatus = if (user.accountStatus == AccountStatus.ACTIVE.name) AccountStatus.SUSPENDED else AccountStatus.ACTIVE
                                        OutlinedButton(onClick = {
                                            adminViewModel.updateUserStatus(user.userId, nextStatus, "Admin status toggle")
                                        }) {
                                            Text(if (nextStatus == AccountStatus.SUSPENDED) "Suspend" else "Activate")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AdminTab.TASKS -> {
                item {
                    var title by remember { mutableStateOf("") }
                    var desc by remember { mutableStateOf("") }
                    var reward by remember { mutableStateOf("100") }
                    var url by remember { mutableStateOf("") }
                    var withdrawable by remember { mutableStateOf(true) }
                    var requiresRef by remember { mutableStateOf(true) }

                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionHeader(title = "Create Earning Task")
                            OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Task Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Instructions & Description") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = reward,
                                    onValueChange = { reward = it },
                                    label = { Text("Reward BCP") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("External URL (optional)") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Withdrawable Eligible")
                                Switch(checked = withdrawable, onCheckedChange = { withdrawable = it })
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Require Reference ID")
                                Switch(checked = requiresRef, onCheckedChange = { requiresRef = it })
                            }
                            Button(
                                onClick = {
                                    val r = reward.toLongOrNull() ?: 50L
                                    if (title.isNotBlank() && desc.isNotBlank()) {
                                        adminViewModel.saveTask(
                                            null, title, desc, desc, "SPONSORED",
                                            r, withdrawable, requiresRef, false, url, true
                                        )
                                        title = ""
                                        desc = ""
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("admin_create_task_button")
                            ) { Text("Publish Task", fontWeight = FontWeight.Bold) }
                        }
                    }
                }

                item { SectionHeader(title = "Submission Review Queue (${submissions.count { it.status == SubmissionStatus.PENDING.name }})") }
                items(submissions.take(25), key = { it.id }) { sub ->
                    var reviewNote by remember(sub.id) { mutableStateOf("") }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${sub.taskTitle} (+${sub.rewardBcp} BCP)", style = MaterialTheme.typography.titleMedium)
                                StatusPill(sub.status, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                            Text("User: ${sub.userId.take(12)} • Answer: ${sub.answerText}", style = MaterialTheme.typography.bodyMedium)
                            if (sub.referenceNumber.isNotBlank()) Text("Ref: ${sub.referenceNumber}", style = MaterialTheme.typography.labelSmall)
                            if (sub.proofUrl.isNotBlank()) Text("Proof: ${sub.proofUrl}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            if (sub.status == SubmissionStatus.PENDING.name) {
                                OutlinedTextField(value = reviewNote, onValueChange = { reviewNote = it }, label = { Text("Review Note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { adminViewModel.reviewSubmission(sub, true, reviewNote.ifBlank { "Verified" }) },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Approve & Credit") }
                                    OutlinedButton(
                                        onClick = { adminViewModel.reviewSubmission(sub, false, reviewNote.ifBlank { "Insufficient proof" }) },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Reject") }
                                }
                            }
                        }
                    }
                }
            }

            AdminTab.WITHDRAWALS -> {
                item {
                    AdminPaymentRailsEditor(
                        settings = withdrawalSettings,
                        onSave = { adminViewModel.saveWithdrawalSettings(it) }
                    )
                }
                item { SectionHeader(title = "Withdrawal Queue (${withdrawals.size})") }
                items(withdrawals.take(30), key = { it.id }) { req ->
                    var payoutRef by remember(req.id) { mutableStateOf(req.paymentReference) }
                    var adminNote by remember(req.id) { mutableStateOf(req.adminNote) }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${req.method} • ${req.amountBcp} BCP", style = MaterialTheme.typography.titleMedium)
                                StatusPill(req.status, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                            Text("Est. Payout: ${"%.2f".format(req.estimatedPayoutAmount)} ${req.currencyCode} • Dest: ${req.paymentDetails}", style = MaterialTheme.typography.bodyMedium)
                            Text("User: ${req.userId.take(12)} • ${formatTimestamp(req.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                            val terminal = req.status in listOf(
                                WithdrawalStatus.PAID.name,
                                WithdrawalStatus.REJECTED.name,
                                WithdrawalStatus.CANCELLED.name,
                                WithdrawalStatus.FAILED.name
                            )
                            if (!terminal) {
                                OutlinedTextField(value = payoutRef, onValueChange = { payoutRef = it }, label = { Text("Payout Reference / UTR") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = adminNote, onValueChange = { adminNote = it }, label = { Text("Admin Note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(onClick = { adminViewModel.advanceWithdrawal(req, WithdrawalStatus.UNDER_REVIEW, payoutRef, adminNote) }) {
                                        Text("Review")
                                    }
                                    Button(onClick = { adminViewModel.advanceWithdrawal(req, WithdrawalStatus.PAID, payoutRef.ifBlank { "TXN-${System.currentTimeMillis()}" }, adminNote) }) {
                                        Text("Mark Paid")
                                    }
                                    OutlinedButton(onClick = { adminViewModel.advanceWithdrawal(req, WithdrawalStatus.REJECTED, "", adminNote.ifBlank { "Rejected by admin" }) }) {
                                        Text("Reject")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AdminTab.CONFIG -> {
                item {
                    AdminRewardsAdMobLudoConfigSection(
                        rewardConfigs = rewardConfigs,
                        adMobSettings = adMobSettings,
                        ludoSettings = ludoSettings,
                        onSaveRewardConfig = { adminViewModel.saveRewardConfig(it) },
                        onSaveAdMob = { adminViewModel.saveAdMobSettings(it) },
                        onSaveLudo = { adminViewModel.saveLudoSettings(it) }
                    )
                }
            }

            AdminTab.OPS -> {
                item {
                    AdminOpsSection(
                        supportRequests = supportRequests,
                        adminRoles = adminRoles,
                        onPublishAnnouncement = { t, b, p -> adminViewModel.publishAnnouncement(t, b, p) },
                        onCreateCampaign = { t, s, d, b, r, e -> adminViewModel.createCampaign(t, s, d, b, r, e) },
                        onReplySupport = { id, st, reply -> adminViewModel.replySupport(id, st, reply) },
                        onGrantAdminRole = { uid, email, role -> adminViewModel.grantAdminRole(uid, email, role) }
                    )
                }
            }
        }
    }

    adjustTargetUser?.let { target ->
        var amountText by remember { mutableStateOf("50") }
        var isCredit by remember { mutableStateOf(true) }
        var withdrawable by remember { mutableStateOf(true) }
        var reason by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { adjustTargetUser = null },
            title = { Text("Adjust Wallet: ${target.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = isCredit, onClick = { isCredit = true }, label = { Text("Credit (+)") })
                        FilterChip(selected = !isCredit, onClick = { isCredit = false }, label = { Text("Debit (-)") })
                    }
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("Amount (BCP)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Withdrawable-eligible")
                        Switch(checked = withdrawable, onCheckedChange = { withdrawable = it })
                    }
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Mandatory Audit Reason *") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val amt = amountText.toLongOrNull() ?: 0L
                        if (amt > 0 && reason.trim().length >= 3) {
                            adminViewModel.adjustWallet(target.userId, amt, isCredit, withdrawable, reason.trim())
                            adjustTargetUser = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) { Text("Execute Adjustment") }
            },
            dismissButton = {
                TextButton(onClick = { adjustTargetUser = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AdminMetricCard(title: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 1.dp,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
    }
}
