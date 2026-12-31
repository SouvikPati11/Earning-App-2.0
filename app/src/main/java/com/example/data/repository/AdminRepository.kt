package com.example.data.repository

import android.util.Log
import com.example.core.AnalyticsManager
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.AccountStatus
import com.example.data.model.AdClaimRecord
import com.example.data.model.AdCooldownConfigPayload
import com.example.data.model.AdMobAppIdConfigPayload
import com.example.data.model.AdMobAppIdValidator
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdPlacementConfig
import com.example.data.model.AdPlacementKeys
import com.example.data.model.AdminRole
import com.example.data.model.AdminRoleType
import com.example.data.model.Announcement
import com.example.data.model.AppConfigPayload
import com.example.data.model.AppSetting
import com.example.data.model.AuditLog
import com.example.data.model.BcpWallet
import com.example.data.model.Campaign
import com.example.data.model.ChampionMilestone
import com.example.data.model.CheckinConfigPayload
import com.example.data.model.CmsConfigPayload
import com.example.data.model.DiamondConfigPayload
import com.example.data.model.DiamondLedgerEntry
import com.example.data.model.DiamondWallet
import com.example.data.remote.AdminReviewSubmissionRequest
import com.example.data.remote.BackendClientProvider
import com.example.data.remote.CloseTaskRequest
import com.example.data.remote.DeleteChampionRequest
import com.example.data.remote.ModerateTaskRequest
import com.example.data.remote.SaveChampionRequest
import com.example.data.remote.ToggleChampionRequest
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
import com.example.data.model.TaskCategoriesConfigPayload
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
import com.example.data.remote.TrustedNotificationRequest
import com.example.domain.AdCooldownPolicy
import com.example.domain.AdsWaterfallPolicy
import com.example.domain.GamePointsPolicy
import com.example.domain.MiniGamePolicy
import com.example.domain.QuizPolicy
import com.example.domain.SpinWheelPolicy
import com.example.domain.WalletLedgerPolicy
import com.example.domain.WithdrawalPolicy
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Transaction
import com.google.firebase.firestore.WriteBatch
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class AdminRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val adSettingsJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val pushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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
            val list = snap.toObjects(WithdrawalRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            val activeCount = list.count {
                it.status == WithdrawalStatus.REQUESTED.name ||
                    it.status == WithdrawalStatus.PENDING.name ||
                    it.status == WithdrawalStatus.UNDER_REVIEW.name ||
                    it.status == WithdrawalStatus.APPROVED.name
            }
            Log.d("AdminWithdrawals", "Snapshot received: total=${list.size}, active=$activeCount")
            list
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
            val decoded = if (setting != null && setting.payloadJson.isNotBlank()) {
                try { json.decodeFromString<AdMobSettingsPayload>(setting.payloadJson) } catch (_: Exception) { AdMobSettingsPayload() }
            } else AdMobSettingsPayload()
            decoded.withProductionAdDefaults()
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

    private fun buildAuditPayload(
        actorUid: String,
        actorEmail: String,
        action: String,
        targetType: String,
        targetId: String,
        reason: String
    ): Map<String, Any> = mapOf(
        "actorUserId" to actorUid,
        "actorEmail" to actorEmail.take(200),
        "action" to action.take(80),
        "targetType" to targetType.take(60),
        "targetId" to targetId.take(128),
        "reason" to reason.ifBlank { "Operational update" }.take(300),
        "createdAt" to FieldValue.serverTimestamp()
    )

    private fun newAuditRef() =
        db.collection("audit_logs").document("audit_${UUID.randomUUID().toString().replace("-", "").take(16)}")

    private fun newNotifRef(userId: String) =
        db.collection("users").document(userId).collection("notifications")
            .document("notif_${UUID.randomUUID().toString().replace("-", "").take(14)}")

    private fun buildNotificationPayload(
        userId: String,
        title: String,
        body: String,
        category: String,
        deepLinkRoute: String
    ): Map<String, Any> = mapOf(
        "userId" to userId,
        "title" to title.take(120),
        "body" to body.take(500),
        "category" to category.take(40),
        "deepLinkRoute" to deepLinkRoute.take(120),
        "read" to false,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    private fun WriteBatch.appendAuditLog(
        actorUid: String,
        actorEmail: String,
        action: String,
        targetType: String,
        targetId: String,
        reason: String
    ) {
        set(newAuditRef(), buildAuditPayload(actorUid, actorEmail, action, targetType, targetId, reason))
    }

    private fun Transaction.appendAuditLog(
        actorUid: String,
        actorEmail: String,
        action: String,
        targetType: String,
        targetId: String,
        reason: String
    ) {
        set(newAuditRef(), buildAuditPayload(actorUid, actorEmail, action, targetType, targetId, reason))
    }

    private fun WriteBatch.appendUserNotification(
        userId: String,
        title: String,
        body: String,
        category: String,
        deepLinkRoute: String
    ) {
        if (userId.isBlank()) return
        set(newNotifRef(userId), buildNotificationPayload(userId, title, body, category, deepLinkRoute))
    }

    private fun Transaction.appendUserNotification(
        userId: String,
        title: String,
        body: String,
        category: String,
        deepLinkRoute: String
    ) {
        if (userId.isBlank()) return
        set(newNotifRef(userId), buildNotificationPayload(userId, title, body, category, deepLinkRoute))
    }

    private fun dispatchAdminPush(
        userId: String,
        title: String,
        body: String,
        category: String,
        deepLinkRoute: String
    ) {
        val cleanTarget = userId.trim()
        if (cleanTarget.isEmpty()) return
        pushScope.launch {
            BackendClientProvider.createOrNull(auth)?.let { api ->
                try {
                    api.sendAdminPush(TrustedNotificationRequest(cleanTarget, title, body, category, deepLinkRoute))
                } catch (_: Exception) { }
            }
        }
    }

    suspend fun updateUserStatus(targetUserId: String, status: AccountStatus, reason: String): Result<Unit> {
        if (reason.trim().length < 3) return Result.failure(IllegalArgumentException("Audit reason required (min 3 chars)."))
        return try {
            val (actorUid, actorEmail) = requireAdminActor()
            val batch = db.batch()
            batch.update(
                db.collection("users").document(targetUserId),
                mapOf("accountStatus" to status.name, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.appendAuditLog(actorUid, actorEmail, "USER_STATUS_${status.name}", "USER", targetUserId, reason.trim())
            batch.commit().await()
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
            val (actorUid, actorEmail) = requireAdminActor()
            val batch = db.batch()
            batch.update(
                db.collection("users").document(targetUserId),
                mapOf("displayName" to cleaned, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.appendAuditLog(
                actorUid,
                actorEmail,
                "USER_NAME_UPDATE",
                "USER",
                targetUserId,
                reason.ifBlank { "Updated display name to $cleaned" }
            )
            batch.commit().await()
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

        val notifTitle = if (isCredit) "BCP Wallet Credited" else "BCP Wallet Adjusted"
        val notifBody = "${if (isCredit) "+" else "-"}$amountBcp BCP (${reason.trim()})"

        return try {
            val (actorUid, actorEmail) = requireAdminActor()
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
                tx.appendUserNotification(targetUserId, notifTitle, notifBody, "REWARD_CREDITED", "wallet")
                tx.appendAuditLog(
                    actorUid,
                    actorEmail,
                    if (isCredit) "WALLET_CREDIT" else "WALLET_REVERSAL",
                    "WALLET",
                    targetUserId,
                    "$amountBcp BCP: ${reason.trim()}"
                )
            }.await()

            dispatchAdminPush(targetUserId, notifTitle, notifBody, "REWARD_CREDITED", "wallet")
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
            val (actorUid, actorEmail) = requireAdminActor()
            val cleanedUrl = externalUrl.trim().take(500)
            val resolvedCategory = category.trim().ifBlank { "GENERAL" }.take(40)
            val extractedVideoId = com.example.data.model.TaskComplianceHelper.extractYouTubeVideoId(cleanedUrl)
            val isYoutube = resolvedCategory.equals("YouTube Video", ignoreCase = true) ||
                resolvedCategory.contains("youtube", ignoreCase = true)
            if (isYoutube && extractedVideoId.isBlank()) {
                return Result.failure(
                    IllegalArgumentException("YouTube Video tasks require a valid YouTube URL (watch?v=, youtu.be/, /shorts/, or /live/).")
                )
            }
            val batch = db.batch()
            if (existingId == null) {
                val payload = mapOf(
                    "title" to title.trim().take(120),
                    "description" to description.trim().take(500),
                    "instructions" to resolvedInstructions.take(1500),
                    "category" to if (isYoutube) "YouTube Video" else resolvedCategory,
                    "rewardBcp" to rewardBcp,
                    "withdrawableEligible" to withdrawableEligible,
                    "verificationMode" to normalizedMode,
                    "requiresScreenshot" to requiresScreenshot,
                    "requiresText" to requiresText,
                    "requiresReference" to requiresReference,
                    "requiresUrl" to requiresUrl,
                    "externalUrl" to cleanedUrl,
                    "isYoutubeTask" to isYoutube,
                    "youtubeVideoId" to if (isYoutube) extractedVideoId else "",
                    "moderationStatus" to "APPROVED",
                    "rejectionReason" to "",
                    "active" to active,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(ref, payload)
                batch.appendAuditLog(
                    actorUid,
                    actorEmail,
                    if (isYoutube) "YOUTUBE_TASK_CREATE" else "TASK_CREATE",
                    "TASK",
                    taskId,
                    "Created task ${title.trim()} ($rewardBcp BCP, $normalizedMode)"
                )
            } else {
                val payload = mapOf<String, Any>(
                    "title" to title.trim().take(120),
                    "description" to description.trim().take(500),
                    "instructions" to resolvedInstructions.take(1500),
                    "category" to if (isYoutube) "YouTube Video" else resolvedCategory,
                    "rewardBcp" to rewardBcp,
                    "withdrawableEligible" to withdrawableEligible,
                    "verificationMode" to normalizedMode,
                    "requiresScreenshot" to requiresScreenshot,
                    "requiresText" to requiresText,
                    "requiresReference" to requiresReference,
                    "requiresUrl" to requiresUrl,
                    "externalUrl" to cleanedUrl,
                    "isYoutubeTask" to isYoutube,
                    "youtubeVideoId" to if (isYoutube) extractedVideoId else "",
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.update(ref, payload)
                batch.appendAuditLog(actorUid, actorEmail, "TASK_UPDATE", "TASK", taskId, "Updated task ${title.trim()}")
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun deleteOrDeactivateTask(taskId: String, permanentDelete: Boolean): Result<Unit> {
        val ref = db.collection("tasks").document(taskId)
        return try {
            val (actorUid, actorEmail) = requireAdminActor()
            val batch = db.batch()
            if (permanentDelete) {
                batch.delete(ref)
                batch.appendAuditLog(actorUid, actorEmail, "TASK_DELETE", "TASK", taskId, "Permanently deleted task")
            } else {
                batch.update(ref, mapOf("active" to false, "updatedAt" to FieldValue.serverTimestamp()))
                batch.appendAuditLog(actorUid, actorEmail, "TASK_DEACTIVATE", "TASK", taskId, "Deactivated task")
            }
            batch.commit().await()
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
    ): Result<String> {
        try { requireAdminActor() } catch (e: Exception) { return Result.failure(e) }
        val api = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Reward verification backend is not configured."))
        return try {
            val resp = api.reviewTaskSubmission(
                AdminReviewSubmissionRequest(
                    submissionId = submission.id,
                    approve = approve,
                    reviewNote = reviewNote.trim().take(400)
                )
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                AnalyticsManager.logTaskEvent(
                    eventName = if (approve) AnalyticsManager.EVENT_TASK_APPROVED else AnalyticsManager.EVENT_TASK_REJECTED,
                    verificationMode = submission.verificationMode,
                    result = if (approve) {
                        if (body.alreadyCredited) "already_credited" else "approved_auto_credited"
                    } else "rejected"
                )
                val defaultMsg = if (approve) {
                    if (body.alreadyCredited) "Already approved & credited."
                    else "Approved & +${body.rewardBcp} BCP credited automatically."
                } else "Submission rejected."
                Result.success(body.message.ifBlank { defaultMsg })
            } else {
                val fallback = body?.message?.takeIf { it.isNotBlank() } ?: "Review failed."
                Result.failure(IllegalStateException(BackendClientProvider.parseErrorMessage(resp, fallback)))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Network error reviewing submission.", e))
        }
    }

    suspend fun advanceWithdrawalStatus(
        request: WithdrawalRequest,
        targetStatus: WithdrawalStatus,
        paymentReference: String,
        adminNote: String
    ): Result<Unit> {
        val (adminUid, adminEmail) = try { requireAdminActor() } catch (e: Exception) { return Result.failure(e) }
        val wdRef = db.collection("withdrawals").document(request.id)
        val walletRef = db.collection("wallets").document(request.userId)
        val hasIdemKey = request.idempotencyKey.isNotBlank()
        val origTxRef = if (hasIdemKey) db.collection("transactions").document("tx_${request.idempotencyKey}") else null
        val paidKey = "wd_paid_${request.id}"
        val paidTxRef = db.collection("transactions").document("tx_$paidKey")
        val relKey = "wd_rel_${request.id}"
        val relTxRef = db.collection("transactions").document("tx_$relKey")
        val notifCat = when (targetStatus) {
            WithdrawalStatus.PENDING, WithdrawalStatus.UNDER_REVIEW -> "WITHDRAWAL_PENDING"
            WithdrawalStatus.APPROVED -> "WITHDRAWAL_APPROVED"
            WithdrawalStatus.PAID -> "WITHDRAWAL_PAID"
            WithdrawalStatus.REJECTED, WithdrawalStatus.FAILED -> "WITHDRAWAL_REJECTED"
            WithdrawalStatus.CANCELLED -> "WITHDRAWAL_CANCELLED"
            else -> "WITHDRAWAL_SUBMITTED"
        }
        val notifTitle = when (targetStatus) {
            WithdrawalStatus.APPROVED -> "Withdrawal Approved"
            WithdrawalStatus.PAID -> "Withdrawal Paid"
            WithdrawalStatus.REJECTED -> "Withdrawal Rejected"
            WithdrawalStatus.FAILED -> "Withdrawal Failed"
            WithdrawalStatus.CANCELLED -> "Withdrawal Cancelled"
            WithdrawalStatus.UNDER_REVIEW -> "Withdrawal Under Review"
            else -> "Withdrawal Update"
        }
        // Privacy-safe message: never expose balances, payout IDs, UPI handles, or wallet addresses in push copy.
        val notifBody = when (targetStatus) {
            WithdrawalStatus.APPROVED -> "Your withdrawal request has been approved and is queued for payout."
            WithdrawalStatus.PAID -> "Your withdrawal has been completed. Open Wallet to view payout details."
            WithdrawalStatus.REJECTED, WithdrawalStatus.FAILED ->
                "Your withdrawal could not be processed. Open Wallet for status and refund details."
            WithdrawalStatus.CANCELLED -> "Your withdrawal request has been cancelled."
            else -> "Your withdrawal status has been updated. Open Wallet to check progress."
        }

        return try {
            val isRefundTarget = targetStatus == WithdrawalStatus.REJECTED || targetStatus == WithdrawalStatus.FAILED
            val historicalTransactions = if (isRefundTarget) {
                val preSnap = try { wdRef.get().await() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                val hasSplit = preSnap?.getLong("amountFromEligible") != null && preSnap.getLong("amountFromNonCashable") != null
                if (!hasSplit) {
                    try {
                        db.collection("transactions")
                            .whereEqualTo("userId", request.userId)
                            .get()
                            .await()
                            .toObjects(
                                WalletTransaction::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                } else {
                    emptyList()
                }
            } else {
                emptyList()
            }

            db.runTransaction { tx ->
                // Execute ALL reads strictly before ANY writes
                val wdSnap = tx.get(wdRef)
                val walletSnap = tx.get(walletRef)
                val origTxSnap = origTxRef?.let { tx.get(it) }
                val paidTxSnap = if (targetStatus == WithdrawalStatus.PAID) tx.get(paidTxRef) else null
                val relTxSnap = if (isRefundTarget) tx.get(relTxRef) else null

                if (!wdSnap.exists()) {
                    throw IllegalStateException("Withdrawal request not found.")
                }

                val current = wdSnap.getString("status") ?: ""
                if (current in listOf(
                        WithdrawalStatus.PAID.name,
                        WithdrawalStatus.REJECTED.name,
                        WithdrawalStatus.CANCELLED.name,
                        WithdrawalStatus.FAILED.name
                    )
                ) {
                    throw IllegalStateException("Withdrawal is already in terminal state ($current).")
                }
                if (targetStatus == WithdrawalStatus.APPROVED && current == WithdrawalStatus.APPROVED.name) {
                    throw IllegalStateException("Withdrawal is already approved.")
                }
                if (targetStatus == WithdrawalStatus.UNDER_REVIEW && current == WithdrawalStatus.UNDER_REVIEW.name) {
                    throw IllegalStateException("Withdrawal is already under review.")
                }
                if (targetStatus == WithdrawalStatus.PAID && paymentReference.trim().length < 2) {
                    throw IllegalArgumentException("Payment reference required when marking PAID.")
                }
                if (targetStatus == WithdrawalStatus.PAID && paidTxSnap?.exists() == true) {
                    throw IllegalStateException("Duplicate payout blocked.")
                }
                if (isRefundTarget && relTxSnap?.exists() == true) {
                    throw IllegalStateException("Duplicate refund blocked: withdrawal already released.")
                }

                val actualAmountBcp = wdSnap.getLong("amountBcp") ?: request.amountBcp

                val wdUpdate = mutableMapOf<String, Any>(
                    "status" to targetStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (paymentReference.isNotBlank()) wdUpdate["paymentReference"] = paymentReference.trim().take(120)
                if (adminNote.isNotBlank()) wdUpdate["adminNote"] = adminNote.trim().take(300)
                if (targetStatus == WithdrawalStatus.APPROVED) wdUpdate["approvedAt"] = FieldValue.serverTimestamp()
                if (targetStatus == WithdrawalStatus.PAID) wdUpdate["paidAt"] = FieldValue.serverTimestamp()
                tx.update(wdRef, wdUpdate)

                val eligible = walletSnap.getLong("eligibleBalance") ?: 0L
                val nonCashable = walletSnap.getLong("nonCashableBalance") ?: 0L
                val pending = walletSnap.getLong("pendingReserved") ?: 0L
                val lifetimeWithdrawn = walletSnap.getLong("lifetimeWithdrawn") ?: 0L

                if (targetStatus == WithdrawalStatus.PAID) {
                    val newPending = (pending - actualAmountBcp).coerceAtLeast(0L)
                    tx.update(
                        walletRef,
                        mapOf(
                            "pendingReserved" to newPending,
                            "lifetimeWithdrawn" to lifetimeWithdrawn + actualAmountBcp,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    if (origTxSnap != null && origTxSnap.exists() && origTxSnap.getString("status") == TransactionStatus.PENDING.name) {
                        tx.update(origTxRef, mapOf("status" to TransactionStatus.COMPLETED.name, "updatedAt" to FieldValue.serverTimestamp()))
                    }
                    tx.set(
                        paidTxRef,
                        mapOf(
                            "userId" to request.userId,
                            "type" to TransactionType.WITHDRAWAL_PAID.name,
                            "source" to TransactionSource.WITHDRAWAL.name,
                            "amount" to actualAmountBcp,
                            "withdrawableEligible" to true,
                            "status" to TransactionStatus.COMPLETED.name,
                            "description" to "Paid ${request.method} ref: ${paymentReference.trim()}".take(240),
                            "referenceId" to request.id,
                            "idempotencyKey" to paidKey,
                            "balanceAfter" to (eligible + nonCashable),
                            "amountFromEligible" to (wdSnap.getLong("amountFromEligible") ?: 0L),
                            "amountFromNonCashable" to (wdSnap.getLong("amountFromNonCashable") ?: 0L),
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
                            "amountBcp" to actualAmountBcp,
                            "payoutAmount" to request.estimatedPayoutAmount,
                            "currencyCode" to request.currencyCode,
                            "paymentReference" to paymentReference.trim().take(120),
                            "processedBy" to adminUid,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else if (isRefundTarget) {
                    val explicitFromEligible = wdSnap.getLong("amountFromEligible")
                    val explicitFromNonCashable = wdSnap.getLong("amountFromNonCashable")
                    val reserveFromEligible = origTxSnap?.takeIf { it.exists() }?.getLong("amountFromEligible")
                    val reserveFromNonCashable = origTxSnap?.takeIf { it.exists() }?.getLong("amountFromNonCashable")
                    val wdCreatedAt = wdSnap.getTimestamp("createdAt") ?: request.createdAt
                    val wdIdemKey = wdSnap.getString("idempotencyKey") ?: request.idempotencyKey

                    val refundAllocation = WithdrawalPolicy.resolveRefundAllocation(
                        amountBcp = actualAmountBcp,
                        explicitFromEligible = explicitFromEligible,
                        explicitFromNonCashable = explicitFromNonCashable,
                        reserveTxFromEligible = reserveFromEligible,
                        reserveTxFromNonCashable = reserveFromNonCashable,
                        withdrawalId = request.id,
                        withdrawalIdempotencyKey = wdIdemKey,
                        withdrawalCreatedAt = wdCreatedAt,
                        historicalTransactions = historicalTransactions
                    )

                    val restored = WithdrawalPolicy.computeRefundBalances(
                        currentEligible = eligible,
                        currentNonCashable = nonCashable,
                        currentPendingReserved = pending,
                        fromEligible = refundAllocation.fromEligible,
                        fromNonCashable = refundAllocation.fromNonCashable
                    )

                    tx.update(
                        walletRef,
                        mapOf(
                            "totalBalance" to restored.newTotal,
                            "eligibleBalance" to restored.newEligible,
                            "nonCashableBalance" to restored.newNonCashable,
                            "pendingReserved" to restored.newPendingReserved,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    if (origTxSnap != null && origTxSnap.exists() && origTxSnap.getString("status") == TransactionStatus.PENDING.name) {
                        tx.update(origTxRef, mapOf("status" to TransactionStatus.REVERSED.name, "updatedAt" to FieldValue.serverTimestamp()))
                    }
                    tx.set(
                        relTxRef,
                        mapOf(
                            "userId" to request.userId,
                            "type" to TransactionType.WITHDRAWAL_RELEASE.name,
                            "source" to TransactionSource.WITHDRAWAL.name,
                            "amount" to actualAmountBcp,
                            "withdrawableEligible" to (refundAllocation.fromEligible > 0L),
                            "status" to TransactionStatus.COMPLETED.name,
                            "description" to "Withdrawal ${targetStatus.name}: funds released (${adminNote.ifBlank { "Rejected" }})".take(240),
                            "referenceId" to request.id,
                            "idempotencyKey" to relKey,
                            "balanceAfter" to restored.newTotal,
                            "amountFromEligible" to refundAllocation.fromEligible,
                            "amountFromNonCashable" to refundAllocation.fromNonCashable,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                tx.appendUserNotification(request.userId, notifTitle, notifBody, notifCat, "withdraw")
                tx.appendAuditLog(
                    adminUid,
                    adminEmail,
                    "WITHDRAWAL_${targetStatus.name}",
                    "WITHDRAWAL",
                    request.id,
                    adminNote.ifBlank { targetStatus.name }
                )
            }.await()

            dispatchAdminPush(request.userId, notifTitle, notifBody, notifCat, "withdraw")
            val wdEvent = when (targetStatus) {
                WithdrawalStatus.PAID -> AnalyticsManager.EVENT_WITHDRAWAL_PAID
                WithdrawalStatus.APPROVED -> AnalyticsManager.EVENT_WITHDRAWAL_APPROVED
                WithdrawalStatus.REJECTED -> AnalyticsManager.EVENT_WITHDRAWAL_REJECTED
                WithdrawalStatus.CANCELLED -> AnalyticsManager.EVENT_WITHDRAWAL_CANCELLED
                else -> AnalyticsManager.EVENT_WITHDRAWAL_REQUEST_SUBMITTED
            }
            if (targetStatus != WithdrawalStatus.REQUESTED) {
                AnalyticsManager.logWithdrawalEvent(
                    eventName = wdEvent,
                    method = request.method,
                    status = targetStatus.name
                )
            }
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
            val (actorUid, actorEmail) = requireAdminActor()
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
                tx.appendAuditLog(
                    actorUid,
                    actorEmail,
                    if (isCredit) "GAME_POINTS_GRANT" else "GAME_POINTS_DEBIT",
                    "WALLET",
                    targetUserId,
                    "$amountGp GP: ${reason.trim()}"
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, walletRef.path)
            Result.failure(e)
        }
    }

    suspend fun setUserRemoveAds(targetUserId: String, unlocked: Boolean, reason: String): Result<Unit> {
        if (reason.trim().length < 3) return Result.failure(IllegalArgumentException("Audit reason required (min 3 chars)."))
        return try {
            val (actorUid, actorEmail) = requireAdminActor()
            val notifTitle = if (unlocked) "Ad-Free Unlocked" else "Ad-Free Status Updated"
            val notifBody = if (unlocked) "Admin enabled Ad-Free mode on your account." else "Ad-Free status updated (${reason.trim()})."
            val batch = db.batch()
            batch.update(
                db.collection("users").document(targetUserId),
                mapOf("removeAdsUnlocked" to unlocked, "updatedAt" to FieldValue.serverTimestamp())
            )
            batch.appendUserNotification(targetUserId, notifTitle, notifBody, "ANNOUNCEMENT", "profile")
            batch.appendAuditLog(
                actorUid,
                actorEmail,
                "USER_REMOVE_ADS_${if (unlocked) "GRANT" else "REVOKE"}",
                "USER",
                targetUserId,
                reason.trim()
            )
            batch.commit().await()
            dispatchAdminPush(targetUserId, notifTitle, notifBody, "ANNOUNCEMENT", "profile")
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
            val (actorUid, actorEmail) = requireAdminActor()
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
            val batch = db.batch()
            batch.set(ref, payload)
            batch.appendAuditLog(
                actorUid,
                actorEmail,
                "REWARD_CONFIG_UPDATE",
                "REWARD_CONFIG",
                docId,
                "Updated $docId (base=${config.baseRewardBcp}, limit=${config.dailyLimit}, adGate=${config.requireRewardedAd})"
            )
            batch.commit().await()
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
        if (settings.dailyWithdrawalLimitCount < 0 || settings.dailyWithdrawalLimitCount > 100) {
            return Result.failure(IllegalArgumentException("Daily withdrawal count limit must be between 0 (unlimited) and 100."))
        }
        if (settings.dailyWithdrawalLimitBcp < 0L) {
            return Result.failure(IllegalArgumentException("Daily withdrawal points limit cannot be negative."))
        }
        syncedMethods.forEach { rule ->
            if (rule.exchangeRatePerBcp <= 0.0) {
                return Result.failure(IllegalArgumentException("${rule.method}: exchange rate must be greater than 0."))
            }
            if (rule.feePercent < 0.0 || rule.feePercent > 50.0) {
                return Result.failure(IllegalArgumentException("${rule.method}: fee % must be between 0 and 50."))
            }
            if (rule.fixedFeeBcp < 0L) {
                return Result.failure(IllegalArgumentException("${rule.method}: fixed fee cannot be negative."))
            }
            if (rule.minBcp < 10L || rule.maxBcp < rule.minBcp) {
                return Result.failure(IllegalArgumentException("${rule.method}: min points must be >= 10 and <= max points."))
            }
            if (rule.dailyLimitCount < 0 || rule.dailyLimitBcp < 0L) {
                return Result.failure(IllegalArgumentException("${rule.method}: daily limits cannot be negative."))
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
        val normalizedPlacements = if (settings.placementConfigs.isNotEmpty()) {
            val defaults = AdMobSettingsPayload.defaultPlacementConfigs(settings)
            val cleaned = linkedMapOf<String, AdPlacementConfig>()
            for ((rawKey, rawCfg) in settings.placementConfigs) {
                val key = AdMobSettingsPayload.normalizePlacementKey(rawKey)
                val base = defaults[key] ?: rawCfg
                val merged = base.copy(
                    key = key,
                    displayName = rawCfg.displayName.ifBlank { base.displayName },
                    category = rawCfg.category.ifBlank { base.category },
                    enabled = rawCfg.enabled,
                    network = rawCfg.network.trim().uppercase().ifBlank { base.network },
                    format = rawCfg.format.trim().uppercase().ifBlank { base.format },
                    adUnitId = rawCfg.adUnitId.trim(),
                    frequencySeconds = rawCfg.frequencySeconds.coerceIn(0L, 86400L),
                    enabledNetworks = rawCfg.enabledNetworks.map { it.trim().uppercase() }.filter { it.isNotBlank() }.distinct()
                )
                val net = merged.networkEnum()
                val fmt = merged.formatEnum()
                if (!AdsWaterfallPolicy.isFormatSupportedByNetwork(net, fmt)) {
                    return Result.failure(
                        IllegalArgumentException("${merged.displayName}: ${fmt.label} is not supported by ${net.label}.")
                    )
                }
                cleaned[key] = merged
            }
            cleaned
        } else {
            emptyMap()
        }

        val cleanPriority = settings.priorityOrder
            .map { it.trim().uppercase() }
            .filter { it in setOf("ADMOB", "UNITY", "META") }
            .distinct()
            .let { list ->
                val missing = listOf("ADMOB", "UNITY", "META").filterNot { it in list }
                list + missing
            }
        val legacyMode = "ADMOB_REAL"

        // Keep legacy v1.0.1 flags aligned with placement configs when explicitly managed
        val syncedHomeBanner = normalizedPlacements[AdPlacementKeys.HOME]?.enabled ?: settings.homeBannerEnabled
        val syncedEarnBanner = normalizedPlacements[AdPlacementKeys.EARN]?.enabled ?: settings.earnBannerEnabled
        val syncedCheckinBanner = normalizedPlacements[AdPlacementKeys.DAILY_CHECKIN]?.enabled ?: settings.earnBannerEnabled
        val syncedGameBanner = normalizedPlacements[AdPlacementKeys.GAME]?.enabled ?: (settings.screenPlacements["games"] ?: true)
        val syncedWalletBanner = normalizedPlacements[AdPlacementKeys.WALLET]?.enabled ?: (settings.screenPlacements["wallet"] ?: true)
        val syncedRewarded = if (normalizedPlacements.isNotEmpty()) {
            listOf(
                AdPlacementKeys.WATCH_AD,
                AdPlacementKeys.SCRATCH_CARD,
                AdPlacementKeys.SPIN_WHEEL,
                AdPlacementKeys.DAILY_REWARD,
                AdPlacementKeys.TASKS
            ).any { normalizedPlacements[it]?.enabled ?: settings.rewardedEnabled }
        } else settings.rewardedEnabled
        val syncedInterstitial = if (normalizedPlacements.isNotEmpty()) {
            listOf(
                AdPlacementKeys.TIC_TAC_TOE,
                AdPlacementKeys.LUDO,
                AdPlacementKeys.QUIZ,
                AdPlacementKeys.MINI_GAMES
            ).any { normalizedPlacements[it]?.enabled ?: settings.interstitialEnabled }
        } else settings.interstitialEnabled
        val syncedLudoInterstitial = normalizedPlacements[AdPlacementKeys.LUDO]?.enabled ?: settings.ludoInterstitialEnabled
        val syncedAppOpen = normalizedPlacements[AdPlacementKeys.APP_OPEN]?.enabled ?: settings.appOpenEnabled
        val syncedBannerMaster = if (normalizedPlacements.isNotEmpty()) {
            syncedHomeBanner || syncedEarnBanner || syncedCheckinBanner || syncedGameBanner || syncedWalletBanner
        } else {
            settings.bannerEnabled || settings.homeBannerEnabled || settings.earnBannerEnabled
        }
        val syncedScreenPlacements = if (normalizedPlacements.isNotEmpty()) {
            settings.screenPlacements.toMutableMap().apply {
                put("home", syncedHomeBanner)
                put("earn", syncedEarnBanner || syncedCheckinBanner)
                put("games", syncedGameBanner || (normalizedPlacements[AdPlacementKeys.TIC_TAC_TOE]?.enabled == true) || (normalizedPlacements[AdPlacementKeys.MINI_GAMES]?.enabled == true))
                put("ludo", syncedLudoInterstitial)
                put("quiz", normalizedPlacements[AdPlacementKeys.QUIZ]?.enabled ?: (this["quiz"] ?: true))
                put("spin", normalizedPlacements[AdPlacementKeys.SPIN_WHEEL]?.enabled ?: (this["spin"] ?: true))
                put("scratch", normalizedPlacements[AdPlacementKeys.SCRATCH_CARD]?.enabled ?: (this["scratch"] ?: true))
                put("daily_reward", normalizedPlacements[AdPlacementKeys.DAILY_REWARD]?.enabled ?: (this["daily_reward"] ?: true))
                put("tasks", normalizedPlacements[AdPlacementKeys.TASKS]?.enabled ?: (this["tasks"] ?: true))
                put("wallet", syncedWalletBanner)
            }
        } else {
            settings.screenPlacements
        }
        val effectiveRewardNet = normalizedPlacements[AdPlacementKeys.WATCH_AD]?.network ?: settings.rewardedNetwork.ifBlank { "ADMOB" }
        val effectiveInterstitialNet = normalizedPlacements[AdPlacementKeys.TIC_TAC_TOE]?.network ?: settings.interstitialNetwork.ifBlank { "ADMOB" }
        val effectiveBannerNet = normalizedPlacements[AdPlacementKeys.HOME]?.network ?: settings.bannerNetwork.ifBlank { "ADMOB" }

        val normalized = settings.copy(
            adsEnabled = true,
            admobEnabled = settings.admobEnabled,
            admobTestMode = false,
            unityTestMode = false,
            metaTestMode = false,
            rewardedEnabled = syncedRewarded,
            interstitialEnabled = syncedInterstitial,
            ludoInterstitialEnabled = syncedLudoInterstitial,
            appOpenEnabled = syncedAppOpen,
            bannerEnabled = syncedBannerMaster,
            homeBannerEnabled = syncedHomeBanner,
            earnBannerEnabled = syncedEarnBanner || syncedCheckinBanner,
            screenPlacements = syncedScreenPlacements,
            placementConfigs = normalizedPlacements.mapValues { (_, cfg) ->
                if (cfg.category == "REWARD" && cfg.key != AdPlacementKeys.APP_OPEN) cfg.copy(enabled = true) else cfg
            },
            priorityOrder = cleanPriority,
            maxRetryAttempts = settings.maxRetryAttempts.coerceIn(0, 5),
            retryBaseDelaySeconds = settings.retryBaseDelaySeconds.coerceIn(1L, 30L),
            interstitialCooldownSeconds = settings.interstitialCooldownSeconds.coerceIn(0L, 3600L),
            appOpenCooldownSeconds = settings.appOpenCooldownSeconds.coerceIn(0L, 86400L),
            appOpenDailyLimit = settings.appOpenDailyLimit.coerceIn(0L, 50L),
            activeAdMode = settings.activeAdMode.ifBlank { legacyMode },
            bannerNetwork = effectiveBannerNet,
            interstitialNetwork = effectiveInterstitialNet,
            rewardedNetwork = effectiveRewardNet,
            metaAppId = settings.metaAppId.trim(),
            metaPlacementBanner = settings.metaPlacementBanner.trim(),
            metaPlacementMediumRectangle = settings.metaPlacementMediumRectangle.trim(),
            metaPlacementInterstitial = settings.metaPlacementInterstitial.trim(),
            metaPlacementRewarded = settings.metaPlacementRewarded.trim(),
            metaPlacementRewardedInterstitial = settings.metaPlacementRewardedInterstitial.trim(),
            metaPlacementNative = settings.metaPlacementNative.trim(),
            metaPlacementNativeBanner = settings.metaPlacementNativeBanner.trim(),
            admobNativeUnitId = settings.admobNativeUnitId.trim()
        ).withProductionAdDefaults()
        return saveSetting("admob", adSettingsJson.encodeToString(normalized), "Updated Ads networks & placement configuration")
    }

    suspend fun saveAdMobAppIdConfig(rawAppId: String): Result<Unit> {
        val (adminUid, adminEmail) = try { requireAdminActor() } catch (e: Exception) { return Result.failure(e) }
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
            val label = if (AdMobAppIdValidator.isTestAppId(cleanId)) "test" else "production"
            val batch = db.batch()
            batch.set(
                ref,
                mapOf(
                    "settingKey" to "admob",
                    "payloadJson" to payloadJson,
                    "updatedBy" to adminUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.appendAuditLog(adminUid, adminEmail, "ADMIN_CONFIG_UPDATE", "ADMIN_CONFIG", "admob", "Updated AdMob App ID ($label)")
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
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
            adSettingsJson.encodeToString(MiniGamesConfigPayload(games = normalized)),
            "Updated Mini-Games & Ads configuration (${normalized.size} games)"
        )
    }

    suspend fun saveHtmlGame(game: HtmlGameConfig): Result<Unit> {
        return try {
            val (actorUid, actorEmail) = requireAdminActor()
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
            val batch = db.batch()
            batch.set(db.collection("html_games").document(docId), data)
            batch.appendAuditLog(actorUid, actorEmail, "SAVE_HTML_GAME", "html_game", docId, "Saved HTML game: ${cleaned.title}")
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteHtmlGame(gameId: String, title: String = ""): Result<Unit> {
        return try {
            val (actorUid, actorEmail) = requireAdminActor()
            val docId = gameId.trim()
            if (docId.isBlank()) return Result.failure(IllegalArgumentException("Invalid game ID."))
            val batch = db.batch()
            batch.delete(db.collection("html_games").document(docId))
            batch.appendAuditLog(actorUid, actorEmail, "DELETE_HTML_GAME", "html_game", docId, "Deleted HTML game: ${title.ifBlank { docId }}")
            batch.commit().await()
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

    suspend fun saveAppConfig(config: AppConfigPayload): Result<Unit> =
        saveSetting(
            "app_config",
            json.encodeToString(config.copy(adsEnabled = true)),
            "Updated App Config (maintenance=${config.maintenanceMode}, theme=${config.accentThemePreset})"
        )

    private suspend fun saveSetting(key: String, payloadJson: String, auditReason: String): Result<Unit> {
        val (adminUid, adminEmail) = try { requireAdminActor() } catch (e: Exception) { return Result.failure(e) }
        if (payloadJson.length > 16000) {
            return Result.failure(IllegalArgumentException("Configuration exceeds 16KB Firestore limit."))
        }
        val ref = db.collection("app_settings").document(key)
        return try {
            val batch = db.batch()
            batch.set(
                ref,
                mapOf(
                    "settingKey" to key,
                    "payloadJson" to payloadJson,
                    "updatedBy" to adminUid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.appendAuditLog(adminUid, adminEmail, "SETTING_UPDATE", "APP_SETTING", key, auditReason)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun publishAnnouncement(title: String, body: String, priority: String): Result<Unit> {
        val (adminUid, adminEmail) = try { requireAdminActor() } catch (e: Exception) { return Result.failure(e) }
        val cleanTitle = title.trim().take(120)
        val cleanBody = body.trim().take(1000)
        val id = "ann_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val ref = db.collection("announcements").document(id)
        return try {
            val batch = db.batch()
            batch.set(
                ref,
                mapOf(
                    "title" to cleanTitle,
                    "body" to cleanBody,
                    "priority" to priority,
                    "active" to true,
                    "createdBy" to adminUid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.appendAuditLog(adminUid, adminEmail, "ANNOUNCEMENT_PUBLISH", "ANNOUNCEMENT", id, cleanTitle)
            batch.commit().await()
            dispatchAdminPush("ALL", cleanTitle, cleanBody, "ADMIN_ANNOUNCEMENT", "notifications")
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun replySupportRequest(requestId: String, status: SupportStatus, reply: String): Result<Unit> {
        val ref = db.collection("support_requests").document(requestId)
        val cleanReply = reply.trim().take(1000)
        return try {
            val (adminUid, adminEmail) = requireAdminActor()
            var targetUserId = ""
            var ticketSubject = ""
            db.runTransaction { tx ->
                val snap = tx.get(ref)
                if (!snap.exists()) {
                    throw IllegalStateException("Support ticket not found.")
                }
                targetUserId = snap.getString("userId").orEmpty()
                ticketSubject = snap.getString("subject").orEmpty()

                val existingMessages = ((snap.get("messages") as? List<*>) ?: emptyList<Any>()).mapNotNull { raw ->
                    val map = raw as? Map<*, *> ?: return@mapNotNull null
                    val text = (map["text"] as? String)?.trim().orEmpty()
                    if (text.isEmpty()) return@mapNotNull null
                    mapOf(
                        "id" to ((map["id"] as? String).orEmpty().ifBlank { UUID.randomUUID().toString().take(8) }),
                        "senderRole" to ((map["senderRole"] as? String).orEmpty().ifBlank { "USER" }),
                        "senderId" to (map["senderId"] as? String).orEmpty(),
                        "senderName" to (map["senderName"] as? String).orEmpty(),
                        "text" to text,
                        "createdAtMillis" to ((map["createdAtMillis"] as? Number)?.toLong() ?: 0L)
                    )
                }.toMutableList()

                val nowMillis = System.currentTimeMillis()
                if (cleanReply.isNotEmpty()) {
                    existingMessages += mapOf(
                        "id" to "msg_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                        "senderRole" to "ADMIN",
                        "senderId" to adminUid,
                        "senderName" to "Support Admin",
                        "text" to cleanReply,
                        "createdAtMillis" to nowMillis
                    )
                }

                val update = mutableMapOf<String, Any>(
                    "status" to status.name,
                    "messages" to existingMessages,
                    "lastRepliedBy" to adminUid,
                    "lastRepliedAtMillis" to nowMillis,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanReply.isNotEmpty()) {
                    // Maintain adminReply scalar for v1.0.1 APK backward compatibility
                    update["adminReply"] = cleanReply
                }
                tx.update(ref, update)

                if (targetUserId.isNotBlank()) {
                    val isReply = cleanReply.isNotEmpty()
                    val notifCat = if (isReply) "SUPPORT_REPLY" else "SUPPORT_UPDATE"
                    val notifTitle = if (isReply) "New Support Reply" else "Support Ticket Update"
                    val notifBody = if (isReply) {
                        "Support has replied to your ticket. Open Support to view the message."
                    } else {
                        "Your support ticket status has been updated to ${status.name}."
                    }
                    tx.appendUserNotification(
                        userId = targetUserId,
                        title = notifTitle,
                        body = notifBody,
                        category = notifCat,
                        deepLinkRoute = "support"
                    )
                }
                tx.appendAuditLog(
                    adminUid,
                    adminEmail,
                    "SUPPORT_UPDATE",
                    "SUPPORT_REQUEST",
                    requestId,
                    if (cleanReply.isNotEmpty()) "Set $status & replied" else "Set $status"
                )
            }.await()

            if (targetUserId.isNotBlank()) {
                val isReply = cleanReply.isNotEmpty()
                val pushCat = if (isReply) "SUPPORT_REPLY" else "SUPPORT_UPDATE"
                val pushTitle = if (isReply) "New Support Reply" else "Support Ticket Update"
                val pushBody = if (isReply) {
                    "You have a new reply from Support. Tap to open."
                } else {
                    "Your ticket status was updated to ${status.name}."
                }
                dispatchAdminPush(targetUserId, pushTitle, pushBody, pushCat, "support")
            }
            val event = if (status == SupportStatus.CLOSED || status == SupportStatus.RESOLVED) {
                AnalyticsManager.EVENT_SUPPORT_TICKET_CLOSED
            } else {
                AnalyticsManager.EVENT_SUPPORT_TICKET_REPLIED
            }
            AnalyticsManager.logSupportEvent(event, status.name)
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun grantAdminRole(targetUid: String, targetEmail: String, role: AdminRoleType): Result<Unit> {
        val cleanUid = targetUid.trim()
        val ref = db.collection("admins").document(cleanUid)
        return try {
            val (actorUid, actorEmail) = requireAdminActor()
            val batch = db.batch()
            batch.set(
                ref,
                mapOf(
                    "userId" to cleanUid,
                    "email" to targetEmail.trim().take(200),
                    "role" to role.name,
                    "permissions" to listOf(role.name),
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.appendAuditLog(actorUid, actorEmail, "ADMIN_ROLE_GRANT", "ADMIN", cleanUid, "Granted ${role.name} to $targetEmail")
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun toggleAdminRoleActive(targetUid: String, active: Boolean): Result<Unit> {
        val cleanUid = targetUid.trim()
        val ref = db.collection("admins").document(cleanUid)
        return try {
            val (actorUid, actorEmail) = requireAdminActor()
            val batch = db.batch()
            batch.update(
                ref,
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.appendAuditLog(
                actorUid,
                actorEmail,
                if (active) "ADMIN_ROLE_RESTORE" else "ADMIN_ROLE_REVOKE",
                "ADMIN",
                cleanUid,
                "Set active=$active"
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun toggleAnnouncementActive(announcementId: String, active: Boolean): Result<Unit> {
        val ref = db.collection("announcements").document(announcementId)
        return try {
            val (actorUid, actorEmail) = requireAdminActor()
            val batch = db.batch()
            batch.update(
                ref,
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.appendAuditLog(
                actorUid,
                actorEmail,
                "ANNOUNCEMENT_${if (active) "ACTIVATE" else "PAUSE"}",
                "ANNOUNCEMENT",
                announcementId,
                "Set active=$active"
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun deleteAnnouncement(announcementId: String): Result<Unit> {
        val ref = db.collection("announcements").document(announcementId)
        return try {
            val (actorUid, actorEmail) = requireAdminActor()
            val batch = db.batch()
            batch.delete(ref)
            batch.appendAuditLog(actorUid, actorEmail, "ANNOUNCEMENT_DELETE", "ANNOUNCEMENT", announcementId, "Deleted announcement")
            batch.commit().await()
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
        active: Boolean,
        imageUrl: String = "",
        rewardInfo: String = "",
        startAtMillis: Long = 0L,
        endAtMillis: Long = 0L
    ): Result<Unit> {
        val cleanTitle = title.trim()
        val cleanDesc = description.trim()
        val cleanUrl = externalUrl.trim().take(500)
        val cleanImageUrl = imageUrl.trim().take(500)
        val cleanRewardInfo = rewardInfo.trim().take(120)
        val safeStart = startAtMillis.coerceAtLeast(0L)
        val safeEnd = endAtMillis.coerceAtLeast(0L)
        if (cleanTitle.length < 2) return Result.failure(IllegalArgumentException("Campaign title too short."))
        if (cleanDesc.length < 2) return Result.failure(IllegalArgumentException("Campaign description too short."))
        if (safeStart > 0L && safeEnd > 0L && safeEnd < safeStart) {
            return Result.failure(IllegalArgumentException("Campaign end date must be after start date."))
        }
        val id = existingId ?: "cmp_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val ref = db.collection("campaigns").document(id)
        return try {
            val (actorUid, actorEmail) = requireAdminActor()
            val batch = db.batch()
            if (existingId == null) {
                batch.set(
                    ref,
                    mapOf(
                        "title" to cleanTitle.take(120),
                        "description" to cleanDesc.take(500),
                        "externalUrl" to cleanUrl,
                        "imageUrl" to cleanImageUrl,
                        "rewardInfo" to cleanRewardInfo,
                        "startAtMillis" to safeStart,
                        "endAtMillis" to safeEnd,
                        "sponsorName" to "",
                        "budgetBcp" to 0L,
                        "rewardPerUserBcp" to 0L,
                        "withdrawableEligible" to false,
                        "active" to active,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.appendAuditLog(actorUid, actorEmail, "CAMPAIGN_CREATE", "CAMPAIGN", id, cleanTitle)
            } else {
                batch.update(
                    ref,
                    mapOf(
                        "title" to cleanTitle.take(120),
                        "description" to cleanDesc.take(500),
                        "externalUrl" to cleanUrl,
                        "imageUrl" to cleanImageUrl,
                        "rewardInfo" to cleanRewardInfo,
                        "startAtMillis" to safeStart,
                        "endAtMillis" to safeEnd,
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.appendAuditLog(actorUid, actorEmail, "CAMPAIGN_UPDATE", "CAMPAIGN", id, cleanTitle)
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun toggleCampaignActive(campaignId: String, active: Boolean): Result<Unit> {
        val ref = db.collection("campaigns").document(campaignId)
        return try {
            val (actorUid, actorEmail) = requireAdminActor()
            val batch = db.batch()
            batch.update(
                ref,
                mapOf(
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.appendAuditLog(
                actorUid,
                actorEmail,
                "CAMPAIGN_${if (active) "ACTIVATE" else "PAUSE"}",
                "CAMPAIGN",
                campaignId,
                "Set active=$active"
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun deleteCampaign(campaignId: String): Result<Unit> {
        val ref = db.collection("campaigns").document(campaignId)
        return try {
            val (actorUid, actorEmail) = requireAdminActor()
            val batch = db.batch()
            batch.delete(ref)
            batch.appendAuditLog(actorUid, actorEmail, "CAMPAIGN_DELETE", "CAMPAIGN", campaignId, "Deleted campaign")
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            Result.failure(e)
        }
    }

    fun observeAllDiamondWallets(): Flow<Map<String, DiamondWallet>> =
        db.collection("diamond_wallets").snapshots().map { snap ->
            snap.toObjects(DiamondWallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .associateBy { it.userId.ifBlank { it.id } }
        }

    fun observeAllDiamondLedger(): Flow<List<DiamondLedgerEntry>> =
        db.collection("diamond_ledger").snapshots().map { snap ->
            snap.toObjects(DiamondLedgerEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }

    fun observeDiamondConfig(): Flow<DiamondConfigPayload> =
        db.collection("app_settings").document("diamond_config").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try {
                    json.decodeFromString<DiamondConfigPayload>(setting.payloadJson).normalized()
                } catch (_: Exception) {
                    DiamondConfigPayload()
                }
            } else DiamondConfigPayload()
        }

    suspend fun saveDiamondConfig(config: DiamondConfigPayload): Result<Unit> {
        val normalized = config.normalized()
        if (normalized.taskCreationFeeDiamonds !in 1L..100_000L) {
            return Result.failure(IllegalArgumentException("Task creation fee must be between 1 and 100,000 Diamonds."))
        }
        return saveSetting(
            "diamond_config",
            json.encodeToString(normalized),
            "Updated Diamond config (enabled=${normalized.enabled}, taskFee=${normalized.taskCreationFeeDiamonds}, convEnabled=${normalized.conversionEnabled}, rate=${normalized.conversionRateDiamondsPerBcp})"
        )
    }

    fun observeTaskCategoriesConfig(): Flow<TaskCategoriesConfigPayload> =
        db.collection("app_settings").document("task_categories").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try {
                    json.decodeFromString<TaskCategoriesConfigPayload>(setting.payloadJson).normalized()
                } catch (_: Exception) {
                    TaskCategoriesConfigPayload().normalized()
                }
            } else TaskCategoriesConfigPayload().normalized()
        }

    suspend fun saveTaskCategoriesConfig(payload: TaskCategoriesConfigPayload): Result<Unit> {
        val normalized = payload.normalized()
        return saveSetting(
            "task_categories",
            json.encodeToString(normalized),
            "Updated ${normalized.categories.size} task category reward & proof configurations"
        )
    }

    fun observeAllChampions(): Flow<List<ChampionMilestone>> =
        db.collection("champions").snapshots().map { snap ->
            snap.toObjects(ChampionMilestone::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.bonusBcp }
        }

    suspend fun moderateTask(taskId: String, action: String, rejectionReason: String = ""): Result<String> {
        val api = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Backend service not configured."))
        return try {
            val resp = api.moderateTask(ModerateTaskRequest(taskId = taskId, action = action, rejectionReason = rejectionReason))
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body.message.ifBlank { "Task $action completed." })
            } else {
                Result.failure(IllegalStateException(BackendClientProvider.parseErrorMessage(resp, body?.message ?: "Moderation failed.")))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Network error moderating task."))
        }
    }

    suspend fun closeTaskAndRefund(taskId: String, reason: String = ""): Result<String> {
        val api = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Backend service not configured."))
        return try {
            val resp = api.closeTask(CloseTaskRequest(taskId = taskId, reason = reason))
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body.message.ifBlank { "Task closed." })
            } else {
                Result.failure(IllegalStateException(BackendClientProvider.parseErrorMessage(resp, body?.message ?: "Close failed.")))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Network error closing task."))
        }
    }

    suspend fun saveChampion(req: SaveChampionRequest): Result<String> {
        val api = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Backend service not configured."))
        return try {
            val resp = api.saveChampion(req)
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body.message.ifBlank { "Champion saved." })
            } else {
                Result.failure(IllegalStateException(BackendClientProvider.parseErrorMessage(resp, body?.message ?: "Failed to save Champion.")))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Network error saving Champion."))
        }
    }

    suspend fun toggleChampion(id: String, active: Boolean): Result<Unit> {
        val api = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Backend service not configured."))
        return try {
            val resp = api.toggleChampion(ToggleChampionRequest(id = id, active = active))
            if (resp.isSuccessful && resp.body()?.success == true) Result.success(Unit)
            else Result.failure(IllegalStateException(BackendClientProvider.parseErrorMessage(resp, "Toggle failed.")))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Network error."))
        }
    }

    suspend fun deleteChampion(id: String): Result<Unit> {
        val api = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Backend service not configured."))
        return try {
            val resp = api.deleteChampion(DeleteChampionRequest(id = id))
            if (resp.isSuccessful && resp.body()?.success == true) Result.success(Unit)
            else Result.failure(IllegalStateException(BackendClientProvider.parseErrorMessage(resp, "Delete failed.")))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Network error."))
        }
    }

    suspend fun fetchAdminUserEarnings(
        search: String = "",
        page: Int = 1,
        limit: Int = 20
    ): Result<com.example.data.remote.AdminUserEarningsResponse> {
        val api = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Backend service not configured."))
        return try {
            val resp = api.getAdminUserEarnings(
                sort = "HIGHEST_ELIGIBLE_BCP",
                page = page,
                limit = limit,
                search = search.trim()
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body)
            } else {
                Result.failure(
                    IllegalStateException(
                        BackendClientProvider.parseErrorMessage(resp, body?.message ?: "Failed to load eligible earnings.")
                    )
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Network error loading user earnings."))
        }
    }
}
