package com.example.data.repository

import com.example.data.model.AppSetting
import com.example.data.model.BcpWallet
import com.example.data.model.DiamondConfigPayload
import com.example.data.model.DiamondLedgerEntry
import com.example.data.model.DiamondWallet
import com.example.data.model.WalletTransaction
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.Json

/**
 * Read-only client wallet & transaction repository.
 * All BCP, Game Points, and Diamond credits, debits, reservations, and refunds are executed
 * exclusively by the authenticated Cloudflare Worker service account (or privileged Admin flows).
 */
class WalletRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun observeWallet(userId: String): Flow<BcpWallet> =
        db.collection("wallets").document(userId)
            .snapshots()
            .map { snap ->
                snap.toObject(BcpWallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: BcpWallet(id = userId, userId = userId)
            }

    suspend fun fetchWalletSnapshot(userId: String, forceServer: Boolean = false): BcpWallet? {
        return try {
            val source = if (forceServer) Source.SERVER else Source.DEFAULT
            db.collection("wallets").document(userId).get(source).await()
                .toObject(BcpWallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchDiamondWalletSnapshot(userId: String, forceServer: Boolean = false): DiamondWallet? {
        return try {
            val source = if (forceServer) Source.SERVER else Source.DEFAULT
            db.collection("diamond_wallets").document(userId).get(source).await()
                .toObject(DiamondWallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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

    fun observeDiamondWallet(userId: String): Flow<DiamondWallet> =
        db.collection("diamond_wallets").document(userId)
            .snapshots()
            .map { snap ->
                snap.toObject(DiamondWallet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: DiamondWallet(id = userId, userId = userId)
            }

    fun observeDiamondLedger(userId: String): Flow<List<DiamondLedgerEntry>> =
        db.collection("diamond_ledger")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(DiamondLedgerEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }

    fun observeDiamondConfig(): Flow<DiamondConfigPayload> =
        db.collection("app_settings").document("diamond_config")
            .snapshots()
            .map { snap ->
                val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (setting != null && setting.payloadJson.isNotBlank()) {
                    try {
                        json.decodeFromString<DiamondConfigPayload>(setting.payloadJson).normalized()
                    } catch (_: Exception) {
                        DiamondConfigPayload()
                    }
                } else DiamondConfigPayload()
            }
}
