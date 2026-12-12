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
import com.example.data.model.MiniGameRule
import com.example.data.model.QuizCategory
import com.example.data.model.QuizConfigPayload
import com.example.data.model.QuizQuestion
import com.example.domain.QuizPolicy
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dDialog
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dSecondaryButton
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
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
    adsGloballyEnabled: Boolean,
    adMobSettings: AdMobSettingsPayload,
    unifiedAdsManager: UnifiedAdsManager?,
    onClaimQuestionReward: (questionId: String, attemptId: String, isCorrect: Boolean, verifiedAdClaimId: String?, onDone: (Result<Long>) -> Unit) -> Unit,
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
            unifiedAdsManager?.loadRewardedAd(adMobSettings)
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
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                question.options.take(4).forEachIndexed { idx, optText ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable(enabled = popupState == null) {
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
                                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = optionTags[idx],
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Text(
                                                text = optText,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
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
                placementTag = "quiz_bottom_banner",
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
        val rewardBcp = rule.rewardBcp.coerceAtLeast(0L)
        val correctOptionText = st.question.options.getOrNull(st.question.correctIndex).orEmpty()

        LaunchedEffect(st.attemptId, adsReady, rule.rewardedAdEnabled) {
            if (adsReady && rule.rewardedAdEnabled) {
                unifiedAdsManager?.loadRewardedAd(adMobSettings)
            }
        }
        DisposableEffect(st.attemptId) {
            onDispose { unifiedAdsManager?.cancelPendingRewardedShow() }
        }

        val advanceQuestion: () -> Unit = {
            popupState = null
            currentIndex += 1
        }

        Arena3dDialog(
            title = if (st.isCorrect) "Correct Answer!" else "Incorrect Answer",
            subtitle = if (st.isCorrect) "Great job!" else "Correct answer: $correctOptionText",
            icon = if (st.isCorrect) Icons.Filled.CheckCircle else Icons.Filled.Cancel,
            accentColor = if (st.isCorrect) EmeraldPrimary else CoralDanger,
            onDismissRequest = { if (!isClaiming && !isShowingAd) advanceQuestion() },
            confirmContent = {
                if (claimedBcp != null || rewardBcp <= 0L) {
                    Tactile3dButton(
                        text = if (currentIndex + 1 < activeQuestions.size) "Next Question" else "Finish Quiz",
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        onClick = advanceQuestion,
                        containerColor = MaterialTheme.colorScheme.primary,
                        skirtColor = BrandBlueSkirt,
                        height = 44.dp,
                        modifier = Modifier
                            .widthIn(min = 148.dp)
                            .testTag("quiz_next_question_button")
                    )
                } else if (!rule.rewardedAdEnabled) {
                    Tactile3dButton(
                        text = if (isClaiming) "Claiming..." else "Claim +$rewardBcp",
                        enabled = !isClaiming,
                        isLoading = isClaiming,
                        onClick = {
                            if (isClaiming || claimedBcp != null) return@Tactile3dButton
                            isClaiming = true
                            notice = null
                            onClaimQuestionReward(st.question.id, st.attemptId, st.isCorrect, null) { res ->
                                isClaiming = false
                                res.onSuccess {
                                    claimedBcp = it
                                    totalClaimedBcp += it.toInt()
                                }.onFailure { notice = it.localizedMessage ?: "Failed to claim." }
                            }
                        },
                        containerColor = EmeraldPrimary,
                        skirtColor = EmeraldSkirt,
                        height = 44.dp,
                        modifier = Modifier
                            .widthIn(min = 144.dp)
                            .testTag("quiz_direct_claim_button")
                    )
                } else {
                    Tactile3dButton(
                        text = when {
                            isClaiming -> "Verifying..."
                            isShowingAd -> "Loading Ad..."
                            else -> "Watch Ad +$rewardBcp"
                        },
                        icon = Icons.Filled.OndemandVideo,
                        enabled = !isClaiming && !isShowingAd && adsReady,
                        isLoading = isClaiming || isShowingAd,
                        onClick = {
                            if (isClaiming || isShowingAd || claimedBcp != null) return@Tactile3dButton
                            val act = context.findActivity()
                            if (act == null || unifiedAdsManager == null) {
                                notice = "Ad player unavailable — 0 BCP credited."
                                return@Tactile3dButton
                            }
                            isShowingAd = true
                            notice = null
                            unifiedAdsManager.showRewardedAd(
                                activity = act,
                                userId = currentUserId,
                                settings = adMobSettings,
                                onEarnedReward = { _, _, claimId ->
                                    isShowingAd = false
                                    isClaiming = true
                                    onClaimQuestionReward(st.question.id, st.attemptId, st.isCorrect, claimId) { res ->
                                        isClaiming = false
                                        res.onSuccess { credited ->
                                            claimedBcp = credited
                                            totalClaimedBcp += credited.toInt()
                                            notice = null
                                        }.onFailure { err ->
                                            notice = err.localizedMessage ?: "Could not verify reward."
                                        }
                                    }
                                },
                                onDismissedWithoutReward = {
                                    isShowingAd = false
                                    notice = "Ad closed early — 0 BCP credited. Watch full ad to claim."
                                },
                                onFailedToShow = { msg ->
                                    isShowingAd = false
                                    notice = "$msg (0 BCP credited)"
                                }
                            )
                        },
                        containerColor = GoldDeepLight,
                        skirtColor = GoldSkirt,
                        height = 46.dp,
                        modifier = Modifier
                            .widthIn(min = 156.dp)
                            .testTag("quiz_watch_ad_claim_button")
                    )
                }
            },
            dismissContent = {
                if (claimedBcp == null) {
                    Arena3dSecondaryButton(
                        text = "Skip",
                        enabled = !isClaiming && !isShowingAd,
                        onClick = advanceQuestion,
                        modifier = Modifier
                            .widthIn(min = 84.dp)
                            .testTag("quiz_skip_reward_button")
                    )
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (st.isCorrect) {
                        "Your answer is right! Watch the Rewarded Ad to credit +$rewardBcp BCP."
                    } else {
                        "Not quite right, but you still earn +$rewardBcp BCP after watching the full Rewarded Ad."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                if (claimedBcp != null) {
                    StatusPill(
                        text = "CREDITED +$claimedBcp BCP",
                        containerColor = EmeraldPrimary.copy(alpha = 0.16f),
                        contentColor = EmeraldPrimary,
                        modifier = Modifier.testTag("quiz_claimed_pill")
                    )
                }
                if (rule.rewardedAdEnabled && claimedBcp == null) {
                    if (!adsReady) {
                        Text(
                            text = "Rewarded Ads are paused — 0 BCP can be claimed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CoralDanger
                        )
                    } else {
                        Text(
                            text = when (adLoadState) {
                                AdLoadState.Ready -> "Ad ready — tap Watch Ad to claim."
                                AdLoadState.Loading -> "Preparing Rewarded Ad..."
                                is AdLoadState.Failed -> "Ad preload failed — tap Watch Ad to retry."
                                AdLoadState.Idle -> "Tap Watch Ad to load & claim points."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (adLoadState is AdLoadState.Ready) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                notice?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = CoralDanger,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
