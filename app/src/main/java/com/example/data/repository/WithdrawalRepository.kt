package com.example.data.repository

import com.example.core.AnalyticsManager
import com.example.data.model.AppSetting
import com.example.data.model.PaymentMethodRule
import com.example.data.model.WithdrawalRequest
import com.example.data.model.WithdrawalSettingsPayload
import com.example.data.model.WithdrawalStatus
import com.example.data.model.WithdrawalSystemStatus
import com.example.data.remote.BackendClientProvider
import com.example.data.remote.CancelWithdrawalRequest
import com.example.data.remote.TrustedWithdrawalRequest
import com.example.data.remote.WithdrawalEligibilityResponse
import com.example.data.remote.WithdrawalQuotaResponse
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class WithdrawalDailyUsage(
    val dateKey: String = WithdrawalRepository.utcDateKeyNow(),
    val count: Int = 0,
    val totalBcp: Long = 0L,
    val methodCounts: Map<String, Int> = emptyMap(),
    val methodBcp: Map<String, Long> = emptyMap()
)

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

    /**
     * Read-only observer of the server-maintained UTC daily withdrawal counter document.
     * Enforcement and mutation happen exclusively on the trusted Cloudflare Worker.
     */
    fun observeTodayWithdrawalDaily(userId: String): Flow<WithdrawalDailyUsage> {
        val dateKey = utcDateKeyNow()
        return db.collection("users").document(userId)
            .collection("withdrawal_daily").document(dateKey)
            .snapshots()
            .map { snap ->
                if (!snap.exists()) {
                    WithdrawalDailyUsage(dateKey = dateKey)
                } else {
                    val rawMethodCounts = snap.get("methodCounts") as? Map<*, *>
                    val rawMethodBcp = snap.get("methodBcp") as? Map<*, *>
                    WithdrawalDailyUsage(
                        dateKey = snap.getString("dateKey")?.ifBlank { dateKey } ?: dateKey,
                        count = (snap.getLong("count") ?: 0L).coerceAtLeast(0L).toInt(),
                        totalBcp = (snap.getLong("totalBcp") ?: 0L).coerceAtLeast(0L),
                        methodCounts = rawMethodCounts?.entries
                            ?.mapNotNull { (k, v) ->
                                val key = (k as? String)?.uppercase() ?: return@mapNotNull null
                                val value = (v as? Number)?.toInt() ?: return@mapNotNull null
                                key to value.coerceAtLeast(0)
                            }?.toMap().orEmpty(),
                        methodBcp = rawMethodBcp?.entries
                            ?.mapNotNull { (k, v) ->
                                val key = (k as? String)?.uppercase() ?: return@mapNotNull null
                                val value = (v as? Number)?.toLong() ?: return@mapNotNull null
                                key to value.coerceAtLeast(0L)
                            }?.toMap().orEmpty()
                    )
                }
            }
    }

    suspend fun fetchWithdrawalQuota(): Result<WithdrawalQuotaResponse> {
        try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val api = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Withdrawal backend service is not configured."))
        return try {
            val response = api.getWithdrawalQuota()
            val body = response.body()
            if (response.isSuccessful && body != null && body.success) {
                Result.success(body)
            } else {
                val msg = BackendClientProvider.parseErrorMessage(
                    response,
                    "Unable to fetch authoritative withdrawal quota (${response.code()})."
                )
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchWithdrawalEligibility(): Result<WithdrawalEligibilityResponse> {
        try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val api = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(IllegalStateException("Withdrawal backend service is not configured."))
        return try {
            val response = api.getWithdrawalEligibility()
            val body = response.body()
            if (response.isSuccessful && body != null && body.success) {
                Result.success(body)
            } else {
                val msg = BackendClientProvider.parseErrorMessage(
                    response,
                    "Unable to load withdrawal eligibility (${response.code()})."
                )
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        fun utcDateKeyNow(nowMillis: Long = System.currentTimeMillis()): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            fmt.timeZone = TimeZone.getTimeZone("UTC")
            return fmt.format(Date(nowMillis))
        }
    }

    /**
     * Submits withdrawal requests strictly through the authenticated trusted backend Worker.
     * Fees, exchange rates, min/max bounds, UTC daily limits (global & per-method),
     * and wallet bucket allocation are computed and committed atomically server-side.
     * Never falls back to direct client-side Firestore financial writes.
     */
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
        if (settings.requireFixedAmountSelection && settings.fixedWithdrawalAmounts.isNotEmpty()) {
            val enabledBoxes = settings.fixedWithdrawalAmounts.filter { it.enabled && it.amountBcp > 0L }
            if (enabledBoxes.none { it.amountBcp == amountBcp }) {
                return Result.failure(IllegalArgumentException("Please select one of the enabled withdrawal amount boxes."))
            }
        } else if (amountBcp < methodRule.minBcp || amountBcp > methodRule.maxBcp) {
            return Result.failure(IllegalArgumentException("Amount must be between ${methodRule.minBcp} and ${methodRule.maxBcp} BCP."))
        }

        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId) return Result.failure(IllegalStateException("User mismatch"))

        val api = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(
                IllegalStateException("Withdrawal backend service is not configured. Please try again later.")
            )

        val cleanCallerKey = idempotencyKey?.trim()?.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")?.take(40).orEmpty()
        val wdKey = if (cleanCallerKey.isNotEmpty()) {
            cleanCallerKey
        } else {
            UUID.randomUUID().toString().replace("-", "").take(16)
        }

        return try {
            // Send ONLY user intent — never send client-calculated fee, rate, payout, or device dateKey.
            val response = api.requestWithdrawal(
                TrustedWithdrawalRequest(
                    method = methodRule.method,
                    amountBcp = amountBcp,
                    paymentDetails = trimmedDetails,
                    idempotencyKey = wdKey
                )
            )
            val body = response.body()
            if (!response.isSuccessful || body == null || !body.success) {
                val msg = body?.message?.takeIf { it.isNotBlank() }
                    ?: BackendClientProvider.parseErrorMessage(
                        response,
                        "Withdrawal request rejected (${response.code()}). Please retry."
                    )
                return Result.failure(IllegalStateException(msg))
            }

            AnalyticsManager.logWithdrawalEvent(
                eventName = AnalyticsManager.EVENT_WITHDRAWAL_REQUEST_SUBMITTED,
                method = body.method.ifBlank { methodRule.method },
                status = body.status.ifBlank { WithdrawalStatus.REQUESTED.name }
            )

            Result.success(
                WithdrawalRequest(
                    id = body.withdrawalId,
                    userId = uid,
                    method = body.method.ifBlank { methodRule.method },
                    amountBcp = body.amountBcp,
                    feeBcp = body.feeBcp,
                    netBcp = body.netBcp,
                    amountFromEligible = body.amountFromEligible,
                    amountFromNonCashable = body.amountFromNonCashable,
                    eligibleBalanceBefore = body.eligibleBalanceBefore,
                    nonCashableBalanceBefore = body.nonCashableBalanceBefore,
                    exchangeRateAtRequest = body.exchangeRateAtRequest,
                    currencyCode = body.currencyCode.ifBlank { methodRule.currencyCode },
                    estimatedPayoutAmount = body.estimatedPayoutAmount,
                    paymentDetails = trimmedDetails,
                    status = body.status.ifBlank { WithdrawalStatus.REQUESTED.name },
                    idempotencyKey = body.idempotencyKey
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Unable to reach withdrawal service. Please retry."))
        }
    }

    /**
     * Cancels a REQUESTED or PENDING withdrawal strictly through the trusted backend Worker
     * so exact bucket restoration and same-UTC-day quota release happen atomically.
     */
    suspend fun cancelWithdrawal(userId: String, request: WithdrawalRequest): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid != userId || request.userId != uid) {
            return Result.failure(IllegalStateException("Unauthorized cancellation."))
        }
        val api = BackendClientProvider.createOrNull(auth)
            ?: return Result.failure(
                IllegalStateException("Withdrawal backend service is not configured. Please try again later.")
            )

        return try {
            val response = api.cancelWithdrawal(CancelWithdrawalRequest(withdrawalId = request.id))
            val body = response.body()
            if (!response.isSuccessful || body == null || !body.success) {
                val msg = body?.message?.takeIf { it.isNotBlank() }
                    ?: BackendClientProvider.parseErrorMessage(
                        response,
                        "Unable to cancel withdrawal (${response.code()})."
                    )
                return Result.failure(IllegalStateException(msg))
            }
            AnalyticsManager.logWithdrawalEvent(
                eventName = AnalyticsManager.EVENT_WITHDRAWAL_CANCELLED,
                method = request.method,
                status = WithdrawalStatus.CANCELLED.name
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Unable to cancel withdrawal. Please retry."))
        }
    }
}
