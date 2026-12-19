package com.example.data.repository

import com.example.core.AnalyticsManager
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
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
        paymentDetails: String,
        idempotencyKey: String? = null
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
            currencyCode = methodRule.currencyCode,
            fixedFeeBcp = methodRule.fixedFeeBcp
        )
        val feeBcp = breakdown.feeBcp
        val netBcp = breakdown.netBcp
        val estimatedPayout = breakdown.finalPayable.coerceAtLeast(0.01)

        val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

        val cleanCallerKey = idempotencyKey?.trim()?.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")?.take(40).orEmpty()
        val wdId = if (cleanCallerKey.isNotEmpty()) {
            if (cleanCallerKey.startsWith("wd_${uid}_")) cleanCallerKey else "wd_${uid}_$cleanCallerKey"
        } else {
            "wd_${uid}_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        }
        val txIdemKey = "wd_res_$wdId"
        val walletRef = db.collection("wallets").document(uid)
        val wdRef = db.collection("withdrawals").document(wdId)
        val txRef = db.collection("transactions").document("tx_$txIdemKey")
        val dailyRef = db.collection("users").document(uid).collection("withdrawal_daily").document(dateKey)

        return try {
            var allocatedFromEligible = 0L
            var allocatedFromNonCashable = 0L
            var eligibleSnapshot = 0L
            var nonCashableSnapshot = 0L

            db.runTransaction { tx ->
                // All reads strictly before any writes
                val existingWdSnap = tx.get(wdRef)
                val existingTxSnap = tx.get(txRef)
                val walletSnap = tx.get(walletRef)
                val dailySnap = tx.get(dailyRef)

                if (existingWdSnap.exists() || existingTxSnap.exists()) {
                    throw IllegalStateException("Duplicate withdrawal request blocked.")
                }

                val usedCountToday = (dailySnap.getLong("count") ?: 0L).toInt().coerceAtLeast(0)
                val usedBcpToday = (dailySnap.getLong("totalBcp") ?: 0L).coerceAtLeast(0L)
                WithdrawalPolicy.checkDailyWithdrawalLimit(
                    amountBcp = amountBcp,
                    usedCountToday = usedCountToday,
                    usedBcpToday = usedBcpToday,
                    dailyEligibilityEnabled = settings.dailyWithdrawalEligibilityEnabled,
                    globalDailyLimitCount = settings.dailyWithdrawalLimitCount,
                    globalDailyLimitBcp = settings.dailyWithdrawalLimitBcp,
                    methodDailyLimitCount = methodRule.dailyLimitCount,
                    methodDailyLimitBcp = methodRule.dailyLimitBcp
                ).getOrThrow()

                val eligible = walletSnap.getLong("eligibleBalance") ?: 0L
                val nonCashable = walletSnap.getLong("nonCashableBalance") ?: 0L
                val pending = walletSnap.getLong("pendingReserved") ?: 0L

                val allocation = WithdrawalPolicy.allocateWithdrawal(
                    eligibleBalance = eligible,
                    nonCashableBalance = nonCashable,
                    amountBcp = amountBcp
                ).getOrThrow()

                allocatedFromEligible = allocation.fromEligible
                allocatedFromNonCashable = allocation.fromNonCashable
                eligibleSnapshot = eligible
                nonCashableSnapshot = nonCashable
                val newPending = pending + amountBcp

                tx.set(
                    dailyRef,
                    mapOf(
                        "userId" to uid,
                        "dateKey" to dateKey,
                        "count" to (usedCountToday + 1).toLong(),
                        "totalBcp" to (usedBcpToday + amountBcp),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                tx.update(
                    walletRef,
                    mapOf(
                        "totalBalance" to allocation.newTotal,
                        "eligibleBalance" to allocation.newEligible,
                        "nonCashableBalance" to allocation.newNonCashable,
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
                        "amountFromEligible" to allocation.fromEligible,
                        "amountFromNonCashable" to allocation.fromNonCashable,
                        "eligibleBalanceBefore" to eligible,
                        "nonCashableBalanceBefore" to nonCashable,
                        "exchangeRateAtRequest" to methodRule.exchangeRatePerBcp,
                        "currencyCode" to methodRule.currencyCode,
                        "estimatedPayoutAmount" to estimatedPayout,
                        "paymentDetails" to trimmedDetails,
                        "status" to WithdrawalStatus.REQUESTED.name,
                        "idempotencyKey" to txIdemKey,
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
                        "idempotencyKey" to txIdemKey,
                        "balanceAfter" to allocation.newTotal,
                        "amountFromEligible" to allocation.fromEligible,
                        "amountFromNonCashable" to allocation.fromNonCashable,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()

            // Create privacy-safe in-app notification for submitted withdrawal
            db.collection("users").document(uid).collection("notifications").document("notif_$wdId")
                .set(
                    mapOf(
                        "userId" to uid,
                        "title" to "Withdrawal Requested",
                        "body" to "Your ${methodRule.displayName} withdrawal request has been submitted for review.",
                        "category" to "WITHDRAWAL_SUBMITTED",
                        "deepLinkRoute" to "withdraw",
                        "read" to false,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

            AnalyticsManager.logWithdrawalEvent(
                eventName = AnalyticsManager.EVENT_WITHDRAWAL_REQUEST_SUBMITTED,
                method = methodRule.method,
                status = WithdrawalStatus.REQUESTED.name
            )

            Result.success(
                WithdrawalRequest(
                    id = wdId,
                    userId = uid,
                    method = methodRule.method,
                    amountBcp = amountBcp,
                    feeBcp = feeBcp,
                    netBcp = netBcp,
                    amountFromEligible = allocatedFromEligible,
                    amountFromNonCashable = allocatedFromNonCashable,
                    eligibleBalanceBefore = eligibleSnapshot,
                    nonCashableBalanceBefore = nonCashableSnapshot,
                    exchangeRateAtRequest = methodRule.exchangeRatePerBcp,
                    currencyCode = methodRule.currencyCode,
                    estimatedPayoutAmount = estimatedPayout,
                    paymentDetails = trimmedDetails,
                    status = WithdrawalStatus.REQUESTED.name,
                    idempotencyKey = txIdemKey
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
            val preCheckSnap = try { wdRef.get().await() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            val hasStoredSplit = preCheckSnap?.getLong("amountFromEligible") != null &&
                preCheckSnap.getLong("amountFromNonCashable") != null
            val historicalTransactions = if (!hasStoredSplit) {
                try {
                    db.collection("transactions")
                        .whereEqualTo("userId", uid)
                        .get()
                        .await()
                        .toObjects(
                            com.example.data.model.WalletTransaction::class.java,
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

            db.runTransaction { tx ->
                // All reads strictly before writes
                val wdSnap = tx.get(wdRef)
                val relTxSnap = tx.get(txRef)
                val walletSnap = tx.get(walletRef)

                if (!wdSnap.exists()) {
                    throw IllegalStateException("Withdrawal request not found.")
                }
                if (wdSnap.getString("userId") != uid) {
                    throw IllegalStateException("Unauthorized cancellation.")
                }
                val status = wdSnap.getString("status") ?: ""
                if (status != WithdrawalStatus.REQUESTED.name && status != WithdrawalStatus.PENDING.name) {
                    throw IllegalStateException("Only REQUESTED or PENDING withdrawals can be cancelled.")
                }
                if (relTxSnap.exists()) {
                    throw IllegalStateException("Withdrawal funds were already released.")
                }

                val actualAmountBcp = wdSnap.getLong("amountBcp") ?: request.amountBcp
                val explicitFromEligible = wdSnap.getLong("amountFromEligible")
                val explicitFromNonCashable = wdSnap.getLong("amountFromNonCashable")
                val wdCreatedAt = wdSnap.getTimestamp("createdAt") ?: request.createdAt
                val wdIdemKey = wdSnap.getString("idempotencyKey") ?: request.idempotencyKey

                val origReserveTx = historicalTransactions.firstOrNull {
                    (wdIdemKey.isNotBlank() && it.id == "tx_$wdIdemKey") ||
                        it.id == "tx_wd_res_${request.id}" ||
                        (it.type == TransactionType.WITHDRAWAL_RESERVE.name && it.referenceId == request.id)
                }
                val reserveTxFromEligible = origReserveTx?.let {
                    if (it.amountFromEligible + it.amountFromNonCashable == actualAmountBcp &&
                        (it.amountFromEligible > 0L || it.amountFromNonCashable > 0L)
                    ) {
                        it.amountFromEligible
                    } else null
                }
                val reserveTxFromNonCashable = origReserveTx?.let {
                    if (it.amountFromEligible + it.amountFromNonCashable == actualAmountBcp &&
                        (it.amountFromEligible > 0L || it.amountFromNonCashable > 0L)
                    ) {
                        it.amountFromNonCashable
                    } else null
                }

                val refundAllocation = WithdrawalPolicy.resolveRefundAllocation(
                    amountBcp = actualAmountBcp,
                    explicitFromEligible = explicitFromEligible,
                    explicitFromNonCashable = explicitFromNonCashable,
                    reserveTxFromEligible = reserveTxFromEligible,
                    reserveTxFromNonCashable = reserveTxFromNonCashable,
                    withdrawalId = request.id,
                    withdrawalIdempotencyKey = wdIdemKey,
                    withdrawalCreatedAt = wdCreatedAt,
                    historicalTransactions = historicalTransactions
                )

                val eligible = walletSnap.getLong("eligibleBalance") ?: 0L
                val nonCashable = walletSnap.getLong("nonCashableBalance") ?: 0L
                val pending = walletSnap.getLong("pendingReserved") ?: 0L

                val restored = WithdrawalPolicy.computeRefundBalances(
                    currentEligible = eligible,
                    currentNonCashable = nonCashable,
                    currentPendingReserved = pending,
                    fromEligible = refundAllocation.fromEligible,
                    fromNonCashable = refundAllocation.fromNonCashable
                )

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
                        "totalBalance" to restored.newTotal,
                        "eligibleBalance" to restored.newEligible,
                        "nonCashableBalance" to restored.newNonCashable,
                        "pendingReserved" to restored.newPendingReserved,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                tx.set(
                    txRef,
                    mapOf(
                        "userId" to uid,
                        "type" to TransactionType.WITHDRAWAL_RELEASE.name,
                        "source" to TransactionSource.WITHDRAWAL.name,
                        "amount" to actualAmountBcp,
                        "withdrawableEligible" to (refundAllocation.fromEligible > 0L),
                        "status" to TransactionStatus.COMPLETED.name,
                        "description" to "Released $actualAmountBcp BCP from cancelled withdrawal",
                        "referenceId" to request.id,
                        "idempotencyKey" to releaseKey,
                        "balanceAfter" to restored.newTotal,
                        "amountFromEligible" to refundAllocation.fromEligible,
                        "amountFromNonCashable" to refundAllocation.fromNonCashable,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }.await()
            AnalyticsManager.logWithdrawalEvent(
                eventName = AnalyticsManager.EVENT_WITHDRAWAL_CANCELLED,
                method = request.method,
                status = WithdrawalStatus.CANCELLED.name
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, wdRef.path)
            Result.failure(e)
        }
    }
}
