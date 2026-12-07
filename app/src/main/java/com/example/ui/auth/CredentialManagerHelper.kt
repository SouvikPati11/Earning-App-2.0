package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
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
        val resultCredential = runAuthStage(
            stage = AuthStage.CREDENTIAL_REQUEST,
            details = "mode=INTERACTIVE package=${context.packageName}"
        ) {
            val activity = context.findActivity()
                ?: throw IllegalStateException("Activity context required for Google Sign-In.")

            val clientId = resolveWebClientId(activity)
            if (clientId.isBlank()) {
                throw IllegalStateException("Google Sign-In configuration missing: default_web_client_id not found.")
            }

            val credentialManager = CredentialManager.create(activity)
            val primaryOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
            val primaryRequest = GetCredentialRequest.Builder()
                .addCredentialOption(primaryOption)
                .build()

            try {
                credentialManager.getCredential(activity, primaryRequest).credential
            } catch (e: NoCredentialException) {
                AuthDiagnosticLogger.logWarning(
                    AuthStage.CREDENTIAL_REQUEST,
                    "GetSignInWithGoogleOption returned NoCredentialException; retrying unfiltered GetGoogleIdOption"
                )
                requestUnfilteredGoogleId(credentialManager, activity, clientId)
            } catch (e: GetCredentialUnsupportedException) {
                AuthDiagnosticLogger.logWarning(
                    AuthStage.CREDENTIAL_REQUEST,
                    "GetSignInWithGoogleOption unsupported; retrying unfiltered GetGoogleIdOption"
                )
                requestUnfilteredGoogleId(credentialManager, activity, clientId)
            }
        }

        authenticateWithGoogleCredential(resultCredential)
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
