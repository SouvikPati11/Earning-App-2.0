package com.example.ui.auth

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException

/**
 * Maps Credential Manager, Google ID, and Firebase Auth throwables into safe diagnostic
 * summaries and clear, actionable user-facing messages. Never exposes tokens or secrets.
 */
data class AuthErrorResolution(
    val userMessage: String,
    val isCancellation: Boolean = false,
    val canRetry: Boolean = true,
    val diagnosticCode: String
)

object AuthErrorMapper {

    fun map(throwable: Throwable): AuthErrorResolution {
        return when (throwable) {
            is GetCredentialCancellationException -> AuthErrorResolution(
                userMessage = "Sign-in cancelled. Tap \"Continue with Google\" whenever you're ready.",
                isCancellation = true,
                canRetry = true,
                diagnosticCode = "CREDENTIAL_CANCELLED"
            )

            is NoCredentialException -> AuthErrorResolution(
                userMessage = "No Google account was found for sign-in on this device. Please add or sign into a Google account in device Settings, then try again.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "NO_CREDENTIAL"
            )

            is GetCredentialProviderConfigurationException -> AuthErrorResolution(
                userMessage = "Google Credential Manager is unavailable or Google Play Services needs an update on this device.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "PROVIDER_CONFIG_ERROR"
            )

            is GetCredentialUnsupportedException -> AuthErrorResolution(
                userMessage = "Credential Manager sign-in is unsupported on this device configuration. Update Google Play Services and try again.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "UNSUPPORTED_CREDENTIAL"
            )

            is GetCredentialInterruptedException -> AuthErrorResolution(
                userMessage = "Google Sign-In was interrupted before finishing. Please tap Retry.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "CREDENTIAL_INTERRUPTED"
            )

            is GoogleIdTokenParsingException -> AuthErrorResolution(
                userMessage = "Could not verify the Google ID token returned by this device. Please try again.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "INVALID_GOOGLE_ID_TOKEN"
            )

            is GetCredentialException -> mapGenericCredentialException(
                type = throwable.type,
                rawMessage = throwable.message
            )

            is FirebaseNetworkException -> AuthErrorResolution(
                userMessage = "Network error while contacting Firebase Authentication. Check your connection and retry.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "FIREBASE_NETWORK_ERROR"
            )

            is FirebaseAuthException -> mapFirebaseAuthCode(throwable.errorCode)

            else -> {
                val msg = throwable.message.orEmpty()
                when {
                    msg.contains("default_web_client_id", ignoreCase = true) -> AuthErrorResolution(
                        userMessage = "Firebase Web OAuth Client ID is missing in this build configuration.",
                        isCancellation = false,
                        canRetry = false,
                        diagnosticCode = "MISSING_WEB_CLIENT_ID"
                    )
                    msg.contains("Activity context required", ignoreCase = true) -> AuthErrorResolution(
                        userMessage = "Unable to launch Google account selector from this screen state. Please reopen and retry.",
                        isCancellation = false,
                        canRetry = true,
                        diagnosticCode = "MISSING_ACTIVITY_CONTEXT"
                    )
                    else -> AuthErrorResolution(
                        userMessage = "Unable to complete Google Sign-In right now. Please check your connection and try again.",
                        isCancellation = false,
                        canRetry = true,
                        diagnosticCode = "UNKNOWN_${throwable::class.java.simpleName}"
                    )
                }
            }
        }
    }

    internal fun mapGenericCredentialException(type: String?, rawMessage: String?): AuthErrorResolution {
        val msg = rawMessage.orEmpty()
        val isDeveloperConfigIssue = msg.contains("10:", ignoreCase = true) ||
            msg.contains("DEVELOPER_ERROR", ignoreCase = true) ||
            msg.contains("28444", ignoreCase = true) ||
            msg.contains("Caller not whitelisted", ignoreCase = true)

        return if (isDeveloperConfigIssue) {
            AuthErrorResolution(
                userMessage = "Google Sign-In verification failed for this app signature. Register this build's SHA-1/SHA-256 fingerprint in Firebase Console and refresh google-services.json.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "OAUTH_SIGNATURE_MISMATCH"
            )
        } else {
            AuthErrorResolution(
                userMessage = "Google account selector could not complete (${type ?: "credential error"}). Please check Google Play Services and retry.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "CREDENTIAL_ERROR_${type ?: "GENERIC"}"
            )
        }
    }

    internal fun mapFirebaseAuthCode(errorCode: String): AuthErrorResolution {
        return when (errorCode) {
            "ERROR_OPERATION_NOT_ALLOWED" -> AuthErrorResolution(
                userMessage = "Google Sign-In is not enabled in Firebase Authentication Console yet.",
                isCancellation = false,
                canRetry = false,
                diagnosticCode = errorCode
            )
            "ERROR_USER_DISABLED" -> AuthErrorResolution(
                userMessage = "This account has been disabled. Contact support for assistance.",
                isCancellation = false,
                canRetry = false,
                diagnosticCode = errorCode
            )
            "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_USER_TOKEN" -> AuthErrorResolution(
                userMessage = "Google credential could not be verified by Firebase. Ensure Firebase Google Auth and SHA fingerprints match this build.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = errorCode
            )
            "ERROR_NETWORK_REQUEST_FAILED" -> AuthErrorResolution(
                userMessage = "Network error while authenticating with Firebase. Please retry.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = errorCode
            )
            else -> AuthErrorResolution(
                userMessage = "Firebase authentication error ($errorCode). Please try again.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = errorCode
            )
        }
    }
}
