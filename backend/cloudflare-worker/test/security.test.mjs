import test from "node:test";
import assert from "node:assert/strict";
import crypto from "node:crypto";
import {
  DEFAULT_WITHDRAWAL_RULES,
  VERIFIED_TASK_AD_NETWORKS,
  derToP1363,
  extractAdMobSsvMessage,
  verifyAdMobSsvSignature,
  isSsvTimestampFresh,
  calculateWithdrawalBreakdown,
  allocateAllBcpWithdrawal,
  evaluateAndIncrementDailyQuota,
  decrementDailyQuotaForCancellation,
  buildDataOnlyFcmMessage,
  allowlistDeepLink,
  resolveNotificationChannelId,
  sanitizeNotificationCopy,
  computeUtcDateKey,
  isNonWithdrawableSource,
  withdrawalStatusCountsTowardDailyLimit,
  canRestoreQuotaOnCancel,
  computeCheckinStreakAndReward,
  selectWeightedSpinSegment,
  selectScratchPrize,
  validateAdNetworkForRewardPolicy,
  validateReferralEligibility,
  allocateBcpDebit,
  validateAutoTaskSubmission,
  resolveContestRule,
  validateOnlineLudoWin,
  isCorsOriginAllowed,
  evaluateRemainingQuotaCount,
  ludoModePlayerCount,
  validateRoomJoinEligibility,
  validateRoomCancelRefund,
  requireVerifiedSsvForRewardedAd,
  isBoundSsvSubmissionValid,
  hmacMd5Hex,
  hmacSha256Hex,
  buildUnityS2sCanonicalString,
  verifyUnityS2sSignature,
  verifyMetaSsvToken,
  extractSubmissionIdFromCustomData,
  isNetworkVerifiedForTaskClaim,
  parseUnityS2sSid,
  buildPendingAdRewardDocKey,
  evaluatePendingAdRewardTransition,
  DIAMOND_ELIGIBLE_PLACEMENTS,
  DEFAULT_DIAMOND_CONFIG,
  normalizeDiamondConfig,
  resolveDiamondRewardForPlacement,
  shouldRetryDiamondCommitStatus,
  evaluateVerifiedAdPayoutGate,
  executeDiamondCreditWithRetry,
  allocateDiamondCredit,
  allocateDiamondDebit,
  allocateDiamondRefund,
  evaluateDevTestAdRewardGate,
  GOOGLE_TEST_REWARDED_UNIT_ID,
  PRODUCTION_WORKER_HOSTNAME,
  validateUserTaskCreatePayload,
} from "../src/security.ts";

async function generateEcdsaKeyPairAndDerSig(message) {
  const { publicKey, privateKey } = crypto.generateKeyPairSync("ec", {
    namedCurve: "P-256",
  });
  const spkiPem = publicKey.export({ type: "spki", format: "pem" }).toString();
  const signer = crypto.createSign("SHA256");
  signer.update(message);
  signer.end();
  const derSig = signer.sign(privateKey);
  const sigBase64Url = derSig
    .toString("base64")
    .replace(/\+/g, "-")
    .replace(/\//g, "_")
    .replace(/=+$/, "");
  return { spkiPem, derSig, sigBase64Url };
}

test("AdMob SSV: accepts valid ECDSA P-256 DER signature and verifies signed query substring", async () => {
  const signedPart =
    "ad_network=5450213213286189855&ad_unit=1234567890&custom_data=tc%7Csub_42%7Cabc123&reward_amount=1&reward_item=BCP&timestamp=1735000000000&transaction_id=tx_ssv_001&user_id=user_1";
  const { spkiPem, sigBase64Url } = await generateEcdsaKeyPairAndDerSig(signedPart);
  const rawSearch = `?${signedPart}&signature=${sigBase64Url}&key_id=3335741209`;

  assert.equal(extractAdMobSsvMessage(rawSearch), signedPart);

  const ok = await verifyAdMobSsvSignature(rawSearch, sigBase64Url, "3335741209", [
    { keyId: "3335741209", pem: spkiPem },
  ]);
  assert.deepEqual(ok, { valid: true });
});

test("AdMob SSV: rejects tampered query, forged signature, unknown key_id, and missing signature marker", async () => {
  const signedPart =
    "ad_unit=1234567890&custom_data=tc%7Csub_42%7Cabc123&transaction_id=tx_ssv_002&user_id=user_1";
  const { spkiPem, sigBase64Url } = await generateEcdsaKeyPairAndDerSig(signedPart);
  const verifierKeys = [{ keyId: "3335741209", pem: spkiPem }];

  // Tampered user_id
  const tamperedSearch = `?ad_unit=1234567890&custom_data=tc%7Csub_42%7Cabc123&transaction_id=tx_ssv_002&user_id=attacker&signature=${sigBase64Url}&key_id=3335741209`;
  const tamperedRes = await verifyAdMobSsvSignature(tamperedSearch, sigBase64Url, "3335741209", verifierKeys);
  assert.equal(tamperedRes.valid, false);

  // Unknown key_id
  const rawSearch = `?${signedPart}&signature=${sigBase64Url}&key_id=999999`;
  const badKeyRes = await verifyAdMobSsvSignature(rawSearch, sigBase64Url, "999999", verifierKeys);
  assert.equal(badKeyRes.valid, false);

  // Forged signature
  const forgedRes = await verifyAdMobSsvSignature(
    `?${signedPart}&signature=AAAA&key_id=3335741209`,
    "AAAA",
    "3335741209",
    verifierKeys
  );
  assert.equal(forgedRes.valid, false);

  // Missing &signature= parameter
  assert.throws(() => extractAdMobSsvMessage("?transaction_id=123&user_id=u1"));

  // DER conversion rejects invalid header
  assert.throws(() => derToP1363(new Uint8Array([0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08])));
});

test("AdMob SSV: timestamp freshness rejects stale and far-future callbacks", () => {
  const now = 1_765_000_000_000;
  assert.equal(isSsvTimestampFresh(now - 60_000, now), true);
  assert.equal(isSsvTimestampFresh(now - 25 * 60 * 60 * 1000, now), false);
  assert.equal(isSsvTimestampFresh(now + 10 * 60 * 1000, now), false);
  assert.equal(isSsvTimestampFresh("not-a-number", now), false);
  // Seconds epoch supported defensively
  assert.equal(isSsvTimestampFresh(Math.floor((now - 60_000) / 1000), now), true);
});

test("Task verification allows only cryptographically verified AdMob SSV", () => {
  assert.equal(VERIFIED_TASK_AD_NETWORKS.has("ADMOB"), true);
  assert.equal(VERIFIED_TASK_AD_NETWORKS.has("UNITY"), false);
  assert.equal(VERIFIED_TASK_AD_NETWORKS.has("META"), false);
});

test("Withdrawal breakdown: matches Kotlin UPI & Binance defaults, truncation, and rejects invalid/zero payouts", () => {
  // UPI default: min 10, max 1000, fixed fee 1 BCP, rate 0.1 INR
  const upiOk = calculateWithdrawalBreakdown(100, DEFAULT_WITHDRAWAL_RULES.UPI);
  assert.equal(upiOk.ok, true);
  if (upiOk.ok) {
    assert.equal(upiOk.breakdown.feeBcp, 1);
    assert.equal(upiOk.breakdown.netBcp, 99);
    assert.equal(upiOk.breakdown.currencyCode, "INR");
    assert.equal(upiOk.breakdown.finalPayable, 9.9);
  }

  // UPI out of bounds
  assert.equal(calculateWithdrawalBreakdown(9, DEFAULT_WITHDRAWAL_RULES.UPI).ok, false);
  assert.equal(calculateWithdrawalBreakdown(1001, DEFAULT_WITHDRAWAL_RULES.UPI).ok, false);

  // Binance default: min 10000 ($1), max 500000, fixed fee 500 ($0.05), rate 0.0001 USD
  const binanceOk = calculateWithdrawalBreakdown(10000, DEFAULT_WITHDRAWAL_RULES.BINANCE);
  assert.equal(binanceOk.ok, true);
  if (binanceOk.ok) {
    assert.equal(binanceOk.breakdown.feeBcp, 500);
    assert.equal(binanceOk.breakdown.netBcp, 9500);
    assert.equal(binanceOk.breakdown.currencyCode, "USD");
    assert.equal(binanceOk.breakdown.finalPayable, 0.95);
  }
  assert.equal(calculateWithdrawalBreakdown(9999, DEFAULT_WITHDRAWAL_RULES.BINANCE).ok, false);

  // Percentage fee truncation matches Kotlin Math.floor((amount * pct) / 100)
  const pctRule = { ...DEFAULT_WITHDRAWAL_RULES.UPI, feePercent: 3.5, fixedFeeBcp: 2 };
  const pctOk = calculateWithdrawalBreakdown(55, pctRule);
  assert.equal(pctOk.ok, true);
  if (pctOk.ok) {
    // floor(55 * 3.5 / 100) = floor(1.925) = 1; total fee = 1 + 2 = 3
    assert.equal(pctOk.breakdown.feeBcp, 3);
    assert.equal(pctOk.breakdown.netBcp, 52);
  }

  // Rejects fee >= amount instead of silently clamping net payout
  const highFeeRule = { ...DEFAULT_WITHDRAWAL_RULES.UPI, fixedFeeBcp: 100 };
  assert.equal(calculateWithdrawalBreakdown(50, highFeeRule).ok, false);

  // Rejects tiny payout rounding to 0 (no silent 0.01 floor)
  const tinyRateRule = { ...DEFAULT_WITHDRAWAL_RULES.UPI, fixedFeeBcp: 0, exchangeRatePerBcp: 0.00000001 };
  assert.equal(calculateWithdrawalBreakdown(10, tinyRateRule).ok, false);
});

test("All-BCP allocation draws eligible first then non-cashable and preserves total invariant", () => {
  const mixed = allocateAllBcpWithdrawal(200, 400, 500);
  assert.equal(mixed.ok, true);
  if (mixed.ok) {
    assert.deepEqual(mixed.allocation, {
      fromEligible: 200,
      fromNonCashable: 300,
      newEligible: 0,
      newNonCashable: 100,
      newTotal: 100,
    });
  }

  const nonCashOnly = allocateAllBcpWithdrawal(0, 150, 100);
  assert.equal(nonCashOnly.ok, true);
  if (nonCashOnly.ok) {
    assert.equal(nonCashOnly.allocation.fromEligible, 0);
    assert.equal(nonCashOnly.allocation.fromNonCashable, 100);
    assert.equal(nonCashOnly.allocation.newTotal, 50);
  }

  const insufficient = allocateAllBcpWithdrawal(20, 30, 60);
  assert.equal(insufficient.ok, false);
});

test("Daily withdrawal quotas isolate UPI vs Binance counters and enforce global limits independently", () => {
  const start = {
    count: 1,
    totalBcp: 500,
    methodCounts: { UPI: 1 },
    methodBcp: { UPI: 500 },
  };

  // UPI is at its own count limit (1), so second UPI fails
  const secondUpi = evaluateAndIncrementDailyQuota(start, "UPI", 100, {
    dailyEligibilityEnabled: true,
    globalDailyLimitCount: 5,
    globalDailyLimitBcp: 20000,
    methodDailyLimitCount: 1,
    methodDailyLimitBcp: 1000,
  });
  assert.equal(secondUpi.ok, false);
  if (!secondUpi.ok) assert.equal(secondUpi.status, 429);

  // Binance must NOT be blocked by UPI's method count/BCP usage
  const firstBinance = evaluateAndIncrementDailyQuota(start, "BINANCE", 10000, {
    dailyEligibilityEnabled: true,
    globalDailyLimitCount: 5,
    globalDailyLimitBcp: 20000,
    methodDailyLimitCount: 1,
    methodDailyLimitBcp: 15000,
  });
  assert.equal(firstBinance.ok, true);
  if (firstBinance.ok) {
    assert.equal(firstBinance.next.count, 2);
    assert.equal(firstBinance.next.totalBcp, 10500);
    assert.equal(firstBinance.next.methodCounts.UPI, 1);
    assert.equal(firstBinance.next.methodCounts.BINANCE, 1);
  }

  // Global BCP cap still blocks cross-method excess
  const exceedsGlobal = evaluateAndIncrementDailyQuota(start, "BINANCE", 10000, {
    dailyEligibilityEnabled: true,
    globalDailyLimitCount: 5,
    globalDailyLimitBcp: 10000,
    methodDailyLimitCount: 5,
    methodDailyLimitBcp: 50000,
  });
  assert.equal(exceedsGlobal.ok, false);
  if (!exceedsGlobal.ok) assert.equal(exceedsGlobal.status, 429);
});

test("Cancellation quota policy restores counters only on the same server UTC dateKey", () => {
  const current = {
    count: 2,
    totalBcp: 10500,
    methodCounts: { UPI: 1, BINANCE: 1 },
    methodBcp: { UPI: 500, BINANCE: 10000 },
  };

  const sameDay = decrementDailyQuotaForCancellation(
    current,
    "UPI",
    500,
    "2026-12-18",
    "2026-12-18"
  );
  assert.equal(sameDay.restored, true);
  assert.equal(sameDay.next.count, 1);
  assert.equal(sameDay.next.totalBcp, 10000);
  assert.equal(sameDay.next.methodCounts.UPI, 0);
  assert.equal(sameDay.next.methodBcp.UPI, 0);
  assert.equal(sameDay.next.methodCounts.BINANCE, 1);

  const crossDay = decrementDailyQuotaForCancellation(
    current,
    "UPI",
    500,
    "2026-12-17",
    "2026-12-18"
  );
  assert.equal(crossDay.restored, false);
  assert.deepEqual(crossDay.next, current);
});

test("FCM builder produces data-only high-priority payload with sanitization and deep-link allowlisting", () => {
  const payload = buildDataOnlyFcmMessage({
    token: "fcm_token_sample",
    title: "Payout for alice@example.com",
    body: "Sent to 9876543210 successfully",
    category: "WITHDRAWAL_PAID",
    deepLinkRoute: "javascript:alert(1)",
    eventId: "evt/123 bad",
  });

  const message = payload.message;
  assert.equal("notification" in message, false);
  assert.equal(message.android.priority, "HIGH");
  assert.equal(message.data.channel_id, "bcp_withdrawals");
  assert.equal(message.data.deep_link_route, "withdraw");
  assert.equal(message.data.title, "BCP Reward");
  assert.equal(message.data.body, "Open BCP Reward to view this update.");
  assert.equal(message.data.event_id, "evt_123_bad");

  assert.equal(allowlistDeepLink("tasks", "SYSTEM"), "tasks");
  assert.equal(allowlistDeepLink("evil_screen", "SUPPORT_REPLY"), "support");
  assert.equal(resolveNotificationChannelId("TASK_APPROVED", ""), "bcp_tasks");
  assert.equal(sanitizeNotificationCopy("Normal task approved!", "fallback"), "Normal task approved!");
  assert.equal(sanitizeNotificationCopy("0x1234567890abcdef1234", "fallback"), "fallback");
});

test("Server UTC dateKey and non-withdrawable reward source classification", () => {
  // 2026-12-18T23:59:59.999Z -> 2026-12-18; +1ms rolls to 2026-12-19
  const endOfDay = Date.parse("2026-12-18T23:59:59.999Z");
  assert.equal(computeUtcDateKey(endOfDay), "2026-12-18");
  assert.equal(computeUtcDateKey(endOfDay + 1), "2026-12-19");

  const nonWithdrawable = [
    "ADMOB_REWARD",
    "UNITY_AD_REWARD",
    "META_AD_REWARD",
    "WINNER_AD_BONUS",
    "LUDO_MATCH",
    "GAME_POINTS_BONUS",
    "MINI_GAME_REWARD",
    "QUIZ_REWARD",
  ];
  for (const src of nonWithdrawable) {
    assert.equal(isNonWithdrawableSource(src), true, `${src} must be non-withdrawable`);
  }
  assert.equal(isNonWithdrawableSource("TASK_REWARD"), false);
  assert.equal(isNonWithdrawableSource("REFERRAL_BONUS"), false);
  assert.equal(isNonWithdrawableSource("DAILY_CHECKIN"), false);
});

test("Check-in streak progression, dailyRewards override, and budget cap", () => {
  const d1 = computeCheckinStreakAndReward({
    previousStreakDay: 0,
    baseRewardBcp: 20,
    streakBonusBcp: 5,
    dailyBudgetBcp: 100,
  });
  assert.deepEqual(d1, { streakDay: 1, rewardBcp: 20 });

  const d7Wrapped = computeCheckinStreakAndReward({
    previousStreakDay: 7,
    baseRewardBcp: 20,
    streakBonusBcp: 5,
    dailyBudgetBcp: 100,
  });
  assert.deepEqual(d7Wrapped, { streakDay: 1, rewardBcp: 20 });

  const capped = computeCheckinStreakAndReward({
    previousStreakDay: 5,
    baseRewardBcp: 20,
    streakBonusBcp: 15,
    dailyBudgetBcp: 50,
  });
  assert.deepEqual(capped, { streakDay: 6, rewardBcp: 50 });

  const custom7 = computeCheckinStreakAndReward({
    previousStreakDay: 2,
    baseRewardBcp: 10,
    streakBonusBcp: 5,
    dailyBudgetBcp: 100,
    dailyRewards: [5, 10, 15, 20, 25, 30, 50],
  });
  assert.deepEqual(custom7, { streakDay: 3, rewardBcp: 15 });
});

test("Server-side Spin Wheel & Scratch Card prize selection ignores disabled entries and clamps rolls", () => {
  const segments = [
    { label: "Disabled Jackpot", rewardBcp: 500, probabilityPercent: 90, enabled: false },
    { label: "5 BCP", rewardBcp: 5, probabilityPercent: 75, enabled: true },
    { label: "20 BCP", rewardBcp: 20, probabilityPercent: 25, enabled: true },
  ];
  assert.equal(selectWeightedSpinSegment(segments, 0.1).segment.label, "5 BCP");
  assert.equal(selectWeightedSpinSegment(segments, 0.9).segment.label, "20 BCP");
  assert.equal(selectWeightedSpinSegment(segments, 99).segment.label, "20 BCP");
  assert.equal(selectWeightedSpinSegment(segments, -5).segment.label, "5 BCP");

  assert.equal(selectScratchPrize([5, 10, 20, 50], 0.0), 5);
  assert.equal(selectScratchPrize([5, 10, 20, 50], 0.99), 50);
  assert.equal(
    selectScratchPrize(
      {
        weightedPrizes: [
          { rewardBcp: 100, probabilityPercent: 100, enabled: false },
          { rewardBcp: 10, probabilityPercent: 80, enabled: true },
          { rewardBcp: 25, probabilityPercent: 20, enabled: true },
        ],
      },
      0.85
    ),
    25
  );
  assert.equal(selectScratchPrize(null, 0.5, 12), 12);
});

test("Ad network reward policy gate rejects Unity/Meta for cash-convertible rewards and allows AdMob", () => {
  const admobCash = validateAdNetworkForRewardPolicy("ADMOB", true);
  assert.equal(admobCash.ok, true);
  if (admobCash.ok) {
    assert.equal(admobCash.requiresSsv, true);
  }
  const unityCash = validateAdNetworkForRewardPolicy("UNITY", true);
  assert.equal(unityCash.ok, false);
  if (!unityCash.ok) assert.equal(unityCash.status, 403);

  const metaCash = validateAdNetworkForRewardPolicy("META", true);
  assert.equal(metaCash.ok, false);
  if (!metaCash.ok) assert.equal(metaCash.status, 403);

  const unityNonCash = validateAdNetworkForRewardPolicy("UNITY", false);
  assert.equal(unityNonCash.ok, true);
  if (unityNonCash.ok) assert.equal(unityNonCash.requiresSsv, false);

  const invalidNet = validateAdNetworkForRewardPolicy("UNKNOWN_NET", false);
  assert.equal(invalidNet.ok, false);
  if (!invalidNet.ok) assert.equal(invalidNet.status, 400);
});

test("Referral eligibility blocks paused program, self, duplicate, suspended, limit, and circular chains", () => {
  const base = {
    enabled: true,
    requesterUid: "u_new",
    referrerUid: "u_ref",
    referrerStatus: "ACTIVE",
    existingReferredBy: "",
    referrerReferredBy: "",
    referrerChain: ["u_top"],
    referrerReferralCount: 2,
    maxReferralsPerUser: 10,
  };
  const valid = validateReferralEligibility(base);
  assert.equal(valid.ok, true);
  if (valid.ok) assert.deepEqual(valid.fullChain, ["u_ref", "u_top"]);

  assert.equal(validateReferralEligibility({ ...base, enabled: false }).ok, false);
  assert.equal(validateReferralEligibility({ ...base, referrerUid: "u_new" }).ok, false);
  assert.equal(validateReferralEligibility({ ...base, existingReferredBy: "u_other" }).ok, false);
  assert.equal(validateReferralEligibility({ ...base, referrerStatus: "SUSPENDED" }).ok, false);
  assert.equal(validateReferralEligibility({ ...base, referrerReferralCount: 10 }).ok, false);
  assert.equal(validateReferralEligibility({ ...base, referrerReferredBy: "u_new" }).ok, false);
  assert.equal(validateReferralEligibility({ ...base, referrerChain: ["u_new"] }).ok, false);
});

test("Global daily withdrawal count limit: mixed UPI/Binance, limit reached, status counting policy, duplicate cancel, and UTC rollover", () => {
  const cfg = {
    dailyEligibilityEnabled: true,
    globalDailyLimitCount: 3,
    globalDailyLimitBcp: 50000,
    methodDailyLimitCount: 5,
    methodDailyLimitBcp: 50000,
  };

  // Request 1: UPI
  const r1 = evaluateAndIncrementDailyQuota({ count: 0, totalBcp: 0, methodCounts: {}, methodBcp: {} }, "UPI", 100, cfg);
  assert.equal(r1.ok, true);
  // Request 2: BINANCE
  const r2 = evaluateAndIncrementDailyQuota(r1.next, "BINANCE", 10000, cfg);
  assert.equal(r2.ok, true);
  // Request 3: UPI
  const r3 = evaluateAndIncrementDailyQuota(r2.next, "UPI", 200, cfg);
  assert.equal(r3.ok, true);
  assert.equal(r3.next.count, 3);
  assert.equal(r3.next.methodCounts.UPI, 2);
  assert.equal(r3.next.methodCounts.BINANCE, 1);

  // Request 4: BINANCE blocked by global daily count limit = 3 even though method limit is 5
  const r4 = evaluateAndIncrementDailyQuota(r3.next, "BINANCE", 10000, cfg);
  assert.equal(r4.ok, false);
  if (!r4.ok) assert.equal(r4.status, 429);

  // Status counting policy across all 8 statuses
  for (const st of ["REQUESTED", "PENDING", "UNDER_REVIEW", "APPROVED", "PAID", "REJECTED", "FAILED"]) {
    assert.equal(withdrawalStatusCountsTowardDailyLimit(st), true, `${st} must count`);
  }
  assert.equal(withdrawalStatusCountsTowardDailyLimit("CANCELLED"), false);

  // Cancellation quota restoration: same day once allowed, duplicate blocked, cross-UTC-day blocked, non-cancellable statuses blocked
  assert.equal(
    canRestoreQuotaOnCancel({
      status: "REQUESTED",
      alreadyQuotaRestored: false,
      withdrawalUtcDateKey: "2026-12-18",
      todayUtcDateKey: "2026-12-18",
    }),
    true
  );
  assert.equal(
    canRestoreQuotaOnCancel({
      status: "REQUESTED",
      alreadyQuotaRestored: true,
      withdrawalUtcDateKey: "2026-12-18",
      todayUtcDateKey: "2026-12-18",
    }),
    false
  );
  assert.equal(
    canRestoreQuotaOnCancel({
      status: "REQUESTED",
      alreadyQuotaRestored: false,
      withdrawalUtcDateKey: "2026-12-18",
      todayUtcDateKey: "2026-12-19",
    }),
    false
  );
  for (const nonCancel of ["APPROVED", "PAID", "REJECTED", "FAILED", "CANCELLED"]) {
    assert.equal(
      canRestoreQuotaOnCancel({
        status: nonCancel,
        alreadyQuotaRestored: false,
        withdrawalUtcDateKey: "2026-12-18",
        todayUtcDateKey: "2026-12-18",
      }),
      false
    );
  }

  // UTC day rollover resets counter document (empty counter allows new withdrawals on next UTC day)
  const nextUtcDay = evaluateAndIncrementDailyQuota({ count: 0, totalBcp: 0, methodCounts: {}, methodBcp: {} }, "UPI", 100, cfg);
  assert.equal(nextUtcDay.ok, true);
  assert.equal(nextUtcDay.next.count, 1);

  // Global limit 0 means unlimited across methods (still bounded by per-method limits)
  const unlimitedCfg = { ...cfg, globalDailyLimitCount: 0 };
  const r4Unlimited = evaluateAndIncrementDailyQuota(r3.next, "BINANCE", 10000, unlimitedCfg);
  assert.equal(r4Unlimited.ok, true);
  if (r4Unlimited.ok) assert.equal(r4Unlimited.next.count, 4);
});

test("Atomic BCP debit allocation consumes nonCashable first, then eligible, and blocks insufficient funds", () => {
  const mixed = allocateBcpDebit(200, 150, 250);
  assert.equal(mixed.ok, true);
  if (mixed.ok) {
    assert.deepEqual(mixed.allocation, {
      fromNonCashable: 150,
      fromEligible: 100,
      newNonCashable: 0,
      newEligible: 100,
      newTotal: 100,
    });
  }

  const nonCashOnly = allocateBcpDebit(300, 500, 200);
  assert.equal(nonCashOnly.ok, true);
  if (nonCashOnly.ok) {
    assert.equal(nonCashOnly.allocation.fromNonCashable, 200);
    assert.equal(nonCashOnly.allocation.fromEligible, 0);
    assert.equal(nonCashOnly.allocation.newTotal, 600);
  }

  const insufficient = allocateBcpDebit(100, 50, 151);
  assert.equal(insufficient.ok, false);
  if (!insufficient.ok) assert.equal(insufficient.status, 400);

  assert.equal(allocateBcpDebit(100, 100, 0).ok, false);
  assert.equal(allocateBcpDebit(100, 100, -10).ok, false);
});

test("Auto task validation enforces server-side existence, active status, AUTOMATIC mode, and valid reward bounds", () => {
  const valid = validateAutoTaskSubmission({
    exists: true,
    active: true,
    verificationMode: "AUTOMATIC",
    rewardBcp: 75,
    withdrawableEligible: true,
    title: "Daily Survey",
  });
  assert.deepEqual(valid, {
    ok: true,
    rewardBcp: 75,
    withdrawableEligible: true,
    title: "Daily Survey",
  });

  assert.equal(
    validateAutoTaskSubmission({
      exists: false,
      active: true,
      verificationMode: "AUTOMATIC",
      rewardBcp: 50,
      withdrawableEligible: true,
      title: "Missing",
    }).ok,
    false
  );
  assert.equal(
    validateAutoTaskSubmission({
      exists: true,
      active: false,
      verificationMode: "AUTOMATIC",
      rewardBcp: 50,
      withdrawableEligible: true,
      title: "Paused",
    }).ok,
    false
  );
  const manualRejected = validateAutoTaskSubmission({
    exists: true,
    active: true,
    verificationMode: "MANUAL",
    rewardBcp: 50,
    withdrawableEligible: true,
    title: "Manual Task",
  });
  assert.equal(manualRejected.ok, false);
  if (!manualRejected.ok) assert.equal(manualRejected.status, 403);

  assert.equal(
    validateAutoTaskSubmission({
      exists: true,
      active: true,
      verificationMode: "AUTOMATIC",
      rewardBcp: 0,
      withdrawableEligible: true,
      title: "Zero",
    }).ok,
    false
  );
});

test("Contest config resolution & online Ludo win validation ignore disabled contests and reject non-winners", () => {
  const contests = [
    { id: "c_disabled", title: "Old", enabled: false, entryFeeBcp: 20, winningPrizeBcp: 40, winnerAdBonusBcp: 10 },
    { id: "c_active", title: "Arena Clash", enabled: true, entryFeeBcp: 25, winningPrizeBcp: 60, winnerAdBonusBcp: 15 },
  ];
  assert.equal(resolveContestRule(contests, "c_disabled"), null);
  assert.equal(resolveContestRule(contests, "c_missing"), null);
  assert.deepEqual(resolveContestRule(contests, "c_active"), {
    id: "c_active",
    title: "Arena Clash",
    enabled: true,
    entryFeeBcp: 25,
    winningPrizeBcp: 60,
    winnerAdBonusBcp: 15,
  });

  assert.deepEqual(
    validateOnlineLudoWin({ exists: true, status: "FINISHED", winnerUserId: "u1", rewardBcp: 100, requesterUid: "u1" }),
    { ok: true, rewardBcp: 100 }
  );
  const nonWinner = validateOnlineLudoWin({ exists: true, status: "FINISHED", winnerUserId: "u2", rewardBcp: 100, requesterUid: "u1" });
  assert.equal(nonWinner.ok, false);
  if (!nonWinner.ok) assert.equal(nonWinner.status, 403);
  const activeRoom = validateOnlineLudoWin({ exists: true, status: "ACTIVE", winnerUserId: "u1", rewardBcp: 100, requesterUid: "u1" });
  assert.equal(activeRoom.ok, false);
  if (!activeRoom.ok) assert.equal(activeRoom.status, 409);
  assert.equal(
    validateOnlineLudoWin({ exists: false, status: "FINISHED", winnerUserId: "u1", rewardBcp: 100, requesterUid: "u1" }).ok,
    false
  );
});

test("CORS allowlist rejects arbitrary origins and remaining quota helper matches Android UI semantics", () => {
  assert.equal(isCorsOriginAllowed("https://evil.example", "https://admin.example.com"), null);
  assert.equal(isCorsOriginAllowed("https://admin.example.com", undefined), null);
  assert.equal(
    isCorsOriginAllowed("https://admin.example.com", "https://ops.example.com, https://admin.example.com"),
    "https://admin.example.com"
  );
  assert.equal(evaluateRemainingQuotaCount(0, 5), -1);
  assert.equal(evaluateRemainingQuotaCount(3, 1), 2);
  assert.equal(evaluateRemainingQuotaCount(3, 5), 0);
});

test("SSV timestamp strictly rejects empty/null/undefined values", () => {
  const now = Date.parse("2026-12-19T12:00:00Z");
  assert.equal(isSsvTimestampFresh("", now), false);
  assert.equal(isSsvTimestampFresh(null, now), false);
  assert.equal(isSsvTimestampFresh(undefined, now), false);
  assert.equal(isSsvTimestampFresh(String(now - 1000), now), true);
  assert.equal(isSsvTimestampFresh(String(now - 48 * 3600 * 1000), now), false);
});

test("Online Ludo win validation enforces >= 2 players and authoritative contest reward", () => {
  const soloRoom = validateOnlineLudoWin({
    exists: true,
    status: "FINISHED",
    winnerUserId: "u1",
    rewardBcp: 500,
    requesterUid: "u1",
    playerCount: 1,
  });
  assert.equal(soloRoom.ok, false);
  if (!soloRoom.ok) assert.equal(soloRoom.status, 403);

  const tamperedReward = validateOnlineLudoWin({
    exists: true,
    status: "FINISHED",
    winnerUserId: "u1",
    rewardBcp: 400_000,
    requesterUid: "u1",
    playerCount: 2,
    serverContestRewardBcp: 60,
  });
  assert.deepEqual(tamperedReward, { ok: true, rewardBcp: 60 });
});

test("Ludo room join eligibility and cancel refund rules handle all edge cases", () => {
  assert.equal(ludoModePlayerCount("TWO_PLAYER"), 2);
  assert.equal(ludoModePlayerCount("THREE_PLAYER"), 3);
  assert.equal(ludoModePlayerCount("FOUR_PLAYER"), 4);

  const joinOk = validateRoomJoinEligibility({
    exists: true,
    status: "WAITING",
    mode: "TWO_PLAYER",
    playerUids: ["host"],
    requesterUid: "p2",
  });
  assert.deepEqual(joinOk, { ok: true, alreadyJoined: false, nextStatus: "ACTIVE", maxPlayers: 2 });

  const joinDuplicate = validateRoomJoinEligibility({
    exists: true,
    status: "WAITING",
    mode: "TWO_PLAYER",
    playerUids: ["host"],
    requesterUid: "host",
  });
  assert.deepEqual(joinDuplicate, { ok: true, alreadyJoined: true, nextStatus: "WAITING", maxPlayers: 2 });

  const joinFull = validateRoomJoinEligibility({
    exists: true,
    status: "WAITING",
    mode: "TWO_PLAYER",
    playerUids: ["host", "p2"],
    requesterUid: "p3",
  });
  assert.equal(joinFull.ok, false);
  if (!joinFull.ok) assert.equal(joinFull.status, 409);

  const nonHostCancel = validateRoomCancelRefund({
    exists: true,
    status: "WAITING",
    hostUserId: "host",
    requesterUid: "p2",
    isAdmin: false,
    freePlay: false,
    entryFeeBcp: 25,
    playerUids: ["host", "p2"],
  });
  assert.equal(nonHostCancel.ok, false);
  if (!nonHostCancel.ok) assert.equal(nonHostCancel.status, 403);

  const hostCancelPaid = validateRoomCancelRefund({
    exists: true,
    status: "WAITING",
    hostUserId: "host",
    requesterUid: "host",
    isAdmin: false,
    freePlay: false,
    entryFeeBcp: 25,
    playerUids: ["host", "p2", "p2"],
  });
  assert.deepEqual(hostCancelPaid, { ok: true, refundTargets: ["host", "p2"], entryFeeBcp: 25 });

  const activeCancel = validateRoomCancelRefund({
    exists: true,
    status: "ACTIVE",
    hostUserId: "host",
    requesterUid: "host",
    isAdmin: true,
    freePlay: false,
    entryFeeBcp: 25,
    playerUids: ["host", "p2"],
  });
  assert.equal(activeCancel.ok, false);
  if (!activeCancel.ok) assert.equal(activeCancel.status, 409);
});

test("Rewarded ad SSV gate and task submission binding enforce fail-closed defaults", () => {
  assert.deepEqual(requireVerifiedSsvForRewardedAd("ADMOB"), {
    ok: true,
    network: "ADMOB",
    requireSsv: true,
  });
  assert.equal(requireVerifiedSsvForRewardedAd("UNITY").ok, false);
  assert.equal(requireVerifiedSsvForRewardedAd("META").ok, false);
  assert.deepEqual(requireVerifiedSsvForRewardedAd("UNITY", "true"), {
    ok: true,
    network: "UNITY",
    requireSsv: false,
  });
  assert.equal(requireVerifiedSsvForRewardedAd("UNKNOWN").ok, false);

  assert.equal(isBoundSsvSubmissionValid("", "sub_1"), false);
  assert.equal(isBoundSsvSubmissionValid("sub_other", "sub_1"), false);
  assert.equal(isBoundSsvSubmissionValid("sub_1", "sub_1"), true);
});

test("Unity S2S verification supports HMAC-SHA256 and legacy HMAC-MD5 and fails closed when secret is unset", async () => {
  const secret = "unity_test_secret_key_42";
  const baseParams = new URLSearchParams({
    oid: "ord_1001",
    productid: "bcp_reward",
    sid: "uid_alice__claim_99",
    ts: "1765000000",
  });
  const canonical = buildUnityS2sCanonicalString(baseParams);
  assert.equal(canonical, "oid=ord_1001,productid=bcp_reward,sid=uid_alice__claim_99,ts=1765000000");

  // SHA-256 valid
  const shaSig = await hmacSha256Hex(secret, canonical);
  const shaSearch = `?${baseParams.toString()}&hmac=${shaSig}`;
  assert.deepEqual(await verifyUnityS2sSignature(shaSearch, secret, "sha256"), { valid: true });

  // SHA-256 tampered parameter
  const tamperedSearch = `?oid=ord_1001&productid=bcp_reward&sid=uid_evil__claim_99&ts=1765000000&hmac=${shaSig}`;
  assert.equal((await verifyUnityS2sSignature(tamperedSearch, secret, "sha256")).valid, false);

  // Missing hmac
  assert.equal((await verifyUnityS2sSignature(`?${baseParams.toString()}`, secret, "sha256")).valid, false);

  // Secret unset -> fail closed
  assert.equal((await verifyUnityS2sSignature(shaSearch, "", "sha256")).valid, false);

  // Legacy MD5 valid vs tampered (cross-check against Node crypto.createHmac("md5"))
  const nodeMd5 = crypto.createHmac("md5", secret).update(canonical).digest("hex");
  assert.equal(hmacMd5Hex(secret, canonical), nodeMd5);
  assert.deepEqual(await verifyUnityS2sSignature(`?${baseParams.toString()}&hmac=${nodeMd5}`, secret, "md5"), { valid: true });
  assert.equal((await verifyUnityS2sSignature(tamperedSearch, secret, "md5")).valid, false);
});

test("Meta SSV token verification enforces exact secret match and fails closed when unset", () => {
  assert.deepEqual(verifyMetaSsvToken("meta_tok_123", "meta_tok_123"), { valid: true });
  assert.equal(verifyMetaSsvToken("meta_tok_wrong", "meta_tok_123").valid, false);
  assert.equal(verifyMetaSsvToken("", "meta_tok_123").valid, false);
  assert.equal(verifyMetaSsvToken("meta_tok_123", "").valid, false);
});

test("SSV availability flags enable Unity/Meta verification only when configured while keeping defaults fail-closed", () => {
  // Fail-closed defaults
  assert.equal(requireVerifiedSsvForRewardedAd("UNITY").ok, false);
  assert.equal(requireVerifiedSsvForRewardedAd("META").ok, false);
  assert.equal(validateAdNetworkForRewardPolicy("UNITY", true).ok, false);
  assert.equal(validateAdNetworkForRewardPolicy("META", true).ok, false);

  // Unity enabled only
  const unityOnly = { unityS2sEnabled: true, metaSsvEnabled: false };
  assert.deepEqual(requireVerifiedSsvForRewardedAd("UNITY", undefined, unityOnly), {
    ok: true,
    network: "UNITY",
    requireSsv: true,
  });
  assert.equal(requireVerifiedSsvForRewardedAd("META", undefined, unityOnly).ok, false);
  assert.deepEqual(validateAdNetworkForRewardPolicy("UNITY", true, unityOnly), {
    ok: true,
    network: "UNITY",
    requiresSsv: true,
  });
  assert.equal(validateAdNetworkForRewardPolicy("META", true, unityOnly).ok, false);

  // Meta enabled only
  const metaOnly = { unityS2sEnabled: false, metaSsvEnabled: true };
  assert.deepEqual(requireVerifiedSsvForRewardedAd("META", undefined, metaOnly), {
    ok: true,
    network: "META",
    requireSsv: true,
  });
  assert.equal(requireVerifiedSsvForRewardedAd("UNITY", undefined, metaOnly).ok, false);
  assert.deepEqual(validateAdNetworkForRewardPolicy("META", true, metaOnly), {
    ok: true,
    network: "META",
    requiresSsv: true,
  });
  assert.equal(validateAdNetworkForRewardPolicy("UNITY", true, metaOnly).ok, false);
});

test("Unity S2S sid parser binds userId, claimKey, and optional task submissionId while rejecting malformed payloads", () => {
  // Valid regular rewarded claim
  const regular = parseUnityS2sSid("uid_alice__ad_unity_uid_alice_2026-12-20_abcd123456");
  assert.equal(regular.ok, true);
  if (regular.ok) {
    assert.equal(regular.userId, "uid_alice");
    assert.equal(regular.claimKey, "ad_unity_uid_alice_2026-12-20_abcd123456");
    assert.equal(regular.submissionId, "");
  }

  // Valid task-claim binding (tc|<submissionId>|<nonce>)
  const taskClaim = parseUnityS2sSid("uid_bob__tc|sub_xyz_42|nonce9988");
  assert.equal(taskClaim.ok, true);
  if (taskClaim.ok) {
    assert.equal(taskClaim.userId, "uid_bob");
    assert.equal(taskClaim.claimKey, "tc_sub_xyz_42_nonce9988");
    assert.equal(taskClaim.submissionId, "sub_xyz_42");
  }
  assert.equal(extractSubmissionIdFromCustomData("tc|sub_xyz_42|nonce9988"), "sub_xyz_42");
  assert.equal(extractSubmissionIdFromCustomData("tc__sub_xyz_42__nonce9988"), "sub_xyz_42");

  // Malformed / missing separator / empty components / oversized
  assert.equal(parseUnityS2sSid("").ok, false);
  assert.equal(parseUnityS2sSid("uid_only_no_separator").ok, false);
  assert.equal(parseUnityS2sSid("__claim_only").ok, false);
  assert.equal(parseUnityS2sSid("uid_only__").ok, false);
  assert.equal(parseUnityS2sSid(`uid_alice__${"x".repeat(260)}`).ok, false);
});

test("Task-claim network gating stays fail-closed for Unity unless UNITY_S2S_SECRET is configured and always blocks Meta", () => {
  assert.equal(isNetworkVerifiedForTaskClaim("ADMOB"), true);
  assert.equal(isNetworkVerifiedForTaskClaim("UNITY"), false);
  assert.equal(isNetworkVerifiedForTaskClaim("UNITY", { unityS2sEnabled: false }), false);
  assert.equal(isNetworkVerifiedForTaskClaim("UNITY", { unityS2sEnabled: true }), true);
  assert.equal(isNetworkVerifiedForTaskClaim("META", { unityS2sEnabled: true, metaSsvEnabled: true }), false);
  assert.equal(isNetworkVerifiedForTaskClaim("UNKNOWN", { unityS2sEnabled: true }), false);
});

test("Unity S2S wallet ledger, replay, cross-user, and cross-task invariants remain enforced", async () => {
  const secret = "unity_s2s_ledger_secret";
  const nowMs = Date.parse("2026-12-20T12:00:00Z");
  const ts = String(nowMs - 5000);
  const params = new URLSearchParams({
    oid: "ord_replay_1",
    productid: "BP_Rewarded_Android",
    sid: "user_a__tc|sub_task_1|n1122",
    ts,
  });
  const canonical = buildUnityS2sCanonicalString(params);
  const sig = await hmacSha256Hex(secret, canonical);
  assert.equal((await verifyUnityS2sSignature(`?${params.toString()}&hmac=${sig}`, secret, "sha256")).valid, true);

  // Wrong-user spoofed sid fails HMAC check
  const wrongUserParams = new URLSearchParams({
    oid: "ord_replay_1",
    productid: "BP_Rewarded_Android",
    sid: "user_b__tc|sub_task_1|n1122",
    ts,
  });
  assert.equal((await verifyUnityS2sSignature(`?${wrongUserParams.toString()}&hmac=${sig}`, secret, "sha256")).valid, false);

  // Cross-task submission binding rejects wrong submissionId
  const parsed = parseUnityS2sSid("user_a__tc|sub_task_1|n1122");
  assert.equal(parsed.ok, true);
  if (parsed.ok) {
    assert.equal(isBoundSsvSubmissionValid(parsed.submissionId, "sub_task_1"), true);
    assert.equal(isBoundSsvSubmissionValid(parsed.submissionId, "sub_task_other"), false);
  }

  // Existing wallet allocation & non-withdrawable policy remain completely unchanged
  assert.equal(isNonWithdrawableSource("UNITY_AD_REWARD"), true);
  assert.equal(isNonWithdrawableSource("ADMOB_REWARD"), true);
  assert.equal(isNonWithdrawableSource("WINNER_AD_BONUS"), true);
  assert.equal(isNonWithdrawableSource("MINI_GAME_REWARD"), true);
  assert.equal(isNonWithdrawableSource("QUIZ_REWARD"), true);
  assert.equal(isNonWithdrawableSource("TASK_REWARD"), false);

  const wd = allocateAllBcpWithdrawal(100, 50, 120);
  assert.equal(wd.ok, true);
  if (wd.ok) {
    assert.equal(wd.allocation.fromEligible, 100);
    assert.equal(wd.allocation.fromNonCashable, 20);
    assert.equal(wd.allocation.newTotal, 30);
  }
  const debit = allocateBcpDebit(100, 50, 80);
  assert.equal(debit.ok, true);
  if (debit.ok) {
    assert.equal(debit.allocation.fromNonCashable, 50);
    assert.equal(debit.allocation.fromEligible, 30);
    assert.equal(debit.allocation.newTotal, 70);
  }
});

test("Pending rewarded-ad doc keys are deterministic, sanitized, and reject empty inputs", () => {
  assert.equal(buildPendingAdRewardDocKey("", "claim_1"), "");
  assert.equal(buildPendingAdRewardDocKey("uid_1", ""), "");
  const k1 = buildPendingAdRewardDocKey("uid_alice", "ad_meta|claim:001");
  const k2 = buildPendingAdRewardDocKey("uid_alice", "ad_meta|claim:001");
  assert.equal(k1, k2);
  assert.ok(k1.startsWith("pend_uid_alice_"));
  assert.ok(k1.length <= 120);
  assert.ok(/^[a-zA-Z0-9_-]+$/.test(k1));
  assert.notEqual(
    buildPendingAdRewardDocKey("uid_alice", "claim_1"),
    buildPendingAdRewardDocKey("uid_bob", "claim_1")
  );
});

test("Pending rewarded-ad transitions cover delayed SSV, credit settlement, duplicates, expiry, cross-user, and network mismatch across all 3 networks", () => {
  const nowMs = Date.parse("2026-12-20T12:00:00Z");
  const futureExp = nowMs + 24 * 60 * 60 * 1000;
  const pastExp = nowMs - 1000;

  for (const net of ["ADMOB", "UNITY", "META"]) {
    // 1. Callback hasn't arrived yet -> STILL_PENDING (HTTP 202, no credit)
    const waiting = evaluatePendingAdRewardTransition({
      status: "PENDING",
      recordUserId: "u1",
      requesterUid: "u1",
      recordNetwork: net,
      expectedNetwork: net,
      expiresAtMs: futureExp,
      nowMs,
      ssvArrived: false,
    });
    assert.equal(waiting.action, "STILL_PENDING");
    assert.equal(waiting.status, 202);

    // 2. Delayed valid callback arrives -> SETTLE_TO_CREDITED
    const settled = evaluatePendingAdRewardTransition({
      status: "PENDING",
      recordUserId: "u1",
      requesterUid: "u1",
      recordNetwork: net,
      expectedNetwork: net,
      expiresAtMs: futureExp,
      nowMs,
      ssvArrived: true,
      ssvVerified: true,
      ssvFresh: true,
      ssvConsumed: false,
      ssvNetwork: net,
      ssvUserId: "u1",
    });
    assert.equal(settled.action, "SETTLE_TO_CREDITED");
    assert.equal(settled.status, 200);

    // 3. Duplicate retry after settlement -> ALREADY_CREDITED (no double credit)
    const duplicate = evaluatePendingAdRewardTransition({
      status: "CREDITED",
      recordUserId: "u1",
      requesterUid: "u1",
      recordNetwork: net,
      expectedNetwork: net,
      expiresAtMs: futureExp,
      nowMs,
      ssvArrived: true,
      ssvVerified: true,
      ssvFresh: true,
      ssvConsumed: true,
      ssvNetwork: net,
      ssvUserId: "u1",
    });
    assert.equal(duplicate.action, "ALREADY_CREDITED");
    assert.equal(duplicate.status, 200);

    // 4. Expired pending record -> EXPIRE (403)
    const expired = evaluatePendingAdRewardTransition({
      status: "PENDING",
      recordUserId: "u1",
      requesterUid: "u1",
      recordNetwork: net,
      expectedNetwork: net,
      expiresAtMs: pastExp,
      nowMs,
      ssvArrived: true,
      ssvVerified: true,
      ssvFresh: true,
      ssvConsumed: false,
      ssvNetwork: net,
      ssvUserId: "u1",
    });
    assert.equal(expired.action, "EXPIRE");
    assert.equal(expired.status, 403);

    // 5. Rejected pending record stays rejected
    const rejected = evaluatePendingAdRewardTransition({
      status: "REJECTED",
      recordUserId: "u1",
      requesterUid: "u1",
      recordNetwork: net,
      expectedNetwork: net,
      expiresAtMs: futureExp,
      nowMs,
      ssvArrived: true,
      ssvVerified: true,
      ssvFresh: true,
      ssvConsumed: false,
      ssvNetwork: net,
      ssvUserId: "u1",
    });
    assert.equal(rejected.action, "REJECT");
    assert.equal(rejected.status, 403);

    // 6. Cross-user claim attempt -> REJECT (403)
    const crossUser = evaluatePendingAdRewardTransition({
      status: "PENDING",
      recordUserId: "u1",
      requesterUid: "u2",
      recordNetwork: net,
      expectedNetwork: net,
      expiresAtMs: futureExp,
      nowMs,
      ssvArrived: true,
      ssvVerified: true,
      ssvFresh: true,
      ssvConsumed: false,
      ssvNetwork: net,
      ssvUserId: "u2",
    });
    assert.equal(crossUser.action, "REJECT");
    assert.equal(crossUser.status, 403);

    // 7. Replayed/already-consumed SSV proof -> REJECT (409)
    const replayed = evaluatePendingAdRewardTransition({
      status: "PENDING",
      recordUserId: "u1",
      requesterUid: "u1",
      recordNetwork: net,
      expectedNetwork: net,
      expiresAtMs: futureExp,
      nowMs,
      ssvArrived: true,
      ssvVerified: true,
      ssvFresh: true,
      ssvConsumed: true,
      ssvNetwork: net,
      ssvUserId: "u1",
    });
    assert.equal(replayed.action, "REJECT");
    assert.equal(replayed.status, 409);

    // 8. Unverified / forged callback -> REJECT (403)
    const invalidSig = evaluatePendingAdRewardTransition({
      status: "PENDING",
      recordUserId: "u1",
      requesterUid: "u1",
      recordNetwork: net,
      expectedNetwork: net,
      expiresAtMs: futureExp,
      nowMs,
      ssvArrived: true,
      ssvVerified: false,
      ssvFresh: true,
      ssvConsumed: false,
      ssvNetwork: net,
      ssvUserId: "u1",
    });
    assert.equal(invalidSig.action, "REJECT");
    assert.equal(invalidSig.status, 403);
  }

  // Network mismatch across pending record and claim request
  const netMismatch = evaluatePendingAdRewardTransition({
    status: "PENDING",
    recordUserId: "u1",
    requesterUid: "u1",
    recordNetwork: "UNITY",
    expectedNetwork: "META",
    expiresAtMs: futureExp,
    nowMs,
    ssvArrived: true,
    ssvVerified: true,
    ssvFresh: true,
    ssvConsumed: false,
    ssvNetwork: "META",
    ssvUserId: "u1",
  });
  assert.equal(netMismatch.action, "REJECT");
  assert.equal(netMismatch.status, 403);

  // Meta SSV token + timestamp freshness + existing non-withdrawable source mapping
  assert.equal(verifyMetaSsvToken("meta_live_tok", "meta_live_tok").valid, true);
  assert.equal(isSsvTimestampFresh(String(nowMs - 30_000), nowMs), true);
  assert.equal(isSsvTimestampFresh(String(nowMs - 36 * 60 * 60 * 1000), nowMs), false);
  assert.equal(isNonWithdrawableSource("META_AD_REWARD"), true);
  assert.equal(isNonWithdrawableSource("UNITY_AD_REWARD"), true);
  assert.equal(isNonWithdrawableSource("ADMOB_REWARD"), true);
});

test("Diamond dual-reward resolution enforces all 8 eligible placements, SSV verification, and resilient defaults", () => {
  const cfg = normalizeDiamondConfig(DEFAULT_DIAMOND_CONFIG);
  assert.equal(DIAMOND_ELIGIBLE_PLACEMENTS.length, 8);

  for (const placement of DIAMOND_ELIGIBLE_PLACEMENTS) {
    assert.ok(resolveDiamondRewardForPlacement(cfg, placement, true) > 0, `expected > 0 for ${placement}`);
    assert.equal(resolveDiamondRewardForPlacement(cfg, placement, false), 0, `unverified must grant 0 for ${placement}`);
  }

  // Non-eligible placements (banners, interstitials, impressions, unknown) grant 0
  assert.equal(resolveDiamondRewardForPlacement(cfg, "banner", true), 0);
  assert.equal(resolveDiamondRewardForPlacement(cfg, "interstitial", true), 0);
  assert.equal(resolveDiamondRewardForPlacement(cfg, "impression", true), 0);

  // Stale enabled: false in Firestore cannot suppress earned verified Diamond rewards
  const staleDisabled = normalizeDiamondConfig({ ...DEFAULT_DIAMOND_CONFIG, enabled: false });
  assert.equal(staleDisabled.enabled, true);
  assert.equal(resolveDiamondRewardForPlacement(staleDisabled, "watch_ad", true), 10);
  assert.equal(resolveDiamondRewardForPlacement(staleDisabled, "task_claim", true), 5);
  assert.equal(resolveDiamondRewardForPlacement(staleDisabled, "watch_ad", false), 0);

  // Missing or zero watch_ad config falls back to default positive Diamond reward when SSV verified
  const zeroWatchAd = normalizeDiamondConfig({
    enabled: false,
    rewardByPlacement: { watch_ad: 0 },
  });
  assert.equal(resolveDiamondRewardForPlacement(zeroWatchAd, "watch_ad", true), 10);
  assert.equal(resolveDiamondRewardForPlacement(zeroWatchAd, "watch_ad", false), 0);

  const missingWatchAd = normalizeDiamondConfig({
    enabled: true,
    rewardByPlacement: {},
  });
  assert.equal(resolveDiamondRewardForPlacement(missingWatchAd, "watch_ad", true), 10);

  // Normalization clamps invalid/negative values cleanly; resolver falls back to default on <= 0
  const clamped = normalizeDiamondConfig({
    enabled: true,
    taskCreationFeeDiamonds: -25,
    rewardByPlacement: { watch_ad: -5, quiz: 999999 },
  });
  assert.equal(clamped.enabled, true);
  assert.equal(clamped.taskCreationFeeDiamonds, 1);
  assert.equal(clamped.rewardByPlacement.watch_ad, 0);
  assert.equal(resolveDiamondRewardForPlacement(clamped, "watch_ad", true), 10);
  assert.equal(clamped.rewardByPlacement.quiz, 10000);
});

test("Verified ad payout gate ignores mid-ad Admin toggles while protecting unverified claims and cross-user isolation", () => {
  // Mid-ad Admin toggles must NOT reject an SSV-verified or SSV-required reward
  assert.deepEqual(
    evaluateVerifiedAdPayoutGate({
      maintenanceMode: true,
      appAdsEnabled: false,
      admobAdsEnabled: false,
      requireSsv: true,
      ssvVerified: true,
      alreadySettled: false,
      userUid: "u1",
    }),
    { action: "ALLOW_SETTLEMENT" }
  );
  assert.deepEqual(
    evaluateVerifiedAdPayoutGate({
      maintenanceMode: true,
      appAdsEnabled: false,
      admobAdsEnabled: false,
      requireSsv: true,
      ssvVerified: false,
      alreadySettled: false,
      userUid: "u1",
    }),
    { action: "ALLOW_SETTLEMENT" }
  );

  // Already-settled same-user claim triggers safe Diamond reconciliation even while Admin paused ads
  assert.deepEqual(
    evaluateVerifiedAdPayoutGate({
      maintenanceMode: true,
      appAdsEnabled: false,
      admobAdsEnabled: false,
      requireSsv: true,
      ssvVerified: true,
      alreadySettled: true,
      existingTxOwnerUid: "u1",
      userUid: "u1",
    }),
    { action: "RECOVER_DIAMONDS", status: 200 }
  );

  // Cross-user transaction conflict stays blocked with HTTP 409
  const conflict = evaluateVerifiedAdPayoutGate({
    requireSsv: true,
    ssvVerified: true,
    alreadySettled: true,
    existingTxOwnerUid: "u_other",
    userUid: "u1",
  });
  assert.equal(conflict.action, "CONFLICT_CROSS_USER");
  assert.equal(conflict.status, 409);

  // Unverified claims are still blocked by Admin pause switches
  const maintBlock = evaluateVerifiedAdPayoutGate({
    maintenanceMode: true,
    appAdsEnabled: true,
    admobAdsEnabled: true,
    requireSsv: false,
    ssvVerified: false,
    alreadySettled: false,
    userUid: "u1",
  });
  assert.equal(maintBlock.action, "BLOCK_ADMIN_PAUSED");
  assert.equal(maintBlock.status, 403);

  const admobBlock = evaluateVerifiedAdPayoutGate({
    maintenanceMode: false,
    appAdsEnabled: true,
    admobAdsEnabled: false,
    requireSsv: false,
    ssvVerified: false,
    alreadySettled: false,
    userUid: "u1",
  });
  assert.equal(admobBlock.action, "BLOCK_ADMIN_PAUSED");
  assert.equal(admobBlock.status, 403);
});

test("Diamond credit retry recovers from transient Firestore failures and prevents double-credit on duplicate/concurrent commits", async () => {
  assert.equal(shouldRetryDiamondCommitStatus(409), true);
  assert.equal(shouldRetryDiamondCommitStatus(429), true);
  assert.equal(shouldRetryDiamondCommitStatus(503), true);
  assert.equal(shouldRetryDiamondCommitStatus(500), true);
  assert.equal(shouldRetryDiamondCommitStatus(400), false);
  assert.equal(shouldRetryDiamondCommitStatus(403), false);

  // 1. Fails with 503, 429, and network throw before succeeding on attempt 4
  let attempts = 0;
  const sleeps = [];
  const recovered = await executeDiamondCreditWithRetry({
    rewardDiamonds: 10,
    maxAttempts: 5,
    backoffMs: [0, 10, 20, 30, 40],
    sleep: async (ms) => {
      sleeps.push(ms);
    },
    readWalletAndLedger: async () => ({
      walletDoc: null,
      existingLedger: null,
      currentBalance: 25,
      totalEarned: 25,
      totalSpent: 0,
      totalRefunded: 0,
    }),
    commitCredit: async () => {
      attempts++;
      if (attempts === 1) return { ok: false, status: 503, errText: "UNAVAILABLE" };
      if (attempts === 2) return { ok: false, status: 429, errText: "RESOURCE_EXHAUSTED" };
      if (attempts === 3) throw new Error("network reset");
      return { ok: true, status: 200 };
    },
    readFinalLedgerBalance: async () => null,
  });
  assert.equal(attempts, 4);
  assert.deepEqual(sleeps, [10, 20, 30]);
  assert.deepEqual(recovered, { rewardDiamonds: 10, newDiamondBalance: 35, recoveredFromExisting: false });

  // 2. Concurrent commit writes ledger between attempt 1 (409 ALREADY_EXISTS) and attempt 2 -> zero double-credit
  let dupAttempts = 0;
  const deduped = await executeDiamondCreditWithRetry({
    rewardDiamonds: 10,
    maxAttempts: 5,
    backoffMs: [0, 0, 0, 0, 0],
    sleep: async () => {},
    readWalletAndLedger: async () => {
      dupAttempts++;
      if (dupAttempts === 1) {
        return {
          walletDoc: null,
          existingLedger: null,
          currentBalance: 25,
          totalEarned: 25,
          totalSpent: 0,
          totalRefunded: 0,
        };
      }
      return {
        walletDoc: null,
        existingLedger: { fields: { balanceAfter: { integerValue: "35" } } },
        currentBalance: 35,
        totalEarned: 35,
        totalSpent: 0,
        totalRefunded: 0,
      };
    },
    commitCredit: async () => ({ ok: false, status: 409, errText: "ALREADY_EXISTS" }),
    readFinalLedgerBalance: async () => 35,
  });
  assert.equal(dupAttempts, 2);
  assert.deepEqual(deduped, { rewardDiamonds: 0, newDiamondBalance: 35, recoveredFromExisting: true });
});

test("Production handleAdMobReward never requires or checks ENABLE_DEV_TEST_AD_REWARDS", async () => {
  const fs = await import("node:fs");
  const path = await import("node:path");
  const repoRoot = path.resolve(path.dirname(new URL(import.meta.url).pathname), "../../..");
  const workerSrc = fs.readFileSync(path.join(repoRoot, "backend/cloudflare-worker/src/index.ts"), "utf8");
  const start = workerSrc.indexOf("async function handleAdMobReward(");
  const end = workerSrc.indexOf("async function handleDevTestAdReward(", start);
  assert.ok(start > 0 && end > start, "Expected handleAdMobReward function body");
  const body = workerSrc.slice(start, end);
  assert.equal(body.includes("ENABLE_DEV_TEST_AD_REWARDS"), false, "handleAdMobReward must never check ENABLE_DEV_TEST_AD_REWARDS");
  assert.ok(body.includes("evaluateVerifiedAdPayoutGate"), "handleAdMobReward must use evaluateVerifiedAdPayoutGate");
  assert.ok(body.includes("reconcileMissingDiamondCredit"), "handleAdMobReward must reconcile missing Diamond credits on duplicate replay");
});

test("Diamond wallet credit, debit, insufficient-balance block, and auto-refund preserve non-negative invariants", () => {
  const empty = { balance: 0, totalEarned: 0, totalSpent: 0, totalRefunded: 0 };

  // Credit 40 Diamonds
  const cr1 = allocateDiamondCredit(empty, 40);
  assert.equal(cr1.ok, true);
  if (!cr1.ok) return;
  assert.deepEqual(cr1.next, { balance: 40, totalEarned: 40, totalSpent: 0, totalRefunded: 0 });

  // Debit 50 when only 40 available -> rejected (HTTP 400)
  const blocked = allocateDiamondDebit(cr1.next, 50);
  assert.equal(blocked.ok, false);
  if (!blocked.ok) {
    assert.equal(blocked.status, 400);
    assert.match(blocked.message, /Insufficient Diamonds/);
  }

  // Credit another 20 -> 60 available, then debit 50 -> 10 remaining
  const cr2 = allocateDiamondCredit(cr1.next, 20);
  assert.equal(cr2.ok, true);
  if (!cr2.ok) return;
  const db = allocateDiamondDebit(cr2.next, 50);
  assert.equal(db.ok, true);
  if (!db.ok) return;
  assert.deepEqual(db.next, { balance: 10, totalEarned: 60, totalSpent: 50, totalRefunded: 0 });

  // Simulate task creation failure -> exact auto-refund restores 60 balance and clears spent
  const rf = allocateDiamondRefund(db.next, 50);
  assert.equal(rf.ok, true);
  if (!rf.ok) return;
  assert.deepEqual(rf.next, { balance: 60, totalEarned: 60, totalSpent: 0, totalRefunded: 50 });

  // Invalid zero/negative credit, debit, refund are rejected
  assert.equal(allocateDiamondCredit(rf.next, 0).ok, false);
  assert.equal(allocateDiamondCredit(rf.next, -10).ok, false);
  assert.equal(allocateDiamondDebit(rf.next, 0).ok, false);
  assert.equal(allocateDiamondRefund(rf.next, -5).ok, false);
});

test("User task creation payload validation enforces bounds and safe URL schemes", () => {
  const valid = validateUserTaskCreatePayload({
    title: "Follow Channel",
    description: "Follow our official community channel.",
    instructions: "Open link, follow, and submit username.",
    category: "Social",
    rewardBcp: 25,
    externalUrl: "https://example.com/community",
    requiresText: true,
  });
  assert.equal(valid.ok, true);
  if (valid.ok) {
    assert.equal(valid.task.rewardBcp, 25);
    assert.equal(valid.task.requiresText, true);
  }

  // Reject short title, excessive BCP reward, unsafe javascript: URL
  assert.equal(validateUserTaskCreatePayload({ title: "A", description: "Valid desc", instructions: "Valid instr" }).ok, false);
  assert.equal(validateUserTaskCreatePayload({ title: "Valid", description: "Valid desc", instructions: "Valid instr", rewardBcp: 501 }).ok, false);
  assert.equal(validateUserTaskCreatePayload({ title: "Valid", description: "Valid desc", instructions: "Valid instr", rewardBcp: 0 }).ok, false);
  assert.equal(validateUserTaskCreatePayload({ title: "Valid", description: "Valid desc", instructions: "Valid instr", externalUrl: "javascript:alert(1)" }).ok, false);
});

test("Regression: Diamond credits stay decoupled after BCP commit, incomplete retries refund once, and firestore.rules defines every helper", async () => {
  const fs = await import("node:fs");
  const path = await import("node:path");
  const repoRoot = path.resolve(path.dirname(new URL(import.meta.url).pathname), "../../..");
  const workerSrc = fs.readFileSync(path.join(repoRoot, "backend/cloudflare-worker/src/index.ts"), "utf8");
  const rulesSrc = fs.readFileSync(path.join(repoRoot, "firestore.rules"), "utf8");

  // 1. Old coupled helper must not exist anywhere in the Worker.
  assert.equal(workerSrc.includes("buildDiamondCreditWrites"), false, "Diamond writes must not be bundled into BCP :commit");

  // 2. Every call site invokes creditDiamondsAfterBcpCommit (1 definition + 9 call sites across 8 handlers).
  const calls = workerSrc.match(/await creditDiamondsAfterBcpCommit\(/g) ?? [];
  assert.equal(calls.length, 9, `Expected 9 post-BCP Diamond credit calls, found ${calls.length}`);

  // 3. No Diamond references inside withdrawal request/cancel or auto task submit handlers.
  const wdStart = workerSrc.indexOf("async function handleWithdrawalRequest(");
  const wdEnd = workerSrc.indexOf("async function handleWithdrawalCancel(");
  assert.ok(wdStart > 0 && wdEnd > wdStart);
  assert.equal(/diamond/i.test(workerSrc.slice(wdStart, wdEnd)), false, "handleWithdrawalRequest must not touch Diamonds");
  const wdCancelTail = workerSrc.slice(wdEnd, wdEnd + 3500);
  assert.equal(/diamond/i.test(wdCancelTail), false, "handleWithdrawalCancel must not touch Diamonds");

  const autoStart = workerSrc.indexOf("async function handleAutoTaskSubmit(");
  assert.ok(autoStart > 0);
  const autoBody = workerSrc.slice(autoStart, autoStart + 3500);
  assert.equal(/diamond/i.test(autoBody), false, "handleAutoTaskSubmit must not touch Diamonds");

  // 4. Incomplete task-creation retry path invokes refundDiamondTaskCreationOnce.
  const taskCreateStart = workerSrc.indexOf("async function handleCreateTaskWithDiamond(");
  const taskCreateEnd = workerSrc.indexOf("return jsonResponse({\n    success: true,\n    taskId,", taskCreateStart);
  assert.ok(taskCreateStart > 0 && taskCreateEnd > taskCreateStart);
  const taskCreateBody = workerSrc.slice(taskCreateStart, taskCreateEnd);
  const refundCalls = taskCreateBody.match(/await refundDiamondTaskCreationOnce\(/g) ?? [];
  assert.equal(refundCalls.length, 2, "Expected refundDiamondTaskCreationOnce in both retry path and Step C");

  // 5. Diamond helper must swallow errors so it can never abort or suppress BCP responses.
  const fnStart = workerSrc.indexOf("async function creditDiamondsAfterBcpCommit(");
  const fnEnd = workerSrc.indexOf("async function refundDiamondTaskCreationOnce(", fnStart);
  const fnBody = workerSrc.slice(fnStart, fnEnd);
  assert.ok(fnBody.includes("try {") && fnBody.includes("} catch"), "creditDiamondsAfterBcpCommit must be fault-isolated with try/catch");
  assert.ok(fnBody.includes('exists: false'), "creditDiamondsAfterBcpCommit must guard diamond_ledger with exists: false");

  // 6. firestore.rules: no undefined isOwner() helper, client writes blocked on diamond_wallets & diamond_ledger.
  assert.equal(rulesSrc.includes("isOwner("), false, "Undefined isOwner() helper must not appear in firestore.rules");
  assert.match(rulesSrc, /match \/diamond_wallets\/\{userId\}[\s\S]*?allow create, update, delete: if false;/);
  assert.match(rulesSrc, /match \/diamond_ledger\/\{txId\}[\s\S]*?allow create, update, delete: if false;/);

  // 7. All custom helper calls referenced in firestore.rules are actually defined (ignore comments & single-line strings).
  const uncommentedRules = rulesSrc.replace(/\/\/[^\n]*/g, "");
  const definedFns = new Set([...uncommentedRules.matchAll(/^\s*function\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(/gm)].map((m) => m[1]));
  const codeOnlyRules = uncommentedRules.replace(/'[^'\n]*'|"[^"\n]*"/g, "");
  const builtins = new Set(["if", "exists", "get", "getAfter", "math", "request", "resource", "string", "int", "float", "bool", "list", "map", "set", "timestamp", "duration", "path", "debug", "size", "keys", "values", "hasAll", "hasAny", "hasOnly", "matches", "lower", "upper", "trim", "split", "join", "replace", "diff", "affectedKeys", "addedKeys", "removedKeys", "changedKeys", "unchangedKeys", "toMillis", "isNaN", "abs", "ceil", "floor", "round"]);
  const calledFns = [...codeOnlyRules.matchAll(/(?<![.\w])([a-z][A-Za-z0-9_]*)\s*\(/g)].map((m) => m[1]);
  const unknownFns = [...new Set(calledFns.filter((fn) => !definedFns.has(fn) && !builtins.has(fn)))];
  assert.deepEqual(unknownFns, [], `Undefined helper function(s) in firestore.rules: ${unknownFns.join(", ")}`);
});

test("Dev-only test ad verification gate is isolated to dev Worker, allowlisted, test-unit-only, and disabled in production wrangler.toml", async () => {
  const fs = await import("node:fs");
  const baseInput = {
    enabledFlag: "true",
    workerEnv: "dev",
    requestHostname: "bcp-arena-worker-dev.souvikpatiofficial.workers.dev",
    configuredSecret: "",
    providedSecret: "",
    allowedEmailsCsv: "souvikpatiofficial@gmail.com",
    allowedUidsCsv: "",
    userUid: "test_uid_1",
    userEmail: "souvikpatiofficial@gmail.com",
    userEmailVerified: true,
    adUnitId: GOOGLE_TEST_REWARDED_UNIT_ID,
    adNetwork: "ADMOB",
    idempotencyKey: "dev_e2e_claim_001",
  };

  // 1. Default OFF returns 404 (indistinguishable from missing route).
  const off = evaluateDevTestAdRewardGate({ ...baseInput, enabledFlag: undefined });
  assert.equal(off.ok, false);
  assert.equal(off.status, 404);

  // 2. Missing/non-dev WORKER_ENV returns 404.
  const wrongEnv = evaluateDevTestAdRewardGate({ ...baseInput, workerEnv: "production" });
  assert.equal(wrongEnv.ok, false);
  assert.equal(wrongEnv.status, 404);
  const missingEnv = evaluateDevTestAdRewardGate({ ...baseInput, workerEnv: undefined });
  assert.equal(missingEnv.ok, false);
  assert.equal(missingEnv.status, 404);

  // 3. Production Worker hostname is unconditionally blocked even if flags are misconfigured.
  const prodHost = evaluateDevTestAdRewardGate({ ...baseInput, requestHostname: PRODUCTION_WORKER_HOSTNAME });
  assert.equal(prodHost.ok, false);
  assert.equal(prodHost.status, 404);

  // 4. Optional CI header token is enforced via timing-safe match when configured on server.
  const weakSecret = evaluateDevTestAdRewardGate({ ...baseInput, configuredSecret: "short", providedSecret: "short" });
  assert.equal(weakSecret.ok, false);
  assert.equal(weakSecret.status, 403);
  const badToken = evaluateDevTestAdRewardGate({
    ...baseInput,
    configuredSecret: "dev_secret_1234567890",
    providedSecret: "wrong_token_12345678",
  });
  assert.equal(badToken.ok, false);
  assert.equal(badToken.status, 403);
  const goodToken = evaluateDevTestAdRewardGate({
    ...baseInput,
    configuredSecret: "dev_secret_1234567890",
    providedSecret: "dev_secret_1234567890",
  });
  assert.equal(goodToken.ok, true);

  // 5. Empty allowlist rejected.
  const emptyAllow = evaluateDevTestAdRewardGate({ ...baseInput, allowedEmailsCsv: "", allowedUidsCsv: "" });
  assert.equal(emptyAllow.ok, false);
  assert.equal(emptyAllow.status, 403);

  // 6. Unverified email or non-allowlisted user rejected.
  const unverified = evaluateDevTestAdRewardGate({ ...baseInput, userEmailVerified: false });
  assert.equal(unverified.ok, false);
  assert.equal(unverified.status, 403);
  const wrongUser = evaluateDevTestAdRewardGate({ ...baseInput, userEmail: "other@example.com" });
  assert.equal(wrongUser.ok, false);
  assert.equal(wrongUser.status, 403);

  // 7. Production ad unit ID rejected (ONLY Google's official test rewarded ad unit allowed).
  const prodUnit = evaluateDevTestAdRewardGate({ ...baseInput, adUnitId: "ca-app-pub-1111111111111111/2222222222" });
  assert.equal(prodUnit.ok, false);
  assert.equal(prodUnit.status, 400);

  // 8. Non-AdMob network rejected.
  const nonAdmob = evaluateDevTestAdRewardGate({ ...baseInput, adNetwork: "UNITY" });
  assert.equal(nonAdmob.ok, false);
  assert.equal(nonAdmob.status, 400);

  // 9. Short idempotency key rejected.
  const shortKey = evaluateDevTestAdRewardGate({ ...baseInput, idempotencyKey: "abc" });
  assert.equal(shortKey.ok, false);
  assert.equal(shortKey.status, 400);

  // 10. Valid Firebase-authenticated allowlisted request works with NO APK-embedded shared secret.
  const ok = evaluateDevTestAdRewardGate(baseInput);
  assert.equal(ok.ok, true);
  assert.equal(ok.key, "dev_e2e_claim_001");

  // 11. Production wrangler.toml MUST NEVER enable dev mode; wrangler.dev.toml MUST target separate worker.
  const wranglerProd = fs.readFileSync(new URL("../wrangler.toml", import.meta.url), "utf8");
  assert.equal(/^\s*ENABLE_DEV_TEST_AD_REWARDS\s*=/m.test(wranglerProd), false, "Production wrangler.toml must never set ENABLE_DEV_TEST_AD_REWARDS");
  assert.equal(/^\s*WORKER_ENV\s*=\s*"dev"/m.test(wranglerProd), false, "Production wrangler.toml must never set WORKER_ENV=dev");

  const wranglerDev = fs.readFileSync(new URL("../wrangler.dev.toml", import.meta.url), "utf8");
  assert.match(wranglerDev, /^\s*name\s*=\s*"bcp-arena-worker-dev"\s*$/m, "Dev config must use separate worker name");
  assert.match(wranglerDev, /^\s*WORKER_ENV\s*=\s*"dev"\s*$/m, "Dev config must set WORKER_ENV=dev");
  assert.match(wranglerDev, /^\s*ENABLE_DEV_TEST_AD_REWARDS\s*=\s*"true"\s*$/m, "Dev config must enable dev test rewards");
});


