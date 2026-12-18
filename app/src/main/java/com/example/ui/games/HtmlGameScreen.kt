package com.example.ui.games

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.UnifiedAdsManager
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.HtmlGameConfig
import com.example.domain.HtmlGamePolicy
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dSecondaryButton
import com.example.ui.components.Tactile3dButton
import com.example.ui.theme.BrandBlueSkirt
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldSkirt
import kotlinx.coroutines.delay
import java.util.UUID

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HtmlGameScreen(
    game: HtmlGameConfig,
    currentUserId: String,
    availableBalanceBcp: Long? = null,
    adsGloballyEnabled: Boolean,
    adMobSettings: AdMobSettingsPayload,
    unifiedAdsManager: UnifiedAdsManager?,
    onClaimReward: (sessionId: String, verifiedAdClaimId: String?, network: AdNetworkType, onDone: (Result<Long>) -> Unit) -> Unit,
    onExit: () -> Unit
) {
    val rule = remember(game) { game.toMiniGameRule() }
    val hasTimeLimit = game.timeLimitSeconds > 0L
    val initialSeconds = game.timeLimitSeconds.coerceIn(0L, 3600L).toInt()
    val normalizedUrl = remember(game.gameUrl) { HtmlGamePolicy.normalizeGameUrl(game.gameUrl) }
    val urlValid = remember(normalizedUrl) { HtmlGamePolicy.isValidHttpUrl(normalizedUrl) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isAppResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    var sessionId by remember(game.id) { mutableStateOf(UUID.randomUUID().toString().take(12)) }
    var timeLeftSeconds by remember(sessionId, initialSeconds) { mutableIntStateOf(initialSeconds) }
    var showCompletionPopup by remember(sessionId) { mutableStateOf(false) }
    var completionReason by remember(sessionId) { mutableStateOf("Game Complete!") }
    var pageProgress by remember(sessionId) { mutableIntStateOf(0) }
    var loadError by remember(sessionId) { mutableStateOf<String?>(null) }
    var activeGameUrl by remember(game.id, normalizedUrl) { mutableStateOf(normalizedUrl) }
    var triedHttpsUpgrade by remember(game.id) { mutableStateOf(false) }
    var webViewRef by remember(game.id) { mutableStateOf<WebView?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isAppResumed = true
                    webViewRef?.onResume()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isAppResumed = false
                    webViewRef?.onPause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val resetRound: () -> Unit = {
        sessionId = UUID.randomUUID().toString().take(12)
        loadError = null
        webViewRef?.loadUrl(activeGameUrl)
    }

    LaunchedEffect(adsGloballyEnabled, adMobSettings, rule.rewardedAdEnabled) {
        if (adsGloballyEnabled && adMobSettings.adsEnabled && rule.rewardedAdEnabled) {
            unifiedAdsManager?.loadRewardedAd(adMobSettings, placementTag = "games")
        }
    }

    // Countdown timer runs ONLY while screen is resumed, URL is valid, and no load error occurred.
    // Completion popup for timed games opens strictly when timer reaches 0.
    LaunchedEffect(sessionId, hasTimeLimit, initialSeconds, showCompletionPopup, urlValid, isAppResumed, loadError) {
        if (!hasTimeLimit || !urlValid || showCompletionPopup || !isAppResumed || loadError != null) return@LaunchedEffect
        while (!showCompletionPopup && timeLeftSeconds > 0 && isAppResumed && loadError == null) {
            delay(1000L)
            if (!isAppResumed || loadError != null) break
            timeLeftSeconds = (timeLeftSeconds - 1).coerceAtLeast(0)
            if (timeLeftSeconds == 0) {
                completionReason = "Time's Up!"
                showCompletionPopup = true
                break
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                wv.stopLoading()
                wv.loadUrl("about:blank")
                wv.destroy()
            }
            webViewRef = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        MiniGameTopHeader(
            title = rule.title,
            subtitle = if (hasTimeLimit) {
                "Play until the timer completes to unlock +${rule.rewardBcp} BCP"
            } else {
                "Play & tap Finish when ready to unlock +${rule.rewardBcp} BCP"
            },
            accentColor = MaterialTheme.colorScheme.primary,
            timeLeftSeconds = if (hasTimeLimit) timeLeftSeconds else null,
            hasTimeLimit = hasTimeLimit,
            totalTimeSeconds = if (hasTimeLimit) initialSeconds else null,
            isPaused = hasTimeLimit && (!isAppResumed || loadError != null) && !showCompletionPopup,
            scoreText = "Reward +${rule.rewardBcp} BCP",
            onExit = onExit
        )

        if (pageProgress in 1..99 && loadError == null) {
            LinearProgressIndicator(
                progress = { pageProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
            )
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .testTag("html_game_webview_container")
        ) {
            if (!urlValid) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Arena3dCard(accentColor = CoralDanger, contentPadding = PaddingValues(18.dp)) {
                        Text("Invalid Game URL", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "This HTML game URL is invalid. Ask Admin to update it to a valid https:// address.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (loadError != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Arena3dCard(accentColor = CoralDanger, contentPadding = PaddingValues(18.dp)) {
                        Text("Could Not Load Game", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = loadError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Arena3dSecondaryButton(
                            text = "Reload Game",
                            icon = Icons.Filled.Refresh,
                            onClick = {
                                loadError = null
                                webViewRef?.loadUrl(activeGameUrl)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                @Suppress("DEPRECATION")
                                databaseEnabled = false
                                loadWithOverviewMode = true
                                useWideViewPort = true
                                mediaPlaybackRequiresUserGesture = false
                                javaScriptCanOpenWindowsAutomatically = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                cacheMode = WebSettings.LOAD_DEFAULT
                                allowFileAccess = false
                                allowContentAccess = false
                                setSupportMultipleWindows(false)
                                // Remove "; wv" token so HTML5 portals treat this as a standard mobile browser
                                val defaultUa = userAgentString.orEmpty()
                                if (defaultUa.contains("; wv")) {
                                    userAgentString = defaultUa.replace("; wv", "")
                                }
                            }
                            runCatching {
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            }
                            setLayerType(WebView.LAYER_TYPE_HARDWARE, null)

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    pageProgress = newProgress.coerceIn(0, 100)
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                    return scheme != "https" && scheme != "http"
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (request?.isForMainFrame != true) return
                                    val code = error?.errorCode ?: 0
                                    val desc = error?.description?.toString().orEmpty()
                                    // Ignore benign cancellations triggered by redirects inside HTML5 games
                                    if (desc.contains("ERR_ABORTED", ignoreCase = true) || code == ERROR_CONNECT && desc.isBlank()) {
                                        return
                                    }
                                    // Automatically retry once with https:// if an http:// game is blocked by cleartext policy
                                    if (desc.contains("ERR_CLEARTEXT_NOT_PERMITTED", ignoreCase = true) &&
                                        activeGameUrl.startsWith("http://", ignoreCase = true) &&
                                        !triedHttpsUpgrade
                                    ) {
                                        triedHttpsUpgrade = true
                                        val upgraded = "https://" + activeGameUrl.removePrefix("http://")
                                        activeGameUrl = upgraded
                                        view?.loadUrl(upgraded)
                                        return
                                    }
                                    loadError = if (desc.contains("ERR_CLEARTEXT_NOT_PERMITTED", ignoreCase = true)) {
                                        "This game uses an insecure http:// link. Ask Admin to update it to https://."
                                    } else {
                                        desc.ifBlank { "Please check your internet connection." }
                                    }
                                }
                            }
                            webViewRef = this
                            loadUrl(activeGameUrl)
                        }
                    },
                    update = { view ->
                        webViewRef = view
                    }
                )
            }
        }

        // Strict timer gating:
        // Timed games MUST NOT show any Finish/Claim button or Rewarded Ad popup before timer reaches 0.
        if (!hasTimeLimit) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Arena3dSecondaryButton(
                    text = "Reload",
                    icon = Icons.Filled.Refresh,
                    onClick = {
                        loadError = null
                        webViewRef?.loadUrl(activeGameUrl)
                    },
                    height = 44.dp
                )
                Tactile3dButton(
                    text = "Finish & Claim +${rule.rewardBcp}",
                    icon = Icons.Filled.EmojiEvents,
                    enabled = urlValid && loadError == null && !showCompletionPopup,
                    onClick = {
                        completionReason = "Game Complete!"
                        showCompletionPopup = true
                    },
                    containerColor = EmeraldPrimary,
                    skirtColor = EmeraldSkirt,
                    height = 44.dp,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("html_game_finish_claim_button")
                )
            }
        } else {
            Tactile3dButton(
                text = "Reload Game",
                icon = Icons.Filled.Refresh,
                onClick = {
                    loadError = null
                    webViewRef?.loadUrl(activeGameUrl)
                },
                containerColor = MaterialTheme.colorScheme.primary,
                skirtColor = BrandBlueSkirt,
                height = 44.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("html_game_reload_button")
            )
        }
    }

    if (showCompletionPopup) {
        val detail = if (completionReason == "Time's Up!") {
            "You completed ${game.timeLimitSeconds}s in ${rule.title}! Watch the full Rewarded Ad to claim +${rule.rewardBcp} BCP."
        } else {
            "Round finished in ${rule.title}! Watch the full Rewarded Ad to claim +${rule.rewardBcp} BCP."
        }
        GameCompletionRewardPopup(
            rule = rule,
            sessionId = sessionId,
            resultHeadline = completionReason,
            resultDetail = detail,
            currentUserId = currentUserId,
            availableBalanceBcp = availableBalanceBcp,
            adsGloballyEnabled = adsGloballyEnabled,
            adMobSettings = adMobSettings,
            unifiedAdsManager = unifiedAdsManager,
            onClaimReward = onClaimReward,
            onPlayAgain = resetRound,
            onExitToGames = onExit
        )
    }
}
