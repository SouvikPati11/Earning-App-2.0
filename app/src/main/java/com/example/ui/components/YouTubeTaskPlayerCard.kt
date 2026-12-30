package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.TaskComplianceHelper

/**
 * Privacy-enhanced embedded YouTube player (`youtube-nocookie.com`) loaded inside an origin-scoped
 * HTML iframe wrapper via `loadDataWithBaseURL` for Android WebView compatibility (avoids Error 153).
 *
 * Security: strict host allowlist, NO JavaScript bridge, file/content access disabled.
 * Compliance: playback inside this player is NEVER proof of a genuine view or guarantee of reward.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeTaskPlayerCard(
    videoId: String,
    title: String,
    autoViewNotice: String? = null,
    onPlayerReadyChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val safeVideoId = remember(videoId) {
        val trimmed = videoId.trim()
        if (Regex("^[a-zA-Z0-9_-]{11}$").matches(trimmed)) trimmed else ""
    }
    val watchUrl = remember(safeVideoId) { TaskComplianceHelper.watchUrl(safeVideoId) }
    val baseOrigin = "https://www.bcparena.app"
    val iframeHtml = remember(safeVideoId) {
        if (safeVideoId.isBlank()) ""
        else """
            <!DOCTYPE html>
            <html>
            <head>
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0">
              <meta name="referrer" content="strict-origin-when-cross-origin">
              <style>
                html, body { margin: 0; padding: 0; width: 100%; height: 100%; background: #000; overflow: hidden; }
                iframe { width: 100%; height: 100%; border: 0; }
              </style>
            </head>
            <body>
              <iframe
                src="https://www.youtube-nocookie.com/embed/$safeVideoId?rel=0&modestbranding=1&playsinline=1&enablejsapi=0"
                title="YouTube video player"
                referrerpolicy="strict-origin-when-cross-origin"
                allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share"
                allowfullscreen>
              </iframe>
            </body>
            </html>
        """.trimIndent()
    }

    var isLoading by remember(safeVideoId) { mutableStateOf(safeVideoId.isNotBlank()) }
    var playbackError by remember(safeVideoId) { mutableStateOf<String?>(null) }
    var reloadKey by remember(safeVideoId) { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val allowedHosts = remember {
        setOf(
            "youtube-nocookie.com",
            "www.youtube-nocookie.com",
            "youtube.com",
            "www.youtube.com",
            "m.youtube.com",
            "youtu.be",
            "www.bcparena.app"
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                wv.stopLoading()
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.destroy()
            }
            webViewRef = null
        }
    }

    fun openInYouTubeApp() {
        if (watchUrl.isBlank()) return
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(watchUrl)))
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth().testTag("youtube_task_player_card"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title.ifBlank { "YouTube Video Task" },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                when {
                    safeVideoId.isBlank() -> {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Filled.ErrorOutline,
                                contentDescription = "Invalid YouTube link",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = "Invalid or unsupported YouTube video link.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    !playbackError.isNullOrBlank() -> {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Filled.ErrorOutline,
                                contentDescription = "Playback error",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(26.dp)
                            )
                            Text(
                                text = playbackError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        playbackError = null
                                        isLoading = true
                                        onPlayerReadyChanged(false)
                                        reloadKey += 1
                                    },
                                    modifier = Modifier.testTag("youtube_retry_button")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Retry")
                                }
                                Button(
                                    onClick = { openInYouTubeApp() },
                                    modifier = Modifier.testTag("youtube_open_external_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Open YouTube")
                                }
                            }
                        }
                    }

                    else -> {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    settings.apply {
                                        javaScriptEnabled = true
                                        domStorageEnabled = true
                                        mediaPlaybackRequiresUserGesture = true
                                        allowFileAccess = false
                                        allowContentAccess = false
                                        javaScriptCanOpenWindowsAutomatically = false
                                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                        useWideViewPort = true
                                        loadWithOverviewMode = true
                                    }
                                    webChromeClient = object : WebChromeClient() {}
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): Boolean {
                                            val host = request?.url?.host?.lowercase().orEmpty()
                                            if (host !in allowedHosts) {
                                                request?.url?.let { uri ->
                                                    if (uri.scheme == "https" || uri.scheme == "http") {
                                                        runCatching {
                                                            ctx.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                                        }
                                                    }
                                                }
                                                return true
                                            }
                                            return false
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            isLoading = false
                                            onPlayerReadyChanged(playbackError.isNullOrBlank())
                                        }

                                        override fun onReceivedError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            error: WebResourceError?
                                        ) {
                                            if (request?.isForMainFrame == true) {
                                                isLoading = false
                                                onPlayerReadyChanged(false)
                                                playbackError = "Could not load video player. Check your connection or open it in YouTube."
                                            }
                                        }

                                        override fun onReceivedHttpError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            errorResponse: WebResourceResponse?
                                        ) {
                                            val status = errorResponse?.statusCode ?: 0
                                            if (request?.isForMainFrame == true && status >= 400) {
                                                isLoading = false
                                                onPlayerReadyChanged(false)
                                                playbackError = if (status == 403 || status == 404) {
                                                    "This video is unavailable or embedding is restricted by its owner."
                                                } else {
                                                    "Video player error (HTTP $status). Try opening it in YouTube."
                                                }
                                            }
                                        }

                                        override fun onRenderProcessGone(
                                            view: WebView?,
                                            detail: RenderProcessGoneDetail?
                                        ): Boolean {
                                            isLoading = false
                                            onPlayerReadyChanged(false)
                                            playbackError = "Player process reset. Tap Retry or open in YouTube."
                                            return true
                                        }
                                    }
                                    tag = "$safeVideoId#$reloadKey"
                                    loadDataWithBaseURL(baseOrigin, iframeHtml, "text/html", "UTF-8", null)
                                    webViewRef = this
                                }
                            },
                            update = { webView ->
                                val desiredTag = "$safeVideoId#$reloadKey"
                                if (webView.tag != desiredTag) {
                                    webView.tag = desiredTag
                                    isLoading = true
                                    webView.loadDataWithBaseURL(baseOrigin, iframeHtml, "text/html", "UTF-8", null)
                                }
                            }
                        )
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        }
                    }
                }
            }

            if (watchUrl.isNotBlank() && playbackError.isNullOrBlank()) {
                OutlinedButton(
                    onClick = { openInYouTubeApp() },
                    modifier = Modifier.fillMaxWidth().testTag("youtube_open_in_app_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Open in YouTube")
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        Icons.Filled.Info,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = autoViewNotice?.takeIf { it.isNotBlank() }
                            ?: "Embedded playback is for convenience only — no timer is used as proof of a genuine view, and reward eligibility depends strictly on official/Admin verification. Do not solicit fake views, likes, or subscriptions.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
