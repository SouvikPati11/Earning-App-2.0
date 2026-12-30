package com.example.ui.games

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.AdLoadState
import com.example.core.ArenaBannerAdSlot
import com.example.core.UnifiedAdsManager
import com.example.core.findActivity
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.MiniGameRule
import com.example.data.model.QuizCategory
import com.example.data.model.QuizConfigPayload
import com.example.data.model.QuizQuestion
import com.example.data.remote.BackendClientProvider
import com.example.data.repository.EarningRepository
import com.example.domain.AdRewardFlowPolicy
import com.example.domain.QuizPolicy
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dDialog
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dSecondaryButton
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.RewardedAdClaimDialog
import com.example.ui.components.SectionHeader
import kotlinx.coroutines.delay
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldDeepLight
import com.example.ui.theme.GoldSkirt
import com.example.ui.theme.IndigoAccent
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.UUID

private data class QuizAnswerPopupState(
    val question: QuizQuestion,
    val selectedIndex: Int,
    val isCorrect: Boolean,
    val attemptId: String
)

@Composable
fun QuizGameScreen(
    rule: MiniGameRule,
    quizConfig: QuizConfigPayload,
    currentUserId: String,
    availableBalanceBcp: Long? = null,
    diamondReward: Long = 0L,
    creditedDiamondsByKey: Map<String, Long> = emptyMap(),
    backendConfigured: Boolean = BackendClientProvider.isConfigured(),
    adsGloballyEnabled: Boolean,
    adMobSettings: AdMobSettingsPayload,
    unifiedAdsManager: UnifiedAdsManager?,
    userRemoveAdsUnlocked: Boolean = false,
    onClaimQuestionReward: (questionId: String, attemptId: String, isCorrect: Boolean, selectedOptionIndex: Int?, verifiedAdClaimId: String?, adNetwork: AdNetworkType, onDone: (Result<Long>) -> Unit) -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val enabledCategories = remember(quizConfig) {
        quizConfig.categories.filter { it.enabled }.sortedBy { it.displayOrder }
    }
    var selectedCategory by remember { mutableStateOf<QuizCategory?>(null) }
    var currentIndex by remember { mutableIntStateOf(0) }
    var answeredCorrectCount by remember { mutableIntStateOf(0) }
    var totalAnsweredCount by remember { mutableIntStateOf(0) }
    var totalClaimedBcp by remember { mutableIntStateOf(0) }
    var popupState by remember { mutableStateOf<QuizAnswerPopupState?>(null) }

    val adsReady = adsGloballyEnabled && adMobSettings.adsEnabled && unifiedAdsManager != null
    val idleStateFlow = remember { MutableStateFlow<AdLoadState>(AdLoadState.Idle) }
    val adLoadState by (unifiedAdsManager?.rewardedState ?: idleStateFlow).collectAsState()

    LaunchedEffect(adsReady, rule.rewardedAdEnabled, adMobSettings) {
        if (adsReady && rule.rewardedAdEnabled) {
            unifiedAdsManager?.loadRewardedAd(adMobSettings, placementTag = "quiz")
        }
    }

    DisposableEffect(Unit) {
        onDispose { unifiedAdsManager?.cancelPendingRewardedShow() }
    }

    val activeQuestions = remember(quizConfig, selectedCategory) {
        val cat = selectedCategory ?: return@remember emptyList()
        quizConfig.questions.filter { it.enabled && it.categoryId == cat.id }
    }

    BackHandler {
        if (selectedCategory != null) {
            selectedCategory = null
            currentIndex = 0
            popupState = null
        } else {
            onExit()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        val showBanner = quizConfig.bannerEnabled && adsReady && adMobSettings.bannerEnabled
        if (selectedCategory == null) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Arena3dCard(
                        cornerRadius = 20.dp,
                        elevation = 4.dp,
                        accentColor = IndigoAccent,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Arena3dIconBadge(icon = Icons.Filled.Quiz, accent = IndigoAccent, size = 40.dp, iconSize = 20.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rule.title.ifBlank { "Quiz Challenge" },
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "+${rule.rewardBcp} BCP per answer • ${enabledCategories.size} categories",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Arena3dCompactButton(
                                text = "Back",
                                onClick = onExit,
                                filled = false,
                                containerColor = CoralDanger,
                                modifier = Modifier.testTag("quiz_exit_button")
                            )
                        }
                    }
                }

                item {
                    SectionHeader(
                        title = "Choose a Category",
                        subtitle = if (rule.rewardedAdEnabled) {
                            "Answer MCQ questions & watch Rewarded Ad to claim points"
                        } else {
                            "Answer MCQ questions to earn BCP points"
                        }
                    )
                }

                if (enabledCategories.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No Quiz Categories Active",
                            message = "Admin has not published any active quiz categories yet."
                        )
                    }
                } else {
                    items(enabledCategories, key = { it.id }) { cat ->
                        val qCount = quizConfig.questions.count { it.enabled && it.categoryId == cat.id }
                        Arena3dCard(
                            cornerRadius = 18.dp,
                            elevation = 4.dp,
                            accentColor = MaterialTheme.colorScheme.primary,
                            contentPadding = PaddingValues(14.dp),
                            modifier = Modifier.testTag("quiz_category_card_${cat.id}")
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Arena3dIconBadge(
                                        icon = Icons.Filled.Quiz,
                                        accent = MaterialTheme.colorScheme.primary,
                                        size = 42.dp,
                                        iconSize = 21.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = cat.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (cat.description.isNotBlank()) {
                                            Text(
                                                text = cat.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatusPill(
                                        text = "$qCount Questions",
                                        containerColor = IndigoAccent.copy(alpha = 0.14f),
                                        contentColor = IndigoAccent
                                    )
                                    StatusPill(
                                        text = "+${rule.rewardBcp} BCP/Q",
                                        containerColor = GoldAccent.copy(alpha = 0.16f),
                                        contentColor = GoldDeepLight
                                    )
                                }
                                Tactile3dButton(
                                    text = if (qCount > 0) "Start Quiz" else "No Questions Yet",
                                    icon = Icons.Filled.PlayArrow,
                                    enabled = qCount > 0,
                                    onClick = {
                                        selectedCategory = cat
                                        currentIndex = 0
                                        answeredCorrectCount = 0
                                        totalAnsweredCount = 0
                                        totalClaimedBcp = 0
                                    },
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    skirtColor = BrandBlueSkirt,
                                    height = 44.dp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("quiz_start_cat_${cat.id}")
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val cat = selectedCategory!!
            val question = activeQuestions.getOrNull(currentIndex)
            val totalQ = activeQuestions.size.coerceAtLeast(1)
            val progress = if (question != null) {
                (currentIndex.toFloat() / totalQ.toFloat()).coerceIn(0f, 1f)
            } else {
                1f
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Arena3dCard(
                        cornerRadius = 18.dp,
                        elevation = 4.dp,
                        accentColor = IndigoAccent,
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cat.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (question != null) {
                                        "Question ${currentIndex + 1} of ${activeQuestions.size} • Score $answeredCorrectCount/$totalAnsweredCount"
                                    } else {
                                        "Completed • Score $answeredCorrectCount/$totalAnsweredCount"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Arena3dCompactButton(
                                text = "Categories",
                                onClick = {
                                    selectedCategory = null
                                    currentIndex = 0
                                    popupState = null
                                },
                                filled = false,
                                containerColor = IndigoAccent,
                                modifier = Modifier.testTag("quiz_back_categories_button")
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = IndigoAccent,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                }

                if (question == null) {
                    item {
                        Arena3dCard(
                            cornerRadius = 20.dp,
                            elevation = 5.dp,
                            accentColor = EmeraldPrimary,
                            contentPadding = PaddingValues(18.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Arena3dIconBadge(
                                    icon = Icons.Filled.EmojiEvents,
                                    accent = EmeraldPrimary,
                                    size = 56.dp,
                                    iconSize = 28.dp
                                )
                                Text(
                                    text = "Quiz Finished!",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "You answered $answeredCorrectCount of $totalAnsweredCount correctly.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                StatusPill(
                                    text = "Claimed in session: +$totalClaimedBcp BCP",
                                    containerColor = EmeraldPrimary.copy(alpha = 0.16f),
                                    contentColor = EmeraldPrimary
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Tactile3dButton(
                                        text = "Play Again",
                                        onClick = {
                                            currentIndex = 0
                                            answeredCorrectCount = 0
                                            totalAnsweredCount = 0
                                            totalClaimedBcp = 0
                                        },
                                        containerColor = EmeraldPrimary,
                                        skirtColor = EmeraldSkirt,
                                        height = 44.dp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Arena3dSecondaryButton(
                                        text = "Categories",
                                        onClick = { selectedCategory = null },
                                        height = 44.dp,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                } else {
                    item(key = question.id) {
                        Arena3dCard(
                            cornerRadius = 20.dp,
                            elevation = 5.dp,
                            accentColor = MaterialTheme.colorScheme.primary,
                            contentPadding = PaddingValues(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(
                                    text = "+${rule.rewardBcp} BCP Reward",
                                    containerColor = GoldAccent.copy(alpha = 0.16f),
                                    contentColor = GoldDeepLight
                                )
                                if (rule.rewardedAdEnabled && adsReady) {
                                    val adChipColor = if (adLoadState is AdLoadState.Ready) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    StatusPill(
                                        text = when (adLoadState) {
                                            AdLoadState.Ready -> "Ad Ready"
                                            AdLoadState.Loading -> "Loading Ad"
                                            is AdLoadState.Failed -> "Ad Retry"
                                            AdLoadState.Idle -> "Ad Standby"
                                        },
                                        containerColor = adChipColor.copy(alpha = 0.14f),
                                        contentColor = adChipColor
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = question.question,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("quiz_question_text")
                            )
                            Spacer(Modifier.height(14.dp))

                            val optionTags = listOf("A", "B", "C", "D")
                            var eliminatedIndices by remember(question.id) { mutableStateOf<Set<Int>>(emptySet()) }
                            var isLoadingHintAd by remember(question.id) { mutableStateOf(false) }
                            var hintNotice by remember(question.id) { mutableStateOf<String?>(null) }
                            val unityHintAvailable = GameOnlyPerkPolicy.isUnityPerkAvailable(
                                adsGloballyEnabled = adsGloballyEnabled,
                                settings = adMobSettings,
                                placementKey = "quiz"
                            )
                            val optionCount = question.options.take(4).size

                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                question.options.take(4).forEachIndexed { idx, optText ->
                                    val isEliminated = idx in eliminatedIndices
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isEliminated) {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                        },
                                        border = BorderStroke(
                                            1.dp,
                                            if (isEliminated) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                            else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable(enabled = popupState == null && !isEliminated && !isLoadingHintAd) {
                                                val correct = QuizPolicy.evaluateAnswer(question, idx)
                                                totalAnsweredCount += 1
                                                if (correct) answeredCorrectCount += 1
                                                popupState = QuizAnswerPopupState(
                                                    question = question,
                                                    selectedIndex = idx,
                                                    isCorrect = correct,
                                                    attemptId = UUID.randomUUID().toString().take(12)
                                                )
                                            }
                                            .testTag("quiz_option_$idx")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (isEliminated) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = optionTags[idx],
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isEliminated) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                    else MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Text(
                                                text = if (isEliminated) "$optText (Eliminated)" else optText,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Medium,
                                                color = if (isEliminated) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                                else MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }

                            if (unityHintAvailable && optionCount >= 3) {
                                Spacer(Modifier.height(12.dp))
                                UnityGamePerkButton(
                                    label = "50/50 Hint (Remove 2)",
                                    usesRemaining = if (eliminatedIndices.isEmpty()) 1 else 0,
                                    isLoading = isLoadingHintAd,
                                    enabled = popupState == null,
                                    accentColor = GoldDeepLight,
                                    icon = Icons.Filled.Lightbulb,
                                    testTag = "quiz_unity_hint_button",
                                    onClick = {
                                        hintNotice = null
                                        playUnityGameOnlyPerk(
                                            activity = context.findActivity(),
                                            settings = adMobSettings,
                                            unifiedAdsManager = unifiedAdsManager,
                                            placementTag = "quiz",
                                            onLoadingChanged = { isLoadingHintAd = it },
                                            onGranted = {
                                                eliminatedIndices = GameOnlyPerkPolicy.pickEliminatedOptionIndices(
                                                    correctIndex = question.correctIndex,
                                                    optionCount = optionCount,
                                                    countToEliminate = 2
                                                )
                                                hintNotice = "50/50 Hint unlocked — 2 wrong options removed."
                                            },
                                            onMessage = { hintNotice = it }
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                hintNotice?.let { msg ->
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showBanner && unifiedAdsManager != null) {
            ArenaBannerAdSlot(
                settings = adMobSettings,
                unifiedAdsManager = unifiedAdsManager,
                placementTag = "quiz",
                userRemoveAdsUnlocked = userRemoveAdsUnlocked,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .testTag("quiz_bottom_banner_ad")
            )
        }
    }

    popupState?.let { st ->
        var claimedBcp by remember(st.attemptId) { mutableStateOf<Long?>(null) }
        var isClaiming by remember(st.attemptId) { mutableStateOf(false) }
        var isShowingAd by remember(st.attemptId) { mutableStateOf(false) }
        var notice by remember(st.attemptId) { mutableStateOf<String?>(null) }
        var pendingVerifyClaimId by remember(st.attemptId) { mutableStateOf<String?>(null) }
        var pendingVerifyNetwork by remember(st.attemptId) { mutableStateOf(AdNetworkType.ADMOB) }
        var pendingVerifyAttempt by remember(st.attemptId) { mutableIntStateOf(0) }
        val rewardBcp = rule.rewardBcp.coerceAtLeast(0L)
        val correctOptionText = st.question.options.getOrNull(st.question.correctIndex).orEmpty()

        LaunchedEffect(st.attemptId, adsReady, rule.rewardedAdEnabled) {
            if (adsReady && rule.rewardedAdEnabled) {
                unifiedAdsManager?.loadRewardedAd(adMobSettings, placementTag = "quiz")
            }
        }
        LaunchedEffect(pendingVerifyClaimId, pendingVerifyAttempt) {
            val claimId = pendingVerifyClaimId
            if (!claimId.isNullOrBlank() && claimedBcp == null && !isClaiming) {
                val nextDelay = AdRewardFlowPolicy.pendingSsvRetryDelayMs(pendingVerifyAttempt)
                if (nextDelay != null) {
                    delay(nextDelay)
                    if (pendingVerifyClaimId == claimId && claimedBcp == null && !isClaiming) {
                        isClaiming = true
                        onClaimQuestionReward(st.question.id, st.attemptId, st.isCorrect, st.selectedIndex, claimId, pendingVerifyNetwork) { res ->
                            isClaiming = false
                            res.onSuccess { credited ->
                                pendingVerifyClaimId = null
                                pendingVerifyAttempt = 0
                                if (credited > 0L) {
                                    claimedBcp = credited
                                    totalClaimedBcp += credited.toInt()
                                    notice = null
                                } else {
                                    notice = "Quiz reward returned 0 BCP. No points were added — please retry."
                                }
                            }.onFailure { err ->
                                if (err is EarningRepository.AdRewardVerificationPendingException) {
                                    notice = err.message
                                    pendingVerifyAttempt += 1
                                } else {
                                    pendingVerifyClaimId = null
                                    pendingVerifyAttempt = 0
                                    notice = err.localizedMessage ?: "Could not verify reward."
                                }
                            }
                        }
                    }
                } else {
                    pendingVerifyClaimId = null
                    pendingVerifyAttempt = 0
                    notice = "Verification is still pending from ${pendingVerifyNetwork.name}. Please retry shortly."
                }
            }
        }
        DisposableEffect(st.attemptId) {
            onDispose { unifiedAdsManager?.cancelPendingRewardedShow() }
        }

        val advanceQuestion: () -> Unit = {
            popupState = null
            currentIndex += 1
        }

        val isCredited = claimedBcp != null
        val pendingRetry = !pendingVerifyClaimId.isNullOrBlank()
        val shownDiamonds = AdRewardFlowPolicy.resolveDialogDiamondAmount(
            configuredDiamonds = if (rewardBcp > 0L) diamondReward else 0L,
            creditedDiamonds = creditedDiamondsByKey["qz_${st.question.id}_${st.attemptId}"],
            isCredited = isCredited
        )
        val primaryText = when {
            isCredited || rewardBcp <= 0L -> if (currentIndex + 1 < activeQuestions.size) "Next Question" else "Finish Quiz"
            !rule.rewardedAdEnabled -> if (isClaiming) "Verifying..." else "Get +$rewardBcp BCP"
            isClaiming || pendingRetry -> "Verifying Reward..."
            isShowingAd -> "Showing Ad..."
            else -> "Watch Ad (+$rewardBcp BCP)"
        }
        val primaryTag = when {
            isCredited || rewardBcp <= 0L -> "quiz_next_question_button"
            !rule.rewardedAdEnabled -> "quiz_direct_claim_button"
            else -> "quiz_watch_ad_claim_button"
        }
        val primaryIcon = when {
            isCredited || rewardBcp <= 0L -> Icons.AutoMirrored.Filled.ArrowForward
            !rule.rewardedAdEnabled -> Icons.Filled.CheckCircle
            else -> Icons.Filled.OndemandVideo
        }

        RewardedAdClaimDialog(
            title = when {
                isCredited -> "Reward Credited!"
                st.isCorrect -> "Correct Answer!"
                else -> "Answer Submitted"
            },
            subtitle = if (st.isCorrect) "Quiz Bonus" else "Answer: $correctOptionText",
            rewardBcp = claimedBcp ?: rewardBcp,
            rewardDiamonds = shownDiamonds,
            availableBalanceBcp = availableBalanceBcp,
            description = when {
                isCredited -> AdRewardFlowPolicy.formatDualCreditMessage(
                    "Reward Successful!",
                    claimedBcp ?: rewardBcp,
                    shownDiamonds
                )
                st.isCorrect -> "Awesome job! Watch the full Rewarded Ad to automatically credit +$rewardBcp BCP."
                else -> "Good try! You can still earn +$rewardBcp BCP automatically by watching the full Rewarded Ad."
            },
            icon = if (st.isCorrect) Icons.Filled.CheckCircle else Icons.Filled.Cancel,
            accentColor = if (isCredited || st.isCorrect) EmeraldPrimary else CoralDanger,
            primaryButtonText = primaryText,
            primaryButtonTag = primaryTag,
            primaryButtonEnabled = when {
                isCredited || rewardBcp <= 0L -> true
                !rule.rewardedAdEnabled -> !isClaiming
                else -> !isClaiming && !pendingRetry && !isShowingAd && adsReady
            },
            primaryButtonLoading = isClaiming || pendingRetry || isShowingAd,
            primaryButtonColor = when {
                isCredited || rewardBcp <= 0L -> MaterialTheme.colorScheme.primary
                !rule.rewardedAdEnabled -> EmeraldPrimary
                else -> GoldDeepLight
            },
            primaryButtonSkirt = when {
                isCredited || rewardBcp <= 0L -> BrandBlueSkirt
                !rule.rewardedAdEnabled -> EmeraldSkirt
                else -> GoldSkirt
            },
            primaryButtonIcon = primaryIcon,
            secondaryButtonText = if (!isCredited) "Skip" else null,
            secondaryButtonTag = if (!isCredited) "quiz_skip_reward_button" else null,
            secondaryButtonEnabled = !isClaiming && !isShowingAd,
            isCredited = isCredited,
            creditedText = "CREDITED TO WALLET",
            creditedTag = "quiz_claimed_pill",
            adLoadState = adLoadState,
            adsReady = adsReady,
            requireAdStatus = rule.rewardedAdEnabled && rewardBcp > 0L,
            notice = notice ?: if (!isCredited && rewardBcp > 0L && !backendConfigured) AdRewardFlowPolicy.BACKEND_NOT_CONFIGURED_MESSAGE else null,
            onPrimaryClick = {
                when {
                    isCredited || rewardBcp <= 0L -> advanceQuestion()
                    !rule.rewardedAdEnabled -> {
                        if (isClaiming || claimedBcp != null) return@RewardedAdClaimDialog
                        if (!backendConfigured) {
                            notice = AdRewardFlowPolicy.BACKEND_NOT_CONFIGURED_MESSAGE
                            return@RewardedAdClaimDialog
                        }
                        isClaiming = true
                        notice = null
                        onClaimQuestionReward(st.question.id, st.attemptId, st.isCorrect, st.selectedIndex, null, AdNetworkType.ADMOB) { res ->
                            isClaiming = false
                            res.onSuccess { credited ->
                                if (credited > 0L) {
                                    claimedBcp = credited
                                    totalClaimedBcp += credited.toInt()
                                    notice = null
                                } else {
                                    notice = "Quiz reward returned 0 BCP. No points were added — please retry."
                                }
                            }.onFailure { notice = it.localizedMessage ?: "Failed to claim." }
                        }
                    }
                    pendingRetry -> Unit
                    else -> {
                        if (isClaiming || isShowingAd || claimedBcp != null) return@RewardedAdClaimDialog
                        if (!backendConfigured) {
                            notice = AdRewardFlowPolicy.BACKEND_NOT_CONFIGURED_MESSAGE
                            return@RewardedAdClaimDialog
                        }
                        val act = context.findActivity()
                        if (act == null || unifiedAdsManager == null) {
                            notice = "Ad player unavailable — 0 BCP credited."
                            return@RewardedAdClaimDialog
                        }
                        isShowingAd = true
                        notice = null
                        unifiedAdsManager.showRewardedAd(
                            activity = act,
                            userId = currentUserId,
                            settings = adMobSettings,
                            placementTag = "quiz",
                            isCashRewardPlacement = true,
                            onEarnedReward = { network, _, claimId ->
                                isShowingAd = false
                                isClaiming = true
                                onClaimQuestionReward(st.question.id, st.attemptId, st.isCorrect, st.selectedIndex, claimId, network) { res ->
                                    isClaiming = false
                                    res.onSuccess { credited ->
                                        pendingVerifyClaimId = null
                                        pendingVerifyAttempt = 0
                                        if (credited > 0L) {
                                            claimedBcp = credited
                                            totalClaimedBcp += credited.toInt()
                                            notice = null
                                        } else {
                                            notice = "Quiz reward returned 0 BCP. No points were added — please retry."
                                        }
                                    }.onFailure { err ->
                                        if (err is EarningRepository.AdRewardVerificationPendingException) {
                                            pendingVerifyClaimId = claimId
                                            pendingVerifyNetwork = network
                                            pendingVerifyAttempt = 0
                                            notice = err.message
                                        } else {
                                            notice = err.localizedMessage ?: "Could not verify reward."
                                        }
                                    }
                                }
                            },
                            onDismissedWithoutReward = {
                                isShowingAd = false
                                notice = "Ad closed early — 0 BCP credited. Watch full ad to earn reward."
                            },
                            onFailedToShow = { msg ->
                                isShowingAd = false
                                notice = "$msg (0 BCP credited)"
                            }
                        )
                    }
                }
            },
            onSecondaryClick = if (!isCredited) advanceQuestion else null,
            onDismissRequest = { if (!isClaiming && !isShowingAd) advanceQuestion() }
        )
    }
}
