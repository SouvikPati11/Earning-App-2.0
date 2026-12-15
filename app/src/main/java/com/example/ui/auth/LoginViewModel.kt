package com.example.ui.auth

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.PreferencesManager
import com.example.data.repository.AuthRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AuthUiState {
    data object Idle : AuthUiState
    data object CheckingSession : AuthUiState
    data object SigningIn : AuthUiState
    data class Error(
        val message: String,
        val category: AuthErrorCategory = AuthErrorCategory.UNKNOWN,
        val diagnosticCode: String = "",
        val stage: AuthStage = AuthStage.UNKNOWN,
        val diagnosticDetails: String = "",
        val isCancellation: Boolean = false,
        val canRetry: Boolean = true
    ) : AuthUiState

    data class Authenticated(val isNewUser: Boolean) : AuthUiState
}

class LoginViewModel(
    private val authRepository: AuthRepository,
    private val preferencesManager: PreferencesManager
) : ViewModel() {

    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.Idle)
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private var silentCheckJob: Job? = null
    private var signInJob: Job? = null
    private var hasTriggeredSilentCheck = false

    fun checkExistingOrSilentSession(context: Context) {
        if (hasTriggeredSilentCheck || signInJob?.isActive == true) return
        hasTriggeredSilentCheck = true

        silentCheckJob = viewModelScope.launch {
            _uiState.value = AuthUiState.CheckingSession
            try {
                val signedIn = CredentialManagerHelper.attemptSilentSignIn(context)
                if (signedIn) {
                    completeFirebaseUserSync(forceReturningIfExisting = true)
                } else {
                    if (_uiState.value is AuthUiState.CheckingSession) {
                        _uiState.value = AuthUiState.Idle
                    }
                }
            } catch (_: CancellationException) {
                if (_uiState.value is AuthUiState.CheckingSession) {
                    _uiState.value = AuthUiState.Idle
                }
            } catch (e: Exception) {
                val resolution = AuthErrorMapper.map(e)
                AuthDiagnosticLogger.logFailure(e, resolution)
                if (_uiState.value is AuthUiState.CheckingSession) {
                    _uiState.value = AuthUiState.Idle
                }
            }
        }
    }

    fun signInWithGoogle(context: Context) {
        if (signInJob?.isActive == true) {
            AuthDiagnosticLogger.logWarning(
                AuthStage.CREDENTIAL_REQUEST,
                "Ignoring duplicate Google Sign-In tap while request is in flight"
            )
            return
        }

        // Cancel any lingering silent CredentialManager lookup so interactive sheet never collides
        silentCheckJob?.cancel()
        silentCheckJob = null

        val envSummary = CredentialManagerHelper.collectSafeAuthEnvironment(context)
        signInJob = viewModelScope.launch {
            _uiState.value = AuthUiState.SigningIn
            try {
                CredentialManagerHelper.signInInteractive(context)
                completeFirebaseUserSync(forceReturningIfExisting = false)
            } catch (e: CancellationException) {
                val nonCancelCause = generateSequence(e.cause) { it.cause }
                    .firstOrNull { it !is CancellationException }
                if (nonCancelCause == null) {
                    throw e
                }
                reportAuthFailure(nonCancelCause, envSummary)
            } catch (e: Exception) {
                reportAuthFailure(e, envSummary)
            }
        }
    }

    fun clearError() {
        if (_uiState.value is AuthUiState.Error) {
            _uiState.value = AuthUiState.Idle
        }
    }

    private fun reportAuthFailure(throwable: Throwable, envSummary: String? = null) {
        val resolution = AuthErrorMapper.map(throwable, envSummary)
        AuthDiagnosticLogger.logFailure(throwable, resolution)
        val snap = resolution.diagnosticSnapshot
        val safeDetails = if (!resolution.isCancellation && snap != null) {
            buildString {
                append("Stage: ").append(resolution.stage.label)
                snap.googleApiStatusCode?.let { append(" | Status: ").append(it) }
                snap.firebaseErrorCode?.let { append(" | Firebase: ").append(it) }
                if (snap.sanitizedMessage.isNotBlank() && snap.sanitizedMessage != "<none>") {
                    append("\nDetail: ").append(snap.sanitizedMessage)
                }
                if (!snap.contextDetails.isNullOrBlank()) {
                    append("\nEnv: ").append(snap.contextDetails)
                }
            }
        } else ""
        _uiState.value = AuthUiState.Error(
            message = resolution.userMessage,
            category = resolution.category,
            diagnosticCode = resolution.diagnosticCode,
            stage = resolution.stage,
            diagnosticDetails = safeDetails,
            isCancellation = resolution.isCancellation,
            canRetry = resolution.canRetry
        )
    }

    private suspend fun completeFirebaseUserSync(forceReturningIfExisting: Boolean) {
        AuthDiagnosticLogger.logStageStart(AuthStage.FIRESTORE_PROFILE_INIT)
        val outcome = authRepository.ensureUserInitialized().getOrElse { err ->
            // Prevent leaving a partially initialized Firebase session stuck without a Firestore profile/wallet
            if (!forceReturningIfExisting) {
                runCatching { Firebase.auth.signOut() }
            }
            throw AuthStageException(stage = AuthStage.FIRESTORE_PROFILE_INIT, cause = err)
        }
        AuthDiagnosticLogger.logStageSuccess(
            AuthStage.FIRESTORE_PROFILE_INIT,
            "isNewUser=${outcome.isNewUser}"
        )
        val isNewUser = outcome.isNewUser
        val uid = outcome.profile.userId
        if (isNewUser && uid.isNotBlank()) {
            preferencesManager.markNewUserForPendingReferral(uid)
        } else if (!isNewUser) {
            if (!forceReturningIfExisting) {
                preferencesManager.setOnboardingCompleted(true)
            }
            // Existing users reinstalling through a referral link must never auto-claim new-user referral bonuses.
            preferencesManager.markPendingReferralProcessed()
        }
        _uiState.value = AuthUiState.Authenticated(isNewUser = isNewUser)
    }
}
