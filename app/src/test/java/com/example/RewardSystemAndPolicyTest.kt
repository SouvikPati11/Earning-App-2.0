package com.example

import com.example.core.ThemePreference
import com.example.core.UserPreferences
import com.example.data.model.EarningTask
import com.example.data.model.SubmissionStatus
import com.example.data.model.TaskLifecycleStatus
import com.example.data.model.TaskSubmission
import com.example.data.model.TransactionSource
import com.example.domain.RewardEngineLogic
import com.example.domain.TaskFilterLogic
import com.example.domain.WalletLedgerPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RewardSystemAndPolicyTest {

    @Test
    fun `default user preferences use light theme and check-in reminders enabled`() {
        val prefs = UserPreferences()
        assertEquals(ThemePreference.LIGHT, prefs.themePreference)
        assertTrue(prefs.notifyCheckinReminders)
    }

    @Test
    fun `daily check-in streak increments within 7-day cycle and respects daily budget cap`() {
        assertEquals(1L, RewardEngineLogic.computeCheckinStreakDay(null))
        assertEquals(2L, RewardEngineLogic.computeCheckinStreakDay(1L))
        assertEquals(7L, RewardEngineLogic.computeCheckinStreakDay(6L))
        assertEquals(1L, RewardEngineLogic.computeCheckinStreakDay(7L))

        val day7 = RewardEngineLogic.computeCheckinReward(
            baseRewardBcp = 20L,
            streakBonusBcp = 5L,
            streakDay = 7L,
            dailyBudgetBcp = 100L
        )
        assertEquals(50L, day7)

        val capped = RewardEngineLogic.computeCheckinReward(
            baseRewardBcp = 20L,
            streakBonusBcp = 10L,
            streakDay = 7L,
            dailyBudgetBcp = 45L
        )
        assertEquals(45L, capped)
    }

    @Test
    fun `daily check-in prevents duplicate claims on same dateKey`() {
        val ok = RewardEngineLogic.canClaimCheckinToday(
            configEnabled = true,
            dateKey = "2026-12-08",
            existingDateKeys = listOf("2026-12-06", "2026-12-07")
        )
        assertTrue(ok.isSuccess)

        val duplicate = RewardEngineLogic.canClaimCheckinToday(
            configEnabled = true,
            dateKey = "2026-12-08",
            existingDateKeys = listOf("2026-12-07", "2026-12-08")
        )
        assertTrue(duplicate.isFailure)
    }

    @Test
    fun `scratch and spin enforce daily limits and admin enable toggle`() {
        assertTrue(RewardEngineLogic.canAttemptDailyFeature("Scratch Card", true, 3L, 2).isSuccess)
        assertTrue(RewardEngineLogic.canAttemptDailyFeature("Scratch Card", true, 3L, 3).isFailure)
        assertTrue(RewardEngineLogic.canAttemptDailyFeature("Spin Wheel", false, 3L, 0).isFailure)
    }

    @Test
    fun `parseScratchConfig supports structured object and legacy array payloads`() {
        val structured = RewardEngineLogic.parseScratchConfig("""{"prizes":[10,25,50],"revealBeforeClaim":false}""")
        assertEquals(listOf(10L, 25L, 50L), structured.prizes)
        assertFalse(structured.revealBeforeClaim)

        val legacy = RewardEngineLogic.parseScratchConfig("""[5,15,30]""")
        assertEquals(listOf(5L, 15L, 30L), legacy.prizes)
        assertTrue(legacy.revealBeforeClaim)
    }

    @Test
    fun `task lifecycle prevents duplicate or completed re-submission and allows rejected retry`() {
        val task = EarningTask(id = "task_1", title = "Join Study Group", rewardBcp = 50L, active = true)
        assertEquals(TaskLifecycleStatus.AVAILABLE, TaskFilterLogic.classifyTaskStatus("task_1", emptyList()))
        assertTrue(TaskFilterLogic.canSubmitTask(task, emptyList()).isSuccess)

        val pending = listOf(TaskSubmission(id = "sub1", taskId = "task_1", status = SubmissionStatus.PENDING.name))
        assertEquals(TaskLifecycleStatus.PENDING, TaskFilterLogic.classifyTaskStatus("task_1", pending))
        assertTrue(TaskFilterLogic.canSubmitTask(task, pending).isFailure)

        val approved = listOf(TaskSubmission(id = "sub2", taskId = "task_1", status = SubmissionStatus.APPROVED.name))
        assertEquals(TaskLifecycleStatus.COMPLETED, TaskFilterLogic.classifyTaskStatus("task_1", approved))
        assertTrue(TaskFilterLogic.canSubmitTask(task, approved).isFailure)

        val rejected = listOf(TaskSubmission(id = "sub3", taskId = "task_1", status = SubmissionStatus.REJECTED.name))
        assertEquals(TaskLifecycleStatus.REJECTED, TaskFilterLogic.classifyTaskStatus("task_1", rejected))
        assertTrue(TaskFilterLogic.canSubmitTask(task, rejected).isSuccess)
    }

    @Test
    fun `admob rewards are strictly locked non-withdrawable and txDocId is deterministic`() {
        assertFalse(WalletLedgerPolicy.isWithdrawableAllowedForSource(TransactionSource.ADMOB_REWARD, true))
        assertFalse(WalletLedgerPolicy.isWithdrawableAllowedForSource(TransactionSource.ADMOB_REWARD, false))
        assertTrue(WalletLedgerPolicy.isWithdrawableAllowedForSource(TransactionSource.TASK_REWARD, true))

        val claimA = "ad_user1_2026-12-08_abc123"
        val claimB = "ad_user1_2026-12-08_abc123"
        assertEquals(WalletLedgerPolicy.txDocId(claimA), WalletLedgerPolicy.txDocId(claimB))
        assertEquals("tx_ad_user1_2026-12-08_abc123", WalletLedgerPolicy.txDocId(claimA))
    }
}
