package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.AdNetworkStatusSnapshot
import com.example.data.model.AdCooldownConfigPayload
import com.example.data.model.AdCooldownTier
import com.example.data.model.AdMobAppIdConfigPayload
import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.GameContestConfig
import com.example.data.model.GameContestsPayload
import com.example.data.model.LudoMode
import com.example.data.model.LudoRoom
import com.example.data.model.LudoSettingsPayload
import com.example.domain.AdCooldownPolicy
import com.example.domain.GamePointsPolicy
import com.example.ui.components.Arena3dCard
import com.example.ui.components.Arena3dCompactButton
import com.example.ui.components.Arena3dIconBadge
import com.example.ui.components.Arena3dPillTab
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
fun AdminAdsMediationSection(
    adMobSettings: AdMobSettingsPayload,
    adMobAppIdConfig: AdMobAppIdConfigPayload = AdMobAppIdConfigPayload(),
    adCooldownConfig: AdCooldownConfigPayload,
    networkHealth: Map<AdNetworkType, String> = emptyMap(),
    networkStatus: Map<AdNetworkType, AdNetworkStatusSnapshot> = emptyMap(),
    diagnostics: List<com.example.core.AdDiagnosticEntry> = emptyList(),
    unityS2sVerified: Boolean = false,
    metaSsvVerified: Boolean = false,
    inFlightActions: Set<String> = emptySet(),
    onSaveAdMob: (AdMobSettingsPayload) -> Unit,
    onSaveAdMobAppId: (String) -> Unit = {},
    onSaveAdCooldown: (AdCooldownConfigPayload) -> Unit,
    onClearDiagnostics: () -> Unit = {},
    onDebugPreviewRewarded: ((AdNetworkType, (String) -> Unit) -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val savingCooldowns = "save_ad_cooldowns" in inFlightActions

        AdminAdsNetworksAndPlacementsContent(
            adMobSettings = adMobSettings,
            adMobAppIdConfig = adMobAppIdConfig,
            networkHealth = networkHealth,
            networkStatus = networkStatus,
            diagnostics = diagnostics,
            unityS2sVerified = unityS2sVerified,
            metaSsvVerified = metaSsvVerified,
            inFlightActions = inFlightActions,
            onSaveAdMob = onSaveAdMob,
            onSaveAdMobAppId = onSaveAdMobAppId,
            onClearDiagnostics = onClearDiagnostics,
            onDebugPreviewRewarded = onDebugPreviewRewarded
        )

        // Tiered Ad Reward & Cooldown Config Card
        var scratchCooldownEn by remember(adCooldownConfig) { mutableStateOf(adCooldownConfig.scratchCooldownEnabled) }
        var scratchTiers by remember(adCooldownConfig) {
            mutableStateOf(adCooldownConfig.scratchTiers.ifEmpty { AdCooldownConfigPayload.defaultScratchTiers() })
        }
        var spinCooldownEn by remember(adCooldownConfig) { mutableStateOf(adCooldownConfig.spinCooldownEnabled) }
        var spinTiers by remember(adCooldownConfig) {
            mutableStateOf(adCooldownConfig.spinTiers.ifEmpty { AdCooldownConfigPayload.defaultSpinTiers() })
        }
        var watchCooldownEn by remember(adCooldownConfig) { mutableStateOf(adCooldownConfig.watchAdCooldownEnabled) }
        var watchTiers by remember(adCooldownConfig) {
            mutableStateOf(adCooldownConfig.watchAdTiers.ifEmpty { AdCooldownConfigPayload.defaultWatchAdTiers() })
        }

        val scratchValid = remember(scratchTiers) { AdCooldownPolicy.validateTiers(scratchTiers) }
        val spinValid = remember(spinTiers) { AdCooldownPolicy.validateTiers(spinTiers) }
        val watchValid = remember(watchTiers) { AdCooldownPolicy.validateTiers(watchTiers) }

        Arena3dCard(accentColor = GoldAccent, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.Timer, accent = GoldAccent, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Rewarded Ad Tiers & Cooldowns",
                    subtitle = "Set reward BCP and wait timers per ad range",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dToggleRow("Scratch Card Ad Tiers Enabled", scratchCooldownEn, { scratchCooldownEn = it }, accentColor = EmeraldPrimary)
            Spacer(Modifier.height(8.dp))
            CooldownTierEditorList(
                title = "Scratch Card Tiers",
                tiers = scratchTiers,
                accent = EmeraldPrimary,
                errorText = scratchValid.exceptionOrNull()?.message,
                onChange = { scratchTiers = it }
            )

            Spacer(Modifier.height(14.dp))
            Arena3dToggleRow("Spin Wheel Ad Tiers Enabled", spinCooldownEn, { spinCooldownEn = it }, accentColor = GoldAccent)
            Spacer(Modifier.height(8.dp))
            CooldownTierEditorList(
                title = "Spin Wheel Tiers",
                tiers = spinTiers,
                accent = GoldAccent,
                errorText = spinValid.exceptionOrNull()?.message,
                onChange = { spinTiers = it }
            )

            Spacer(Modifier.height(14.dp))
            Arena3dToggleRow("Watch Ad Tiers Enabled", watchCooldownEn, { watchCooldownEn = it }, accentColor = IndigoAccent)
            Spacer(Modifier.height(8.dp))
            CooldownTierEditorList(
                title = "Watch Ad Tiers",
                tiers = watchTiers,
                accent = IndigoAccent,
                errorText = watchValid.exceptionOrNull()?.message,
                onChange = { watchTiers = it }
            )

            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = if (savingCooldowns) "Saving Rules..." else "Save Tiered Ad Rules",
                enabled = !savingCooldowns && scratchValid.isSuccess && spinValid.isSuccess && watchValid.isSuccess,
                isLoading = savingCooldowns,
                onClick = {
                    onSaveAdCooldown(
                        AdCooldownConfigPayload(
                            scratchCooldownEnabled = scratchCooldownEn,
                            scratchTiers = scratchTiers,
                            spinCooldownEnabled = spinCooldownEn,
                            spinTiers = spinTiers,
                            watchAdCooldownEnabled = watchCooldownEn,
                            watchAdTiers = watchTiers
                        )
                    )
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                skirtColor = BrandBlueSkirt,
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_cooldowns_button")
            )
        }
    }
}

@Composable
private fun CooldownTierEditorList(
    title: String,
    tiers: List<AdCooldownTier>,
    accent: Color,
    errorText: String?,
    onChange: (List<AdCooldownTier>) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (errorText != null) {
                Text(errorText, style = MaterialTheme.typography.labelSmall, color = CoralDanger)
            }
        }
        Arena3dCompactButton(
            text = "Add Tier",
            icon = Icons.Filled.Add,
            filled = false,
            containerColor = accent,
            onClick = {
                val nextStart = (tiers.maxOfOrNull { maxOf(it.startAdNumber, it.endAdNumber) } ?: 0L) + 1L
                onChange(
                    tiers + AdCooldownTier(
                        id = "tier_${UUID.randomUUID().toString().take(6)}",
                        startAdNumber = nextStart,
                        endAdNumber = 0L,
                        rewardBcp = 10L,
                        cooldownSeconds = 60L,
                        enabled = true
                    )
                )
            }
        )
    }
    Spacer(Modifier.height(6.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiers.forEachIndexed { idx, tier ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Arena3dTextField(
                        value = tier.startAdNumber.toString(),
                        onValueChange = { v ->
                            val mutable = tiers.toMutableList()
                            mutable[idx] = tier.copy(startAdNumber = (v.toLongOrNull() ?: 1L).coerceAtLeast(1L))
                            onChange(mutable)
                        },
                        label = "From #",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Arena3dTextField(
                        value = tier.endAdNumber.toString(),
                        onValueChange = { v ->
                            val mutable = tiers.toMutableList()
                            mutable[idx] = tier.copy(endAdNumber = (v.toLongOrNull() ?: 0L).coerceAtLeast(0L))
                            onChange(mutable)
                        },
                        label = "To # (0=+)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Arena3dTextField(
                        value = tier.rewardBcp.toString(),
                        onValueChange = { v ->
                            val mutable = tiers.toMutableList()
                            mutable[idx] = tier.copy(rewardBcp = (v.toLongOrNull() ?: 0L).coerceIn(0L, 1000L))
                            onChange(mutable)
                        },
                        label = "Reward BCP",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Arena3dTextField(
                        value = tier.cooldownSeconds.toString(),
                        onValueChange = { v ->
                            val mutable = tiers.toMutableList()
                            mutable[idx] = tier.copy(cooldownSeconds = (v.toLongOrNull() ?: 0L).coerceIn(0L, 86400L))
                            onChange(mutable)
                        },
                        label = "Wait (s)",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Arena3dCompactButton(
                        text = if (tier.enabled) "ON" else "OFF",
                        filled = tier.enabled,
                        containerColor = accent,
                        contentColor = Color.White,
                        onClick = {
                            val mutable = tiers.toMutableList()
                            mutable[idx] = tier.copy(enabled = !tier.enabled)
                            onChange(mutable)
                        }
                    )
                    if (tiers.size > 1) {
                        IconButton(onClick = {
                            val mutable = tiers.toMutableList()
                            mutable.removeAt(idx)
                            onChange(mutable)
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Remove Tier", tint = CoralDanger)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminGameContestsSection(
    gameContests: GameContestsPayload,
    ludoSettings: LudoSettingsPayload,
    ludoRooms: List<LudoRoom>,
    onSaveContests: (GameContestsPayload) -> Unit,
    onSaveLudoSettings: (LudoSettingsPayload) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        var contestsList by remember(gameContests) {
            mutableStateOf(gameContests.contests.ifEmpty { GameContestsPayload.defaultContests() })
        }
        var editingId by remember { mutableStateOf<String?>(null) }
        val editingItem = remember(editingId, contestsList) { contestsList.firstOrNull { it.id == editingId } }
        var cTitle by remember(editingId, editingItem) {
            mutableStateOf(editingItem?.title ?: "")
        }
        var cMode by remember(editingId, editingItem) {
            mutableStateOf(
                editingItem?.let { raw ->
                    LudoMode.entries.firstOrNull { it.name == raw.mode } ?: LudoMode.TWO_PLAYER
                } ?: LudoMode.TWO_PLAYER
            )
        }
        var cEntry by remember(editingId, editingItem) {
            mutableStateOf((editingItem?.entryFeeBcp ?: 10L).toString())
        }
        var cPrize by remember(editingId, editingItem) {
            mutableStateOf((editingItem?.winningPrizeBcp ?: 20L).toString())
        }
        var cBonus by remember(editingId, editingItem) {
            mutableStateOf((editingItem?.winnerAdBonusBcp ?: 10L).toString())
        }
        var cChance by remember(editingId, editingItem) {
            mutableStateOf(editingItem?.winningChanceLabel ?: "50% • Balanced")
        }
        var cRules by remember(editingId, editingItem) {
            mutableStateOf(editingItem?.rules ?: "Standard Ludo rules. Capture opponents on non-safe squares.")
        }

        Arena3dCard(accentColor = GamePointsTeal, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.EmojiEvents, accent = GamePointsTeal, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = if (editingId == null) "Create Game Contest" else "Edit Contest",
                    subtitle = "BCP entry fees, prizes & optional Winner Ad bonus",
                    actionText = if (editingId != null) "Cancel" else null,
                    onActionClick = if (editingId != null) { { editingId = null } } else null,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Arena3dTextField(value = cTitle, onValueChange = { cTitle = it }, label = "Contest Name")
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(LudoMode.entries) { mode ->
                    Arena3dPillTab(
                        selected = cMode == mode,
                        label = mode.label,
                        selectedColor = GamePointsTeal,
                        selectedSecondaryColor = GamePointsTeal,
                        onClick = { cMode = mode }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dTextField(
                    value = cEntry,
                    onValueChange = { cEntry = it },
                    label = "Entry BCP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = cPrize,
                    onValueChange = { cPrize = it },
                    label = "Win Prize BCP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Arena3dTextField(
                    value = cBonus,
                    onValueChange = { cBonus = it },
                    label = "Winner Ad +BCP",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = cChance, onValueChange = { cChance = it }, label = "Winning Chance Label (e.g., 50% • Easy)")
            Spacer(Modifier.height(8.dp))
            Arena3dTextField(value = cRules, onValueChange = { cRules = it }, label = "Contest Rules", singleLine = false, minLines = 2)
            Spacer(Modifier.height(12.dp))

            val draftContest = GameContestConfig(
                id = editingId ?: "contest_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                title = cTitle.trim(),
                mode = cMode.name,
                entryFeeBcp = (cEntry.toLongOrNull() ?: 0L).coerceAtLeast(0L),
                winningPrizeBcp = (cPrize.toLongOrNull() ?: 0L).coerceAtLeast(0L),
                winningChanceLabel = cChance.trim().ifBlank { "Balanced" },
                winnerAdBonusBcp = (cBonus.toLongOrNull() ?: 0L).coerceAtLeast(0L),
                rules = cRules.trim().ifBlank { "Standard Ludo rules." },
                enabled = contestsList.firstOrNull { it.id == editingId }?.enabled ?: true,
                displayOrder = contestsList.firstOrNull { it.id == editingId }?.displayOrder ?: contestsList.size
            )
            val validContest = GamePointsPolicy.validateContestConfig(draftContest)

            Tactile3dButton(
                text = if (editingId == null) "Add Contest" else "Update Contest",
                enabled = validContest.isSuccess,
                onClick = {
                    val updated = if (editingId == null) {
                        contestsList + draftContest
                    } else {
                        contestsList.map { if (it.id == editingId) draftContest else it }
                    }
                    contestsList = updated
                    editingId = null
                    cTitle = ""
                    cEntry = "10"
                    cPrize = "20"
                    cBonus = "10"
                    cChance = "50% • Balanced"
                    cRules = "Standard Ludo rules. Capture opponents on non-safe squares."
                    onSaveContests(GameContestsPayload(contests = updated))
                },
                containerColor = GamePointsTeal,
                contentColor = Color.White,
                skirtColor = GamePointsSkirt,
                height = 46.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("admin_save_contest_button")
            )
        }

        SectionHeader(title = "Configured Contests (${contestsList.size})", subtitle = "Students join enabled contests directly on the Game screen")
        contestsList.forEach { contest ->
            Arena3dCard(accentColor = if (contest.enabled) GamePointsTeal else MaterialTheme.colorScheme.outline, contentPadding = PaddingValues(14.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(contest.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${contest.mode.replace("_", " ")} • Entry ${contest.entryFeeBcp} BCP -> Win ${contest.winningPrizeBcp} BCP (+${contest.winnerAdBonusBcp} Ad Bonus)",
                            style = MaterialTheme.typography.bodySmall,
                            color = GamePointsTeal
                        )
                    }
                    StatusPill(
                        text = if (contest.enabled) "ACTIVE" else "PAUSED",
                        containerColor = if (contest.enabled) EmeraldPrimary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (contest.enabled) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Arena3dCompactButton(
                        text = "Edit",
                        icon = Icons.Filled.Edit,
                        filled = false,
                        onClick = { editingId = contest.id }
                    )
                    Arena3dCompactButton(
                        text = if (contest.enabled) "Pause" else "Enable",
                        icon = Icons.Filled.PowerSettingsNew,
                        filled = false,
                        containerColor = if (contest.enabled) GoldAccent else EmeraldPrimary,
                        onClick = {
                            val updated = contestsList.map { if (it.id == contest.id) it.copy(enabled = !it.enabled) else it }
                            contestsList = updated
                            onSaveContests(GameContestsPayload(contests = updated))
                        }
                    )
                    if (contestsList.size > 1) {
                        Arena3dCompactButton(
                            text = "Delete",
                            icon = Icons.Filled.Delete,
                            filled = false,
                            containerColor = CoralDanger,
                            onClick = {
                                val updated = contestsList.filterNot { it.id == contest.id }
                                contestsList = updated
                                onSaveContests(GameContestsPayload(contests = updated))
                            }
                        )
                    }
                }
            }
        }

        // Global Ludo Rules Card
        var contestMode by remember(ludoSettings) { mutableStateOf(ludoSettings.contestModeEnabled) }
        var freePlay by remember(ludoSettings) { mutableStateOf(ludoSettings.freePlayEnabled) }
        var p2Enabled by remember(ludoSettings) { mutableStateOf(ludoSettings.twoPlayerEnabled) }
        var p3Enabled by remember(ludoSettings) { mutableStateOf(ludoSettings.threePlayerEnabled) }
        var p4Enabled by remember(ludoSettings) { mutableStateOf(ludoSettings.fourPlayerEnabled) }
        var extraSix by remember(ludoSettings) { mutableStateOf(ludoSettings.extraTurnOnSix) }
        var extraCapture by remember(ludoSettings) { mutableStateOf(ludoSettings.extraTurnOnCapture) }

        Arena3dCard(accentColor = MaterialTheme.colorScheme.primary, contentPadding = PaddingValues(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arena3dIconBadge(icon = Icons.Filled.SportsEsports, accent = MaterialTheme.colorScheme.primary, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                SectionHeader(
                    title = "Global Ludo Board Rules",
                    subtitle = "${ludoRooms.size} total rooms tracked in Firestore",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Arena3dToggleRow("Contests Enabled", contestMode, { contestMode = it }, accentColor = GamePointsTeal)
                Arena3dToggleRow("Allow Free-Entry Contests", freePlay, { freePlay = it }, accentColor = GamePointsTeal)
                Arena3dToggleRow("Allow 2P Tables", p2Enabled, { p2Enabled = it }, accentColor = GamePointsTeal)
                Arena3dToggleRow("Allow 3P Tables", p3Enabled, { p3Enabled = it }, accentColor = GamePointsTeal)
                Arena3dToggleRow("Allow 4P Tables", p4Enabled, { p4Enabled = it }, accentColor = GamePointsTeal)
                Arena3dToggleRow("Extra Turn on Rolling 6", extraSix, { extraSix = it }, accentColor = GamePointsTeal)
                Arena3dToggleRow("Extra Turn on Capture", extraCapture, { extraCapture = it }, accentColor = GamePointsTeal)
            }
            Spacer(Modifier.height(12.dp))
            Tactile3dButton(
                text = "Save Game Rules",
                onClick = {
                    onSaveLudoSettings(
                        ludoSettings.copy(
                            contestModeEnabled = contestMode,
                            freePlayEnabled = freePlay,
                            twoPlayerEnabled = p2Enabled,
                            threePlayerEnabled = p3Enabled,
                            fourPlayerEnabled = p4Enabled,
                            extraTurnOnSix = extraSix,
                            extraTurnOnCapture = extraCapture
                        )
                    )
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                skirtColor = BrandBlueSkirt,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (ludoRooms.isEmpty()) {
            EmptyStateCard("No Active Contests", "Active contest matches appear here once players join.")
        } else {
            SectionHeader(title = "Recent Contest Matches (${ludoRooms.size})")
            ludoRooms.take(10).forEach { room ->
                Arena3dCard(accentColor = GamePointsTeal, contentPadding = PaddingValues(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "${room.contestTitle.ifBlank { room.mode }} • Code ${room.roomCode}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(room.status, GamePointsTeal.copy(alpha = 0.14f), GamePointsTeal)
                    }
                    Text(
                        text = "Entry ${room.entryFeeBcp} BCP • Prize ${room.rewardBcp} BCP • Players ${room.playerUids.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
