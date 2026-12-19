package com.example.data.repository

import com.example.data.model.BcpWallet
import com.example.data.model.WalletTransaction
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Read-only client wallet & transaction repository.
 * All BCP and Game Points credits, debits, reservations, and refunds are executed exclusively
 * by the authenticated Cloudflare Worker service account (or privileged Admin flows).
 */
class WalletRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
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
}
