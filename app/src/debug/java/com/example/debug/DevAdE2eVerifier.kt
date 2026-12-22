package com.example.debug

import android.app.Activity
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.core.AdMobManager
import com.example.core.UnifiedAdsManager
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.StatusPill
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private data class E2eVerificationReport(
    val passed: Boolean,
    val summary: String,
    val lines: List<String>
)

private object DevAdE2eRunner {
    private const val PRODUCTION_WORKER_HOST = "bcp-arena-worker.souvikpatiofficial.workers.dev"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    fun resolveDevBaseUrl(): String = BuildConfig.DEV_TEST_BACKEND_URL.trim().trimEnd('/')

    private fun isValidIsolatedDevUrl(url: String): Boolean {
        if (!url.startsWith("https://", ignoreCase = true)) return false
        val host = runCatching { Uri.parse(url).host?.lowercase().orEmpty() }.getOrDefault("")
        if (host.isBlank()) return false
        if (host == PRODUCTION_WORKER_HOST) return false
        val prodUrl = BuildConfig.BACKEND_BASE_URL.trim().trimEnd('/')
        if (prodUrl.isNotBlank() && url.equals(prodUrl, ignoreCase = true)) return false
        return true
    }

    suspend fun verifyAfterTestAd(
        userId: String,
        claimId: String,
        resolvedUnitId: String
    ): E2eVerificationReport = withContext(Dispatchers.IO) {
        val baseUrl = resolveDevBaseUrl()
        val lines = mutableListOf<String>()

        if (!BuildConfig.DEBUG) {
            return@withContext E2eVerificationReport(false, "Blocked outside Debug build.", lines)
        }
        if (!isValidIsolatedDevUrl(baseUrl)) {
            return@withContext E2eVerificationReport(
                false,
                "DEV_TEST_BACKEND_URL must be an HTTPS URL pointing to the separate dev Worker (not production).",
                listOf("Configured DEV_TEST_BACKEND_URL: ${baseUrl.ifBlank { "<unset>" }}")
            )
        }
        if (resolvedUnitId != AdMobManager.TEST_REWARDED_ID) {
            return@withContext E2eVerificationReport(
                false,
                "Refused: ad unit was not Google's official test rewarded ad unit.",
                listOf("Got: $resolvedUnitId")
            )
        }

        val auth = FirebaseAuth.getInstance()
        val currentUser = auth.currentUser
            ?: return@withContext E2eVerificationReport(false, "No authenticated Firebase test user.", lines)
        val idToken = currentUser.getIdToken(true).await().token
            ?: return@withContext E2eVerificationReport(false, "Unable to fetch Firebase ID token.", lines)

        val db = FirebaseFirestore.getInstance()
        // 1. Read BEFORE balances strictly from Firestore server.
        val bcpBeforeSnap = db.collection("wallets").document(userId).get(Source.SERVER).await()
        val diaBeforeSnap = db.collection("diamond_wallets").document(userId).get(Source.SERVER).await()
        val bcpBefore = bcpBeforeSnap.getLong("totalBalance") ?: 0L
        val diaBefore = diaBeforeSnap.getLong("balance") ?: 0L
        lines += "User: ${currentUser.email ?: userId}"
        lines += "Test Ad Unit: ${AdMobManager.TEST_REWARDED_ID}"
        lines += "Claim ID: $claimId"
        lines += "BEFORE -> BCP: $bcpBefore | Diamonds: $diaBefore"

        // 2. Authenticate strictly with Firebase RS256 ID token (zero shared secret in APK).
        val payload = JSONObject()
            .put("idempotencyKey", claimId)
            .put(
                "payload",
                JSONObject()
                    .put("adUnitId", resolvedUnitId)
                    .put("adNetwork", "ADMOB")
                    .put("featureKey", "watch_ad")
                    .put("adClaimId", claimId)
            )
            .toString()

        val url = "$baseUrl/api/dev/rewards/test-ad-credit"
        val (firstCode, firstBody) = postDevTestCredit(url, idToken, payload)
        val firstJson = runCatching { JSONObject(firstBody) }.getOrNull()
        if (firstCode !in 200..299 || firstJson?.optBoolean("success", false) != true) {
            val serverMsg = firstJson?.optString("message").orEmpty().ifBlank { firstBody.take(180) }
            lines += "Credit POST HTTP $firstCode: $serverMsg"
            return@withContext E2eVerificationReport(
                false,
                "Dev backend rejected test credit (HTTP $firstCode).",
                lines
            )
        }

        val rewardBcp = firstJson.optLong("rewardBcp", 0L)
        val rewardDia = firstJson.optLong("diamondReward", 0L)
        val bcpTxId = firstJson.optString("bcpTransactionId", "")
        val diaLedgerId = firstJson.optString("diamondLedgerId", "")
        lines += "Credit HTTP $firstCode: +$rewardBcp BCP, +$rewardDia Diamonds"

        // 3. Replay exact same claimId to verify duplicate-callback guard rejects with 409.
        val (dupCode, dupBody) = postDevTestCredit(url, idToken, payload)
        val dupJson = runCatching { JSONObject(dupBody) }.getOrNull()
        val dupBlocked = dupCode == 409 && dupJson?.optBoolean("duplicate", false) == true
        lines += "Duplicate replay HTTP $dupCode (blocked=$dupBlocked)"

        // 4. Re-read AFTER balances & ledger docs strictly from Firestore server.
        val bcpAfterSnap = db.collection("wallets").document(userId).get(Source.SERVER).await()
        val diaAfterSnap = db.collection("diamond_wallets").document(userId).get(Source.SERVER).await()
        val bcpAfter = bcpAfterSnap.getLong("totalBalance") ?: 0L
        val diaAfter = diaAfterSnap.getLong("balance") ?: 0L
        lines += "AFTER  -> BCP: $bcpAfter (delta=${bcpAfter - bcpBefore}) | Diamonds: $diaAfter (delta=${diaAfter - diaBefore})"

        val bcpTxSnap = if (bcpTxId.isNotBlank()) {
            db.collection("transactions").document(bcpTxId).get(Source.SERVER).await()
        } else null
        val bcpTxOk = bcpTxSnap?.exists() == true &&
            (bcpTxSnap.getLong("amount") ?: -1L) == rewardBcp &&
            bcpTxSnap.getBoolean("devTestVerification") == true
        lines += "BCP Ledger [$bcpTxId]: ${if (bcpTxOk) "VERIFIED" else "MISMATCH"}"

        val diaLedgerOk = if (rewardDia > 0L && diaLedgerId.isNotBlank()) {
            val diaTxSnap = db.collection("diamond_ledger").document(diaLedgerId).get(Source.SERVER).await()
            val ok = diaTxSnap.exists() &&
                (diaTxSnap.getLong("amount") ?: -1L) == rewardDia &&
                diaTxSnap.getBoolean("devTestVerification") == true
            lines += "Diamond Ledger [$diaLedgerId]: ${if (ok) "VERIFIED" else "MISMATCH"}"
            ok
        } else {
            lines += "Diamond Ledger: skipped (configured reward is 0)"
            true
        }

        val bcpDeltaOk = (bcpAfter - bcpBefore) == rewardBcp
        val diaDeltaOk = (diaAfter - diaBefore) == rewardDia
        val allPassed = bcpDeltaOk && diaDeltaOk && bcpTxOk && diaLedgerOk && dupBlocked
        val summary = if (allPassed) {
            "PASS: +$rewardBcp BCP & +$rewardDia Diamonds verified in Firestore; duplicate blocked."
        } else {
            "FAIL: Check mismatch (bcpDelta=$bcpDeltaOk, diaDelta=$diaDeltaOk, bcpTx=$bcpTxOk, diaTx=$diaLedgerOk, dup=$dupBlocked)."
        }
        E2eVerificationReport(allPassed, summary, lines)
    }

    private fun postDevTestCredit(
        url: String,
        idToken: String,
        jsonBody: String
    ): Pair<Int, String> {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $idToken")
            .post(jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        httpClient.newCall(req).execute().use { resp ->
            return resp.code to resp.body?.string().orEmpty()
        }
    }
}

@Composable
fun DevAdE2ePanel(
    activity: Activity?,
    userId: String,
    unifiedAdsManager: UnifiedAdsManager
) {
    if (!BuildConfig.DEBUG) return
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var report by remember { mutableStateOf<E2eVerificationReport?>(null) }

    val baseUrl = remember { DevAdE2eRunner.resolveDevBaseUrl() }
    val devUrlReady = remember(baseUrl) {
        baseUrl.startsWith("https://", ignoreCase = true) &&
            !baseUrl.contains("bcp-arena-worker.souvikpatiofficial.workers.dev", ignoreCase = true)
    }

    Arena3dCard(
        accentColor = IndigoAccent,
        cornerRadius = 18.dp,
        elevation = 2.dp,
        contentPadding = PaddingValues(14.dp),
        modifier = Modifier.testTag("debug_e2e_ad_panel")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Debug E2E Ad -> Wallet Check",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            StatusPill(
                text = if (devUrlReady) "DEV WORKER" else "DEV URL UNSET",
                containerColor = (if (devUrlReady) GoldAccent else CoralDanger).copy(alpha = 0.16f),
                contentColor = if (devUrlReady) GoldAccent else CoralDanger
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Plays Google's official Test Rewarded Ad, authenticates with your allowlisted Firebase ID token (no secret embedded in APK) against the separate dev Worker, replays claimId to verify 409 duplicate rejection, and reads both Firestore wallets & ledgers from server.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Dev Worker: ${baseUrl.ifBlank { "<unset>" }}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Arena3dCompactButton(
                text = if (running) "Running..." else "Run Test Ad -> Wallet Check",
                enabled = !running && activity != null && userId.isNotBlank() && devUrlReady,
                containerColor = IndigoAccent,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("debug_e2e_run_button"),
                onClick = {
                    val act = activity ?: return@Arena3dCompactButton
                    running = true
                    report = null
                    statusText = "Loading Google test rewarded ad..."
                    unifiedAdsManager.adMobManager.showRewardedAd(
                        activity = act,
                        userId = userId,
                        configuredUnitId = AdMobManager.TEST_REWARDED_ID,
                        useTestIds = true,
                        placementTag = "dev_e2e_watch_ad",
                        onEarnedReward = { resolvedUnitId, claimId ->
                            statusText = "Ad completed. Verifying dev backend credit, duplicate guard, and Firestore server state..."
                            scope.launch {
                                val res = runCatching {
                                    DevAdE2eRunner.verifyAfterTestAd(userId, claimId, resolvedUnitId)
                                }.getOrElse { err ->
                                    E2eVerificationReport(
                                        false,
                                        "Exception: ${err.message ?: err.javaClass.simpleName}",
                                        emptyList()
                                    )
                                }
                                report = res
                                statusText = null
                                running = false
                            }
                        },
                        onDismissedWithoutReward = {
                            running = false
                            statusText = "Test ad closed before completion. No credit sent."
                        },
                        onFailedToShow = { err ->
                            running = false
                            statusText = "Test ad failed to show: $err"
                        }
                    )
                }
            )
            if (running) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.padding(4.dp))
            }
        }

        statusText?.let { msg ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = msg,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        report?.let { res ->
            Spacer(Modifier.height(10.dp))
            val accent = if (res.passed) EmeraldPrimary else CoralDanger
            Surface(
                color = accent.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("debug_e2e_result_box")
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = res.summary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                    res.lines.forEach { line ->
                        Text(
                            text = line,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
