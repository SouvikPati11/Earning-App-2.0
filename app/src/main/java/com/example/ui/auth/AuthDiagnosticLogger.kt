package com.example.ui.auth

import android.util.Log
import com.example.BuildConfig

/**
 * Structured authentication diagnostic logger under tag [TAG].
 * Never logs Google ID tokens, access tokens, passwords, or secrets.
 * Emits full stack traces in debug builds only.
 */
object AuthDiagnosticLogger {
    const val TAG = "BCP_AUTH_DIAGNOSTIC"

    fun logStageStart(stage: AuthStage, details: String? = null) {
        val safeDetails = details?.let { AuthErrorMapper.sanitizeMessage(it) }
        val suffix = if (safeDetails != null) " details=$safeDetails" else ""
        Log.d(TAG, "event=STAGE_START stage=${stage.name}$suffix")
    }

    fun logStageSuccess(stage: AuthStage, details: String? = null) {
        val safeDetails = details?.let { AuthErrorMapper.sanitizeMessage(it) }
        val suffix = if (safeDetails != null) " details=$safeDetails" else ""
        Log.d(TAG, "event=STAGE_SUCCESS stage=${stage.name}$suffix")
    }

    fun logWarning(stage: AuthStage, message: String) {
        Log.w(TAG, "event=STAGE_WARNING stage=${stage.name} message=${AuthErrorMapper.sanitizeMessage(message)}")
    }

    fun formatFailureRecord(resolution: AuthErrorResolution): String {
        val snap = resolution.diagnosticSnapshot
        return buildString {
            append("event=AUTH_FAILURE")
            append(" stage=").append(resolution.stage.name)
            append(" category=").append(resolution.category.name)
            append(" diagnosticCode=").append(resolution.diagnosticCode)
            append(" exceptionClass=").append(snap?.exceptionClass ?: "Unknown")
            snap?.googleApiStatusCode?.let { code ->
                append(" googleApiStatusCode=").append(code)
                snap.googleApiStatusName?.let { name ->
                    append(" googleApiStatusName=").append(name)
                }
            }
            snap?.firebaseErrorCode?.let { code ->
                append(" firebaseErrorCode=").append(code)
            }
            snap?.firestoreErrorCode?.let { code ->
                append(" firestoreErrorCode=").append(code)
            }
            snap?.contextDetails?.let { details ->
                append(" env=\"").append(details).append("\"")
            }
            append(" message=\"").append(snap?.sanitizedMessage ?: "<none>").append("\"")
        }
    }

    fun logFailure(throwable: Throwable, resolution: AuthErrorResolution) {
        val record = formatFailureRecord(resolution)
        if (resolution.isCancellation) {
            if (BuildConfig.DEBUG) {
                Log.w(TAG, record, throwable)
            } else {
                Log.w(TAG, record)
            }
        } else {
            if (BuildConfig.DEBUG) {
                Log.e(TAG, record, throwable)
            } else {
                Log.e(TAG, record)
            }
        }
    }
}
