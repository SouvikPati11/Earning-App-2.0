package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.UiState
import com.example.data.model.ChampionProgressItem
import com.example.data.model.CmsPageConfig
import com.example.data.model.DiamondConfigPayload
import com.example.data.model.DiamondWallet
import com.example.data.model.EarningTask
import com.example.data.model.SubmissionStatus
import com.example.data.model.TaskCategoriesConfigPayload
import com.example.data.model.TaskLifecycleStatus
import com.example.data.model.TaskSubmission
import com.example.data.model.TaskVerificationMode
import com.example.domain.TaskFilterLogic
import com.example.ui.components.TaskCategoryVisuals
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dDialog
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.BcpToDiamondConvertDialog
import com.example.ui.components.CreateTaskWithDiamondDialog
import com.example.ui.components.DiamondBalanceCard
import com.example.ui.components.YouTubeTaskPlayerCard
import com.example.ui.components.Arena3dPageHeroHeader
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dSecondaryButton
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ShimmerPlaceholder
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt
import com.example.ui.theme.GoldAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private enum class TaskFilter(val label: String) {
    AVAILABLE("Available"),
    YOUTUBE("YouTube"),
    CHAMPIONS("Champions"),
    PENDING("Pending"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    COMPLETED("Completed")
}

internal fun decodeProofImageBitmap(proofUrl: String): ImageBitmap? {
    if (!proofUrl.startsWith("data:image")) return null
    val commaIdx = proofUrl.indexOf(',')
    if (commaIdx < 0 || commaIdx >= proofUrl.lastIndex) return null
    return try {
        val rawBytes = Base64.decode(proofUrl.substring(commaIdx + 1), Base64.DEFAULT)
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)?.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}

internal fun encodeProofImageToDataUri(
    context: Context,
    uri: Uri,
    maxDimension: Int = 720,
    quality: Int = 72
): String? {
    return try {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sample = 1
        while (maxSide / sample > maxDimension) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return null
        val scaled = if (maxOf(decoded.width, decoded.height) > maxDimension) {
            val scale = maxDimension.toFloat() / maxOf(decoded.width, decoded.height).toFloat()
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true
            ).also { if (it !== decoded) decoded.recycle() }
        } else decoded
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        scaled.recycle()
        val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        "data:image/jpeg;base64,$b64"
    } catch (_: Exception) {
        null
    }
}

@Composable
fun TasksScreen(
    tasksState: UiState<List<EarningTask>>,
    submissions: List<TaskSubmission>,
    diamondWallet: DiamondWallet = DiamondWallet(),
    diamondConfig: DiamondConfigPayload = DiamondConfigPayload(),
    taskCategoriesConfig: TaskCategoriesConfigPayload = TaskCategoriesConfigPayload().normalized(),
    availableBcp: Long = 0L,
    champions: List<ChampionProgressItem> = emptyList(),
    championsLoading: Boolean = false,
    championsError: String? = null,
    cmsPage: CmsPageConfig = CmsPageConfig(),
    tasksEnabled: Boolean = true,
    inFlightActions: Set<String> = emptySet(),
    claimingSubmissionId: String? = null,
    onSubmitTask: (EarningTask, String, String, String, () -> Unit) -> Unit,
    onStartYouTubeWatchSession: suspend (taskId: String) -> Result<com.example.data.remote.YouTubeWatchStartResponse> = {
        Result.failure(IllegalStateException("Watch session service not configured."))
    },
    onHeartbeatYouTubeWatchSession: suspend (sessionId: String, isPlaying: Boolean, playerTimeSeconds: Double?) -> Result<com.example.data.remote.YouTubeWatchHeartbeatResponse> = { _, _, _ ->
        Result.failure(IllegalStateException("Watch session service not configured."))
    },
    onCompleteYouTubeWatchSession: suspend (taskId: String, sessionId: String) -> Result<com.example.data.remote.TaskClaimResponse> = { _, _ ->
        Result.failure(IllegalStateException("Watch session service not configured."))
    },
    onCancelYouTubeWatchSession: (sessionId: String) -> Unit = {},
    onConvertBcpToDiamond: (Long, (Result<String>) -> Unit) -> Unit = { _, _ -> },
    onRefreshChampions: () -> Unit = {},
    onClaimChampion: (String) -> Unit = {},
    onCreateTaskWithDiamond: (
        idempotencyKey: String,
        title: String,
        description: String,
        instructions: String,
        category: String,
        requiredParticipants: Long,
        diamondCostPerParticipant: Long,
        externalUrl: String,
        isYoutubeTask: Boolean,
        requiresScreenshot: Boolean,
        requiresText: Boolean,
        requiresReference: Boolean,
        requiresUrl: Boolean,
        onResult: (Result<String>) -> Unit
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> }
) {
    var selectedFilter by remember { mutableStateOf(TaskFilter.AVAILABLE) }
    var activeTask by remember { mutableStateOf<EarningTask?>(null) }
    var showCreateTaskDialog by remember { mutableStateOf(false) }
    var showConvertDialog by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val allTasks = (tasksState as? UiState.Success)?.data ?: emptyList()

    val availableTasks = remember(allTasks, submissions) {
        allTasks.filter { task ->
            val status = TaskFilterLogic.classifyTaskStatus(task.id, submissions)
            status == TaskLifecycleStatus.AVAILABLE || status == TaskLifecycleStatus.REJECTED
        }
    }
    val youtubeTasks = remember(availableTasks) {
        availableTasks.filter {
            it.isYouTubeViewsTask() || it.isYoutubeTask || it.category.contains("YouTube", ignoreCase = true)
        }
    }

    val pendingSubmissions = remember(submissions) {
        submissions.filter { it.status == SubmissionStatus.PENDING.name }
    }
    val approvedSubmissions = remember(submissions) {
        submissions.filter { it.status == SubmissionStatus.APPROVED.name }
    }
    val claimedSubmissions = remember(submissions) {
        submissions.filter { it.status == SubmissionStatus.CLAIMED.name }
    }
    val rejectedSubmissions = remember(submissions) {
        submissions.filter { it.status == SubmissionStatus.REJECTED.name }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Arena3dPageHeroHeader(
                title = cmsPage.heading.ifBlank { "Tasks" },
                subtitle = cmsPage.description.ifBlank { "Complete missions to earn BCP Points" },
                icon = Icons.Filled.Assignment,
                badgeText = "${availableTasks.size} OPEN",
                badgeColor = GoldAccent
            )
            Spacer(Modifier.height(10.dp))
            DiamondBalanceCard(
                diamondWallet = diamondWallet,
                taskFeeDiamonds = diamondConfig.taskCreationFeeDiamonds,
                actionLabel = "Create Task",
                actionTestTag = "create_task_diamond_button",
                onActionClick = { showCreateTaskDialog = true },
                secondaryActionLabel = if (diamondConfig.conversionEnabled) "Convert BCP → 💎" else null,
                onSecondaryActionClick = if (diamondConfig.conversionEnabled) {
                    { showConvertDialog = true }
                } else null
            )
            if (!tasksEnabled) {
                Spacer(Modifier.height(10.dp))
                Arena3dCard(
                    cornerRadius = 16.dp,
                    elevation = 3.dp,
                    accentColor = GoldAccent,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Text(
                        text = "Tasks are temporarily paused by Admin.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(TaskFilter.entries) { filter ->
                    val count = when (filter) {
                        TaskFilter.AVAILABLE -> availableTasks.size
                        TaskFilter.YOUTUBE -> youtubeTasks.size
                        TaskFilter.CHAMPIONS -> champions.size
                        TaskFilter.PENDING -> pendingSubmissions.size
                        TaskFilter.APPROVED -> approvedSubmissions.size
                        TaskFilter.REJECTED -> rejectedSubmissions.size
                        TaskFilter.COMPLETED -> claimedSubmissions.size
                    }
                    Arena3dPillTab(
                        selected = selectedFilter == filter,
                        label = "${filter.label} ($count)",
                        onClick = { selectedFilter = filter },
                        modifier = Modifier.testTag("tasks_filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        when (selectedFilter) {
            TaskFilter.CHAMPIONS -> {
                item {
                    ChampionsSection(
                        champions = champions,
                        isLoading = championsLoading,
                        inFlightActions = inFlightActions,
                        onRefresh = onRefreshChampions,
                        onClaim = onClaimChampion,
                        errorMessage = championsError
                    )
                }
            }

            TaskFilter.AVAILABLE, TaskFilter.YOUTUBE -> {
                val displayedTasks = if (selectedFilter == TaskFilter.YOUTUBE) youtubeTasks else availableTasks
                if (tasksState is UiState.Loading) {
                    items(3) { ShimmerPlaceholder(height = 120.dp) }
                } else if (displayedTasks.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = if (selectedFilter == TaskFilter.YOUTUBE) "No YouTube Video Tasks" else "No Open Tasks",
                            message = if (selectedFilter == TaskFilter.YOUTUBE) {
                                "Eligible YouTube Video tasks approved by Admin appear here."
                            } else {
                                "Check back soon for new tasks, or check Pending, Approved, and Completed tabs."
                            }
                        )
                    }
                } else {
                    items(displayedTasks, key = { it.id }) { task ->
                        val lifecycleStatus = TaskFilterLogic.classifyTaskStatus(task.id, submissions)
                        val wasRejected = lifecycleStatus == TaskLifecycleStatus.REJECTED
                        val isAuto = task.verificationModeEnum() == TaskVerificationMode.AUTOMATIC
                        val isYtViews = task.isYouTubeViewsTask()
                        val isYoutube = isYtViews || task.isYoutubeTask || task.category.contains("YouTube", ignoreCase = true)
                        val categoryVisual = TaskCategoryVisuals.forCategory(task.categoryKey.ifBlank { task.category })
                        val resolvedCategory = taskCategoriesConfig.resolve(task.categoryKey.ifBlank { task.category })
                        val diamondDisplay = if (task.diamondCostPerParticipant > 0L) task.diamondCostPerParticipant else resolvedCategory?.diamondRewardPerParticipant ?: 0L
                        Arena3dCard(
                            cornerRadius = 20.dp,
                            elevation = 5.dp,
                            accentColor = categoryVisual.tint,
                            contentPadding = PaddingValues(16.dp),
                            enabled = tasksEnabled,
                            onClick = { activeTask = task },
                            modifier = Modifier.testTag("task_card_${task.id}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val isUserCreated = task.paidWithDiamonds || task.createdByUserId.isNotBlank()
                                    StatusPill(
                                        text = if (isUserCreated) "USER TASK" else "ADMIN TASK",
                                        containerColor = if (isUserCreated) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = if (isUserCreated) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    StatusPill(
                                        text = when {
                                            isYtViews -> "${task.resolvedAutoViewSeconds()}s VIEW"
                                            isYoutube -> "YOUTUBE"
                                            isAuto -> "INSTANT"
                                            else -> "SCREENSHOT"
                                        },
                                        containerColor = if (isAuto || isYtViews) EmeraldPrimary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.tertiaryContainer,
                                        contentColor = if (isAuto || isYtViews) EmeraldPrimary else MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                    if (task.paidWithDiamonds && task.requiredParticipants > 0L) {
                                        StatusPill(
                                            text = "${task.completedParticipants}/${task.requiredParticipants} filled",
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (wasRejected) {
                                        StatusPill(
                                            text = "RETRY ALLOWED",
                                            containerColor = MaterialTheme.colorScheme.errorContainer,
                                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                }
                                StatusPill(
                                    text = "+${task.rewardBcp} BCP",
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Arena3dIconBadge(
                                    icon = categoryVisual.icon,
                                    accent = categoryVisual.tint,
                                    contentDescription = task.category.ifBlank { "Task" },
                                    size = 42.dp,
                                    iconSize = 20.dp
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(task.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    if (task.category.isNotBlank()) {
                                        val diamondText = if (diamondDisplay > 0L) " • 💎 $diamondDisplay" else ""
                                        Text(
                                            text = "${task.category}$diamondText",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = categoryVisual.tint,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = task.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Tactile3dButton(
                                text = when {
                                    wasRejected -> "Resubmit"
                                    isAuto -> "Complete (+${task.rewardBcp} BCP)"
                                    else -> cmsPage.buttonLabel.ifBlank { "Open Task" }
                                },
                                onClick = { activeTask = task },
                                enabled = tasksEnabled,
                                containerColor = if (isAuto) EmeraldPrimary else MaterialTheme.colorScheme.primary,
                                skirtColor = if (isAuto) EmeraldSkirt else BrandBlueSkirt,
                                height = 42.dp,
                                cornerRadius = 12.dp,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            TaskFilter.COMPLETED -> {
                if (claimedSubmissions.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No Completed Tasks Yet",
                            message = "Claimed and credited tasks appear here."
                        )
                    }
                } else {
                    items(claimedSubmissions, key = { it.id }) { sub ->
                        SubmissionCard(sub = sub, completedBanner = true)
                    }
                }
            }

            else -> {
                val filteredSubmissions = when (selectedFilter) {
                    TaskFilter.PENDING -> pendingSubmissions
                    TaskFilter.APPROVED -> approvedSubmissions
                    TaskFilter.REJECTED -> rejectedSubmissions
                    else -> emptyList()
                }
                if (filteredSubmissions.isEmpty()) {
                    item {
                        EmptyStateCard(
                            title = "No ${selectedFilter.label} Submissions",
                            message = if (selectedFilter == TaskFilter.APPROVED) {
                                "Approved tasks awaiting automatic BCP credit appear here."
                            } else {
                                "Track your task review updates here."
                            }
                        )
                    }
                } else {
                    items(filteredSubmissions, key = { it.id }) { sub ->
                        val matchingTask = allTasks.firstOrNull { it.id == sub.taskId }
                        SubmissionCard(
                            sub = sub,
                            completedBanner = sub.status == SubmissionStatus.CLAIMED.name,
                            onRetryRejected = if (sub.status == SubmissionStatus.REJECTED.name && matchingTask != null && TaskFilterLogic.canSubmitTask(matchingTask, submissions).isSuccess && tasksEnabled) {
                                { activeTask = matchingTask }
                            } else null
                        )
                    }
                }
            }
        }
    }

    activeTask?.let { task ->
        val isAuto = task.verificationModeEnum() == TaskVerificationMode.AUTOMATIC
        val isYtViews = task.isYouTubeViewsTask()
        val requiredViewSeconds = task.resolvedAutoViewSeconds()
        val resolvedYtId = task.resolvedYouTubeVideoId()
        val categoryVisual = TaskCategoryVisuals.forCategory(task.categoryKey.ifBlank { task.category })
        var answer by remember(task.id) { mutableStateOf("") }
        var screenshotDataUri by remember(task.id) { mutableStateOf("") }
        var isEncodingImage by remember(task.id) { mutableStateOf(false) }
        var imageError by remember(task.id) { mutableStateOf<String?>(null) }
        var watchedSeconds by remember(task.id) { mutableIntStateOf(0) }
        var playerReady by remember(task.id) { mutableStateOf(false) }
        var isPlaying by remember(task.id) { mutableStateOf(false) }
        var isBuffering by remember(task.id) { mutableStateOf(false) }
        var playerTimeSec by remember(task.id) { mutableStateOf(0.0) }
        var playerError by remember(task.id) { mutableStateOf<String?>(null) }
        var isForeground by remember(task.id) { mutableStateOf(true) }
        var watchSessionId by remember(task.id) { mutableStateOf<String?>(null) }
        var sessionRequiredSeconds by remember(task.id) { mutableIntStateOf(requiredViewSeconds) }
        var sessionCompleteTriggered by remember(task.id) { mutableStateOf(false) }
        var ytStatusText by remember(task.id) { mutableStateOf<String?>(null) }
        var ytError by remember(task.id) { mutableStateOf<String?>(null) }
        var ytCreditedBcp by remember(task.id) { mutableStateOf<Long?>(null) }
        var ytIsProcessing by remember(task.id) { mutableStateOf(false) }
        val lifecycleOwner = LocalLifecycleOwner.current

        DisposableEffect(lifecycleOwner, task.id, isYtViews) {
            if (!isYtViews) return@DisposableEffect onDispose { }
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> isForeground = true
                    Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                        isForeground = false
                        isPlaying = false
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                val sid = watchSessionId
                if (!sid.isNullOrBlank() && ytCreditedBcp == null) {
                    onCancelYouTubeWatchSession(sid)
                }
            }
        }

        // Start a server-controlled active-playback watch session (NO AD).
        LaunchedEffect(task.id, isYtViews, resolvedYtId) {
            if (!isYtViews || resolvedYtId.isBlank()) return@LaunchedEffect
            ytError = null
            ytStatusText = "Starting secure watch session..."
            onStartYouTubeWatchSession(task.id)
                .onSuccess { resp ->
                    if (resp.alreadyClaimed) {
                        ytCreditedBcp = resp.rewardBcp.coerceAtLeast(0L)
                        watchedSeconds = resp.requiredSeconds.coerceAtLeast(requiredViewSeconds)
                        ytStatusText = "Already credited (+${resp.rewardBcp} BCP)."
                        activeTask = null
                        selectedFilter = TaskFilter.COMPLETED
                    } else {
                        watchSessionId = resp.sessionId
                        sessionRequiredSeconds = resp.requiredSeconds.coerceAtLeast(15)
                        watchedSeconds = resp.accumulatedPlayedSeconds.coerceAtLeast(0)
                        ytStatusText = "Tap Play on the video to start your ${sessionRequiredSeconds}s countdown."
                    }
                }
                .onFailure { err ->
                    ytStatusText = null
                    ytError = err.localizedMessage ?: "Could not start watch session."
                }
        }

        val isSubmitting = "task_${task.id}" in inFlightActions ||
            "ytv_claim_${task.id}" in inFlightActions ||
            claimingSubmissionId == task.id ||
            ytIsProcessing

        val activelyCounting = isYtViews &&
            !watchSessionId.isNullOrBlank() &&
            isPlaying &&
            !isBuffering &&
            isForeground &&
            playerError.isNullOrBlank() &&
            ytCreditedBcp == null &&
            watchedSeconds < sessionRequiredSeconds

        // Immediately sync state transitions (play / pause / buffer / background) with server.
        LaunchedEffect(watchSessionId, activelyCounting) {
            val sid = watchSessionId ?: return@LaunchedEffect
            if (ytCreditedBcp != null || sessionCompleteTriggered) return@LaunchedEffect
            onHeartbeatYouTubeWatchSession(sid, activelyCounting, playerTimeSec)
                .onSuccess { resp ->
                    watchedSeconds = maxOf(watchedSeconds, resp.accumulatedPlayedSeconds)
                    if (resp.readyToComplete) {
                        watchedSeconds = sessionRequiredSeconds
                    }
                }
                .onFailure { err ->
                    if (activelyCounting) {
                        ytError = err.localizedMessage ?: "Watch sync interrupted."
                    }
                }
        }

        // Strict active-playback countdown + periodic 5s server heartbeats.
        LaunchedEffect(watchSessionId, activelyCounting, sessionRequiredSeconds) {
            val sid = watchSessionId ?: return@LaunchedEffect
            if (!activelyCounting) return@LaunchedEffect
            var tickSinceBeat = 0
            while (activelyCounting && watchedSeconds < sessionRequiredSeconds && ytCreditedBcp == null) {
                delay(1000L)
                if (!activelyCounting) break
                watchedSeconds = (watchedSeconds + 1).coerceAtMost(sessionRequiredSeconds)
                tickSinceBeat += 1
                if (tickSinceBeat >= 5 || watchedSeconds >= sessionRequiredSeconds) {
                    tickSinceBeat = 0
                    onHeartbeatYouTubeWatchSession(sid, true, playerTimeSec)
                        .onSuccess { resp ->
                            watchedSeconds = maxOf(resp.accumulatedPlayedSeconds, watchedSeconds.coerceAtMost(sessionRequiredSeconds))
                            if (resp.readyToComplete) {
                                watchedSeconds = sessionRequiredSeconds
                            }
                        }
                        .onFailure { err ->
                            ytError = err.localizedMessage ?: "Could not verify watch progress."
                        }
                }
            }
        }

        // Auto-credit exact BCP reward immediately upon completing verified active playback (NO AD, NO Claim button).
        val completeYouTubeWatch: () -> Unit = {
            val sid = watchSessionId
            if (!sid.isNullOrBlank() && !ytIsProcessing && ytCreditedBcp == null) {
                ytIsProcessing = true
                ytError = null
                ytStatusText = "Verifying active playback & crediting +${task.rewardBcp} BCP..."
                scope.launch {
                    onHeartbeatYouTubeWatchSession(sid, false, playerTimeSec)
                    val res = onCompleteYouTubeWatchSession(task.id, sid)
                    ytIsProcessing = false
                    res.onSuccess { resp ->
                        val credited = resp.rewardBcp.coerceAtLeast(0L)
                        if (credited > 0L || resp.alreadyClaimed) {
                            ytCreditedBcp = credited
                            ytStatusText = resp.message.ifBlank { "+$credited BCP credited automatically!" }
                            ytError = null
                            activeTask = null
                            selectedFilter = TaskFilter.COMPLETED
                        } else {
                            ytStatusText = null
                            ytError = "Server returned 0 BCP. No reward was credited."
                        }
                    }.onFailure { err ->
                        ytStatusText = null
                        ytError = err.localizedMessage ?: "Could not complete reward automatically. Please keep watching and retry."
                        sessionCompleteTriggered = false
                    }
                }
            }
        }

        LaunchedEffect(task.id, isYtViews, watchSessionId, watchedSeconds, sessionRequiredSeconds) {
            if (isYtViews && !watchSessionId.isNullOrBlank() && watchedSeconds >= sessionRequiredSeconds && !sessionCompleteTriggered && ytCreditedBcp == null) {
                sessionCompleteTriggered = true
                completeYouTubeWatch()
            }
        }

        val photoPickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            if (uri != null) {
                isEncodingImage = true
                imageError = null
                scope.launch {
                    val encoded = withContext(Dispatchers.IO) {
                        encodeProofImageToDataUri(context, uri)
                    }
                    if (encoded != null) {
                        screenshotDataUri = encoded
                    } else {
                        imageError = "Unable to process selected screenshot."
                    }
                    isEncodingImage = false
                }
            }
        }

        val inputValidation = remember(task, answer, screenshotDataUri, isYtViews) {
            if (isYtViews) Result.success(Unit)
            else TaskFilterLogic.validateSubmissionInputs(task, answer, screenshotDataUri)
        }
        val previewBitmap = remember(screenshotDataUri) {
            decodeProofImageBitmap(screenshotDataUri)
        }

        Arena3dDialog(
            title = task.title,
            subtitle = "+${task.rewardBcp} BCP • ${
                when {
                    isYtViews -> "Watch ${sessionRequiredSeconds}s • Auto-Credit (No Ad)"
                    isAuto -> "Automatic Verification"
                    else -> "Manual Admin Approval (Auto-Credit)"
                }
            }",
            icon = categoryVisual.icon,
            accentColor = if (isAuto || isYtViews) EmeraldPrimary else categoryVisual.tint,
            onDismissRequest = { if (!isSubmitting && !isEncodingImage) activeTask = null },
            dismissContent = {
                Arena3dSecondaryButton(
                    text = "Close",
                    onClick = { activeTask = null },
                    enabled = !isSubmitting && !isEncodingImage
                )
            },
            confirmContent = if (isYtViews) {
                null
            } else {
                {
                    Tactile3dButton(
                        text = when {
                            isSubmitting -> "Submitting..."
                            isAuto -> "Complete (+${task.rewardBcp} BCP)"
                            else -> "Submit Proof"
                        },
                        onClick = {
                            val finalAnswer = if (isAuto) "Completed" else answer.trim()
                            onSubmitTask(task, finalAnswer, "", screenshotDataUri) {
                                activeTask = null
                                selectedFilter = if (isAuto) TaskFilter.COMPLETED else TaskFilter.PENDING
                            }
                        },
                        enabled = !isSubmitting && !isEncodingImage && inputValidation.isSuccess,
                        isLoading = isSubmitting,
                        containerColor = if (isAuto) EmeraldPrimary else MaterialTheme.colorScheme.primary,
                        skirtColor = if (isAuto) EmeraldSkirt else BrandBlueSkirt,
                        height = 44.dp,
                        modifier = Modifier
                            .widthIn(min = 160.dp)
                            .testTag("submit_task_confirm_button")
                    )
                }
            }
        ) {
            val detailCopy = task.instructions.ifBlank { task.description }
            if (detailCopy.isNotBlank()) {
                Text(
                    text = detailCopy,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val isUserCreated = task.paidWithDiamonds || task.createdByUserId.isNotBlank()
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("task_reward_terms_card")
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Reward Terms • ${if (isUserCreated) "User Task" else "Admin Task"}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = when {
                            isYtViews ->
                                "Watch the video inside BCP Arena for ${sessionRequiredSeconds} seconds of active playback. No ad, no screenshot, no Submit or Claim button, and no Admin approval required — +${task.rewardBcp} BCP credits automatically when ${sessionRequiredSeconds}s completes. Countdown pauses if paused, buffering, or backgrounded. In-app task rewards do not guarantee YouTube public view counts."
                            isAuto ->
                                "Credits +${task.rewardBcp} BCP automatically once completed."
                            else ->
                                "Reward: +${task.rewardBcp} BCP (${if (task.withdrawableEligible) "withdrawable-eligible" else "non-withdrawable bonus"}). Credits automatically upon Admin approval — no additional claim button or ad required."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            if ((isYtViews || task.isYoutubeTask || task.category.contains("YouTube", ignoreCase = true)) && resolvedYtId.isNotBlank()) {
                YouTubeTaskPlayerCard(
                    videoId = resolvedYtId,
                    title = task.title,
                    shouldPause = !isForeground,
                    autoViewNotice = if (isYtViews) {
                        "Countdown tracks active playback only (pauses when paused, buffering, or backgrounded). In-app task rewards do not guarantee external YouTube public view counts."
                    } else null,
                    onPlayerReadyChanged = { ready -> playerReady = ready },
                    onPlaybackStateChanged = { playing, buffering, currentTime ->
                        isPlaying = playing
                        isBuffering = buffering
                        playerTimeSec = currentTime
                    },
                    onPlaybackError = { err ->
                        playerError = err
                        if (err != null) {
                            isPlaying = false
                            ytError = err
                        }
                    }
                )
            } else if (task.externalUrl.isNotBlank()) {
                Arena3dSecondaryButton(
                    text = "Open Task Link",
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    onClick = {
                        try { uriHandler.openUri(task.externalUrl) } catch (_: Exception) { }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("task_open_link_button")
                )
            }

            if (isYtViews) {
                val targetSecs = sessionRequiredSeconds.coerceAtLeast(1)
                val progress = (watchedSeconds.toFloat() / targetSecs.toFloat()).coerceIn(0f, 1f)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("youtube_view_timer_card")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Timer,
                                    contentDescription = "Active playback timer",
                                    tint = if (watchedSeconds >= targetSecs) EmeraldPrimary else MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = when {
                                        isSubmitting -> "Crediting +${task.rewardBcp} BCP..."
                                        !playerError.isNullOrBlank() -> "Playback error"
                                        watchedSeconds >= targetSecs -> "Completed — crediting reward"
                                        !isForeground -> "Paused (app in background)"
                                        isBuffering -> "Paused (buffering...)"
                                        activelyCounting -> "Playing — counting active time"
                                        !playerReady -> "Loading video player..."
                                        else -> "Paused — press Play to continue"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "${watchedSeconds.coerceAtMost(targetSecs)}s / ${targetSecs}s",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (watchedSeconds >= targetSecs) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        LinearProgressIndicator(
                            progress = { progress },
                            color = if (watchedSeconds >= targetSecs) EmeraldPrimary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp))
                        )
                        if (!ytStatusText.isNullOrBlank()) {
                            Text(
                                text = ytStatusText.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = EmeraldPrimary
                            )
                        }
                        if (!ytError.isNullOrBlank()) {
                            Text(
                                text = ytError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = CoralDanger
                            )
                        }
                    }
                }
            } else if (!isAuto) {
                if (task.requiresScreenshot) {
                    Arena3dSecondaryButton(
                        text = when {
                            isEncodingImage -> "Processing Screenshot..."
                            screenshotDataUri.isNotBlank() -> "Change Screenshot"
                            else -> "Upload Screenshot Proof *"
                        },
                        icon = Icons.Filled.Image,
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !isEncodingImage && !isSubmitting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("task_pick_screenshot_button")
                    )
                    if (previewBitmap != null) {
                        Image(
                            bitmap = previewBitmap,
                            contentDescription = "Selected Screenshot Proof",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    }
                    if (imageError != null) {
                        Text(
                            text = imageError!!,
                            style = MaterialTheme.typography.labelSmall,
                            color = CoralDanger
                        )
                    }
                }
                if (task.requiresText) {
                    Arena3dTextField(
                        value = answer,
                        onValueChange = { answer = it },
                        label = "Text Proof / Answer *",
                        singleLine = false,
                        minLines = 2,
                        modifier = Modifier.testTag("task_answer_input")
                    )
                }
                if (inputValidation.isFailure) {
                    Text(
                        text = inputValidation.exceptionOrNull()?.message.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showCreateTaskDialog) {
        CreateTaskWithDiamondDialog(
            diamondWallet = diamondWallet,
            diamondConfig = diamondConfig,
            taskCategoriesConfig = taskCategoriesConfig,
            isSubmitting = "create_task_diamond" in inFlightActions,
            onDismiss = { showCreateTaskDialog = false },
            onSubmit = { key, title, desc, instr, cat, participants, costPer, url, isYt, reqShot, reqText, reqRef, reqUrl ->
                onCreateTaskWithDiamond(
                    key, title, desc, instr, cat, participants, costPer, url, isYt, reqShot, reqText, reqRef, reqUrl
                ) { result ->
                    if (result.isSuccess) {
                        showCreateTaskDialog = false
                    }
                }
            }
        )
    }

    if (showConvertDialog) {
        BcpToDiamondConvertDialog(
            availableBcp = availableBcp,
            diamondBalance = diamondWallet.balance,
            diamondConfig = diamondConfig,
            isSubmitting = "convert_bcp_diamond" in inFlightActions,
            onDismiss = { showConvertDialog = false },
            onConfirm = { amountBcp ->
                onConvertBcpToDiamond(amountBcp) { result ->
                    if (result.isSuccess) showConvertDialog = false
                }
            }
        )
    }
}

@Composable
private fun SubmissionCard(
    sub: TaskSubmission,
    completedBanner: Boolean,
    onRetryRejected: (() -> Unit)? = null
) {
    val (bg, fg) = when (sub.status) {
        SubmissionStatus.CLAIMED.name -> EmeraldPrimary.copy(alpha = 0.14f) to EmeraldPrimary
        SubmissionStatus.APPROVED.name -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        SubmissionStatus.REJECTED.name -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
    val proofBitmap = remember(sub.proofUrl) { decodeProofImageBitmap(sub.proofUrl) }

    Arena3dCard(
        cornerRadius = 18.dp,
        elevation = 4.dp,
        accentColor = when (sub.status) {
            SubmissionStatus.APPROVED.name, SubmissionStatus.CLAIMED.name -> EmeraldPrimary
            SubmissionStatus.REJECTED.name -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.primary
        },
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(sub.taskTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                StatusPill(
                    text = sub.displayStatusLabel(),
                    containerColor = bg,
                    contentColor = fg
                )
            }
            if (completedBanner) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = EmeraldPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Completed & Credited (+${sub.rewardBcp} BCP)",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else if (sub.status == SubmissionStatus.APPROVED.name) {
                Text(
                    text = "Approved — automatic BCP credit is processing (+${sub.rewardBcp} BCP). No claim button or ad required.",
                    style = MaterialTheme.typography.bodySmall,
                    color = EmeraldPrimary,
                    fontWeight = FontWeight.Medium
                )
            }
            if (sub.answerText.isNotBlank()) {
                Text("Answer: ${sub.answerText}", style = MaterialTheme.typography.bodyMedium)
            }
            if (proofBitmap != null) {
                Image(
                    bitmap = proofBitmap,
                    contentDescription = "Screenshot Proof",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            } else if (sub.proofUrl.isNotBlank()) {
                Text(
                    text = "Proof attached",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (sub.reviewNote.isNotBlank()) {
                Surface(
                    color = if (sub.status == SubmissionStatus.REJECTED.name) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = if (sub.status == SubmissionStatus.REJECTED.name) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (sub.status == SubmissionStatus.REJECTED.name) {
                                "Rejection Reason: ${sub.reviewNote}"
                            } else {
                                "Admin Note: ${sub.reviewNote}"
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "+${sub.rewardBcp} BCP • ${formatTimestamp(sub.createdAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (onRetryRejected != null) {
                    Arena3dCompactButton(
                        text = "Resubmit",
                        onClick = onRetryRejected,
                        filled = false
                    )
                }
            }
        }
    }
}
