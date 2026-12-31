package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.unwrapFirestoreError
import com.example.data.model.AccountStatus
import com.example.data.model.AdAnalyticsEvent
import com.example.data.model.AdClaimRecord
import com.example.data.model.AdCooldownConfigPayload
import com.example.data.model.AdMobAppIdConfigPayload
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdRevenueReportEntry
import com.example.data.model.AdminRole
import com.example.data.model.AdminRoleType
import com.example.data.model.Announcement
import com.example.data.model.AppConfigPayload
import com.example.data.model.AuditLog
import com.example.data.model.BcpWallet
import com.example.data.model.Campaign
import com.example.data.model.CmsConfigPayload
import com.example.data.model.DiamondConfigPayload
import com.example.data.model.DiamondLedgerEntry
import com.example.data.model.DiamondWallet
import com.example.data.model.EarningTask
import com.example.data.model.GameContestsPayload
import com.example.data.model.HtmlGameConfig
import com.example.data.model.LudoRoom
import com.example.data.model.LudoSettingsPayload
import com.example.data.model.MiniGamesConfigPayload
import com.example.data.model.QuizConfigPayload
import com.example.data.model.ReferralRecord
import com.example.data.model.ReferralSettingsPayload
import com.example.data.model.RemoveAdsSettingsPayload
import com.example.data.model.RewardConfig
import com.example.data.model.SupportRequest
import com.example.data.model.SupportStatus
import com.example.data.model.TaskCategoriesConfigPayload
import com.example.data.model.TaskSubmission
import com.example.data.model.UserProfile
import com.example.data.model.WalletTransaction
import com.example.data.model.WithdrawalRequest
import com.example.data.model.WithdrawalSettingsPayload
import com.example.data.model.WithdrawalStatus
import com.example.data.repository.AdAnalyticsRepository
import com.example.data.repository.AdminRepository
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface AdminWithdrawalsState {
    data object Loading : AdminWithdrawalsState
    data class Success(val items: List<WithdrawalRequest>, val refreshedAtMillis: Long = System.currentTimeMillis()) : AdminWithdrawalsState
    data class Error(val message: String) : AdminWithdrawalsState
}

data class AdminUserEarningsUiState(
    val entries: List<com.example.data.remote.AdminUserEarningDto> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val page: Int = 1,
    val totalCount: Int = 0,
    val hasMore: Boolean = false,
    val searchQuery: String = ""
)

/**
 * Dedicated ViewModel composed ONLY when the signed-in user is verified Admin.
 * Prevents unprivileged clients from ever attaching admin-only Firestore listeners.
 */
class AdminViewModel(
    db: FirebaseFirestore,
    auth: FirebaseAuth
) : ViewModel() {
    private val repo = AdminRepository(db, auth)
    private val analyticsRepo = AdAnalyticsRepository(db, auth)

    private val _adminEvents = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val adminEvents: SharedFlow<String> = _adminEvents.asSharedFlow()

    private val _inFlightActions = MutableStateFlow<Set<String>>(emptySet())
    val inFlightActions: StateFlow<Set<String>> = _inFlightActions.asStateFlow()

    fun emitAdminEvent(message: String) {
        if (message.isNotBlank()) _adminEvents.tryEmit(message)
    }

    private fun runLockedAction(key: String, block: suspend () -> Unit) {
        var acquired = false
        _inFlightActions.update { current ->
            if (key in current) {
                current
            } else {
                acquired = true
                current + key
            }
        }
        if (!acquired) return
        viewModelScope.launch {
            try {
                block()
            } finally {
                _inFlightActions.update { it - key }
            }
        }
    }

    val users: StateFlow<List<UserProfile>> = repo.observeAllUsers()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _adminUserEarnings = MutableStateFlow(AdminUserEarningsUiState())
    val adminUserEarnings: StateFlow<AdminUserEarningsUiState> = _adminUserEarnings.asStateFlow()

    fun loadAdminUserEarnings(search: String = _adminUserEarnings.value.searchQuery, refresh: Boolean = true, loadMore: Boolean = false) {
        val current = _adminUserEarnings.value
        if (current.isLoading) return
        val nextPage = when {
            refresh -> 1
            loadMore -> if (current.hasMore) current.page + 1 else return
            else -> current.page.coerceAtLeast(1)
        }
        val cleanQuery = search.trim()
        _adminUserEarnings.update {
            it.copy(
                isLoading = true,
                error = null,
                searchQuery = cleanQuery,
                entries = if (refresh) emptyList() else it.entries
            )
        }
        viewModelScope.launch {
            repo.fetchAdminUserEarnings(search = cleanQuery, page = nextPage, limit = 20)
                .onSuccess { resp ->
                    _adminUserEarnings.update { prev ->
                        val merged = if (refresh || nextPage == 1) resp.entries else (prev.entries + resp.entries).distinctBy { it.userId }
                        prev.copy(
                            entries = merged,
                            isLoading = false,
                            error = null,
                            page = resp.page,
                            totalCount = resp.totalCount,
                            hasMore = resp.hasMore,
                            searchQuery = cleanQuery
                        )
                    }
                }
                .onFailure { err ->
                    _adminUserEarnings.update { prev ->
                        prev.copy(
                            isLoading = false,
                            error = err.localizedMessage ?: "Failed to load eligible BCP earnings."
                        )
                    }
                }
        }
    }

    val wallets: StateFlow<Map<String, BcpWallet>> = repo.observeAllWallets()
        .catch { unwrapFirestoreError(it); emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    val diamondWallets: StateFlow<Map<String, DiamondWallet>> = repo.observeAllDiamondWallets()
        .catch { unwrapFirestoreError(it); emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    val diamondLedger: StateFlow<List<DiamondLedgerEntry>> = repo.observeAllDiamondLedger()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val diamondConfig: StateFlow<DiamondConfigPayload> = repo.observeDiamondConfig()
        .catch { unwrapFirestoreError(it); emit(DiamondConfigPayload()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DiamondConfigPayload())

    val taskCategoriesConfig: StateFlow<TaskCategoriesConfigPayload> = repo.observeTaskCategoriesConfig()
        .catch { unwrapFirestoreError(it); emit(TaskCategoriesConfigPayload().normalized()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), TaskCategoriesConfigPayload().normalized())

    val allTransactions: StateFlow<List<WalletTransaction>> = repo.observeAllTransactions()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allAdClaims: StateFlow<List<AdClaimRecord>> = repo.observeAllAdClaims()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val recentTransactions: StateFlow<List<WalletTransaction>> = repo.observeRecentTransactions()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val tasks: StateFlow<List<EarningTask>> = repo.observeAllTasks()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val submissions: StateFlow<List<TaskSubmission>> = repo.observePendingSubmissions()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _withdrawalsRetryTrigger = MutableStateFlow(0)
    private val _lastKnownWithdrawals = MutableStateFlow<List<WithdrawalRequest>>(emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val withdrawalsState: StateFlow<AdminWithdrawalsState> = _withdrawalsRetryTrigger
        .flatMapLatest {
            repo.observeAllWithdrawals()
                .map<List<WithdrawalRequest>, AdminWithdrawalsState> { list ->
                    _lastKnownWithdrawals.value = list
                    AdminWithdrawalsState.Success(list, System.currentTimeMillis())
                }
                .onStart { emit(AdminWithdrawalsState.Loading) }
                .catch { err ->
                    val msg = unwrapFirestoreError(err).localizedMessage.orEmpty()
                    emit(AdminWithdrawalsState.Error(msg.ifBlank { "Unable to load withdrawal requests." }))
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AdminWithdrawalsState.Loading)

    val withdrawals: StateFlow<List<WithdrawalRequest>> = withdrawalsState
        .map { state ->
            when (state) {
                is AdminWithdrawalsState.Success -> state.items
                else -> _lastKnownWithdrawals.value
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun retryWithdrawals() {
        _withdrawalsRetryTrigger.update { it + 1 }
    }

    val ludoRooms: StateFlow<List<LudoRoom>> = repo.observeAllLudoRooms()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val supportRequests: StateFlow<List<SupportRequest>> = repo.observeAllSupportRequests()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val adminRoles: StateFlow<List<AdminRole>> = repo.observeAdminRoles()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val auditLogs: StateFlow<List<AuditLog>> = repo.observeAuditLogs()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val announcements: StateFlow<List<Announcement>> = repo.observeAllAnnouncements()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val campaigns: StateFlow<List<Campaign>> = repo.observeAllCampaigns()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val champions: StateFlow<List<com.example.data.model.ChampionMilestone>> = repo.observeAllChampions()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val adMobSettings: StateFlow<AdMobSettingsPayload> = repo.observeAdMobSettings()
        .catch { unwrapFirestoreError(it); emit(AdMobSettingsPayload()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AdMobSettingsPayload())

    val adMobAppIdConfig: StateFlow<AdMobAppIdConfigPayload> = repo.observeAdMobAppIdConfig()
        .catch { unwrapFirestoreError(it); emit(AdMobAppIdConfigPayload()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AdMobAppIdConfigPayload())

    val ludoSettings: StateFlow<LudoSettingsPayload> = repo.observeLudoSettings()
        .catch { unwrapFirestoreError(it); emit(LudoSettingsPayload()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), LudoSettingsPayload())

    val appConfig: StateFlow<AppConfigPayload> = repo.observeAppConfig()
        .catch { unwrapFirestoreError(it); emit(AppConfigPayload()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AppConfigPayload())

    val referralSettings: StateFlow<ReferralSettingsPayload> = repo.observeReferralSettings()
        .catch { unwrapFirestoreError(it); emit(ReferralSettingsPayload()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), ReferralSettingsPayload())

    val removeAdsSettings: StateFlow<RemoveAdsSettingsPayload> = repo.observeRemoveAdsSettings()
        .catch { unwrapFirestoreError(it); emit(RemoveAdsSettingsPayload()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), RemoveAdsSettingsPayload())

    val allReferrals: StateFlow<List<ReferralRecord>> = repo.observeAllReferrals()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allReferralPayouts: StateFlow<List<ReferralRecord>> = repo.observeAllReferralPayouts()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val adCooldownConfig: StateFlow<AdCooldownConfigPayload> = repo.observeAdCooldownConfig()
        .catch { unwrapFirestoreError(it); emit(AdCooldownConfigPayload()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AdCooldownConfigPayload())

    val gameContests: StateFlow<GameContestsPayload> = repo.observeGameContests()
        .catch { unwrapFirestoreError(it); emit(GameContestsPayload()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), GameContestsPayload())

    val cmsConfig: StateFlow<CmsConfigPayload> = repo.observeCmsConfig()
        .catch { unwrapFirestoreError(it); emit(CmsConfigPayload()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CmsConfigPayload())

    val withdrawalSettings: StateFlow<WithdrawalSettingsPayload> = repo.observeWithdrawalSettings()
        .catch { unwrapFirestoreError(it); emit(WithdrawalSettingsPayload()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), WithdrawalSettingsPayload())

    val miniGamesConfig: StateFlow<MiniGamesConfigPayload> = repo.observeMiniGamesConfig()
        .catch { unwrapFirestoreError(it); emit(MiniGamesConfigPayload()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), MiniGamesConfigPayload())

    val quizConfig: StateFlow<QuizConfigPayload> = repo.observeQuizConfig()
        .catch { unwrapFirestoreError(it); emit(QuizConfigPayload()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), QuizConfigPayload())

    val htmlGames: StateFlow<List<HtmlGameConfig>> = repo.observeHtmlGames()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val analyticsEvents: StateFlow<List<AdAnalyticsEvent>> = analyticsRepo.observeRecentAnalyticsEvents()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val revenueReports: StateFlow<List<AdRevenueReportEntry>> = analyticsRepo.observeRevenueReports()
        .catch { unwrapFirestoreError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun observeUserTransactions(userId: String): Flow<List<WalletTransaction>> =
        repo.observeUserTransactions(userId)
            .catch { unwrapFirestoreError(it); emit(emptyList()) }

    fun updateUserStatus(userId: String, status: AccountStatus, reason: String) =
        runLockedAction("user_status_$userId") {
            repo.updateUserStatus(userId, status, reason)
                .onSuccess { _adminEvents.tryEmit("User status updated to ${status.name}") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Failed to update user") }
        }

    fun updateUserDisplayName(userId: String, displayName: String, reason: String) =
        runLockedAction("user_name_$userId") {
            repo.updateUserDisplayName(userId, displayName, reason)
                .onSuccess { _adminEvents.tryEmit("User display name updated.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Failed to update name") }
        }

    fun adjustWallet(userId: String, amount: Long, isCredit: Boolean, withdrawable: Boolean, reason: String) =
        runLockedAction("user_wallet_$userId") {
            repo.adjustUserWallet(userId, amount, isCredit, withdrawable, reason)
                .onSuccess { _adminEvents.tryEmit("Wallet adjustment recorded & audited.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Adjustment failed.") }
        }

    fun saveTask(
        existingId: String?,
        title: String,
        description: String,
        instructions: String,
        category: String,
        rewardBcp: Long,
        withdrawableEligible: Boolean,
        verificationMode: String,
        requiresScreenshot: Boolean,
        requiresText: Boolean,
        requiresReference: Boolean = false,
        requiresUrl: Boolean = false,
        externalUrl: String,
        active: Boolean
    ) = runLockedAction("save_task_${existingId ?: "new"}") {
        repo.createOrUpdateTask(
            existingId = existingId,
            title = title,
            description = description,
            instructions = instructions,
            category = category,
            rewardBcp = rewardBcp,
            withdrawableEligible = withdrawableEligible,
            verificationMode = verificationMode,
            requiresScreenshot = requiresScreenshot,
            requiresText = requiresText,
            requiresReference = requiresReference,
            requiresUrl = requiresUrl,
            externalUrl = externalUrl,
            active = active
        ).onSuccess { _adminEvents.tryEmit(if (existingId == null) "Task created." else "Task updated.") }
            .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Failed to save task.") }
    }

    fun deleteOrDeactivateTask(taskId: String, permanentDelete: Boolean) =
        runLockedAction("delete_task_$taskId") {
            repo.deleteOrDeactivateTask(taskId, permanentDelete)
                .onSuccess { _adminEvents.tryEmit(if (permanentDelete) "Task permanently deleted." else "Task deactivated.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Failed to update task.") }
        }

    fun reviewSubmission(sub: TaskSubmission, approve: Boolean, note: String) =
        runLockedAction("sub_${sub.id}") {
            repo.reviewTaskSubmission(sub, approve, note)
                .onSuccess { msg -> _adminEvents.tryEmit(msg) }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Review failed.") }
        }

    fun saveTaskCategoriesConfig(payload: TaskCategoriesConfigPayload) =
        runLockedAction("save_task_categories") {
            repo.saveTaskCategoriesConfig(payload)
                .onSuccess { _adminEvents.tryEmit("Task category reward & proof settings saved.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Failed to save task categories.") }
        }

    fun advanceWithdrawal(req: WithdrawalRequest, status: WithdrawalStatus, ref: String, note: String) =
        runLockedAction("wd_${req.id}") {
            repo.advanceWithdrawalStatus(req, status, ref, note)
                .onSuccess { _adminEvents.tryEmit("Withdrawal moved to ${status.name}.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Withdrawal update failed.") }
        }

    fun saveRewardConfig(config: RewardConfig) =
        runLockedAction("reward_${config.featureKey}") {
            repo.saveRewardConfig(config)
                .onSuccess { _adminEvents.tryEmit("Saved ${config.featureKey} configuration.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Save failed.") }
        }

    fun saveWithdrawalSettings(settings: WithdrawalSettingsPayload) =
        runLockedAction("save_withdrawal_settings") {
            repo.saveWithdrawalSettings(settings)
                .onSuccess { _adminEvents.tryEmit("Withdrawal settings & rails saved.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Save failed.") }
        }

    fun saveAdMobSettings(settings: AdMobSettingsPayload) =
        runLockedAction("save_admob") {
            repo.saveAdMobSettings(settings)
                .onSuccess { _adminEvents.tryEmit("Ad mediation settings saved.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Save failed.") }
        }

    fun saveDiamondConfig(config: DiamondConfigPayload) =
        runLockedAction("save_diamond_config") {
            repo.saveDiamondConfig(config)
                .onSuccess { _adminEvents.tryEmit("Diamond currency settings saved.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Diamond save failed.") }
        }

    fun saveAdMobAppIdConfig(rawAppId: String) =
        runLockedAction("save_admob_app_id") {
            repo.saveAdMobAppIdConfig(rawAppId)
                .onSuccess { _adminEvents.tryEmit("AdMob App ID saved securely. Rebuild APK/AAB with ADMOB_APP_ID to apply to AndroidManifest.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "AdMob App ID save failed.") }
        }

    fun saveAdCooldownConfig(config: AdCooldownConfigPayload) =
        runLockedAction("save_ad_cooldowns") {
            repo.saveAdCooldownConfig(config)
                .onSuccess { _adminEvents.tryEmit("Tiered ad cooldown rules saved.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Cooldown save failed.") }
        }

    fun saveRevenueReport(entry: AdRevenueReportEntry, onDone: () -> Unit = {}) =
        runLockedAction("save_revenue_report") {
            analyticsRepo.saveRevenueReport(entry)
                .onSuccess {
                    _adminEvents.tryEmit("Reported eCPM & revenue saved.")
                    onDone()
                }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Failed to save revenue report.") }
        }

    fun deleteRevenueReport(reportId: String) =
        runLockedAction("delete_rev_$reportId") {
            analyticsRepo.deleteRevenueReport(reportId)
                .onSuccess { _adminEvents.tryEmit("Revenue report deleted.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Delete failed.") }
        }

    fun saveLudoSettings(settings: LudoSettingsPayload) =
        runLockedAction("save_ludo") {
            repo.saveLudoSettings(settings)
                .onSuccess { _adminEvents.tryEmit("Game rules & settings saved.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Save failed.") }
        }

    fun saveGameContests(payload: GameContestsPayload) =
        runLockedAction("save_contests") {
            repo.saveGameContests(payload)
                .onSuccess { _adminEvents.tryEmit("Game contests updated.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Contest save failed.") }
        }

    fun saveMiniGamesConfig(payload: MiniGamesConfigPayload) =
        runLockedAction("save_mini_games") {
            repo.saveMiniGamesConfig(payload)
                .onSuccess { _adminEvents.tryEmit("Game settings & ad controls saved.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Game settings save failed.") }
        }

    fun saveQuizConfig(payload: QuizConfigPayload) =
        runLockedAction("save_quiz") {
            repo.saveQuizConfig(payload)
                .onSuccess { _adminEvents.tryEmit("Quiz categories & questions saved.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Quiz save failed.") }
        }

    fun saveHtmlGame(game: HtmlGameConfig, onResult: (Result<Unit>) -> Unit = {}) =
        runLockedAction("save_html_${game.id.ifBlank { "new" }}") {
            val res = repo.saveHtmlGame(game)
            res.onSuccess { _adminEvents.tryEmit("HTML game saved: ${game.title.trim()}") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "HTML game save failed.") }
            onResult(res)
        }

    fun deleteHtmlGame(game: HtmlGameConfig) =
        runLockedAction("del_html_${game.id}") {
            repo.deleteHtmlGame(game.id, game.title)
                .onSuccess { _adminEvents.tryEmit("HTML game deleted.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Delete failed.") }
        }

    fun adjustGamePoints(userId: String, amountGp: Long, isCredit: Boolean, reason: String) =
        runLockedAction("gp_adj_$userId") {
            repo.adjustUserGamePoints(userId, amountGp, isCredit, reason)
                .onSuccess { _adminEvents.tryEmit("Game adjustment recorded & audited.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Update failed.") }
        }

    fun setUserRemoveAds(userId: String, unlocked: Boolean, reason: String) =
        runLockedAction("remove_ads_$userId") {
            repo.setUserRemoveAds(userId, unlocked, reason)
                .onSuccess { _adminEvents.tryEmit("Account ad flag updated.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Update failed.") }
        }

    fun saveAppConfig(config: AppConfigPayload) =
        runLockedAction("save_app_config") {
            repo.saveAppConfig(config)
                .onSuccess { _adminEvents.tryEmit("App configuration saved.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Save failed.") }
        }

    fun saveCmsConfig(config: CmsConfigPayload) =
        runLockedAction("save_cms") {
            repo.saveCmsConfig(config)
                .onSuccess { _adminEvents.tryEmit("User Panel CMS content saved.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "CMS save failed.") }
        }

    fun saveReferralSettings(settings: ReferralSettingsPayload) =
        runLockedAction("save_referral") {
            repo.saveReferralSettings(settings)
                .onSuccess { _adminEvents.tryEmit("Multi-level referral settings saved.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Save failed.") }
        }

    fun saveRemoveAdsSettings(settings: RemoveAdsSettingsPayload) =
        runLockedAction("save_remove_ads") {
            repo.saveRemoveAdsSettings(settings)
                .onSuccess { _adminEvents.tryEmit("Settings saved.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Save failed.") }
        }

    fun publishAnnouncement(title: String, body: String, priority: String, onDone: () -> Unit = {}) =
        runLockedAction("publish_announcement") {
            repo.publishAnnouncement(title, body, priority)
                .onSuccess {
                    _adminEvents.tryEmit("Announcement published to all users.")
                    onDone()
                }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Publish failed.") }
        }

    fun toggleAnnouncementActive(announcementId: String, active: Boolean) =
        runLockedAction("ann_toggle_$announcementId") {
            repo.toggleAnnouncementActive(announcementId, active)
                .onSuccess { _adminEvents.tryEmit(if (active) "Announcement activated." else "Announcement paused.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Update failed.") }
        }

    fun deleteAnnouncement(announcementId: String) =
        runLockedAction("ann_del_$announcementId") {
            repo.deleteAnnouncement(announcementId)
                .onSuccess { _adminEvents.tryEmit("Announcement deleted.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Delete failed.") }
        }

    fun replySupport(requestId: String, status: SupportStatus, reply: String, onDone: () -> Unit = {}) =
        runLockedAction("support_$requestId") {
            repo.replySupportRequest(requestId, status, reply)
                .onSuccess {
                    _adminEvents.tryEmit("Support ticket updated.")
                    onDone()
                }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Update failed.") }
        }

    fun grantAdminRole(uid: String, email: String, role: AdminRoleType) =
        runLockedAction("grant_admin_$uid") {
            repo.grantAdminRole(uid, email, role)
                .onSuccess { _adminEvents.tryEmit("Admin role granted to $email.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Role grant failed.") }
        }

    fun toggleAdminRoleActive(uid: String, active: Boolean) =
        runLockedAction("toggle_admin_$uid") {
            repo.toggleAdminRoleActive(uid, active)
                .onSuccess { _adminEvents.tryEmit(if (active) "Admin role activated." else "Admin role paused.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Role update failed.") }
        }

    fun saveCampaign(
        existingId: String?,
        title: String,
        description: String,
        externalUrl: String,
        active: Boolean,
        imageUrl: String = "",
        rewardInfo: String = "",
        startAtMillis: Long = 0L,
        endAtMillis: Long = 0L
    ) =
        runLockedAction("save_campaign_${existingId ?: "new"}") {
            repo.saveCampaign(existingId, title, description, externalUrl, active, imageUrl, rewardInfo, startAtMillis, endAtMillis)
                .onSuccess { _adminEvents.tryEmit(if (existingId == null) "Campaign created." else "Campaign updated.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Campaign error.") }
        }

    fun toggleCampaignActive(campaignId: String, active: Boolean) =
        runLockedAction("cmp_toggle_$campaignId") {
            repo.toggleCampaignActive(campaignId, active)
                .onSuccess { _adminEvents.tryEmit(if (active) "Campaign activated." else "Campaign paused.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Update failed.") }
        }

    fun deleteCampaign(campaignId: String) =
        runLockedAction("cmp_del_$campaignId") {
            repo.deleteCampaign(campaignId)
                .onSuccess { _adminEvents.tryEmit("Campaign deleted.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Delete failed.") }
        }

    fun moderateTask(taskId: String, action: String, rejectionReason: String = "") =
        runLockedAction("mod_task_$taskId") {
            repo.moderateTask(taskId, action, rejectionReason)
                .onSuccess { _adminEvents.tryEmit(it) }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Moderation failed.") }
        }

    fun closeTaskAndRefund(taskId: String, reason: String = "") =
        runLockedAction("close_task_$taskId") {
            repo.closeTaskAndRefund(taskId, reason)
                .onSuccess { _adminEvents.tryEmit(it) }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Close task failed.") }
        }

    fun saveChampion(req: com.example.data.remote.SaveChampionRequest) =
        runLockedAction("save_champ_${req.id.ifBlank { "new" }}") {
            repo.saveChampion(req)
                .onSuccess { _adminEvents.tryEmit(it) }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Save Champion failed.") }
        }

    fun toggleChampion(id: String, active: Boolean) =
        runLockedAction("toggle_champ_$id") {
            repo.toggleChampion(id, active)
                .onSuccess { _adminEvents.tryEmit(if (active) "Champion activated." else "Champion paused.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Toggle failed.") }
        }

    fun deleteChampion(id: String) =
        runLockedAction("del_champ_$id") {
            repo.deleteChampion(id)
                .onSuccess { _adminEvents.tryEmit("Champion deleted.") }
                .onFailure { _adminEvents.tryEmit(it.localizedMessage ?: "Delete failed.") }
        }
}
