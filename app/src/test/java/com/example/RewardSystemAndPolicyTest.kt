package com.example

import com.example.core.ThemePreference
import com.example.core.UserPreferences
import com.example.data.model.AdCooldownTier
import com.example.data.model.CheckinConfigPayload
import com.example.data.model.EarningTask
import com.example.data.model.GameContestConfig
import com.example.data.model.LudoMode
import com.example.data.model.LudoSettingsPayload
import com.example.data.model.MiniGameKeys
import com.example.data.model.MiniGameRule
import com.example.data.model.MiniGamesConfigPayload
import com.example.data.model.QuizCategory
import com.example.data.model.QuizConfigPayload
import com.example.data.model.QuizQuestion
import com.example.data.model.ReferralLevelRule
import com.example.data.model.ReferralSettingsPayload
import com.example.data.model.SpinSegment
import com.example.data.model.SubmissionStatus
import com.example.data.model.TaskLifecycleStatus
import com.example.data.model.TaskSubmission
import com.example.data.model.TaskVerificationMode
import com.example.data.model.TransactionSource
import com.example.data.model.WithdrawalMethod
import com.example.data.model.WithdrawalSystemStatus
import com.example.domain.AdCooldownPolicy
import com.example.domain.AdGatePolicy
import com.example.domain.GamePointsPolicy
import com.example.domain.MiniGamePolicy
import com.example.domain.QuizPolicy
import com.example.domain.ReferralPolicy
import com.example.domain.RewardEngineLogic
import com.example.domain.SpinWheelPolicy
import com.example.domain.TaskFilterLogic
import com.example.domain.WalletLedgerPolicy
import com.example.domain.WithdrawalPolicy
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
    fun `daily check-in supports 7-day admin rewards, streak wrap, and duplicate block`() {
        assertEquals(1L, RewardEngineLogic.computeCheckinStreakDay(null))
        assertEquals(2L, RewardEngineLogic.computeCheckinStreakDay(1L))
        assertEquals(7L, RewardEngineLogic.computeCheckinStreakDay(6L))
        assertEquals(1L, RewardEngineLogic.computeCheckinStreakDay(7L))

        val adminDays = CheckinConfigPayload(dailyRewards = listOf(10L, 15L, 20L, 25L, 30L, 45L, 80L))
        assertEquals(10L, RewardEngineLogic.computeCheckinRewardForDay(1L, adminDays, 10L, 5L, 100L))
        assertEquals(80L, RewardEngineLogic.computeCheckinRewardForDay(7L, adminDays, 10L, 5L, 100L))

        val ok = RewardEngineLogic.canClaimCheckinToday(
            configEnabled = true,
            dateKey = "2026-12-10",
            existingDateKeys = listOf("2026-12-08", "2026-12-09")
        )
        assertTrue(ok.isSuccess)

        val duplicate = RewardEngineLogic.canClaimCheckinToday(
            configEnabled = true,
            dateKey = "2026-12-10",
            existingDateKeys = listOf("2026-12-09", "2026-12-10")
        )
        assertTrue(duplicate.isFailure)
    }

    @Test
    fun `scratch and spin enforce daily limits, weighted odds, and 100 percent wheel sum`() {
        assertTrue(RewardEngineLogic.canAttemptDailyFeature("Scratch Card", true, 3L, 2).isSuccess)
        assertTrue(RewardEngineLogic.canAttemptDailyFeature("Scratch Card", true, 3L, 3).isFailure)
        assertTrue(RewardEngineLogic.canAttemptDailyFeature("Spin Wheel", false, 3L, 0).isFailure)

        val structured = RewardEngineLogic.parseScratchConfig("""{"prizes":[10,25,50],"revealBeforeClaim":false}""")
        assertEquals(listOf(10L, 25L, 50L), structured.prizes)
        assertFalse(structured.revealBeforeClaim)

        val defaultSegments = SpinWheelPolicy.defaultSegments()
        assertTrue(SpinWheelPolicy.validateSegments(defaultSegments).isSuccess)

        val invalidSegments = listOf(
            SpinSegment(id = "s1", label = "10 BCP", rewardBcp = 10L, probabilityPercent = 50.0, enabled = true),
            SpinSegment(id = "s2", label = "20 BCP", rewardBcp = 20L, probabilityPercent = 30.0, enabled = true)
        )
        assertTrue(SpinWheelPolicy.validateSegments(invalidSegments).isFailure)

        val target = SpinWheelPolicy.computeTargetSpinAngle(currentAngle = 42f, segmentIndex = 2, totalSegments = 5, extraFullRotations = 4)
        // Segment 2 out of 5 has sweep = 72 deg -> desiredMod = (360 - 144) % 360 = 216 deg
        assertEquals(216f, ((target % 360f) + 360f) % 360f, 0.01f)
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
        assertEquals(TaskLifecycleStatus.APPROVED, TaskFilterLogic.classifyTaskStatus("task_1", approved))
        assertTrue(TaskFilterLogic.canSubmitTask(task, approved).isFailure)

        val claimed = listOf(TaskSubmission(id = "sub2c", taskId = "task_1", status = SubmissionStatus.CLAIMED.name))
        assertEquals(TaskLifecycleStatus.COMPLETED, TaskFilterLogic.classifyTaskStatus("task_1", claimed))
        assertTrue(TaskFilterLogic.canSubmitTask(task, claimed).isFailure)

        val rejected = listOf(TaskSubmission(id = "sub3", taskId = "task_1", status = SubmissionStatus.REJECTED.name))
        assertEquals(TaskLifecycleStatus.REJECTED, TaskFilterLogic.classifyTaskStatus("task_1", rejected))
        assertTrue(TaskFilterLogic.canSubmitTask(task, rejected).isSuccess)
    }

    @Test
    fun `admob, unity ads, and winner ad bonus rewards stay strictly non-withdrawable`() {
        assertFalse(WalletLedgerPolicy.isWithdrawableAllowedForSource(TransactionSource.ADMOB_REWARD, true))
        assertFalse(WalletLedgerPolicy.isWithdrawableAllowedForSource(TransactionSource.UNITY_AD_REWARD, true))
        assertFalse(WalletLedgerPolicy.isWithdrawableAllowedForSource(TransactionSource.WINNER_AD_BONUS, true))
        assertTrue(WalletLedgerPolicy.isWithdrawableAllowedForSource(TransactionSource.TASK_REWARD, true))

        val claimKey = "ad_user1_2026-12-10_abc123"
        assertEquals("tx_ad_user1_2026-12-10_abc123", WalletLedgerPolicy.txDocId(claimKey))
    }

    @Test
    fun `unified BCP contest entry, contest validation, and once-per-win ad bonus follow rules`() {
        assertFalse(GamePointsPolicy.isConversionToWithdrawableAllowed())
        assertFalse(WalletLedgerPolicy.isWithdrawableAllowedForSource(TransactionSource.LUDO_MATCH, true))

        val settings = LudoSettingsPayload(
            defaultEntryFeeBcp = 10L,
            defaultWinRewardBcp = 20L,
            threePlayerWinRewardGp = 30L,
            fourPlayerWinRewardGp = 40L
        )
        assertEquals(20L, GamePointsPolicy.computeContestPrize(LudoMode.TWO_PLAYER, 10L, settings))
        assertEquals(30L, GamePointsPolicy.computeContestPrize(LudoMode.THREE_PLAYER, 10L, settings))
        assertEquals(40L, GamePointsPolicy.computeContestPrize(LudoMode.FOUR_PLAYER, 10L, settings))

        assertTrue(GamePointsPolicy.validateContestEntry(bcpTotalBalance = 5L, entryBcp = 10L).isFailure)
        assertTrue(GamePointsPolicy.validateContestEntry(bcpTotalBalance = 25L, entryBcp = 10L).isSuccess)

        val validContest = GameContestConfig(id = "c1", title = "Campus 2P", entryFeeBcp = 10L, winningPrizeBcp = 25L, winnerAdBonusBcp = 10L)
        assertTrue(GamePointsPolicy.validateContestConfig(validContest).isSuccess)
        assertTrue(GamePointsPolicy.validateContestConfig(validContest.copy(winningPrizeBcp = 0L)).isFailure)

        assertTrue(GamePointsPolicy.validateWinnerAdBonusClaim("u1", "u2", 10L, false, "ad1").isFailure)
        assertTrue(GamePointsPolicy.validateWinnerAdBonusClaim("u1", "u1", 10L, true, "ad1").isFailure)
        assertTrue(GamePointsPolicy.validateWinnerAdBonusClaim("u1", "u1", 10L, false, null).isFailure)
        assertTrue(GamePointsPolicy.validateWinnerAdBonusClaim("u1", "u1", 10L, false, "ad1").isSuccess)
    }

    @Test
    fun `multi-level referral policy resolves upline levels safely and blocks self or loops`() {
        val settings = ReferralSettingsPayload(
            enabled = true,
            referrerRewardBcp = 30L,
            refereeRewardBcp = 20L,
            maxReferralsPerUser = 3L,
            multiLevelEnabled = true,
            levels = listOf(
                ReferralLevelRule(1, 30L, true),
                ReferralLevelRule(2, 15L, true),
                ReferralLevelRule(3, 5L, true)
            )
        )
        assertEquals("BCP2026A", ReferralPolicy.normalizeCode(" bcp-2026a! "))
        assertTrue(ReferralPolicy.validateReferralClaim("u1", "u1", null, 0L, settings).isFailure)
        assertTrue(ReferralPolicy.validateReferralClaim("u2", "u1", "u0", 0L, settings).isFailure)
        assertTrue(ReferralPolicy.validateReferralClaim("u2", "u1", null, 3L, settings).isFailure)
        assertTrue(ReferralPolicy.validateReferralClaim("u2", "u1", null, 1L, settings).isSuccess)

        val payouts = ReferralPolicy.resolveMultiLevelRewards(
            requesterUid = "u4",
            ancestorChainUids = listOf("u3", "u2", "u1", "u4"),
            settings = settings
        )
        assertEquals(
            listOf(1 to ("u3" to 30L), 2 to ("u2" to 15L), 3 to ("u1" to 5L)),
            payouts
        )

        val commissionSettings = ReferralSettingsPayload(
            enabled = true,
            multiLevelEnabled = true,
            levels = listOf(
                ReferralLevelRule(1, 100L, true, 5.0),
                ReferralLevelRule(2, 50L, false, 2.0),
                ReferralLevelRule(3, 10L, true, 1.0)
            )
        )
        val commissions = ReferralPolicy.resolveCommissionPayouts(
            requesterUid = "u4",
            ancestorChainUids = listOf("u3", "u2", "u1", "u4"),
            earnedBcp = 200L,
            settings = commissionSettings
        )
        assertEquals(
            listOf(1 to ("u3" to 10L), 3 to ("u1" to 2L)),
            commissions
        )
    }

    @Test
    fun `tiered ad cooldown policy validates ranges, cooldown seconds, and tier reward bcp`() {
        val tiers = listOf(
            AdCooldownTier("t1", 1L, 3L, 20L, 15L, true),
            AdCooldownTier("t2", 4L, 6L, 15L, 45L, true),
            AdCooldownTier("t3", 7L, 0L, 10L, 90L, true)
        )
        assertTrue(AdCooldownPolicy.validateTiers(tiers).isSuccess)
        assertTrue(AdCooldownPolicy.validateTiers(listOf(AdCooldownTier("bad", 5L, 2L, 10L, 30L, true))).isFailure)

        assertEquals(15L, AdCooldownPolicy.cooldownSecondsForAdNumber(1L, true, tiers))
        assertEquals(45L, AdCooldownPolicy.cooldownSecondsForAdNumber(5L, true, tiers))
        assertEquals(90L, AdCooldownPolicy.cooldownSecondsForAdNumber(9L, true, tiers))
        assertEquals(0L, AdCooldownPolicy.cooldownSecondsForAdNumber(2L, false, tiers))
        assertEquals("01m 30s", AdCooldownPolicy.formatCooldownSeconds(90L))

        assertEquals(20L, AdCooldownPolicy.rewardBcpForAdNumber(2L, tiers, 5L))
        assertEquals(15L, AdCooldownPolicy.rewardBcpForAdNumber(4L, tiers, 5L))
        assertEquals(10L, AdCooldownPolicy.rewardBcpForAdNumber(8L, tiers, 5L))
        assertEquals(5L, AdCooldownPolicy.rewardBcpForAdNumber(1L, emptyList(), 5L))
    }

    @Test
    fun `ad gate policy enforces verified reward unlock and caps`() {
        assertTrue(AdGatePolicy.canCreditRewardedAction(requireRewardedAd = true, verifiedClaimId = null).isFailure)
        assertTrue(AdGatePolicy.canCreditRewardedAction(requireRewardedAd = true, verifiedClaimId = "  ").isFailure)
        assertTrue(AdGatePolicy.canCreditRewardedAction(requireRewardedAd = true, verifiedClaimId = "ad_u1_claim").isSuccess)
        assertTrue(AdGatePolicy.canCreditRewardedAction(requireRewardedAd = false, verifiedClaimId = null).isSuccess)

        assertTrue(AdGatePolicy.canWatchRewardedAd(true, 5L, 2, 10L, 10).isFailure)
        assertTrue(AdGatePolicy.canWatchRewardedAd(true, 5L, 2, 10L, 5).isSuccess)
    }

    @Test
    fun `task verification modes validate automatic and manual screenshot or text proofs`() {
        val autoTask = EarningTask(
            id = "auto1",
            title = "Instant Task",
            verificationMode = TaskVerificationMode.AUTOMATIC.name
        )
        assertTrue(TaskFilterLogic.validateSubmissionInputs(autoTask, "", "").isSuccess)

        val screenshotTask = EarningTask(
            id = "man1",
            title = "Upload Proof",
            verificationMode = TaskVerificationMode.MANUAL.name,
            requiresScreenshot = true,
            requiresText = false
        )
        assertTrue(TaskFilterLogic.validateSubmissionInputs(screenshotTask, "", "").isFailure)
        assertTrue(TaskFilterLogic.validateSubmissionInputs(screenshotTask, "", "data:image/jpeg;base64,abc").isSuccess)

        val bothTask = EarningTask(
            id = "man2",
            title = "Full Proof",
            verificationMode = TaskVerificationMode.MANUAL.name,
            requiresScreenshot = true,
            requiresText = true
        )
        assertTrue(TaskFilterLogic.validateSubmissionInputs(bothTask, "done", "").isFailure)
        assertTrue(TaskFilterLogic.validateSubmissionInputs(bothTask, "done", "data:image/jpeg;base64,abc").isSuccess)
    }

    @Test
    fun `withdrawal policy computes breakdown, gift card bcp target, and validates upi imps gift card details`() {
        val bd = WithdrawalPolicy.calculateBreakdown(1000L, 0.10, 2.0, "INR")
        assertEquals(1000L, bd.requiredBcp)
        assertEquals(20L, bd.feeBcp)
        assertEquals(980L, bd.netBcp)
        assertEquals(98.0, bd.finalPayable, 0.01)

        val requiredGiftBcp = WithdrawalPolicy.requiredBcpForFiatTarget(100L, 0.10, 0.0)
        assertEquals(1000L, requiredGiftBcp)

        assertTrue(
            WithdrawalPolicy.validateAndFormatDetails(
                WithdrawalMethod.UPI, "", "Asha", "asha@upi", "", "", "", "", null, "INR", ""
            ).isSuccess
        )
        assertTrue(
            WithdrawalPolicy.validateAndFormatDetails(
                WithdrawalMethod.UPI, "", "Asha", "invalid", "", "", "", "", null, "INR", ""
            ).isFailure
        )
        assertTrue(
            WithdrawalPolicy.validateAndFormatDetails(
                WithdrawalMethod.IMPS, "", "", "", "Asha", "SBI", "1234567890", "SBIN0001234", null, "INR", ""
            ).isSuccess
        )
        assertTrue(
            WithdrawalPolicy.validateAndFormatDetails(
                WithdrawalMethod.GIFT_CARD, "", "", "", "", "", "", "", 100L, "INR", "student@bcp.app"
            ).isSuccess
        )
        assertEquals("Active", WithdrawalSystemStatus.ACTIVE.label)
        assertEquals("Hold", WithdrawalSystemStatus.HOLD.label)
        assertEquals("Deactivated", WithdrawalSystemStatus.DEACTIVATED.label)
    }

    @Test
    fun `mini-games enforce zero timer for tic tac toe and quiz and 60s default for timed arcade games`() {
        val cfg = MiniGamesConfigPayload()
        assertEquals(0L, MiniGamePolicy.resolveTimeLimitSeconds(cfg.ruleFor(MiniGameKeys.TIC_TAC_TOE)))
        assertEquals(0L, MiniGamePolicy.resolveTimeLimitSeconds(cfg.ruleFor(MiniGameKeys.QUIZ)))
        assertEquals(60L, MiniGamePolicy.resolveTimeLimitSeconds(cfg.ruleFor(MiniGameKeys.ARCHERY_WORLD_TOUR)))
        assertEquals(60L, MiniGamePolicy.resolveTimeLimitSeconds(cfg.ruleFor(MiniGameKeys.TOWER_CRASH_3D)))
        assertEquals(60L, MiniGamePolicy.resolveTimeLimitSeconds(cfg.ruleFor(MiniGameKeys.ELEMENT_BLOCKS)))

        assertFalse(MiniGamePolicy.supportsCustomTimeLimit(MiniGameKeys.TIC_TAC_TOE))
        assertTrue(MiniGamePolicy.supportsCustomTimeLimit(MiniGameKeys.ARCHERY_WORLD_TOUR))
        assertEquals(0L, MiniGamePolicy.effectiveTimeLimitSeconds(MiniGameKeys.TIC_TAC_TOE, 90L))
        assertEquals(60L, MiniGamePolicy.effectiveTimeLimitSeconds(MiniGameKeys.ELEMENT_BLOCKS, 0L))

        val validRule = MiniGameRule(MiniGameKeys.TOWER_CRASH_3D, "Tower Crash 3D", rewardBcp = 25L, timeLimitSeconds = 60L)
        assertTrue(MiniGamePolicy.validateRule(validRule).isSuccess)
        assertTrue(MiniGamePolicy.validateRule(validRule.copy(rewardBcp = 5000L)).isFailure)
        assertEquals("tx_mg_tic_tac_toe_sess123", WalletLedgerPolicy.txDocId(MiniGamePolicy.sessionIdempotencyKey(MiniGameKeys.TIC_TAC_TOE, "sess123")))
    }

    @Test
    fun `quiz policy validates categories, 4-option mcqs, evaluates answers, and enforces ad gate`() {
        val quiz = QuizConfigPayload()
        assertTrue(quiz.categories.size >= 3)
        assertTrue(quiz.questions.isNotEmpty())
        assertTrue(QuizPolicy.validateCategory(QuizCategory("cat_sci", "Science")).isSuccess)
        assertTrue(QuizPolicy.validateCategory(QuizCategory("cat_bad", "  ")).isFailure)

        val validQ = quiz.questions.first()
        assertTrue(QuizPolicy.validateQuestion(validQ).isSuccess)
        assertTrue(QuizPolicy.validateQuestion(validQ.copy(options = listOf("A", "B", "", "D"))).isFailure)
        assertTrue(QuizPolicy.validateQuestion(validQ.copy(correctIndex = 5)).isFailure)

        assertTrue(QuizPolicy.evaluateAnswer(validQ, validQ.correctIndex))
        assertFalse(QuizPolicy.evaluateAnswer(validQ, (validQ.correctIndex + 1) % 4))

        // Rewarded ad verification blocks skipped/null claims
        assertTrue(AdGatePolicy.canCreditRewardedAction(requireRewardedAd = true, verifiedClaimId = null).isFailure)
        assertTrue(AdGatePolicy.canCreditRewardedAction(requireRewardedAd = true, verifiedClaimId = "ad_quiz_1").isSuccess)
        assertEquals("tx_qz_q1_att1", WalletLedgerPolicy.txDocId(QuizPolicy.attemptIdempotencyKey("q1", "att1")))
    }

    @Test
    fun `html game policy validates url, image, reward, timer, and maps to mini game rule`() {
        val valid = com.example.data.model.HtmlGameConfig(
            id = "g1",
            title = "Space Runner",
            subtitle = "Dodge meteors for 45 seconds",
            gameUrl = "https://games.example.com/space-runner/index.html",
            imageUrl = "https://games.example.com/space-runner/cover.png",
            rewardBcp = 25L,
            timeLimitSeconds = 45L,
            enabled = true,
            interstitialEnabled = true,
            rewardedAdEnabled = true
        )
        assertTrue(com.example.domain.HtmlGamePolicy.validateGame(valid).isSuccess)
        assertTrue(com.example.domain.HtmlGamePolicy.validateGame(valid.copy(gameUrl = "javascript:alert(1)")).isFailure)
        assertTrue(com.example.domain.HtmlGamePolicy.validateGame(valid.copy(title = "A")).isFailure)
        assertTrue(com.example.domain.HtmlGamePolicy.validateGame(valid.copy(rewardBcp = 2000L)).isFailure)
        assertTrue(com.example.domain.HtmlGamePolicy.validateGame(valid.copy(timeLimitSeconds = 4000L)).isFailure)

        val rule = valid.toMiniGameRule()
        assertEquals("html_g1", rule.gameKey)
        assertEquals(45L, MiniGamePolicy.resolveTimeLimitSeconds(rule))
        assertEquals(0L, MiniGamePolicy.resolveTimeLimitSeconds(valid.copy(timeLimitSeconds = 0L).toMiniGameRule()))
        assertEquals("tx_mg_html_g1_sess9", WalletLedgerPolicy.txDocId(MiniGamePolicy.sessionIdempotencyKey(rule.gameKey, "sess9")))
    }
}
