package com.example.ui.components

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

internal suspend fun decodeProofToBitmap(proofUrl: String): Bitmap? = withContext(Dispatchers.Default) {
    if (!proofUrl.startsWith("data:image")) return@withContext null
    val commaIdx = proofUrl.indexOf(',')
    if (commaIdx < 0 || commaIdx >= proofUrl.lastIndex) return@withContext null
    try {
        val rawBytes = Base64.decode(proofUrl.substring(commaIdx + 1), Base64.DEFAULT)
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
    } catch (_: Exception) {
        null
    }
}

private suspend fun resolveProofBytes(proofUrl: String): ByteArray? = withContext(Dispatchers.IO) {
    val clean = proofUrl.trim()
    if (clean.isEmpty()) return@withContext null
    if (clean.startsWith("data:image")) {
        val commaIdx = clean.indexOf(',')
        if (commaIdx < 0 || commaIdx >= clean.lastIndex) return@withContext null
        return@withContext try {
            val decoded = Base64.decode(clean.substring(commaIdx + 1), Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(decoded, 0, decoded.size) ?: return@withContext decoded
            ByteArrayOutputStream().use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
                out.toByteArray()
            }
        } catch (_: Exception) {
            null
        }
    }
    if (clean.startsWith("http://") || clean.startsWith("https://")) {
        return@withContext try {
            val conn = (URL(clean).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = true
            }
            conn.inputStream.use { it.readBytes() }
        } catch (_: Exception) {
            null
        }
    }
    null
}

private suspend fun saveImageBytesToMediaStore(
    context: Context,
    bytes: ByteArray,
    fileName: String
): Result<String> = withContext(Dispatchers.IO) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/BCPRewardProofs")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext Result.failure(IllegalStateException("Could not create MediaStore item."))
            resolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: return@withContext Result.failure(IllegalStateException("Unable to open MediaStore stream."))
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            Result.success("Saved to Downloads/BCPRewardProofs/$fileName")
        } else {
            Result.failure(UnsupportedOperationException("Use SAF export on Android < 10"))
        }
    } catch (e: Exception) {
        Result.failure(e)
    }
}

@Composable
fun AdminTaskProofPreview(
    proofUrl: String,
    onOpenFullScreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cleanUrl = proofUrl.trim()
    if (cleanUrl.isEmpty()) return

    var retryKey by remember(cleanUrl) { mutableIntStateOf(0) }
    val isDataUri = cleanUrl.startsWith("data:image")
    val isHttpUrl = cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")
    val shape = RoundedCornerShape(14.dp)

    val decodedBitmap by produceState<ImageBitmap?>(initialValue = null, cleanUrl, retryKey) {
        value = if (isDataUri) decodeProofToBitmap(cleanUrl)?.asImageBitmap() else null
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 140.dp, max = 230.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(onClick = onOpenFullScreen)
            .testTag("admin_task_proof_preview"),
        contentAlignment = Alignment.Center
    ) {
        when {
            isDataUri && decodedBitmap != null -> {
                Image(
                    bitmap = decodedBitmap!!,
                    contentDescription = "Submitted task proof screenshot (uncropped)",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                )
            }
            isDataUri -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Icon(Icons.Filled.BrokenImage, contentDescription = "Proof decode error", tint = MaterialTheme.colorScheme.error)
                    Text("Unable to decode screenshot", style = MaterialTheme.typography.labelMedium)
                    Arena3dCompactButton(
                        text = "Retry",
                        icon = Icons.Filled.Refresh,
                        filled = false,
                        onClick = { retryKey++ }
                    )
                }
            }
            isHttpUrl -> {
                val context = LocalContext.current
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(cleanUrl)
                        .setParameter("retry", retryKey)
                        .crossfade(true)
                        .build(),
                    contentDescription = "Submitted task proof image (uncropped)",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp),
                    loading = {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                    },
                    error = {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Icon(Icons.Filled.BrokenImage, contentDescription = "Failed to load proof image", tint = MaterialTheme.colorScheme.error)
                            Text("Failed to load screenshot", style = MaterialTheme.typography.labelMedium)
                            Arena3dCompactButton(
                                text = "Retry",
                                icon = Icons.Filled.Refresh,
                                filled = false,
                                onClick = { retryKey++ }
                            )
                        }
                    }
                )
            }
            else -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(12.dp)
                ) {
                    Text(
                        text = "Proof link: $cleanUrl",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.ZoomIn,
                    contentDescription = "Open full screen viewer",
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Tap to Zoom / Save",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
fun AdminScreenshotViewerDialog(
    proofUrl: String,
    title: String,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cleanUrl = proofUrl.trim()
    val isDataUri = cleanUrl.startsWith("data:image")

    var scale by remember(cleanUrl) { mutableFloatStateOf(1f) }
    var offset by remember(cleanUrl) { mutableStateOf(Offset.Zero) }
    var retryKey by remember(cleanUrl) { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }

    val decodedBitmap by produceState<ImageBitmap?>(initialValue = null, cleanUrl, retryKey) {
        value = if (isDataUri) decodeProofToBitmap(cleanUrl)?.asImageBitmap() else null
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/jpeg")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            saving = true
            val bytes = resolveProofBytes(cleanUrl)
            val saved = if (bytes != null) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    }.isSuccess
                }
            } else false
            saving = false
            onShowMessage(if (saved) "Screenshot saved." else "Failed to save screenshot.")
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color.Black,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(cleanUrl) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = newScale
                                offset = if (newScale <= 1.01f) {
                                    Offset.Zero
                                } else {
                                    offset + pan
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val transformModifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y
                        )
                    if (isDataUri) {
                        if (decodedBitmap != null) {
                            Image(
                                bitmap = decodedBitmap!!,
                                contentDescription = "Full-screen task proof screenshot",
                                contentScale = ContentScale.Fit,
                                modifier = transformModifier
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.BrokenImage, contentDescription = "Decode error", tint = Color.White, modifier = Modifier.size(40.dp))
                                Text("Could not decode proof image", color = Color.White)
                                Arena3dCompactButton(
                                    text = "Retry",
                                    icon = Icons.Filled.Refresh,
                                    onClick = { retryKey++ }
                                )
                            }
                        }
                    } else {
                        SubcomposeAsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(cleanUrl)
                                .setParameter("retry", retryKey)
                                .crossfade(true)
                                .build(),
                            contentDescription = "Full-screen task proof image",
                            contentScale = ContentScale.Fit,
                            modifier = transformModifier,
                            loading = {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = Color.White)
                                }
                            },
                            error = {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Filled.BrokenImage, contentDescription = "Load error", tint = Color.White, modifier = Modifier.size(40.dp))
                                    Text("Failed to load screenshot", color = Color.White)
                                    Arena3dCompactButton(
                                        text = "Retry",
                                        icon = Icons.Filled.Refresh,
                                        onClick = { retryKey++ }
                                    )
                                }
                            }
                        )
                    }
                }

                // Top bar
                Surface(
                    color = Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title.ifBlank { "Task Proof Screenshot" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Pinch or use controls to zoom (${"%.1f".format(scale)}x)",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.78f)
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("admin_screenshot_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close full-screen preview",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }

                // Bottom controls bar (strictly >= 48dp IconButtons + tactile Save button)
                Surface(
                    color = Color.Black.copy(alpha = 0.75f),
                    shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    scale = (scale - 0.5f).coerceAtLeast(1f)
                                    if (scale <= 1.01f) offset = Offset.Zero
                                },
                                modifier = Modifier.testTag("admin_screenshot_zoom_out")
                            ) {
                                Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out", tint = Color.White)
                            }
                            IconButton(
                                onClick = { scale = (scale + 0.5f).coerceAtMost(5f) },
                                modifier = Modifier.testTag("admin_screenshot_zoom_in")
                            ) {
                                Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in", tint = Color.White)
                            }
                            IconButton(
                                onClick = {
                                    scale = 1f
                                    offset = Offset.Zero
                                },
                                modifier = Modifier.testTag("admin_screenshot_reset_zoom")
                            ) {
                                Icon(Icons.Filled.RestartAlt, contentDescription = "Reset zoom", tint = Color.White)
                            }
                        }

                        Arena3dCompactButton(
                            text = if (saving) "Saving..." else "Save Image",
                            icon = Icons.Filled.Download,
                            enabled = !saving,
                            onClick = {
                                val fileName = "bcp_proof_${System.currentTimeMillis()}.jpg"
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    scope.launch {
                                        saving = true
                                        val bytes = resolveProofBytes(cleanUrl)
                                        val res = if (bytes != null) {
                                            saveImageBytesToMediaStore(context, bytes, fileName)
                                        } else {
                                            Result.failure(IllegalStateException("Image data unavailable."))
                                        }
                                        saving = false
                                        res.onSuccess { onShowMessage(it) }
                                            .onFailure { onShowMessage(it.localizedMessage ?: "Failed to save image.") }
                                    }
                                } else {
                                    createDocumentLauncher.launch(fileName)
                                }
                            },
                            modifier = Modifier.testTag("admin_screenshot_save_button")
                        )
                    }
                }
            }
        }
    }
}
