package com.example

import com.example.data.model.SupportMessage
import com.example.data.model.SupportRequest
import com.example.data.model.SupportStatus
import com.example.ui.components.formatUserTransactionSource
import com.example.ui.components.sanitizeUserTransactionDescription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdMaskingAndSupportTest {

    @Test
    fun `formatUserTransactionSource hides all ad network names for users`() {
        val sources = listOf(
            "ADMOB_REWARD",
            "UNITY_AD_REWARD",
            "META_AD_REWARD",
            "WINNER_AD_BONUS"
        )
        val forbidden = listOf("admob", "unity", "meta", "facebook", "audience network")
        sources.forEach { src ->
            val label = formatUserTransactionSource(src)
            forbidden.forEach { word ->
                assertFalse("Source $src leaked '$word' in '$label'", label.contains(word, ignoreCase = true))
            }
        }
        assertEquals("Ad Reward", formatUserTransactionSource("ADMOB_REWARD"))
        assertEquals("Ad Reward", formatUserTransactionSource("UNITY_AD_REWARD"))
        assertEquals("Ad Reward", formatUserTransactionSource("META_AD_REWARD"))
        assertEquals("Bonus Ad Reward", formatUserTransactionSource("WINNER_AD_BONUS"))
    }

    @Test
    fun `sanitizeUserTransactionDescription strips network names while preserving reward text`() {
        val samples = listOf(
            "AdMob Rewarded Watch Ad" to "ADMOB_REWARD",
            "Unity Ads Scratch Bonus" to "UNITY_AD_REWARD",
            "Meta Audience Network Reward" to "META_AD_REWARD",
            "Facebook Ads Spin Claim" to "ADMOB_REWARD",
            "Google AdMob" to "ADMOB_REWARD"
        )
        val forbidden = listOf("admob", "unity", "meta", "facebook", "audience network")
        samples.forEach { (desc, src) ->
            val clean = sanitizeUserTransactionDescription(desc, src)
            assertTrue("Expected non-blank sanitized description for '$desc'", clean.isNotBlank())
            forbidden.forEach { word ->
                assertFalse("Description '$desc' leaked '$word' in '$clean'", clean.contains(word, ignoreCase = true))
            }
        }
    }

    @Test
    fun `SupportRequest resolvedMessages handles legacy single-reply tickets and multi-turn sorting`() {
        val legacy = SupportRequest(
            id = "t1",
            userId = "u1",
            subject = "Withdrawal pending",
            message = "My payout has been pending since yesterday.",
            adminReply = "We verified your UPI ID and queued it.",
            lastRepliedBy = "admin1",
            lastRepliedAtMillis = 2000L
        )
        val legacyThread = legacy.resolvedMessages()
        assertEquals(2, legacyThread.size)
        assertEquals("USER", legacyThread[0].senderRole)
        assertEquals("My payout has been pending since yesterday.", legacyThread[0].text)
        assertEquals("ADMIN", legacyThread[1].senderRole)
        assertEquals("We verified your UPI ID and queued it.", legacyThread[1].text)

        val multiTurn = SupportRequest(
            id = "t2",
            userId = "u1",
            subject = "Task proof",
            message = "Initial question",
            status = SupportStatus.IN_PROGRESS.name,
            adminReply = "Please re-upload full screenshot",
            messages = listOf(
                SupportMessage(id = "m3", senderRole = "USER", text = "Uploaded new screenshot", createdAtMillis = 3000L),
                SupportMessage(id = "m1", senderRole = "USER", text = "Initial question", createdAtMillis = 1000L),
                SupportMessage(id = "m2", senderRole = "ADMIN", text = "Please re-upload full screenshot", createdAtMillis = 2000L)
            )
        )
        val sortedThread = multiTurn.resolvedMessages()
        assertEquals(listOf("m1", "m2", "m3"), sortedThread.map { it.id })
        assertEquals(listOf(1000L, 2000L, 3000L), sortedThread.map { it.createdAtMillis })
    }
}
