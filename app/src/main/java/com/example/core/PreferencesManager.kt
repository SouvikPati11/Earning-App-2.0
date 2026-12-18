package com.example.core

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "bcp_arena_prefs")

enum class ThemePreference {
    LIGHT,
    DARK,
    SYSTEM
}

data class UserPreferences(
    val themePreference: ThemePreference = ThemePreference.LIGHT,
    val hapticsEnabled: Boolean = true,
    val soundEffectsEnabled: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val notifyRewards: Boolean = true,
    val notifyWithdrawals: Boolean = true,
    val notifyLudo: Boolean = true,
    val notifyAnnouncements: Boolean = true,
    val notifyCheckinReminders: Boolean = true,
    val installReferrerChecked: Boolean = false,
    val pendingReferralCode: String = "",
    val pendingReferralProcessed: Boolean = false,
    val pendingReferralEligibleUid: String = "",
    val firstAppSeenAtMillis: Long = 0L,
    val lastReviewPromptAtMillis: Long = 0L,
    val withdrawalReviewPendingPriority: Boolean = false,
    val appOpenDateKey: String = "",
    val appOpenDailyCount: Int = 0,
    val lastAppOpenAtMillis: Long = 0L
)

class PreferencesManager(private val context: Context) {
    private object Keys {
        val THEME = stringPreferencesKey("theme_preference")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val SOUND_EFFECTS = booleanPreferencesKey("sound_effects_enabled")
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val NOTIFY_REWARDS = booleanPreferencesKey("notify_rewards")
        val NOTIFY_WITHDRAWALS = booleanPreferencesKey("notify_withdrawals")
        val NOTIFY_LUDO = booleanPreferencesKey("notify_ludo")
        val NOTIFY_ANNOUNCEMENTS = booleanPreferencesKey("notify_announcements")
        val NOTIFY_CHECKIN_REMINDERS = booleanPreferencesKey("notify_checkin_reminders")
        val INSTALL_REFERRER_CHECKED = booleanPreferencesKey("install_referrer_checked")
        val PENDING_REFERRAL_CODE = stringPreferencesKey("pending_referral_code")
        val PENDING_REFERRAL_PROCESSED = booleanPreferencesKey("pending_referral_processed")
        val PENDING_REFERRAL_ELIGIBLE_UID = stringPreferencesKey("pending_referral_eligible_uid")
        val FIRST_APP_SEEN_AT_MILLIS = longPreferencesKey("first_app_seen_at_millis")
        val LAST_REVIEW_PROMPT_AT_MILLIS = longPreferencesKey("last_review_prompt_at_millis")
        val WITHDRAWAL_REVIEW_PENDING_PRIORITY = booleanPreferencesKey("withdrawal_review_pending_priority")
        val APP_OPEN_DATE_KEY = stringPreferencesKey("app_open_date_key")
        val APP_OPEN_DAILY_COUNT = intPreferencesKey("app_open_daily_count")
        val LAST_APP_OPEN_AT_MILLIS = longPreferencesKey("last_app_open_at_millis")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        val themeRaw = prefs[Keys.THEME] ?: ThemePreference.LIGHT.name
        val theme = ThemePreference.entries.firstOrNull { it.name == themeRaw } ?: ThemePreference.LIGHT
        UserPreferences(
            themePreference = theme,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            soundEffectsEnabled = prefs[Keys.SOUND_EFFECTS] ?: true,
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            notifyRewards = prefs[Keys.NOTIFY_REWARDS] ?: true,
            notifyWithdrawals = prefs[Keys.NOTIFY_WITHDRAWALS] ?: true,
            notifyLudo = prefs[Keys.NOTIFY_LUDO] ?: true,
            notifyAnnouncements = prefs[Keys.NOTIFY_ANNOUNCEMENTS] ?: true,
            notifyCheckinReminders = prefs[Keys.NOTIFY_CHECKIN_REMINDERS] ?: true,
            installReferrerChecked = prefs[Keys.INSTALL_REFERRER_CHECKED] ?: false,
            pendingReferralCode = prefs[Keys.PENDING_REFERRAL_CODE] ?: "",
            pendingReferralProcessed = prefs[Keys.PENDING_REFERRAL_PROCESSED] ?: false,
            pendingReferralEligibleUid = prefs[Keys.PENDING_REFERRAL_ELIGIBLE_UID] ?: "",
            firstAppSeenAtMillis = prefs[Keys.FIRST_APP_SEEN_AT_MILLIS] ?: 0L,
            lastReviewPromptAtMillis = prefs[Keys.LAST_REVIEW_PROMPT_AT_MILLIS] ?: 0L,
            withdrawalReviewPendingPriority = prefs[Keys.WITHDRAWAL_REVIEW_PENDING_PRIORITY] ?: false,
            appOpenDateKey = prefs[Keys.APP_OPEN_DATE_KEY] ?: "",
            appOpenDailyCount = prefs[Keys.APP_OPEN_DAILY_COUNT] ?: 0,
            lastAppOpenAtMillis = prefs[Keys.LAST_APP_OPEN_AT_MILLIS] ?: 0L
        )
    }

    suspend fun setTheme(theme: ThemePreference) {
        context.dataStore.edit { it[Keys.THEME] = theme.name }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HAPTICS] = enabled }
    }

    suspend fun setSoundEffectsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SOUND_EFFECTS] = enabled }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setNotificationPreference(
        rewards: Boolean? = null,
        withdrawals: Boolean? = null,
        ludo: Boolean? = null,
        announcements: Boolean? = null,
        checkinReminders: Boolean? = null
    ) {
        context.dataStore.edit { prefs ->
            rewards?.let { prefs[Keys.NOTIFY_REWARDS] = it }
            withdrawals?.let { prefs[Keys.NOTIFY_WITHDRAWALS] = it }
            ludo?.let { prefs[Keys.NOTIFY_LUDO] = it }
            announcements?.let { prefs[Keys.NOTIFY_ANNOUNCEMENTS] = it }
            checkinReminders?.let { prefs[Keys.NOTIFY_CHECKIN_REMINDERS] = it }
        }
    }

    suspend fun savePendingInstallReferrerCode(code: String) {
        val clean = code.trim()
        if (clean.isEmpty()) return
        context.dataStore.edit { prefs ->
            prefs[Keys.INSTALL_REFERRER_CHECKED] = true
            val alreadyProcessed = prefs[Keys.PENDING_REFERRAL_PROCESSED] ?: false
            if (!alreadyProcessed && (prefs[Keys.PENDING_REFERRAL_CODE].isNullOrBlank())) {
                prefs[Keys.PENDING_REFERRAL_CODE] = clean
            }
        }
    }

    suspend fun markInstallReferrerCheckedWithoutCode() {
        context.dataStore.edit { prefs ->
            prefs[Keys.INSTALL_REFERRER_CHECKED] = true
        }
    }

    suspend fun markNewUserForPendingReferral(userId: String) {
        val uid = userId.trim()
        if (uid.isEmpty()) return
        context.dataStore.edit { prefs ->
            val alreadyProcessed = prefs[Keys.PENDING_REFERRAL_PROCESSED] ?: false
            val existingEligible = prefs[Keys.PENDING_REFERRAL_ELIGIBLE_UID].orEmpty()
            if (!alreadyProcessed && existingEligible.isBlank()) {
                prefs[Keys.PENDING_REFERRAL_ELIGIBLE_UID] = uid
            }
        }
    }

    suspend fun markPendingReferralProcessed() {
        context.dataStore.edit { prefs ->
            prefs[Keys.PENDING_REFERRAL_PROCESSED] = true
            prefs[Keys.PENDING_REFERRAL_CODE] = ""
            prefs[Keys.PENDING_REFERRAL_ELIGIBLE_UID] = ""
        }
    }

    suspend fun recordFirstAppSeenIfNeeded(nowMillis: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs ->
            if ((prefs[Keys.FIRST_APP_SEEN_AT_MILLIS] ?: 0L) <= 0L) {
                prefs[Keys.FIRST_APP_SEEN_AT_MILLIS] = nowMillis
            }
        }
    }

    suspend fun setWithdrawalReviewPriority(pending: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.WITHDRAWAL_REVIEW_PENDING_PRIORITY] = pending
        }
    }

    suspend fun recordReviewAttemptNow(nowMillis: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_REVIEW_PROMPT_AT_MILLIS] = nowMillis
            prefs[Keys.WITHDRAWAL_REVIEW_PENDING_PRIORITY] = false
        }
    }

    suspend fun recordAppOpenShown(dateKey: String, nowMillis: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs ->
            val currentDate = prefs[Keys.APP_OPEN_DATE_KEY].orEmpty()
            val prevCount = if (currentDate == dateKey) (prefs[Keys.APP_OPEN_DAILY_COUNT] ?: 0) else 0
            prefs[Keys.APP_OPEN_DATE_KEY] = dateKey
            prefs[Keys.APP_OPEN_DAILY_COUNT] = prevCount + 1
            prefs[Keys.LAST_APP_OPEN_AT_MILLIS] = nowMillis
        }
    }
}
