package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
 * Minimal, strictly validated playback-event bridge for the YouTube IFrame Player API.
 * Accepts ONLY numeric player state codes, numeric error codes, and numeric playback seconds.
 * Never evaluates strings, URLs, or arbitrary commands.
 */
private class YouTubePlaybackBridge(
    private val mainHandler: Handler,
    private val onReady: () -> Unit,
    private val onStateChanged: (isPlaying: Boolean, isBuffering: Boolean, playerTimeSeconds: Double) -> Unit,
    private val onError: (errorCode: Int) -> Unit
) {
    private val allowedStates = setOf(-1, 0, 1, 2, 3, 5)

    @JavascriptInterface
    fun reportReady() {
        mainHandler.post { onReady() }
    }

    @JavascriptInterface
    fun reportState(stateCode: Int, currentTimeSeconds: Double) {
        if (stateCode !in allowedStates) return
        val safeTime = if (currentTimeSeconds.isFinite() && currentTimeSeconds >= 0.0) currentTimeSeconds else 0.0
        val isPlaying = stateCode == 1
        val isBuffering = stateCode == 3
        mainHandler.post { onStateChanged(isPlaying, isBuffering, safeTime) }
    }

    @JavascriptInterface
    fun reportError(errorCode: Int) {
        mainHandler.post { onError(errorCode) }
    }
}

/**
 * Privacy-enhanced embedded YouTube player (`youtube-nocookie.com`) using the official
 * YouTube IFrame Player API so BCP Arena can track genuine active playback state
 * (`PLAYING` vs `PAUSED`, `BUFFERING`, `ENDED`, `ERROR`) instead of wall-clock time.
 *
 * Security: strict host allowlist, numeric-only JS bridge, file/content access disabled,
 * mixed content blocked.
 * Compliance: in-app task rewards are separate from YouTube's public view counts.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeTaskPlayerCard(
    videoId: String,
    title: String,
    autoViewNotice: String? = null,
    shouldPause: Boolean = false,
    onPlayerReadyChanged: (Boolean) -> Unit = {},
    onPlaybackStateChanged: (isPlaying: Boolean, isBuffering: Boolean, playerTimeSeconds: Double) -> Unit = { _, _, _ -> },
    onPlaybackError: (String?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val safeVideoId = remember(videoId) {
        val trimmed = videoId.trim()
        if (Regex("^[a-zA-Z0-9_-]{11}$").matches(trimmed)) trimmed else ""
    }
    val watchUrl = remember(safeVideoId) { TaskComplianceHelper.watchUrl(safeVideoId) }
    val baseOrigin = "https://www.bcparena.app"

    val latestOnReady by rememberUpdatedState(onPlayerReadyChanged)
    val latestOnPlayback by rememberUpdatedState(onPlaybackStateChanged)
    val latestOnError by rememberUpdatedState(onPlaybackError)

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
                #player { width: 100%; height: 100%; border: 0; }
              </style>
            </head>
            <body>
              <div id="player"></div>
              <script src="https://www.youtube.com/iframe_api"></script>
              <script>
                var player = null;
                var lastState = -1;
                function pollTime() {
                  if (!player || typeof player.getCurrentTime !== 'function') return;
                  try {
                    var st = typeof player.getPlayerState === 'function' ? player.getPlayerState() : lastState;
                    var ct = Number(player.getCurrentTime() || 0);
                    if (isFinite(ct) && ct >= 0 && window.BcpYtBridge) {
                      window.BcpYtBridge.reportState(st, ct);
                    }
                  } catch (e) {}
                }
                function onYouTubeIframeAPIReady() {
                  player = new YT.Player('player', {
                    host: 'https://www.youtube-nocookie.com',
                    videoId: '$safeVideoId',
                    playerVars: {
                      playsinline: 1,
                      rel: 0,
                      modestbranding: 1,
                      enablejsapi: 1,
                      origin: '$baseOrigin'
                    },
                    events: {
                      onReady: function() {
                        if (window.BcpYtBridge) window.BcpYtBridge.reportReady();
                      },
                      onStateChange: function(ev) {
                        lastState = Number(ev && ev.data !== undefined ? ev.data : -1);
                        var ct = 0;
                        try { ct = Number(player.getCurrentTime() || 0); } catch (e) {}
                        if (!isFinite(ct) || ct < 0) ct = 0;
                        if (window.BcpYtBridge) window.BcpYtBridge.reportState(lastState, ct);
                      },
                      onError: function(ev) {
                        var code = Number(ev && ev.data !== undefined ? ev.data : -1);
                        if (window.BcpYtBridge) window.BcpYtBridge.reportError(code);
                      }
                    }
                  });
                  setInterval(function() {
                    if (lastState === 1) pollTime();
                  }, 1000);
                }
                function pauseBcpPlayer() {
                  try {
                    if (player && typeof player.pauseVideo === 'function') {
                      player.pauseVideo();
                    }
                  } catch (e) {}
                }
              </script>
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

    LaunchedEffect(shouldPause, webViewRef) {
        if (shouldPause) {
            webViewRef?.evaluateJavascript("if (typeof pauseBcpPlayer === 'function') pauseBcpPlayer();", null)
            latestOnPlayback(false, false, 0.0)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            latestOnPlayback(false, false, 0.0)
            webViewRef?.let { wv ->
                wv.evaluateJavascript("if (typeof pauseBcpPlayer === 'function') pauseBcpPlayer();", null)
                wv.stopLoading()
                wv.removeJavascriptInterface("BcpYtBridge")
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

    fun mapYouTubeError(code: Int): String = when (code) {
        2 -> "Invalid video link or parameter."
        5 -> "Video playback is not supported in this player."
        100 -> "This video is unavailable or has been removed."
        101, 150, 153 -> "Embedding is disabled by the video owner."
        else -> "Playback error (code $code). Please retry or try another task."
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
                                        latestOnError(null)
                                        latestOnReady(false)
                                        latestOnPlayback(false, false, 0.0)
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
                                    addJavascriptInterface(
                                        YouTubePlaybackBridge(
                                            mainHandler = mainHandler,
                                            onReady = {
                                                isLoading = false
                                                latestOnReady(playbackError.isNullOrBlank())
                                                latestOnError(null)
                                            },
                                            onStateChanged = { isPlaying, isBuffering, currentTime ->
                                                if (playbackError == null) {
                                                    latestOnPlayback(isPlaying, isBuffering, currentTime)
                                                }
                                            },
                                            onError = { code ->
                                                val msg = mapYouTubeError(code)
                                                isLoading = false
                                                playbackError = msg
                                                latestOnPlayback(false, false, 0.0)
                                                latestOnReady(false)
                                                latestOnError(msg)
                                            }
                                        ),
                                        "BcpYtBridge"
                                    )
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
                                        }

                                        override fun onReceivedError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            error: WebResourceError?
                                        ) {
                                            if (request?.isForMainFrame == true) {
                                                val msg = "Could not load video player. Check your connection and retry."
                                                isLoading = false
                                                playbackError = msg
                                                latestOnPlayback(false, false, 0.0)
                                                latestOnReady(false)
                                                latestOnError(msg)
                                            }
                                        }

                                        override fun onReceivedHttpError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            errorResponse: WebResourceResponse?
                                        ) {
                                            val status = errorResponse?.statusCode ?: 0
                                            if (request?.isForMainFrame == true && status >= 400) {
                                                val msg = if (status == 403 || status == 404) {
                                                    "This video is unavailable or embedding is restricted by its owner."
                                                } else {
                                                    "Video player error (HTTP $status). Please retry."
                                                }
                                                isLoading = false
                                                playbackError = msg
                                                latestOnPlayback(false, false, 0.0)
                                                latestOnReady(false)
                                                latestOnError(msg)
                                            }
                                        }

                                        override fun onRenderProcessGone(
                                            view: WebView?,
                                            detail: RenderProcessGoneDetail?
                                        ): Boolean {
                                            val msg = "Player process reset. Tap Retry to reload."
                                            isLoading = false
                                            playbackError = msg
                                            latestOnPlayback(false, false, 0.0)
                                            latestOnReady(false)
                                            latestOnError(msg)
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
                            ?: "In-app playback tracks active viewing time only. Task rewards are separate from YouTube's public view counts.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
