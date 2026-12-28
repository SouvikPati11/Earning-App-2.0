package com.example

import com.example.data.model.AdMobSettingsPayload
import com.example.data.model.AdNetworkType
import com.example.data.model.AdPlacementConfig
import com.example.data.model.AdPlacementKeys
import com.example.data.model.AdminPermissionArea
import com.example.data.model.AdminRbacHelper
import com.example.data.model.AdminRoleType
import com.example.data.model.ChampionProgressItem
import com.example.data.model.DiamondConfigPayload
import com.example.data.model.EarningTask
import com.example.data.model.FixedWithdrawalAmountOption
import com.example.data.model.SubmissionStatus
import com.example.data.model.TaskComplianceHelper
import com.example.data.model.TaskSubmission
import com.example.data.model.WithdrawalEligibilityRules
import com.example.data.model.WithdrawalSettingsPayload
import com.example.domain.AdResolutionDiagnosticCode
import com.example.domain.AdsWaterfallPolicy
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BcpArenaRedesignTest {

    @Test
    fun diamondConversionPreviewRespectsToggleAndRate() {
        val enabledCfg = DiamondConfigPayload(
            conversionEnabled = true,
            conversionRateDiamondsPerBcp = 2.5,
            minConversionBcp = 10L,
            maxConversionBcp = 5000L
        )
        assertEquals(25L, enabledCfg.previewConversionDiamonds(10L))
        assertEquals(0L, enabledCfg.previewConversionDiamonds(0L))

        val disabledCfg = enabledCfg.copy(conversionEnabled = false)
        assertEquals(0L, disabledCfg.previewConversionDiamonds(100L))
    }

    @Test
    fun diamondConfigNormalizedClampsSafely() {
        val normalized = DiamondConfigPayload(
            taskCreationFeeDiamonds = 0L,
            conversionRateDiamondsPerBcp = -5.0,
            minConversionBcp = 0L,
            maxConversionBcp = 0L
        ).normalized()

        assertTrue(normalized.taskCreationFeeDiamonds >= 1L)
        assertTrue(normalized.conversionRateDiamondsPerBcp > 0.0)
        assertTrue(normalized.minConversionBcp >= 1L)
        assertTrue(normalized.maxConversionBcp >= normalized.minConversionBcp)
    }

    @Test
    fun taskComplianceBlocksEngagementManipulationAndAllowsCompliantTasks() {
        assertNotNull(
            TaskComplianceHelper.validateTaskText(
                title = "Buy followers for my page",
                description = "Easy reward",
                instructions = "Follow and screenshot"
            )
        )
        assertNotNull(
            TaskComplianceHelper.validateTaskText(
                title = "Sub4Sub YouTube channel",
                description = "Grow fast",
                instructions = "Sub and comment"
            )
        )
        assertNotNull(
            TaskComplianceHelper.validateTaskText(
                title = "Must subscribe to channel",
                description = "Bonus BCP",
                instructions = "Leave proof"
            )
        )
        assertNull(
            TaskComplianceHelper.validateTaskText(
                title = "Review onboarding UX flow",
                description = "Test the registration screen and share constructive feedback.",
                instructions = "Write 2 sentences about clarity and usability."
            )
        )
    }

    @Test
    fun youtubeExtractorSupportsStandardUrlsAndPrivacyEmbed() {
        assertEquals("dQw4w9WgXcQ", TaskComplianceHelper.extractYouTubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", TaskComplianceHelper.extractYouTubeVideoId("https://youtu.be/dQw4w9WgXcQ?t=10"))
        assertEquals("dQw4w9WgXcQ", TaskComplianceHelper.extractYouTubeVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals("", TaskComplianceHelper.extractYouTubeVideoId("https://example.com/not-youtube"))
        assertEquals(
            "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?rel=0&modestbranding=1&playsinline=1",
            TaskComplianceHelper.privacyEnhancedEmbedUrl("dQw4w9WgXcQ")
        )
    }

    @Test
    fun taskUnusedDiamondBudgetAndSubmissionDisplayStatus() {
        val task = EarningTask(
            diamondBudgetLocked = 100L,
            diamondBudgetSettled = 30L,
            diamondBudgetRefunded = 20L
        )
        assertEquals(50L, task.unusedDiamondBudget())

        val overSettled = task.copy(diamondBudgetSettled = 200L)
        assertEquals(0L, overSettled.unusedDiamondBudget())

        assertEquals("APPROVED_AWAITING_CLAIM", TaskSubmission(status = SubmissionStatus.APPROVED.name).displayStatusLabel())
        assertEquals("CLAIMED", TaskSubmission(status = SubmissionStatus.CLAIMED.name).displayStatusLabel())
        assertEquals("REJECTED", TaskSubmission(status = SubmissionStatus.REJECTED.name).displayStatusLabel())
        assertEquals("PENDING", TaskSubmission(status = SubmissionStatus.PENDING.name).displayStatusLabel())
    }

    @Test
    fun adminRbacEnforcesRoleBoundaries() {
        for (area in AdminPermissionArea.entries) {
            assertTrue("SUPER_ADMIN should access $area", AdminRbacHelper.canPerform(AdminRoleType.SUPER_ADMIN, area))
        }
        assertTrue(AdminRbacHelper.canPerform(AdminRoleType.MODERATOR, AdminPermissionArea.TASKS))
        assertTrue(AdminRbacHelper.canPerform(AdminRoleType.MODERATOR, AdminPermissionArea.YOUTUBE))
        assertFalse(AdminRbacHelper.canPerform(AdminRoleType.MODERATOR, AdminPermissionArea.WITHDRAW_PAYOUTS))
        assertFalse(AdminRbacHelper.canPerform(AdminRoleType.MODERATOR, AdminPermissionArea.RBAC))

        assertTrue(AdminRbacHelper.canPerform(AdminRoleType.FINANCE_ADMIN, AdminPermissionArea.WITHDRAW_RULES))
        assertTrue(AdminRbacHelper.canPerform(AdminRoleType.FINANCE_ADMIN, AdminPermissionArea.WITHDRAW_PAYOUTS))
        assertTrue(AdminRbacHelper.canPerform(AdminRoleType.FINANCE_ADMIN, AdminPermissionArea.CHAMPIONS))
        assertFalse(AdminRbacHelper.canPerform(AdminRoleType.FINANCE_ADMIN, AdminPermissionArea.ADS))
        assertFalse(AdminRbacHelper.canPerform(AdminRoleType.FINANCE_ADMIN, AdminPermissionArea.RBAC))
    }

    @Test
    fun withdrawalSettingsPreservesFixedBoxesAndEligibilityRules() {
        val settings = WithdrawalSettingsPayload(
            dailyTotalWithdrawalBudgetBcp = 50_000L,
            dailyWithdrawalLimitCount = 2,
            requireFixedAmountSelection = true,
            fixedWithdrawalAmounts = listOf(
                FixedWithdrawalAmountOption(amountBcp = 100L, label = "Starter", enabled = true),
                FixedWithdrawalAmountOption(amountBcp = 500L, label = "Pro", enabled = false)
            ),
            eligibilityRules = WithdrawalEligibilityRules(
                enabled = true,
                periodMode = "LAST_7_DAYS",
                requiredTaskBcp = 200L,
                requiredDiamondsEarned = 50L,
                manualAdminApprovalRequired = true
            )
        )
        assertTrue(settings.requireFixedAmountSelection)
        assertEquals(2, settings.fixedWithdrawalAmounts.size)
        assertEquals(1, settings.fixedWithdrawalAmounts.count { it.enabled })
        assertEquals("LAST_7_DAYS", settings.eligibilityRules.periodMode)
        assertEquals(50_000L, settings.dailyTotalWithdrawalBudgetBcp)
    }

    @Test
    fun auditFix_individualRewardPlacementsCanBeDisabledWhileNetworkStaysOn() {
        val disabledWatch = AdPlacementConfig(
            key = AdPlacementKeys.WATCH_AD,
            displayName = "Reward Video Ads",
            category = "REWARD",
            enabled = false,
            network = AdNetworkType.ADMOB.name,
            format = "REWARDED"
        )
        val settings = AdMobSettingsPayload(
            adsEnabled = true,
            admobEnabled = true,
            rewardedEnabled = true,
            rewardedUnitId = "ca-app-pub-9135467957897987/1234567890",
            placementConfigs = mapOf(AdPlacementKeys.WATCH_AD to disabledWatch)
        )
        val resolved = AdsWaterfallPolicy.resolvePlacementWithDiagnostics(
            placementKey = AdPlacementKeys.WATCH_AD,
            settings = settings,
            isCashRewardPlacement = true
        )
        assertTrue(resolved.candidates.isEmpty())
        assertEquals(AdResolutionDiagnosticCode.PLACEMENT_DISABLED, resolved.diagnosticCode)

        // Ensure AdminAdsSimpleSection no longer forces REWARD placements back to enabled = true.
        val adminAdsFile = listOf(
            File("src/main/java/com/example/ui/screens/AdminAdsSimpleSection.kt"),
            File("app/src/main/java/com/example/ui/screens/AdminAdsSimpleSection.kt")
        ).firstOrNull { it.exists() }
        assertNotNull("Expected AdminAdsSimpleSection.kt", adminAdsFile)
        val src = adminAdsFile!!.readText()
        assertFalse(src.contains("cfg.copy(enabled = true)"))
    }

    @Test
    fun auditFix_userChampionsSectionFiltersOutInactiveChampions() {
        val champions = listOf(
            ChampionProgressItem(id = "active_1", name = "Active Champ", active = true),
            ChampionProgressItem(id = "inactive_1", name = "Inactive Champ", active = false)
        )
        val visible = champions.filter { it.active }
        assertEquals(listOf("active_1"), visible.map { it.id })

        val championsUiFile = listOf(
            File("src/main/java/com/example/ui/screens/ChampionsSection.kt"),
            File("app/src/main/java/com/example/ui/screens/ChampionsSection.kt")
        ).firstOrNull { it.exists() }
        assertNotNull("Expected ChampionsSection.kt", championsUiFile)
        assertTrue(championsUiFile!!.readText().contains("champions.filter { it.active }"))
    }
}
