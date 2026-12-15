package com.example.core

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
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
    val pendingReferralEligibleUid: String = ""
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
            pendingReferralEligibleUid = prefs[Keys.PENDING_REFERRAL_ELIGIBLE_UID] ?: ""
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
}
