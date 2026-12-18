package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.data.model.AdAnalyticsEvent
import com.example.data.model.AdFormatType
import com.example.data.model.AdNetworkType
import com.example.data.model.AdRevenueReportEntry
import com.example.domain.AdAnalyticsCalculator
import com.example.domain.AdAnalyticsGroupRow
import com.example.domain.AdminDateFilter
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPillTab
import com.example.ui.components.Arena3dTextField
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.Tactile3dButton
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.IndigoAccent
import com.example.ui.theme.IndigoSkirt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AdminAdsAnalyticsSection(
    analyticsEvents: List<AdAnalyticsEvent>,
    revenueReports: List<AdRevenueReportEntry>,
    inFlightActions: Set<String> = emptySet(),
    onSaveRevenueReport: (AdRevenueReportEntry, () -> Unit) -> Unit,
    onDeleteRevenueReport: (String) -> Unit
) {
    var selectedFilter by remember { mutableStateOf(AdminDateFilter.SEVEN_DAYS) }
    val summary = remember(selectedFilter, analyticsEvents) {
        AdAnalyticsCalculator.compute(selectedFilter, analyticsEvents)
    }
    val reportedSummary = remember(revenueReports) {
        AdAnalyticsCalculator.summarizeReportedRevenue(revenueReports)
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Arena3dCard(accentColor = IndigoAccent, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.Analytics, accent = IndigoAccent, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Live Ad Funnel Analytics",
                    subtitle = "Real client-recorded ad events (${selectedFilter.subtitle})",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AdminDateFilter.entries) { filter ->
                    Arena3dPillTab(
                        selected = selectedFilter == filter,
                        label = filter.label,
                        onClick = { selectedFilter = filter },
                        modifier = Modifier.testTag("admin_ad_analytics_filter_${filter.name.lowercase()}")
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FunnelTile("Requests", "${summary.totalRequests}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                FunnelTile("Loads", "${summary.totalLoads}", EmeraldPrimary, Modifier.weight(1f))
                FunnelTile("Impressions", "${summary.totalImpressions}", IndigoAccent, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FunnelTile("Completions", "${summary.totalCompletions}", EmeraldPrimary, Modifier.weight(1f))
                FunnelTile("Failures", "${summary.totalFailures}", CoralDanger, Modifier.weight(1f))
                FunnelTile("Fill %", "${"%.1f".format(summary.fillRatePercent)}%", GoldAccent, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FunnelTile("Show %", "${"%.1f".format(summary.showRatePercent)}%", IndigoAccent, Modifier.weight(1f))
                FunnelTile("Complete %", "${"%.1f".format(summary.completionRatePercent)}%", EmeraldPrimary, Modifier.weight(1f))
                FunnelTile("Fail %", "${"%.1f".format(summary.failureRatePercent)}%", CoralDanger, Modifier.weight(1f))
            }
        }

        if (analyticsEvents.isEmpty()) {
            EmptyStateCard(
                title = "No Live Ad Events Yet",
                message = "As users request, load, view, and complete ads across AdMob, Unity, and Meta, live funnel metrics appear here."
            )
        } else {
            AnalyticsGroupCard("By Ad Network", summary.byNetwork, IndigoAccent)
            AnalyticsGroupCard("By Ad Format", summary.byFormat, EmeraldPrimary)
            AnalyticsGroupCard("By Placement / Screen", summary.byPlacement, GoldAccent)
            AnalyticsGroupCard("By Country", summary.byCountry, MaterialTheme.colorScheme.primary)
        }

        // Manual / Network-Reported eCPM & Revenue Card (Strictly separate, never auto-estimated)
        val todayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
        var rDate by remember { mutableStateOf(todayStr) }
        var rNetwork by remember { mutableStateOf(AdNetworkType.ADMOB.name) }
        var rFormat by remember { mutableStateOf(AdFormatType.REWARDED.name) }
        var rPlacement by remember { mutableStateOf("all") }
        var rCountry by remember { mutableStateOf("IN") }
        var rImpressions by remember { mutableStateOf("") }
        var rEcpm by remember { mutableStateOf("") }
        var rRevenue by remember { mutableStateOf("") }
        var rNote by remember { mutableStateOf("") }
        val savingReport = "save_revenue_report" in inFlightActions

        Arena3dCard(accentColor = GoldAccent, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.AttachMoney, accent = GoldAccent, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Reported eCPM & Revenue",
                    subtitle = "Manual / Network-Reported (Not Auto-Estimated)",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            StatusPill(
                text = "MANUAL / NETWORK-REPORTED ONLY",
                containerColor = GoldAccent.copy(alpha = 0.16f),
                contentColor = GoldAccent
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FunnelTile("Reported Imp.", "${reportedSummary.totalReportedImpressions}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                FunnelTile("Reported Rev", "$${"%.2f".format(reportedSummary.totalReportedRevenueUsd)}", EmeraldPrimary, Modifier.weight(1f))
                FunnelTile("Weighted eCPM", "$${"%.2f".format(reportedSummary.weightedAverageEcpmUsd)}", GoldAccent, Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))

            Text("Log Official Dashboard Report", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AdNetworkType.entries) { net ->
                    Arena3dPillTab(
                        selected = rNetwork == net.name,
                        label = net.name,
                        onClick = { rNetwork = net.name }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AdFormatType.entries) { fmt ->
                    Arena3dPillTab(
                        selected = rFormat == fmt.name,
                        label = fmt.label,
                        onClick = { rFormat = fmt.name }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = rDate,
                    onValueChange = { rDate = it },
                    label = "Date (YYYY-MM-DD)",
                    modifier = Modifier.weight(1.2f)
                )
                Arena3dTextField(
                    value = rCountry,
                    onValueChange = { rCountry = it.uppercase(Locale.US) },
                    label = "Country",
                    modifier = Modifier.weight(0.8f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(
                value = rPlacement,
                onValueChange = { rPlacement = it },
                label = "Placement (e.g., all, scratch_card, ludo)"
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = rImpressions,
                    onValueChange = { rImpressions = it },
                    label = "Reported Imp.",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = rEcpm,
                    onValueChange = { rEcpm = it },
                    label = "eCPM ($)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = rRevenue,
                    onValueChange = { rRevenue = it },
                    label = "Revenue ($)",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(
                value = rNote,
                onValueChange = { rNote = it },
                label = "Dashboard Source / Note (optional)"
            )
            Spacer(Modifier.height(10.dp))
            Tactile3dButton(
                text = if (savingReport) "Saving Report..." else "Save Reported Revenue",
                enabled = !savingReport && rDate.trim().matches(Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")),
                onClick = {
                    val imp = rImpressions.toLongOrNull() ?: 0L
                    val ecpm = rEcpm.toDoubleOrNull() ?: 0.0
                    val rev = rRevenue.toDoubleOrNull() ?: 0.0
                    onSaveRevenueReport(
                        AdRevenueReportEntry(
                            dateKey = rDate.trim(),
                            network = rNetwork,
                            format = rFormat,
                            placement = rPlacement.trim().ifBlank { "all" },
                            countryCode = rCountry.trim().ifBlank { "ALL" },
                            reportedImpressions = imp,
                            reportedEcpmUsd = ecpm,
                            reportedRevenueUsd = rev,
                            note = rNote.trim()
                        )
                    ) {
                        rImpressions = ""
                        rEcpm = ""
                        rRevenue = ""
                        rNote = ""
                    }
                },
                containerColor = IndigoAccent,
                contentColor = Color.White,
                skirtColor = IndigoSkirt,
                height = 48.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_revenue_report_button")
            )

            if (revenueReports.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    revenueReports.take(20).forEach { entry ->
                        Arena3dCard(
                            accentColor = EmeraldPrimary,
                            elevation = 2.dp,
                            cornerRadius = 14.dp,
                            contentPadding = PaddingValues(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${entry.dateKey} • ${entry.network} • ${entry.format}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Imp: ${entry.reportedImpressions} • eCPM: $${"%.2f".format(entry.reportedEcpmUsd)} • Rev: $${"%.2f".format(entry.reportedRevenueUsd)} (${entry.countryCode})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (entry.note.isNotBlank()) {
                                        Text(entry.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                IconButton(
                                    onClick = { onDeleteRevenueReport(entry.id) },
                                    enabled = "delete_rev_${entry.id}" !in inFlightActions
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "Delete reported revenue entry",
                                        tint = CoralDanger,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FunnelTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Arena3dCard(
        accentColor = accent,
        elevation = 2.dp,
        cornerRadius = 14.dp,
        contentPadding = PaddingValues(10.dp),
        modifier = modifier
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = accent, maxLines = 1)
    }
}

@Composable
private fun AnalyticsGroupCard(
    title: String,
    rows: List<AdAnalyticsGroupRow>,
    accent: Color
) {
    if (rows.isEmpty()) return
    Arena3dCard(accentColor = accent, contentPadding = PaddingValues(14.dp)) {
        SectionHeader(title = title, subtitle = "Requests / Loads / Impressions / Completions / Failures")
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.take(12).forEach { row ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(row.key, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Fill ${"%.1f".format(row.fillRatePercent)}% • Comp ${"%.1f".format(row.completionRatePercent)}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = accent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "Req ${row.requests} • Load ${row.loads} • Imp ${row.impressions} • Comp ${row.completions} • Fail ${row.failures}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
