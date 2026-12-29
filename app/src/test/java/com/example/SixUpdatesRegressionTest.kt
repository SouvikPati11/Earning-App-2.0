package com.example

import com.example.data.model.Campaign
import com.example.data.model.EarningTask
import com.example.data.model.LeaderboardType
import com.example.data.model.TaskCategoriesConfigPayload
import com.example.data.model.TaskCategoryConfig
import com.example.data.model.TaskCategoryProofMode
import com.example.domain.CampaignVisibilityHelper
import com.example.domain.WithdrawalEligibilitySourcePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SixUpdatesRegressionTest {

    @Test
    fun `default task categories match all 8 admin-configured rewards and proof requirements`() {
        val defaults = TaskCategoriesConfigPayload.defaultCategories()
        assertEquals(8, defaults.size)

        val byName = defaults.associateBy { it.name }
        assertEquals(20L, byName["Telegram Channel Join"]?.diamondRewardPerParticipant)
        assertEquals(TaskCategoryProofMode.SCREENSHOT.name, byName["Telegram Channel Join"]?.proofMode)

        assertEquals(10L, byName["Telegram Post Reaction"]?.diamondRewardPerParticipant)
        assertEquals(TaskCategoryProofMode.SCREENSHOT.name, byName["Telegram Post Reaction"]?.proofMode)

        assertEquals(30L, byName["YouTube Subscribe"]?.diamondRewardPerParticipant)
        assertEquals(20L, byName["YouTube Like"]?.diamondRewardPerParticipant)

        val ytViews = byName["YouTube Views"]
        assertNotNull(ytViews)
        assertEquals(20L, ytViews?.diamondRewardPerParticipant)
        assertEquals(TaskCategoryProofMode.AUTO_VIEW_60S.name, ytViews?.proofMode)
        assertEquals(60, ytViews?.autoViewSeconds)
        assertTrue(ytViews?.isAutoView() == true)

        assertEquals(30L, byName["Instagram Followers"]?.diamondRewardPerParticipant)
        assertEquals(20L, byName["Instagram Likes"]?.diamondRewardPerParticipant)
        assertEquals(20L, byName["Instagram Comment"]?.diamondRewardPerParticipant)
    }

    @Test
    fun `normalized task categories preserve overrides and clamp invalid durations`() {
        val custom = TaskCategoriesConfigPayload(
            categories = listOf(
                TaskCategoryConfig(
                    key = "youtube_views",
                    name = "YouTube Views",
                    diamondRewardPerParticipant = 25L,
                    rewardBcp = 40L,
                    proofMode = TaskCategoryProofMode.SCREENSHOT.name,
                    autoViewSeconds = 5,
                    enabled = true
                ),
                TaskCategoryConfig(
                    key = "telegram_post_reaction",
                    name = "Telegram Post Reaction",
                    diamondRewardPerParticipant = 12L,
                    rewardBcp = 15L,
                    enabled = false
                )
            )
        ).normalized()

        val ytViews = custom.resolve("youtube_views")
        assertEquals(25L, ytViews?.diamondRewardPerParticipant)
        assertEquals(40L, ytViews?.rewardBcp)
        assertEquals(TaskCategoryProofMode.AUTO_VIEW_60S.name, ytViews?.proofMode)
        assertEquals(60, ytViews?.autoViewSeconds)

        val reaction = custom.resolve("Telegram Post Reaction")
        assertEquals(12L, reaction?.diamondRewardPerParticipant)
        assertFalse(reaction?.enabled ?: true)
    }

    @Test
    fun `only YouTube Views tasks use auto view seconds flow`() {
        val ytViews = EarningTask(
            id = "t1",
            categoryKey = "youtube_views",
            category = "YouTube Views",
            proofMode = TaskCategoryProofMode.AUTO_VIEW_60S.name,
            autoViewSeconds = 60L
        )
        assertTrue(ytViews.isYouTubeViewsTask())
        assertEquals(60, ytViews.resolvedAutoViewSeconds())

        val ytSub = EarningTask(
            id = "t2",
            categoryKey = "youtube_subscribe",
            category = "YouTube Subscribe",
            proofMode = TaskCategoryProofMode.SCREENSHOT.name
        )
        assertFalse(ytSub.isYouTubeViewsTask())

        val fallbackYt = EarningTask(
            id = "t3",
            category = "YouTube Views",
            autoViewSeconds = 0L
        )
        assertTrue(fallbackYt.isYouTubeViewsTask())
        assertEquals(60, fallbackYt.resolvedAutoViewSeconds())
    }

    @Test
    fun `withdrawal eligibility policy excludes Referral BCP and Fixed BCP and includes Task and Quiz BCP`() {
        assertTrue(WithdrawalEligibilitySourcePolicy.isExcludedSource("REFERRAL_BONUS"))
        assertTrue(WithdrawalEligibilitySourcePolicy.isExcludedSource("REFERRAL"))
        assertTrue(WithdrawalEligibilitySourcePolicy.isExcludedSource("FIXED_BCP"))
        assertTrue(WithdrawalEligibilitySourcePolicy.isExcludedSource("FIXED_BONUS"))
        assertFalse(WithdrawalEligibilitySourcePolicy.isExcludedSource("TASK_REWARD"))
        assertFalse(WithdrawalEligibilitySourcePolicy.isExcludedSource("QUIZ_REWARD"))

        assertTrue(
            WithdrawalEligibilitySourcePolicy.isEligibleEarningTx(
                type = "CREDIT",
                source = "TASK_REWARD",
                status = "COMPLETED",
                withdrawableEligible = true,
                verificationMode = "ADMIN_APPROVED"
            )
        )
        assertTrue(
            WithdrawalEligibilitySourcePolicy.isEligibleEarningTx(
                type = "CREDIT",
                source = "QUIZ_REWARD",
                status = "COMPLETED",
                withdrawableEligible = true
            )
        )
        assertFalse(
            WithdrawalEligibilitySourcePolicy.isEligibleEarningTx(
                type = "CREDIT",
                source = "TASK_REWARD",
                status = "COMPLETED",
                withdrawableEligible = true,
                verificationMode = "CLIENT_CALLBACK",
                ssvVerified = false
            )
        )
        assertFalse(
            WithdrawalEligibilitySourcePolicy.isEligibleEarningTx(
                type = "CREDIT",
                source = "REFERRAL_BONUS",
                status = "COMPLETED",
                withdrawableEligible = true
            )
        )
        assertFalse(
            WithdrawalEligibilitySourcePolicy.isEligibleEarningTx(
                type = "CREDIT",
                source = "FIXED_REWARD",
                status = "COMPLETED",
                withdrawableEligible = true
            )
        )
    }

    @Test
    fun `campaign visibility hides disabled expired and future campaigns`() {
        val now = 1_000_000L
        val active = Campaign(id = "c1", title = "Live", active = true, startAtMillis = now - 5000, endAtMillis = now + 5000)
        val disabled = Campaign(id = "c2", title = "Off", active = false, startAtMillis = now - 5000, endAtMillis = now + 5000)
        val expired = Campaign(id = "c3", title = "Old", active = true, startAtMillis = now - 10_000, endAtMillis = now - 1000)
        val future = Campaign(id = "c4", title = "Soon", active = true, startAtMillis = now + 1000, endAtMillis = now + 10_000)

        val visible = CampaignVisibilityHelper.filterActive(listOf(active, disabled, expired, future), now)
        assertEquals(listOf("c1"), visible.map { it.id })
    }

    @Test
    fun `leaderboard enum exposes the three expected backend keys`() {
        assertEquals(
            listOf("HIGH_BCP", "MOST_REFER", "TODAY_EARNING"),
            LeaderboardType.entries.map { it.apiKey }
        )
    }
}
