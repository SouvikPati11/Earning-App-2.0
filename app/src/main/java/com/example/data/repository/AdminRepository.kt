package com.example.data.repository

import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.AccountStatus
import com.example.data.model.AdClaimRecord
import com.example.data.model.AdCooldownConfigPayload
import com.example.data.model.AdMobAppIdConfigPayload
import com.example.data.model.AdMobAppIdValidator
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdminRole
import com.example.data.model.AdminRoleType
import com.example.data.model.Announcement
import com.example.data.model.AppConfigPayload
import com.example.data.model.AppSetting
import com.example.data.model.AuditLog
import com.example.data.model.BcpWallet
import com.example.data.model.Campaign
import com.example.data.model.CheckinConfigPayload
import com.example.data.model.CmsConfigPayload
import com.example.data.model.EarningTask
import com.example.data.model.GameContestsPayload
import com.example.data.model.LudoRoom
import com.example.data.model.LudoSettingsPayload
import com.example.data.model.MiniGameKeys
import com.example.data.model.HtmlGameConfig
import com.example.data.model.MiniGamesConfigPayload
import com.example.domain.HtmlGamePolicy
import com.example.data.model.QuizConfigPayload
import com.example.data.model.ReferralRecord
import com.example.data.model.ReferralSettingsPayload
import com.example.data.model.RemoveAdsSettingsPayload
import com.example.data.model.RewardConfig
import com.example.data.model.ScratchConfigPayload
import com.example.data.model.SpinSegment
import com.example.data.model.SubmissionStatus
import com.example.data.model.SupportRequest
import com.example.data.model.SupportStatus
import com.example.data.model.TaskSubmission
import com.example.data.model.TaskVerificationMode
import com.example.data.model.TransactionSource
import com.example.data.model.TransactionStatus
import com.example.data.model.TransactionType
import com.example.data.model.UserProfile
import com.example.data.model.WalletTransaction
import com.example.data.model.WithdrawalRequest
import com.example.data.model.WithdrawalSettingsPayload
import com.example.data.model.WithdrawalStatus
import com.example.data.remote.BackendClientProvider
import com.example.data.remote.TrustedNotificationRequest
import com.example.domain.AdCooldownPolicy
import com.example.domain.GamePointsPolicy
import com.example.domain.MiniGamePolicy
import com.example.domain.QuizPolicy
import com.example.domain.SpinWheelPolicy
import com.example.domain.WalletLedgerPolicy
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class AdminRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun requireAdminActor(): Pair<String, String> {
        val user = auth.currentUser ?: throw IllegalStateException("Admin sign-in required.")
        return user.uid to (user.email ?: "admin@bcparena")
    }

    fun observeAllUsers(): Flow<List<UserProfile>> =
        db.collection("users").snapshots().map { snap ->
            snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }

    fun observeAllWallets(): Flow<Map<String, BcpWallet>> =
        db.collection("wallets").snapshots().map { snap ->
            snap.toObjects(BcpWallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .associateBy { it.userId.ifBlank { it.id } }
        }

    fun observeAllTransactions(): Flow<List<WalletTransaction>> =
        db.collection("transactions").snapshots().map { snap ->
            snap.toObjects(WalletTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }

    fun observeAllAdClaims(): Flow<List<AdClaimRecord>> =
        db.collectionGroup("ad_claims").snapshots().map { snap ->
            snap.documents.mapNotNull { doc ->
                val claim = doc.toObject(AdClaimRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                claim?.copy(id = doc.reference.path)
            }.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }

    fun observeRecentTransactions(limit: Int = 150): Flow<List<WalletTransaction>> =
        observeAllTransactions().map { it.take(limit) }

    fun observeUserTransactions(userId: String): Flow<List<WalletTransaction>> =
        db.collection("transactions")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(WalletTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeAllTasks(): Flow<List<EarningTask>> =
        db.collection("tasks").snapshots().map { snap ->
            snap.toObjects(EarningTask::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }

    fun observePendingSubmissions(): Flow<List<TaskSubmission>> =
        db.collection("task_submissions").snapshots().map { snap ->
            snap.toObjects(TaskSubmission::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }

    fun observeAllWithdrawals(): Flow<List<WithdrawalRequest>> =
        db.collection("withdrawals").snapshots().map { snap ->
            snap.toObjects(WithdrawalRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }

    fun observeAllLudoRooms(): Flow<List<LudoRoom>> =
        db.collection("ludo_rooms").snapshots().map { snap ->
            snap.toObjects(LudoRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }

    fun observeAllSupportRequests(): Flow<List<SupportRequest>> =
        db.collection("support_requests").snapshots().map { snap ->
            snap.toObjects(SupportRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }

    fun observeAdminRoles(): Flow<List<AdminRole>> =
        db.collection("admins").snapshots().map { snap ->
            snap.toObjects(AdminRole::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }

    fun observeAuditLogs(): Flow<List<AuditLog>> =
        db.collection("audit_logs").snapshots().map { snap ->
            snap.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }

    fun observeAllAnnouncements(): Flow<List<Announcement>> =
        db.collection("announcements").snapshots().map { snap ->
            snap.toObjects(Announcement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }

    fun observeAllCampaigns(): Flow<List<Campaign>> =
        db.collection("campaigns").snapshots().map { snap ->
            snap.toObjects(Campaign::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }

    fun observeAdMobSettings(): Flow<AdMobSettingsPayload> =
        db.collection("app_settings").document("admob").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try { json.decodeFromString<AdMobSettingsPayload>(setting.payloadJson) } catch (_: Exception) { AdMobSettingsPayload() }
            } else AdMobSettingsPayload()
        }

    fun observeAdMobAppIdConfig(): Flow<AdMobAppIdConfigPayload> =
        db.collection("admin_config").document("admob").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try { json.decodeFromString<AdMobAppIdConfigPayload>(setting.payloadJson) } catch (_: Exception) { AdMobAppIdConfigPayload() }
            } else AdMobAppIdConfigPayload()
        }

    fun observeLudoSettings(): Flow<LudoSettingsPayload> =
        db.collection("app_settings").document("ludo").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try { json.decodeFromString<LudoSettingsPayload>(setting.payloadJson) } catch (_: Exception) { LudoSettingsPayload() }
            } else LudoSettingsPayload()
        }

    fun observeAppConfig(): Flow<AppConfigPayload> =
        db.collection("app_settings").document("app_config").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try { json.decodeFromString<AppConfigPayload>(setting.payloadJson) } catch (_: Exception) { AppConfigPayload() }
            } else AppConfigPayload()
        }

    fun observeReferralSettings(): Flow<ReferralSettingsPayload> =
        db.collection("app_settings").document("referral").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try { json.decodeFromString<ReferralSettingsPayload>(setting.payloadJson) } catch (_: Exception) { ReferralSettingsPayload() }
            } else ReferralSettingsPayload()
        }

    fun observeRemoveAdsSettings(): Flow<RemoveAdsSettingsPayload> =
        db.collection("app_settings").document("remove_ads").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try { json.decodeFromString<RemoveAdsSettingsPayload>(setting.payloadJson) } catch (_: Exception) { RemoveAdsSettingsPayload() }
            } else RemoveAdsSettingsPayload()
        }

    fun observeAllReferrals(): Flow<List<ReferralRecord>> =
        db.collection("referrals").snapshots().map { snap ->
            snap.toObjects(ReferralRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }

    fun observeAllReferralPayouts(): Flow<List<ReferralRecord>> =
        db.collection("referral_payouts").snapshots().map { snap ->
            snap.toObjects(ReferralRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }

    fun observeAdCooldownConfig(): Flow<AdCooldownConfigPayload> =
        db.collection("app_settings").document("ad_cooldowns").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try { json.decodeFromString<AdCooldownConfigPayload>(setting.payloadJson) } catch (_: Exception) { AdCooldownConfigPayload() }
            } else AdCooldownConfigPayload()
        }

    fun observeGameContests(): Flow<GameContestsPayload> =
        db.collection("app_settings").document("contests").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try { json.decodeFromString<GameContestsPayload>(setting.payloadJson) } catch (_: Exception) { GameContestsPayload() }
            } else GameContestsPayload()
        }

    fun observeCmsConfig(): Flow<CmsConfigPayload> =
        db.collection("app_settings").document("cms").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try { json.decodeFromString<CmsConfigPayload>(setting.payloadJson) } catch (_: Exception) { CmsConfigPayload() }
            } else CmsConfigPayload()
        }

    fun observeWithdrawalSettings(): Flow<WithdrawalSettingsPayload> =
        db.collection("app_settings").document("withdrawal").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try { json.decodeFromString<WithdrawalSettingsPayload>(setting.payloadJson) } catch (_: Exception) { WithdrawalSettingsPayload() }
            } else WithdrawalSettingsPayload()
        }

    fun observeMiniGamesConfig(): Flow<MiniGamesConfigPayload> =
        db.collection("app_settings").document("mini_games").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try { json.decodeFromString<MiniGamesConfigPayload>(setting.payloadJson) } catch (_: Exception) { MiniGamesConfigPayload() }
            } else MiniGamesConfigPayload()
        }

    fun observeQuizConfig(): Flow<QuizConfigPayload> =
        db.collection("app_settings").document("quiz_config").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try { json.decodeFromString<QuizConfigPayload>(setting.payloadJson) } catch (_: Exception) { QuizConfigPayload() }
            } else QuizConfigPayload()
        }

    fun observeHtmlGames(): Flow<List<HtmlGameConfig>> =
        db.collection("html_games").snapshots().map { snap ->
            snap.toObjects(HtmlGameConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedWith(compareBy({ it.displayOrder }, { it.title.lowercase() }))
        }

    private suspend fun writeAuditLog(
        action: String,
        targetType: String,
        targetId: String,
        reason: String
    ) {
        val (actorUid, actorEmail) = requireAdminActor()
        val logId = "audit_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        db.collection("audit_logs").document(logId).set(
            mapOf(
                "actorUserId" to actorUid,
                "actorEmail" to actorEmail.take(200),
                "action" to action.take(80),
                "targetType" to targetType.take(60),
                "targetId" to targetId.take(128),
                "reason" to reason.ifBlank { "Operational update" }.take(300),
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    private suspend fun notifyUser(
        userId: String,
        title: String,
        body: String,
        category: String,
        deepLinkRoute: String
    ) {
        val notifId = "notif_${UUID.randomUUID().toString().replace("-", "").take(14)}"
        db.collection("users").document(userId).collection("notifications").document(notifId).set(
            mapOf(
                "userId" to userId,
                "title" to title.take(120),
                "body" to body.take(500),
                "category" to category.take(40),
                "deepLinkRoute" to deepLinkRoute.take(120),
                "read" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        BackendClientProvider.createOrNull(auth)?.let { api ->
            try {
                api.sendAdminPush(TrustedNotificationRequest(userId, title, body, category, deepLinkRoute))
            } catch (_: Exception) { }
        }
    }

    suspend fun updateUserStatus(targetUserId: String, status: AccountStatus, reason: String): Result<Unit> {
        if (reason.trim().length < 3) return Result.failure(IllegalArgumentException("Audit reason required (min 3 chars)."))
        return try {
            requireAdminActor()
            db.collection("users").document(targetUserId).update(
                mapOf("accountStatus" to status.name, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            writeAuditLog("USER_STATUS_${status.name}", "USER", targetUserId, reason.trim())
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$targetUserId")
            Result.failure(e)
        }
    }

    suspend fun updateUserDisplayName(targetUserId: String, displayName: String, reason: String): Result<Unit> {
        val cleaned = displayName.trim().take(80)
        if (cleaned.isEmpty()) return Result.failure(IllegalArgumentException("Display name cannot be empty."))
        return try {
            requireAdminActor()
            db.collection("users").document(targetUserId).update(
                mapOf("displayName" to cleaned, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            writeAuditLog("USER_NAME_UPDATE", "USER", targetUserId, reason.ifBlank { "Updated display name to $cleaned" })
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$targetUserId")
            Result.failure(e)
        }
    }

    suspend fun adjustUserWallet(
        targetUserId: String,
        amountBcp: Long,
        isCredit: Boolean,
        withdrawableEligible: Boolean,
        reason: String
    ): Result<Unit> {
        WalletLedgerPolicy.validateAdminWalletAdjustment(amountBcp, isCredit, withdrawableEligible, reason)
            .onFailure { return Result.failure(it) }

        val walletRef = db.collection("wallets").document(targetUserId)
        val userRef = db.collection("users").document(targetUserId)
        val idem = "adj_${UUID.randomUUID().toString().replace("-", "").take(14)}"
        val txRef = db.collection("transactions").document("tx_$idem")

        return try {
            requireAdminActor()
            db.runTransaction { tx ->
                // All reads strictly before writes
                val snap = tx.get(walletRef)
                val userSnap = tx.get(userRef)

                val eligible = snap.getLong("eligibleBalance") ?: 0L
                val nonCashable = snap.getLong("nonCashableBalance") ?: 0L
                val lifetimeEarned = snap.getLong("lifetimeEarned") ?: 0L
                val pending = snap.getLong("pendingReserved") ?: 0L
                val lifetimeWithdrawn = snap.getLong("lifetimeWithdrawn") ?: 0L

                val newEligible: Long
                val newNonCashable: Long
                val newLifetime: Long

                if (isCredit) {
                    newEligible = if (withdrawableEligible) eligible + amountBcp else eligible
                    newNonCashable = if (!withdrawableEligible) nonCashable + amountBcp else nonCashable
                    newLifetime = lifetimeEarned + amountBcp
                } else {
                    val total = eligible + nonCashable
                    if (total < amountBcp) throw IllegalStateException("Cannot debit $amountBcp BCP; user only has $total BCP.")
                    val fromNonCashable = minOf(nonCashable, amountBcp)
                    val fromEligible = amountBcp - fromNonCashable
                    newNonCashable = nonCashable - fromNonCashable
                    newEligible = eligible - fromEligible
                    newLifetime = lifetimeEarned
                }
                val newTotal = newEligible + newNonCashable

                if (!snap.exists()) {
                    tx.set(
                        walletRef,
                        mapOf(
                            "userId" to targetUserId,
                            "totalBalance" to newTotal,
                            "eligibleBalance" to newEligible,
                            "nonCashableBalance" to newNonCashable,
                            "pendingReserved" to pending,
                            "lifetimeEarned" to newLifetime,
                            "lifetimeWithdrawn" to lifetimeWithdrawn,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    tx.update(
                        walletRef,
                        mapOf(
                            "totalBalance" to newTotal,
                            "eligibleBalance" to newEligible,
                            "nonCashableBalance" to newNonCashable,
                            "lifetimeEarned" to newLifetime,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                if (isCredit && userSnap.exists()) {
                    val prevEarned = userSnap.getLong("totalBcpEarned") ?: 0L
                    tx.update(
                        userRef,
                        mapOf(
                            "totalBcpEarned" to prevEarned + amountBcp,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                tx.set(
                    txRef,
                    mapOf(
                        "userId" to targetUserId,
                        "type" to (if (isCredit) TransactionType.ADJUSTMENT.name else TransactionType.REVERSAL.name),
                        "source" to TransactionSource.ADMIN_ADJUSTMENT.name,
                        "amount" to amountBcp,
                        "withdrawableEligible" to withdrawableEligible,
                        "status" to TransactionStatus.COMPLETED.name,
                        "description" to (if (isCredit) "Admin credit: ${reason.trim()}" else "Admin reversal: ${reason.trim()}").take(240),
                        "idempotencyKey" to idem,
                        "balanceAfter" to newTotal,
                        "adminReason" to reason.trim().take(240),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            notifyUser(
                targetUserId,
                if (isCredit) "BCP Wallet Credited" else "BCP Wallet Adjusted",
                "${if (isCredit) "+" else "-"}$amountBcp BCP (${reason.trim()})",
                "REWARD_CREDITED",
                "wallet"
            )
            writeAuditLog(if (isCredit) "WALLET_CREDIT" else "WALLET_REVERSAL", "WALLET", targetUserId, "$amountBcp BCP: ${reason.trim()}")
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, walletRef.path)
            Result.failure(e)
        }
    }

    suspend fun createOrUpdateTask(
        existingId: String?,
        title: String,
        description: String,
        instructions: String,
        category: String,
        rewardBcp: Long,
        withdrawableEligible: Boolean,
        verificationMode: String,
        requiresScreenshot: Boolean,
        requiresText: Boolean,
        requiresReference: Boolean,
        requiresUrl: Boolean,
        externalUrl: String,
        active: Boolean
    ): Result<Unit> {
        if (title.trim().length < 2) return Result.failure(IllegalArgumentException("Task title must be at least 2 characters."))
        if (description.trim().length < 2) return Result.failure(IllegalArgumentException("Description must be at least 2 characters."))
        val resolvedInstructions = instructions.trim().ifBlank { description.trim() }
        if (resolvedInstructions.length < 2) return Result.failure(IllegalArgumentException("Instructions must be at least 2 characters."))
        if (rewardBcp !in 1L..1_000_000L) return Result.failure(IllegalArgumentException("Reward must be between 1 and 1,000,000 BCP."))
        val normalizedMode = if (verificationMode == TaskVerificationMode.AUTOMATIC.name) {
            TaskVerificationMode.AUTOMATIC.name
        } else {
            TaskVerificationMode.MANUAL.name
        }
        val taskId = existingId ?: "task_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val ref = db.collection("tasks").document(taskId)
        return try {
            requireAdminActor()
            val cleanedUrl = externalUrl.trim().take(500)
            if (existingId == null) {
                val payload = mapOf(
                    "title" to title.trim().take(120),
                    "description" to description.trim().take(500),
                    "instructions" to resolvedInstructions.take(1500),
                    "category" to category.trim().ifBlank { "GENERAL" }.take(40),
                    "rewardBcp" to rewardBcp,
                    "withdrawableEligible" to withdrawableEligible,
                    "verificationMode" to normalizedMode,
                    "requiresScreenshot" to requiresScreenshot,
                    "requiresText" to requiresText,
                    "requiresReference" to requiresReference,
                    "requiresUrl" to requiresUrl,
                    "externalUrl" to cleanedUrl,
                    "active" to active,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
                writeAuditLog("TASK_CREATE", "TASK", taskId, "Created task ${title.trim()} ($rewardBcp BCP, $normalizedMode)")
            } else {
                val payload = mapOf<String, Any>(
                    "title" to title.trim().take(120),
                    "description" to description.trim().take(500),
                    "instructions" to resolvedInstructions.take(1500),
                    "category" to category.trim().ifBlank { "GENERAL" }.take(40),
                    "rewardBcp" to rewardBcp,
                    "withdrawableEligible" to withdrawableEligible,
                    "verificationMode" to normalizedMode,
                    "requiresScreenshot" to requiresScreenshot,
                    "requiresText" to requiresText,
                    "requiresReference" to requiresReference,
                    "requiresUrl" to requiresUrl,
                    "externalUrl" to cleanedUrl,
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.update(payload).await()
                writeAuditLog("TASK_UPDATE", "TASK", taskId, "Updated task ${title.trim()}")
            }
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun deleteOrDeactivateTask(taskId: String, permanentDelete: Boolean): Result<Unit> {
        val ref = db.collection("tasks").document(taskId)
        return try {
            requireAdminActor()
            if (permanentDelete) {
                ref.delete().await()
                writeAuditLog("TASK_DELETE", "TASK", taskId, "Permanently deleted task")
            } else {
                ref.update(mapOf("active" to false, "updatedAt" to FieldValue.serverTimestamp())).await()
                writeAuditLog("TASK_DEACTIVATE", "TASK", taskId, "Deactivated task")
            }
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun reviewTaskSubmission(
        submission: TaskSubmission,
        approve: Boolean,
        reviewNote: String
    ): Result<Unit> {
        val (adminUid, _) = try { requireAdminActor() } catch (e: Exception) { return Result.failure(e) }
        val subRef = db.collection("task_submissions").document(submission.id)
        val walletRef = db.collection("wallets").document(submission.userId)
        val userRef = db.collection("users").document(submission.userId)
        val txId = "tx_task_${submission.id}"
        val txRef = db.collection("transactions").document(txId)
        val refSettingsRef = db.collection("app_settings").document("referral")

        return try {
            db.runTransaction { tx ->
                // Execute ALL reads before ANY writes
                val subSnap = tx.get(subRef)
                val existingTx = if (approve) tx.get(txRef) else null
                val walletSnap = if (approve) tx.get(walletRef) else null
                val userSnap = if (approve) tx.get(userRef) else null
                val refSettingsSnap = if (approve) tx.get(refSettingsRef) else null

                if (subSnap.getString("status") != SubmissionStatus.PENDING.name) {
                    throw IllegalStateException("Submission already reviewed.")
                }
                if (approve && existingTx?.exists() == true) {
                    throw IllegalStateException("Reward already credited.")
                }

                val newStatus = if (approve) SubmissionStatus.APPROVED.name else SubmissionStatus.REJECTED.name
                val subUpdate = mutableMapOf<String, Any>(
                    "status" to newStatus,
                    "reviewedBy" to adminUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (reviewNote.isNotBlank()) subUpdate["reviewNote"] = reviewNote.trim().take(300)
                tx.update(subRef, subUpdate)

                if (approve && walletSnap != null) {
                    val eligible = walletSnap.getLong("eligibleBalance") ?: 0L
                    val nonCashable = walletSnap.getLong("nonCashableBalance") ?: 0L
                    val lifetimeEarned = walletSnap.getLong("lifetimeEarned") ?: 0L
                    val pending = walletSnap.getLong("pendingReserved") ?: 0L
                    val lifetimeWithdrawn = walletSnap.getLong("lifetimeWithdrawn") ?: 0L

                    val newEligible = if (submission.withdrawableEligible) eligible + submission.rewardBcp else eligible
                    val newNonCashable = if (!submission.withdrawableEligible) nonCashable + submission.rewardBcp else nonCashable
                    val newTotal = newEligible + newNonCashable

                    if (!walletSnap.exists()) {
                        tx.set(
                            walletRef,
                            mapOf(
                                "userId" to submission.userId,
                                "totalBalance" to newTotal,
                                "eligibleBalance" to newEligible,
                                "nonCashableBalance" to newNonCashable,
                                "pendingReserved" to pending,
                                "lifetimeEarned" to lifetimeEarned + submission.rewardBcp,
                                "lifetimeWithdrawn" to lifetimeWithdrawn,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    } else {
                        tx.update(
                            walletRef,
                            mapOf(
                                "totalBalance" to newTotal,
                                "eligibleBalance" to newEligible,
                                "nonCashableBalance" to newNonCashable,
                                "lifetimeEarned" to lifetimeEarned + submission.rewardBcp,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }

                    if (userSnap != null && userSnap.exists()) {
                        val prevEarned = userSnap.getLong("totalBcpEarned") ?: 0L
                        tx.update(
                            userRef,
                            mapOf(
                                "totalBcpEarned" to prevEarned + submission.rewardBcp,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }

                    tx.set(
                        txRef,
                        mapOf(
                            "userId" to submission.userId,
                            "type" to TransactionType.CREDIT.name,
                            "source" to TransactionSource.TASK_REWARD.name,
                            "amount" to submission.rewardBcp,
                            "withdrawableEligible" to submission.withdrawableEligible,
                            "status" to TransactionStatus.COMPLETED.name,
                            "description" to "Task approved: ${submission.taskTitle}".take(240),
                            "referenceId" to submission.id,
                            "idempotencyKey" to "task_${submission.id}",
                            "balanceAfter" to newTotal,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )

                    if (userSnap != null && userSnap.exists() && submission.rewardBcp > 0L) {
                        val chain = (userSnap.get("referralChain") as? List<*>)
                            ?.mapNotNull { it as? String }
                            .orEmpty()
                        if (chain.isNotEmpty()) {
                            val rawRefJson = refSettingsSnap?.getString("payloadJson")
                            val refSettings = if (!rawRefJson.isNullOrBlank()) {
                                runCatching { json.decodeFromString<ReferralSettingsPayload>(rawRefJson) }
                                    .getOrDefault(ReferralSettingsPayload())
                            } else {
                                ReferralSettingsPayload()
                            }
                            val commPayouts = com.example.domain.ReferralPolicy.resolveCommissionPayouts(
                                submission.userId,
                                chain,
                                submission.rewardBcp,
                                refSettings
                            )
                            val referredName = (userSnap.getString("displayName") ?: "Student").ifBlank { "Student" }.take(80)
                            val refCode = (userSnap.getString("referredByCode") ?: userSnap.getString("referralCode") ?: "COMM")
                                .ifBlank { "COMM" }
                                .take(32)
                                .let { if (it.length < 4) "COMM" else it }
                            val baseKey = com.example.domain.WalletLedgerPolicy.sanitizeKey("task_${submission.id}")
                            commPayouts.forEach { (level, pair) ->
                                val (ancestorUid, commBcp) = pair
                                val docId = com.example.domain.WalletLedgerPolicy
                                    .sanitizeKey("comm_${baseKey}_L$level")
                                    .take(128)
                                tx.set(
                                    db.collection("referral_payouts").document(docId),
                                    mapOf(
                                        "referrerUserId" to ancestorUid,
                                        "referredUserId" to submission.userId,
                                        "referredUserName" to referredName,
                                        "referralCode" to refCode,
                                        "level" to level.toLong(),
                                        "referrerRewardBcp" to commBcp,
                                        "refereeRewardBcp" to 0L,
                                        "withdrawableEligible" to refSettings.rewardWithdrawableEligible,
                                        "status" to "PENDING_REFERRER_CLAIM",
                                        "createdAt" to FieldValue.serverTimestamp()
                                    )
                                )
                            }
                        }
                    }
                }
            }.await()

            notifyUser(
                submission.userId,
                if (approve) "Task Approved (+${submission.rewardBcp} BCP)" else "Task Rejected",
                if (approve) "${submission.taskTitle} verified and credited to your BCP Wallet."
                else "${submission.taskTitle}: ${reviewNote.ifBlank { "Submission did not meet instructions." }}",
                if (approve) "TASK_APPROVED" else "TASK_REJECTED",
                "tasks"
            )
            writeAuditLog(
                if (approve) "TASK_APPROVE" else "TASK_REJECT",
                "TASK_SUBMISSION",
                submission.id,
                reviewNote.ifBlank { if (approve) "Approved" else "Rejected" }
            )
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, subRef.path)
            Result.failure(e)
        }
    }

    suspend fun advanceWithdrawalStatus(
        request: WithdrawalRequest,
        targetStatus: WithdrawalStatus,
        paymentReference: String,
        adminNote: String
    ): Result<Unit> {
        val (adminUid, _) = try { requireAdminActor() } catch (e: Exception) { return Result.failure(e) }
        val wdRef = db.collection("withdrawals").document(request.id)
        val walletRef = db.collection("wallets").document(request.userId)
        val origTxRef = db.collection("transactions").document("tx_${request.idempotencyKey}")
        val paidKey = "wd_paid_${request.id}"
        val paidTxRef = db.collection("transactions").document("tx_$paidKey")
        val relKey = "wd_rel_${request.id}"
        val relTxRef = db.collection("transactions").document("tx_$relKey")

        return try {
            db.runTransaction { tx ->
                // Execute ALL reads strictly before ANY writes
                val wdSnap = tx.get(wdRef)
                val walletSnap = tx.get(walletRef)
                val origTxSnap = tx.get(origTxRef)
                val paidTxSnap = if (targetStatus == WithdrawalStatus.PAID) tx.get(paidTxRef) else null
                val relTxSnap = if (targetStatus == WithdrawalStatus.REJECTED || targetStatus == WithdrawalStatus.FAILED) tx.get(relTxRef) else null

                val current = wdSnap.getString("status") ?: ""
                if (current in listOf(WithdrawalStatus.PAID.name, WithdrawalStatus.REJECTED.name, WithdrawalStatus.CANCELLED.name)) {
                    throw IllegalStateException("Withdrawal is already in terminal state ($current).")
                }
                if (targetStatus == WithdrawalStatus.PAID && paymentReference.trim().length < 2) {
                    throw IllegalArgumentException("Payment reference required when marking PAID.")
                }
                if (targetStatus == WithdrawalStatus.PAID && paidTxSnap?.exists() == true) {
                    throw IllegalStateException("Duplicate payout blocked.")
                }

                val wdUpdate = mutableMapOf<String, Any>(
                    "status" to targetStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (paymentReference.isNotBlank()) wdUpdate["paymentReference"] = paymentReference.trim().take(120)
                if (adminNote.isNotBlank()) wdUpdate["adminNote"] = adminNote.trim().take(300)
                if (targetStatus == WithdrawalStatus.PAID) wdUpdate["paidAt"] = FieldValue.serverTimestamp()
                tx.update(wdRef, wdUpdate)

                val eligible = walletSnap.getLong("eligibleBalance") ?: 0L
                val nonCashable = walletSnap.getLong("nonCashableBalance") ?: 0L
                val pending = walletSnap.getLong("pendingReserved") ?: 0L
                val lifetimeWithdrawn = walletSnap.getLong("lifetimeWithdrawn") ?: 0L

                if (targetStatus == WithdrawalStatus.PAID) {
                    val newPending = (pending - request.amountBcp).coerceAtLeast(0L)
                    tx.update(
                        walletRef,
                        mapOf(
                            "pendingReserved" to newPending,
                            "lifetimeWithdrawn" to lifetimeWithdrawn + request.amountBcp,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    if (origTxSnap.exists()) {
                        tx.update(origTxRef, mapOf("status" to TransactionStatus.COMPLETED.name, "updatedAt" to FieldValue.serverTimestamp()))
                    }
                    tx.set(
                        paidTxRef,
                        mapOf(
                            "userId" to request.userId,
                            "type" to TransactionType.WITHDRAWAL_PAID.name,
                            "source" to TransactionSource.WITHDRAWAL.name,
                            "amount" to request.amountBcp,
                            "withdrawableEligible" to true,
                            "status" to TransactionStatus.COMPLETED.name,
                            "description" to "Paid ${request.method} ref: ${paymentReference.trim()}".take(240),
                            "referenceId" to request.id,
                            "idempotencyKey" to paidKey,
                            "balanceAfter" to (eligible + nonCashable),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    val payRecRef = db.collection("payment_records").document("pay_${request.id}")
                    tx.set(
                        payRecRef,
                        mapOf(
                            "withdrawalId" to request.id,
                            "userId" to request.userId,
                            "method" to request.method,
                            "amountBcp" to request.amountBcp,
                            "payoutAmount" to request.estimatedPayoutAmount,
                            "currencyCode" to request.currencyCode,
                            "paymentReference" to paymentReference.trim().take(120),
                            "processedBy" to adminUid,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else if (targetStatus == WithdrawalStatus.REJECTED || targetStatus == WithdrawalStatus.FAILED) {
                    if (relTxSnap?.exists() == false) {
                        val newEligible = eligible + request.amountBcp
                        val newTotal = newEligible + nonCashable
                        val newPending = (pending - request.amountBcp).coerceAtLeast(0L)
                        tx.update(
                            walletRef,
                            mapOf(
                                "totalBalance" to newTotal,
                                "eligibleBalance" to newEligible,
                                "pendingReserved" to newPending,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        if (origTxSnap.exists()) {
                            tx.update(origTxRef, mapOf("status" to TransactionStatus.REVERSED.name, "updatedAt" to FieldValue.serverTimestamp()))
                        }
                        tx.set(
                            relTxRef,
                            mapOf(
                                "userId" to request.userId,
                                "type" to TransactionType.WITHDRAWAL_RELEASE.name,
                                "source" to TransactionSource.WITHDRAWAL.name,
                                "amount" to request.amountBcp,
                                "withdrawableEligible" to true,
                                "status" to TransactionStatus.COMPLETED.name,
                                "description" to "Withdrawal ${targetStatus.name}: funds released (${adminNote.ifBlank { "Rejected" }})".take(240),
                                "referenceId" to request.id,
                                "idempotencyKey" to relKey,
                                "balanceAfter" to newTotal,
                                "createdAt" to FieldValue.serverTimestamp(),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }
            }.await()

            val cat = when (targetStatus) {
                WithdrawalStatus.APPROVED -> "WITHDRAWAL_APPROVED"
                WithdrawalStatus.PAID -> "WITHDRAWAL_PAID"
                WithdrawalStatus.REJECTED, WithdrawalStatus.FAILED -> "WITHDRAWAL_REJECTED"
                else -> "WITHDRAWAL_SUBMITTED"
            }
            notifyUser(
                request.userId,
                "Withdrawal ${targetStatus.name}",
                when (targetStatus) {
                    WithdrawalStatus.PAID -> "Your ${request.amountBcp} BCP withdrawal is PAID (Ref: $paymentReference)."
                    WithdrawalStatus.REJECTED -> "Withdrawal rejected; ${request.amountBcp} BCP returned to wallet. $adminNote"
                    else -> "Status updated to ${targetStatus.name}."
                },
                cat,
                "withdraw"
            )
            writeAuditLog("WITHDRAWAL_${targetStatus.name}", "WITHDRAWAL", request.id, adminNote.ifBlank { targetStatus.name })
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, wdRef.path)
            Result.failure(e)
        }
    }

    suspend fun adjustUserGamePoints(
        targetUserId: String,
        amountGp: Long,
        isCredit: Boolean,
        reason: String
    ): Result<Unit> {
        if (amountGp <= 0L) return Result.failure(IllegalArgumentException("Amount must be positive."))
        if (reason.trim().length < 3) return Result.failure(IllegalArgumentException("Audit reason required (min 3 chars)."))

        val walletRef = db.collection("wallets").document(targetUserId)
        val idem = "gp_adj_${UUID.randomUUID().toString().replace("-", "").take(14)}"
        val txRef = db.collection("transactions").document("tx_$idem")

        return try {
            requireAdminActor()
            db.runTransaction { tx ->
                val snap = tx.get(walletRef)
                val currentGp = snap.getLong("gamePointsBalance") ?: 0L
                val newGp = if (isCredit) currentGp + amountGp else {
                    if (currentGp < amountGp) throw IllegalStateException("User only has $currentGp GP.")
                    currentGp - amountGp
                }
                if (!snap.exists()) {
                    tx.set(
                        walletRef,
                        mapOf(
                            "userId" to targetUserId,
                            "totalBalance" to 0L,
                            "eligibleBalance" to 0L,
                            "nonCashableBalance" to 0L,
                            "gamePointsBalance" to newGp,
                            "pendingReserved" to 0L,
                            "lifetimeEarned" to 0L,
                            "lifetimeWithdrawn" to 0L,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    tx.update(
                        walletRef,
                        mapOf("gamePointsBalance" to newGp, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
                tx.set(
                    txRef,
                    mapOf(
                        "userId" to targetUserId,
                        "type" to (if (isCredit) TransactionType.GAME_POINTS_CREDIT.name else TransactionType.GAME_POINTS_DEBIT.name),
                        "source" to TransactionSource.GAME_POINTS_BONUS.name,
                        "amount" to amountGp,
                        "withdrawableEligible" to false,
                        "currencyBucket" to "GAME_POINTS",
                        "status" to TransactionStatus.COMPLETED.name,
                        "description" to "Admin Game Points ${if (isCredit) "grant" else "deduction"}: ${reason.trim()}".take(240),
                        "idempotencyKey" to idem,
                        "balanceAfter" to newGp,
                        "adminReason" to reason.trim().take(240),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            writeAuditLog(if (isCredit) "GAME_POINTS_GRANT" else "GAME_POINTS_DEBIT", "WALLET", targetUserId, "$amountGp GP: ${reason.trim()}")
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, walletRef.path)
            Result.failure(e)
        }
    }

    suspend fun setUserRemoveAds(targetUserId: String, unlocked: Boolean, reason: String): Result<Unit> {
        if (reason.trim().length < 3) return Result.failure(IllegalArgumentException("Audit reason required (min 3 chars)."))
        return try {
            requireAdminActor()
            db.collection("users").document(targetUserId).update(
                mapOf("removeAdsUnlocked" to unlocked, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            notifyUser(
                targetUserId,
                if (unlocked) "Ad-Free Unlocked" else "Ad-Free Status Updated",
                if (unlocked) "Admin enabled Ad-Free mode on your account." else "Ad-Free status updated (${reason.trim()}).",
                "ANNOUNCEMENT",
                "profile"
            )
            writeAuditLog("USER_REMOVE_ADS_${if (unlocked) "GRANT" else "REVOKE"}", "USER", targetUserId, reason.trim())
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$targetUserId")
            Result.failure(e)
        }
    }

    suspend fun saveRewardConfig(config: RewardConfig): Result<Unit> {
        val docId = config.featureKey.ifBlank { return Result.failure(IllegalArgumentException("Feature key required.")) }
        if (config.dailyLimit !in 0L..100L) {
            return Result.failure(IllegalArgumentException("Daily cap must be between 0 and 100."))
        }
        if (config.dailyBudgetBcp !in 0L..1_000_000L) {
            return Result.failure(IllegalArgumentException("Daily budget must be between 0 and 1,000,000 BCP."))
        }
        if (config.baseRewardBcp !in 0L..10_000L) {
            return Result.failure(IllegalArgumentException("Base reward must be between 0 and 10,000 BCP."))
        }
        if (docId == "spin_wheel" && config.optionsJson.isNotBlank()) {
            val segments = try {
                json.decodeFromString<List<SpinSegment>>(config.optionsJson)
            } catch (_: Exception) {
                return Result.failure(IllegalArgumentException("Invalid Spin Wheel segments JSON."))
            }
            if (segments.any { it.rewardBcp !in 0L..1000L }) {
                return Result.failure(IllegalArgumentException("Spin Wheel rewards must be between 0 and 1,000 BCP."))
            }
            SpinWheelPolicy.validateSegments(segments).onFailure { return Result.failure(it) }
        }
        if (docId == "daily_checkin" && config.optionsJson.isNotBlank()) {
            val parsed = try {
                json.decodeFromString<CheckinConfigPayload>(config.optionsJson)
            } catch (_: Exception) {
                return Result.failure(IllegalArgumentException("Invalid 7-day check-in configuration."))
            }
            if (parsed.dailyRewards.size != 7 || parsed.dailyRewards.any { it !in 1L..1000L }) {
                return Result.failure(IllegalArgumentException("Daily check-in must define 7 rewards between 1 and 1,000 BCP."))
            }
        }
        if (docId == "scratch_card" && config.optionsJson.isNotBlank()) {
            val parsed = try {
                json.decodeFromString<ScratchConfigPayload>(config.optionsJson)
            } catch (_: Exception) {
                return Result.failure(IllegalArgumentException("Invalid Scratch Card configuration."))
            }
            if (parsed.weightedPrizes.any { it.rewardBcp !in 0L..1000L } || parsed.prizes.any { it !in 0L..1000L }) {
                return Result.failure(IllegalArgumentException("Scratch Card rewards must be between 0 and 1,000 BCP."))
            }
            val enabledWeighted = parsed.weightedPrizes.filter { it.enabled }
            if (parsed.weightedPrizes.isNotEmpty()) {
                if (enabledWeighted.isEmpty()) {
                    return Result.failure(IllegalArgumentException("Enable at least one Scratch Card prize option."))
                }
                val sum = enabledWeighted.sumOf { it.probabilityPercent }
                if (kotlin.math.abs(sum - 100.0) > SpinWheelPolicy.PROBABILITY_TOLERANCE) {
                    return Result.failure(
                        IllegalArgumentException("Enabled Scratch Card probabilities must equal 100.0% (currently ${"%.2f".format(sum)}%).")
                    )
                }
            } else if (parsed.prizes.isEmpty() || parsed.prizes.any { it <= 0L }) {
                return Result.failure(IllegalArgumentException("Scratch Card needs at least one positive BCP prize."))
            }
        }
        val ref = db.collection("reward_configs").document(docId)
        return try {
            requireAdminActor()
            val payload = mapOf(
                "featureKey" to docId,
                "enabled" to config.enabled,
                "dailyLimit" to config.dailyLimit.coerceIn(0L, 100L),
                "dailyBudgetBcp" to config.dailyBudgetBcp.coerceIn(0L, 1_000_000L),
                "withdrawableEligible" to config.withdrawableEligible,
                "baseRewardBcp" to config.baseRewardBcp.coerceIn(0L, 10_000L),
                "streakBonusBcp" to config.streakBonusBcp.coerceAtLeast(0L),
                "requireRewardedAd" to config.requireRewardedAd,
                "cooldownMinutes" to config.cooldownMinutes.coerceIn(0L, 10080L),
                "perUserTotalLimit" to config.perUserTotalLimit.coerceIn(0L, 100000L),
                "optionsJson" to config.optionsJson.takeIf { it.isNotBlank() }?.take(4000),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            ref.set(payload).await()
            writeAuditLog(
                "REWARD_CONFIG_UPDATE",
                "REWARD_CONFIG",
                docId,
                "Updated $docId (base=${config.baseRewardBcp}, limit=${config.dailyLimit}, adGate=${config.requireRewardedAd})"
            )
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun saveWithdrawalSettings(settings: WithdrawalSettingsPayload): Result<Unit> {
        if (settings.bcpToInrRate <= 0.0) {
            return Result.failure(IllegalArgumentException("BCP to INR exchange rate must be > 0."))
        }
        if (settings.bcpToUsdRate <= 0.0) {
            return Result.failure(IllegalArgumentException("BCP to USD exchange rate must be > 0."))
        }
        val cleanProcessing = settings.processingTime.trim().ifBlank { "24–48 hours" }
        val normalizedVouchers = settings.giftVouchers
            .filter { it.bcpAmount >= 10L && it.inrAmount >= 1L }
            .distinctBy { it.bcpAmount to it.inrAmount }
            .sortedBy { it.bcpAmount }
            .ifEmpty { WithdrawalSettingsPayload.defaultGiftVouchers() }
        if (settings.giftVouchers.any { it.bcpAmount < 10L || it.inrAmount < 1L }) {
            return Result.failure(IllegalArgumentException("Gift vouchers require at least 10 BCP and ₹1."))
        }
        val syncedMethods = settings.methods.map { rule ->
            val syncedRate = when (rule.currencyCode.uppercase()) {
                "USD", "USDT" -> settings.bcpToUsdRate
                else -> settings.bcpToInrRate
            }
            rule.copy(exchangeRatePerBcp = syncedRate)
        }
        syncedMethods.forEach { rule ->
            if (rule.exchangeRatePerBcp <= 0.0) {
                return Result.failure(IllegalArgumentException("${rule.method}: exchange rate must be greater than 0."))
            }
            if (rule.feePercent < 0.0 || rule.feePercent > 50.0) {
                return Result.failure(IllegalArgumentException("${rule.method}: fee % must be between 0 and 50."))
            }
            if (rule.minBcp < 10L || rule.maxBcp < rule.minBcp) {
                return Result.failure(IllegalArgumentException("${rule.method}: min BCP must be >= 10 and <= max BCP."))
            }
        }
        val normalized = settings.copy(
            processingTime = cleanProcessing,
            giftVouchers = normalizedVouchers,
            giftCardDenominations = normalizedVouchers.map { it.inrAmount }.distinct().sorted(),
            methods = syncedMethods
        )
        return saveSetting(
            "withdrawal",
            json.encodeToString(normalized),
            "Updated withdrawal system (${normalized.withdrawalStatus}, time=${cleanProcessing})"
        )
    }

    suspend fun saveAdMobSettings(settings: AdMobSettingsPayload): Result<Unit> {
        if (settings.rewardBcpPerAd !in 1L..500L) {
            return Result.failure(IllegalArgumentException("BCP per Ad must be between 1 and 500."))
        }
        if (settings.dailyAdLimit < 1L) {
            return Result.failure(IllegalArgumentException("Daily ad limit must be at least 1."))
        }
        val normalized = settings.copy(
            bannerEnabled = settings.bannerEnabled || settings.homeBannerEnabled || settings.earnBannerEnabled
        )
        val res = saveSetting("admob", json.encodeToString(normalized), "Updated AdMob & Unity Ads mediation & limits")
        if (res.isSuccess) {
            syncAdsEnabledToAppConfig(normalized.adsEnabled)
        }
        return res
    }

    suspend fun saveAdMobAppIdConfig(rawAppId: String): Result<Unit> {
        val (adminUid, _) = try { requireAdminActor() } catch (e: Exception) { return Result.failure(e) }
        val cleanId = AdMobAppIdValidator.normalize(rawAppId)
        val validationError = AdMobAppIdValidator.validateMessage(cleanId)
        if (validationError != null) {
            return Result.failure(IllegalArgumentException(validationError))
        }
        val payload = AdMobAppIdConfigPayload(
            admobAppId = cleanId,
            updatedAtMillis = System.currentTimeMillis()
        )
        val payloadJson = json.encodeToString(payload)
        val ref = db.collection("admin_config").document("admob")
        return try {
            ref.set(
                mapOf(
                    "settingKey" to "admob",
                    "payloadJson" to payloadJson,
                    "updatedBy" to adminUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val label = if (AdMobAppIdValidator.isTestAppId(cleanId)) "test" else "production"
            writeAuditLog("ADMIN_CONFIG_UPDATE", "ADMIN_CONFIG", "admob", "Updated AdMob App ID ($label)")
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    private suspend fun syncAdsEnabledToAppConfig(adsEnabled: Boolean) {
        val (adminUid, _) = try { requireAdminActor() } catch (_: Exception) { return }
        runCatching {
            val ref = db.collection("app_settings").document("app_config")
            val snap = ref.get().await()
            val raw = snap.getString("payloadJson")
            val current = if (!raw.isNullOrBlank()) {
                runCatching { json.decodeFromString<AppConfigPayload>(raw) }.getOrDefault(AppConfigPayload())
            } else AppConfigPayload()
            if (current.adsEnabled != adsEnabled) {
                val updated = current.copy(adsEnabled = adsEnabled)
                ref.set(
                    mapOf(
                        "settingKey" to "app_config",
                        "payloadJson" to json.encodeToString(updated),
                        "updatedBy" to adminUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        }
    }

    private suspend fun syncAdsEnabledToAdMobSettings(adsEnabled: Boolean) {
        val (adminUid, _) = try { requireAdminActor() } catch (_: Exception) { return }
        runCatching {
            val ref = db.collection("app_settings").document("admob")
            val snap = ref.get().await()
            val raw = snap.getString("payloadJson")
            val current = if (!raw.isNullOrBlank()) {
                runCatching { json.decodeFromString<AdMobSettingsPayload>(raw) }.getOrDefault(AdMobSettingsPayload())
            } else AdMobSettingsPayload()
            if (current.adsEnabled != adsEnabled) {
                val updated = current.copy(adsEnabled = adsEnabled)
                ref.set(
                    mapOf(
                        "settingKey" to "admob",
                        "payloadJson" to json.encodeToString(updated),
                        "updatedBy" to adminUid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        }
    }

    suspend fun saveAdCooldownConfig(config: AdCooldownConfigPayload): Result<Unit> {
        AdCooldownPolicy.validateTiers(config.scratchTiers).onFailure { return Result.failure(it) }
        AdCooldownPolicy.validateTiers(config.spinTiers).onFailure { return Result.failure(it) }
        AdCooldownPolicy.validateTiers(config.watchAdTiers).onFailure { return Result.failure(it) }
        return saveSetting("ad_cooldowns", json.encodeToString(config), "Updated Scratch, Spin & Watch Ad tiered rules")
    }

    suspend fun saveLudoSettings(settings: LudoSettingsPayload): Result<Unit> =
        saveSetting("ludo", json.encodeToString(settings), "Updated Ludo game rules & settings")

    suspend fun saveGameContests(payload: GameContestsPayload): Result<Unit> {
        payload.contests.forEach { contest ->
            GamePointsPolicy.validateContestConfig(contest).onFailure { return Result.failure(it) }
        }
        return saveSetting("contests", json.encodeToString(payload), "Updated Game Contests (${payload.contests.size} contests)")
    }

    suspend fun saveMiniGamesConfig(payload: MiniGamesConfigPayload): Result<Unit> {
        val normalized = payload.games.map { rule ->
            val fixedLimit = when (rule.gameKey) {
                MiniGameKeys.TIC_TAC_TOE, MiniGameKeys.QUIZ -> 0L
                else -> rule.timeLimitSeconds.coerceIn(10L, 3600L)
            }
            val cleaned = rule.copy(
                title = rule.title.trim(),
                subtitle = rule.subtitle.trim(),
                timeLimitSeconds = fixedLimit
            )
            MiniGamePolicy.validateRule(cleaned).onFailure { return Result.failure(it) }
            cleaned
        }
        return saveSetting(
            "mini_games",
            json.encodeToString(MiniGamesConfigPayload(games = normalized)),
            "Updated Mini-Games & Ads configuration (${normalized.size} games)"
        )
    }

    suspend fun saveHtmlGame(game: HtmlGameConfig): Result<Unit> {
        return try {
            requireAdminActor()
            val cleaned = game.copy(
                title = game.title.trim(),
                subtitle = game.subtitle.trim(),
                gameUrl = game.gameUrl.trim(),
                imageUrl = game.imageUrl.trim(),
                rewardBcp = game.rewardBcp.coerceIn(0L, 1000L),
                timeLimitSeconds = game.timeLimitSeconds.coerceIn(0L, 3600L),
                displayOrder = game.displayOrder.coerceIn(0L, 1000L)
            )
            HtmlGamePolicy.validateGame(cleaned).onFailure { return Result.failure(it) }
            val docId = cleaned.id.trim().ifBlank {
                "hgame_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            }
            val data = hashMapOf<String, Any>(
                "title" to cleaned.title,
                "subtitle" to cleaned.subtitle,
                "gameUrl" to cleaned.gameUrl,
                "imageUrl" to cleaned.imageUrl,
                "rewardBcp" to cleaned.rewardBcp,
                "timeLimitSeconds" to cleaned.timeLimitSeconds,
                "enabled" to cleaned.enabled,
                "interstitialEnabled" to cleaned.interstitialEnabled,
                "rewardedAdEnabled" to cleaned.rewardedAdEnabled,
                "displayOrder" to cleaned.displayOrder,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("html_games").document(docId).set(data).await()
            writeAuditLog("SAVE_HTML_GAME", "html_game", docId, "Saved HTML game: ${cleaned.title}")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteHtmlGame(gameId: String, title: String = ""): Result<Unit> {
        return try {
            requireAdminActor()
            val docId = gameId.trim()
            if (docId.isBlank()) return Result.failure(IllegalArgumentException("Invalid game ID."))
            db.collection("html_games").document(docId).delete().await()
            writeAuditLog("DELETE_HTML_GAME", "html_game", docId, "Deleted HTML game: ${title.ifBlank { docId }}")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveQuizConfig(payload: QuizConfigPayload): Result<Unit> {
        val cleanedCats = payload.categories.mapIndexed { idx, cat ->
            val trimmed = cat.copy(
                id = cat.id.ifBlank { "cat_${idx + 1}" },
                name = cat.name.trim(),
                description = cat.description.trim(),
                displayOrder = idx
            )
            QuizPolicy.validateCategory(trimmed).onFailure { return Result.failure(it) }
            trimmed
        }
        val cleanedQuestions = payload.questions.mapIndexed { idx, q ->
            val normalizedOpts = q.options.map { it.trim() }.let { opts ->
                if (opts.size >= 4) opts.take(4) else opts + List(4 - opts.size) { "" }
            }
            val cleaned = q.copy(
                id = q.id.ifBlank { "q_${idx + 1}" },
                question = q.question.trim(),
                options = normalizedOpts,
                correctIndex = q.correctIndex.coerceIn(0, 3)
            )
            QuizPolicy.validateQuestion(cleaned).onFailure { return Result.failure(it) }
            cleaned
        }
        return saveSetting(
            "quiz_config",
            json.encodeToString(QuizConfigPayload(payload.bannerEnabled, cleanedCats, cleanedQuestions)),
            "Updated Quiz categories (${cleanedCats.size}) and questions (${cleanedQuestions.size})"
        )
    }

    suspend fun saveReferralSettings(settings: ReferralSettingsPayload): Result<Unit> {
        if (settings.referrerRewardBcp < 0L || settings.refereeRewardBcp < 0L) {
            return Result.failure(IllegalArgumentException("Referral rewards cannot be negative."))
        }
        if (settings.levels.size > 10) {
            return Result.failure(IllegalArgumentException("Maximum 10 referral levels supported."))
        }
        if (settings.levels.any { it.level !in 1..10 || it.rewardBcp < 0L || it.commissionPercent !in 0.0..50.0 }) {
            return Result.failure(IllegalArgumentException("Each referral level must use level 1–10, BCP >= 0, and commission 0–50%."))
        }
        val sortedLevels = settings.levels.sortedBy { it.level }.mapIndexed { idx, r ->
            r.copy(level = idx + 1)
        }
        val normalized = settings.copy(
            referrerRewardBcp = sortedLevels.firstOrNull { it.level == 1 }?.rewardBcp ?: settings.referrerRewardBcp,
            levels = sortedLevels
        )
        return saveSetting("referral", json.encodeToString(normalized), "Updated multi-level Referral rewards & commissions")
    }

    suspend fun saveRemoveAdsSettings(settings: RemoveAdsSettingsPayload): Result<Unit> =
        saveSetting("remove_ads", json.encodeToString(settings), "Updated Remove Ads configuration")

    suspend fun saveCmsConfig(config: CmsConfigPayload): Result<Unit> {
        config.customPages.forEach { page ->
            if (page.title.trim().length < 2) {
                return Result.failure(IllegalArgumentException("Custom page title must be at least 2 characters."))
            }
        }
        return saveSetting("cms", json.encodeToString(config), "Updated User Panel Page & Content CMS")
    }

    suspend fun saveAppConfig(config: AppConfigPayload): Result<Unit> {
        val res = saveSetting("app_config", json.encodeToString(config), "Updated App Config (maintenance=${config.maintenanceMode}, theme=${config.accentThemePreset})")
        if (res.isSuccess) {
            syncAdsEnabledToAdMobSettings(config.adsEnabled)
        }
        return res
    }

    private suspend fun saveSetting(key: String, payloadJson: String, auditReason: String): Result<Unit> {
        val (adminUid, _) = try { requireAdminActor() } catch (e: Exception) { return Result.failure(e) }
        if (payloadJson.length > 16000) {
            return Result.failure(IllegalArgumentException("Configuration exceeds 16KB Firestore limit."))
        }
        val ref = db.collection("app_settings").document(key)
        return try {
            ref.set(
                mapOf(
                    "settingKey" to key,
                    "payloadJson" to payloadJson,
                    "updatedBy" to adminUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            writeAuditLog("SETTING_UPDATE", "APP_SETTING", key, auditReason)
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun publishAnnouncement(title: String, body: String, priority: String): Result<Unit> {
        val (adminUid, _) = try { requireAdminActor() } catch (e: Exception) { return Result.failure(e) }
        val id = "ann_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val ref = db.collection("announcements").document(id)
        return try {
            ref.set(
                mapOf(
                    "title" to title.trim().take(120),
                    "body" to body.trim().take(1000),
                    "priority" to priority,
                    "active" to true,
                    "createdBy" to adminUid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            BackendClientProvider.createOrNull(auth)?.let { api ->
                try { api.sendAdminPush(TrustedNotificationRequest("ALL", title, body, "ADMIN_ANNOUNCEMENT", "notifications")) } catch (_: Exception) { }
            }
            writeAuditLog("ANNOUNCEMENT_PUBLISH", "ANNOUNCEMENT", id, title.trim())
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun replySupportRequest(requestId: String, status: SupportStatus, reply: String): Result<Unit> {
        val ref = db.collection("support_requests").document(requestId)
        return try {
            requireAdminActor()
            val update = mutableMapOf<String, Any>(
                "status" to status.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (reply.isNotBlank()) update["adminReply"] = reply.trim().take(1000)
            ref.update(update).await()
            writeAuditLog("SUPPORT_UPDATE", "SUPPORT_REQUEST", requestId, "Set $status")
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun grantAdminRole(targetUid: String, targetEmail: String, role: AdminRoleType): Result<Unit> {
        val ref = db.collection("admins").document(targetUid.trim())
        return try {
            requireAdminActor()
            ref.set(
                mapOf(
                    "userId" to targetUid.trim(),
                    "email" to targetEmail.trim().take(200),
                    "role" to role.name,
                    "permissions" to listOf(role.name),
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            writeAuditLog("ADMIN_ROLE_GRANT", "ADMIN", targetUid.trim(), "Granted ${role.name} to $targetEmail")
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun toggleAdminRoleActive(targetUid: String, active: Boolean): Result<Unit> {
        val ref = db.collection("admins").document(targetUid.trim())
        return try {
            requireAdminActor()
            ref.update(
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            writeAuditLog(if (active) "ADMIN_ROLE_RESTORE" else "ADMIN_ROLE_REVOKE", "ADMIN", targetUid.trim(), "Set active=$active")
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun toggleAnnouncementActive(announcementId: String, active: Boolean): Result<Unit> {
        val ref = db.collection("announcements").document(announcementId)
        return try {
            requireAdminActor()
            ref.update(
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            writeAuditLog("ANNOUNCEMENT_${if (active) "ACTIVATE" else "PAUSE"}", "ANNOUNCEMENT", announcementId, "Set active=$active")
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun deleteAnnouncement(announcementId: String): Result<Unit> {
        val ref = db.collection("announcements").document(announcementId)
        return try {
            requireAdminActor()
            ref.delete().await()
            writeAuditLog("ANNOUNCEMENT_DELETE", "ANNOUNCEMENT", announcementId, "Deleted announcement")
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun saveCampaign(
        existingId: String?,
        title: String,
        description: String,
        externalUrl: String,
        active: Boolean
    ): Result<Unit> {
        val cleanTitle = title.trim()
        val cleanDesc = description.trim()
        val cleanUrl = externalUrl.trim().take(500)
        if (cleanTitle.length < 2) return Result.failure(IllegalArgumentException("Campaign title too short."))
        if (cleanDesc.length < 2) return Result.failure(IllegalArgumentException("Campaign description too short."))
        val id = existingId ?: "cmp_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val ref = db.collection("campaigns").document(id)
        return try {
            requireAdminActor()
            if (existingId == null) {
                ref.set(
                    mapOf(
                        "title" to cleanTitle.take(120),
                        "description" to cleanDesc.take(500),
                        "externalUrl" to cleanUrl,
                        "sponsorName" to "",
                        "budgetBcp" to 0L,
                        "rewardPerUserBcp" to 0L,
                        "withdrawableEligible" to false,
                        "active" to active,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                writeAuditLog("CAMPAIGN_CREATE", "CAMPAIGN", id, cleanTitle)
            } else {
                ref.update(
                    mapOf(
                        "title" to cleanTitle.take(120),
                        "description" to cleanDesc.take(500),
                        "externalUrl" to cleanUrl,
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                writeAuditLog("CAMPAIGN_UPDATE", "CAMPAIGN", id, cleanTitle)
            }
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun toggleCampaignActive(campaignId: String, active: Boolean): Result<Unit> {
        val ref = db.collection("campaigns").document(campaignId)
        return try {
            requireAdminActor()
            ref.update(
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            writeAuditLog("CAMPAIGN_${if (active) "ACTIVATE" else "PAUSE"}", "CAMPAIGN", campaignId, "Set active=$active")
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun deleteCampaign(campaignId: String): Result<Unit> {
        val ref = db.collection("campaigns").document(campaignId)
        return try {
            requireAdminActor()
            ref.delete().await()
            writeAuditLog("CAMPAIGN_DELETE", "CAMPAIGN", campaignId, "Deleted campaign")
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            Result.failure(e)
        }
    }
}
