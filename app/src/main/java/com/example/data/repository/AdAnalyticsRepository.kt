package com.example.data.repository

import android.util.Log
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.data.model.AdAnalyticsEvent
import com.example.data.model.AdAnalyticsEventType
import com.example.data.model.AdFormatType
import com.example.data.model.AdNetworkType
import com.example.data.model.AdRevenueReportEntry
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class AdAnalyticsRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth
) {
    private val telemetryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun recordEventAsync(
        network: AdNetworkType,
        format: AdFormatType,
        placement: String,
        eventType: AdAnalyticsEventType,
        adUnitId: String = "",
        errorCode: String = "",
        errorMessage: String = ""
    ) {
        val uid = auth.currentUser?.uid?.trim().orEmpty()
        if (uid.isEmpty()) return

        val now = Date()
        val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)
        val monthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(now)
        val country = Locale.getDefault().country.trim().uppercase(Locale.US).ifBlank { "UN" }.take(8)
        val eventId = "evt_${UUID.randomUUID().toString().replace("-", "").take(18)}"

        val payload = hashMapOf<String, Any>(
            "userId" to uid,
            "network" to network.name,
            "format" to format.name,
            "placement" to placement.trim().ifBlank { "general" }.take(60),
            "eventType" to eventType.name,
            "adUnitId" to adUnitId.trim().take(128),
            "errorCode" to errorCode.trim().take(40),
            "errorMessage" to errorMessage.trim().take(200),
            "countryCode" to country,
            "dateKey" to dateKey,
            "monthKey" to monthKey,
            "createdAt" to FieldValue.serverTimestamp()
        )

        telemetryScope.launch {
            try {
                db.collection("ad_analytics_events").document(eventId).set(payload).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "Skipped telemetry write (${eventType.name}/${network.name}): ${e.message}")
            }
        }
    }

    fun logEvent(
        network: AdNetworkType,
        format: AdFormatType,
        placement: String,
        eventType: AdAnalyticsEventType,
        unitId: String = "",
        errorCode: String = "",
        errorMessage: String = ""
    ) {
        recordEventAsync(
            network = network,
            format = format,
            placement = placement,
            eventType = eventType,
            adUnitId = unitId,
            errorCode = errorCode,
            errorMessage = errorMessage
        )
    }

    fun observeRecentAnalyticsEvents(limit: Long = 1500L): Flow<List<AdAnalyticsEvent>> =
        db.collection("ad_analytics_events")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limit)
            .snapshots()
            .map { snap ->
                snap.toObjects(AdAnalyticsEvent::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

    fun observeRevenueReports(): Flow<List<AdRevenueReportEntry>> =
        db.collection("ad_revenue_reports")
            .orderBy("dateKey", Query.Direction.DESCENDING)
            .limit(300L)
            .snapshots()
            .map { snap ->
                snap.toObjects(AdRevenueReportEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }

    suspend fun saveRevenueReport(entry: AdRevenueReportEntry): Result<Unit> {
        val adminUid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Admin sign-in required."))
        val cleanDate = entry.dateKey.trim()
        if (!cleanDate.matches(Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$"))) {
            return Result.failure(IllegalArgumentException("Enter date as YYYY-MM-DD."))
        }
        if (entry.reportedImpressions < 0L || entry.reportedEcpmUsd < 0.0 || entry.reportedRevenueUsd < 0.0) {
            return Result.failure(IllegalArgumentException("Impressions, eCPM, and revenue must be non-negative."))
        }
        val monthKey = cleanDate.take(7)
        val docId = entry.id.trim().ifBlank {
            "rep_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        }
        val ref = db.collection("ad_revenue_reports").document(docId)
        val payload = hashMapOf<String, Any>(
            "dateKey" to cleanDate,
            "monthKey" to monthKey,
            "network" to entry.network.trim().uppercase(Locale.US).ifBlank { "ADMOB" },
            "placement" to entry.placement.trim().lowercase(Locale.US).ifBlank { "all" }.take(60),
            "format" to entry.format.trim().uppercase(Locale.US).ifBlank { "ALL" },
            "countryCode" to entry.countryCode.trim().uppercase(Locale.US).ifBlank { "ALL" }.take(12),
            "reportedImpressions" to entry.reportedImpressions,
            "reportedEcpmUsd" to entry.reportedEcpmUsd,
            "reportedRevenueUsd" to entry.reportedRevenueUsd,
            "sourceLabel" to "MANUAL_OR_NETWORK_REPORT",
            "note" to entry.note.trim().take(240),
            "updatedBy" to adminUid,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return try {
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
            Result.failure(e)
        }
    }

    suspend fun deleteRevenueReport(reportId: String): Result<Unit> {
        val ref = db.collection("ad_revenue_reports").document(reportId.trim())
        return try {
            auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Admin sign-in required."))
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, ref.path)
            Result.failure(e)
        }
    }

    private companion object {
        const val TAG = "AdAnalyticsRepository"
    }
}
