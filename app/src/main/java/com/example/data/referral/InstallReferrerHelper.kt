package com.example.data.referral

import android.content.Context
import android.util.Log
import com.android.installreferrer.api.InstallReferrerClient
import com.android.installreferrer.api.InstallReferrerStateListener
import com.example.core.PreferencesManager
import com.example.domain.ReferralPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

sealed interface InstallReferrerFetchOutcome {
    data class CodeCaptured(val referralCode: String) : InstallReferrerFetchOutcome
    data object NoReferralCode : InstallReferrerFetchOutcome
    data object FeatureNotSupported : InstallReferrerFetchOutcome
    data object DeveloperError : InstallReferrerFetchOutcome
    data class TransientFailure(val responseCode: Int?, val reason: String) : InstallReferrerFetchOutcome
}

/**
 * Integrates the official Google Play Install Referrer API.
 * - Captures `referral_code` once per installation and persists it locally until authentication.
 * - Leaves transient failures (SERVICE_UNAVAILABLE / disconnect) unchecked so launch retries safely.
 * - Never awards any reward directly; the authenticated backend validates and settles referrals.
 */
object InstallReferrerHelper {
    private const val TAG = "InstallReferrerHelper"
    private val inFlight = AtomicBoolean(false)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun captureIfNeededAsync(
        context: Context,
        preferencesManager: PreferencesManager
    ) {
        if (!inFlight.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        ioScope.launch {
            try {
                val prefs = preferencesManager.preferencesFlow.first()
                if (prefs.installReferrerChecked || prefs.pendingReferralProcessed) {
                    return@launch
                }
                val outcome = queryInstallReferrer(appContext)
                applyOutcomeToPreferences(outcome, preferencesManager)
            } catch (e: Exception) {
                Log.w(TAG, "Install Referrer capture deferred: ${e.message}")
            } finally {
                inFlight.set(false)
            }
        }
    }

    internal suspend fun applyOutcomeToPreferences(
        outcome: InstallReferrerFetchOutcome,
        preferencesManager: PreferencesManager
    ) {
        when (outcome) {
            is InstallReferrerFetchOutcome.CodeCaptured -> {
                preferencesManager.savePendingInstallReferrerCode(outcome.referralCode)
                Log.d(TAG, "Captured install referral code for post-auth validation.")
            }

            InstallReferrerFetchOutcome.NoReferralCode,
            InstallReferrerFetchOutcome.FeatureNotSupported,
            InstallReferrerFetchOutcome.DeveloperError -> {
                preferencesManager.markInstallReferrerCheckedWithoutCode()
                Log.d(TAG, "Install Referrer check finalized ($outcome).")
            }

            is InstallReferrerFetchOutcome.TransientFailure -> {
                // Keep installReferrerChecked = false so a future launch retries cleanly.
                Log.w(
                    TAG,
                    "Install Referrer temporarily unavailable (code=${outcome.responseCode}): ${outcome.reason}"
                )
            }
        }
    }

    internal fun mapResponse(
        responseCode: Int,
        rawReferrer: String?
    ): InstallReferrerFetchOutcome {
        return when (responseCode) {
            InstallReferrerClient.InstallReferrerResponse.OK -> {
                val extracted = ReferralPolicy.extractReferralCodeFromInstallReferrer(rawReferrer)
                if (extracted != null) {
                    InstallReferrerFetchOutcome.CodeCaptured(extracted)
                } else {
                    InstallReferrerFetchOutcome.NoReferralCode
                }
            }

            InstallReferrerClient.InstallReferrerResponse.FEATURE_NOT_SUPPORTED ->
                InstallReferrerFetchOutcome.FeatureNotSupported

            InstallReferrerClient.InstallReferrerResponse.DEVELOPER_ERROR ->
                InstallReferrerFetchOutcome.DeveloperError

            InstallReferrerClient.InstallReferrerResponse.SERVICE_UNAVAILABLE,
            InstallReferrerClient.InstallReferrerResponse.SERVICE_DISCONNECTED,
            InstallReferrerClient.InstallReferrerResponse.PERMISSION_ERROR ->
                InstallReferrerFetchOutcome.TransientFailure(responseCode, "Play Store service unavailable")

            else ->
                InstallReferrerFetchOutcome.TransientFailure(responseCode, "Unexpected referrer response code")
        }
    }

    private suspend fun queryInstallReferrer(context: Context): InstallReferrerFetchOutcome =
        suspendCancellableCoroutine { continuation ->
            val resumed = AtomicBoolean(false)
            val client = try {
                InstallReferrerClient.newBuilder(context).build()
            } catch (e: Exception) {
                if (resumed.compareAndSet(false, true)) {
                    continuation.resume(
                        InstallReferrerFetchOutcome.TransientFailure(
                            null,
                            e.message ?: "Failed to build InstallReferrerClient"
                        )
                    )
                }
                return@suspendCancellableCoroutine
            }

            fun finish(outcome: InstallReferrerFetchOutcome) {
                runCatching { client.endConnection() }
                if (resumed.compareAndSet(false, true) && continuation.isActive) {
                    continuation.resume(outcome)
                }
            }

            continuation.invokeOnCancellation {
                runCatching { client.endConnection() }
            }

            try {
                client.startConnection(object : InstallReferrerStateListener {
                    override fun onInstallReferrerSetupFinished(responseCode: Int) {
                        val outcome = if (responseCode == InstallReferrerClient.InstallReferrerResponse.OK) {
                            try {
                                val rawReferrer = client.installReferrer?.installReferrer
                                mapResponse(responseCode, rawReferrer)
                            } catch (e: Exception) {
                                InstallReferrerFetchOutcome.TransientFailure(
                                    responseCode,
                                    e.message ?: "Failed to read install referrer details"
                                )
                            }
                        } else {
                            mapResponse(responseCode, null)
                        }
                        finish(outcome)
                    }

                    override fun onInstallReferrerServiceDisconnected() {
                        finish(
                            InstallReferrerFetchOutcome.TransientFailure(
                                InstallReferrerClient.InstallReferrerResponse.SERVICE_DISCONNECTED,
                                "Install referrer service disconnected"
                            )
                        )
                    }
                })
            } catch (e: Exception) {
                finish(
                    InstallReferrerFetchOutcome.TransientFailure(
                        null,
                        e.message ?: "Failed to start Install Referrer connection"
                    )
                )
            }
        }
}
