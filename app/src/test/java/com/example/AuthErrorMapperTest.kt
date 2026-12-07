package com.example

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.ui.auth.AuthErrorMapper
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthErrorMapperTest {

    @Test
    fun `cancellation maps to retryable non-fatal message`() {
        val res = AuthErrorMapper.map(GetCredentialCancellationException("User cancelled"))
        assertTrue(res.isCancellation)
        assertTrue(res.canRetry)
        assertEquals("CREDENTIAL_CANCELLED", res.diagnosticCode)
    }

    @Test
    fun `no credential maps to actionable device Google account guidance`() {
        val res = AuthErrorMapper.map(NoCredentialException("No credentials available"))
        assertFalse(res.isCancellation)
        assertTrue(res.canRetry)
        assertEquals("NO_CREDENTIAL", res.diagnosticCode)
        assertTrue(res.userMessage.contains("Google account", ignoreCase = true))
    }

    @Test
    fun `provider configuration and interrupted exceptions map cleanly`() {
        val providerErr = AuthErrorMapper.map(GetCredentialProviderConfigurationException("Provider missing"))
        assertEquals("PROVIDER_CONFIG_ERROR", providerErr.diagnosticCode)
        assertTrue(providerErr.userMessage.contains("Play Services", ignoreCase = true))

        val interrupted = AuthErrorMapper.map(GetCredentialInterruptedException("Interrupted"))
        assertEquals("CREDENTIAL_INTERRUPTED", interrupted.diagnosticCode)
        assertTrue(interrupted.canRetry)

        val unsupported = AuthErrorMapper.map(GetCredentialUnsupportedException("Unsupported"))
        assertEquals("UNSUPPORTED_CREDENTIAL", unsupported.diagnosticCode)
    }

    @Test
    fun `invalid token parsing maps safely without leaking payload`() {
        val res = AuthErrorMapper.map(GoogleIdTokenParsingException(IllegalArgumentException("bad jwt")))
        assertEquals("INVALID_GOOGLE_ID_TOKEN", res.diagnosticCode)
        assertFalse(res.userMessage.contains("bad jwt"))
    }

    @Test
    fun `developer error code 10 surfaces SHA fingerprint mismatch guidance`() {
        val res = AuthErrorMapper.mapGenericCredentialException(
            type = "android.credentials.GetCredentialException.TYPE_UNKNOWN",
            rawMessage = "[28444] Developer console is not set up correctly. 10: Caller not whitelisted"
        )
        assertEquals("OAUTH_SIGNATURE_MISMATCH", res.diagnosticCode)
        assertTrue(res.userMessage.contains("SHA-1", ignoreCase = true))
    }

    @Test
    fun `firebase auth provider disabled prevents futile retry`() {
        val disabledProvider = AuthErrorMapper.mapFirebaseAuthCode("ERROR_OPERATION_NOT_ALLOWED")
        assertFalse(disabledProvider.canRetry)
        assertEquals("ERROR_OPERATION_NOT_ALLOWED", disabledProvider.diagnosticCode)

        val invalidCred = AuthErrorMapper.mapFirebaseAuthCode("ERROR_INVALID_CREDENTIAL")
        assertTrue(invalidCred.canRetry)
        assertEquals("ERROR_INVALID_CREDENTIAL", invalidCred.diagnosticCode)
    }
}
