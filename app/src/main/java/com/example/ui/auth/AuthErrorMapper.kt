package com.example.ui.auth

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Tracks the exact step of the end-to-end Google + Firebase + Firestore authentication flow.
 */
enum class AuthStage(val label: String) {
    CREDENTIAL_REQUEST("Credential Manager Result"),
    GOOGLE_ID_TOKEN_RETRIEVAL("Google ID Token Retrieval"),
    FIREBASE_CREDENTIAL_CREATION("Firebase GoogleAuthProvider Credential Creation"),
    FIREBASE_SIGN_IN("FirebaseAuth.signInWithCredential"),
    FIRESTORE_PROFILE_INIT("Firestore Profile Initialization"),
    UNKNOWN("Unknown Authentication Stage")
}

/**
 * Preserves the exact [AuthStage] alongside the root exception without masking its cause chain.
 */
class AuthStageException(
    val stage: AuthStage,
    message: String? = null,
    cause: Throwable
) : Exception(
    message ?: "${stage.name}: ${cause.message ?: cause::class.java.simpleName}",
    cause
)

/**
 * Distinct, actionable error categories shown to the user and logged in diagnostics.
 */
enum class AuthErrorCategory(
    val displayTitle: String,
    val badgeLabel: String
) {
    CANCELLED("Sign-In Cancelled", "USER_CANCELLED"),
    DEVELOPER_ERROR("OAuth / SHA Signature Error", "DEVELOPER_ERROR"),
    PLAY_SERVICES_ERROR("Google Play Services Error", "PLAY_SERVICES_ERROR"),
    INVALID_ID_TOKEN("Invalid Google ID Token", "INVALID_ID_TOKEN"),
    FIREBASE_AUTH_ERROR("Firebase Authentication Error", "FIREBASE_AUTH_ERROR"),
    NETWORK_ERROR("Network Connection Error", "NETWORK_ERROR"),
    FIRESTORE_INIT_ERROR("Firestore Profile Init Error", "FIRESTORE_INIT_ERROR"),
    NO_CREDENTIAL("No Google Account Found", "NO_CREDENTIAL"),
    CONFIGURATION_ERROR("Build Configuration Error", "CONFIG_ERROR"),
    UNKNOWN("Authentication Error", "AUTH_ERROR")
}

data class AuthDiagnosticSnapshot(
    val stage: AuthStage,
    val category: AuthErrorCategory,
    val diagnosticCode: String,
    val exceptionClass: String,
    val sanitizedMessage: String,
    val googleApiStatusCode: Int? = null,
    val googleApiStatusName: String? = null,
    val firebaseErrorCode: String? = null,
    val firestoreErrorCode: String? = null,
    val contextDetails: String? = null
)

/**
 * Maps Credential Manager, Google API, Google ID, Firebase Auth, and Firestore failures into
 * safe diagnostic summaries and clear, actionable user-facing messages. Never exposes tokens or secrets.
 */
data class AuthErrorResolution(
    val userMessage: String,
    val isCancellation: Boolean = false,
    val canRetry: Boolean = true,
    val diagnosticCode: String,
    val category: AuthErrorCategory = AuthErrorCategory.UNKNOWN,
    val stage: AuthStage = AuthStage.UNKNOWN,
    val diagnosticSnapshot: AuthDiagnosticSnapshot? = null
)

object AuthErrorMapper {

    private const val GOOGLE_SIGN_IN_FAILED_CODE = 12500
    private const val GOOGLE_SIGN_IN_CANCELLED_CODE = 12501
    private const val GOOGLE_SIGN_IN_CURRENTLY_IN_PROGRESS_CODE = 12502
    private const val CREDENTIAL_DEVELOPER_ERROR_SUBCODE = 28444

    private val jwtRegex = Regex("""eyJ[A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+){1,2}""")
    private val oauthAccessTokenRegex = Regex("""ya29\.[A-Za-z0-9._-]+""")
    private val bearerRegex = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]+""")
    private val secretKeyValueRegex = Regex(
        """(?i)\b(id_?token|access_?token|refresh_?token|auth_?token|password|client_?secret|secret|credential)\s*[:=]\s*[^\s,;]+"""
    )
    private val statusCodeInBracketsRegex = Regex("""\[(\d{1,5})]""")
    private val statusCodePrefixRegex = Regex("""(?:^|\s|status(?:Code)?\s*[:=]\s*)(\d{1,5}):(?=\s|$)""")
    private val developerErrorTenRegex = Regex("""(?<!\d)10:\s""")

    fun map(throwable: Throwable, contextDetails: String? = null): AuthErrorResolution {
        val stage = extractStage(throwable)
        val rootThrowable = unwrapStageWrapper(throwable)
        val causes = collectCauses(rootThrowable)

        val apiException = causes.filterIsInstance<ApiException>().firstOrNull()
        val firebaseAuthException = causes.filterIsInstance<FirebaseAuthException>().firstOrNull()
        val firebaseNetworkException = causes.filterIsInstance<FirebaseNetworkException>().firstOrNull()
        val firestoreException = causes.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
        val tokenParsingException = causes.filterIsInstance<GoogleIdTokenParsingException>().firstOrNull()
        val ioException = causes.filterIsInstance<IOException>().firstOrNull()

        val googleApiStatusCode = apiException?.statusCode ?: extractGoogleApiStatusCode(causes)
        val firebaseErrorCode = firebaseAuthException?.errorCode
        val firestoreErrorCode = firestoreException?.code?.name

        val baseResolution = resolveClassification(
            stage = stage,
            rootThrowable = rootThrowable,
            causes = causes,
            apiException = apiException,
            firebaseAuthException = firebaseAuthException,
            firebaseNetworkException = firebaseNetworkException,
            firestoreException = firestoreException,
            tokenParsingException = tokenParsingException,
            ioException = ioException,
            googleApiStatusCode = googleApiStatusCode
        )

        val stageWrapperMessage = (throwable as? AuthStageException)?.message?.takeIf {
            it.startsWith("primary=")
        }
        val rawDetail = stageWrapperMessage ?: rootThrowable.message
        val snapshot = AuthDiagnosticSnapshot(
            stage = stage,
            category = baseResolution.category,
            diagnosticCode = baseResolution.diagnosticCode,
            exceptionClass = rootThrowable::class.java.name,
            sanitizedMessage = sanitizeMessage(rawDetail),
            googleApiStatusCode = googleApiStatusCode,
            googleApiStatusName = googleApiStatusCode?.let { CommonStatusCodes.getStatusCodeString(it) },
            firebaseErrorCode = firebaseErrorCode,
            firestoreErrorCode = firestoreErrorCode,
            contextDetails = contextDetails?.let { sanitizeMessage(it) }
        )

        return baseResolution.copy(
            stage = stage,
            diagnosticSnapshot = snapshot
        )
    }

    private fun resolveClassification(
        stage: AuthStage,
        rootThrowable: Throwable,
        causes: List<Throwable>,
        apiException: ApiException?,
        firebaseAuthException: FirebaseAuthException?,
        firebaseNetworkException: FirebaseNetworkException?,
        firestoreException: FirebaseFirestoreException?,
        tokenParsingException: GoogleIdTokenParsingException?,
        ioException: IOException?,
        googleApiStatusCode: Int?
    ): AuthErrorResolution {
        val combinedMessages = causes.mapNotNull { it.message }.joinToString(" | ")

        // 1. Check DEVELOPER_ERROR (status 10 / 28444 / OAuth / SHA mismatch) FIRST so it is
        // never misclassified as user cancellation even if wrapped inside GetCredentialCancellationException.
        if (isDeveloperConfigError(googleApiStatusCode, combinedMessages)) {
            val codeSuffix = googleApiStatusCode ?: CommonStatusCodes.DEVELOPER_ERROR
            return AuthErrorResolution(
                userMessage = "Google Sign-In app verification failed (DEVELOPER_ERROR / code $codeSuffix). Confirm the APK signing SHA-1/SHA-256 fingerprint is registered in Firebase Console and google-services.json matches.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "OAUTH_SIGNATURE_MISMATCH",
                category = AuthErrorCategory.DEVELOPER_ERROR,
                stage = stage
            )
        }

        // 2. Check missing build / activity configuration errors.
        if (combinedMessages.contains("default_web_client_id", ignoreCase = true)) {
            return AuthErrorResolution(
                userMessage = "Firebase Web OAuth Client ID (default_web_client_id) is missing in this build configuration.",
                isCancellation = false,
                canRetry = false,
                diagnosticCode = "MISSING_WEB_CLIENT_ID",
                category = AuthErrorCategory.CONFIGURATION_ERROR,
                stage = stage
            )
        }
        if (combinedMessages.contains("Activity context required", ignoreCase = true)) {
            return AuthErrorResolution(
                userMessage = "Unable to launch Google account selector from this screen state. Reopen the screen and retry.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "MISSING_ACTIVITY_CONTEXT",
                category = AuthErrorCategory.CONFIGURATION_ERROR,
                stage = stage
            )
        }

        // 3. Check network connectivity failures across Firebase, IO, and Google API status codes.
        if (firebaseNetworkException != null ||
            ioException is UnknownHostException ||
            ioException is SocketTimeoutException ||
            ioException != null ||
            googleApiStatusCode == CommonStatusCodes.NETWORK_ERROR ||
            googleApiStatusCode == CommonStatusCodes.TIMEOUT ||
            firebaseAuthException?.errorCode == "ERROR_NETWORK_REQUEST_FAILED" ||
            hasNetworkErrorKeyword(combinedMessages)
        ) {
            val netCode = when {
                firebaseAuthException?.errorCode == "ERROR_NETWORK_REQUEST_FAILED" -> "ERROR_NETWORK_REQUEST_FAILED"
                googleApiStatusCode == CommonStatusCodes.TIMEOUT || ioException is SocketTimeoutException -> "NETWORK_TIMEOUT"
                else -> "NETWORK_ERROR"
            }
            return AuthErrorResolution(
                userMessage = "Network error during ${stage.label}. Check your internet connection and tap Retry.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = netCode,
                category = AuthErrorCategory.NETWORK_ERROR,
                stage = stage
            )
        }

        // 4. Check Firestore profile initialization errors explicitly.
        if (firestoreException != null || stage == AuthStage.FIRESTORE_PROFILE_INIT) {
            return mapFirestoreError(firestoreException, stage)
        }

        // 5. Check Invalid Google ID token parsing or credential construction stage failures.
        if (tokenParsingException != null ||
            stage == AuthStage.GOOGLE_ID_TOKEN_RETRIEVAL ||
            stage == AuthStage.FIREBASE_CREDENTIAL_CREATION
        ) {
            return AuthErrorResolution(
                userMessage = "Google returned an invalid or unreadable ID token during ${stage.label}. Please try again.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "INVALID_GOOGLE_ID_TOKEN",
                category = AuthErrorCategory.INVALID_ID_TOKEN,
                stage = stage
            )
        }

        // 6. Check FirebaseAuthException codes.
        if (firebaseAuthException != null) {
            return mapFirebaseAuthCode(firebaseAuthException.errorCode).copy(stage = stage)
        }

        // 7. Check underlying Google Play Services ApiException codes (including wrapped ones).
        if (apiException != null) {
            return mapGoogleApiException(apiException.statusCode, stage)
        }

        // 8. Check Credential Manager exceptions carefully.
        return when (rootThrowable) {
            is NoCredentialException -> AuthErrorResolution(
                userMessage = "No eligible Google account credential was returned for sign-in. Confirm a Google account is added in device Settings; on Play Store builds, confirm this app's runtime signing SHA-1 is registered in Firebase Console.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "NO_CREDENTIAL",
                category = AuthErrorCategory.NO_CREDENTIAL,
                stage = stage
            )

            is GetCredentialProviderConfigurationException -> AuthErrorResolution(
                userMessage = "Google Credential Manager provider is unavailable. Update Google Play Services and retry.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "PROVIDER_CONFIG_ERROR",
                category = AuthErrorCategory.PLAY_SERVICES_ERROR,
                stage = stage
            )

            is GetCredentialUnsupportedException -> AuthErrorResolution(
                userMessage = "Credential Manager sign-in is unsupported on this device configuration. Update Google Play Services.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "UNSUPPORTED_CREDENTIAL",
                category = AuthErrorCategory.PLAY_SERVICES_ERROR,
                stage = stage
            )

            is GetCredentialInterruptedException -> AuthErrorResolution(
                userMessage = "Google Sign-In was interrupted by Play Services before finishing. Please tap Retry.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "CREDENTIAL_INTERRUPTED",
                category = AuthErrorCategory.PLAY_SERVICES_ERROR,
                stage = stage
            )

            is GetCredentialCancellationException -> mapCancellationException(
                rawMessage = combinedMessages,
                googleApiStatusCode = googleApiStatusCode,
                stage = stage
            )

            is GetCredentialException -> mapGenericCredentialException(
                type = rootThrowable.type,
                rawMessage = combinedMessages,
                googleApiStatusCode = googleApiStatusCode,
                stage = stage
            )

            else -> AuthErrorResolution(
                userMessage = "Sign-in failed during ${stage.label} (${rootThrowable::class.java.simpleName}). Tap Retry to try again.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "UNKNOWN_${rootThrowable::class.java.simpleName}",
                category = AuthErrorCategory.UNKNOWN,
                stage = stage
            )
        }
    }

    private fun mapCancellationException(
        rawMessage: String,
        googleApiStatusCode: Int?,
        stage: AuthStage
    ): AuthErrorResolution {
        // Distinguish non-user Play Services failures that Credential Manager reports as cancellation.
        if (googleApiStatusCode != null &&
            googleApiStatusCode != CommonStatusCodes.CANCELED &&
            googleApiStatusCode != GOOGLE_SIGN_IN_CANCELLED_CODE
        ) {
            return mapGoogleApiException(googleApiStatusCode, stage)
        }

        if (hasPlayServicesFailureHint(rawMessage)) {
            val isReauthFailure = rawMessage.contains("reauth", ignoreCase = true) ||
                googleApiStatusCode == CommonStatusCodes.CANCELED
            val diagCode = if (isReauthFailure) "PLAY_SERVICES_REAUTH_FAILED" else "PLAY_SERVICES_TOKEN_ABORT"
            val msg = if (isReauthFailure) {
                "Google Play Services returned account re-authentication failure (code ${googleApiStatusCode ?: 16}) after account selection. Check OAuth consent screen publishing status, Web Client ID, SHA-1/SHA-256 registration, and Play Services cache."
            } else {
                "Google Play Services aborted the sign-in token exchange after account selection. Verify Play Services, OAuth consent screen, SHA-1/SHA-256 registration, and retry."
            }
            return AuthErrorResolution(
                userMessage = msg,
                isCancellation = false,
                canRetry = true,
                diagnosticCode = diagCode,
                category = AuthErrorCategory.PLAY_SERVICES_ERROR,
                stage = stage
            )
        }

        return AuthErrorResolution(
            userMessage = "Sign-in cancelled. Tap \"Continue with Google\" whenever you're ready.",
            isCancellation = true,
            canRetry = true,
            diagnosticCode = "CREDENTIAL_CANCELLED",
            category = AuthErrorCategory.CANCELLED,
            stage = stage
        )
    }

    /**
     * Returns true when a primary GetSignInWithGoogleOption failure should retry once with an
     * unfiltered single-option GetGoogleIdOption request. Never retries genuine user cancellations
     * or DEVELOPER_ERROR signature mismatches.
     */
    fun shouldRetryWithGoogleIdFallback(throwable: Throwable): Boolean {
        val root = unwrapStageWrapper(throwable)
        val causes = collectCauses(root)
        val combined = causes.mapNotNull { it.message }.joinToString(" | ")
        val statusCode = causes.filterIsInstance<ApiException>().firstOrNull()?.statusCode
            ?: extractGoogleApiStatusCode(causes)
        if (isDeveloperConfigError(statusCode, combined)) return false

        return when (root) {
            is NoCredentialException,
            is GetCredentialUnsupportedException,
            is GetCredentialInterruptedException -> true
            is GetCredentialCancellationException -> hasPlayServicesFailureHint(combined)
            else -> false
        }
    }

    internal fun mapGenericCredentialException(
        type: String?,
        rawMessage: String?,
        googleApiStatusCode: Int? = null,
        stage: AuthStage = AuthStage.CREDENTIAL_REQUEST
    ): AuthErrorResolution {
        val msg = rawMessage.orEmpty()
        if (isDeveloperConfigError(googleApiStatusCode ?: extractCodeFromMessage(msg), msg)) {
            return AuthErrorResolution(
                userMessage = "Google Sign-In verification failed for this app signature. Register this build's SHA-1/SHA-256 fingerprint in Firebase Console and refresh google-services.json.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "OAUTH_SIGNATURE_MISMATCH",
                category = AuthErrorCategory.DEVELOPER_ERROR,
                stage = stage
            )
        }

        val resolvedStatus = googleApiStatusCode ?: extractCodeFromMessage(msg)
        if (resolvedStatus != null) {
            return mapGoogleApiException(resolvedStatus, stage)
        }

        return AuthErrorResolution(
            userMessage = "Google Play Services credential request failed (${type ?: "credential error"}). Update Play Services and retry.",
            isCancellation = false,
            canRetry = true,
            diagnosticCode = "CREDENTIAL_ERROR_${type ?: "GENERIC"}",
            category = AuthErrorCategory.PLAY_SERVICES_ERROR,
            stage = stage
        )
    }

    internal fun mapGoogleApiException(
        statusCode: Int,
        stage: AuthStage = AuthStage.CREDENTIAL_REQUEST
    ): AuthErrorResolution {
        return when (statusCode) {
            CommonStatusCodes.DEVELOPER_ERROR,
            CREDENTIAL_DEVELOPER_ERROR_SUBCODE -> AuthErrorResolution(
                userMessage = "Google API DEVELOPER_ERROR (code $statusCode). Check SHA-1/SHA-256 fingerprints, package name, and default_web_client_id in Firebase Console.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "API_DEVELOPER_ERROR_$statusCode",
                category = AuthErrorCategory.DEVELOPER_ERROR,
                stage = stage
            )

            CommonStatusCodes.NETWORK_ERROR,
            CommonStatusCodes.TIMEOUT -> AuthErrorResolution(
                userMessage = "Google Play Services network timeout (code $statusCode). Check your connection and retry.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "API_NETWORK_ERROR_$statusCode",
                category = AuthErrorCategory.NETWORK_ERROR,
                stage = stage
            )

            CommonStatusCodes.CANCELED,
            GOOGLE_SIGN_IN_CANCELLED_CODE -> AuthErrorResolution(
                userMessage = "Sign-in cancelled. Tap \"Continue with Google\" whenever you're ready.",
                isCancellation = true,
                canRetry = true,
                diagnosticCode = "API_CANCELLED_$statusCode",
                category = AuthErrorCategory.CANCELLED,
                stage = stage
            )

            2, // SERVICE_VERSION_UPDATE_REQUIRED
            3, // SERVICE_DISABLED
            9 -> AuthErrorResolution( // SERVICE_INVALID
                userMessage = "Google Play Services is outdated or disabled on this device (code $statusCode). Update Google Play Services and retry.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "PLAY_SERVICES_UNAVAILABLE_$statusCode",
                category = AuthErrorCategory.PLAY_SERVICES_ERROR,
                stage = stage
            )

            GOOGLE_SIGN_IN_FAILED_CODE,
            GOOGLE_SIGN_IN_CURRENTLY_IN_PROGRESS_CODE,
            CommonStatusCodes.API_NOT_CONNECTED,
            CommonStatusCodes.INTERNAL_ERROR,
            CommonStatusCodes.ERROR,
            18, // DEAD_CLIENT
            20 -> AuthErrorResolution( // CONNECTION_SUSPENDED_DURING_CALL
                userMessage = "Google Play Services sign-in failed (code $statusCode: ${CommonStatusCodes.getStatusCodeString(statusCode)}). Verify Play Services and retry.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "PLAY_SERVICES_$statusCode",
                category = AuthErrorCategory.PLAY_SERVICES_ERROR,
                stage = stage
            )

            else -> AuthErrorResolution(
                userMessage = "Google Play Services returned status $statusCode (${CommonStatusCodes.getStatusCodeString(statusCode)}). Tap Retry to try again.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "PLAY_SERVICES_$statusCode",
                category = AuthErrorCategory.PLAY_SERVICES_ERROR,
                stage = stage
            )
        }
    }

    internal fun mapFirebaseAuthCode(errorCode: String): AuthErrorResolution {
        return when (errorCode) {
            "ERROR_OPERATION_NOT_ALLOWED" -> AuthErrorResolution(
                userMessage = "Google Sign-In provider is disabled in Firebase Authentication Console.",
                isCancellation = false,
                canRetry = false,
                diagnosticCode = errorCode,
                category = AuthErrorCategory.FIREBASE_AUTH_ERROR
            )
            "ERROR_USER_DISABLED" -> AuthErrorResolution(
                userMessage = "This account has been disabled. Contact support for assistance.",
                isCancellation = false,
                canRetry = false,
                diagnosticCode = errorCode,
                category = AuthErrorCategory.FIREBASE_AUTH_ERROR
            )
            "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_USER_TOKEN" -> AuthErrorResolution(
                userMessage = "Firebase rejected the Google credential ($errorCode). Ensure Google Sign-In and SHA fingerprints match this build.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = errorCode,
                category = AuthErrorCategory.FIREBASE_AUTH_ERROR
            )
            "ERROR_NETWORK_REQUEST_FAILED" -> AuthErrorResolution(
                userMessage = "Network error while authenticating with Firebase. Please retry.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = errorCode,
                category = AuthErrorCategory.NETWORK_ERROR
            )
            else -> AuthErrorResolution(
                userMessage = "Firebase authentication error ($errorCode). Please try again.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = errorCode,
                category = AuthErrorCategory.FIREBASE_AUTH_ERROR
            )
        }
    }

    private fun mapFirestoreError(
        firestoreException: FirebaseFirestoreException?,
        stage: AuthStage
    ): AuthErrorResolution {
        val codeName = firestoreException?.code?.name ?: run {
            val msg = firestoreException?.message.orEmpty()
            when {
                msg.contains("PERMISSION_DENIED", ignoreCase = true) -> "PERMISSION_DENIED"
                msg.contains("UNAVAILABLE", ignoreCase = true) -> "UNAVAILABLE"
                msg.contains("DEADLINE_EXCEEDED", ignoreCase = true) -> "DEADLINE_EXCEEDED"
                msg.contains("NOT_FOUND", ignoreCase = true) -> "NOT_FOUND"
                msg.contains("FAILED_PRECONDITION", ignoreCase = true) -> "FAILED_PRECONDITION"
                else -> null
            }
        }
        return mapFirestoreErrorCode(codeName, stage)
    }

    internal fun mapFirestoreErrorCode(
        codeName: String?,
        stage: AuthStage = AuthStage.FIRESTORE_PROFILE_INIT
    ): AuthErrorResolution {
        return when (codeName) {
            "PERMISSION_DENIED" -> AuthErrorResolution(
                userMessage = "Signed in with Google, but Firestore denied profile setup (PERMISSION_DENIED). Verify deployed Firestore rules and database ID.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "FIRESTORE_PERMISSION_DENIED",
                category = AuthErrorCategory.FIRESTORE_INIT_ERROR,
                stage = stage
            )
            "UNAVAILABLE", "DEADLINE_EXCEEDED" -> AuthErrorResolution(
                userMessage = "Signed in with Google, but Cloud Firestore is unreachable right now ($codeName). Check connection and tap Retry.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "FIRESTORE_$codeName",
                category = AuthErrorCategory.FIRESTORE_INIT_ERROR,
                stage = stage
            )
            "NOT_FOUND", "FAILED_PRECONDITION" -> AuthErrorResolution(
                userMessage = "Firestore database initialization failed ($codeName). Verify firestore_database_id configuration.",
                isCancellation = false,
                canRetry = false,
                diagnosticCode = "FIRESTORE_$codeName",
                category = AuthErrorCategory.FIRESTORE_INIT_ERROR,
                stage = stage
            )
            else -> AuthErrorResolution(
                userMessage = "Could not initialize your user profile in Firestore (${codeName ?: "INIT_FAILED"}). Tap Retry.",
                isCancellation = false,
                canRetry = true,
                diagnosticCode = "FIRESTORE_${codeName ?: "INIT_FAILED"}",
                category = AuthErrorCategory.FIRESTORE_INIT_ERROR,
                stage = stage
            )
        }
    }

    internal fun sanitizeMessage(raw: String?): String {
        if (raw.isNullOrBlank()) return "<none>"
        return raw
            .replace(jwtRegex, "[REDACTED_JWT]")
            .replace(oauthAccessTokenRegex, "[REDACTED_OAUTH_TOKEN]")
            .replace(bearerRegex, "Bearer [REDACTED_TOKEN]")
            .replace(secretKeyValueRegex) { match -> "${match.groupValues[1]}=[REDACTED]" }
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(400)
    }

    private fun extractStage(throwable: Throwable): AuthStage {
        val stageWrapper = collectCauses(throwable)
            .filterIsInstance<AuthStageException>()
            .firstOrNull()
        return stageWrapper?.stage ?: AuthStage.UNKNOWN
    }

    private fun unwrapStageWrapper(throwable: Throwable): Throwable {
        var current: Throwable = throwable
        var guard = 0
        while (current is AuthStageException && current.cause != null && guard < 8) {
            current = current.cause!!
            guard++
        }
        return current
    }

    private fun collectCauses(throwable: Throwable): List<Throwable> {
        val result = ArrayList<Throwable>(6)
        val seen = HashSet<Throwable>()
        var current: Throwable? = throwable
        while (current != null && seen.add(current) && result.size < 16) {
            result.add(current)
            current = current.cause
        }
        return result
    }

    private fun extractGoogleApiStatusCode(causes: List<Throwable>): Int? {
        for (cause in causes) {
            val extracted = extractCodeFromMessage(cause.message)
            if (extracted != null) return extracted
        }
        return null
    }

    private fun extractCodeFromMessage(message: String?): Int? {
        if (message.isNullOrBlank()) return null
        statusCodeInBracketsRegex.find(message)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        statusCodePrefixRegex.find(message)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        return null
    }

    private fun isDeveloperConfigError(statusCode: Int?, combinedMessages: String): Boolean {
        if (statusCode == CommonStatusCodes.DEVELOPER_ERROR ||
            statusCode == CREDENTIAL_DEVELOPER_ERROR_SUBCODE
        ) {
            return true
        }
        return combinedMessages.contains("DEVELOPER_ERROR", ignoreCase = true) ||
            combinedMessages.contains("28444", ignoreCase = true) ||
            combinedMessages.contains("Caller not whitelisted", ignoreCase = true) ||
            combinedMessages.contains("Developer console is not set up correctly", ignoreCase = true) ||
            developerErrorTenRegex.containsMatchIn(combinedMessages)
    }

    private fun hasNetworkErrorKeyword(combinedMessages: String): Boolean {
        return combinedMessages.contains("NETWORK_ERROR", ignoreCase = true) ||
            combinedMessages.contains("Unable to resolve host", ignoreCase = true) ||
            combinedMessages.contains("Failed to connect to", ignoreCase = true) ||
            combinedMessages.contains("No address associated with hostname", ignoreCase = true)
    }

    private fun hasPlayServicesFailureHint(combinedMessages: String): Boolean {
        return combinedMessages.contains("play services", ignoreCase = true) ||
            combinedMessages.contains("provider", ignoreCase = true) ||
            combinedMessages.contains("token", ignoreCase = true) ||
            combinedMessages.contains("reauth", ignoreCase = true) ||
            combinedMessages.contains("12500", ignoreCase = true) ||
            combinedMessages.contains("17:", ignoreCase = true) ||
            combinedMessages.contains("API_NOT_CONNECTED", ignoreCase = true) ||
            combinedMessages.contains("INTERNAL_ERROR", ignoreCase = true) ||
            combinedMessages.contains("Calling package", ignoreCase = true) ||
            combinedMessages.contains("signature", ignoreCase = true)
    }
}
