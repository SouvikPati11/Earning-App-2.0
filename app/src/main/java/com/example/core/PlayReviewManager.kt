package com.example.core

import android.app.Activity
import android.content.Context
import android.util.Log
import com.example.domain.ReviewEligibilityPolicy
import com.google.android.play.core.review.ReviewManagerFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Policy-compliant Google Play In-App Review wrapper.
 * - Never gates rewards or asks sentiment-filtering questions.
 * - Respects >= 2 days after first launch OR prioritized withdrawal confirmation trigger.
 * - Enforces >= 7 days cooldown after any prompt attempt.
 * - Never claims review completion from Play's callback.
 */
class PlayReviewManager(
    context: Context,
    private val preferencesManager: PreferencesManager
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = AtomicBoolean(false)

    fun maybeTriggerReview(
        activity: Activity?,
        prefs: UserPreferences,
        currentRoute: String,
        isAnyDialogOpen: Boolean,
        isBusyLoading: Boolean
    ) {
        if (activity == null || activity.isFinishing || activity.isDestroyed) return
        val now = System.currentTimeMillis()
        val eligible = ReviewEligibilityPolicy.isEligible(
            firstSeenAtMillis = prefs.firstAppSeenAtMillis,
            nowMillis = now,
            lastPromptAtMillis = prefs.lastReviewPromptAtMillis,
            withdrawalPendingPriority = prefs.withdrawalReviewPendingPriority,
            currentRoute = currentRoute,
            isAnyDialogOpen = isAnyDialogOpen,
            isBusyLoading = isBusyLoading
        )
        if (!eligible) return
        if (!inFlight.compareAndSet(false, true)) return

        try {
            val manager = ReviewManagerFactory.create(appContext)
            manager.requestReviewFlow().addOnCompleteListener { requestTask ->
                if (!requestTask.isSuccessful) {
                    Log.d(TAG, "Play review request skipped: ${requestTask.exception?.message}")
                    inFlight.set(false)
                    return@addOnCompleteListener
                }
                val reviewInfo = requestTask.result
                if (activity.isFinishing || activity.isDestroyed) {
                    inFlight.set(false)
                    return@addOnCompleteListener
                }
                // Record cooldown timestamp as soon as review flow launches
                scope.launch { preferencesManager.recordReviewAttemptNow(System.currentTimeMillis()) }
                manager.launchReviewFlow(activity, reviewInfo).addOnCompleteListener {
                    inFlight.set(false)
                    Log.d(TAG, "Play In-App Review flow finished")
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "Play review flow unavailable: ${e.message}")
            inFlight.set(false)
        }
    }

    private companion object {
        const val TAG = "PlayReviewManager"
    }
}
