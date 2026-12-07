package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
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
    private const val TAG = "BcpAuth"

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
            Log.d(TAG, "Existing Firebase Auth session detected.")
            return true
        }
        val activity = context.findActivity() ?: return false
        val clientId = resolveWebClientId(activity)
        if (clientId.isBlank()) {
            Log.w(TAG, "Silent sign-in skipped: default_web_client_id unavailable.")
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
            Log.d(TAG, "Checking returning-user Google credential silently.")
            val credentialManager = CredentialManager.create(activity)
            val cred = credentialManager.getCredential(activity, request).credential
            authenticateWithGoogleCredential(cred)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "No silent Google session available (${e::class.java.simpleName}).")
            false
        }
    }

    /**
     * Launches the interactive Google account selector using Jetpack Credential Manager,
     * falling back once to an unfiltered single-option GetGoogleIdOption sheet when devices
     * report NoCredentialException / GetCredentialUnsupportedException for GetSignInWithGoogleOption.
     */
    suspend fun signInInteractive(context: Context) {
        val activity = context.findActivity()
            ?: throw IllegalStateException("Activity context required for Google Sign-In.")

        val clientId = resolveWebClientId(activity)
        if (clientId.isBlank()) {
            throw IllegalStateException("Google Sign-In configuration missing: default_web_client_id not found.")
        }

        val credentialManager = CredentialManager.create(activity)
        Log.d(TAG, "Starting interactive Google Sign-In via CredentialManager (package=${activity.packageName}).")

        val primaryOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val primaryRequest = GetCredentialRequest.Builder()
            .addCredentialOption(primaryOption)
            .build()

        val resultCredential = try {
            credentialManager.getCredential(activity, primaryRequest).credential
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            throw e
        } catch (e: NoCredentialException) {
            Log.w(TAG, "Primary GetSignInWithGoogleOption returned NoCredentialException; trying unfiltered GetGoogleIdOption fallback.")
            requestUnfilteredGoogleId(credentialManager, activity, clientId)
        } catch (e: GetCredentialUnsupportedException) {
            Log.w(TAG, "Primary GetSignInWithGoogleOption unsupported; trying unfiltered GetGoogleIdOption fallback.")
            requestUnfilteredGoogleId(credentialManager, activity, clientId)
        }

        authenticateWithGoogleCredential(resultCredential)
        Log.d(TAG, "Firebase Google authentication completed successfully.")
    }

    private suspend fun requestUnfilteredGoogleId(
        credentialManager: CredentialManager,
        activity: Activity,
        clientId: String
    ): androidx.credentials.Credential {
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

    private suspend fun authenticateWithGoogleCredential(cred: androidx.credentials.Credential) {
        if (cred !is CustomCredential || cred.type != TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            throw IllegalStateException("Unexpected credential type received: ${cred.type}")
        }
        val idToken = GoogleIdTokenCredential.createFrom(cred.data).idToken
        if (idToken.isBlank()) {
            throw IllegalStateException("Google ID token was empty.")
        }
        Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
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
                    Log.w(TAG, "Failed to clear credential state: ${e.message}")
                } finally {
                    Firebase.auth.signOut()
                    onSignOutComplete()
                }
            }
        }
    }
}
