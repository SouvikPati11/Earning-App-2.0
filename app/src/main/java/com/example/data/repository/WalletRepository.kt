package com.example.data.repository

import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.BcpWallet
import com.example.data.model.TransactionSource
import com.example.data.model.TransactionStatus
import com.example.data.model.TransactionType
import com.example.data.model.WalletTransaction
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
import java.util.UUID

class WalletRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Google Sign-In required.")

    fun observeWallet(userId: String): Flow<BcpWallet> =
        db.collection("wallets").document(userId)
            .snapshots()
            .map { snap ->
                snap.toObject(BcpWallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: BcpWallet(id = userId, userId = userId)
            }

    suspend fun fetchWalletSnapshot(userId: String): BcpWallet? {
        return try {
            db.collection("wallets").document(userId).get().await()
                .toObject(BcpWallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    fun observeTransactions(userId: String): Flow<List<WalletTransaction>> =
        db.collection("transactions")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(WalletTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    /**
     * Atomically credits BCP to the single wallet and appends an immutable ledger transaction.
     * Prevents duplicate credits using deterministic idempotency keys as transaction document IDs.
     * Policy guarantee: ADMOB_REWARD is strictly locked to nonCashableBalance.
     */
    suspend fun atomicCreditBcp(
        userId: String,
        amount: Long,
        source: TransactionSource,
        withdrawableEligible: Boolean,
        description: String,
        idempotencyKey: String,
        referenceId: String? = null
    ): Result<Long> {
        if (amount <= 0L) return Result.failure(IllegalArgumentException("Credit amount must be positive."))
        val safeKey = WalletLedgerPolicy.sanitizeKey(idempotencyKey)
        val txDocId = WalletLedgerPolicy.txDocId(safeKey)
        val effectiveWithdrawable = WalletLedgerPolicy.isWithdrawableAllowedForSource(source, withdrawableEligible)
        val walletRef = db.collection("wallets").document(userId)
        val txRef = db.collection("transactions").document(txDocId)
        val userRef = db.collection("users").document(userId)

        return try {
            requireUserId()
            val newTotal = db.runTransaction { tx ->
                // All reads strictly before writes
                val existingTx = tx.get(txRef)
                val walletSnap = tx.get(walletRef)
                val userSnap = tx.get(userRef)

                if (existingTx.exists()) {
                    throw IllegalStateException("Duplicate transaction blocked ($safeKey).")
                }

                val eligible = walletSnap.getLong("eligibleBalance") ?: 0L
                val nonCashable = walletSnap.getLong("nonCashableBalance") ?: 0L
                val pending = walletSnap.getLong("pendingReserved") ?: 0L
                val lifetimeEarned = walletSnap.getLong("lifetimeEarned") ?: 0L
                val lifetimeWithdrawn = walletSnap.getLong("lifetimeWithdrawn") ?: 0L

                val newEligible = if (effectiveWithdrawable) eligible + amount else eligible
                val newNonCashable = if (!effectiveWithdrawable) nonCashable + amount else nonCashable
                val updatedTotal = newEligible + newNonCashable

                if (!walletSnap.exists()) {
                    tx.set(
                        walletRef,
                        mapOf(
                            "userId" to userId,
                            "totalBalance" to updatedTotal,
                            "eligibleBalance" to newEligible,
                            "nonCashableBalance" to newNonCashable,
                            "pendingReserved" to pending,
                            "lifetimeEarned" to lifetimeEarned + amount,
                            "lifetimeWithdrawn" to lifetimeWithdrawn,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    tx.update(
                        walletRef,
                        mapOf(
                            "totalBalance" to updatedTotal,
                            "eligibleBalance" to newEligible,
                            "nonCashableBalance" to newNonCashable,
                            "lifetimeEarned" to lifetimeEarned + amount,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                if (userSnap.exists()) {
                    val prevEarned = userSnap.getLong("totalBcpEarned") ?: 0L
                    tx.update(
                        userRef,
                        mapOf(
                            "totalBcpEarned" to prevEarned + amount,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val txPayload = mapOf(
                    "userId" to userId,
                    "type" to TransactionType.CREDIT.name,
                    "source" to source.name,
                    "amount" to amount,
                    "withdrawableEligible" to effectiveWithdrawable,
                    "status" to TransactionStatus.COMPLETED.name,
                    "description" to description.take(240),
                    "referenceId" to referenceId?.take(128),
                    "idempotencyKey" to safeKey,
                    "balanceAfter" to updatedTotal,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>

                tx.set(txRef, txPayload)
                updatedTotal
            }.await()
            Result.success(newTotal)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, txRef.path)
            Result.failure(e)
        }
    }

    /**
     * Atomically debits BCP from the single wallet (used for Ludo entry fees).
     * Consumes non-cashable balance first, then eligible balance, preventing negative balances.
     */
    suspend fun atomicDebitBcp(
        userId: String,
        amount: Long,
        type: TransactionType,
        source: TransactionSource,
        description: String,
        referenceId: String? = null
    ): Result<Long> {
        if (amount <= 0L) return Result.failure(IllegalArgumentException("Debit amount must be positive."))
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("Cross-user debit blocked."))

        val idempotencyKey = "debit_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val walletRef = db.collection("wallets").document(userId)
        val txRef = db.collection("transactions").document("tx_$idempotencyKey")

        return try {
            val updatedTotal = db.runTransaction { tx ->
                val walletSnap = tx.get(walletRef)
                val eligible = walletSnap.getLong("eligibleBalance") ?: 0L
                val nonCashable = walletSnap.getLong("nonCashableBalance") ?: 0L
                val total = eligible + nonCashable
                if (total < amount) {
                    throw IllegalStateException("Insufficient BCP balance. Required: $amount BCP, available: $total BCP.")
                }

                val fromNonCashable = minOf(nonCashable, amount)
                val fromEligible = amount - fromNonCashable
                val newNonCashable = nonCashable - fromNonCashable
                val newEligible = eligible - fromEligible
                val newTotal = newEligible + newNonCashable

                tx.update(
                    walletRef,
                    mapOf(
                        "totalBalance" to newTotal,
                        "eligibleBalance" to newEligible,
                        "nonCashableBalance" to newNonCashable,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                val payload = mapOf(
                    "userId" to userId,
                    "type" to type.name,
                    "source" to source.name,
                    "amount" to amount,
                    "withdrawableEligible" to (fromEligible > 0L),
                    "currencyBucket" to "BCP",
                    "status" to TransactionStatus.COMPLETED.name,
                    "description" to description.take(240),
                    "referenceId" to referenceId?.take(128),
                    "idempotencyKey" to idempotencyKey,
                    "balanceAfter" to newTotal,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>

                tx.set(txRef, payload)
                newTotal
            }.await()
            Result.success(updatedTotal)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, walletRef.path)
            Result.failure(e)
        }
    }

    /**
     * Strictly isolated Game Points credit (non-cashable, non-withdrawable).
     * Never modifies eligibleBalance, nonCashableBalance, or totalBalance.
     */
    suspend fun atomicCreditGamePoints(
        userId: String,
        amount: Long,
        source: TransactionSource,
        description: String,
        idempotencyKey: String,
        referenceId: String? = null
    ): Result<Long> {
        if (amount <= 0L) return Result.failure(IllegalArgumentException("Game Points amount must be positive."))
        val safeKey = WalletLedgerPolicy.sanitizeKey(idempotencyKey)
        val txRef = db.collection("transactions").document(WalletLedgerPolicy.txDocId(safeKey))
        val walletRef = db.collection("wallets").document(userId)

        return try {
            requireUserId()
            val newGp = db.runTransaction { tx ->
                val existingTx = tx.get(txRef)
                val walletSnap = tx.get(walletRef)
                if (existingTx.exists()) {
                    return@runTransaction walletSnap.getLong("gamePointsBalance") ?: 0L
                }
                val currentGp = walletSnap.getLong("gamePointsBalance") ?: 0L
                val updatedGp = currentGp + amount

                if (!walletSnap.exists()) {
                    tx.set(
                        walletRef,
                        mapOf(
                            "userId" to userId,
                            "totalBalance" to 0L,
                            "eligibleBalance" to 0L,
                            "nonCashableBalance" to 0L,
                            "gamePointsBalance" to updatedGp,
                            "pendingReserved" to 0L,
                            "lifetimeEarned" to 0L,
                            "lifetimeWithdrawn" to 0L,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    tx.update(
                        walletRef,
                        mapOf(
                            "gamePointsBalance" to updatedGp,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val payload = mapOf(
                    "userId" to userId,
                    "type" to TransactionType.GAME_POINTS_CREDIT.name,
                    "source" to source.name,
                    "amount" to amount,
                    "withdrawableEligible" to false,
                    "currencyBucket" to "GAME_POINTS",
                    "status" to TransactionStatus.COMPLETED.name,
                    "description" to description.take(240),
                    "referenceId" to referenceId?.take(128),
                    "idempotencyKey" to safeKey,
                    "balanceAfter" to updatedGp,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>

                tx.set(txRef, payload)
                updatedGp
            }.await()
            Result.success(newGp)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, txRef.path)
            Result.failure(e)
        }
    }

    /**
     * Strictly isolated Game Points debit for Ludo Contests.
     * Never touches withdrawable or cashable BCP balances.
     */
    suspend fun atomicDebitGamePoints(
        userId: String,
        amount: Long,
        description: String,
        referenceId: String? = null
    ): Result<Long> {
        if (amount <= 0L) return Result.failure(IllegalArgumentException("Game Points debit must be positive."))
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("Cross-user Game Points debit blocked."))

        val idempotencyKey = "gp_debit_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val walletRef = db.collection("wallets").document(userId)
        val txRef = db.collection("transactions").document("tx_$idempotencyKey")

        return try {
            val newGp = db.runTransaction { tx ->
                val walletSnap = tx.get(walletRef)
                val currentGp = walletSnap.getLong("gamePointsBalance") ?: 0L
                if (currentGp < amount) {
                    throw IllegalStateException("Insufficient Game Points. Need $amount GP, available $currentGp GP.")
                }
                val updatedGp = currentGp - amount
                tx.update(
                    walletRef,
                    mapOf(
                        "gamePointsBalance" to updatedGp,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )

                val payload = mapOf(
                    "userId" to userId,
                    "type" to TransactionType.GAME_POINTS_DEBIT.name,
                    "source" to TransactionSource.LUDO_MATCH.name,
                    "amount" to amount,
                    "withdrawableEligible" to false,
                    "currencyBucket" to "GAME_POINTS",
                    "status" to TransactionStatus.COMPLETED.name,
                    "description" to description.take(240),
                    "referenceId" to referenceId?.take(128),
                    "idempotencyKey" to idempotencyKey,
                    "balanceAfter" to updatedGp,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>

                tx.set(txRef, payload)
                updatedGp
            }.await()
            Result.success(newGp)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, walletRef.path)
            Result.failure(e)
        }
    }
}
