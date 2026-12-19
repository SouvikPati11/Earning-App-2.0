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



