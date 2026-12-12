package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.SportsEsports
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.model.MiniGameKeys
import com.example.data.model.MiniGameRule
import com.example.data.model.MiniGamesConfigPayload
import com.example.data.model.QuizCategory
import com.example.data.model.QuizConfigPayload
import com.example.data.model.QuizQuestion
import com.example.domain.MiniGamePolicy
import com.example.domain.QuizPolicy
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dDialog
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dSecondaryButton
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.Arena3dToggleRow
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GamePointsSkirt
import com.example.ui.theme.GamePointsTeal
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent
import java.util.UUID

@Composable
fun AdminGameManagementSection(
    miniGamesConfig: MiniGamesConfigPayload,
    quizConfig: QuizConfigPayload,
    htmlGames: List<com.example.data.model.HtmlGameConfig> = emptyList(),
    onSaveMiniGamesConfig: (MiniGamesConfigPayload) -> Unit,
    onSaveQuizConfig: (QuizConfigPayload) -> Unit,
    onSaveHtmlGame: (com.example.data.model.HtmlGameConfig, (Result<Unit>) -> Unit) -> Unit = { _, cb -> cb(Result.success(Unit)) },
    onDeleteHtmlGame: (com.example.data.model.HtmlGameConfig) -> Unit = {}
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        MiniGamesSettingsCard(
            miniGamesConfig = miniGamesConfig,
            onSaveMiniGamesConfig = onSaveMiniGamesConfig
        )
        HtmlGamesManagerCard(
            htmlGames = htmlGames,
            onSaveHtmlGame = onSaveHtmlGame,
            onDeleteHtmlGame = onDeleteHtmlGame
        )
        QuizManagementCard(
            quizConfig = quizConfig,
            onSaveQuizConfig = onSaveQuizConfig
        )
    }
}

@Composable
private fun MiniGamesSettingsCard(
    miniGamesConfig: MiniGamesConfigPayload,
    onSaveMiniGamesConfig: (MiniGamesConfigPayload) -> Unit
) {
    val activeBuiltInKeys = remember {
        setOf(com.example.data.model.MiniGameKeys.TIC_TAC_TOE, com.example.data.model.MiniGameKeys.QUIZ)
    }
    var rules by remember(miniGamesConfig) {
        val merged = MiniGamesConfigPayload.defaultGames()
            .filter { it.gameKey in activeBuiltInKeys }
            .map { def -> miniGamesConfig.games.firstOrNull { it.gameKey == def.gameKey } ?: def }
        mutableStateOf(merged)
    }

    Arena3dCard(accentColor = GamePointsTeal, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Arena3dIconBadge(icon = Icons.Filled.SportsEsports, accent = GamePointsTeal, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            SectionHeader(
                title = "Built-in Games & Ad Controls",
                subtitle = "Manage Tic Tac Toe and Quiz rewards & ads",
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rules.forEachIndexed { idx, rule ->
                val isTimed = MiniGamePolicy.supportsCustomTimeLimit(rule.gameKey)
                Arena3dCard(
                    accentColor = if (rule.enabled) GamePointsTeal else MaterialTheme.colorScheme.outline,
                    elevation = 2.dp,
                    cornerRadius = 16.dp,
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rule.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (isTimed) "Timed Arcade (${rule.timeLimitSeconds}s)" else "No Time Limit",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StatusPill(
                            text = if (rule.enabled) "ENABLED" else "DISABLED",
                            containerColor = if (rule.enabled) EmeraldPrimary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (rule.enabled) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Arena3dToggleRow(
                        title = "Game Enabled",
                        checked = rule.enabled,
                        onCheckedChange = { checked ->
                            rules = rules.toMutableList().also { it[idx] = rule.copy(enabled = checked) }
                        },
                        icon = Icons.Filled.PowerSettingsNew,
                        accentColor = EmeraldPrimary
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Arena3dTextField(
                            value = rule.rewardBcp.toString(),
                            onValueChange = { raw ->
                                val parsed = (raw.toLongOrNull() ?: 0L).coerceIn(0L, 1000L)
                                rules = rules.toMutableList().also { it[idx] = rule.copy(rewardBcp = parsed) }
                            },
                            label = "Reward BCP",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("admin_game_reward_${rule.gameKey}")
                        )
                        if (isTimed) {
                            Arena3dTextField(
                                value = rule.timeLimitSeconds.toString(),
                                onValueChange = { raw ->
                                    val parsed = (raw.toLongOrNull() ?: 60L).coerceIn(10L, 600L)
                                    rules = rules.toMutableList().also { it[idx] = rule.copy(timeLimitSeconds = parsed) }
                                },
                                label = "Timer (sec)",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("admin_game_timer_${rule.gameKey}")
                            )
                        } else {
                            Arena3dTextField(
                                value = rule.dailyRewardLimit.toString(),
                                onValueChange = { raw ->
                                    val parsed = (raw.toLongOrNull() ?: 0L).coerceIn(0L, 500L)
                                    rules = rules.toMutableList().also { it[idx] = rule.copy(dailyRewardLimit = parsed) }
                                },
                                label = "Daily Cap (0=unlim)",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Arena3dToggleRow(
                        title = "Interstitial Ad on Open",
                        checked = rule.interstitialEnabled,
                        onCheckedChange = { checked ->
                            rules = rules.toMutableList().also { it[idx] = rule.copy(interstitialEnabled = checked) }
                        },
                        icon = Icons.Filled.OndemandVideo,
                        accentColor = IndigoAccent
                    )
                    Spacer(Modifier.height(6.dp))
                    Arena3dToggleRow(
                        title = "Rewarded Ad to Claim BCP",
                        checked = rule.rewardedAdEnabled,
                        onCheckedChange = { checked ->
                            rules = rules.toMutableList().also { it[idx] = rule.copy(rewardedAdEnabled = checked) }
                        },
                        icon = Icons.Filled.OndemandVideo,
                        accentColor = GoldAccent
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Tactile3dButton(
            text = "Save Game Settings",
            onClick = {
                val sanitized = rules.map { rule ->
                    rule.copy(
                        timeLimitSeconds = MiniGamePolicy.effectiveTimeLimitSeconds(rule.gameKey, rule.timeLimitSeconds)
                    )
                }
                onSaveMiniGamesConfig(MiniGamesConfigPayload(games = sanitized))
            },
            containerColor = GamePointsTeal,
            contentColor = Color.White,
            skirtColor = GamePointsSkirt,
            height = 46.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("admin_save_minigames_button")
        )
    }
}

@Composable
private fun QuizManagementCard(
    quizConfig: QuizConfigPayload,
    onSaveQuizConfig: (QuizConfigPayload) -> Unit
) {
    var categories by remember(quizConfig) {
        mutableStateOf(quizConfig.categories.ifEmpty { QuizConfigPayload.defaultCategories() })
    }
    var questions by remember(quizConfig) {
        mutableStateOf(quizConfig.questions.ifEmpty { QuizConfigPayload.defaultQuestions() })
    }
    var bannerEnabled by remember(quizConfig) { mutableStateOf(quizConfig.bannerEnabled) }
    var filterCatId by remember(categories) { mutableStateOf(categories.firstOrNull()?.id ?: "") }

    var editingCategory by remember { mutableStateOf<QuizCategory?>(null) }
    var showCategoryDialog by remember { mutableStateOf(false) }

    var editingQuestion by remember { mutableStateOf<QuizQuestion?>(null) }
    var showQuestionDialog by remember { mutableStateOf(false) }

    Arena3dCard(accentColor = IndigoAccent, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Arena3dIconBadge(icon = Icons.Filled.Quiz, accent = IndigoAccent, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            SectionHeader(
                title = "Quiz Categories & MCQs",
                subtitle = "${categories.size} categories • ${questions.size} questions",
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        Arena3dToggleRow(
            title = "Quiz Bottom Banner Ad",
            checked = bannerEnabled,
            onCheckedChange = { checked ->
                bannerEnabled = checked
                onSaveQuizConfig(QuizConfigPayload(bannerEnabled = checked, categories = categories, questions = questions))
            },
            icon = Icons.Filled.OndemandVideo,
            accentColor = IndigoAccent
        )

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Categories", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Arena3dCompactButton(
                text = "Add Category",
                icon = Icons.Filled.Add,
                filled = false,
                containerColor = IndigoAccent,
                onClick = {
                    editingCategory = null
                    showCategoryDialog = true
                },
                modifier = Modifier.testTag("admin_add_quiz_category_button")
            )
        }
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            categories.forEach { cat ->
                val count = questions.count { it.categoryId == cat.id }
                Arena3dCard(
                    accentColor = if (cat.enabled) EmeraldPrimary else MaterialTheme.colorScheme.outline,
                    elevation = 1.dp,
                    cornerRadius = 14.dp,
                    contentPadding = PaddingValues(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${cat.name} ($count Qs)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            if (cat.description.isNotBlank()) {
                                Text(cat.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Arena3dCompactButton(
                                text = "Edit",
                                icon = Icons.Filled.Edit,
                                filled = false,
                                onClick = {
                                    editingCategory = cat
                                    showCategoryDialog = true
                                }
                            )
                            Arena3dCompactButton(
                                text = if (cat.enabled) "ON" else "OFF",
                                filled = cat.enabled,
                                containerColor = if (cat.enabled) EmeraldPrimary else GoldAccent,
                                contentColor = Color.White,
                                onClick = {
                                    val updated = categories.map { if (it.id == cat.id) it.copy(enabled = !it.enabled) else it }
                                    categories = updated
                                    onSaveQuizConfig(QuizConfigPayload(bannerEnabled, updated, questions))
                                }
                            )
                            if (categories.size > 1) {
                                Arena3dCompactButton(
                                    text = "Del",
                                    icon = Icons.Filled.Delete,
                                    filled = false,
                                    containerColor = CoralDanger,
                                    onClick = {
                                        val updatedCats = categories.filterNot { it.id == cat.id }
                                        val updatedQs = questions.filterNot { it.categoryId == cat.id }
                                        categories = updatedCats
                                        questions = updatedQs
                                        if (filterCatId == cat.id) filterCatId = updatedCats.firstOrNull()?.id ?: ""
                                        onSaveQuizConfig(QuizConfigPayload(bannerEnabled, updatedCats, updatedQs))
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("MCQ Questions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Arena3dCompactButton(
                text = "Add Question",
                icon = Icons.Filled.Add,
                filled = true,
                containerColor = IndigoAccent,
                contentColor = Color.White,
                onClick = {
                    editingQuestion = null
                    showQuestionDialog = true
                },
                modifier = Modifier.testTag("admin_add_quiz_question_button")
            )
        }
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(categories, key = { it.id }) { cat ->
                Arena3dPillTab(
                    selected = filterCatId == cat.id,
                    label = cat.name,
                    icon = Icons.Filled.Category,
                    selectedColor = IndigoAccent,
                    selectedSecondaryColor = IndigoAccent,
                    onClick = { filterCatId = cat.id }
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        val filteredQuestions = questions.filter { filterCatId.isBlank() || it.categoryId == filterCatId }
        if (filteredQuestions.isEmpty()) {
            EmptyStateCard("No Questions in Category", "Tap Add Question to add 4-option MCQs for this category.")
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                filteredQuestions.forEach { q ->
                    val correctText = q.options.getOrNull(q.correctIndex) ?: ""
                    Arena3dCard(
                        accentColor = if (q.enabled) IndigoAccent else MaterialTheme.colorScheme.outline,
                        elevation = 1.dp,
                        cornerRadius = 14.dp,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = q.question,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            StatusPill(
                                text = if (q.enabled) "ON" else "OFF",
                                containerColor = if (q.enabled) EmeraldPrimary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (q.enabled) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Answer (${'A' + q.correctIndex.coerceIn(0, 3)}): $correctText",
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Arena3dCompactButton(
                                text = "Edit",
                                icon = Icons.Filled.Edit,
                                filled = false,
                                onClick = {
                                    editingQuestion = q
                                    showQuestionDialog = true
                                }
                            )
                            Arena3dCompactButton(
                                text = if (q.enabled) "Disable" else "Enable",
                                filled = false,
                                containerColor = if (q.enabled) GoldAccent else EmeraldPrimary,
                                onClick = {
                                    val updated = questions.map { if (it.id == q.id) it.copy(enabled = !it.enabled) else it }
                                    questions = updated
                                    onSaveQuizConfig(QuizConfigPayload(bannerEnabled, categories, updated))
                                }
                            )
                            Arena3dCompactButton(
                                text = "Delete",
                                icon = Icons.Filled.Delete,
                                filled = false,
                                containerColor = CoralDanger,
                                onClick = {
                                    val updated = questions.filterNot { it.id == q.id }
                                    questions = updated
                                    onSaveQuizConfig(QuizConfigPayload(bannerEnabled, categories, updated))
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCategoryDialog) {
        var name by remember(editingCategory) { mutableStateOf(editingCategory?.name ?: "") }
        var desc by remember(editingCategory) { mutableStateOf(editingCategory?.description ?: "") }
        val draft = QuizCategory(
            id = editingCategory?.id ?: "cat_${UUID.randomUUID().toString().replace("-", "").take(8)}",
            name = name.trim(),
            description = desc.trim(),
            enabled = editingCategory?.enabled ?: true,
            displayOrder = editingCategory?.displayOrder ?: categories.size
        )
        val valid = QuizPolicy.validateCategory(draft).isSuccess
        Arena3dDialog(
            title = if (editingCategory == null) "Add Quiz Category" else "Edit Category",
            onDismissRequest = { showCategoryDialog = false },
            confirmContent = {
                Tactile3dButton(
                    text = "Save Category",
                    enabled = valid,
                    onClick = {
                        val updated = if (editingCategory == null) {
                            categories + draft
                        } else {
                            categories.map { if (it.id == draft.id) draft else it }
                        }
                        categories = updated
                        filterCatId = draft.id
                        onSaveQuizConfig(QuizConfigPayload(bannerEnabled, updated, questions))
                        showCategoryDialog = false
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    skirtColor = BrandBlueSkirt,
                    height = 44.dp,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissContent = {
                Arena3dSecondaryButton(text = "Cancel", onClick = { showCategoryDialog = false })
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(value = name, onValueChange = { name = it }, label = "Category Name (e.g., Science)")
                Arena3dTextField(value = desc, onValueChange = { desc = it }, label = "Short Description")
            }
        }
    }

    if (showQuestionDialog) {
        var selectedCatId by remember(editingQuestion, filterCatId) {
            mutableStateOf(editingQuestion?.categoryId ?: filterCatId.ifBlank { categories.firstOrNull()?.id ?: "" })
        }
        var qText by remember(editingQuestion) { mutableStateOf(editingQuestion?.question ?: "") }
        var optA by remember(editingQuestion) { mutableStateOf(editingQuestion?.options?.getOrNull(0) ?: "") }
        var optB by remember(editingQuestion) { mutableStateOf(editingQuestion?.options?.getOrNull(1) ?: "") }
        var optC by remember(editingQuestion) { mutableStateOf(editingQuestion?.options?.getOrNull(2) ?: "") }
        var optD by remember(editingQuestion) { mutableStateOf(editingQuestion?.options?.getOrNull(3) ?: "") }
        var correctIdx by remember(editingQuestion) { mutableIntStateOf(editingQuestion?.correctIndex ?: 0) }

        val draft = QuizQuestion(
            id = editingQuestion?.id ?: "q_${UUID.randomUUID().toString().replace("-", "").take(8)}",
            categoryId = selectedCatId,
            question = qText.trim(),
            options = listOf(optA.trim(), optB.trim(), optC.trim(), optD.trim()),
            correctIndex = correctIdx.coerceIn(0, 3),
            enabled = editingQuestion?.enabled ?: true
        )
        val valid = QuizPolicy.validateQuestion(draft).isSuccess

        Arena3dDialog(
            title = if (editingQuestion == null) "Add MCQ Question" else "Edit Question",
            onDismissRequest = { showQuestionDialog = false },
            confirmContent = {
                Tactile3dButton(
                    text = "Save Question",
                    enabled = valid,
                    onClick = {
                        val updated = if (editingQuestion == null) {
                            questions + draft
                        } else {
                            questions.map { if (it.id == draft.id) draft else it }
                        }
                        questions = updated
                        filterCatId = draft.categoryId
                        onSaveQuizConfig(QuizConfigPayload(bannerEnabled, categories, updated))
                        showQuestionDialog = false
                    },
                    containerColor = IndigoAccent,
                    skirtColor = BrandBlueSkirt,
                    height = 44.dp,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissContent = {
                Arena3dSecondaryButton(text = "Cancel", onClick = { showQuestionDialog = false })
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(categories, key = { it.id }) { cat ->
                        Arena3dPillTab(
                            selected = selectedCatId == cat.id,
                            label = cat.name,
                            onClick = { selectedCatId = cat.id }
                        )
                    }
                }
                Arena3dTextField(value = qText, onValueChange = { qText = it }, label = "Question", singleLine = false, minLines = 2)
                Arena3dTextField(value = optA, onValueChange = { optA = it }, label = "Option A")
                Arena3dTextField(value = optB, onValueChange = { optB = it }, label = "Option B")
                Arena3dTextField(value = optC, onValueChange = { optC = it }, label = "Option C")
                Arena3dTextField(value = optD, onValueChange = { optD = it }, label = "Option D")
                Text("Correct Option", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("A", "B", "C", "D").forEachIndexed { idx, letter ->
                        Arena3dPillTab(
                            selected = correctIdx == idx,
                            label = letter,
                            selectedColor = EmeraldPrimary,
                            selectedSecondaryColor = EmeraldPrimary,
                            onClick = { correctIdx = idx },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
