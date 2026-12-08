package com.example.data.repository

import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.AdminRole
import com.example.data.model.AdminRoleType
import com.example.data.model.BcpWallet
import com.example.data.model.UserProfile
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Locale

data class EnsureUserOutcome(
    val profile: UserProfile,
    val isNewUser: Boolean
)

class AuthRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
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

            if (isNewUser) {
                val referralCode = "BCP" + uid.take(6).uppercase(Locale.US)
                val userPayload = mapOf(
                    "userId" to uid,
                    "displayName" to displayName.take(80),
                    "email" to email.take(200),
                    "photoUrl" to photoUrl.take(500),
                    "referralCode" to referralCode,
                    "accountStatus" to "ACTIVE",
                    "ludoWins" to 0L,
                    "ludoMatchesPlayed" to 0L,
                    "totalBcpEarned" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it is String && it.isNotEmpty() || it !is String }

                val walletPayload = mapOf(
                    "userId" to uid,
                    "totalBalance" to 0L,
                    "eligibleBalance" to 0L,
                    "nonCashableBalance" to 0L,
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

                db.runBatch { batch ->
                    batch.set(userRef, userPayload)
                    batch.set(walletRef, walletPayload)
                    batch.set(leaderboardRef, leaderboardPayload)
                }.await()
            } else {
                // Ensure wallet exists even if previously missing and sync profile metadata
                val walletSnap = walletRef.get().await()
                db.runBatch { batch ->
                    val updateMap = mutableMapOf<String, Any>(
                        "displayName" to displayName.take(80),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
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
                                "pendingReserved" to 0L,
                                "lifetimeEarned" to 0L,
                                "lifetimeWithdrawn" to 0L,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }.await()
            }

            // Bootstrap admin initialization ONLY for verified bootstrap owner email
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

    companion object {
        const val BOOTSTRAP_ADMIN_EMAIL = com.example.domain.AdminAccessPolicy.BOOTSTRAP_ADMIN_EMAIL
    }
}
