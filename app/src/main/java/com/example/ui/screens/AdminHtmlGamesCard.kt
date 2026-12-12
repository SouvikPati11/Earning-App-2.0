package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.HtmlGameConfig
import com.example.domain.HtmlGamePolicy
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dDialog
import com.example.ui.components.Arena3dIconBadge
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HtmlGamesManagerCard(
    htmlGames: List<HtmlGameConfig>,
    onSaveHtmlGame: (HtmlGameConfig, (Result<Unit>) -> Unit) -> Unit,
    onDeleteHtmlGame: (HtmlGameConfig) -> Unit
) {
    var editingGame by remember { mutableStateOf<HtmlGameConfig?>(null) }
    var deleteConfirmGame by remember { mutableStateOf<HtmlGameConfig?>(null) }

    Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Arena3dIconBadge(icon = Icons.Filled.Language, accent = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "HTML Games (${htmlGames.size})",
                    subtitle = "Add web games shown in Skill Games",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.width(8.dp))
            Arena3dCompactButton(
                text = "Add",
                icon = Icons.Filled.Add,
                onClick = {
                    editingGame = HtmlGameConfig(
                        rewardBcp = 15L,
                        timeLimitSeconds = 60L,
                        enabled = true,
                        interstitialEnabled = true,
                        rewardedAdEnabled = true,
                        displayOrder = htmlGames.size.toLong()
                    )
                },
                modifier = Modifier.testTag("admin_add_html_game_button")
            )
        }
        Spacer(Modifier.height(12.dp))

        if (htmlGames.isEmpty()) {
            EmptyStateCard(
                title = "No HTML Games Added",
                message = "Tap Add to publish an HTML game URL with custom image, timer & BCP reward."
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                htmlGames.forEach { game ->
                    val thumbBitmap = remember(game.imageUrl) { decodeProofImageBitmap(game.imageUrl) }
                    Arena3dCard(
                        accentColor = if (game.enabled) GamePointsTeal else MaterialTheme.colorScheme.outline,
                        elevation = 2.dp,
                        cornerRadius = 16.dp,
                        contentPadding = PaddingValues(12.dp),
                        modifier = Modifier.testTag("admin_html_game_card_${game.id}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            when {
                                thumbBitmap != null -> Image(
                                    bitmap = thumbBitmap,
                                    contentDescription = game.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                game.imageUrl.startsWith("http", ignoreCase = true) -> AsyncImage(
                                    model = game.imageUrl,
                                    contentDescription = game.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                else -> Arena3dIconBadge(
                                    icon = Icons.Filled.Language,
                                    accent = GamePointsTeal,
                                    size = 52.dp,
                                    iconSize = 24.dp
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = game.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = game.gameUrl,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StatusPill(
                                        text = if (game.enabled) "ON" else "OFF",
                                        containerColor = if (game.enabled) EmeraldPrimary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = if (game.enabled) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    StatusPill(
                                        text = if (game.timeLimitSeconds > 0L) "${game.timeLimitSeconds}s" else "No Limit",
                                        containerColor = IndigoAccent.copy(alpha = 0.12f),
                                        contentColor = IndigoAccent
                                    )
                                    StatusPill(
                                        text = "+${game.rewardBcp} BCP",
                                        containerColor = GoldAccent.copy(alpha = 0.16f),
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Arena3dCompactButton(
                                text = if (game.enabled) "Disable" else "Enable",
                                onClick = { onSaveHtmlGame(game.copy(enabled = !game.enabled)) {} },
                                filled = false,
                                containerColor = if (game.enabled) GoldAccent else EmeraldPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Arena3dCompactButton(
                                text = "Edit",
                                icon = Icons.Filled.Edit,
                                onClick = { editingGame = game },
                                filled = false,
                                containerColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            Arena3dCompactButton(
                                text = "Delete",
                                icon = Icons.Filled.Delete,
                                onClick = { deleteConfirmGame = game },
                                filled = false,
                                containerColor = CoralDanger,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }

    editingGame?.let { target ->
        HtmlGameEditorDialog(
            initial = target,
            onDismiss = { editingGame = null },
            onSave = { updated, onDone ->
                onSaveHtmlGame(updated) { res ->
                    onDone(res)
                    if (res.isSuccess) editingGame = null
                }
            }
        )
    }

    deleteConfirmGame?.let { target ->
        Arena3dDialog(
            title = "Delete HTML Game?",
            subtitle = target.title,
            icon = Icons.Filled.Delete,
            accentColor = CoralDanger,
            onDismissRequest = { deleteConfirmGame = null },
            dismissContent = {
                Arena3dSecondaryButton(
                    text = "Cancel",
                    onClick = { deleteConfirmGame = null },
                    modifier = Modifier.widthIn(min = 90.dp)
                )
            },
            confirmContent = {
                Tactile3dButton(
                    text = "Delete",
                    onClick = {
                        onDeleteHtmlGame(target)
                        deleteConfirmGame = null
                    },
                    containerColor = CoralDanger,
                    skirtColor = CoralDanger.copy(alpha = 0.7f),
                    height = 44.dp,
                    modifier = Modifier.widthIn(min = 100.dp)
                )
            }
        ) {
            Text(
                text = "This removes \"${target.title}\" from the Admin Panel and User Skill Games section immediately.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun HtmlGameEditorDialog(
    initial: HtmlGameConfig,
    onDismiss: () -> Unit,
    onSave: (HtmlGameConfig, (Result<Unit>) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember(initial) { mutableStateOf(initial.title) }
    var subtitle by remember(initial) { mutableStateOf(initial.subtitle) }
    var gameUrl by remember(initial) { mutableStateOf(initial.gameUrl) }
    var imageUrl by remember(initial) { mutableStateOf(initial.imageUrl) }
    var rewardText by remember(initial) { mutableStateOf(initial.rewardBcp.toString()) }
    var timeText by remember(initial) { mutableStateOf(initial.timeLimitSeconds.toString()) }
    var orderText by remember(initial) { mutableStateOf(initial.displayOrder.toString()) }
    var enabled by remember(initial) { mutableStateOf(initial.enabled) }
    var interstitialEnabled by remember(initial) { mutableStateOf(initial.interstitialEnabled) }
    var rewardedAdEnabled by remember(initial) { mutableStateOf(initial.rewardedAdEnabled) }
    var isEncoding by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            isEncoding = true
            errorMsg = null
            scope.launch {
                val encoded = withContext(Dispatchers.IO) {
                    encodeProofImageToDataUri(context, uri, maxDimension = 420, quality = 68)
                }
                if (encoded == null) {
                    errorMsg = "Could not load selected image."
                } else if (encoded.length > 150_000) {
                    errorMsg = "Image is too large after compression. Try a smaller photo or HTTPS URL."
                } else {
                    imageUrl = encoded
                }
                isEncoding = false
            }
        }
    }

    val previewBitmap = remember(imageUrl) { decodeProofImageBitmap(imageUrl) }

    Arena3dDialog(
        title = if (initial.id.isBlank()) "Add HTML Game" else "Edit HTML Game",
        subtitle = "Users play inside the app and watch an ad to claim points",
        icon = Icons.Filled.Language,
        accentColor = GamePointsTeal,
        onDismissRequest = { if (!isSaving && !isEncoding) onDismiss() },
        dismissContent = {
            Arena3dSecondaryButton(
                text = "Cancel",
                enabled = !isSaving && !isEncoding,
                onClick = onDismiss,
                modifier = Modifier.widthIn(min = 90.dp)
            )
        },
        confirmContent = {
            Tactile3dButton(
                text = if (isSaving) "Saving..." else "Save Game",
                enabled = !isSaving && !isEncoding,
                isLoading = isSaving,
                onClick = {
                    val candidate = initial.copy(
                        title = title.trim(),
                        subtitle = subtitle.trim(),
                        gameUrl = gameUrl.trim(),
                        imageUrl = imageUrl.trim(),
                        rewardBcp = (rewardText.toLongOrNull() ?: 0L).coerceIn(0L, 1000L),
                        timeLimitSeconds = (timeText.toLongOrNull() ?: 0L).coerceIn(0L, 3600L),
                        displayOrder = (orderText.toLongOrNull() ?: 0L).coerceIn(0L, 1000L),
                        enabled = enabled,
                        interstitialEnabled = interstitialEnabled,
                        rewardedAdEnabled = rewardedAdEnabled
                    )
                    HtmlGamePolicy.validateGame(candidate).onFailure {
                        errorMsg = it.localizedMessage ?: "Check game fields."
                        return@Tactile3dButton
                    }
                    isSaving = true
                    errorMsg = null
                    onSave(candidate) { res ->
                        isSaving = false
                        res.onFailure { err -> errorMsg = err.localizedMessage ?: "Save failed." }
                    }
                },
                containerColor = GamePointsTeal,
                contentColor = Color.White,
                skirtColor = GamePointsSkirt,
                height = 44.dp,
                modifier = Modifier
                    .widthIn(min = 120.dp)
                    .testTag("admin_save_html_game_button")
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Arena3dTextField(
                value = title,
                onValueChange = { title = it },
                label = "Game Name *",
                modifier = Modifier.fillMaxWidth().testTag("admin_html_game_title")
            )
            Arena3dTextField(
                value = subtitle,
                onValueChange = { subtitle = it },
                label = "Short Description",
                modifier = Modifier.fillMaxWidth()
            )
            Arena3dTextField(
                value = gameUrl,
                onValueChange = { gameUrl = it },
                label = "HTML Game Page URL (https://...) *",
                modifier = Modifier.fillMaxWidth().testTag("admin_html_game_url")
            )
            Arena3dTextField(
                value = if (imageUrl.startsWith("data:image/")) "" else imageUrl,
                onValueChange = { imageUrl = it },
                label = if (imageUrl.startsWith("data:image/")) "Picked Image Selected (enter URL to replace)" else "Game Image URL (optional)",
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Arena3dSecondaryButton(
                    text = if (isEncoding) "Loading..." else "Pick Image",
                    icon = Icons.Filled.Image,
                    enabled = !isEncoding && !isSaving,
                    onClick = {
                        imagePicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    height = 42.dp,
                    modifier = Modifier.weight(1f)
                )
                if (imageUrl.isNotBlank()) {
                    Arena3dCompactButton(
                        text = "Clear",
                        onClick = { imageUrl = "" },
                        filled = false,
                        containerColor = CoralDanger
                    )
                }
            }
            if (previewBitmap != null) {
                Image(
                    bitmap = previewBitmap,
                    contentDescription = "Game thumbnail preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            } else if (imageUrl.startsWith("http", ignoreCase = true)) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = "Game thumbnail preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = rewardText,
                    onValueChange = { rewardText = it.filter(Char::isDigit) },
                    label = "Reward BCP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f).testTag("admin_html_game_reward")
                )
                Arena3dTextField(
                    value = timeText,
                    onValueChange = { timeText = it.filter(Char::isDigit) },
                    label = "Time (s, 0=No Limit)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f).testTag("admin_html_game_time")
                )
            }
            Arena3dTextField(
                value = orderText,
                onValueChange = { orderText = it.filter(Char::isDigit) },
                label = "Display Order",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
            Arena3dToggleRow(
                title = "Game Enabled",
                checked = enabled,
                onCheckedChange = { enabled = it },
                icon = Icons.Filled.PowerSettingsNew,
                accentColor = EmeraldPrimary
            )
            Arena3dToggleRow(
                title = "Interstitial Ad on Open",
                checked = interstitialEnabled,
                onCheckedChange = { interstitialEnabled = it },
                icon = Icons.Filled.OndemandVideo,
                accentColor = IndigoAccent
            )
            Arena3dToggleRow(
                title = "Rewarded Ad to Claim BCP",
                checked = rewardedAdEnabled,
                onCheckedChange = { rewardedAdEnabled = it },
                icon = Icons.Filled.OndemandVideo,
                accentColor = GoldAccent
            )
            errorMsg?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = CoralDanger,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
