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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.AccountStatus
import com.example.data.model.BcpWallet
import com.example.data.model.EarningTask
import com.example.data.model.RewardConfig
import com.example.data.model.SubmissionStatus
import com.example.data.model.TransactionSource
import com.example.data.model.UserProfile
import com.example.data.model.WithdrawalSettingsPayload
import com.example.data.model.WithdrawalStatus
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatBcp
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent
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
    val recentTransactions by adminViewModel.recentTransactions.collectAsState()
    val tasks by adminViewModel.tasks.collectAsState()
    val submissions by adminViewModel.submissions.collectAsState()
    val withdrawals by adminViewModel.withdrawals.collectAsState()
    val ludoRooms by adminViewModel.ludoRooms.collectAsState()
    val supportRequests by adminViewModel.supportRequests.collectAsState()
    val adminRoles by adminViewModel.adminRoles.collectAsState()
    val auditLogs by adminViewModel.auditLogs.collectAsState()
    val adMobSettings by adminViewModel.adMobSettings.collectAsState()
    val ludoSettings by adminViewModel.ludoSettings.collectAsState()
    val appConfig by adminViewModel.appConfig.collectAsState()
    val referralSettings by adminViewModel.referralSettings.collectAsState()
    val removeAdsSettings by adminViewModel.removeAdsSettings.collectAsState()
    val allReferrals by adminViewModel.allReferrals.collectAsState()

    var adjustTargetUser by remember { mutableStateOf<UserProfile?>(null) }
    var adjustGpTargetUser by remember { mutableStateOf<UserProfile?>(null) }
    var inspectTargetUser by remember { mutableStateOf<UserProfile?>(null) }
    var editingTask by remember { mutableStateOf<EarningTask?>(null) }
    var deleteTaskConfirm by remember { mutableStateOf<EarningTask?>(null) }
    var showGlobalLedger by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Arena3dCard(
                accentColor = MaterialTheme.colorScheme.primary,
                contentPadding = PaddingValues(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Arena3dIconBadge(
                            icon = Icons.Filled.Shield,
                            accent = MaterialTheme.colorScheme.primary,
                            contentDescription = null,
                            size = 40.dp,
                            iconSize = 20.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Admin Control Center", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("Zero-Trust Operations & Audit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (appConfig.maintenanceMode) {
                        StatusPill(
                            text = "MAINTENANCE",
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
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
                val activeUsers = users.count { it.accountStatus == AccountStatus.ACTIVE.name }
                val circulating = wallets.values.sumOf { it.totalBalance }
                val totalEligible = wallets.values.sumOf { it.eligibleBalance }
                val totalAdBcp = wallets.values.sumOf { it.nonCashableBalance }
                val totalGamePoints = wallets.values.sumOf { it.gamePointsBalance }
                val approvedTasks = submissions.count { it.status == SubmissionStatus.APPROVED.name }
                val pendingSubs = submissions.count { it.status == SubmissionStatus.PENDING.name }
                val pendingWithdrawals = withdrawals.count {
                    it.status in listOf(
                        WithdrawalStatus.REQUESTED.name,
                        WithdrawalStatus.PENDING.name,
                        WithdrawalStatus.UNDER_REVIEW.name,
                        WithdrawalStatus.APPROVED.name
                    )
                }
                val paidWithdrawals = withdrawals.count { it.status == WithdrawalStatus.PAID.name }
                val adMobTxList = recentTransactions.filter { it.source == TransactionSource.ADMOB_REWARD.name }

                item {
                    AdminEconomyOverviewCanvasCard(
                        totalEligibleBcp = totalEligible,
                        totalNonCashableBcp = totalAdBcp,
                        totalGamePoints = totalGamePoints,
                        totalReferrals = allReferrals.size,
                        adFreeUsersCount = users.count { it.removeAdsUnlocked }
                    )
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            AdminMetricCard("Users (Active)", "${users.size} ($activeUsers)", Modifier.weight(1f))
                            AdminMetricCard("Circulating BCP", formatBcp(circulating), Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            AdminMetricCard("Tasks (Pend/Appr)", "$pendingSubs / $approvedTasks", Modifier.weight(1f))
                            AdminMetricCard("Payouts (Open/Paid)", "$pendingWithdrawals / $paidWithdrawals", Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            AdminMetricCard("AdMob (Recent)", "${adMobTxList.size} (+${formatBcp(adMobTxList.sumOf { it.amount })})", Modifier.weight(1f))
                            AdminMetricCard("Ludo / Tickets", "${ludoRooms.size} / ${supportRequests.count { it.status != "RESOLVED" }}", Modifier.weight(1f))
                        }
                    }
                }

                item {
                    Arena3dCard(accentColor = EmeraldPrimary, contentPadding = PaddingValues(14.dp)) {
                        SectionHeader(title = "Reward Distribution by Source", subtitle = "Latest ${recentTransactions.size} ledger events")
                        Spacer(Modifier.height(6.dp))
                        val sourceOrder = listOf(
                            TransactionSource.DAILY_CHECKIN.name,
                            TransactionSource.SCRATCH_CARD.name,
                            TransactionSource.SPIN_WHEEL.name,
                            TransactionSource.TASK_REWARD.name,
                            TransactionSource.ADMOB_REWARD.name,
                            TransactionSource.REFERRAL_BONUS.name,
                            TransactionSource.LUDO_MATCH.name
                        )
                        sourceOrder.forEach { src ->
                            val matching = recentTransactions.filter { it.source == src && !it.type.contains("DEBIT") && !it.type.contains("RESERVE") }
                            val unit = if (src == TransactionSource.LUDO_MATCH.name) "GP" else "BCP"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(src.replace("_", " "), style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "${matching.size} tx • ${formatBcp(matching.sumOf { it.amount })} $unit",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (unit == "GP") GamePointsTeal else MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                item { SectionHeader(title = "Immutable Audit Trail", subtitle = "Every admin change is logged") }
                if (auditLogs.isEmpty()) {
                    item { EmptyStateCard("No Audit Events", "Admin wallet adjustments, payouts, and config edits appear here.") }
                } else {
                    items(auditLogs.take(20), key = { it.id }) { log ->
                        Arena3dCard(accentColor = MaterialTheme.colorScheme.outline, contentPadding = PaddingValues(12.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(log.action, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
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

            AdminTab.USERS -> {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !showGlobalLedger,
                            onClick = { showGlobalLedger = false },
                            label = { Text("Users (${users.size})") }
                        )
                        FilterChip(
                            selected = showGlobalLedger,
                            onClick = { showGlobalLedger = true },
                            label = { Text("Global Ledger (${recentTransactions.size})") }
                        )
                    }
                }

                if (!showGlobalLedger) {
                    item {
                        var query by remember { mutableStateOf("") }
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text("Search users by name, email, or UID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        val filtered = users.filter {
                            query.isBlank() ||
                                it.displayName.contains(query, ignoreCase = true) ||
                                it.email.contains(query, ignoreCase = true) ||
                                it.userId.contains(query, ignoreCase = true)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            filtered.forEach { user ->
                                val w = wallets[user.userId] ?: BcpWallet()
                                Arena3dCard(
                                    accentColor = if (user.removeAdsUnlocked) IndigoAccent else MaterialTheme.colorScheme.primary,
                                    contentPadding = PaddingValues(14.dp)
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(user.displayName.ifBlank { "Unnamed" }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                            Text(user.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text("UID: ${user.userId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            StatusPill(user.accountStatus, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                                            if (user.removeAdsUnlocked) {
                                                StatusPill("AD-FREE", IndigoAccent.copy(alpha = 0.16f), IndigoAccent)
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "BCP: ${formatBcp(w.totalBalance)} (Eligible: ${formatBcp(w.eligibleBalance)} • Bonus: ${formatBcp(w.nonCashableBalance)})",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Contest Game Points: ${formatBcp(w.gamePointsBalance)} GP • Invites: ${user.referralCount}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = GamePointsTeal
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        item {
                                            OutlinedButton(onClick = { inspectTargetUser = user }) { Text("Activity") }
                                        }
                                        item {
                                            OutlinedButton(onClick = { adjustTargetUser = user }) { Text("Adjust BCP") }
                                        }
                                        item {
                                            OutlinedButton(onClick = { adjustGpTargetUser = user }) { Text("Adjust GP") }
                                        }
                                        item {
                                            OutlinedButton(onClick = {
                                                val grant = !user.removeAdsUnlocked
                                                adminViewModel.setUserRemoveAds(user.userId, grant, if (grant) "Admin Ad-Free grant" else "Admin Ad-Free revoke")
                                            }) {
                                                Text(if (user.removeAdsUnlocked) "Revoke Ad-Free" else "Grant Ad-Free")
                                            }
                                        }
                                        item {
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
                } else {
                    items(recentTransactions.take(40), key = { "${it.userId}_${it.id}" }) { tx ->
                        val unit = if (tx.currencyBucket == "GAME_POINTS") "GP" else "BCP"
                        Arena3dCard(accentColor = MaterialTheme.colorScheme.outline, contentPadding = PaddingValues(12.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(tx.description, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text(
                                    text = "${tx.amount} $unit (${tx.type})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (unit == "GP") GamePointsTeal else EmeraldPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "User: ${tx.userId.take(12)} • Source: ${tx.source} • ${if (tx.withdrawableEligible) "Eligible" else "Non-Cashable"} • ${formatTimestamp(tx.createdAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            AdminTab.TASKS -> {
                item {
                    var title by remember(editingTask?.id) { mutableStateOf(editingTask?.title ?: "") }
                    var desc by remember(editingTask?.id) { mutableStateOf(editingTask?.description ?: "") }
                    var reward by remember(editingTask?.id) { mutableStateOf((editingTask?.rewardBcp ?: 100L).toString()) }
                    var url by remember(editingTask?.id) { mutableStateOf(editingTask?.externalUrl ?: "") }
                    var withdrawable by remember(editingTask?.id) { mutableStateOf(editingTask?.withdrawableEligible ?: true) }
                    var requiresRef by remember(editingTask?.id) { mutableStateOf(editingTask?.requiresReference ?: true) }
                    var requiresUrl by remember(editingTask?.id) { mutableStateOf(editingTask?.requiresUrl ?: false) }

                    Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(16.dp)) {
                        SectionHeader(
                            title = if (editingTask == null) "Create Earning Task" else "Edit Task: ${editingTask!!.title}",
                            actionText = if (editingTask != null) "Cancel Edit" else null,
                            onActionClick = if (editingTask != null) { { editingTask = null } } else null
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Task Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Instructions & Description") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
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
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Require Proof URL")
                            Switch(checked = requiresUrl, onCheckedChange = { requiresUrl = it })
                        }
                        Spacer(Modifier.height(8.dp))
                        Tactile3dButton(
                            text = if (editingTask == null) "Publish Task" else "Update Task",
                            onClick = {
                                val r = reward.toLongOrNull() ?: 50L
                                if (title.isNotBlank() && desc.isNotBlank()) {
                                    adminViewModel.saveTask(
                                        editingTask?.id, title, desc, desc, editingTask?.category ?: "SPONSORED",
                                        r, withdrawable, requiresRef, requiresUrl, url, editingTask?.active ?: true
                                    )
                                    editingTask = null
                                    title = ""
                                    desc = ""
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            skirtColor = BrandBlueSkirt,
                            height = 46.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("admin_create_task_button")
                        )
                    }
                }

                item { SectionHeader(title = "Manage All Tasks (${tasks.size})", subtitle = "Edit, activate/deactivate, or permanently delete") }
                items(tasks, key = { it.id }) { task ->
                    Arena3dCard(accentColor = if (task.active) EmeraldPrimary else MaterialTheme.colorScheme.outline, contentPadding = PaddingValues(14.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("${task.title} (+${task.rewardBcp} BCP)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            StatusPill(
                                text = if (task.active) "ACTIVE" else "INACTIVE",
                                containerColor = if (task.active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (task.active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(task.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { editingTask = task }) { Text("Edit") }
                            OutlinedButton(onClick = {
                                adminViewModel.saveTask(
                                    task.id, task.title, task.description, task.instructions, task.category,
                                    task.rewardBcp, task.withdrawableEligible, task.requiresReference, task.requiresUrl,
                                    task.externalUrl, !task.active
                                )
                            }) {
                                Text(if (task.active) "Deactivate" else "Activate")
                            }
                            OutlinedButton(onClick = { deleteTaskConfirm = task }) {
                                Text("Delete", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                item { SectionHeader(title = "Submission Review Queue (${submissions.count { it.status == SubmissionStatus.PENDING.name }})") }
                items(submissions.take(25), key = { it.id }) { sub ->
                    var reviewNote by remember(sub.id) { mutableStateOf("") }
                    Arena3dCard(accentColor = GoldAccent, contentPadding = PaddingValues(14.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${sub.taskTitle} (+${sub.rewardBcp} BCP)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            StatusPill(sub.status, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                        Text("User: ${sub.userId.take(12)} • Answer: ${sub.answerText}", style = MaterialTheme.typography.bodyMedium)
                        if (sub.referenceNumber.isNotBlank()) Text("Ref: ${sub.referenceNumber}", style = MaterialTheme.typography.labelSmall)
                        if (sub.proofUrl.isNotBlank()) Text("Proof: ${sub.proofUrl}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        if (sub.status == SubmissionStatus.PENDING.name) {
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(value = reviewNote, onValueChange = { reviewNote = it }, label = { Text("Review Note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(8.dp))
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
                    Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(14.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${req.method} • ${req.amountBcp} BCP", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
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
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(value = payoutRef, onValueChange = { payoutRef = it }, label = { Text("Payout Reference / UTR") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(value = adminNote, onValueChange = { adminNote = it }, label = { Text("Admin Note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(8.dp))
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

            AdminTab.CONFIG -> {
                item {
                    AdminRewardsAdMobLudoConfigSection(
                        rewardConfigs = rewardConfigs,
                        adMobSettings = adMobSettings,
                        ludoSettings = ludoSettings,
                        appConfig = appConfig,
                        onSaveRewardConfig = { adminViewModel.saveRewardConfig(it) },
                        onSaveAdMob = { adminViewModel.saveAdMobSettings(it) },
                        onSaveLudo = { adminViewModel.saveLudoSettings(it) },
                        onSaveAppConfig = { adminViewModel.saveAppConfig(it) }
                    )
                }
                item {
                    AdminRemoveAdsAndReferralSection(
                        removeAdsSettings = removeAdsSettings,
                        referralSettings = referralSettings,
                        allReferrals = allReferrals,
                        onSaveRemoveAdsSettings = { adminViewModel.saveRemoveAdsSettings(it) },
                        onSaveReferralSettings = { adminViewModel.saveReferralSettings(it) }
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

    // Inspect User Activity Modal
    inspectTargetUser?.let { target ->
        val userTx by remember(target.userId) {
            adminViewModel.observeUserTransactions(target.userId)
        }.collectAsState(initial = emptyList())
        val userSubs = submissions.filter { it.userId == target.userId }
        val userWithdrawals = withdrawals.filter { it.userId == target.userId }

        AlertDialog(
            onDismissRequest = { inspectTargetUser = null },
            title = { Text("Activity: ${target.displayName.ifBlank { target.email }}") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(340.dp)) {
                    item {
                        Text(
                            text = "Submissions: ${userSubs.size} (${userSubs.count { it.status == SubmissionStatus.APPROVED.name }} approved) • Withdrawals: ${userWithdrawals.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (userTx.isEmpty()) {
                        item { Text("No transactions recorded yet.", style = MaterialTheme.typography.bodyMedium) }
                    } else {
                        items(userTx.take(25), key = { it.id }) { tx ->
                            val unit = if (tx.currencyBucket == "GAME_POINTS") "GP" else "BCP"
                            Column {
                                Text(
                                    text = "${tx.type} ${tx.amount} $unit (${tx.source})",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${tx.description} • ${if (tx.withdrawableEligible) "Eligible" else "Non-Cashable"} • ${formatTimestamp(tx.createdAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectTargetUser = null }) { Text("Close") }
            }
        )
    }

    // Adjust User BCP Wallet Dialog
    adjustTargetUser?.let { target ->
        var amountText by remember { mutableStateOf("50") }
        var isCredit by remember { mutableStateOf(true) }
        var withdrawable by remember { mutableStateOf(false) }
        var reason by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { adjustTargetUser = null },
            title = { Text("Adjust BCP Wallet: ${target.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Policy Guard: AdMob / Game Points / non-cashable rewards can never be converted or credited as withdrawable balance.",
                        style = MaterialTheme.typography.labelSmall,
                        color = CoralDanger
                    )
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

    // Adjust User Contest Game Points Dialog
    adjustGpTargetUser?.let { target ->
        var amountGpText by remember { mutableStateOf("25") }
        var isCredit by remember { mutableStateOf(true) }
        var reason by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { adjustGpTargetUser = null },
            title = { Text("Adjust Contest GP: ${target.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Isolated Contest Pool: Game Points are strictly non-cashable and can never convert into withdrawable BCP.",
                        style = MaterialTheme.typography.labelSmall,
                        color = GamePointsTeal
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = isCredit, onClick = { isCredit = true }, label = { Text("Grant (+GP)") })
                        FilterChip(selected = !isCredit, onClick = { isCredit = false }, label = { Text("Deduct (-GP)") })
                    }
                    OutlinedTextField(
                        value = amountGpText,
                        onValueChange = { amountGpText = it },
                        label = { Text("Amount (GP)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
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
                        val amt = amountGpText.toLongOrNull() ?: 0L
                        if (amt > 0 && reason.trim().length >= 3) {
                            adminViewModel.adjustGamePoints(target.userId, amt, isCredit, reason.trim())
                            adjustGpTargetUser = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GamePointsTeal, contentColor = Color.White)
                ) { Text("Update Game Points") }
            },
            dismissButton = {
                TextButton(onClick = { adjustGpTargetUser = null }) { Text("Cancel") }
            }
        )
    }

    // Delete Task Confirmation
    deleteTaskConfirm?.let { task ->
        AlertDialog(
            onDismissRequest = { deleteTaskConfirm = null },
            title = { Text("Delete Task?") },
            text = { Text("Permanently remove \"${task.title}\" from Firestore? Past user submissions remain safely in the ledger.") },
            confirmButton = {
                Button(
                    onClick = {
                        adminViewModel.deleteOrDeactivateTask(task.id, permanentDelete = true)
                        deleteTaskConfirm = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete Permanently") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTaskConfirm = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AdminMetricCard(title: String, value: String, modifier: Modifier = Modifier) {
    Arena3dCard(
        accentColor = MaterialTheme.colorScheme.primary,
        contentPadding = PaddingValues(14.dp),
        modifier = modifier
    ) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
    }
}
