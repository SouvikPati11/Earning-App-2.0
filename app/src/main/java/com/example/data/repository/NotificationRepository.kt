package com.example.data.repository

import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.Announcement
import com.example.data.model.SupportRequest
import com.example.data.model.SupportStatus
import com.example.data.model.UserNotification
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
import java.util.UUID

class NotificationRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Google Sign-In required.")

    fun observeUserNotifications(userId: String): Flow<List<UserNotification>> =
        db.collection("users").document(userId).collection("notifications")
            .snapshots()
            .map { snap ->
                snap.toObjects(UserNotification::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeAnnouncements(): Flow<List<Announcement>> =
        db.collection("announcements")
            .snapshots()
            .map { snap ->
                snap.toObjects(Announcement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .filter { it.active }
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeSupportRequests(userId: String): Flow<List<SupportRequest>> =
        db.collection("support_requests")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(SupportRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    suspend fun markNotificationRead(userId: String, notificationId: String): Result<Unit> {
        val ref = db.collection("users").document(userId).collection("notifications").document(notificationId)
        return try {
            requireUserId()
            ref.update(
                mapOf("read" to true, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun markAllRead(userId: String, notifications: List<UserNotification>): Result<Unit> {
        val unread = notifications.filter { !it.read }
        if (unread.isEmpty()) return Result.success(Unit)
        return try {
            requireUserId()
            db.runBatch { batch ->
                unread.take(400).forEach { notif ->
                    val ref = db.collection("users").document(userId).collection("notifications").document(notif.id)
                    batch.update(ref, mapOf("read" to true, "updatedAt" to FieldValue.serverTimestamp()))
                }
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$userId/notifications")
            Result.failure(e)
        }
    }

    suspend fun submitSupportRequest(
        userId: String,
        subject: String,
        category: String,
        message: String
    ): Result<Unit> {
        val s = subject.trim()
        val m = message.trim()
        if (s.length < 3) return Result.failure(IllegalArgumentException("Subject must be at least 3 characters."))
        if (m.length < 5) return Result.failure(IllegalArgumentException("Message must be at least 5 characters."))
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val reqId = "sup_${UUID.randomUUID().toString().replace("-", "").take(14)}"
        val ref = db.collection("support_requests").document(reqId)

        return try {
            ref.set(
                mapOf(
                    "userId" to uid,
                    "subject" to s.take(120),
                    "category" to category.take(40),
                    "message" to m.take(1500),
                    "status" to SupportStatus.OPEN.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }
}
