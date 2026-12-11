package com.example.data.repository

import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.AppSetting
import com.example.data.model.PaymentMethodRule
import com.example.data.model.TransactionSource
import com.example.data.model.TransactionStatus
import com.example.data.model.TransactionType
import com.example.data.model.WithdrawalRequest
import com.example.data.model.WithdrawalSettingsPayload
import com.example.data.model.WithdrawalStatus
import com.example.data.model.WithdrawalSystemStatus
import com.example.domain.WithdrawalPolicy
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
import kotlinx.serialization.json.Json
import java.util.UUID

class WithdrawalRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Google Sign-In required.")

    fun observeWithdrawalSettings(): Flow<WithdrawalSettingsPayload> =
        db.collection("app_settings").document("withdrawal")
            .snapshots()
            .map { snap ->
                val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (setting != null && setting.payloadJson.isNotBlank()) {
                    try {
                        json.decodeFromString<WithdrawalSettingsPayload>(setting.payloadJson)
                    } catch (_: Exception) {
                        WithdrawalSettingsPayload()
                    }
                } else {
                    WithdrawalSettingsPayload()
                }
            }

    fun observeUserWithdrawals(userId: String): Flow<List<WithdrawalRequest>> =
        db.collection("withdrawals")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(WithdrawalRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    suspend fun requestWithdrawal(
        userId: String,
        settings: WithdrawalSettingsPayload,
        methodRule: PaymentMethodRule,
        amountBcp: Long,
        paymentDetails: String
    ): Result<WithdrawalRequest> {
        when (settings.systemStatusEnum()) {
            WithdrawalSystemStatus.HOLD ->
                return Result.failure(IllegalStateException("Withdrawals are temporarily on HOLD by Admin."))
            WithdrawalSystemStatus.DEACTIVATED ->
                return Result.failure(IllegalStateException("Withdrawals are currently deactivated by Admin."))
            WithdrawalSystemStatus.ACTIVE -> Unit
        }
        if (!methodRule.enabled) {
            return Result.failure(IllegalStateException("${methodRule.displayName} is currently disabled by Admin."))
        }
        val trimmedDetails = paymentDetails.trim()
        if (trimmedDetails.length < 3 || trimmedDetails.length > 300) {
            return Result.failure(IllegalArgumentException("Please enter valid payout details (3-300 characters)."))
        }
        if (amountBcp < methodRule.minBcp || amountBcp > methodRule.maxBcp) {
            return Result.failure(IllegalArgumentException("Amount must be between ${methodRule.minBcp} and ${methodRule.maxBcp} BCP."))
        }

        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("User mismatch"))

        val breakdown = WithdrawalPolicy.calculateBreakdown(
            amountBcp = amountBcp,
            exchangeRatePerBcp = methodRule.exchangeRatePerBcp,
            feePercent = methodRule.feePercent,
            currencyCode = methodRule.currencyCode
        )
        val feeBcp = breakdown.feeBcp
        val netBcp = breakdown.netBcp
        val estimatedPayout = breakdown.finalPayable.coerceAtLeast(0.01)

        val wdId = "wd_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val idempotencyKey = "wd_res_$wdId"
        val walletRef = db.collection("wallets").document(uid)
        val wdRef = db.collection("withdrawals").document(wdId)
        val txRef = db.collection("transactions").document("tx_$idempotencyKey")

        return try {
            db.runTransaction { tx ->
                val walletSnap = tx.get(walletRef)
                val eligible = walletSnap.getLong("eligibleBalance") ?: 0L
                val nonCashable = walletSnap.getLong("nonCashableBalance") ?: 0L
                val pending = walletSnap.getLong("pendingReserved") ?: 0L
                val totalAvailable = eligible + nonCashable

                if (totalAvailable < amountBcp) {
                    throw IllegalStateException(
                        "Insufficient BCP balance. Available: $totalAvailable BCP."
                    )
                }

                val fromEligible = minOf(eligible, amountBcp)
                val fromNonCashable = amountBcp - fromEligible
                val newEligible = eligible - fromEligible
                val newNonCashable = nonCashable - fromNonCashable
                val newTotal = newEligible + newNonCashable
                val newPending = pending + amountBcp

                tx.update(
                    walletRef,
                    mapOf(
                        "totalBalance" to newTotal,
                        "eligibleBalance" to newEligible,
                        "nonCashableBalance" to newNonCashable,
                        "pendingReserved" to newPending,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                tx.set(
                    wdRef,
                    mapOf(
                        "userId" to uid,
                        "method" to methodRule.method,
                        "amountBcp" to amountBcp,
                        "feeBcp" to feeBcp,
                        "netBcp" to netBcp,
                        "exchangeRateAtRequest" to methodRule.exchangeRatePerBcp,
                        "currencyCode" to methodRule.currencyCode,
                        "estimatedPayoutAmount" to estimatedPayout,
                        "paymentDetails" to trimmedDetails,
                        "status" to WithdrawalStatus.REQUESTED.name,
                        "idempotencyKey" to idempotencyKey,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                tx.set(
                    txRef,
                    mapOf(
                        "userId" to uid,
                        "type" to TransactionType.WITHDRAWAL_RESERVE.name,
                        "source" to TransactionSource.WITHDRAWAL.name,
                        "amount" to amountBcp,
                        "withdrawableEligible" to true,
                        "status" to TransactionStatus.PENDING.name,
                        "description" to "Reserved $amountBcp BCP for ${methodRule.displayName} withdrawal",
                        "referenceId" to wdId,
                        "idempotencyKey" to idempotencyKey,
                        "balanceAfter" to newTotal,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            // Create in-app notification for submitted withdrawal
            db.collection("users").document(uid).collection("notifications").document("notif_$wdId")
                .set(
                    mapOf(
                        "userId" to uid,
                        "title" to "Withdrawal Requested",
                        "body" to "Your $amountBcp BCP (${methodRule.displayName}) request is queued for review.",
                        "category" to "WITHDRAWAL_SUBMITTED",
                        "deepLinkRoute" to "withdraw",
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

            Result.success(
                WithdrawalRequest(
                    id = wdId,
                    userId = uid,
                    method = methodRule.method,
                    amountBcp = amountBcp,
                    feeBcp = feeBcp,
                    netBcp = netBcp,
                    exchangeRateAtRequest = methodRule.exchangeRatePerBcp,
                    currencyCode = methodRule.currencyCode,
                    estimatedPayoutAmount = estimatedPayout,
                    paymentDetails = trimmedDetails,
                    status = WithdrawalStatus.REQUESTED.name,
                    idempotencyKey = idempotencyKey
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, wdRef.path)
            Result.failure(e)
        }
    }

    suspend fun cancelWithdrawal(userId: String, request: WithdrawalRequest): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId || request.userId != uid) {
            return Result.failure(IllegalStateException("Unauthorized cancellation."))
        }
        val wdRef = db.collection("withdrawals").document(request.id)
        val walletRef = db.collection("wallets").document(uid)
        val releaseKey = "wd_rel_${request.id}"
        val txRef = db.collection("transactions").document("tx_$releaseKey")

        return try {
            db.runTransaction { tx ->
                val wdSnap = tx.get(wdRef)
                val status = wdSnap.getString("status") ?: ""
                if (status != WithdrawalStatus.REQUESTED.name && status != WithdrawalStatus.PENDING.name) {
                    throw IllegalStateException("Only REQUESTED or PENDING withdrawals can be cancelled.")
                }
                if (tx.get(txRef).exists()) {
                    throw IllegalStateException("Withdrawal funds were already released.")
                }
                val walletSnap = tx.get(walletRef)
                val eligible = walletSnap.getLong("eligibleBalance") ?: 0L
                val nonCashable = walletSnap.getLong("nonCashableBalance") ?: 0L
                val pending = walletSnap.getLong("pendingReserved") ?: 0L

                val newEligible = eligible + request.amountBcp
                val newTotal = newEligible + nonCashable
                val newPending = (pending - request.amountBcp).coerceAtLeast(0L)

                tx.update(
                    wdRef,
                    mapOf(
                        "status" to WithdrawalStatus.CANCELLED.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.update(
                    walletRef,
                    mapOf(
                        "totalBalance" to newTotal,
                        "eligibleBalance" to newEligible,
                        "pendingReserved" to newPending,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    txRef,
                    mapOf(
                        "userId" to uid,
                        "type" to TransactionType.WITHDRAWAL_RELEASE.name,
                        "source" to TransactionSource.WITHDRAWAL.name,
                        "amount" to request.amountBcp,
                        "withdrawableEligible" to true,
                        "status" to TransactionStatus.COMPLETED.name,
                        "description" to "Released ${request.amountBcp} BCP from cancelled withdrawal",
                        "referenceId" to request.id,
                        "idempotencyKey" to releaseKey,
                        "balanceAfter" to newTotal,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, wdRef.path)
            Result.failure(e)
        }
    }
}
