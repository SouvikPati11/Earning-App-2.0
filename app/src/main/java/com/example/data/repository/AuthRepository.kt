package com.example.data.repository

import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.AdminRole
import com.example.data.model.AdminRoleType
import com.example.data.model.AppSetting
import com.example.data.model.BcpWallet
import com.example.data.model.ReferralRecord
import com.example.data.model.ReferralSettingsPayload
import com.example.data.model.TransactionSource
import com.example.data.model.TransactionStatus
import com.example.data.model.TransactionType
import com.example.data.model.UserProfile
import com.example.data.remote.BackendClientProvider
import com.example.data.remote.IdempotentActionRequest
import com.example.domain.ReferralPolicy
import com.example.domain.WalletLedgerPolicy
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.util.Locale

data class EnsureUserOutcome(
    val profile: UserProfile,
    val isNewUser: Boolean
)

class AuthRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun requireUser(): FirebaseUser =
        auth.currentUser ?: throw IllegalStateException("User must be signed in with Google.")

    suspend fun ensureUserInitialized(): Result<EnsureUserOutcome> {
        val user = try {
            requireUser()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val uid = user.uid
        val userRef = db.collection("users").document(uid)
        val walletRef = db.collection("wallets").document(uid)
        val leaderboardRef = db.collection("leaderboard").document(uid)

        return try {
            val snapshot = userRef.get().await()
            val isNewUser = !snapshot.exists()
            val displayName = user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore("@")
                ?: "Arena Player"
            val email = user.email ?: ""
            val photoUrl = user.photoUrl?.toString() ?: ""
            val defaultCode = "BCP" + uid.take(6).uppercase(Locale.US)
            val effectiveCode = (snapshot.getString("referralCode") ?: "").ifBlank { defaultCode }
            val codeIndexRef = db.collection("referral_codes").document(effectiveCode)

            if (isNewUser) {
                val userPayload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName.take(80),
                    "email" to email.take(200),
                    "photoUrl" to photoUrl.take(500),
                    "referralCode" to effectiveCode,
                    "referralCount" to 0L,
                    "removeAdsUnlocked" to false,
                    "accountStatus" to "ACTIVE",
                    "ludoWins" to 0L,
                    "ludoMatchesPlayed" to 0L,
                    "totalBcpEarned" to 0L,
                    "phone" to (user.phoneNumber ?: "").take(24),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "lastActiveAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it is String && it.isNotEmpty() || it !is String }

                val walletPayload = mapOf(
                    "userId" to uid,
                    "totalBalance" to 0L,
                    "eligibleBalance" to 0L,
                    "nonCashableBalance" to 0L,
                    "gamePointsBalance" to 0L,
                    "pendingReserved" to 0L,
                    "lifetimeEarned" to 0L,
                    "lifetimeWithdrawn" to 0L,
                    "updatedAt" to FieldValue.serverTimestamp()
                )

                val leaderboardPayload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName.take(80),
                    "photoUrl" to photoUrl.take(500),
                    "ludoWins" to 0L,
                    "ludoMatchesPlayed" to 0L,
                    "ludoScore" to 0L,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it is String && it.isNotEmpty() || it !is String }

                val codePayload = mapOf(
                    "referralCode" to effectiveCode,
                    "userId" to uid,
                    "displayName" to displayName.take(80),
                    "createdAt" to FieldValue.serverTimestamp()
                )

                db.runBatch { batch ->
                    batch.set(userRef, userPayload)
                    batch.set(walletRef, walletPayload)
                    batch.set(leaderboardRef, leaderboardPayload)
                    batch.set(codeIndexRef, codePayload)
                }.await()
            } else {
                val walletSnap = walletRef.get().await()
                val codeSnap = codeIndexRef.get().await()
                db.runBatch { batch ->
                    val updateMap = mutableMapOf<String, Any>(
                        "displayName" to displayName.take(80),
                        "lastActiveAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    val phoneStr = (user.phoneNumber ?: "").trim()
                    if (phoneStr.isNotEmpty()) updateMap["phone"] = phoneStr.take(24)
                    if (email.isNotBlank()) updateMap["email"] = email.take(200)
                    if (photoUrl.isNotBlank()) updateMap["photoUrl"] = photoUrl.take(500)
                    batch.update(userRef, updateMap)

                    if (!walletSnap.exists()) {
                        batch.set(
                            walletRef,
                            mapOf(
                                "userId" to uid,
                                "totalBalance" to 0L,
                                "eligibleBalance" to 0L,
                                "nonCashableBalance" to 0L,
                                "gamePointsBalance" to 0L,
                                "pendingReserved" to 0L,
                                "lifetimeEarned" to 0L,
                                "lifetimeWithdrawn" to 0L,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                    if (!codeSnap.exists()) {
                        batch.set(
                            codeIndexRef,
                            mapOf(
                                "referralCode" to effectiveCode,
                                "userId" to uid,
                                "displayName" to displayName.take(80),
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }.await()
            }

            if (user.isEmailVerified && email.equals(BOOTSTRAP_ADMIN_EMAIL, ignoreCase = true)) {
                val adminRef = db.collection("admins").document(uid)
                val adminSnap = adminRef.get().await()
                if (!adminSnap.exists()) {
                    adminRef.set(
                        mapOf(
                            "userId" to uid,
                            "email" to email,
                            "role" to AdminRoleType.SUPER_ADMIN.name,
                            "permissions" to listOf("ALL"),
                            "active" to true,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            val updatedProfile = userRef.get().await()
                .toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: UserProfile(id = uid, userId = uid, displayName = displayName, email = email, photoUrl = photoUrl)
            Result.success(EnsureUserOutcome(profile = updatedProfile, isNewUser = isNewUser))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userRef.path)
            Result.failure(e)
        }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> =
        db.collection("users").document(userId)
            .snapshots()
            .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }

    fun observeAdminRole(userId: String): Flow<AdminRole?> =
        db.collection("admins").document(userId)
            .snapshots()
            .map { snap ->
                if (!snap.exists()) null
                else snap.toObject(AdminRole::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

    fun observeReferralSettings(): Flow<ReferralSettingsPayload> =
        db.collection("app_settings").document("referral").snapshots().map { snap ->
            val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (setting != null && setting.payloadJson.isNotBlank()) {
                try { json.decodeFromString<ReferralSettingsPayload>(setting.payloadJson) } catch (_: Exception) { ReferralSettingsPayload() }
            } else ReferralSettingsPayload()
        }

    fun observeMyReferrals(userId: String): Flow<List<ReferralRecord>> =
        db.collection("referrals")
            .whereEqualTo("referrerUserId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(ReferralRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeMyReferralPayouts(userId: String): Flow<List<ReferralRecord>> =
        db.collection("referral_payouts")
            .whereEqualTo("referrerUserId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(ReferralRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    suspend fun redeemReferralCode(
        userId: String,
        rawCode: String,
        referredUserName: String,
        settings: ReferralSettingsPayload
    ): Result<ReferralRecord> {
        val code = ReferralPolicy.normalizeCode(rawCode)
        if (code.length < 4) {
            return Result.failure(IllegalArgumentException("Enter a valid invite code (at least 4 characters)."))
        }
        val uid = try { requireUser().uid } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("User mismatch"))

        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(
                IllegalStateException("Reward verification backend is not configured. Please try again later.")
            )

        return try {
            val resp = backendApi.applyReferralCode(
                IdempotentActionRequest(
                    idempotencyKey = WalletLedgerPolicy.sanitizeKey("ref_apply_$uid"),
                    payload = mapOf("referralCode" to code)
                )
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(
                    ReferralRecord(
                        id = uid,
                        referredUserId = uid,
                        referredUserName = referredUserName,
                        referralCode = code,
                        level = 1L,
                        refereeRewardBcp = body.rewardBcp,
                        withdrawableEligible = settings.rewardWithdrawableEligible,
                        status = "CREDITED"
                    )
                )
            } else {
                val msg = BackendClientProvider.parseErrorMessage(
                    resp,
                    body?.message ?: "Referral rejected."
                )
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error applying referral code. Please retry.", e))
        }
    }

    /**
     * Zero-trust multi-level referrer settlement:
     * Claims both direct L1 (`referrals`) and L1/L2/L3+ (`referral_payouts`) pending bonuses
     * into the signed-in referrer's own wallet without double-crediting.
     */
    suspend fun claimPendingReferrerRewards(
        userId: String,
        pendingReferrals: List<ReferralRecord>,
        pendingMultiLevelPayouts: List<ReferralRecord> = emptyList()
    ): Result<Long> {
        val uid = try { requireUser().uid } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("User mismatch"))

        val pendingPayoutDocs = pendingMultiLevelPayouts.filter {
            it.status == "PENDING_REFERRER_CLAIM" && it.referrerUserId == uid
        }
        val payoutCoveredRefIds = pendingPayoutDocs.filter { it.level == 1L }.map { it.referredUserId }.toSet()
        val pendingLegacyRefs = pendingReferrals.filter {
            it.status == "PENDING_REFERRER_CLAIM" && it.referrerUserId == uid && it.referredUserId !in payoutCoveredRefIds
        }

        if (pendingPayoutDocs.isEmpty() && pendingLegacyRefs.isEmpty()) return Result.success(0L)

        val backendApi = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(
                IllegalStateException("Reward verification backend is not configured. Please try again later.")
            )

        return try {
            val resp = backendApi.claimMultiLevelReferral(
                IdempotentActionRequest(
                    idempotencyKey = WalletLedgerPolicy.sanitizeKey("ref_settle_${uid}_${System.currentTimeMillis() / 1000}"),
                    payload = mapOf("settlePending" to "true")
                )
            )
            val body = resp.body()
            if (resp.isSuccessful && body?.success == true) {
                Result.success(body.rewardBcp.coerceAtLeast(0L))
            } else {
                val msg = BackendClientProvider.parseErrorMessage(
                    resp,
                    body?.message ?: "Failed to claim referral rewards."
                )
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Network error claiming referral rewards. Please retry.", e))
        }
    }

    suspend fun updateDisplayName(userId: String, newName: String): Result<Unit> {
        val trimmed = newName.trim()
        if (trimmed.length < 2 || trimmed.length > 80) {
            return Result.failure(IllegalArgumentException("Display name must be 2 to 80 characters."))
        }
        return try {
            val uid = requireUser().uid
            check(uid == userId) { "User mismatch" }
            db.runBatch { batch ->
                batch.update(
                    db.collection("users").document(uid),
                    mapOf("displayName" to trimmed, "updatedAt" to FieldValue.serverTimestamp())
                )
                batch.update(
                    db.collection("leaderboard").document(uid),
                    mapOf("displayName" to trimmed, "updatedAt" to FieldValue.serverTimestamp())
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$userId")
            Result.failure(e)
        }
    }

    suspend fun syncFcmToken(userId: String, token: String): Result<Unit> {
        if (token.isBlank()) return Result.success(Unit)
        return try {
            db.collection("users").document(userId)
                .update(mapOf("fcmToken" to token.take(512), "updatedAt" to FieldValue.serverTimestamp()))
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$userId")
            Result.failure(e)
        }
    }

    /**
     * Play-policy-compliant in-app account deletion flow:
     * 1. Files an ACCOUNT_DELETION support ticket so admins purge any remaining retained logs.
     * 2. Clears personal profile identifiers (email, photoUrl, fcmToken, displayName) allowed by Firestore rules.
     * 3. Attempts immediate Firebase Auth account deletion.
     */
    suspend fun requestAccountDeletion(userId: String, reason: String): Result<String> {
        val user = try {
            requireUser()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val uid = user.uid
        if (uid != userId) return Result.failure(IllegalStateException("User mismatch"))

        val cleanReason = reason.trim().ifBlank { "User requested account deletion from Profile." }.take(1200)
        val ticketId = "del_${uid.take(12)}_${System.currentTimeMillis()}"

        return try {
            // 1. Submit deletion ticket so admins can remove retained payout/task/audit records
            db.collection("support_requests").document(ticketId).set(
                mapOf(
                    "userId" to uid,
                    "subject" to "Account Deletion Request",
                    "category" to "ACCOUNT_DELETION",
                    "message" to "Please delete my account and associated data. Reason: $cleanReason",
                    "status" to "OPEN",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // 2. Immediately anonymize personal identifiers on the user profile document
            runCatching {
                db.collection("users").document(uid).update(
                    mapOf(
                        "displayName" to "Deleted User",
                        "email" to "",
                        "photoUrl" to "",
                        "fcmToken" to "",
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // 3. Delete the Firebase Auth user account (may require recent login)
            return try {
                user.delete().await()
                Result.success("Your account has been deleted and personal profile identifiers cleared.")
            } catch (_: FirebaseAuthRecentLoginRequiredException) {
                Result.success(
                    "Deletion request submitted & profile cleared. For immediate login removal, please sign out, sign in again, and tap Delete Account."
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    companion object {
        const val BOOTSTRAP_ADMIN_EMAIL = com.example.domain.AdminAccessPolicy.BOOTSTRAP_ADMIN_EMAIL
    }
}
