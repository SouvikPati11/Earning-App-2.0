package com.example.data.remote

import com.example.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import com.squareup.moshi.JsonClass
import kotlinx.coroutines.tasks.await
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class IdempotentActionRequest(
    val idempotencyKey: String,
    val payload: Map<String, String> = emptyMap()
)

@JsonClass(generateAdapter = true)
data class TrustedRewardResponse(
    val success: Boolean,
    val rewardBcp: Long = 0L,
    val label: String = "",
    val segmentIndex: Int = -1,
    val probabilityPercent: Double = 0.0,
    val newBalance: Long = 0L,
    val cooldownUntilMillis: Long = 0L,
    val serverTimeMillis: Long = 0L,
    val message: String = ""
)

@JsonClass(generateAdapter = true)
data class ServerTimeResponse(
    val serverTimeMillis: Long = 0L,
    val dateKey: String = ""
)

@JsonClass(generateAdapter = true)
data class TrustedWithdrawalRequest(
    val method: String,
    val amountBcp: Long,
    val paymentDetails: String,
    val idempotencyKey: String
)

@JsonClass(generateAdapter = true)
data class TrustedNotificationRequest(
    val targetUserId: String,
    val title: String,
    val body: String,
    val category: String,
    val deepLinkRoute: String = ""
)

interface CloudflareBackendApi {
    @GET("api/time")
    suspend fun getServerTime(): Response<ServerTimeResponse>

    @POST("api/rewards/checkin")
    suspend fun claimDailyCheckin(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/rewards/scratch")
    suspend fun playScratchCard(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/rewards/spin")
    suspend fun playSpinWheel(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/rewards/admob")
    suspend fun verifyAdMobReward(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/rewards/winner-ad-bonus")
    suspend fun claimWinnerAdBonus(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/referrals/claim")
    suspend fun claimMultiLevelReferral(@Body body: IdempotentActionRequest): Response<TrustedRewardResponse>

    @POST("api/withdrawals/request")
    suspend fun requestWithdrawal(@Body body: TrustedWithdrawalRequest): Response<TrustedRewardResponse>

    @POST("api/admin/notify")
    suspend fun sendAdminPush(@Body body: TrustedNotificationRequest): Response<TrustedRewardResponse>
}

object BackendClientProvider {
    fun isConfigured(): Boolean = BuildConfig.BACKEND_BASE_URL.isNotBlank()

    fun createOrNull(auth: FirebaseAuth): CloudflareBackendApi? {
        val baseUrl = BuildConfig.BACKEND_BASE_URL.trim()
        if (baseUrl.isBlank()) return null
        val normalized = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"

        val authInterceptor = Interceptor { chain ->
            val original = chain.request()
            val token = try {
                val user = auth.currentUser
                if (user != null) {
                    com.google.android.gms.tasks.Tasks.await(user.getIdToken(false)).token
                } else null
            } catch (_: Exception) {
                null
            }
            val req = if (!token.isNullOrBlank()) {
                original.newBuilder()
                    .header("Authorization", "Bearer $token")
                    .build()
            } else original
            chain.proceed(req)
        }

        val logging = HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
        }

        val client = OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .addInterceptor(logging)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()

        return Retrofit.Builder()
            .baseUrl(normalized)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create())
            .build()
            .create(CloudflareBackendApi::class.java)
    }

    suspend fun getFreshToken(auth: FirebaseAuth): String? {
        return try {
            auth.currentUser?.getIdToken(false)?.await()?.token
        } catch (_: Exception) {
            null
        }
    }
}
