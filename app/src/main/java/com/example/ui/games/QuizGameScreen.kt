package com.example.ui.games

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
    var popupState by remember { mutableStateOf<QuizAnswerPopupState?>(null) }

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
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (selectedCategory == null) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Arena3dCard(
                            cornerRadius = 22.dp,
                            elevation = 5.dp,
                            accentColor = IndigoAccent,
                            contentPadding = PaddingValues(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Arena3dIconBadge(icon = Icons.Filled.Quiz, accent = IndigoAccent)
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(rule.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "+${rule.rewardBcp} BCP per question • Pick a category",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Arena3dCompactButton(
                                    text = "Exit",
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
                            title = "Quiz Categories",
                            subtitle = "Earn points on every answer after watching Rewarded Ad"
                        )
                    }

                    if (enabledCategories.isEmpty()) {
                        item {
                            EmptyStateCard(
                                title = "No Quiz Categories Active",
                                message = "Ask Admin to add or enable Quiz categories from Game Management."
                            )
                        }
                    } else {
                        items(enabledCategories, key = { it.id }) { cat ->
                            val qCount = quizConfig.questions.count { it.enabled && it.categoryId == cat.id }
                            Arena3dCard(
                                cornerRadius = 20.dp,
                                elevation = 4.dp,
                                accentColor = MaterialTheme.colorScheme.primary,
                                contentPadding = PaddingValues(16.dp),
                                modifier = Modifier.testTag("quiz_category_card_${cat.id}")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(cat.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                        if (cat.description.isNotBlank()) {
                                            Text(
                                                text = cat.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        StatusPill(
                                            text = "$qCount Questions • +${rule.rewardBcp} BCP/Q",
                                            containerColor = IndigoAccent.copy(alpha = 0.14f),
                                            contentColor = IndigoAccent
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Tactile3dButton(
                                        text = "Start",
                                        enabled = qCount > 0,
                                        onClick = {
                                            selectedCategory = cat
                                            currentIndex = 0
                                            answeredCorrectCount = 0
                                            totalAnsweredCount = 0
                                        },
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        skirtColor = BrandBlueSkirt,
                                        height = 44.dp,
                                        modifier = Modifier
                                            .widthIn(min = 98.dp)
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
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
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
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(cat.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = if (question != null) {
                                            "Question ${currentIndex + 1} of ${activeQuestions.size}"
                                        } else {
                                            "Category Complete"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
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
                        }
                    }

                    if (question == null) {
                        item {
                            Arena3dCard(
                                cornerRadius = 22.dp,
                                elevation = 5.dp,
                                accentColor = EmeraldPrimary,
                                contentPadding = PaddingValues(18.dp)
                            ) {
                                Text("Category Finished!", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "You answered $totalAnsweredCount questions ($answeredCorrectCount correct).",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(14.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Tactile3dButton(
                                        text = "Play Again",
                                        onClick = {
                                            currentIndex = 0
                                            answeredCorrectCount = 0
                                            totalAnsweredCount = 0
                                        },
                                        containerColor = EmeraldPrimary,
                                        skirtColor = EmeraldSkirt,
                                        height = 44.dp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Arena3dSecondaryButton(
                                        text = "Categories",
                                        onClick = { selectedCategory = null },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    } else {
                        item(key = question.id) {
                            Arena3dCard(
                                cornerRadius = 22.dp,
                                elevation = 6.dp,
                                accentColor = MaterialTheme.colorScheme.primary,
                                contentPadding = PaddingValues(18.dp)
                            ) {
                                StatusPill(
                                    text = "+${rule.rewardBcp} BCP Reward",
                                    containerColor = GoldAccent.copy(alpha = 0.16f),
                                    contentColor = GoldDeepLight
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = question.question,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.testTag("quiz_question_text")
                                )
                                Spacer(Modifier.height(16.dp))

                                val optionTags = listOf("A", "B", "C", "D")
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    question.options.take(4).forEachIndexed { idx, optText ->
                                        Tactile3dButton(
                                            text = "${optionTags[idx]}. $optText",
                                            onClick = {
                                                if (popupState != null) return@Tactile3dButton
                                                val correct = QuizPolicy.evaluateAnswer(question, idx)
                                                totalAnsweredCount += 1
                                                if (correct) answeredCorrectCount += 1
                                                popupState = QuizAnswerPopupState(
                                                    question = question,
                                                    selectedIndex = idx,
                                                    isCorrect = correct,
                                                    attemptId = UUID.randomUUID().toString().take(12)
                                                )
                                            },
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                            skirtColor = MaterialTheme.colorScheme.outlineVariant,
                                            height = 50.dp,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("quiz_option_$idx")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Banner Ad on Quiz page
        if (quizConfig.bannerEnabled && adsGloballyEnabled && adMobSettings.adsEnabled && adMobSettings.bannerEnabled && unifiedAdsManager != null) {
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
        var notice by remember(st.attemptId) { mutableStateOf<String?>(null) }
        val adsReady = adsGloballyEnabled && adMobSettings.adsEnabled && unifiedAdsManager != null
        val rewardBcp = rule.rewardBcp.coerceAtLeast(0L)
        val correctOptionText = st.question.options.getOrNull(st.question.correctIndex).orEmpty()

        val advanceQuestion: () -> Unit = {
            popupState = null
            currentIndex += 1
        }

        Arena3dDialog(
            title = if (st.isCorrect) "Correct Answer!" else "Incorrect Answer",
            subtitle = if (st.isCorrect) "Great job!" else "Correct answer: $correctOptionText",
            icon = if (st.isCorrect) Icons.Filled.CheckCircle else Icons.Filled.Cancel,
            accentColor = if (st.isCorrect) EmeraldPrimary else CoralDanger,
            onDismissRequest = { if (!isClaiming) advanceQuestion() },
            confirmContent = {
                if (claimedBcp != null || rewardBcp <= 0L) {
                    Tactile3dButton(
                        text = "Next Question",
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        onClick = advanceQuestion,
                        containerColor = MaterialTheme.colorScheme.primary,
                        skirtColor = BrandBlueSkirt,
                        height = 44.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quiz_next_question_button")
                    )
                } else if (!rule.rewardedAdEnabled) {
                    Tactile3dButton(
                        text = if (isClaiming) "Claiming..." else "Claim +$rewardBcp BCP",
                        enabled = !isClaiming,
                        onClick = {
                            if (isClaiming || claimedBcp != null) return@Tactile3dButton
                            isClaiming = true
                            notice = null
                            onClaimQuestionReward(st.question.id, st.attemptId, st.isCorrect, null) { res ->
                                isClaiming = false
                                res.onSuccess { claimedBcp = it }
                                    .onFailure { notice = it.localizedMessage ?: "Failed to claim." }
                            }
                        },
                        containerColor = EmeraldPrimary,
                        skirtColor = EmeraldSkirt,
                        height = 44.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quiz_direct_claim_button")
                    )
                } else {
                    Tactile3dButton(
                        text = if (isClaiming) "Verifying..." else "Watch Ad & Claim +$rewardBcp BCP",
                        icon = Icons.Filled.OndemandVideo,
                        enabled = !isClaiming && adsReady,
                        onClick = {
                            if (isClaiming || claimedBcp != null) return@Tactile3dButton
                            val act = context.findActivity()
                            if (act == null || unifiedAdsManager == null) {
                                notice = "Ad player unavailable right now — 0 BCP credited."
                                return@Tactile3dButton
                            }
                            notice = null
                            unifiedAdsManager.showRewardedAd(
                                activity = act,
                                userId = currentUserId,
                                settings = adMobSettings,
                                onEarnedReward = { _, _, claimId ->
                                    isClaiming = true
                                    onClaimQuestionReward(st.question.id, st.attemptId, st.isCorrect, claimId) { res ->
                                        isClaiming = false
                                        res.onSuccess { credited ->
                                            claimedBcp = credited
                                            notice = null
                                        }.onFailure { err ->
                                            notice = err.localizedMessage ?: "Could not verify reward."
                                        }
                                    }
                                },
                                onDismissedWithoutReward = {
                                    notice = "Ad skipped or closed early — 0 BCP credited. Watch full ad to claim."
                                },
                                onFailedToShow = { msg ->
                                    notice = "$msg (0 BCP credited)"
                                }
                            )
                        },
                        containerColor = GoldDeepLight,
                        skirtColor = GoldSkirt,
                        height = 46.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quiz_watch_ad_claim_button")
                    )
                }
            },
            dismissContent = {
                if (claimedBcp == null) {
                    Arena3dSecondaryButton(
                        text = "Skip (0 BCP)",
                        enabled = !isClaiming,
                        onClick = advanceQuestion,
                        modifier = Modifier
                            .widthIn(min = 120.dp)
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
                        "Incorrect answer, but you still earn +$rewardBcp BCP once you watch the Rewarded Ad!"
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
                if (rule.rewardedAdEnabled && !adsReady && claimedBcp == null) {
                    Text(
                        text = "Rewarded Ads are paused — 0 BCP can be claimed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CoralDanger
                    )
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
