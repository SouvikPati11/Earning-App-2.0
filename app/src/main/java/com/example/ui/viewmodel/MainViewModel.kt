package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.PreferencesManager
import com.example.core.ThemePreference
import com.example.core.UiState
import com.example.core.UserPreferences
import com.example.core.unwrapFirestoreError
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdRewardRecord
import com.example.data.model.AdminRole
import com.example.data.model.Announcement
import com.example.data.model.AppConfigPayload
import com.example.data.model.AppSetting
import com.example.data.model.BcpWallet
import com.example.data.model.Campaign
import com.example.data.model.DailyCheckinRecord
import com.example.data.model.EarningTask
import com.example.data.model.LeaderboardEntry
import com.example.data.model.LudoMatchRecord
import com.example.data.model.LudoMode
import com.example.data.model.LudoRoom
import com.example.data.model.LudoSettingsPayload
import com.example.data.model.LudoVisibility
import com.example.data.model.PaymentMethodRule
import com.example.data.model.ReferralRecord
import com.example.data.model.ReferralSettingsPayload
import com.example.data.model.RemoveAdsSettingsPayload
import com.example.data.model.RewardConfig
import com.example.data.model.ScratchConfigPayload
import com.example.data.model.ScratchSession
import com.example.data.model.SpinSession
import com.example.data.model.SupportRequest
import com.example.data.model.TaskSubmission
import com.example.data.model.UserNotification
import com.example.data.model.UserProfile
import com.example.data.model.WalletTransaction
import com.example.data.model.WithdrawalRequest
import com.example.data.model.WithdrawalSettingsPayload
import com.example.data.repository.AuthRepository
import com.example.data.repository.EarningRepository
import com.example.data.repository.LudoRepository
import com.example.data.repository.NotificationRepository
import com.example.data.repository.WalletRepository
import com.example.data.repository.WithdrawalRepository
import com.example.domain.AdminAccessPolicy
import com.example.domain.GamePointsPolicy
import com.example.ludo.LudoEngine
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface AdRewardVerificationState {
    data object Idle : AdRewardVerificationState
    data object Verifying : AdRewardVerificationState
    data class Credited(val amountBcp: Long, val claimId: String) : AdRewardVerificationState
    data class Incomplete(val reason: String) : AdRewardVerificationState
    data class Failed(val adUnitId: String, val claimId: String, val reason: String) : AdRewardVerificationState
}

data class LocalLudoState(
    val active: Boolean = false,
    val isPassAndPlay: Boolean = false,
    val mode: LudoMode = LudoMode.TWO_PLAYER,
    val playerIds: List<String> = listOf("YOU", "BOT_1"),
    val playerNames: Map<String, String> = mapOf("YOU" to "You", "BOT_1" to "Arena Bot"),
    val tokens: Map<String, List<Int>> = LudoEngine.createInitialTokens(listOf("YOU", "BOT_1")),
    val currentTurnIndex: Int = 0,
    val lastDiceValue: Int = 0,
    val awaitingMove: Boolean = false,
    val consecutiveSixes: Int = 0,
    val winnerId: String? = null,
    val statusLog: String = "Local Free-Play Practice ready. Roll dice to start!"
)

class MainViewModel(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val currentUserId: String,
    private val preferencesManager: PreferencesManager
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true }
    private val authRepo = AuthRepository(db, auth)
    private val walletRepo = WalletRepository(db, auth)
    private val earningRepo = EarningRepository(db, auth, walletRepo)
    private val withdrawalRepo = WithdrawalRepository(db, auth)
    private val ludoRepo = LudoRepository(db, auth, walletRepo)
    private val notificationRepo = NotificationRepository(db, auth)

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private val _inFlightActions = MutableStateFlow<Set<String>>(emptySet())
    val inFlightActions: StateFlow<Set<String>> = _inFlightActions.asStateFlow()

    private val _adVerificationState = MutableStateFlow<AdRewardVerificationState>(AdRewardVerificationState.Idle)
    val adVerificationState: StateFlow<AdRewardVerificationState> = _adVerificationState.asStateFlow()

    private val _localLudo = MutableStateFlow(LocalLudoState())
    val localLudo: StateFlow<LocalLudoState> = _localLudo.asStateFlow()

    val userPreferences: StateFlow<UserPreferences> = preferencesManager.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), UserPreferences())

    val userProfile: StateFlow<UiState<UserProfile?>> =
        authRepo.observeUserProfile(currentUserId).toUiState("profile")

    val adminRole: StateFlow<AdminRole?> = authRepo.observeAdminRole(currentUserId)
        .catch { error ->
            unwrapFirestoreError(error)
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    val wallet: StateFlow<UiState<BcpWallet>> =
        walletRepo.observeWallet(currentUserId).toUiState("wallet")

    val transactions: StateFlow<UiState<List<WalletTransaction>>> =
        walletRepo.observeTransactions(currentUserId).toUiState("transactions")

    val rewardConfigs: StateFlow<Map<String, RewardConfig>> =
        earningRepo.observeRewardConfigs()
            .catch { unwrapFirestoreError(it); emit(emptyMap()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyMap())

    val appConfig: StateFlow<AppConfigPayload> =
        db.collection("app_settings").document("app_config").snapshots()
            .map { snap ->
                val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (setting != null && setting.payloadJson.isNotBlank()) {
                    try { json.decodeFromString<AppConfigPayload>(setting.payloadJson) } catch (_: Exception) { AppConfigPayload() }
                } else AppConfigPayload()
            }
            .catch { unwrapFirestoreError(it); emit(AppConfigPayload()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), AppConfigPayload())

    val checkins: StateFlow<List<DailyCheckinRecord>> =
        earningRepo.observeCheckins(currentUserId)
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val scratchSessions: StateFlow<List<ScratchSession>> =
        earningRepo.observeScratchSessions(currentUserId)
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val spinSessions: StateFlow<List<SpinSession>> =
        earningRepo.observeSpinSessions(currentUserId)
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val adRewards: StateFlow<List<AdRewardRecord>> =
        earningRepo.observeAdRewards(currentUserId)
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val activeTasks: StateFlow<UiState<List<EarningTask>>> =
        earningRepo.observeActiveTasks().toUiState("tasks")

    val mySubmissions: StateFlow<List<TaskSubmission>> =
        earningRepo.observeUserSubmissions(currentUserId)
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val campaigns: StateFlow<List<Campaign>> =
        earningRepo.observeCampaigns()
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val withdrawalSettings: StateFlow<WithdrawalSettingsPayload> =
        withdrawalRepo.observeWithdrawalSettings()
            .catch { unwrapFirestoreError(it); emit(WithdrawalSettingsPayload()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), WithdrawalSettingsPayload())

    val withdrawals: StateFlow<List<WithdrawalRequest>> =
        withdrawalRepo.observeUserWithdrawals(currentUserId)
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val adMobSettings: StateFlow<AdMobSettingsPayload> =
        db.collection("app_settings").document("admob").snapshots()
            .map { snap ->
                val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (setting != null && setting.payloadJson.isNotBlank()) {
                    try { json.decodeFromString<AdMobSettingsPayload>(setting.payloadJson) } catch (_: Exception) { AdMobSettingsPayload() }
                } else AdMobSettingsPayload()
            }
            .catch { unwrapFirestoreError(it); emit(AdMobSettingsPayload()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), AdMobSettingsPayload())

    val ludoSettings: StateFlow<LudoSettingsPayload> =
        ludoRepo.observeLudoSettings()
            .catch { unwrapFirestoreError(it); emit(LudoSettingsPayload()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), LudoSettingsPayload())

    val publicRooms: StateFlow<List<LudoRoom>> =
        ludoRepo.observePublicRooms()
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val myRooms: StateFlow<List<LudoRoom>> =
        ludoRepo.observeMyRooms(currentUserId)
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val matchHistory: StateFlow<List<LudoMatchRecord>> =
        ludoRepo.observeMatchHistory(currentUserId)
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val leaderboard: StateFlow<List<LeaderboardEntry>> =
        ludoRepo.observeLeaderboard()
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val notifications: StateFlow<List<UserNotification>> =
        notificationRepo.observeUserNotifications(currentUserId)
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val announcements: StateFlow<List<Announcement>> =
        notificationRepo.observeAnnouncements()
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val supportRequests: StateFlow<List<SupportRequest>> =
        notificationRepo.observeSupportRequests(currentUserId)
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val referralSettings: StateFlow<ReferralSettingsPayload> =
        authRepo.observeReferralSettings()
            .catch { unwrapFirestoreError(it); emit(ReferralSettingsPayload()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), ReferralSettingsPayload())

    val removeAdsSettings: StateFlow<RemoveAdsSettingsPayload> =
        authRepo.observeRemoveAdsSettings()
            .catch { unwrapFirestoreError(it); emit(RemoveAdsSettingsPayload()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), RemoveAdsSettingsPayload())

    val myReferrals: StateFlow<List<ReferralRecord>> =
        authRepo.observeMyReferrals(currentUserId)
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    init {
        viewModelScope.launch {
            authRepo.ensureUserInitialized()
                .onFailure { _toastEvents.tryEmit("Profile sync warning: ${it.localizedMessage}") }
            try {
                val token = FirebaseMessaging.getInstance().token.await()
                if (!token.isNullOrBlank()) authRepo.syncFcmToken(currentUserId, token)
            } catch (e: Exception) {
                Log.d(TAG, "FCM token registration deferred: ${e.message}")
            }
        }
        viewModelScope.launch {
            myReferrals.collect { records ->
                val pending = records.filter { it.status == "PENDING_REFERRER_CLAIM" }
                if (pending.isNotEmpty() && acquireActionLock("claim_referrals")) {
                    try {
                        authRepo.claimPendingReferrerRewards(currentUserId, pending)
                            .onSuccess { credited ->
                                if (credited > 0L) {
                                    walletRepo.fetchWalletSnapshot(currentUserId)
                                    emitMessage("Invite reward settled! +$credited BCP credited.")
                                }
                            }
                    } finally {
                        releaseActionLock("claim_referrals")
                    }
                }
            }
        }
    }

    private fun <T> Flow<T>.toUiState(label: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val root = unwrapFirestoreError(error)
                Log.w(TAG, "Error observing $label", root)
                emit(UiState.Error(root.localizedMessage ?: "Failed to load $label"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), UiState.Loading)

    private fun acquireActionLock(key: String): Boolean {
        if (key in _inFlightActions.value) return false
        _inFlightActions.update { it + key }
        return true
    }

    private fun releaseActionLock(key: String) {
        _inFlightActions.update { it - key }
    }

    fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun isBootstrapAdminEmail(): Boolean {
        val user = auth.currentUser ?: return false
        return AdminAccessPolicy.isBootstrapAdminEmail(user.email, user.isEmailVerified)
    }

    fun isCurrentUserAdmin(): Boolean {
        val user = auth.currentUser
        return AdminAccessPolicy.isAuthorizedAdmin(
            email = user?.email,
            isEmailVerified = user?.isEmailVerified ?: false,
            roleActive = adminRole.value?.active
        )
    }

    fun emitMessage(msg: String) {
        _toastEvents.tryEmit(msg)
    }

    // --- PREFERENCES ---
    fun setThemePreference(theme: ThemePreference) = viewModelScope.launch {
        preferencesManager.setTheme(theme)
    }

    fun setHapticsEnabled(enabled: Boolean) = viewModelScope.launch {
        preferencesManager.setHapticsEnabled(enabled)
    }

    fun setSoundEffectsEnabled(enabled: Boolean) = viewModelScope.launch {
        preferencesManager.setSoundEffectsEnabled(enabled)
    }

    fun setNotificationPrefs(
        rewards: Boolean? = null,
        withdrawals: Boolean? = null,
        ludo: Boolean? = null,
        announcements: Boolean? = null,
        checkinReminders: Boolean? = null
    ) = viewModelScope.launch {
        preferencesManager.setNotificationPreference(rewards, withdrawals, ludo, announcements, checkinReminders)
    }

    // --- PROFILE ---
    fun updateDisplayName(name: String) = viewModelScope.launch {
        authRepo.updateDisplayName(currentUserId, name)
            .onSuccess { emitMessage("Profile updated.") }
            .onFailure { emitMessage(it.localizedMessage ?: "Failed to update name.") }
    }

    // --- REFERRAL & REMOVE ADS ---
    fun redeemReferralCode(rawCode: String, onDone: () -> Unit = {}) = viewModelScope.launch {
        if (!appConfig.value.referralsEnabled) {
            emitMessage("Referral program is temporarily paused by Admin.")
            return@launch
        }
        if (!acquireActionLock("redeem_referral")) return@launch
        try {
            val profile = (userProfile.value as? UiState.Success)?.data
            val name = profile?.displayName ?: auth.currentUser?.displayName ?: "Student"
            authRepo.redeemReferralCode(currentUserId, rawCode, name, referralSettings.value)
                .onSuccess { rec ->
                    walletRepo.fetchWalletSnapshot(currentUserId)
                    emitMessage("Invite code applied! +${rec.refereeRewardBcp} BCP credited.")
                    onDone()
                }
                .onFailure { emitMessage(it.localizedMessage ?: "Could not apply referral code.") }
        } finally {
            releaseActionLock("redeem_referral")
        }
    }

    fun unlockRemoveAds(onDone: () -> Unit = {}) = viewModelScope.launch {
        if (!acquireActionLock("unlock_remove_ads")) return@launch
        try {
            authRepo.unlockRemoveAdsWithBcp(currentUserId, removeAdsSettings.value)
                .onSuccess {
                    walletRepo.fetchWalletSnapshot(currentUserId)
                    emitMessage("Ad-Free Experience unlocked across BCP Arena!")
                    onDone()
                }
                .onFailure { emitMessage(it.localizedMessage ?: "Unlock failed.") }
        } finally {
            releaseActionLock("unlock_remove_ads")
        }
    }

    // --- EARNING ---
    fun claimDailyCheckin(
        verifiedAdClaimId: String? = null,
        onResult: (Result<DailyCheckinRecord>) -> Unit = {}
    ) = viewModelScope.launch {
        if (!appConfig.value.checkinEnabled) {
            val err = IllegalStateException("Daily check-in is temporarily disabled.")
            emitMessage(err.message!!)
            onResult(Result.failure(err))
            return@launch
        }
        if (!acquireActionLock("checkin")) return@launch
        try {
            val res = earningRepo.claimDailyCheckin(
                userId = currentUserId,
                config = rewardConfigs.value["daily_checkin"],
                pastCheckins = checkins.value,
                verifiedAdClaimId = verifiedAdClaimId
            )
            res.onSuccess {
                walletRepo.fetchWalletSnapshot(currentUserId)
                emitMessage("Daily Check-in claimed! +${it.rewardBcp} BCP")
            }.onFailure { emitMessage(it.localizedMessage ?: "Check-in failed.") }
            onResult(res)
        } finally {
            releaseActionLock("checkin")
        }
    }

    fun playScratchCard(
        verifiedAdClaimId: String? = null,
        onResult: (Result<ScratchSession>) -> Unit
    ) = viewModelScope.launch {
        if (!appConfig.value.scratchEnabled) {
            val err = IllegalStateException("Scratch Card is temporarily disabled.")
            emitMessage(err.message!!)
            onResult(Result.failure(err))
            return@launch
        }
        if (!acquireActionLock("scratch")) return@launch
        try {
            val today = todayKey()
            val count = scratchSessions.value.count { it.dateKey == today }
            val res = earningRepo.playScratchCard(
                userId = currentUserId,
                config = rewardConfigs.value["scratch_card"],
                todayCount = count,
                totalCount = scratchSessions.value.size,
                verifiedAdClaimId = verifiedAdClaimId
            )
            res.onSuccess {
                walletRepo.fetchWalletSnapshot(currentUserId)
                emitMessage("Scratch revealed +${it.rewardBcp} BCP!")
            }.onFailure { emitMessage(it.localizedMessage ?: "Scratch failed.") }
            onResult(res)
        } finally {
            releaseActionLock("scratch")
        }
    }

    fun playSpinWheel(
        verifiedAdClaimId: String? = null,
        onResult: (Result<SpinSession>) -> Unit
    ) = viewModelScope.launch {
        if (!appConfig.value.spinEnabled) {
            val err = IllegalStateException("Spin Wheel is temporarily disabled.")
            emitMessage(err.message!!)
            onResult(Result.failure(err))
            return@launch
        }
        if (!acquireActionLock("spin")) return@launch
        try {
            val today = todayKey()
            val count = spinSessions.value.count { it.dateKey == today }
            val res = earningRepo.playSpinWheel(
                userId = currentUserId,
                config = rewardConfigs.value["spin_wheel"],
                todayCount = count,
                totalCount = spinSessions.value.size,
                verifiedAdClaimId = verifiedAdClaimId
            )
            res.onSuccess {
                walletRepo.fetchWalletSnapshot(currentUserId)
                emitMessage("Spin landed on ${it.segmentLabel}! +${it.rewardBcp} BCP")
            }.onFailure { emitMessage(it.localizedMessage ?: "Spin failed.") }
            onResult(res)
        } finally {
            releaseActionLock("spin")
        }
    }

    fun onAdDismissedWithoutReward() {
        _adVerificationState.value = AdRewardVerificationState.Incomplete(
            "Ad closed early — watch the complete video to unlock rewards."
        )
        emitMessage("Ad closed before completion. No BCP credited.")
    }

    fun onAdFailedToShow(reason: String) {
        _adVerificationState.value = AdRewardVerificationState.Incomplete(reason)
        emitMessage(reason)
    }

    fun resetAdVerificationState() {
        _adVerificationState.value = AdRewardVerificationState.Idle
    }

    fun recordAdMobReward(adUnitId: String, claimId: String) = viewModelScope.launch {
        if (!appConfig.value.adsEnabled || !adMobSettings.value.adsEnabled) {
            _adVerificationState.value = AdRewardVerificationState.Incomplete("Watch Ad rewards are currently disabled.")
            return@launch
        }
        if (!acquireActionLock("ad_reward")) return@launch
        _adVerificationState.value = AdRewardVerificationState.Verifying
        try {
            val cfg = adMobSettings.value
            val today = todayKey()
            val count = adRewards.value.count { it.dateKey == today }
            earningRepo.recordAdMobReward(
                userId = currentUserId,
                adUnitId = adUnitId,
                claimId = claimId,
                rewardBcp = cfg.rewardBcpPerAd,
                dailyLimit = cfg.dailyAdLimit,
                todayCount = count,
                perUserTotalLimit = cfg.perUserTotalAdLimit,
                totalCount = adRewards.value.size
            ).onSuccess {
                walletRepo.fetchWalletSnapshot(currentUserId)
                _adVerificationState.value = AdRewardVerificationState.Credited(it.rewardBcp, it.idempotencyKey)
                emitMessage("Verified! +${it.rewardBcp} non-cashable BCP credited.")
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Could not verify ad reward."
                _adVerificationState.value = AdRewardVerificationState.Failed(adUnitId, claimId, msg)
                emitMessage(msg)
            }
        } finally {
            releaseActionLock("ad_reward")
        }
    }

    fun retryPendingAdRewardVerification() {
        val current = _adVerificationState.value
        if (current is AdRewardVerificationState.Failed) {
            recordAdMobReward(current.adUnitId, current.claimId)
        }
    }

    fun parseScratchConfig(): ScratchConfigPayload =
        earningRepo.parseScratchConfig(rewardConfigs.value["scratch_card"]?.optionsJson)

    fun parseScratchOptions(): List<Long> =
        earningRepo.parseScratchOptions(rewardConfigs.value["scratch_card"]?.optionsJson)

    fun parseSpinSegments() =
        earningRepo.parseSpinSegments(rewardConfigs.value["spin_wheel"]?.optionsJson)

    // --- TASKS ---
    fun submitTask(
        task: EarningTask,
        answer: String,
        referenceNumber: String,
        proofUrl: String,
        onDone: () -> Unit
    ) = viewModelScope.launch {
        if (!appConfig.value.tasksEnabled) {
            emitMessage("Task submissions are currently paused by Admin.")
            return@launch
        }
        if (!acquireActionLock("task_${task.id}")) return@launch
        try {
            earningRepo.submitTask(currentUserId, task, mySubmissions.value, answer, referenceNumber, proofUrl)
                .onSuccess {
                    emitMessage("Task submitted for admin review!")
                    onDone()
                }
                .onFailure { emitMessage(it.localizedMessage ?: "Submission failed.") }
        } finally {
            releaseActionLock("task_${task.id}")
        }
    }

    // --- WITHDRAWALS ---
    fun requestWithdrawal(
        methodRule: PaymentMethodRule,
        amountBcp: Long,
        paymentDetails: String,
        onDone: () -> Unit
    ) = viewModelScope.launch {
        if (!appConfig.value.withdrawalsEnabled) {
            emitMessage("Withdrawals are temporarily paused by Admin.")
            return@launch
        }
        if (!acquireActionLock("withdraw")) return@launch
        try {
            withdrawalRepo.requestWithdrawal(currentUserId, methodRule, amountBcp, paymentDetails)
                .onSuccess {
                    emitMessage("Withdrawal request submitted (${it.amountBcp} BCP reserved).")
                    onDone()
                }
                .onFailure { emitMessage(it.localizedMessage ?: "Withdrawal request failed.") }
        } finally {
            releaseActionLock("withdraw")
        }
    }

    fun cancelWithdrawal(request: WithdrawalRequest) = viewModelScope.launch {
        withdrawalRepo.cancelWithdrawal(currentUserId, request)
            .onSuccess { emitMessage("Withdrawal cancelled and ${request.amountBcp} BCP returned.") }
            .onFailure { emitMessage(it.localizedMessage ?: "Cannot cancel withdrawal.") }
    }

    // --- NOTIFICATIONS & SUPPORT ---
    fun markNotificationRead(id: String) = viewModelScope.launch {
        notificationRepo.markNotificationRead(currentUserId, id)
    }

    fun markAllNotificationsRead() = viewModelScope.launch {
        notificationRepo.markAllRead(currentUserId, notifications.value)
    }

    fun submitSupportRequest(subject: String, category: String, message: String, onDone: () -> Unit) =
        viewModelScope.launch {
            notificationRepo.submitSupportRequest(currentUserId, subject, category, message)
                .onSuccess {
                    emitMessage("Support ticket submitted.")
                    onDone()
                }
                .onFailure { emitMessage(it.localizedMessage ?: "Failed to submit ticket.") }
        }

    // --- ONLINE MULTIPLAYER LUDO ---
    fun observeRoom(roomId: String): Flow<LudoRoom?> =
        ludoRepo.observeRoom(roomId).catch { unwrapFirestoreError(it); emit(null) }

    fun claimDailyStarterGamePoints() = viewModelScope.launch {
        if (!acquireActionLock("starter_gp")) return@launch
        try {
            val gpAmount = ludoSettings.value.dailyStarterGamePoints
            ludoRepo.claimDailyStarterGamePoints(currentUserId, gpAmount, todayKey())
                .onSuccess { newGp ->
                    walletRepo.fetchWalletSnapshot(currentUserId)
                    emitMessage("Starter Game Points claimed! Balance: $newGp GP")
                }
                .onFailure { emitMessage(it.localizedMessage ?: "Starter GP already claimed today.") }
        } finally {
            releaseActionLock("starter_gp")
        }
    }

    fun createLudoRoom(
        mode: LudoMode,
        visibility: LudoVisibility,
        freePlay: Boolean,
        entryFeeGp: Long,
        onCreated: (String) -> Unit
    ) = viewModelScope.launch {
        if (!appConfig.value.ludoEnabled) {
            emitMessage("Ludo Arena is currently disabled by Admin.")
            return@launch
        }
        val profile = (userProfile.value as? UiState.Success)?.data
        val name = profile?.displayName ?: auth.currentUser?.displayName ?: "Player"
        val settings = ludoSettings.value
        val useContestPoints = !freePlay && settings.contestModeEnabled && settings.entryFeesEnabled
        val fee = if (useContestPoints) entryFeeGp.coerceAtLeast(0L) else 0L
        val currentGp = (wallet.value as? UiState.Success)?.data?.gamePointsBalance ?: 0L
        if (fee > 0L) {
            GamePointsPolicy.validateContestEntry(currentGp, fee).onFailure {
                emitMessage(it.localizedMessage ?: "Insufficient Game Points.")
                return@launch
            }
        }
        val rewardGp = GamePointsPolicy.computeContestPrize(mode, fee, settings)
        ludoRepo.createRoom(currentUserId, name, mode, visibility, fee == 0L, fee, rewardGp)
            .onSuccess { roomId ->
                walletRepo.fetchWalletSnapshot(currentUserId)
                emitMessage(if (fee > 0L) "Contest room created ($fee GP entry -> $rewardGp GP prize)!" else "Free-Play room created!")
                onCreated(roomId)
            }
            .onFailure { emitMessage(it.localizedMessage ?: "Failed to create room.") }
    }

    fun joinRoomByCode(code: String, onJoined: (String) -> Unit) = viewModelScope.launch {
        val profile = (userProfile.value as? UiState.Success)?.data
        val name = profile?.displayName ?: auth.currentUser?.displayName ?: "Player"
        ludoRepo.joinRoomByCode(currentUserId, name, code)
            .onSuccess { roomId ->
                walletRepo.fetchWalletSnapshot(currentUserId)
                emitMessage("Joined room!")
                onJoined(roomId)
            }
            .onFailure { emitMessage(it.localizedMessage ?: "Could not join room.") }
    }

    fun joinPublicRoom(room: LudoRoom, onJoined: (String) -> Unit) = viewModelScope.launch {
        val profile = (userProfile.value as? UiState.Success)?.data
        val name = profile?.displayName ?: auth.currentUser?.displayName ?: "Player"
        ludoRepo.joinRoom(currentUserId, name, room)
            .onSuccess {
                walletRepo.fetchWalletSnapshot(currentUserId)
                onJoined(room.id)
            }
            .onFailure { emitMessage(it.localizedMessage ?: "Could not join room.") }
    }

    fun startWaitingRoom(room: LudoRoom) = viewModelScope.launch {
        ludoRepo.startWaitingRoom(room)
            .onFailure { emitMessage(it.localizedMessage ?: "Cannot start room.") }
    }

    fun rollDiceOnline(room: LudoRoom) = viewModelScope.launch {
        ludoRepo.rollDiceInRoom(room)
            .onFailure { emitMessage(it.localizedMessage ?: "Roll rejected.") }
    }

    fun moveTokenOnline(room: LudoRoom, tokenIndex: Int) = viewModelScope.launch {
        ludoRepo.moveTokenInRoom(room, tokenIndex, ludoSettings.value)
            .onFailure { emitMessage(it.localizedMessage ?: "Invalid move.") }
    }

    // --- LOCAL LUDO: PLAY WITH AI OR PASS-AND-PLAY FRIENDS ---
    fun startLocalPractice(mode: LudoMode) {
        val ids = when (mode) {
            LudoMode.TWO_PLAYER -> listOf("YOU", "BOT_1")
            LudoMode.THREE_PLAYER -> listOf("YOU", "BOT_1", "BOT_2")
            LudoMode.FOUR_PLAYER -> listOf("YOU", "BOT_1", "BOT_2", "BOT_3")
        }
        val names = mapOf(
            "YOU" to "You",
            "BOT_1" to "Emerald Bot",
            "BOT_2" to "Gold Bot",
            "BOT_3" to "Azure Bot"
        ).filterKeys { it in ids }
        _localLudo.value = LocalLudoState(
            active = true,
            isPassAndPlay = false,
            mode = mode,
            playerIds = ids,
            playerNames = names,
            tokens = LudoEngine.createInitialTokens(ids),
            statusLog = "Play vs AI (${mode.label}) started. Your turn — roll the dice!"
        )
    }

    fun startLocalMultiplayer(mode: LudoMode) {
        val ids = when (mode) {
            LudoMode.TWO_PLAYER -> listOf("P1", "P2")
            LudoMode.THREE_PLAYER -> listOf("P1", "P2", "P3")
            LudoMode.FOUR_PLAYER -> listOf("P1", "P2", "P3", "P4")
        }
        val names = mapOf(
            "P1" to "Player 1",
            "P2" to "Player 2",
            "P3" to "Player 3",
            "P4" to "Player 4"
        ).filterKeys { it in ids }
        _localLudo.value = LocalLudoState(
            active = true,
            isPassAndPlay = true,
            mode = mode,
            playerIds = ids,
            playerNames = names,
            tokens = LudoEngine.createInitialTokens(ids),
            statusLog = "Pass & Play (${mode.label}) started. Player 1 — roll the dice!"
        )
    }

    fun exitLocalPractice() {
        _localLudo.value = LocalLudoState(active = false)
    }

    fun rollLocalDice() {
        val st = _localLudo.value
        if (!st.active || st.winnerId != null || st.awaitingMove) return
        val currentId = st.playerIds[st.currentTurnIndex]
        if (!st.isPassAndPlay && currentId != "YOU") return

        performLocalRoll(st)
    }

    fun moveLocalToken(tokenIdx: Int) {
        val st = _localLudo.value
        if (!st.active || st.winnerId != null || !st.awaitingMove) return
        val currentId = st.playerIds[st.currentTurnIndex]
        if (!st.isPassAndPlay && currentId != "YOU") return

        performLocalMove(st, tokenIdx)
    }

    private fun performLocalRoll(st: LocalLudoState) {
        val currentId = st.playerIds[st.currentTurnIndex]
        val playerName = st.playerNames[currentId] ?: currentId
        val dice = LudoEngine.rollDice()
        val newSixes = if (dice == 6) st.consecutiveSixes + 1 else 0
        val legal = LudoEngine.legalTokenIndices(st.tokens[currentId] ?: emptyList(), dice)

        if (newSixes >= 3) {
            val nextTurn = (st.currentTurnIndex + 1) % st.playerIds.size
            val nextName = st.playerNames[st.playerIds[nextTurn]] ?: "Next Player"
            val updated = st.copy(
                lastDiceValue = dice,
                awaitingMove = false,
                consecutiveSixes = 0,
                currentTurnIndex = nextTurn,
                statusLog = "$playerName rolled 3 sixes! Turn passed to $nextName."
            )
            _localLudo.value = updated
            scheduleBotTurnIfNeeded(updated)
            return
        }

        if (legal.isEmpty()) {
            val nextTurn = (st.currentTurnIndex + 1) % st.playerIds.size
            val nextName = st.playerNames[st.playerIds[nextTurn]] ?: "Next Player"
            val updated = st.copy(
                lastDiceValue = dice,
                awaitingMove = false,
                consecutiveSixes = 0,
                currentTurnIndex = nextTurn,
                statusLog = "$playerName rolled $dice — no legal moves. $nextName's turn."
            )
            _localLudo.value = updated
            scheduleBotTurnIfNeeded(updated)
            return
        }

        val updated = st.copy(
            lastDiceValue = dice,
            awaitingMove = true,
            consecutiveSixes = newSixes,
            statusLog = "$playerName rolled $dice! Choose a highlighted token."
        )
        _localLudo.value = updated
        if (!st.isPassAndPlay && currentId != "YOU") {
            viewModelScope.launch {
                delay(550)
                val bestIdx = legal.maxByOrNull { idx ->
                    val pos = updated.tokens[currentId]?.getOrNull(idx) ?: -1
                    when {
                        pos + dice == LudoEngine.HOME_GOAL -> 1000
                        pos == LudoEngine.YARD -> 500
                        else -> pos
                    }
                } ?: legal.first()
                performLocalMove(_localLudo.value, bestIdx)
            }
        }
    }

    private fun performLocalMove(st: LocalLudoState, tokenIdx: Int) {
        val currentId = st.playerIds[st.currentTurnIndex]
        val playerName = st.playerNames[currentId] ?: currentId
        val settings = ludoSettings.value
        val outcome = LudoEngine.applyMove(
            playerUids = st.playerIds,
            mode = st.mode,
            currentTurnIndex = st.currentTurnIndex,
            dice = st.lastDiceValue,
            consecutiveSixes = st.consecutiveSixes,
            tokenIndex = tokenIdx,
            tokens = st.tokens,
            extraTurnOnSix = settings.extraTurnOnSix,
            extraTurnOnCapture = settings.extraTurnOnCapture
        ).getOrElse {
            emitMessage(it.localizedMessage ?: "Illegal move")
            return
        }

        val msg = buildString {
            append("$playerName moved token #${tokenIdx + 1}")
            if (outcome.capturedUserId != null) append(" and CAPTURED ${st.playerNames[outcome.capturedUserId]}!")
            else if (outcome.reachedHome) append(" into HOME!")
            if (outcome.playerWon) append(" — $playerName WINS!")
        }
        val updated = st.copy(
            tokens = outcome.updatedTokens,
            awaitingMove = false,
            currentTurnIndex = outcome.nextTurnIndex,
            consecutiveSixes = outcome.nextConsecutiveSixes,
            winnerId = if (outcome.playerWon) currentId else null,
            statusLog = msg
        )
        _localLudo.value = updated
        if (!outcome.playerWon) {
            scheduleBotTurnIfNeeded(updated)
        }
    }

    private fun scheduleBotTurnIfNeeded(st: LocalLudoState) {
        if (!st.active || st.isPassAndPlay || st.winnerId != null) return
        val nextId = st.playerIds[st.currentTurnIndex]
        if (nextId != "YOU") {
            viewModelScope.launch {
                delay(650)
                val latest = _localLudo.value
                if (latest.active && !latest.isPassAndPlay && latest.winnerId == null && latest.playerIds[latest.currentTurnIndex] == nextId && !latest.awaitingMove) {
                    performLocalRoll(latest)
                }
            }
        }
    }

    private companion object {
        const val TAG = "MainViewModel"
        const val STOP_MS = 5000L
    }
}
