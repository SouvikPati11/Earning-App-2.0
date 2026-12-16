package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.BuildConfig
import com.example.R
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/**
 * Unwraps ContextWrapper chains cleanly to recover the host Activity required by Credential Manager.
 */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

object CredentialManagerHelper {

    internal fun resolveWebClientId(context: Context): String = try {
        context.getString(R.string.default_web_client_id).trim()
    } catch (_: Exception) {
        ""
    }

    internal fun isValidWebClientId(clientId: String): Boolean =
        clientId.isNotBlank() && clientId.endsWith(".apps.googleusercontent.com")

    /**
     * Collects safe, non-secret runtime diagnostics (package, build type, public APK cert SHA-1,
     * Play Services status/version, and Web Client ID suffix) to isolate Sign-In failures on device.
     * Never includes tokens, API keys, or secrets.
     */
    fun collectSafeAuthEnvironment(context: Context): String {
        val pkg = context.packageName
        val buildType = if (BuildConfig.DEBUG) "debug" else "release"
        val signingSha1 = readAppSigningSha1(context) ?: "unknown"
        val signingHistorySuffix = readSigningHistorySuffix(context)
        val gmsAvailability = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context)
        }.getOrDefault(-1)
        val gmsVersion = runCatching {
            val info = context.packageManager.getPackageInfo("com.google.android.gms", 0)
            info.versionName ?: "unknown"
        }.getOrDefault("unavailable")
        val clientId = resolveWebClientId(context)
        val webClientSuffix = if (isValidWebClientId(clientId)) {
            "ok(...${clientId.removeSuffix(".apps.googleusercontent.com").takeLast(6)})"
        } else if (clientId.isBlank()) {
            "missing"
        } else {
            "invalid_format"
        }
        return "pkg=$pkg build=$buildType sha1=$signingSha1$signingHistorySuffix gmsCode=$gmsAvailability gmsVer=$gmsVersion webClient=$webClientSuffix"
    }

    private fun sha1Hex(certBytes: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(certBytes).joinToString(":") { "%02X".format(it) }

    @Suppress("DEPRECATION")
    private fun readAppSigningSha1(context: Context): String? = runCatching {
        val pm = context.packageManager
        val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo ?: return null
            // Prefer apkContentsSigners (the active cert signing this APK) over oldest entry in signingCertificateHistory.
            val active = signingInfo.apkContentsSigners?.firstOrNull()
                ?: signingInfo.signingCertificateHistory?.lastOrNull()
            active?.toByteArray()
        } else {
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            info.signatures?.firstOrNull()?.toByteArray()
        } ?: return null
        sha1Hex(certBytes)
    }.getOrNull()

    private fun readSigningHistorySuffix(context: Context): String = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return ""
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val signingInfo = info.signingInfo ?: return ""
        val history = signingInfo.signingCertificateHistory ?: return ""
        if (history.size <= 1) return ""
        val hashes = history.joinToString(",") { sha1Hex(it.toByteArray()).take(11) + "..." }
        " sha1Hist(${history.size})=[$hashes]"
    }.getOrDefault("")

    /**
     * Silent returning-user Credential Manager lookup (authorized accounts only).
     * Returns true if Firebase Auth session is active after lookup, false otherwise.
     */
    suspend fun attemptSilentSignIn(context: Context): Boolean {
        if (Firebase.auth.currentUser != null) {
            AuthDiagnosticLogger.logStageSuccess(
                AuthStage.FIREBASE_SIGN_IN,
                "Existing Firebase Auth session active"
            )
            return true
        }
        val activity = context.findActivity() ?: return false
        val clientId = resolveWebClientId(activity)
        if (clientId.isBlank()) {
            AuthDiagnosticLogger.logWarning(
                AuthStage.CREDENTIAL_REQUEST,
                "Silent sign-in skipped: default_web_client_id unavailable"
            )
            return false
        }

        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(true)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        return try {
            AuthDiagnosticLogger.logStageStart(AuthStage.CREDENTIAL_REQUEST, "mode=SILENT")
            val credentialManager = CredentialManager.create(activity)
            val cred = credentialManager.getCredential(activity, request).credential
            AuthDiagnosticLogger.logStageSuccess(AuthStage.CREDENTIAL_REQUEST, "mode=SILENT")
            authenticateWithGoogleCredential(cred)
            true
        } catch (e: CancellationException) {
            val nonCancelCause = generateSequence(e.cause) { it.cause }
                .firstOrNull { it !is CancellationException }
            if (nonCancelCause == null) {
                throw e
            }
            AuthDiagnosticLogger.logWarning(
                AuthStage.CREDENTIAL_REQUEST,
                "Silent session skipped (${nonCancelCause::class.java.simpleName})"
            )
            false
        } catch (e: Exception) {
            AuthDiagnosticLogger.logWarning(
                AuthStage.CREDENTIAL_REQUEST,
                "No silent Google session available (${e::class.java.simpleName})"
            )
            false
        }
    }

    /**
     * Launches the interactive Google account selector using Jetpack Credential Manager,
     * falling back once to an unfiltered single-option GetGoogleIdOption sheet when devices
     * report NoCredentialException / GetCredentialUnsupportedException for GetSignInWithGoogleOption.
     */
    suspend fun signInInteractive(context: Context) {
        val envSummary = collectSafeAuthEnvironment(context)
        val resultCredential = runAuthStage(
            stage = AuthStage.CREDENTIAL_REQUEST,
            details = "mode=INTERACTIVE $envSummary"
        ) {
            val activity = context.findActivity()
                ?: throw IllegalStateException("Activity context required for Google Sign-In.")
            if (activity.isFinishing || activity.isDestroyed) {
                throw IllegalStateException("Activity context required for Google Sign-In (activity closing).")
            }

            val clientId = resolveWebClientId(activity)
            if (!isValidWebClientId(clientId)) {
                throw IllegalStateException("Google Sign-In configuration missing: default_web_client_id not found or invalid.")
            }

            val credentialManager = CredentialManager.create(activity)
            val primaryOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
            val primaryRequest = GetCredentialRequest.Builder()
                .addCredentialOption(primaryOption)
                .build()

            try {
                credentialManager.getCredential(activity, primaryRequest).credential
            } catch (primaryErr: CancellationException) {
                val nonCancelCause = generateSequence(primaryErr.cause) { it.cause }
                    .firstOrNull { it !is CancellationException }
                if (nonCancelCause == null) throw primaryErr
                if (!AuthErrorMapper.shouldRetryWithGoogleIdFallback(nonCancelCause)) {
                    throw nonCancelCause
                }
                retryUnfilteredGoogleIdAfterAbort(credentialManager, activity, clientId, nonCancelCause, envSummary)
            } catch (primaryErr: Exception) {
                if (!AuthErrorMapper.shouldRetryWithGoogleIdFallback(primaryErr)) {
                    throw primaryErr
                }
                retryUnfilteredGoogleIdAfterAbort(credentialManager, activity, clientId, primaryErr, envSummary)
            }
        }

        authenticateWithGoogleCredential(resultCredential)
    }

    private suspend fun retryUnfilteredGoogleIdAfterAbort(
        credentialManager: CredentialManager,
        activity: Activity,
        clientId: String,
        primaryErr: Throwable,
        envSummary: String
    ): Credential {
        val primaryMapped = AuthErrorMapper.map(primaryErr, envSummary)
        AuthDiagnosticLogger.logWarning(
            AuthStage.CREDENTIAL_REQUEST,
            "primary=GetSignInWithGoogleOption failed (${primaryErr::class.java.simpleName} code=${primaryMapped.diagnosticCode} msg=${primaryMapped.diagnosticSnapshot?.sanitizedMessage}); retrying fallback=GetGoogleIdOption"
        )
        return try {
            requestUnfilteredGoogleId(credentialManager, activity, clientId)
        } catch (fallbackErr: CancellationException) {
            val nonCancelCause = generateSequence(fallbackErr.cause) { it.cause }
                .firstOrNull { it !is CancellationException }
            if (nonCancelCause == null) throw fallbackErr
            throw AuthStageException(
                stage = AuthStage.CREDENTIAL_REQUEST,
                message = "primary=${primaryMapped.diagnosticCode} | fallback=${nonCancelCause::class.java.simpleName}: ${AuthErrorMapper.sanitizeMessage(nonCancelCause.message)}",
                cause = nonCancelCause
            )
        } catch (fallbackErr: Exception) {
            throw AuthStageException(
                stage = AuthStage.CREDENTIAL_REQUEST,
                message = "primary=${primaryMapped.diagnosticCode} | fallback=${fallbackErr::class.java.simpleName}: ${AuthErrorMapper.sanitizeMessage(fallbackErr.message)}",
                cause = fallbackErr
            )
        }
    }

    private suspend fun requestUnfilteredGoogleId(
        credentialManager: CredentialManager,
        activity: Activity,
        clientId: String
    ): Credential {
        val fallbackOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(clientId)
            .setAutoSelectEnabled(false)
            .build()
        val fallbackRequest = GetCredentialRequest.Builder()
            .addCredentialOption(fallbackOption)
            .build()
        return credentialManager.getCredential(activity, fallbackRequest).credential
    }

    private suspend fun authenticateWithGoogleCredential(cred: Credential) {
        val idToken = runAuthStage(
            stage = AuthStage.GOOGLE_ID_TOKEN_RETRIEVAL,
            details = "credentialType=${cred.type}"
        ) {
            if (cred !is CustomCredential || cred.type != TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                throw GoogleIdTokenParsingException(
                    IllegalStateException("Unexpected credential type received: ${cred.type}")
                )
            }
            val parsedToken = GoogleIdTokenCredential.createFrom(cred.data).idToken
            if (parsedToken.isBlank()) {
                throw GoogleIdTokenParsingException(
                    IllegalStateException("Google ID token was empty.")
                )
            }
            parsedToken
        }

        val firebaseCredential = runAuthStage(stage = AuthStage.FIREBASE_CREDENTIAL_CREATION) {
            GoogleAuthProvider.getCredential(idToken, null)
        }

        runAuthStage(stage = AuthStage.FIREBASE_SIGN_IN) {
            val result = Firebase.auth.signInWithCredential(firebaseCredential).await()
            if (result.user == null) {
                throw IllegalStateException("FirebaseAuth returned null user after credential sign-in.")
            }
        }
    }

    private suspend inline fun <T> runAuthStage(
        stage: AuthStage,
        details: String? = null,
        crossinline block: suspend () -> T
    ): T {
        AuthDiagnosticLogger.logStageStart(stage, details)
        return try {
            val value = block()
            AuthDiagnosticLogger.logStageSuccess(stage)
            value
        } catch (e: CancellationException) {
            val nonCancelCause = generateSequence(e.cause) { it.cause }
                .firstOrNull { it !is CancellationException }
            if (nonCancelCause != null) {
                throw AuthStageException(stage = stage, cause = nonCancelCause)
            }
            throw e
        } catch (e: AuthStageException) {
            throw e
        } catch (e: Throwable) {
            throw AuthStageException(stage = stage, cause = e)
        }
    }

    fun signOut(
        credentialManager: CredentialManager,
        scope: CoroutineScope,
        onSignOutComplete: () -> Unit = {}
    ) {
        scope.launch {
            withContext(NonCancellable) {
                try {
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                } catch (e: Exception) {
                    AuthDiagnosticLogger.logWarning(
                        AuthStage.CREDENTIAL_REQUEST,
                        "Failed to clear credential state on sign-out (${e::class.java.simpleName})"
                    )
                } finally {
                    Firebase.auth.signOut()
                    onSignOutComplete()
                }
            }
        }
    }
}
