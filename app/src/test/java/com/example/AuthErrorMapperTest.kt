package com.example

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.ui.auth.AuthDiagnosticLogger
import com.example.ui.auth.AuthErrorCategory
import com.example.ui.auth.AuthErrorMapper
import com.example.ui.auth.AuthStage
import com.example.ui.auth.AuthStageException
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class AuthErrorMapperTest {

    @Test
    fun `genuine cancellation maps to CANCELLED with retry enabled`() {
        val wrapped = AuthStageException(
            stage = AuthStage.CREDENTIAL_REQUEST,
            cause = GetCredentialCancellationException("User cancelled")
        )
        val res = AuthErrorMapper.map(wrapped)
        assertTrue(res.isCancellation)
        assertTrue(res.canRetry)
        assertEquals(AuthErrorCategory.CANCELLED, res.category)
        assertEquals(AuthStage.CREDENTIAL_REQUEST, res.stage)
        assertEquals("CREDENTIAL_CANCELLED", res.diagnosticCode)
    }

    @Test
    fun `GetCredentialCancellationException wrapping ApiException 10 maps to DEVELOPER_ERROR not cancellation`() {
        val apiError = ApiException(Status(CommonStatusCodes.DEVELOPER_ERROR, "10: Developer console is not set up correctly."))
        val fakeCancel = GetCredentialCancellationException("activity is cancelled by the user").apply {
            initCause(apiError)
        }
        val wrapped = AuthStageException(stage = AuthStage.CREDENTIAL_REQUEST, cause = fakeCancel)

        val res = AuthErrorMapper.map(wrapped)
        assertFalse(res.isCancellation)
        assertEquals(AuthErrorCategory.DEVELOPER_ERROR, res.category)
        assertEquals("OAUTH_SIGNATURE_MISMATCH", res.diagnosticCode)
        assertEquals(10, res.diagnosticSnapshot?.googleApiStatusCode)
        assertFalse(res.userMessage.contains("Sign-in cancelled", ignoreCase = true))
    }

    @Test
    fun `GetCredentialCancellationException with Play Services hint maps to PLAY_SERVICES_ERROR not cancellation`() {
        val playServicesAbort = GetCredentialCancellationException(
            "Google Play Services reauth failed with status [12500] during token exchange"
        )
        val res = AuthErrorMapper.map(AuthStageException(AuthStage.CREDENTIAL_REQUEST, cause = playServicesAbort))

        assertFalse(res.isCancellation)
        assertEquals(AuthErrorCategory.PLAY_SERVICES_ERROR, res.category)
        assertEquals(12500, res.diagnosticSnapshot?.googleApiStatusCode)
    }

    @Test
    fun `developer error code 10 and 28444 map to DEVELOPER_ERROR with SHA guidance`() {
        val res = AuthErrorMapper.mapGenericCredentialException(
            type = "android.credentials.GetCredentialException.TYPE_UNKNOWN",
            rawMessage = "[28444] Developer console is not set up correctly. 10: Caller not whitelisted"
        )
        assertFalse(res.isCancellation)
        assertEquals(AuthErrorCategory.DEVELOPER_ERROR, res.category)
        assertEquals("OAUTH_SIGNATURE_MISMATCH", res.diagnosticCode)
        assertTrue(res.userMessage.contains("SHA-1", ignoreCase = true))

        val api28444 = AuthErrorMapper.map(ApiException(Status(28444, "Developer error")))
        assertEquals(AuthErrorCategory.DEVELOPER_ERROR, api28444.category)
        assertEquals(28444, api28444.diagnosticSnapshot?.googleApiStatusCode)
    }

    @Test
    fun `Play Services ApiException codes map accurately`() {
        val signInFailed = AuthErrorMapper.map(ApiException(Status(12500, "SIGN_IN_FAILED")))
        assertEquals(AuthErrorCategory.PLAY_SERVICES_ERROR, signInFailed.category)
        assertEquals("PLAY_SERVICES_12500", signInFailed.diagnosticCode)

        val updateRequired = AuthErrorMapper.map(ApiException(Status(2, "Update Play Services")))
        assertEquals(AuthErrorCategory.PLAY_SERVICES_ERROR, updateRequired.category)
        assertTrue(updateRequired.userMessage.contains("Play Services", ignoreCase = true))

        val apiNetwork = AuthErrorMapper.map(
            ApiException(Status(CommonStatusCodes.NETWORK_ERROR, "Network error"))
        )
        assertEquals(AuthErrorCategory.NETWORK_ERROR, apiNetwork.category)
        assertFalse(apiNetwork.isCancellation)
    }

    @Test
    fun `no credential and provider errors map cleanly`() {
        val noCred = AuthErrorMapper.map(NoCredentialException("No credentials available"))
        assertFalse(noCred.isCancellation)
        assertEquals(AuthErrorCategory.NO_CREDENTIAL, noCred.category)
        assertEquals("NO_CREDENTIAL", noCred.diagnosticCode)

        val providerErr = AuthErrorMapper.map(GetCredentialProviderConfigurationException("Provider missing"))
        assertEquals(AuthErrorCategory.PLAY_SERVICES_ERROR, providerErr.category)
        assertEquals("PROVIDER_CONFIG_ERROR", providerErr.diagnosticCode)

        val interrupted = AuthErrorMapper.map(GetCredentialInterruptedException("Interrupted"))
        assertEquals(AuthErrorCategory.PLAY_SERVICES_ERROR, interrupted.category)
        assertEquals("CREDENTIAL_INTERRUPTED", interrupted.diagnosticCode)

        val unsupported = AuthErrorMapper.map(GetCredentialUnsupportedException("Unsupported"))
        assertEquals(AuthErrorCategory.PLAY_SERVICES_ERROR, unsupported.category)
        assertEquals("UNSUPPORTED_CREDENTIAL", unsupported.diagnosticCode)
    }

    @Test
    fun `invalid google ID token maps to INVALID_ID_TOKEN without leaking payload`() {
        val parsingErr = AuthStageException(
            stage = AuthStage.GOOGLE_ID_TOKEN_RETRIEVAL,
            cause = GoogleIdTokenParsingException(
                IllegalArgumentException("bad jwt eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxMjM0NSJ9.signature")
            )
        )
        val res = AuthErrorMapper.map(parsingErr)
        assertEquals(AuthErrorCategory.INVALID_ID_TOKEN, res.category)
        assertEquals(AuthStage.GOOGLE_ID_TOKEN_RETRIEVAL, res.stage)
        assertEquals("INVALID_GOOGLE_ID_TOKEN", res.diagnosticCode)
        assertFalse(res.userMessage.contains("eyJ"))
        assertFalse(res.diagnosticSnapshot?.sanitizedMessage.orEmpty().contains("eyJhbGci"))
    }

    @Test
    fun `firebase auth error codes map to FIREBASE_AUTH_ERROR or NETWORK_ERROR`() {
        val disabledProvider = AuthErrorMapper.mapFirebaseAuthCode("ERROR_OPERATION_NOT_ALLOWED")
        assertFalse(disabledProvider.canRetry)
        assertEquals(AuthErrorCategory.FIREBASE_AUTH_ERROR, disabledProvider.category)
        assertEquals("ERROR_OPERATION_NOT_ALLOWED", disabledProvider.diagnosticCode)

        val invalidCred = AuthErrorMapper.mapFirebaseAuthCode("ERROR_INVALID_CREDENTIAL")
        assertTrue(invalidCred.canRetry)
        assertEquals(AuthErrorCategory.FIREBASE_AUTH_ERROR, invalidCred.category)
        assertEquals("ERROR_INVALID_CREDENTIAL", invalidCred.diagnosticCode)

        val firebaseNet = AuthErrorMapper.mapFirebaseAuthCode("ERROR_NETWORK_REQUEST_FAILED")
        assertEquals(AuthErrorCategory.NETWORK_ERROR, firebaseNet.category)
        assertEquals("ERROR_NETWORK_REQUEST_FAILED", firebaseNet.diagnosticCode)
    }

    @Test
    fun `network and IO exceptions map to NETWORK_ERROR with stage preserved`() {
        val timeout = AuthErrorMapper.map(
            AuthStageException(AuthStage.FIREBASE_SIGN_IN, cause = SocketTimeoutException("Timed out"))
        )
        assertEquals(AuthErrorCategory.NETWORK_ERROR, timeout.category)
        assertEquals(AuthStage.FIREBASE_SIGN_IN, timeout.stage)
        assertEquals("NETWORK_TIMEOUT", timeout.diagnosticCode)

        val ioErr = AuthErrorMapper.map(
            AuthStageException(AuthStage.FIRESTORE_PROFILE_INIT, cause = UnknownHostException("firestore.googleapis.com"))
        )
        assertEquals(AuthErrorCategory.NETWORK_ERROR, ioErr.category)
        assertEquals(AuthStage.FIRESTORE_PROFILE_INIT, ioErr.stage)

        val genericIo = AuthErrorMapper.map(IOException("Socket reset"))
        assertEquals(AuthErrorCategory.NETWORK_ERROR, genericIo.category)
    }

    @Test
    fun `firestore profile initialization failures map to FIRESTORE_INIT_ERROR`() {
        val denied = AuthErrorMapper.mapFirestoreErrorCode("PERMISSION_DENIED", AuthStage.FIRESTORE_PROFILE_INIT)
        assertFalse(denied.isCancellation)
        assertEquals(AuthErrorCategory.FIRESTORE_INIT_ERROR, denied.category)
        assertEquals(AuthStage.FIRESTORE_PROFILE_INIT, denied.stage)
        assertEquals("FIRESTORE_PERMISSION_DENIED", denied.diagnosticCode)

        val notFound = AuthErrorMapper.mapFirestoreErrorCode("NOT_FOUND", AuthStage.FIRESTORE_PROFILE_INIT)
        assertFalse(notFound.canRetry)
        assertEquals(AuthErrorCategory.FIRESTORE_INIT_ERROR, notFound.category)
        assertEquals("FIRESTORE_NOT_FOUND", notFound.diagnosticCode)

        val stageWrapped = AuthErrorMapper.map(
            AuthStageException(
                stage = AuthStage.FIRESTORE_PROFILE_INIT,
                cause = IllegalStateException("Firestore rules check failed")
            )
        )
        assertEquals(AuthErrorCategory.FIRESTORE_INIT_ERROR, stageWrapped.category)
        assertEquals(AuthStage.FIRESTORE_PROFILE_INIT, stageWrapped.stage)
        assertEquals("FIRESTORE_INIT_FAILED", stageWrapped.diagnosticCode)
    }

    @Test
    fun `diagnostic formatting and sanitization redact tokens and secrets`() {
        val dirtyMsg = "Failed idToken=abc123secret access_token=xyz999 Bearer supersecrettoken ya29.a0AfH6SM_secret eyJhbGciOiJIUzI1NiJ9.eyJ1aWQiOiIxIn0.sig password=myPass"
        val sanitized = AuthErrorMapper.sanitizeMessage(dirtyMsg)

        assertFalse(sanitized.contains("abc123secret"))
        assertFalse(sanitized.contains("xyz999"))
        assertFalse(sanitized.contains("supersecrettoken"))
        assertFalse(sanitized.contains("ya29.a0AfH6SM_secret"))
        assertFalse(sanitized.contains("eyJhbGciOiJIUzI1NiJ9"))
        assertFalse(sanitized.contains("myPass"))

        val err = AuthStageException(
            stage = AuthStage.GOOGLE_ID_TOKEN_RETRIEVAL,
            cause = GoogleIdTokenParsingException(IllegalArgumentException(dirtyMsg))
        )
        val res = AuthErrorMapper.map(err)
        val formatted = AuthDiagnosticLogger.formatFailureRecord(res)

        assertTrue(formatted.contains("stage=GOOGLE_ID_TOKEN_RETRIEVAL"))
        assertTrue(formatted.contains("category=INVALID_ID_TOKEN"))
        assertTrue(formatted.contains("diagnosticCode=INVALID_GOOGLE_ID_TOKEN"))
        assertFalse(formatted.contains("abc123secret"))
        assertFalse(formatted.contains("eyJhbGciOiJIUzI1NiJ9"))
    }

    @Test
    fun `GetCredentialCancellationException with reauth 16 maps to PLAY_SERVICES_REAUTH_FAILED and enables fallback`() {
        val reauthError = AuthStageException(
            stage = AuthStage.CREDENTIAL_REQUEST,
            cause = GetCredentialCancellationException("[16] Account reauth failed.")
        )
        val res = AuthErrorMapper.map(reauthError)

        assertFalse(res.isCancellation)
        assertTrue(res.canRetry)
        assertEquals(AuthErrorCategory.PLAY_SERVICES_ERROR, res.category)
        assertEquals("PLAY_SERVICES_REAUTH_FAILED", res.diagnosticCode)
        assertEquals(16, res.diagnosticSnapshot?.googleApiStatusCode)
        assertTrue(AuthErrorMapper.shouldRetryWithGoogleIdFallback(reauthError))
    }

    @Test
    fun `shouldRetryWithGoogleIdFallback allows interrupted and no credential but blocks user cancel and developer error`() {
        val genuineCancel = AuthStageException(
            stage = AuthStage.CREDENTIAL_REQUEST,
            cause = GetCredentialCancellationException("User cancelled")
        )
        assertFalse(AuthErrorMapper.shouldRetryWithGoogleIdFallback(genuineCancel))

        val devError10 = AuthStageException(
            stage = AuthStage.CREDENTIAL_REQUEST,
            cause = ApiException(Status(CommonStatusCodes.DEVELOPER_ERROR, "10: Developer console is not set up correctly."))
        )
        assertFalse(AuthErrorMapper.shouldRetryWithGoogleIdFallback(devError10))

        val devError28444 = AuthStageException(
            stage = AuthStage.CREDENTIAL_REQUEST,
            cause = ApiException(Status(28444, "Developer error"))
        )
        assertFalse(AuthErrorMapper.shouldRetryWithGoogleIdFallback(devError28444))

        val interrupted = AuthStageException(
            stage = AuthStage.CREDENTIAL_REQUEST,
            cause = GetCredentialInterruptedException("Interrupted")
        )
        assertTrue(AuthErrorMapper.shouldRetryWithGoogleIdFallback(interrupted))

        val noCred = AuthStageException(
            stage = AuthStage.CREDENTIAL_REQUEST,
            cause = NoCredentialException("No credentials available")
        )
        assertTrue(AuthErrorMapper.shouldRetryWithGoogleIdFallback(noCred))

        val unsupported = AuthStageException(
            stage = AuthStage.CREDENTIAL_REQUEST,
            cause = GetCredentialUnsupportedException("Unsupported")
        )
        assertTrue(AuthErrorMapper.shouldRetryWithGoogleIdFallback(unsupported))
    }

    @Test
    fun `non-error strings containing 10 colon do not falsely trigger DEVELOPER_ERROR`() {
        val timeStringErr = AuthErrorMapper.map(
            AuthStageException(
                stage = AuthStage.CREDENTIAL_REQUEST,
                cause = IllegalStateException("Session expired at 10:30 UTC")
            )
        )
        assertEquals(AuthErrorCategory.UNKNOWN, timeStringErr.category)

        val numberSuffixErr = AuthErrorMapper.map(
            AuthStageException(
                stage = AuthStage.CREDENTIAL_REQUEST,
                cause = IllegalStateException("Code 110: ok")
            )
        )
        assertEquals(AuthErrorCategory.UNKNOWN, numberSuffixErr.category)
    }

    @Test
    fun `contextDetails are sanitized and included in formatFailureRecord`() {
        val rawEnv = "pkg=com.aistudio.bcparena.qzkmvx buildType=debug sha1=4F0393C38A1930BA396E8047521F542F510EA6FB idToken=secretValue123"
        val res = AuthErrorMapper.map(
            throwable = AuthStageException(
                stage = AuthStage.CREDENTIAL_REQUEST,
                cause = GetCredentialCancellationException("[16] Account reauth failed.")
            ),
            contextDetails = rawEnv
        )
        val formatted = AuthDiagnosticLogger.formatFailureRecord(res)

        assertTrue(formatted.contains("env=\""))
        assertTrue(formatted.contains("pkg=com.aistudio.bcparena.qzkmvx"))
        assertTrue(formatted.contains("sha1=4F0393C38A1930BA396E8047521F542F510EA6FB"))
        assertFalse(formatted.contains("secretValue123"))
        assertTrue(formatted.contains("idToken=[REDACTED]"))
    }

    @Test
    fun `primary and fallback summary is preserved for wrapped NoCredentialException`() {
        val wrapped = AuthStageException(
            stage = AuthStage.CREDENTIAL_REQUEST,
            message = "primary=NO_CREDENTIAL | fallback=NoCredentialException: No credentials available",
            cause = NoCredentialException("No credentials available")
        )
        val res = AuthErrorMapper.map(wrapped)

        assertFalse(res.isCancellation)
        assertEquals(AuthErrorCategory.NO_CREDENTIAL, res.category)
        assertEquals("NO_CREDENTIAL", res.diagnosticCode)
        assertTrue(res.userMessage.contains("SHA-1", ignoreCase = true))
        assertEquals(
            "primary=NO_CREDENTIAL | fallback=NoCredentialException: No credentials available",
            res.diagnosticSnapshot?.sanitizedMessage
        )
    }
}
