package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AnalyticsManager
import com.example.core.PreferencesManager
import com.example.core.ThemePreference
import com.example.core.UiState
import com.example.core.UserPreferences
import com.example.core.isRetryableFirestoreError
import com.example.core.unwrapFirestoreError
import com.example.data.model.AdCooldownConfigPayload
import com.example.data.model.AdCooldownRecord
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.AdRewardRecord
import com.example.data.model.AdminRole
import com.example.data.model.Announcement
import com.example.data.model.AppConfigPayload
import com.example.data.model.AppSetting
import com.example.data.model.BcpWallet
import com.example.data.model.Campaign
import com.example.data.model.CheckinConfigPayload
import com.example.data.model.CmsConfigPayload
import com.example.data.model.DailyCheckinRecord
import com.example.data.model.DiamondConfigPayload
import com.example.data.model.DiamondLedgerEntry
import com.example.data.model.DiamondWallet
import com.example.data.model.EarningTask
import com.example.data.model.GameContestConfig
import com.example.data.model.GameContestsPayload
import com.example.data.model.LeaderboardEntry
import com.example.data.model.LeaderboardItem
import com.example.data.model.LeaderboardType
import com.example.data.model.LudoMatchRecord
import com.example.data.model.LudoMode
import com.example.data.model.LudoRoom
import com.example.data.model.LudoSettingsPayload
import com.example.data.model.LudoVisibility
import com.example.data.model.MiniGamesConfigPayload
import com.example.data.model.PaymentMethodRule
import com.example.data.model.QuizConfigPayload
import com.example.data.model.ReferralRecord
import com.example.data.model.ReferralSettingsPayload
import com.example.data.model.RewardConfig
import com.example.data.model.ScratchConfigPayload
import com.example.data.model.ScratchSession
import com.example.data.model.SpinSegment
import com.example.data.model.SpinSession
import com.example.data.model.SubmissionStatus
import com.example.data.model.SupportRequest
import com.example.data.model.TaskCategoriesConfigPayload
import com.example.data.model.TaskSubmission
import com.example.data.remote.TaskClaimResponse
import com.example.data.model.TransactionSource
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
import com.example.domain.AdCooldownPolicy
import com.example.domain.AdRewardFlowPolicy
import com.example.domain.AdminAccessPolicy
import com.example.domain.GamePointsPolicy
import com.example.domain.ReferralPolicy
import com.example.domain.RewardEngineLogic
import com.example.ludo.LudoEngine
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.Job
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

sealed interface AdRewardVerificationState {
    data object Idle : AdRewardVerificationState
    data object Verifying : AdRewardVerificationState
    data class Credited(
        val amountBcp: Long,
        val claimId: String,
        val amountDiamonds: Long = 0L
    ) : AdRewardVerificationState
    data class Incomplete(val reason: String) : AdRewardVerificationState
    data class Pending(
        val adUnitId: String,
        val claimId: String,
        val reason: String,
        val adNetwork: AdNetworkType = AdNetworkType.ADMOB,
        val pendingId: String = "",
        val attempt: Int = 0
    ) : AdRewardVerificationState
    data class Failed(
        val adUnitId: String,
        val claimId: String,
        val reason: String,
        val adNetwork: AdNetworkType = AdNetworkType.ADMOB
    ) : AdRewardVerificationState
}

data class LocalLudoState(
    val active: Boolean = false,
    val isPassAndPlay: Boolean = false,
    val contestId: String = "",
    val contestTitle: String = "",
    val matchSessionId: String = "",
    val entryFeeBcp: Long = 0L,
    val rewardBcp: Long = 0L,
    val winnerAdBonusBcp: Long = 0L,
    val winnerAdBonusClaimed: Boolean = false,
    val mode: LudoMode = LudoMode.TWO_PLAYER,
    val playerIds: List<String> = listOf("YOU", "BOT_1"),
    val playerNames: Map<String, String> = mapOf("YOU" to "You", "BOT_1" to "Emerald Bot"),
    val tokens: Map<String, List<Int>> = LudoEngine.createInitialTokens(listOf("YOU", "BOT_1")),
    val currentTurnIndex: Int = 0,
    val lastDiceValue: Int = 0,
    val awaitingMove: Boolean = false,
    val consecutiveSixes: Int = 0,
    val winnerId: String? = null,
    val statusLog: String = "Match ready. Roll dice to start!"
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

    private val _onlineWinClaimErrors = MutableStateFlow<Map<String, String>>(emptyMap())
    val onlineWinClaimErrors: StateFlow<Map<String, String>> = _onlineWinClaimErrors.asStateFlow()

    private val _serverClockOffsetMillis = MutableStateFlow(0L)
    val serverClockOffsetMillis: StateFlow<Long> = _serverClockOffsetMillis.asStateFlow()

    private val _unityS2sVerifiedOnServer = MutableStateFlow(false)
    val unityS2sVerifiedOnServer: StateFlow<Boolean> = _unityS2sVerifiedOnServer.asStateFlow()

    private val _metaSsvVerifiedOnServer = MutableStateFlow(false)
    val metaSsvVerifiedOnServer: StateFlow<Boolean> = _metaSsvVerifiedOnServer.asStateFlow()

    private var pendingAdPollJob: Job? = null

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

    val diamondWallet: StateFlow<DiamondWallet> =
        walletRepo.observeDiamondWallet(currentUserId)
            .retryTransientFirestore("diamondWallet")
            .catch { unwrapFirestoreError(it); emit(DiamondWallet(id = currentUserId, userId = currentUserId)) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), DiamondWallet(id = currentUserId, userId = currentUserId))

    val diamondLedger: StateFlow<List<DiamondLedgerEntry>> =
        walletRepo.observeDiamondLedger(currentUserId)
            .retryTransientFirestore("diamondLedger")
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val diamondConfig: StateFlow<DiamondConfigPayload> =
        walletRepo.observeDiamondConfig()
            .catch { unwrapFirestoreError(it); emit(DiamondConfigPayload()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), DiamondConfigPayload())

    val taskCategoriesConfig: StateFlow<TaskCategoriesConfigPayload> =
        earningRepo.observeTaskCategoriesConfig()
            .catch { unwrapFirestoreError(it); emit(TaskCategoriesConfigPayload().normalized()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), TaskCategoriesConfigPayload().normalized())

    data class LeaderboardTabState(
        val loading: Boolean = false,
        val loadingMore: Boolean = false,
        val entries: List<LeaderboardItem> = emptyList(),
        val currentUserEntry: LeaderboardItem? = null,
        val totalCount: Int = 0,
        val page: Int = 0,
        val hasMore: Boolean = false,
        val utcDateKey: String = "",
        val errorMessage: String? = null
    )

    private val _leaderboardStates = MutableStateFlow<Map<LeaderboardType, LeaderboardTabState>>(emptyMap())
    val leaderboardStates: StateFlow<Map<LeaderboardType, LeaderboardTabState>> = _leaderboardStates.asStateFlow()

    fun loadLeaderboard(type: LeaderboardType, refresh: Boolean = false, loadMore: Boolean = false) {
        val current = _leaderboardStates.value[type] ?: LeaderboardTabState()
        if (current.loading || current.loadingMore) return
        if (!refresh && !loadMore && current.entries.isNotEmpty()) return
        if (loadMore && !current.hasMore) return
        val targetPage = if (loadMore) (current.page + 1).coerceAtLeast(2) else 1

        _leaderboardStates.update { map ->
            map + (type to current.copy(
                loading = !loadMore,
                loadingMore = loadMore,
                errorMessage = null
            ))
        }
        viewModelScope.launch {
            earningRepo.fetchLeaderboard(type, page = targetPage, limit = 20)
                .onSuccess { resp ->
                    val mapped = resp.entries.map { dto ->
                        LeaderboardItem(
                            rank = dto.rank,
                            userId = dto.userId,
                            displayName = dto.displayName,
                            photoUrl = dto.photoUrl,
                            score = dto.score,
                            metricLabel = dto.metricLabel
                        )
                    }
                    val me = resp.currentUserEntry?.let { dto ->
                        LeaderboardItem(
                            rank = dto.rank,
                            userId = dto.userId,
                            displayName = dto.displayName,
                            photoUrl = dto.photoUrl,
                            score = dto.score,
                            metricLabel = dto.metricLabel
                        )
                    }
                    _leaderboardStates.update { map ->
                        val merged = if (loadMore) (current.entries + mapped).distinctBy { it.userId } else mapped
                        map + (type to LeaderboardTabState(
                            loading = false,
                            loadingMore = false,
                            entries = merged,
                            currentUserEntry = me,
                            totalCount = resp.totalCount,
                            page = resp.page,
                            hasMore = resp.hasMore,
                            utcDateKey = resp.utcDateKey,
                            errorMessage = null
                        ))
                    }
                }
                .onFailure { err ->
                    _leaderboardStates.update { map ->
                        map + (type to current.copy(
                            loading = false,
                            loadingMore = false,
                            errorMessage = err.localizedMessage ?: "Unable to load leaderboard."
                        ))
                    }
                }
        }
    }

    private val _creditedDiamondsByKey = MutableStateFlow<Map<String, Long>>(emptyMap())
    val creditedDiamondsByKey: StateFlow<Map<String, Long>> = _creditedDiamondsByKey.asStateFlow()

    private fun recordCreditedDiamonds(key: String, diamonds: Long) {
        if (key.isBlank()) return
        val clean = diamonds.coerceAtLeast(0L)
        _creditedDiamondsByKey.update { current ->
            val trimmed = if (current.size >= 60) {
                current.entries.drop(current.size - 59).associate { it.key to it.value }
            } else {
                current
            }
            trimmed + (key to clean)
        }
    }

    private suspend fun refreshWalletsAfterRewardCredit() {
        walletRepo.fetchWalletSnapshot(currentUserId, forceServer = true)
        walletRepo.fetchDiamondWalletSnapshot(currentUserId, forceServer = true)
        refreshWithdrawalQuota()
    }

    val rewardConfigs: StateFlow<Map<String, RewardConfig>> =
        earningRepo.observeRewardConfigs()
            .catch { unwrapFirestoreError(it); emit(emptyMap()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyMap())

    val adCooldownConfig: StateFlow<AdCooldownConfigPayload> =
        earningRepo.observeAdCooldownConfig()
            .catch { unwrapFirestoreError(it); emit(AdCooldownConfigPayload()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), AdCooldownConfigPayload())

    val adCooldowns: StateFlow<Map<String, AdCooldownRecord>> =
        earningRepo.observeAdCooldowns(currentUserId)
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

    val cmsConfig: StateFlow<CmsConfigPayload> =
        db.collection("app_settings").document("cms").snapshots()
            .map { snap ->
                val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                if (setting != null && setting.payloadJson.isNotBlank()) {
                    try { json.decodeFromString<CmsConfigPayload>(setting.payloadJson) } catch (_: Exception) { CmsConfigPayload() }
                } else CmsConfigPayload()
            }
            .catch { unwrapFirestoreError(it); emit(CmsConfigPayload()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), CmsConfigPayload())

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
            .catch {
                unwrapFirestoreError(it)
                _campaignsLoadError.value = it.localizedMessage ?: "Unable to load campaigns."
                emit(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val withdrawalSettings: StateFlow<WithdrawalSettingsPayload> =
        withdrawalRepo.observeWithdrawalSettings()
            .catch { unwrapFirestoreError(it); emit(WithdrawalSettingsPayload()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), WithdrawalSettingsPayload())

    val withdrawals: StateFlow<List<WithdrawalRequest>> =
        withdrawalRepo.observeUserWithdrawals(currentUserId)
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    private val _authoritativeQuotaUsage =
        MutableStateFlow<com.example.data.repository.WithdrawalDailyUsage?>(null)

    val todayWithdrawalDaily: StateFlow<com.example.data.repository.WithdrawalDailyUsage> =
        combine(
            withdrawalRepo.observeTodayWithdrawalDaily(currentUserId),
            _authoritativeQuotaUsage
        ) { observed, serverQuota ->
            if (serverQuota != null && serverQuota.dateKey >= observed.dateKey) {
                serverQuota
            } else {
                observed
            }
        }
            .catch { unwrapFirestoreError(it); emit(com.example.data.repository.WithdrawalDailyUsage()) }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_MS),
                com.example.data.repository.WithdrawalDailyUsage()
            )

    private val _withdrawalEligibility = MutableStateFlow<com.example.data.remote.WithdrawalEligibilityResponse?>(null)
    val withdrawalEligibility: StateFlow<com.example.data.remote.WithdrawalEligibilityResponse?> = _withdrawalEligibility.asStateFlow()

    private val _withdrawalEligibilityLoading = MutableStateFlow(false)
    val withdrawalEligibilityLoading: StateFlow<Boolean> = _withdrawalEligibilityLoading.asStateFlow()

    private val _withdrawalEligibilityError = MutableStateFlow<String?>(null)
    val withdrawalEligibilityError: StateFlow<String?> = _withdrawalEligibilityError.asStateFlow()

    private val _campaignsLoadError = MutableStateFlow<String?>(null)
    val campaignsLoadError: StateFlow<String?> = _campaignsLoadError.asStateFlow()

    data class PendingTaskClaim(
        val submissionId: String,
        val adNetwork: String,
        val claimId: String,
        val message: String
    )

    private val _pendingTaskClaims = MutableStateFlow<Map<String, PendingTaskClaim>>(emptyMap())
    val pendingTaskClaims: StateFlow<Map<String, PendingTaskClaim>> = _pendingTaskClaims.asStateFlow()

    private val _championsProgress = MutableStateFlow<List<com.example.data.model.ChampionProgressItem>>(emptyList())
    val championsProgress: StateFlow<List<com.example.data.model.ChampionProgressItem>> = _championsProgress.asStateFlow()

    private val _championsLoading = MutableStateFlow(false)
    val championsLoading: StateFlow<Boolean> = _championsLoading.asStateFlow()

    private val _championsError = MutableStateFlow<String?>(null)
    val championsError: StateFlow<String?> = _championsError.asStateFlow()

    fun refreshWithdrawalQuota() = viewModelScope.launch {
        _withdrawalEligibilityLoading.value = true
        _withdrawalEligibilityError.value = null
        try {
            withdrawalRepo.fetchWithdrawalQuota().onSuccess { q ->
                _authoritativeQuotaUsage.value = com.example.data.repository.WithdrawalDailyUsage(
                    dateKey = q.utcDateKey.ifBlank { com.example.data.repository.WithdrawalRepository.utcDateKeyNow() },
                    count = q.globalUsedCount.coerceAtLeast(0),
                    totalBcp = q.globalUsedBcp.coerceAtLeast(0L),
                    methodCounts = q.methodCounts,
                    methodBcp = q.methodBcp
                )
            }
            withdrawalRepo.fetchWithdrawalEligibility()
                .onSuccess { elig ->
                    _withdrawalEligibility.value = elig
                    _withdrawalEligibilityError.value = null
                }
                .onFailure { err ->
                    _withdrawalEligibilityError.value =
                        err.localizedMessage ?: "Could not verify withdrawal eligibility."
                }
        } finally {
            _withdrawalEligibilityLoading.value = false
        }
    }

    fun refreshChampions() = viewModelScope.launch {
        _championsLoading.value = true
        _championsError.value = null
        try {
            earningRepo.fetchChampionsProgress()
                .onSuccess { resp ->
                    _championsError.value = null
                    _championsProgress.value = resp.champions.map { dto ->
                        com.example.data.model.ChampionProgressItem(
                            id = dto.id,
                            name = dto.name,
                            description = dto.description,
                            imageUrl = dto.imageUrl,
                            requiredTaskBcp = dto.requiredTaskBcp,
                            requiredDiamonds = dto.requiredDiamonds,
                            bonusBcp = dto.bonusBcp,
                            startAtMillis = dto.startAtMillis,
                            endAtMillis = dto.endAtMillis,
                            active = dto.active,
                            claimFrequency = dto.claimFrequency,
                            eligibilityRuleNote = dto.eligibilityRuleNote,
                            periodKey = dto.periodKey,
                            alreadyClaimed = dto.alreadyClaimed,
                            eligible = dto.eligible,
                            reasons = dto.reasons,
                            eligibleTaskBcpEarned = dto.eligibleTaskBcpEarned,
                            heldDiamonds = dto.heldDiamonds
                        )
                    }
                }
                .onFailure { err ->
                    _championsError.value = err.localizedMessage ?: "Could not load Champions right now."
                }
        } finally {
            _championsLoading.value = false
        }
    }

    fun convertBcpToDiamond(amountBcp: Long, onResult: (Result<String>) -> Unit = {}) {
        val actionKey = "convert_bcp_diamond"
        if (_inFlightActions.value.contains(actionKey)) return
        _inFlightActions.update { it + actionKey }
        viewModelScope.launch {
            try {
                val idemKey = "conv_${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(8)}"
                earningRepo.convertBcpToDiamond(amountBcp, idemKey)
                    .onSuccess { resp ->
                        val msg = resp.message.ifBlank { "Converted ${resp.amountBcpDebited} BCP into ${resp.diamondsCredited} Diamonds." }
                        emitMessage(msg)
                        refreshChampions()
                        onResult(Result.success(msg))
                    }
                    .onFailure { err ->
                        val msg = err.localizedMessage ?: "Conversion failed."
                        emitMessage(msg)
                        onResult(Result.failure(err))
                    }
            } finally {
                _inFlightActions.update { it - actionKey }
            }
        }
    }

    fun claimChampionBonus(championId: String) {
        val actionKey = "claim_champ_$championId"
        if (_inFlightActions.value.contains(actionKey)) return
        _inFlightActions.update { it + actionKey }
        viewModelScope.launch {
            try {
                earningRepo.claimChampionBonus(championId)
                    .onSuccess { resp ->
                        emitMessage(resp.message.ifBlank { "Claimed +${resp.bonusBcp} BCP Champion bonus!" })
                        refreshChampions()
                    }
                    .onFailure { err ->
                        emitMessage(err.localizedMessage ?: "Could not claim Champion bonus.")
                    }
            } finally {
                _inFlightActions.update { it - actionKey }
            }
        }
    }

    val adMobSettings: StateFlow<AdMobSettingsPayload> =
        db.collection("app_settings").document("admob").snapshots()
            .map { snap ->
                val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val decoded = if (setting != null && setting.payloadJson.isNotBlank()) {
                    try {
                        json.decodeFromString<AdMobSettingsPayload>(setting.payloadJson)
                    } catch (e: Exception) {
                        android.util.Log.w("MainViewModel", "Failed to decode app_settings/admob JSON (${e::class.simpleName}); using defaults")
                        AdMobSettingsPayload()
                    }
                } else AdMobSettingsPayload()
                decoded.withProductionAdDefaults()
            }
            .catch { unwrapFirestoreError(it); emit(AdMobSettingsPayload()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), AdMobSettingsPayload())

    val miniGamesConfig: StateFlow<MiniGamesConfigPayload> =
        earningRepo.observeMiniGamesConfig()
            .catch { unwrapFirestoreError(it); emit(MiniGamesConfigPayload()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), MiniGamesConfigPayload())

    val quizConfig: StateFlow<QuizConfigPayload> =
        earningRepo.observeQuizConfig()
            .catch { unwrapFirestoreError(it); emit(QuizConfigPayload()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), QuizConfigPayload())

    val htmlGames: StateFlow<List<com.example.data.model.HtmlGameConfig>> =
        earningRepo.observeHtmlGames()
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val ludoSettings: StateFlow<LudoSettingsPayload> =
        ludoRepo.observeLudoSettings()
            .catch { unwrapFirestoreError(it); emit(LudoSettingsPayload()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), LudoSettingsPayload())

    val gameContests: StateFlow<GameContestsPayload> =
        ludoRepo.observeGameContests()
            .catch { unwrapFirestoreError(it); emit(GameContestsPayload()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), GameContestsPayload())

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

    val myReferrals: StateFlow<List<ReferralRecord>> =
        authRepo.observeMyReferrals(currentUserId)
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    val myReferralPayouts: StateFlow<List<ReferralRecord>> =
        authRepo.observeMyReferralPayouts(currentUserId)
            .catch { unwrapFirestoreError(it); emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), emptyList())

    init {
        viewModelScope.launch {
            preferencesManager.recordFirstAppSeenIfNeeded()
        }
        viewModelScope.launch {
            runCatching { db.enableNetwork().await() }
            authRepo.ensureUserInitialized()
                .onSuccess { outcome ->
                    if (outcome.isNewUser) {
                        preferencesManager.markNewUserForPendingReferral(currentUserId)
                    }
                }
                .onFailure { _toastEvents.tryEmit("Profile sync warning: ${it.localizedMessage}") }
            _serverClockOffsetMillis.value = earningRepo.fetchServerClockOffsetMillis()
            val ssvStatus = earningRepo.fetchAdVerificationStatus()
            _unityS2sVerifiedOnServer.value = ssvStatus.unity
            _metaSsvVerifiedOnServer.value = ssvStatus.meta
            refreshWithdrawalQuota()
            try {
                val token = FirebaseMessaging.getInstance().token.await()
                if (!token.isNullOrBlank()) authRepo.syncFcmToken(currentUserId, token)
            } catch (e: Exception) {
                Log.d(TAG, "FCM token registration deferred: ${e.message}")
            }
        }
        viewModelScope.launch {
            combine(
                userPreferences,
                userProfile,
                appConfig,
                referralSettings
            ) { prefs, profileState, cfg, refCfg ->
                Pair(Pair(prefs, profileState), Pair(cfg, refCfg))
            }.collect { (first, second) ->
                val (prefs, profileState) = first
                val (cfg, refCfg) = second
                if (prefs.pendingReferralProcessed || prefs.pendingReferralCode.isBlank()) return@collect
                val profile = (profileState as? UiState.Success)?.data ?: return@collect
                if (prefs.pendingReferralEligibleUid != currentUserId) {
                    // Only newly created accounts matching this UID may auto-claim Play Install Referrer.
                    return@collect
                }
                val code = ReferralPolicy.normalizeCode(prefs.pendingReferralCode)
                if (!ReferralPolicy.isValidCode(code)) {
                    preferencesManager.markPendingReferralProcessed()
                    return@collect
                }
                if (!profile.referredBy.isBlank()) {
                    preferencesManager.markPendingReferralProcessed()
                    return@collect
                }
                if (code == ReferralPolicy.normalizeCode(profile.referralCode)) {
                    preferencesManager.markPendingReferralProcessed()
                    emitMessage("Self-referral is blocked.")
                    return@collect
                }
                if (!cfg.referralsEnabled || !refCfg.enabled) {
                    // Keep pending code until admin re-enables the referral program.
                    return@collect
                }
                if (!acquireActionLock("auto_install_referrer")) return@collect
                try {
                    val freshAppCfg = try {
                        val snap = db.collection("app_settings").document("app_config").get().await()
                        val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        if (setting != null && setting.payloadJson.isNotBlank()) {
                            try { json.decodeFromString<AppConfigPayload>(setting.payloadJson) } catch (_: Exception) { cfg }
                        } else cfg
                    } catch (e: Exception) {
                        if (ReferralPolicy.isTransientInstallReferrerFailure(e)) {
                            Log.w(TAG, "Deferred install referrer config fetch: ${e.message}")
                            return@collect
                        }
                        cfg
                    }
                    val freshRefCfg = try {
                        val snap = db.collection("app_settings").document("referral").get().await()
                        val setting = snap.toObject(AppSetting::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        if (setting != null && setting.payloadJson.isNotBlank()) {
                            try { json.decodeFromString<ReferralSettingsPayload>(setting.payloadJson) } catch (_: Exception) { refCfg }
                        } else refCfg
                    } catch (e: Exception) {
                        if (ReferralPolicy.isTransientInstallReferrerFailure(e)) {
                            Log.w(TAG, "Deferred install referrer settings fetch: ${e.message}")
                            return@collect
                        }
                        refCfg
                    }
                    if (!freshAppCfg.referralsEnabled || !freshRefCfg.enabled) {
                        return@collect
                    }
                    val name = profile.displayName.ifBlank { auth.currentUser?.displayName ?: "Student" }
                    authRepo.redeemReferralCode(currentUserId, code, name, freshRefCfg)
                        .onSuccess { rec ->
                            preferencesManager.markPendingReferralProcessed()
                            walletRepo.fetchWalletSnapshot(currentUserId)
                            AnalyticsManager.logReferralEvent(AnalyticsManager.EVENT_REFERRAL_REGISTERED, "install_referrer")
                            if (rec.refereeRewardBcp > 0L) {
                                AnalyticsManager.logReferralEvent(AnalyticsManager.EVENT_REFERRAL_REWARD_CREDITED, "referee_bonus")
                            }
                            emitMessage("Invite code applied! +${rec.refereeRewardBcp} BCP Points credited.")
                        }
                        .onFailure { err ->
                            if (ReferralPolicy.isTransientInstallReferrerFailure(err)) {
                                Log.w(TAG, "Deferred install referrer retry due to transient failure: ${err.message}")
                            } else {
                                preferencesManager.markPendingReferralProcessed()
                                Log.w(TAG, "Install referrer rejected terminally: ${err.message}")
                            }
                        }
                } finally {
                    releaseActionLock("auto_install_referrer")
                }
            }
        }
        viewModelScope.launch {
            combine(myReferrals, myReferralPayouts) { direct, payouts -> direct to payouts }
                .collect { (direct, payouts) ->
                    val hasPending = direct.any { it.status == "PENDING_REFERRER_CLAIM" } ||
                        payouts.any { it.status == "PENDING_REFERRER_CLAIM" }
                    if (hasPending && acquireActionLock("claim_referrals")) {
                        try {
                            authRepo.claimPendingReferrerRewards(currentUserId, direct, payouts)
                                .onSuccess { credited ->
                                    if (credited > 0L) {
                                        walletRepo.fetchWalletSnapshot(currentUserId)
                                        AnalyticsManager.logReferralEvent(AnalyticsManager.EVENT_REFERRAL_REWARD_CREDITED, "referrer_bonus")
                                        emitMessage("Invite reward settled! +$credited BCP Points credited.")
                                    }
                                }
                        } finally {
                            releaseActionLock("claim_referrals")
                        }
                    }
                }
        }
    }

    private fun <T> Flow<T>.retryTransientFirestore(label: String): Flow<T> =
        this.retryWhen { cause, attempt ->
            val root = unwrapFirestoreError(cause)
            if (isRetryableFirestoreError(root) && attempt < 4L) {
                val backoffMs = minOf(8_000L, 1_000L * (attempt + 1L))
                Log.w(TAG, "Transient offline error observing $label (attempt ${attempt + 1}), retrying in ${backoffMs}ms", root)
                runCatching { db.enableNetwork() }
                delay(backoffMs)
                true
            } else {
                false
            }
        }

    private fun <T> Flow<T>.toUiState(label: String): StateFlow<UiState<T>> =
        this.retryTransientFirestore(label)
            .map<T, UiState<T>> { UiState.Success(it) }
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

    fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        .format(Date(System.currentTimeMillis() + _serverClockOffsetMillis.value))

    fun remainingCooldownSeconds(featureKey: String, nowLocalMillis: Long = System.currentTimeMillis()): Long {
        val record = adCooldowns.value[featureKey] ?: return 0L
        val enabled = when (featureKey) {
            "scratch" -> adCooldownConfig.value.scratchCooldownEnabled
            "spin" -> adCooldownConfig.value.spinCooldownEnabled
            "watch_ad" -> adCooldownConfig.value.watchAdCooldownEnabled
            else -> false
        }
        if (!enabled) return 0L
        val remMs = AdCooldownPolicy.remainingCooldownMillis(
            cooldownUntilMillis = record.cooldownUntilMillis,
            serverNowMillis = nowLocalMillis + _serverClockOffsetMillis.value
        )
        return (remMs + 999L) / 1000L
    }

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

    fun deleteAccount(reason: String, onDone: (Result<String>) -> Unit) = viewModelScope.launch {
        if (!acquireActionLock("delete_account")) return@launch
        try {
            val result = authRepo.requestAccountDeletion(currentUserId, reason)
            result.onSuccess { msg -> emitMessage(msg) }
                .onFailure { err -> emitMessage(err.localizedMessage ?: "Account deletion failed.") }
            onDone(result)
        } finally {
            releaseActionLock("delete_account")
        }
    }

    // --- REFERRAL ---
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
                    AnalyticsManager.logReferralEvent(AnalyticsManager.EVENT_REFERRAL_REGISTERED, "manual_code")
                    if (rec.refereeRewardBcp > 0L) {
                        AnalyticsManager.logReferralEvent(AnalyticsManager.EVENT_REFERRAL_REWARD_CREDITED, "referee_bonus")
                    }
                    emitMessage("Invite code applied! +${rec.refereeRewardBcp} BCP Points credited.")
                    onDone()
                }
                .onFailure { emitMessage(it.localizedMessage ?: "Could not apply referral code.") }
        } finally {
            releaseActionLock("redeem_referral")
        }
    }

    // --- EARNING ---
    fun claimDailyCheckin(
        verifiedAdClaimId: String? = null,
        adNetwork: AdNetworkType = AdNetworkType.ADMOB,
        onResult: (Result<DailyCheckinRecord>) -> Unit = {}
    ) = viewModelScope.launch {
        if (verifiedAdClaimId.isNullOrBlank() && !appConfig.value.checkinEnabled) {
            val err = IllegalStateException("Daily check-in is temporarily disabled.")
            emitMessage(err.message!!)
            onResult(Result.failure(err))
            return@launch
        }
        if (!acquireActionLock("checkin")) return@launch
        try {
            var creditedDiamonds = 0L
            val res = earningRepo.claimDailyCheckin(
                userId = currentUserId,
                config = rewardConfigs.value["daily_checkin"],
                pastCheckins = checkins.value,
                verifiedAdClaimId = verifiedAdClaimId,
                serverClockOffsetMillis = _serverClockOffsetMillis.value,
                adNetwork = adNetwork,
                onDiamondCredited = { diamonds, _ -> creditedDiamonds = diamonds }
            )
            res.onSuccess {
                recordCreditedDiamonds("checkin_${it.dateKey}", creditedDiamonds)
                refreshWalletsAfterRewardCredit()
                emitMessage(
                    AdRewardFlowPolicy.formatDualCreditMessage(
                        "Reward Successful!",
                        it.rewardBcp,
                        creditedDiamonds
                    )
                )
            }.onFailure { emitMessage(it.localizedMessage ?: "Check-in failed.") }
            onResult(res)
        } finally {
            releaseActionLock("checkin")
        }
    }

    fun previewScratchRewardBcp(): Long {
        val today = todayKey()
        val count = scratchSessions.value.count { it.dateKey == today }
        val adNumber = count + 1L
        val cfg = parseScratchConfig()
        val basePicked = RewardEngineLogic.selectScratchPrize(cfg, java.security.SecureRandom().nextDouble()).coerceIn(0L, 1000L)
        return AdCooldownPolicy.rewardBcpForAdNumber(
            adNumber = adNumber,
            tiers = adCooldownConfig.value.scratchTiers,
            fallbackRewardBcp = basePicked
        ).coerceIn(0L, 1000L)
    }

    fun previewSpinOutcome(): Pair<Int, Long> {
        val today = todayKey()
        val count = spinSessions.value.count { it.dateKey == today }
        val adNumber = count + 1L
        val segments = parseSpinSegments()
        val selection = com.example.domain.SpinWheelPolicy.selectWeightedSegment(segments, java.security.SecureRandom().nextDouble())
        val reward = AdCooldownPolicy.rewardBcpForAdNumber(
            adNumber = adNumber,
            tiers = adCooldownConfig.value.spinTiers,
            fallbackRewardBcp = selection.segment.rewardBcp
        ).coerceIn(0L, 1000L)
        return selection.enabledIndex to reward
    }

    fun playScratchCard(
        verifiedAdClaimId: String? = null,
        clientRoundId: String? = null,
        fixedRewardBcp: Long? = null,
        onResult: (Result<ScratchSession>) -> Unit,
        adNetwork: AdNetworkType = AdNetworkType.ADMOB
    ) = viewModelScope.launch {
        if (verifiedAdClaimId.isNullOrBlank() && !appConfig.value.scratchEnabled) {
            val err = IllegalStateException("Scratch Card is temporarily disabled.")
            emitMessage(err.message!!)
            onResult(Result.failure(err))
            return@launch
        }
        val lockKey = if (!clientRoundId.isNullOrBlank()) "scratch_$clientRoundId" else "scratch"
        if (!acquireActionLock(lockKey)) return@launch
        try {
            val today = todayKey()
            val count = scratchSessions.value.count { it.dateKey == today }
            var creditedDiamonds = 0L
            val res = earningRepo.playScratchCard(
                userId = currentUserId,
                config = rewardConfigs.value["scratch_card"],
                todayCount = count,
                totalCount = scratchSessions.value.size,
                verifiedAdClaimId = verifiedAdClaimId,
                clientRoundId = clientRoundId,
                fixedRewardBcp = fixedRewardBcp,
                cooldownConfig = adCooldownConfig.value,
                currentScratchCooldown = adCooldowns.value["scratch"],
                serverClockOffsetMillis = _serverClockOffsetMillis.value,
                adNetwork = adNetwork,
                onDiamondCredited = { diamonds, _ -> creditedDiamonds = diamonds }
            )
            res.onSuccess {
                if (!clientRoundId.isNullOrBlank()) {
                    recordCreditedDiamonds("scratch_$clientRoundId", creditedDiamonds)
                }
                refreshWalletsAfterRewardCredit()
                emitMessage(
                    AdRewardFlowPolicy.formatDualCreditMessage(
                        "Reward Successful!",
                        it.rewardBcp,
                        creditedDiamonds
                    )
                )
            }.onFailure { emitMessage(it.localizedMessage ?: "Scratch failed.") }
            onResult(res)
        } finally {
            releaseActionLock(lockKey)
        }
    }

    fun playSpinWheel(
        verifiedAdClaimId: String? = null,
        preferredSegmentIndex: Int? = null,
        clientRoundId: String? = null,
        fixedRewardBcp: Long? = null,
        onResult: (Result<SpinSession>) -> Unit,
        adNetwork: AdNetworkType = AdNetworkType.ADMOB
    ) = viewModelScope.launch {
        if (verifiedAdClaimId.isNullOrBlank() && !appConfig.value.spinEnabled) {
            val err = IllegalStateException("Spin Wheel is temporarily disabled.")
            emitMessage(err.message!!)
            onResult(Result.failure(err))
            return@launch
        }
        val lockKey = if (!clientRoundId.isNullOrBlank()) "spin_$clientRoundId" else "spin"
        if (!acquireActionLock(lockKey)) return@launch
        try {
            val today = todayKey()
            val count = spinSessions.value.count { it.dateKey == today }
            var creditedDiamonds = 0L
            val res = earningRepo.playSpinWheel(
                userId = currentUserId,
                config = rewardConfigs.value["spin_wheel"],
                todayCount = count,
                totalCount = spinSessions.value.size,
                verifiedAdClaimId = verifiedAdClaimId,
                preferredSegmentIndex = preferredSegmentIndex,
                clientRoundId = clientRoundId,
                fixedRewardBcp = fixedRewardBcp,
                cooldownConfig = adCooldownConfig.value,
                currentSpinCooldown = adCooldowns.value["spin"],
                serverClockOffsetMillis = _serverClockOffsetMillis.value,
                adNetwork = adNetwork,
                onDiamondCredited = { diamonds, _ -> creditedDiamonds = diamonds }
            )
            res.onSuccess {
                if (!clientRoundId.isNullOrBlank()) {
                    recordCreditedDiamonds("spin_$clientRoundId", creditedDiamonds)
                }
                refreshWalletsAfterRewardCredit()
                emitMessage(
                    AdRewardFlowPolicy.formatDualCreditMessage(
                        "Reward Successful!",
                        it.rewardBcp,
                        creditedDiamonds
                    )
                )
            }.onFailure { emitMessage(it.localizedMessage ?: "Spin failed.") }
            onResult(res)
        } finally {
            releaseActionLock(lockKey)
        }
    }

    fun claimMiniGameReward(
        gameKey: String,
        sessionId: String,
        verifiedAdClaimId: String?,
        onResult: (Result<Long>) -> Unit,
        adNetwork: AdNetworkType = AdNetworkType.ADMOB
    ) = viewModelScope.launch {
        if (verifiedAdClaimId.isNullOrBlank() && !appConfig.value.ludoEnabled) {
            val err = IllegalStateException("Game section is currently disabled by Admin.")
            emitMessage(err.message!!)
            onResult(Result.failure(err))
            return@launch
        }
        val rule = if (gameKey.startsWith("html_")) {
            val htmlId = gameKey.removePrefix("html_")
            htmlGames.value.firstOrNull { it.id == htmlId }?.toMiniGameRule()
                ?: miniGamesConfig.value.ruleFor(gameKey)
        } else {
            miniGamesConfig.value.ruleFor(gameKey)
        }
        val lockKey = "mg_${gameKey}_$sessionId"
        if (!acquireActionLock(lockKey)) return@launch
        try {
            var creditedDiamonds = 0L
            val res = earningRepo.claimMiniGameReward(
                userId = currentUserId,
                rule = rule,
                sessionId = sessionId,
                verifiedAdClaimId = verifiedAdClaimId,
                adNetwork = adNetwork,
                onDiamondCredited = { diamonds, _ -> creditedDiamonds = diamonds }
            )
            res.onSuccess { credited ->
                recordCreditedDiamonds("mg_${gameKey}_$sessionId", creditedDiamonds)
                refreshWalletsAfterRewardCredit()
                if (credited > 0L || creditedDiamonds > 0L) {
                    emitMessage(
                        AdRewardFlowPolicy.formatDualCreditMessage(
                            "Reward Successful!",
                            credited,
                            creditedDiamonds
                        )
                    )
                }
            }.onFailure { emitMessage(it.localizedMessage ?: "Reward claim failed.") }
            onResult(res)
        } finally {
            releaseActionLock(lockKey)
        }
    }

    fun claimQuizQuestionReward(
        questionId: String,
        attemptId: String,
        isCorrect: Boolean,
        verifiedAdClaimId: String?,
        onResult: (Result<Long>) -> Unit,
        selectedOptionIndex: Int? = null,
        adNetwork: AdNetworkType = AdNetworkType.ADMOB
    ) = viewModelScope.launch {
        val rule = miniGamesConfig.value.ruleFor(com.example.data.model.MiniGameKeys.QUIZ)
        val lockKey = "qz_${questionId}_$attemptId"
        if (!acquireActionLock(lockKey)) return@launch
        try {
            var creditedDiamonds = 0L
            val res = earningRepo.claimQuizQuestionReward(
                userId = currentUserId,
                questionId = questionId,
                attemptId = attemptId,
                isCorrect = isCorrect,
                rule = rule,
                verifiedAdClaimId = verifiedAdClaimId,
                selectedOptionIndex = selectedOptionIndex,
                adNetwork = adNetwork,
                onDiamondCredited = { diamonds, _ -> creditedDiamonds = diamonds }
            )
            res.onSuccess { credited ->
                if (credited > 0L) {
                    recordCreditedDiamonds("qz_${questionId}_$attemptId", creditedDiamonds)
                    refreshWalletsAfterRewardCredit()
                    emitMessage(
                        AdRewardFlowPolicy.formatDualCreditMessage(
                            "Reward Successful!",
                            credited,
                            creditedDiamonds
                        )
                    )
                } else {
                    emitMessage("Quiz reward could not be credited (0 BCP returned).")
                }
            }.onFailure { emitMessage(it.localizedMessage ?: "Quiz reward claim failed.") }
            onResult(res)
        } finally {
            releaseActionLock(lockKey)
        }
    }

    fun onAdDismissedWithoutReward() {
        _adVerificationState.value = AdRewardVerificationState.Incomplete(
            "Ad closed early — watch the complete video to earn BCP Points."
        )
        emitMessage("Ad skipped or closed early. No BCP Points credited.")
    }

    fun onAdFailedToShow(reason: String) {
        _adVerificationState.value = AdRewardVerificationState.Incomplete(reason)
        emitMessage(reason)
    }

    fun resetAdVerificationState() {
        _adVerificationState.value = AdRewardVerificationState.Idle
    }

    fun recordAdMobReward(
        adUnitId: String,
        claimId: String,
        adNetwork: AdNetworkType = AdNetworkType.ADMOB,
        attempt: Int = 0,
        onVerificationEvent: ((AdNetworkType, String, String) -> Unit)? = null
    ): Job = viewModelScope.launch {
        // Never abort an already-earned reward if Admin toggled adsEnabled off during playback.
        if (attempt == 0) {
            pendingAdPollJob?.cancel()
            pendingAdPollJob = null
        }
        if (!acquireActionLock("ad_reward")) return@launch
        _adVerificationState.value = AdRewardVerificationState.Verifying
        try {
            val cfg = adMobSettings.value
            val today = todayKey()
            val watchAdRecords = adRewards.value.filter { it.featureKey.isBlank() || it.featureKey == "watch_ad" }
            val count = watchAdRecords.count { it.dateKey == today }
            var creditedDiamonds = 0L
            earningRepo.recordAdMobReward(
                userId = currentUserId,
                adUnitId = adUnitId,
                claimId = claimId,
                rewardBcp = cfg.rewardBcpPerAd,
                dailyLimit = cfg.dailyAdLimit,
                todayCount = count,
                perUserTotalLimit = cfg.perUserTotalAdLimit,
                totalCount = watchAdRecords.size,
                adNetwork = adNetwork,
                featureKey = "watch_ad",
                cooldownConfig = adCooldownConfig.value,
                currentWatchCooldown = adCooldowns.value["watch_ad"],
                serverClockOffsetMillis = _serverClockOffsetMillis.value,
                onDiamondCredited = { diamonds, _ -> creditedDiamonds = diamonds }
            ).onSuccess {
                pendingAdPollJob?.cancel()
                pendingAdPollJob = null
                recordCreditedDiamonds("watch_ad_${it.idempotencyKey}", creditedDiamonds)
                refreshWalletsAfterRewardCredit()
                _adVerificationState.value = AdRewardVerificationState.Credited(
                    amountBcp = it.rewardBcp,
                    claimId = it.idempotencyKey,
                    amountDiamonds = creditedDiamonds
                )
                val verifiedText = AdRewardFlowPolicy.formatDualCreditMessage(
                    "Reward Successful!",
                    it.rewardBcp,
                    creditedDiamonds
                )
                onVerificationEvent?.invoke(adNetwork, "VERIFIED", verifiedText)
                emitMessage(verifiedText)
                // If BCP succeeded but Diamonds returned 0 (e.g. transient Firestore outage),
                // quietly reconcile once using the same claimId so Diamonds recover automatically.
                if (creditedDiamonds <= 0L && it.idempotencyKey.isNotBlank()) {
                    val settledBcp = it.rewardBcp
                    val settledKey = it.idempotencyKey
                    viewModelScope.launch {
                        delay(4_000L)
                        var recoveredDiamonds = 0L
                        earningRepo.recordAdMobReward(
                            userId = currentUserId,
                            adUnitId = adUnitId,
                            claimId = settledKey,
                            rewardBcp = settledBcp,
                            dailyLimit = cfg.dailyAdLimit,
                            todayCount = count,
                            perUserTotalLimit = cfg.perUserTotalAdLimit,
                            totalCount = watchAdRecords.size,
                            adNetwork = adNetwork,
                            featureKey = "watch_ad",
                            cooldownConfig = adCooldownConfig.value,
                            currentWatchCooldown = null,
                            serverClockOffsetMillis = _serverClockOffsetMillis.value,
                            onDiamondCredited = { diamonds, _ -> recoveredDiamonds = diamonds }
                        ).onSuccess {
                            if (recoveredDiamonds > 0L) {
                                recordCreditedDiamonds("watch_ad_$settledKey", recoveredDiamonds)
                                refreshWalletsAfterRewardCredit()
                                _adVerificationState.value = AdRewardVerificationState.Credited(
                                    amountBcp = settledBcp,
                                    claimId = settledKey,
                                    amountDiamonds = recoveredDiamonds
                                )
                            }
                        }
                    }
                }
            }.onFailure { err ->
                if (err is EarningRepository.AdRewardVerificationPendingException) {
                    val msg = err.message.ifBlank {
                        "Waiting for ${adNetwork.name} server verification before crediting BCP Points."
                    }
                    _adVerificationState.value = AdRewardVerificationState.Pending(
                        adUnitId = adUnitId,
                        claimId = claimId,
                        reason = msg,
                        adNetwork = adNetwork,
                        pendingId = err.pendingId,
                        attempt = attempt
                    )
                    onVerificationEvent?.invoke(adNetwork, "PENDING", msg)
                    val nextDelay = AdRewardFlowPolicy.pendingSsvRetryDelayMs(attempt)
                    if (nextDelay != null) {
                        pendingAdPollJob?.cancel()
                        pendingAdPollJob = viewModelScope.launch {
                            delay(nextDelay)
                            val cur = _adVerificationState.value
                            if (cur is AdRewardVerificationState.Pending && cur.claimId == claimId) {
                                recordAdMobReward(
                                    adUnitId = adUnitId,
                                    claimId = claimId,
                                    adNetwork = adNetwork,
                                    attempt = attempt + 1,
                                    onVerificationEvent = onVerificationEvent
                                )
                            }
                        }
                    } else if (attempt == 0) {
                        emitMessage(msg)
                    }
                } else {
                    pendingAdPollJob?.cancel()
                    pendingAdPollJob = null
                    val msg = err.localizedMessage ?: "Could not verify ad reward."
                    _adVerificationState.value = AdRewardVerificationState.Failed(adUnitId, claimId, msg, adNetwork)
                    onVerificationEvent?.invoke(adNetwork, "FAILED", msg)
                    emitMessage(msg)
                }
            }
        } finally {
            releaseActionLock("ad_reward")
        }
    }

    fun retryPendingAdRewardVerification() {
        when (val current = _adVerificationState.value) {
            is AdRewardVerificationState.Failed -> {
                recordAdMobReward(current.adUnitId, current.claimId, current.adNetwork)
            }
            is AdRewardVerificationState.Pending -> {
                pendingAdPollJob?.cancel()
                pendingAdPollJob = null
                recordAdMobReward(current.adUnitId, current.claimId, current.adNetwork, attempt = current.attempt + 1)
            }
            else -> Unit
        }
    }

    fun parseCheckinConfig(): CheckinConfigPayload {
        val cfg = rewardConfigs.value["daily_checkin"]
        return RewardEngineLogic.parseCheckinConfig(
            optionsJson = cfg?.optionsJson,
            fallbackBase = cfg?.baseRewardBcp ?: 20L,
            fallbackBonus = cfg?.streakBonusBcp ?: 5L,
            fallbackBudget = cfg?.dailyBudgetBcp ?: 1000L,
            json = json
        )
    }

    fun parseScratchConfig(): ScratchConfigPayload =
        earningRepo.parseScratchConfig(rewardConfigs.value["scratch_card"]?.optionsJson)

    fun parseScratchOptions(): List<Long> =
        earningRepo.parseScratchOptions(rewardConfigs.value["scratch_card"]?.optionsJson)

    fun parseSpinSegments(): List<SpinSegment> =
        earningRepo.parseEnabledSpinSegments(rewardConfigs.value["spin_wheel"]?.optionsJson)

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
                .onSuccess { status ->
                    if (status == SubmissionStatus.APPROVED || status == SubmissionStatus.CLAIMED) {
                        walletRepo.fetchWalletSnapshot(currentUserId)
                        emitMessage("Task verified! +${task.rewardBcp} BCP Points credited!")
                    } else {
                        emitMessage("Task submitted for admin review!")
                    }
                    onDone()
                }
                .onFailure { emitMessage(it.localizedMessage ?: "Submission failed.") }
        } finally {
            releaseActionLock("task_${task.id}")
        }
    }

    fun claimApprovedTaskReward(
        submission: TaskSubmission,
        adNetwork: String,
        verifiedAdClaimId: String,
        onDone: () -> Unit = {},
        onFinished: () -> Unit = {}
    ) = viewModelScope.launch {
        val lockKey = "task_claim_${submission.id}"
        if (!acquireActionLock(lockKey)) {
            onFinished()
            return@launch
        }
        try {
            var creditedDiamonds = 0L
            earningRepo.claimApprovedTaskReward(
                userId = currentUserId,
                submission = submission,
                verifiedAdClaimId = verifiedAdClaimId,
                adNetwork = adNetwork,
                allowUnityS2s = _unityS2sVerifiedOnServer.value,
                onDiamondCredited = { diamonds, _ -> creditedDiamonds = diamonds }
            ).onSuccess { credited ->
                _pendingTaskClaims.update { it - submission.id }
                recordCreditedDiamonds("task_${submission.id}", creditedDiamonds)
                refreshWalletsAfterRewardCredit()
                emitMessage(
                    AdRewardFlowPolicy.formatDualCreditMessage(
                        "Reward Successful!",
                        credited,
                        creditedDiamonds
                    )
                )
                onDone()
            }.onFailure { err ->
                if (err is com.example.data.repository.EarningRepository.AdRewardVerificationPendingException) {
                    val pendingMsg = err.localizedMessage
                        ?: "Ad verification is still processing. Tap Verify Again shortly."
                    _pendingTaskClaims.update {
                        it + (submission.id to PendingTaskClaim(
                            submissionId = submission.id,
                            adNetwork = adNetwork,
                            claimId = verifiedAdClaimId,
                            message = pendingMsg
                        ))
                    }
                    emitMessage(pendingMsg)
                } else {
                    emitMessage(err.localizedMessage ?: "Could not claim task reward. Please retry.")
                }
            }
        } finally {
            releaseActionLock(lockKey)
            onFinished()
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
            val res = withdrawalRepo.requestWithdrawal(currentUserId, withdrawalSettings.value, methodRule, amountBcp, paymentDetails)
            res.onSuccess {
                preferencesManager.setWithdrawalReviewPriority(true)
                refreshWithdrawalQuota()
                emitMessage("Withdrawal request submitted (${it.amountBcp} BCP reserved).")
                onDone()
            }.onFailure {
                refreshWithdrawalQuota()
                emitMessage(it.localizedMessage ?: "Withdrawal request failed.")
            }
        } finally {
            releaseActionLock("withdraw")
        }
    }

    fun cancelWithdrawal(request: WithdrawalRequest) = viewModelScope.launch {
        val lockKey = "cancel_wd_${request.id}"
        if (!acquireActionLock(lockKey)) return@launch
        try {
            withdrawalRepo.cancelWithdrawal(currentUserId, request)
                .onSuccess {
                    refreshWithdrawalQuota()
                    emitMessage("Withdrawal cancelled and ${request.amountBcp} BCP returned.")
                }
                .onFailure { emitMessage(it.localizedMessage ?: "Cannot cancel withdrawal.") }
        } finally {
            releaseActionLock(lockKey)
        }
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
            if (!acquireActionLock("support_new")) return@launch
            try {
                val senderName = (userProfile.value as? UiState.Success)?.data?.displayName
                    ?.ifBlank { auth.currentUser?.displayName ?: "User" }
                    ?: auth.currentUser?.displayName
                    ?: "User"
                notificationRepo.submitSupportRequest(currentUserId, subject, category, message, senderName)
                    .onSuccess {
                        emitMessage("Support ticket submitted.")
                        onDone()
                    }
                    .onFailure { emitMessage(it.localizedMessage ?: "Failed to submit ticket.") }
            } finally {
                releaseActionLock("support_new")
            }
        }

    fun sendSupportReply(request: SupportRequest, replyText: String, onDone: () -> Unit = {}) =
        viewModelScope.launch {
            val lockKey = "support_reply_${request.id}"
            if (!acquireActionLock(lockKey)) return@launch
            try {
                val senderName = (userProfile.value as? UiState.Success)?.data?.displayName
                    ?.ifBlank { auth.currentUser?.displayName ?: "User" }
                    ?: auth.currentUser?.displayName
                    ?: "User"
                notificationRepo.sendUserSupportReply(request, replyText, senderName)
                    .onSuccess {
                        emitMessage("Reply sent to Support.")
                        onDone()
                    }
                    .onFailure { emitMessage(it.localizedMessage ?: "Failed to send reply.") }
            } finally {
                releaseActionLock(lockKey)
            }
        }

    // --- ONLINE MULTIPLAYER & CONTESTS (UNIFIED BCP POINTS) ---
    fun observeRoom(roomId: String): Flow<LudoRoom?> =
        ludoRepo.observeRoom(roomId).catch { unwrapFirestoreError(it); emit(null) }

    fun createLudoRoom(
        mode: LudoMode,
        visibility: LudoVisibility,
        freePlay: Boolean,
        entryFeeBcp: Long,
        contest: GameContestConfig? = null,
        onCreated: (String) -> Unit
    ) = viewModelScope.launch {
        if (!appConfig.value.ludoEnabled) {
            emitMessage("Game section is currently disabled by Admin.")
            return@launch
        }
        val profile = (userProfile.value as? UiState.Success)?.data
        val name = profile?.displayName ?: auth.currentUser?.displayName ?: "Player"
        val settings = ludoSettings.value
        val selectedMode = contest?.let { LudoMode.entries.firstOrNull { m -> m.name == it.mode } } ?: mode
        val fee = contest?.entryFeeBcp ?: if (!freePlay && settings.contestModeEnabled && settings.entryFeesEnabled) {
            entryFeeBcp.coerceAtLeast(0L)
        } else 0L
        val totalBcp = (wallet.value as? UiState.Success)?.data?.totalBalance ?: 0L
        if (fee > 0L) {
            GamePointsPolicy.validateContestEntry(totalBcp, fee).onFailure {
                emitMessage(it.localizedMessage ?: "Insufficient BCP Points.")
                return@launch
            }
        }
        val rewardBcp = contest?.winningPrizeBcp ?: GamePointsPolicy.computeContestPrize(selectedMode, fee, settings)
        val winnerAdBonus = contest?.winnerAdBonusBcp ?: 10L
        ludoRepo.createRoom(
            userId = currentUserId,
            displayName = name,
            mode = selectedMode,
            visibility = visibility,
            freePlay = fee == 0L,
            entryFeeBcp = fee,
            rewardBcp = rewardBcp,
            contestId = contest?.id ?: "",
            contestTitle = contest?.title ?: "",
            winnerAdBonusBcp = winnerAdBonus
        )
            .onSuccess { roomId ->
                walletRepo.fetchWalletSnapshot(currentUserId)
                emitMessage(if (fee > 0L) "Match room created ($fee BCP entry • Win $rewardBcp BCP)!" else "Match room created!")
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
                emitMessage("Joined match room!")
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

    fun cancelWaitingRoom(room: LudoRoom, onCancelled: () -> Unit = {}) = viewModelScope.launch {
        if (!acquireActionLock("cancel_room_${room.id}")) return@launch
        try {
            ludoRepo.cancelWaitingRoom(room)
                .onSuccess { refundedCount ->
                    walletRepo.fetchWalletSnapshot(currentUserId)
                    emitMessage(
                        if (refundedCount > 0) "Room cancelled and entry fee refunded."
                        else "Room cancelled."
                    )
                    onCancelled()
                }
                .onFailure { emitMessage(it.localizedMessage ?: "Could not cancel room.") }
        } finally {
            releaseActionLock("cancel_room_${room.id}")
        }
    }

    fun rollDiceOnline(room: LudoRoom) = viewModelScope.launch {
        ludoRepo.rollDiceInRoom(room)
            .onFailure { emitMessage(it.localizedMessage ?: "Roll rejected.") }
    }

    fun moveTokenOnline(room: LudoRoom, tokenIndex: Int) = viewModelScope.launch {
        ludoRepo.moveTokenInRoom(room, tokenIndex, ludoSettings.value)
            .onSuccess {
                _onlineWinClaimErrors.value = _onlineWinClaimErrors.value - room.id
                walletRepo.fetchWalletSnapshot(currentUserId)
            }
            .onFailure { err ->
                val msg = err.localizedMessage ?: "Invalid move."
                if (msg.contains("reward claim failed", ignoreCase = true)) {
                    _onlineWinClaimErrors.value = _onlineWinClaimErrors.value + (room.id to msg)
                }
                emitMessage(msg)
            }
    }

    fun retryClaimOnlineLudoWin(room: LudoRoom) = viewModelScope.launch {
        if (!acquireActionLock("retry_win_${room.id}")) return@launch
        try {
            ludoRepo.retryClaimOnlineLudoWin(room)
                .onSuccess { bonus ->
                    _onlineWinClaimErrors.value = _onlineWinClaimErrors.value - room.id
                    walletRepo.fetchWalletSnapshot(currentUserId)
                    emitMessage("Victory reward claimed! +$bonus BCP Points")
                }
                .onFailure { err ->
                    val msg = err.localizedMessage ?: "Could not claim victory reward. Please retry."
                    _onlineWinClaimErrors.value = _onlineWinClaimErrors.value + (room.id to msg)
                    emitMessage(msg)
                }
        } finally {
            releaseActionLock("retry_win_${room.id}")
        }
    }

    fun claimOnlineWinnerAdBonus(
        room: LudoRoom,
        adNetwork: AdNetworkType,
        verifiedAdClaimId: String,
        onDone: () -> Unit = {}
    ) = viewModelScope.launch {
        if (!acquireActionLock("winner_bonus_${room.id}")) return@launch
        try {
            var creditedDiamonds = 0L
            ludoRepo.claimWinnerAdBonus(
                room = room,
                adNetwork = adNetwork,
                verifiedAdClaimId = verifiedAdClaimId,
                onDiamondCredited = { diamonds, _ -> creditedDiamonds = diamonds }
            )
                .onSuccess { bonus ->
                    recordCreditedDiamonds("winner_online_${room.id}", creditedDiamonds)
                    refreshWalletsAfterRewardCredit()
                    emitMessage(
                        AdRewardFlowPolicy.formatDualCreditMessage(
                            "Reward Successful!",
                            bonus,
                            creditedDiamonds
                        )
                    )
                    onDone()
                }
                .onFailure { emitMessage(it.localizedMessage ?: "Could not claim Winner Ad Bonus.") }
        } finally {
            releaseActionLock("winner_bonus_${room.id}")
        }
    }

    // --- LOCAL LUDO: CONTEST VS BOT, FREE PRACTICE OR PASS-AND-PLAY ---
    fun startLocalContestMatch(contest: GameContestConfig) = viewModelScope.launch {
        if (!appConfig.value.ludoEnabled) {
            emitMessage("Game section is currently disabled by Admin.")
            return@launch
        }
        val totalBcp = (wallet.value as? UiState.Success)?.data?.totalBalance ?: 0L
        GamePointsPolicy.validateContestEntry(totalBcp, contest.entryFeeBcp).onFailure {
            emitMessage(it.localizedMessage ?: "Insufficient BCP Points.")
            return@launch
        }
        val matchSessionId = UUID.randomUUID().toString().replace("-", "").take(12)
        if (contest.entryFeeBcp > 0L) {
            ludoRepo.settleContestEntryFee(
                userId = currentUserId,
                amountBcp = contest.entryFeeBcp,
                contestTitle = contest.title,
                contestId = contest.id,
                sessionKey = matchSessionId
            )
                .onFailure {
                    emitMessage(it.localizedMessage ?: "Entry settlement failed.")
                    return@launch
                }
            walletRepo.fetchWalletSnapshot(currentUserId)
        }
        val mode = LudoMode.entries.firstOrNull { it.name == contest.mode } ?: LudoMode.TWO_PLAYER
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
            contestId = contest.id,
            contestTitle = contest.title,
            matchSessionId = matchSessionId,
            entryFeeBcp = contest.entryFeeBcp,
            rewardBcp = contest.winningPrizeBcp,
            winnerAdBonusBcp = contest.winnerAdBonusBcp,
            winnerAdBonusClaimed = false,
            mode = mode,
            playerIds = ids,
            playerNames = names,
            tokens = LudoEngine.createInitialTokens(ids),
            statusLog = "${contest.title} (${mode.label}) started! Your turn — roll the dice."
        )
        AnalyticsManager.logGameEvent(AnalyticsManager.EVENT_GAME_STARTED, contest.id.ifBlank { "ludo_contest" }, "started")
    }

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
            contestTitle = "Free Practice",
            matchSessionId = UUID.randomUUID().toString().replace("-", "").take(12),
            mode = mode,
            playerIds = ids,
            playerNames = names,
            tokens = LudoEngine.createInitialTokens(ids),
            statusLog = "Solo vs Bot (${mode.label}) ready. Roll the dice!"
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
            contestTitle = "Pass & Play",
            matchSessionId = UUID.randomUUID().toString().replace("-", "").take(12),
            mode = mode,
            playerIds = ids,
            playerNames = names,
            tokens = LudoEngine.createInitialTokens(ids),
            statusLog = "Pass & Play (${mode.label}) started. Player 1 — roll the dice!"
        )
    }

    fun claimLocalWinnerAdBonus(
        adNetwork: AdNetworkType,
        adUnitId: String,
        verifiedAdClaimId: String
    ) = viewModelScope.launch {
        val st = _localLudo.value
        if (st.winnerId != "YOU" || st.winnerAdBonusBcp <= 0L || st.winnerAdBonusClaimed) {
            emitMessage("Winner Ad Bonus is not available for this match.")
            return@launch
        }
        if (!acquireActionLock("local_winner_bonus_${st.matchSessionId}")) return@launch
        try {
            var creditedDiamonds = 0L
            ludoRepo.claimLocalWinnerAdBonus(
                userId = currentUserId,
                matchSessionId = st.matchSessionId,
                contestTitle = st.contestTitle,
                bonusBcp = st.winnerAdBonusBcp,
                adNetwork = adNetwork,
                adUnitId = adUnitId,
                verifiedAdClaimId = verifiedAdClaimId,
                contestId = st.contestId,
                onDiamondCredited = { diamonds, _ -> creditedDiamonds = diamonds }
            ).onSuccess { credited ->
                recordCreditedDiamonds("winner_local_${st.matchSessionId}", creditedDiamonds)
                _localLudo.update { it.copy(winnerAdBonusClaimed = true) }
                refreshWalletsAfterRewardCredit()
                emitMessage(
                    AdRewardFlowPolicy.formatDualCreditMessage(
                        "Reward Successful!",
                        credited,
                        creditedDiamonds
                    )
                )
            }.onFailure {
                emitMessage(it.localizedMessage ?: "Failed to credit Winner Ad Bonus.")
            }
        } finally {
            releaseActionLock("local_winner_bonus_${st.matchSessionId}")
        }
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
        if (outcome.playerWon) {
            AnalyticsManager.logGameEvent(
                AnalyticsManager.EVENT_GAME_COMPLETED,
                st.contestId.ifBlank { if (st.isPassAndPlay) "ludo_pass_play" else "ludo_practice" },
                if (currentId == "YOU") "win" else "loss"
            )
        }
        if (outcome.playerWon && currentId == "YOU" && st.rewardBcp > 0L) {
            viewModelScope.launch {
                ludoRepo.recordLocalBotWin(
                    userId = currentUserId,
                    contestId = st.contestId,
                    contestTitle = st.contestTitle,
                    rewardBcp = st.rewardBcp,
                    matchKey = st.matchSessionId
                ).onSuccess {
                    walletRepo.fetchWalletSnapshot(currentUserId)
                    emitMessage("Victory! +${st.rewardBcp} BCP Points won.")
                }.onFailure { err ->
                    emitMessage(err.localizedMessage ?: "Match won, but reward claim failed. Please check connection.")
                }
            }
        } else if (!outcome.playerWon) {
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

    fun createTaskWithDiamond(
        idempotencyKey: String,
        title: String,
        description: String,
        instructions: String,
        category: String,
        requiredParticipants: Long = 1L,
        diamondCostPerParticipant: Long = 0L,
        externalUrl: String,
        isYoutubeTask: Boolean = false,
        requiresScreenshot: Boolean,
        requiresText: Boolean,
        requiresReference: Boolean,
        requiresUrl: Boolean,
        onResult: (Result<String>) -> Unit
    ) {
        val actionKey = "create_task_diamond"
        if (_inFlightActions.value.contains(actionKey)) return
        _inFlightActions.update { it + actionKey }
        viewModelScope.launch {
            try {
                val res = earningRepo.createTaskWithDiamond(
                    idempotencyKey = idempotencyKey,
                    title = title,
                    description = description,
                    instructions = instructions,
                    category = category,
                    requiredParticipants = requiredParticipants,
                    diamondCostPerParticipant = diamondCostPerParticipant,
                    externalUrl = externalUrl,
                    isYoutubeTask = isYoutubeTask,
                    requiresScreenshot = requiresScreenshot,
                    requiresText = requiresText,
                    requiresReference = requiresReference,
                    requiresUrl = requiresUrl
                )
                res.onSuccess { body ->
                    val msg = body.message.ifBlank { "Task submitted for Admin review! ${body.diamondFeePaid} Diamonds locked." }
                    emitMessage(msg)
                    onResult(Result.success(msg))
                }.onFailure { err ->
                    val msg = err.localizedMessage ?: "Failed to create task."
                    emitMessage(msg)
                    onResult(Result.failure(err))
                }
            } finally {
                _inFlightActions.update { it - actionKey }
            }
        }
    }

    fun claimYouTubeViewsTaskReward(
        taskId: String,
        watchedSeconds: Int,
        adNetwork: AdNetworkType,
        verifiedAdClaimId: String,
        onResult: (Result<TaskClaimResponse>) -> Unit
    ) = viewModelScope.launch {
        val lockKey = "ytv_claim_$taskId"
        if (!acquireActionLock(lockKey)) return@launch
        try {
            val res = earningRepo.claimYouTubeViewsTaskReward(
                taskId = taskId,
                watchedSeconds = watchedSeconds,
                adNetwork = adNetwork,
                verifiedAdClaimId = verifiedAdClaimId
            )
            res.onSuccess { body ->
                refreshWalletsAfterRewardCredit()
                emitMessage(body.message.ifBlank { "+${body.rewardBcp} BCP credited!" })
            }.onFailure { err ->
                emitMessage(err.localizedMessage ?: "YouTube Views reward claim failed.")
            }
            onResult(res)
        } finally {
            releaseActionLock(lockKey)
        }
    }

    suspend fun startYouTubeWatchSession(taskId: String): Result<com.example.data.remote.YouTubeWatchStartResponse> {
        val res = earningRepo.startYouTubeWatchSession(taskId)
        res.onSuccess { body ->
            if (body.alreadyClaimed) {
                refreshWalletsAfterRewardCredit()
            }
        }
        return res
    }

    suspend fun heartbeatYouTubeWatchSession(
        sessionId: String,
        isPlaying: Boolean,
        playerTimeSeconds: Double? = null
    ): Result<com.example.data.remote.YouTubeWatchHeartbeatResponse> =
        earningRepo.heartbeatYouTubeWatchSession(sessionId, isPlaying, playerTimeSeconds)

    suspend fun completeYouTubeWatchSession(
        taskId: String,
        sessionId: String
    ): Result<TaskClaimResponse> {
        val lockKey = "ytv_claim_$taskId"
        if (!acquireActionLock(lockKey)) {
            return Result.failure(IllegalStateException("Reward credit already in progress."))
        }
        return try {
            val res = earningRepo.completeYouTubeWatchSession(sessionId)
            res.onSuccess { body ->
                refreshWalletsAfterRewardCredit()
                emitMessage(body.message.ifBlank { "+${body.rewardBcp} BCP credited automatically!" })
            }
            res
        } finally {
            releaseActionLock(lockKey)
        }
    }

    fun cancelYouTubeWatchSession(sessionId: String) {
        if (sessionId.isBlank()) return
        viewModelScope.launch {
            earningRepo.cancelYouTubeWatchSession(sessionId)
        }
    }

    private companion object {
        const val TAG = "MainViewModel"
        const val STOP_MS = 5000L
    }
}
