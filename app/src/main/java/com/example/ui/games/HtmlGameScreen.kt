package com.example.ui.games

import android.annotation.SuppressLint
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
    adsGloballyEnabled: Boolean,
    adMobSettings: AdMobSettingsPayload,
    unifiedAdsManager: UnifiedAdsManager?,
    onClaimReward: (sessionId: String, verifiedAdClaimId: String?, network: AdNetworkType, onDone: (Result<Long>) -> Unit) -> Unit,
    onExit: () -> Unit
) {
    val rule = remember(game) { game.toMiniGameRule() }
    val hasTimeLimit = game.timeLimitSeconds > 0L
    val initialSeconds = game.timeLimitSeconds.coerceIn(0L, 3600L).toInt()
    val urlValid = remember(game.gameUrl) { HtmlGamePolicy.isValidHttpUrl(game.gameUrl) }

    var sessionId by remember(game.id) { mutableStateOf(UUID.randomUUID().toString().take(12)) }
    var timeLeftSeconds by remember(sessionId, initialSeconds) { mutableIntStateOf(initialSeconds) }
    var elapsedSeconds by remember(sessionId) { mutableIntStateOf(0) }
    var showCompletionPopup by remember(sessionId) { mutableStateOf(false) }
    var completionReason by remember(sessionId) { mutableStateOf("Game Complete!") }
    var pageProgress by remember(sessionId) { mutableIntStateOf(0) }
    var loadError by remember(sessionId) { mutableStateOf<String?>(null) }
    var webViewRef by remember(game.id) { mutableStateOf<WebView?>(null) }

    val resetRound: () -> Unit = {
        sessionId = UUID.randomUUID().toString().take(12)
        loadError = null
        webViewRef?.reload()
    }

    LaunchedEffect(adsGloballyEnabled, adMobSettings, rule.rewardedAdEnabled) {
        if (adsGloballyEnabled && adMobSettings.adsEnabled && rule.rewardedAdEnabled) {
            unifiedAdsManager?.loadRewardedAd(adMobSettings)
        }
    }

    LaunchedEffect(sessionId, hasTimeLimit, initialSeconds, showCompletionPopup, urlValid) {
        if (!urlValid || showCompletionPopup) return@LaunchedEffect
        while (!showCompletionPopup) {
            delay(1000L)
            elapsedSeconds += 1
            if (hasTimeLimit) {
                timeLeftSeconds = (timeLeftSeconds - 1).coerceAtLeast(0)
                if (timeLeftSeconds == 0) {
                    completionReason = "Time's Up!"
                    showCompletionPopup = true
                    break
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.let { wv ->
                wv.stopLoading()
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
            subtitle = if (hasTimeLimit) "Play until timer ends to claim +${rule.rewardBcp} BCP" else "Play & tap Finish to claim +${rule.rewardBcp} BCP",
            accentColor = MaterialTheme.colorScheme.primary,
            timeLeftSeconds = if (hasTimeLimit) timeLeftSeconds else null,
            hasTimeLimit = hasTimeLimit,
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
                                webViewRef?.reload()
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
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.cacheMode = WebSettings.LOAD_DEFAULT
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.setSupportMultipleWindows(false)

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
                                    if (request?.isForMainFrame == true) {
                                        loadError = error?.description?.toString() ?: "Please check your internet connection."
                                    }
                                }
                            }
                            webViewRef = this
                            loadUrl(game.gameUrl.trim())
                        }
                    },
                    update = { view ->
                        webViewRef = view
                    }
                )
            }
        }

        if (!hasTimeLimit || elapsedSeconds >= 5) {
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
                        webViewRef?.reload()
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
                    webViewRef?.reload()
                },
                containerColor = MaterialTheme.colorScheme.primary,
                skirtColor = BrandBlueSkirt,
                height = 42.dp,
                modifier = Modifier.fillMaxWidth()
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
            adsGloballyEnabled = adsGloballyEnabled,
            adMobSettings = adMobSettings,
            unifiedAdsManager = unifiedAdsManager,
            onClaimReward = onClaimReward,
            onPlayAgain = resetRound,
            onExitToGames = onExit
        )
    }
}
