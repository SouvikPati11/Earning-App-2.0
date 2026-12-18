package com.example

import com.example.data.model.BcpWallet
import com.example.data.model.TransactionSource
import com.example.data.model.TransactionStatus
import com.example.data.model.TransactionType
import com.example.data.model.WalletTransaction
import com.example.data.model.WithdrawalRequest
import com.example.data.model.WithdrawalStatus
import com.example.domain.WithdrawalAllocation
import com.example.domain.WithdrawalPolicy
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive regression test suite for All-BCP Withdrawal Policy (v1.1.0).
 * Verifies balance allocation, atomic restoration, legacy recovery, concurrency guards,
 * admin approval/payout/failure/rejection state transitions, and wallet invariants.
 */
class AllBcpWithdrawalPolicyTest {

    private class InMemoryWithdrawalLedger(
        initialEligible: Long,
        initialNonCashable: Long,
        seedTransactions: List<WalletTransaction> = emptyList(),
        seedWithdrawals: List<WithdrawalRequest> = emptyList()
    ) {
        private val mutex = Mutex()
        var wallet = BcpWallet(
            id = "u1",
            userId = "u1",
            totalBalance = initialEligible + initialNonCashable,
            eligibleBalance = initialEligible,
            nonCashableBalance = initialNonCashable
        )
        val withdrawals = seedWithdrawals.associateBy { it.id }.toMutableMap()
        val transactions = seedTransactions.associateBy { it.id }.toMutableMap()
        val auditActions = mutableListOf<String>()
        private val rawHasExplicitSplit = seedWithdrawals.associate { it.id to false }.toMutableMap()

        fun assertInvariant() {
            assertEquals(
                "totalBalance invariant violated: total=${wallet.totalBalance}, eligible=${wallet.eligibleBalance}, nonCashable=${wallet.nonCashableBalance}",
                wallet.eligibleBalance + wallet.nonCashableBalance,
                wallet.totalBalance
            )
            assertTrue("eligibleBalance must be non-negative", wallet.eligibleBalance >= 0L)
            assertTrue("nonCashableBalance must be non-negative", wallet.nonCashableBalance >= 0L)
            assertTrue("pendingReserved must be non-negative", wallet.pendingReserved >= 0L)
        }

        suspend fun requestWithdrawal(wdId: String, amountBcp: Long): Result<WithdrawalRequest> = mutex.withLock {
            val idemKey = "wd_res_$wdId"
            val txId = "tx_$idemKey"
            if (withdrawals.containsKey(wdId) || transactions.containsKey(txId)) {
                return Result.failure(IllegalStateException("Duplicate withdrawal request blocked."))
            }
            val alloc = WithdrawalPolicy.allocateWithdrawal(
                eligibleBalance = wallet.eligibleBalance,
                nonCashableBalance = wallet.nonCashableBalance,
                amountBcp = amountBcp
            ).getOrElse { return Result.failure(it) }

            val req = WithdrawalRequest(
                id = wdId,
                userId = "u1",
                amountBcp = amountBcp,
                feeBcp = 0L,
                netBcp = amountBcp,
                amountFromEligible = alloc.fromEligible,
                amountFromNonCashable = alloc.fromNonCashable,
                eligibleBalanceBefore = wallet.eligibleBalance,
                nonCashableBalanceBefore = wallet.nonCashableBalance,
                status = WithdrawalStatus.REQUESTED.name,
                idempotencyKey = idemKey,
                createdAt = Timestamp(transactions.size.toLong() + 100L, 0)
            )
            wallet = wallet.copy(
                totalBalance = alloc.newTotal,
                eligibleBalance = alloc.newEligible,
                nonCashableBalance = alloc.newNonCashable,
                pendingReserved = wallet.pendingReserved + amountBcp
            )
            withdrawals[wdId] = req
            rawHasExplicitSplit[wdId] = true
            transactions[txId] = WalletTransaction(
                id = txId,
                userId = "u1",
                type = TransactionType.WITHDRAWAL_RESERVE.name,
                source = TransactionSource.WITHDRAWAL.name,
                amount = amountBcp,
                withdrawableEligible = true,
                status = TransactionStatus.PENDING.name,
                referenceId = wdId,
                idempotencyKey = idemKey,
                balanceAfter = alloc.newTotal,
                amountFromEligible = alloc.fromEligible,
                amountFromNonCashable = alloc.fromNonCashable,
                createdAt = Timestamp(transactions.size.toLong() + 100L, 0)
            )
            assertInvariant()
            Result.success(req)
        }

        suspend fun cancelWithdrawal(wdId: String): Result<WithdrawalAllocation> = mutex.withLock {
            val req = withdrawals[wdId] ?: return Result.failure(IllegalStateException("Not found"))
            if (req.status != WithdrawalStatus.REQUESTED.name && req.status != WithdrawalStatus.PENDING.name) {
                return Result.failure(IllegalStateException("Only REQUESTED or PENDING withdrawals can be cancelled."))
            }
            val relTxId = "tx_wd_rel_$wdId"
            if (transactions.containsKey(relTxId)) {
                return Result.failure(IllegalStateException("Withdrawal funds were already released."))
            }
            val hasExplicit = rawHasExplicitSplit[wdId] == true
            val origTx = transactions["tx_${req.idempotencyKey}"]
            val alloc = WithdrawalPolicy.resolveRefundAllocation(
                amountBcp = req.amountBcp,
                explicitFromEligible = if (hasExplicit) req.amountFromEligible else null,
                explicitFromNonCashable = if (hasExplicit) req.amountFromNonCashable else null,
                reserveTxFromEligible = origTx?.takeIf { it.amountFromEligible + it.amountFromNonCashable == req.amountBcp }?.amountFromEligible,
                reserveTxFromNonCashable = origTx?.takeIf { it.amountFromEligible + it.amountFromNonCashable == req.amountBcp }?.amountFromNonCashable,
                withdrawalId = req.id,
                withdrawalIdempotencyKey = req.idempotencyKey,
                withdrawalCreatedAt = req.createdAt,
                historicalTransactions = transactions.values.toList()
            )
            val restored = WithdrawalPolicy.computeRefundBalances(
                currentEligible = wallet.eligibleBalance,
                currentNonCashable = wallet.nonCashableBalance,
                currentPendingReserved = wallet.pendingReserved,
                fromEligible = alloc.fromEligible,
                fromNonCashable = alloc.fromNonCashable
            )
            withdrawals[wdId] = req.copy(status = WithdrawalStatus.CANCELLED.name)
            wallet = wallet.copy(
                totalBalance = restored.newTotal,
                eligibleBalance = restored.newEligible,
                nonCashableBalance = restored.newNonCashable,
                pendingReserved = restored.newPendingReserved
            )
            transactions[relTxId] = WalletTransaction(
                id = relTxId,
                userId = "u1",
                type = TransactionType.WITHDRAWAL_RELEASE.name,
                source = TransactionSource.WITHDRAWAL.name,
                amount = req.amountBcp,
                withdrawableEligible = alloc.fromEligible > 0L,
                status = TransactionStatus.COMPLETED.name,
                referenceId = wdId,
                idempotencyKey = "wd_rel_$wdId",
                balanceAfter = restored.newTotal,
                amountFromEligible = alloc.fromEligible,
                amountFromNonCashable = alloc.fromNonCashable,
                createdAt = Timestamp(transactions.size.toLong() + 100L, 0)
            )
            assertInvariant()
            Result.success(alloc)
        }

        suspend fun adminAdvance(wdId: String, target: WithdrawalStatus, payRef: String = ""): Result<Unit> = mutex.withLock {
            val req = withdrawals[wdId] ?: return Result.failure(IllegalStateException("Not found"))
            if (req.status in listOf(
                    WithdrawalStatus.PAID.name,
                    WithdrawalStatus.REJECTED.name,
                    WithdrawalStatus.CANCELLED.name,
                    WithdrawalStatus.FAILED.name
                )
            ) {
                return Result.failure(IllegalStateException("Withdrawal is already in terminal state (${req.status})."))
            }
            if (target == WithdrawalStatus.APPROVED && req.status == WithdrawalStatus.APPROVED.name) {
                return Result.failure(IllegalStateException("Withdrawal is already approved."))
            }
            val paidTxId = "tx_wd_paid_$wdId"
            val relTxId = "tx_wd_rel_$wdId"
            if (target == WithdrawalStatus.PAID && transactions.containsKey(paidTxId)) {
                return Result.failure(IllegalStateException("Duplicate payout blocked."))
            }
            val isRefund = target == WithdrawalStatus.REJECTED || target == WithdrawalStatus.FAILED
            if (isRefund && transactions.containsKey(relTxId)) {
                return Result.failure(IllegalStateException("Duplicate refund blocked."))
            }

            when (target) {
                WithdrawalStatus.APPROVED, WithdrawalStatus.UNDER_REVIEW -> {
                    withdrawals[wdId] = req.copy(status = target.name, approvedAt = Timestamp(500L, 0))
                }
                WithdrawalStatus.PAID -> {
                    withdrawals[wdId] = req.copy(status = target.name, paymentReference = payRef, paidAt = Timestamp(600L, 0))
                    wallet = wallet.copy(
                        pendingReserved = (wallet.pendingReserved - req.amountBcp).coerceAtLeast(0L),
                        lifetimeWithdrawn = wallet.lifetimeWithdrawn + req.amountBcp
                    )
                    transactions[paidTxId] = WalletTransaction(
                        id = paidTxId,
                        userId = "u1",
                        type = TransactionType.WITHDRAWAL_PAID.name,
                        source = TransactionSource.WITHDRAWAL.name,
                        amount = req.amountBcp,
                        status = TransactionStatus.COMPLETED.name,
                        referenceId = wdId,
                        idempotencyKey = "wd_paid_$wdId",
                        balanceAfter = wallet.totalBalance
                    )
                }
                WithdrawalStatus.REJECTED, WithdrawalStatus.FAILED -> {
                    val hasExplicit = rawHasExplicitSplit[wdId] == true
                    val origTx = transactions["tx_${req.idempotencyKey}"]
                    val alloc = WithdrawalPolicy.resolveRefundAllocation(
                        amountBcp = req.amountBcp,
                        explicitFromEligible = if (hasExplicit) req.amountFromEligible else null,
                        explicitFromNonCashable = if (hasExplicit) req.amountFromNonCashable else null,
                        reserveTxFromEligible = origTx?.takeIf { it.amountFromEligible + it.amountFromNonCashable == req.amountBcp }?.amountFromEligible,
                        reserveTxFromNonCashable = origTx?.takeIf { it.amountFromEligible + it.amountFromNonCashable == req.amountBcp }?.amountFromNonCashable,
                        withdrawalId = req.id,
                        withdrawalIdempotencyKey = req.idempotencyKey,
                        withdrawalCreatedAt = req.createdAt,
                        historicalTransactions = transactions.values.toList()
                    )
                    val restored = WithdrawalPolicy.computeRefundBalances(
                        currentEligible = wallet.eligibleBalance,
                        currentNonCashable = wallet.nonCashableBalance,
                        currentPendingReserved = wallet.pendingReserved,
                        fromEligible = alloc.fromEligible,
                        fromNonCashable = alloc.fromNonCashable
                    )
                    withdrawals[wdId] = req.copy(status = target.name)
                    wallet = wallet.copy(
                        totalBalance = restored.newTotal,
                        eligibleBalance = restored.newEligible,
                        nonCashableBalance = restored.newNonCashable,
                        pendingReserved = restored.newPendingReserved
                    )
                    transactions[relTxId] = WalletTransaction(
                        id = relTxId,
                        userId = "u1",
                        type = TransactionType.WITHDRAWAL_RELEASE.name,
                        source = TransactionSource.WITHDRAWAL.name,
                        amount = req.amountBcp,
                        withdrawableEligible = alloc.fromEligible > 0L,
                        status = TransactionStatus.COMPLETED.name,
                        referenceId = wdId,
                        idempotencyKey = "wd_rel_$wdId",
                        balanceAfter = restored.newTotal,
                        amountFromEligible = alloc.fromEligible,
                        amountFromNonCashable = alloc.fromNonCashable
                    )
                }
                else -> Unit
            }
            auditActions += "WITHDRAWAL_${target.name}"
            assertInvariant()
            Result.success(Unit)
        }
    }

    @Test
    fun `1 withdrawal entirely from eligibleBalance`() {
        val alloc = WithdrawalPolicy.allocateWithdrawal(
            eligibleBalance = 500L,
            nonCashableBalance = 200L,
            amountBcp = 300L
        ).getOrThrow()

        assertEquals(300L, alloc.fromEligible)
        assertEquals(0L, alloc.fromNonCashable)
        assertEquals(200L, alloc.newEligible)
        assertEquals(200L, alloc.newNonCashable)
        assertEquals(400L, alloc.newTotal)
    }

    @Test
    fun `2 withdrawal entirely from nonCashableBalance`() {
        val alloc = WithdrawalPolicy.allocateWithdrawal(
            eligibleBalance = 0L,
            nonCashableBalance = 600L,
            amountBcp = 500L
        ).getOrThrow()

        assertEquals(0L, alloc.fromEligible)
        assertEquals(500L, alloc.fromNonCashable)
        assertEquals(0L, alloc.newEligible)
        assertEquals(100L, alloc.newNonCashable)
        assertEquals(100L, alloc.newTotal)
    }

    @Test
    fun `3 withdrawal from both balances depletes eligible first then nonCashable`() {
        val alloc = WithdrawalPolicy.allocateWithdrawal(
            eligibleBalance = 180L,
            nonCashableBalance = 420L,
            amountBcp = 500L
        ).getOrThrow()

        assertEquals(180L, alloc.fromEligible)
        assertEquals(320L, alloc.fromNonCashable)
        assertEquals(0L, alloc.newEligible)
        assertEquals(100L, alloc.newNonCashable)
        assertEquals(100L, alloc.newTotal)
    }

    @Test
    fun `4 insufficient total balance is rejected without mutation`() {
        val res = WithdrawalPolicy.allocateWithdrawal(
            eligibleBalance = 150L,
            nonCashableBalance = 250L,
            amountBcp = 500L
        )
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()?.message.orEmpty().contains("400"))

        val nonPos = WithdrawalPolicy.allocateWithdrawal(100L, 100L, 0L)
        assertTrue(nonPos.isFailure)
    }

    @Test
    fun `5 concurrent withdrawal attempts block over-withdrawal and duplicate keys`() = runBlocking {
        val ledger = InMemoryWithdrawalLedger(initialEligible = 200L, initialNonCashable = 400L)

        // 5 concurrent attempts of 200 BCP each on 600 BCP total: at most 3 can succeed
        val results = (1..5).map { idx ->
            async(Dispatchers.Default) {
                ledger.requestWithdrawal("wd_u1_c$idx", 200L)
            }
        }.awaitAll()

        assertEquals(3, results.count { it.isSuccess })
        assertEquals(2, results.count { it.isFailure })
        assertEquals(0L, ledger.wallet.totalBalance)
        assertEquals(0L, ledger.wallet.eligibleBalance)
        assertEquals(0L, ledger.wallet.nonCashableBalance)
        assertEquals(600L, ledger.wallet.pendingReserved)
        ledger.assertInvariant()

        // Same idempotency key duplicate blocked even if balance replenished
        val sameKeyLedger = InMemoryWithdrawalLedger(initialEligible = 500L, initialNonCashable = 500L)
        val dupResults = (1..4).map {
            async(Dispatchers.Default) {
                sameKeyLedger.requestWithdrawal("wd_u1_fixed_key", 100L)
            }
        }.awaitAll()
        assertEquals(1, dupResults.count { it.isSuccess })
        assertEquals(3, dupResults.count { it.isFailure })
        assertEquals(900L, sameKeyLedger.wallet.totalBalance)
    }

    @Test
    fun `6 exact cancellation refund restores both buckets without inflating eligibleBalance`() = runBlocking {
        val ledger = InMemoryWithdrawalLedger(initialEligible = 120L, initialNonCashable = 380L)
        val req = ledger.requestWithdrawal("wd_u1_mix", 500L).getOrThrow()
        assertEquals(120L, req.amountFromEligible)
        assertEquals(380L, req.amountFromNonCashable)
        assertEquals(0L, ledger.wallet.totalBalance)

        val refundAlloc = ledger.cancelWithdrawal("wd_u1_mix").getOrThrow()
        assertEquals(120L, refundAlloc.fromEligible)
        assertEquals(380L, refundAlloc.fromNonCashable)
        assertEquals(120L, ledger.wallet.eligibleBalance)
        assertEquals(380L, ledger.wallet.nonCashableBalance)
        assertEquals(500L, ledger.wallet.totalBalance)
        assertEquals(0L, ledger.wallet.pendingReserved)
    }

    @Test
    fun `7 exact admin rejection refund restores original bucket split`() = runBlocking {
        val ledger = InMemoryWithdrawalLedger(initialEligible = 0L, initialNonCashable = 500L)
        ledger.requestWithdrawal("wd_u1_adonly", 500L).getOrThrow()
        assertEquals(0L, ledger.wallet.eligibleBalance)
        assertEquals(0L, ledger.wallet.nonCashableBalance)

        assertTrue(ledger.adminAdvance("wd_u1_adonly", WithdrawalStatus.REJECTED).isSuccess)
        assertEquals(0L, ledger.wallet.eligibleBalance)
        assertEquals(500L, ledger.wallet.nonCashableBalance)
        assertEquals(500L, ledger.wallet.totalBalance)
        assertEquals(0L, ledger.wallet.pendingReserved)
    }

    @Test
    fun `8 failed withdrawal refund restores exact bucket split and locks FAILED state`() = runBlocking {
        val ledger = InMemoryWithdrawalLedger(initialEligible = 100L, initialNonCashable = 450L)
        ledger.requestWithdrawal("wd_u1_fail", 500L).getOrThrow()
        assertEquals(0L, ledger.wallet.eligibleBalance)
        assertEquals(50L, ledger.wallet.nonCashableBalance)

        // Approve first, then bank/gateway fails
        assertTrue(ledger.adminAdvance("wd_u1_fail", WithdrawalStatus.APPROVED).isSuccess)
        assertTrue(ledger.adminAdvance("wd_u1_fail", WithdrawalStatus.FAILED).isSuccess)
        assertEquals(100L, ledger.wallet.eligibleBalance)
        assertEquals(450L, ledger.wallet.nonCashableBalance)
        assertEquals(550L, ledger.wallet.totalBalance)
        assertEquals(0L, ledger.wallet.pendingReserved)

        // Cannot transition out of FAILED afterwards
        assertTrue(ledger.adminAdvance("wd_u1_fail", WithdrawalStatus.PAID, "UTR99").isFailure)
        assertTrue(ledger.adminAdvance("wd_u1_fail", WithdrawalStatus.FAILED).isFailure)
    }

    @Test
    fun `9 duplicate cancellation prevention`() = runBlocking {
        val ledger = InMemoryWithdrawalLedger(initialEligible = 200L, initialNonCashable = 300L)
        ledger.requestWithdrawal("wd_u1_dup_cancel", 400L).getOrThrow()

        assertTrue(ledger.cancelWithdrawal("wd_u1_dup_cancel").isSuccess)
        assertEquals(500L, ledger.wallet.totalBalance)

        val second = ledger.cancelWithdrawal("wd_u1_dup_cancel")
        assertTrue(second.isFailure)
        assertEquals(500L, ledger.wallet.totalBalance)
        assertEquals(200L, ledger.wallet.eligibleBalance)
        assertEquals(300L, ledger.wallet.nonCashableBalance)
    }

    @Test
    fun `10 duplicate rejection prevention`() = runBlocking {
        val ledger = InMemoryWithdrawalLedger(initialEligible = 50L, initialNonCashable = 450L)
        ledger.requestWithdrawal("wd_u1_dup_rej", 300L).getOrThrow()

        assertTrue(ledger.adminAdvance("wd_u1_dup_rej", WithdrawalStatus.REJECTED).isSuccess)
        assertEquals(500L, ledger.wallet.totalBalance)

        val second = ledger.adminAdvance("wd_u1_dup_rej", WithdrawalStatus.REJECTED)
        assertTrue(second.isFailure)
        assertEquals(500L, ledger.wallet.totalBalance)
        assertEquals(50L, ledger.wallet.eligibleBalance)
        assertEquals(450L, ledger.wallet.nonCashableBalance)
    }

    @Test
    fun `11 duplicate admin approval prevention and single-payout flow`() = runBlocking {
        val ledger = InMemoryWithdrawalLedger(initialEligible = 300L, initialNonCashable = 300L)
        ledger.requestWithdrawal("wd_u1_app", 500L).getOrThrow()

        assertTrue(ledger.adminAdvance("wd_u1_app", WithdrawalStatus.APPROVED).isSuccess)
        assertEquals(listOf("WITHDRAWAL_APPROVED"), ledger.auditActions)
        assertEquals(100L, ledger.wallet.totalBalance)
        assertEquals(500L, ledger.wallet.pendingReserved)

        // Second approval must fail without duplicate audit log or balance mutation
        assertTrue(ledger.adminAdvance("wd_u1_app", WithdrawalStatus.APPROVED).isFailure)
        assertEquals(listOf("WITHDRAWAL_APPROVED"), ledger.auditActions)

        // Subsequent PAID transition clears pendingReserved and increments lifetimeWithdrawn without crediting balance
        assertTrue(ledger.adminAdvance("wd_u1_app", WithdrawalStatus.PAID, "UTR12345").isSuccess)
        assertEquals(100L, ledger.wallet.totalBalance)
        assertEquals(0L, ledger.wallet.pendingReserved)
        assertEquals(500L, ledger.wallet.lifetimeWithdrawn)

        // Second PAID blocked
        assertTrue(ledger.adminAdvance("wd_u1_app", WithdrawalStatus.PAID, "UTR99999").isFailure)
    }

    @Test
    fun `12 legacy withdrawal recovery infers deterministic split from ledger and never invents eligibleBalance`() {
        // Case A: Legacy withdrawal of 500 BCP backed by 200 eligible + 400 nonCashable transactions
        val legacyHistory = listOf(
            WalletTransaction(
                id = "tx_task_1",
                userId = "u1",
                type = TransactionType.CREDIT.name,
                source = TransactionSource.TASK_REWARD.name,
                amount = 200L,
                withdrawableEligible = true,
                createdAt = Timestamp(10L, 0)
            ),
            WalletTransaction(
                id = "tx_ad_1",
                userId = "u1",
                type = TransactionType.CREDIT.name,
                source = TransactionSource.ADMOB_REWARD.name,
                amount = 400L,
                withdrawableEligible = false,
                createdAt = Timestamp(20L, 0)
            ),
            WalletTransaction(
                id = "tx_wd_res_wd_legacy_1",
                userId = "u1",
                type = TransactionType.WITHDRAWAL_RESERVE.name,
                source = TransactionSource.WITHDRAWAL.name,
                amount = 500L,
                withdrawableEligible = true,
                referenceId = "wd_legacy_1",
                idempotencyKey = "wd_res_wd_legacy_1",
                createdAt = Timestamp(30L, 0)
            )
        )
        val mixAlloc = WithdrawalPolicy.resolveRefundAllocation(
            amountBcp = 500L,
            explicitFromEligible = null,
            explicitFromNonCashable = null,
            withdrawalId = "wd_legacy_1",
            withdrawalIdempotencyKey = "wd_res_wd_legacy_1",
            withdrawalCreatedAt = Timestamp(30L, 0),
            historicalTransactions = legacyHistory
        )
        assertTrue(mixAlloc.fromHistoricalInference)
        assertEquals(200L, mixAlloc.fromEligible)
        assertEquals(300L, mixAlloc.fromNonCashable)

        // Case B: Legacy withdrawal backed solely by nonCashable Ad rewards -> 0 eligible, 500 nonCashable
        val adOnlyHistory = listOf(
            WalletTransaction(
                id = "tx_ad_only",
                userId = "u1",
                type = TransactionType.CREDIT.name,
                source = TransactionSource.UNITY_AD_REWARD.name,
                amount = 500L,
                withdrawableEligible = false,
                createdAt = Timestamp(10L, 0)
            ),
            WalletTransaction(
                id = "tx_wd_res_wd_legacy_ad",
                userId = "u1",
                type = TransactionType.WITHDRAWAL_RESERVE.name,
                source = TransactionSource.WITHDRAWAL.name,
                amount = 500L,
                withdrawableEligible = true,
                referenceId = "wd_legacy_ad",
                idempotencyKey = "wd_res_wd_legacy_ad",
                createdAt = Timestamp(20L, 0)
            )
        )
        val adOnlyAlloc = WithdrawalPolicy.resolveRefundAllocation(
            amountBcp = 500L,
            explicitFromEligible = null,
            explicitFromNonCashable = null,
            withdrawalId = "wd_legacy_ad",
            withdrawalIdempotencyKey = "wd_res_wd_legacy_ad",
            withdrawalCreatedAt = Timestamp(20L, 0),
            historicalTransactions = adOnlyHistory
        )
        assertEquals(0L, adOnlyAlloc.fromEligible)
        assertEquals(500L, adOnlyAlloc.fromNonCashable)

        // Case C: Empty ledger history -> deterministic safe fallback puts 0 in eligible (never fabricates eligibleBalance)
        val emptyAlloc = WithdrawalPolicy.resolveRefundAllocation(
            amountBcp = 500L,
            explicitFromEligible = null,
            explicitFromNonCashable = null,
            withdrawalId = "wd_legacy_orphan",
            withdrawalIdempotencyKey = "wd_res_wd_legacy_orphan",
            historicalTransactions = emptyList()
        )
        assertFalse(!emptyAlloc.fromHistoricalInference)
        assertEquals(0L, emptyAlloc.fromEligible)
        assertEquals(500L, emptyAlloc.fromNonCashable)
    }

    @Test
    fun `13 total wallet balance invariant holds across multi-step lifecycle`() = runBlocking {
        val ledger = InMemoryWithdrawalLedger(initialEligible = 250L, initialNonCashable = 750L)

        // Req 1: 400 (takes 250 elig + 150 nonCash), left: 0 elig, 600 nonCash
        val w1 = ledger.requestWithdrawal("wd_u1_1", 400L).getOrThrow()
        assertEquals(250L, w1.amountFromEligible)
        assertEquals(150L, w1.amountFromNonCashable)
        assertEquals(600L, ledger.wallet.totalBalance)

        // Req 2: 300 (takes 0 elig + 300 nonCash), left: 0 elig, 300 nonCash
        val w2 = ledger.requestWithdrawal("wd_u1_2", 300L).getOrThrow()
        assertEquals(0L, w2.amountFromEligible)
        assertEquals(300L, w2.amountFromNonCashable)
        assertEquals(300L, ledger.wallet.totalBalance)

        // Reject Req 1 -> restores 250 elig + 150 nonCash -> 250 elig, 450 nonCash, total 700
        ledger.adminAdvance("wd_u1_1", WithdrawalStatus.REJECTED).getOrThrow()
        assertEquals(250L, ledger.wallet.eligibleBalance)
        assertEquals(450L, ledger.wallet.nonCashableBalance)
        assertEquals(700L, ledger.wallet.totalBalance)

        // Approve & Pay Req 2 -> lifetimeWithdrawn = 300, pending = 0, total remains 700
        ledger.adminAdvance("wd_u1_2", WithdrawalStatus.APPROVED).getOrThrow()
        ledger.adminAdvance("wd_u1_2", WithdrawalStatus.PAID, "UTR777").getOrThrow()
        assertEquals(250L, ledger.wallet.eligibleBalance)
        assertEquals(450L, ledger.wallet.nonCashableBalance)
        assertEquals(700L, ledger.wallet.totalBalance)
        assertEquals(0L, ledger.wallet.pendingReserved)
        assertEquals(300L, ledger.wallet.lifetimeWithdrawn)
        ledger.assertInvariant()
    }
}
