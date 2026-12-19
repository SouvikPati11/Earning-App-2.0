package com.example.data.repository

import com.example.core.AnalyticsManager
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
        message: String,
        senderName: String = "User"
    ): Result<Unit> {
        val s = subject.trim()
        val m = message.trim()
        if (s.length < 3) return Result.failure(IllegalArgumentException("Subject must be at least 3 characters."))
        if (m.length < 5) return Result.failure(IllegalArgumentException("Message must be at least 5 characters."))
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val reqId = "sup_${UUID.randomUUID().toString().replace("-", "").take(14)}"
        val ref = db.collection("support_requests").document(reqId)
        val now = System.currentTimeMillis()
        val initialMsg = mapOf(
            "id" to "initial",
            "senderRole" to "USER",
            "senderId" to uid,
            "senderName" to senderName.trim().ifBlank { "User" }.take(60),
            "text" to m.take(1500),
            "createdAtMillis" to now
        )

        return try {
            ref.set(
                mapOf(
                    "userId" to uid,
                    "subject" to s.take(120),
                    "category" to category.take(40),
                    "message" to m.take(1500),
                    "status" to SupportStatus.OPEN.name,
                    "messages" to listOf(initialMsg),
                    "lastRepliedBy" to uid,
                    "lastRepliedAtMillis" to now,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            AnalyticsManager.logSupportEvent(AnalyticsManager.EVENT_SUPPORT_TICKET_CREATED, SupportStatus.OPEN.name)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun sendUserSupportReply(
        request: SupportRequest,
        replyText: String,
        senderName: String = "User"
    ): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (request.userId != uid) return Result.failure(IllegalStateException("Ticket ownership mismatch."))
        if (request.status == SupportStatus.CLOSED.name) {
            return Result.failure(IllegalStateException("This ticket is closed."))
        }
        val clean = replyText.trim().take(1500)
        if (clean.length < 2) {
            return Result.failure(IllegalArgumentException("Please enter a reply message."))
        }
        val ref = db.collection("support_requests").document(request.id)
        val now = System.currentTimeMillis()
        val baseThread = request.resolvedMessages()
        val newMsg = com.example.data.model.SupportMessage(
            id = "msg_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            senderRole = "USER",
            senderId = uid,
            senderName = senderName.trim().ifBlank { "User" }.take(60),
            text = clean,
            createdAtMillis = now
        )
        val updatedMessages = (baseThread + newMsg).takeLast(50).map { msg ->
            mapOf(
                "id" to msg.id,
                "senderRole" to msg.senderRole,
                "senderId" to msg.senderId,
                "senderName" to msg.senderName,
                "text" to msg.text,
                "createdAtMillis" to msg.createdAtMillis
            )
        }
        val nextStatus = if (request.status == SupportStatus.IN_PROGRESS.name) {
            SupportStatus.IN_PROGRESS.name
        } else {
            SupportStatus.OPEN.name
        }
        return try {
            ref.update(
                mapOf(
                    "status" to nextStatus,
                    "messages" to updatedMessages,
                    "lastRepliedBy" to uid,
                    "lastRepliedAtMillis" to now,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            AnalyticsManager.logSupportEvent(AnalyticsManager.EVENT_SUPPORT_TICKET_REPLIED, nextStatus)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, ref.path)
            Result.failure(e)
        }
    }
}
