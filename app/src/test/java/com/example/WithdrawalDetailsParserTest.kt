package com.example

import com.example.data.model.WithdrawalMethod
import com.example.data.model.WithdrawalRequest
import com.example.domain.WithdrawalDetailsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WithdrawalDetailsParserTest {

    @Test
    fun `parses structured and raw UPI payout details`() {
        val structured = WithdrawalDetailsParser.parse(
            method = WithdrawalMethod.UPI.name,
            paymentDetails = "UPI: Rahul Sharma | rahul@okaxis"
        )
        assertEquals("Rahul Sharma", structured.holderName)
        assertEquals("rahul@okaxis", structured.upiId)

        val rawOnly = WithdrawalDetailsParser.parse(
            method = WithdrawalMethod.UPI.name,
            paymentDetails = "student123@ybl"
        )
        assertEquals("", rawOnly.holderName)
        assertEquals("student123@ybl", rawOnly.upiId)
    }

    @Test
    fun `parses IMPS bank holder bank name account number and uppercase IFSC`() {
        val parsed = WithdrawalDetailsParser.parse(
            method = WithdrawalMethod.IMPS.name,
            paymentDetails = "IMPS: Priya Verma | State Bank of India | 123456789012 | sbin0001234"
        )
        assertEquals("Priya Verma", parsed.holderName)
        assertEquals("State Bank of India", parsed.bankName)
        assertEquals("123456789012", parsed.accountNumber)
        assertEquals("SBIN0001234", parsed.ifscCode)
    }

    @Test
    fun `parses gift card denomination and delivery email`() {
        val parsed = WithdrawalDetailsParser.parse(
            method = WithdrawalMethod.GIFT_CARD.name,
            paymentDetails = "Gift Card (₹250) | reward.student@gmail.com"
        )
        assertEquals("₹250", parsed.giftDenomination)
        assertEquals("reward.student@gmail.com", parsed.giftEmail)
    }

    @Test
    fun `parses binance or usdt destination as raw destination`() {
        val parsed = WithdrawalDetailsParser.parse(
            method = WithdrawalMethod.USDT.name,
            paymentDetails = "TRC20:TX987654321ABCDEF"
        )
        assertEquals("TRC20:TX987654321ABCDEF", parsed.rawDestination)
        assertEquals("", parsed.upiId)
        assertEquals("", parsed.accountNumber)
    }

    @Test
    fun `formatFullRequestSummary includes request id tx id user info and parsed fields`() {
        val req = WithdrawalRequest(
            id = "wd_9988",
            userId = "uid_abc",
            method = WithdrawalMethod.IMPS.name,
            amountBcp = 5000L,
            feeBcp = 100L,
            netBcp = 4900L,
            estimatedPayoutAmount = 49.0,
            currencyCode = "INR",
            paymentDetails = "IMPS: Amit Kumar | HDFC Bank | 9876543210 | HDFC0000456",
            paymentReference = "UTR20261217001",
            status = "PAID",
            adminNote = "Settled via IMPS"
        )

        val summary = WithdrawalDetailsParser.formatFullRequestSummary(
            req = req,
            userName = "Amit Kumar",
            userEmail = "amit@example.com"
        )

        assertTrue(summary.contains("Withdrawal Request ID: wd_9988"))
        assertTrue(summary.contains("User Name: Amit Kumar"))
        assertTrue(summary.contains("User Email: amit@example.com"))
        assertTrue(summary.contains("Account Holder: Amit Kumar"))
        assertTrue(summary.contains("Bank: HDFC Bank"))
        assertTrue(summary.contains("Account Number: 9876543210"))
        assertTrue(summary.contains("IFSC Code: HDFC0000456"))
        assertTrue(summary.contains("Transaction Ref / UTR: UTR20261217001"))
        assertTrue(summary.contains("Admin Note: Settled via IMPS"))
    }
}
