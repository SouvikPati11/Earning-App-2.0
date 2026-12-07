package com.example.ui.auth

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.PreferencesManager
import com.example.data.repository.AuthRepository
import com.example.data.repository.EnsureUserOutcome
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
                Log.d(TAG, "Silent check finished without session (${e::class.java.simpleName})")
                if (_uiState.value is AuthUiState.CheckingSession) {
                    _uiState.value = AuthUiState.Idle
                }
            }
        }
    }

    fun signInWithGoogle(context: Context) {
        if (signInJob?.isActive == true) {
            Log.d(TAG, "Ignoring duplicate Google Sign-In tap while request is in flight.")
            return
        }

        // Cancel any lingering silent CredentialManager lookup so interactive sheet never collides
        silentCheckJob?.cancel()
        silentCheckJob = null

        signInJob = viewModelScope.launch {
            _uiState.value = AuthUiState.SigningIn
            try {
                CredentialManagerHelper.signInInteractive(context)
                completeFirebaseUserSync(forceReturningIfExisting = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val resolution = AuthErrorMapper.map(e)
                Log.w(TAG, "Google Sign-In stopped [${resolution.diagnosticCode}]", e)
                _uiState.value = AuthUiState.Error(
                    message = resolution.userMessage,
                    isCancellation = resolution.isCancellation,
                    canRetry = resolution.canRetry
                )
            }
        }
    }

    fun clearError() {
        if (_uiState.value is AuthUiState.Error) {
            _uiState.value = AuthUiState.Idle
        }
    }

    private suspend fun completeFirebaseUserSync(forceReturningIfExisting: Boolean) {
        val outcome: EnsureUserOutcome? = authRepository.ensureUserInitialized().getOrElse { err ->
            Log.e(TAG, "Firestore user initialization warning: ${err.message}", err)
            null
        }
        val isNewUser = outcome?.isNewUser ?: false
        if (!isNewUser && !forceReturningIfExisting) {
            preferencesManager.setOnboardingCompleted(true)
        }
        Log.d(TAG, "Auth sync complete (isNewUser=$isNewUser).")
        _uiState.value = AuthUiState.Authenticated(isNewUser = isNewUser)
    }

    private companion object {
        const val TAG = "BcpAuth"
    }
}
