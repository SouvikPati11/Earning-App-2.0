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
  validateUserTaskCreatePayload,
  validateCompliantTaskContent,
  extractYouTubeVideoId,
  calculateBcpToDiamondConversion,
  calculateTaskBudgetLock,
  allocateDiamondBudgetLock,
  calculateUnusedTaskBudget,
  computeChampionPeriodKey,
  evaluateChampionEligibility,
  validateFixedWithdrawalAmountSelection,
  computeEligibilityWindowStartMs,
  evaluateWithdrawalCriteria,
  canAdminRolePerform,
  FirestoreQueryError,
  buildFirestoreQueryFailureError,
  buildDiamondWalletWrite,
  buildChampionClaimId,
  buildLegacyChampionClaimId,
  filterActiveChampionsForUser,
  evaluateTaskEligibilityForClaim,
  isEligibleVerifiedTaskRewardTx,
  DEFAULT_TASK_CATEGORIES,
  normalizeTaskCategories,
  resolveTaskCategoryConfig,
  isYouTubeViewsCategory,
  evaluateAdminSubmissionReviewTransition,
  isExcludedFromWithdrawalEligibilitySource,
  isEligibleWithdrawalEarningTx,
  ELIGIBLE_WITHDRAWAL_EARNING_SOURCES,
  resolveQuizRewardRule,
  sanitizePublicPhotoUrl,
  sanitizePublicDisplayName,
  paginateLeaderboardEntries,
  buildHighBcpLeaderboard,
  buildMostReferLeaderboard,
  buildTodayEarningLeaderboard,
  aggregateEligibleBcpEarnings,
  buildAdminUserEarningsList,
  YOUTUBE_WATCH_HEARTBEAT_MAX_MS,
  advanceYouTubeWatchSession,
  evaluateYouTubeWatchCompletion,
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

test("Ad network reward policy gate allows AdMob SSV and Unity/Meta CLIENT_CALLBACK for withdrawable rewards", () => {
  const admobCash = validateAdNetworkForRewardPolicy("ADMOB", true);
  assert.equal(admobCash.ok, true);
  if (admobCash.ok) {
    assert.equal(admobCash.requiresSsv, true);
  }
  const unityCash = validateAdNetworkForRewardPolicy("UNITY", true);
  assert.deepEqual(unityCash, { ok: true, network: "UNITY", requiresSsv: false });

  const metaCash = validateAdNetworkForRewardPolicy("META", true);
  assert.deepEqual(metaCash, { ok: true, network: "META", requiresSsv: false });

  const unityNonCash = validateAdNetworkForRewardPolicy("UNITY", false);
  assert.equal(unityNonCash.ok, true);
  if (unityNonCash.ok) assert.equal(unityNonCash.requiresSsv, false);

  const invalidNet = validateAdNetworkForRewardPolicy("UNKNOWN_NET", false);
  assert.equal(invalidNet.ok, false);
  if (!invalidNet.ok) assert.equal(invalidNet.status, 400);

  // Callback-mode BCP stored in nonCashableBalance is fully included in All-BCP withdrawable balance
  const pureCallbackWd = allocateAllBcpWithdrawal(0, 500, 500);
  assert.deepEqual(pureCallbackWd, {
    ok: true,
    allocation: {
      fromEligible: 0,
      fromNonCashable: 500,
      newEligible: 0,
      newNonCashable: 0,
      newTotal: 0,
    },
  });
  const mixedWd = allocateAllBcpWithdrawal(200, 300, 450);
  assert.deepEqual(mixedWd, {
    ok: true,
    allocation: {
      fromEligible: 200,
      fromNonCashable: 250,
      newEligible: 0,
      newNonCashable: 50,
      newTotal: 50,
    },
  });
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

test("Rewarded ad SSV gate keeps AdMob SSV mandatory while allowing Unity/Meta callback mode without secrets", () => {
  assert.deepEqual(requireVerifiedSsvForRewardedAd("ADMOB"), {
    ok: true,
    network: "ADMOB",
    requireSsv: true,
  });
  assert.deepEqual(requireVerifiedSsvForRewardedAd("UNITY"), {
    ok: true,
    network: "UNITY",
    requireSsv: false,
  });
  assert.deepEqual(requireVerifiedSsvForRewardedAd("META"), {
    ok: true,
    network: "META",
    requireSsv: false,
  });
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

test("SSV availability flags upgrade Unity/Meta to SSV when configured while allowing CLIENT_CALLBACK withdrawals without secrets", () => {
  // Without secrets: rewarded ads run in CLIENT_CALLBACK mode and remain eligible for withdrawal
  assert.deepEqual(requireVerifiedSsvForRewardedAd("UNITY"), {
    ok: true,
    network: "UNITY",
    requireSsv: false,
  });
  assert.deepEqual(requireVerifiedSsvForRewardedAd("META"), {
    ok: true,
    network: "META",
    requireSsv: false,
  });
  assert.deepEqual(validateAdNetworkForRewardPolicy("UNITY", true), {
    ok: true,
    network: "UNITY",
    requiresSsv: false,
  });
  assert.deepEqual(validateAdNetworkForRewardPolicy("META", true), {
    ok: true,
    network: "META",
    requiresSsv: false,
  });

  // Unity enabled only
  const unityOnly = { unityS2sEnabled: true, metaSsvEnabled: false };
  assert.deepEqual(requireVerifiedSsvForRewardedAd("UNITY", undefined, unityOnly), {
    ok: true,
    network: "UNITY",
    requireSsv: true,
  });
  assert.deepEqual(requireVerifiedSsvForRewardedAd("META", undefined, unityOnly), {
    ok: true,
    network: "META",
    requireSsv: false,
  });
  assert.deepEqual(validateAdNetworkForRewardPolicy("UNITY", true, unityOnly), {
    ok: true,
    network: "UNITY",
    requiresSsv: true,
  });
  assert.deepEqual(validateAdNetworkForRewardPolicy("META", true, unityOnly), {
    ok: true,
    network: "META",
    requiresSsv: false,
  });

  // Meta enabled only
  const metaOnly = { unityS2sEnabled: false, metaSsvEnabled: true };
  assert.deepEqual(requireVerifiedSsvForRewardedAd("META", undefined, metaOnly), {
    ok: true,
    network: "META",
    requireSsv: true,
  });
  assert.deepEqual(requireVerifiedSsvForRewardedAd("UNITY", undefined, metaOnly), {
    ok: true,
    network: "UNITY",
    requireSsv: false,
  });
  assert.deepEqual(validateAdNetworkForRewardPolicy("META", true, metaOnly), {
    ok: true,
    network: "META",
    requiresSsv: true,
  });
  assert.deepEqual(validateAdNetworkForRewardPolicy("UNITY", true, metaOnly), {
    ok: true,
    network: "UNITY",
    requiresSsv: false,
  });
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
    assert.equal(resolveDiamondRewardForPlacement(cfg, placement, false), 0, `unverified must grant 0 by default for ${placement}`);
    assert.ok(
      resolveDiamondRewardForPlacement(cfg, placement, false, true) > 0,
      `accepted client callback completion should grant diamonds for ${placement}`
    );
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

test("Production handleAdMobReward uses evaluateVerifiedAdPayoutGate and reconciles missing Diamond credits", async () => {
  const fs = await import("node:fs");
  const path = await import("node:path");
  const repoRoot = path.resolve(path.dirname(new URL(import.meta.url).pathname), "../../..");
  const workerSrc = fs.readFileSync(path.join(repoRoot, "backend/cloudflare-worker/src/index.ts"), "utf8");
  const start = workerSrc.indexOf("async function handleAdMobReward(");
  const end = workerSrc.indexOf("async function handleMiniGameReward(", start);
  assert.ok(start > 0 && end > start, "Expected handleAdMobReward function body");
  const body = workerSrc.slice(start, end);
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

test("User task creation payload validation enforces bounds, rejects non-admin rewardBcp, and enforces safe URL schemes", () => {
  // Non-admin creator payload omitting rewardBcp derives reward from Admin/server default
  const valid = validateUserTaskCreatePayload(
    {
      title: "Follow Channel",
      description: "Follow our official community channel.",
      instructions: "Open link, follow, and submit username.",
      category: "Social",
      externalUrl: "https://example.com/community",
      requiresText: true,
    },
    { serverRewardBcp: 25 }
  );
  assert.equal(valid.ok, true);
  if (valid.ok) {
    assert.equal(valid.task.rewardBcp, 25);
    assert.equal(valid.task.requiresText, true);
  }

  // Non-admin creators MUST be rejected (HTTP 403) if they supply rewardBcp
  const unauthorizedReward = validateUserTaskCreatePayload(
    {
      title: "Follow Channel",
      description: "Follow our official community channel.",
      instructions: "Open link, follow, and submit username.",
      category: "Social",
      rewardBcp: 25,
    },
    { serverRewardBcp: 20 }
  );
  assert.equal(unauthorizedReward.ok, false);
  if (!unauthorizedReward.ok) {
    assert.equal(unauthorizedReward.status, 403);
  }

  // Admin override remains bounded (1..500)
  const adminValid = validateUserTaskCreatePayload(
    { title: "Valid", description: "Valid desc", instructions: "Valid instr", rewardBcp: 50 },
    { allowAdminRewardOverride: true }
  );
  assert.equal(adminValid.ok, true);
  assert.equal(validateUserTaskCreatePayload({ title: "Valid", description: "Valid desc", instructions: "Valid instr", rewardBcp: 501 }, { allowAdminRewardOverride: true }).ok, false);
  assert.equal(validateUserTaskCreatePayload({ title: "Valid", description: "Valid desc", instructions: "Valid instr", rewardBcp: 0 }, { allowAdminRewardOverride: true }).ok, false);

  // Reject short title and unsafe javascript: URL
  assert.equal(validateUserTaskCreatePayload({ title: "A", description: "Valid desc", instructions: "Valid instr" }).ok, false);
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

test("BCP Arena Redesign: one-way BCP->Diamond conversion enforces rate, bounds, pause state, and blocks reverse route", async () => {
  const cfg = normalizeDiamondConfig({
    conversionEnabled: true,
    conversionRateDiamondsPerBcp: 2.5,
    minConversionBcp: 10,
    maxConversionBcp: 500,
  });
  const ok = calculateBcpToDiamondConversion(20, cfg);
  assert.equal(ok.ok, true);
  assert.equal(ok.amountBcp, 20);
  assert.equal(ok.diamondsCredited, 50);

  assert.equal(calculateBcpToDiamondConversion(5, cfg).ok, false);
  assert.equal(calculateBcpToDiamondConversion(600, cfg).ok, false);
  assert.equal(calculateBcpToDiamondConversion(12.5, cfg).ok, false);
  assert.equal(calculateBcpToDiamondConversion(20, { ...cfg, conversionEnabled: false }).ok, false);

  const fs = await import("node:fs");
  const path = await import("node:path");
  const repoRoot = path.resolve(path.dirname(new URL(import.meta.url).pathname), "../../..");
  const workerSrc = fs.readFileSync(path.join(repoRoot, "backend/cloudflare-worker/src/index.ts"), "utf8");
  assert.ok(workerSrc.includes('case "POST /api/currency/convert-diamond-to-bcp":'));
  assert.ok(workerSrc.includes("Diamonds are non-withdrawable and can never be converted into BCP."));
});

test("BCP Arena Redesign: task compliance filter blocks fake engagement and YouTube parser handles official formats", () => {
  assert.equal(validateCompliantTaskContent({ title: "Read & summarize article", description: "Educational summary", instructions: "Write 3 key takeaways" }).ok, true);
  assert.equal(validateCompliantTaskContent({ title: "Buy fake followers", description: "Grow channel", instructions: "Send screenshot" }).ok, false);
  assert.equal(validateCompliantTaskContent({ title: "Sub4Sub group", description: "Exchange subs", instructions: "Subscribe and like" }).ok, false);
  assert.equal(validateCompliantTaskContent({ title: "Boost artificial views", description: "Help video", instructions: "Watch to earn view" }).ok, false);

  assert.equal(extractYouTubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"), "dQw4w9WgXcQ");
  assert.equal(extractYouTubeVideoId("https://youtu.be/dQw4w9WgXcQ?t=10"), "dQw4w9WgXcQ");
  assert.equal(extractYouTubeVideoId("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ"), "dQw4w9WgXcQ");
  assert.equal(extractYouTubeVideoId("https://evil.example.com/watch?v=dQw4w9WgXcQ"), "");
  assert.equal(extractYouTubeVideoId("javascript:alert(1)"), "");

  const ytOk = validateUserTaskCreatePayload(
    {
      title: "Review tutorial pacing",
      description: "Share constructive feedback on this coding tutorial",
      instructions: "Write 2 suggestions about clarity",
      category: "YouTube Video",
      requiredParticipants: 10,
      diamondCostPerParticipant: 5,
      externalUrl: "https://youtu.be/dQw4w9WgXcQ",
      isYoutubeTask: true,
    },
    { serverRewardBcp: 15 }
  );
  assert.equal(ytOk.ok, true);
  assert.equal(ytOk.task.rewardBcp, 15);
  assert.equal(ytOk.task.youtubeVideoId, "dQw4w9WgXcQ");
  assert.equal(ytOk.task.category, "YouTube Video");

  const ytBad = validateUserTaskCreatePayload({
    title: "Review tutorial",
    description: "Feedback task",
    instructions: "Write notes",
    category: "YouTube Video",
    externalUrl: "https://example.com/not-youtube",
    isYoutubeTask: true,
  });
  assert.equal(ytBad.ok, false);
});

test("BCP Arena Redesign: task marketplace Diamond budget lock, proportional settlement, and unused refund math", () => {
  const budget = calculateTaskBudgetLock({
    requiredParticipants: 10,
    diamondCostPerParticipant: 12,
    legacyFlatFeeDiamonds: 50,
  });
  assert.equal(budget.totalBudgetLocked, 120);
  assert.equal(budget.costPerParticipant, 12);

  const lock = allocateDiamondBudgetLock({ balance: 150, lockedBalance: 20, totalEarned: 200, totalSpent: 50, totalRefunded: 0 }, 120);
  assert.equal(lock.ok, true);
  assert.equal(lock.next.balance, 30);
  assert.equal(lock.next.lockedBalance, 140);
  assert.equal(lock.next.totalSpent, 170);

  const failLock = allocateDiamondBudgetLock({ balance: 50 }, 120);
  assert.equal(failLock.ok, false);

  assert.equal(calculateUnusedTaskBudget({ diamondBudgetLocked: 120, diamondBudgetSettled: 36, diamondBudgetRefunded: 0 }), 84);
  assert.equal(calculateUnusedTaskBudget({ diamondBudgetLocked: 120, diamondBudgetSettled: 120, diamondBudgetRefunded: 0 }), 0);
  assert.equal(calculateUnusedTaskBudget({ diamondBudgetLocked: 120, diamondBudgetSettled: 50, diamondBudgetRefunded: 80 }), 0);
});

test("BCP Arena Redesign: Champion milestone eligibility, date window, and claim frequency period keys", () => {
  const nowMs = Date.parse("2026-12-24T12:00:00.000Z");
  assert.equal(computeChampionPeriodKey("ONCE", nowMs), "once");
  assert.equal(computeChampionPeriodKey("DAILY", nowMs), "2026-12-24");
  assert.equal(computeChampionPeriodKey("MONTHLY", nowMs), "2026-12");

  const champ = {
    id: "winter_champ",
    name: "Winter Champion",
    description: "Complete tasks and hold Diamonds",
    imageUrl: "",
    requiredTaskBcp: 100,
    requiredDiamonds: 50,
    bonusBcp: 25,
    startAtMillis: nowMs - 86_400_000,
    endAtMillis: nowMs + 86_400_000,
    active: true,
    claimFrequency: "DAILY",
    eligibilityRuleNote: "Verified tasks only",
  };
  assert.equal(
    evaluateChampionEligibility({ champion: champ, nowMs, eligibleTaskBcpEarned: 120, heldDiamonds: 60, alreadyClaimedInPeriod: false }).eligible,
    true
  );
  assert.equal(
    evaluateChampionEligibility({ champion: champ, nowMs, eligibleTaskBcpEarned: 80, heldDiamonds: 60, alreadyClaimedInPeriod: false }).eligible,
    false
  );
  assert.equal(
    evaluateChampionEligibility({ champion: champ, nowMs, eligibleTaskBcpEarned: 120, heldDiamonds: 40, alreadyClaimedInPeriod: false }).eligible,
    false
  );
  assert.equal(
    evaluateChampionEligibility({ champion: champ, nowMs, eligibleTaskBcpEarned: 120, heldDiamonds: 60, alreadyClaimedInPeriod: true }).eligible,
    false
  );
  assert.equal(
    evaluateChampionEligibility({ champion: { ...champ, active: false }, nowMs, eligibleTaskBcpEarned: 200, heldDiamonds: 200, alreadyClaimedInPeriod: false }).eligible,
    false
  );
});

test("BCP Arena Redesign: fixed withdrawal amount boxes, period window math, platform budget & Admin RBAC", () => {
  const boxes = [
    { id: "b5", amountBcp: 5, enabled: true, label: "5 BCP" },
    { id: "b100", amountBcp: 100, enabled: true, label: "100 BCP" },
    { id: "b500", amountBcp: 500, enabled: false, label: "500 BCP" },
  ];
  assert.equal(validateFixedWithdrawalAmountSelection(100, boxes, true).ok, true);
  assert.equal(validateFixedWithdrawalAmountSelection(50, boxes, true).ok, false);
  assert.equal(validateFixedWithdrawalAmountSelection(500, boxes, true).ok, false);
  // Fixed withdrawal boxes are always enforced regardless of legacy requireFixedSelection flag
  assert.equal(validateFixedWithdrawalAmountSelection(50, boxes, false).ok, false);

  const nowMs = Date.parse("2026-12-24T15:30:00.000Z");
  assert.equal(computeEligibilityWindowStartMs("DAILY", nowMs), Date.parse("2026-12-24T00:00:00.000Z"));
  assert.equal(computeEligibilityWindowStartMs("LAST_7_DAYS", nowMs), Date.parse("2026-12-18T00:00:00.000Z"));
  assert.equal(computeEligibilityWindowStartMs("LIFETIME", nowMs), 0);

  const rules = {
    enabled: true,
    requiredTaskBcp: 50,
    requiredDiamondsEarned: 20,
    periodMode: "DAILY",
    manualAdminApprovalRequired: true,
    allowLegacyBalanceOnly: false,
  };
  assert.equal(
    evaluateWithdrawalCriteria({ rules, taskBcpEarnedInPeriod: 50, bonusEarnedInPeriod: 20, platformBudgetRemainingBcp: 500, requestedAmountBcp: 100 }).eligible,
    true
  );
  assert.equal(
    evaluateWithdrawalCriteria({ rules, taskBcpEarnedInPeriod: 49, bonusEarnedInPeriod: 20, platformBudgetRemainingBcp: 500, requestedAmountBcp: 100 }).eligible,
    false
  );
  assert.equal(
    evaluateWithdrawalCriteria({ rules, taskBcpEarnedInPeriod: 50, bonusEarnedInPeriod: 20, platformBudgetRemainingBcp: 50, requestedAmountBcp: 100 }).eligible,
    false
  );

  // Admin RBAC matrix
  assert.equal(canAdminRolePerform("SUPER_ADMIN", "RBAC"), true);
  assert.equal(canAdminRolePerform("SUPER_ADMIN", "WITHDRAW_PAYOUTS"), true);
  assert.equal(canAdminRolePerform("MODERATOR", "TASKS"), true);
  assert.equal(canAdminRolePerform("MODERATOR", "YOUTUBE"), true);
  assert.equal(canAdminRolePerform("MODERATOR", "WITHDRAW_PAYOUTS"), false);
  assert.equal(canAdminRolePerform("MODERATOR", "RBAC"), false);
  assert.equal(canAdminRolePerform("FINANCE_ADMIN", "WITHDRAW_PAYOUTS"), true);
  assert.equal(canAdminRolePerform("FINANCE_ADMIN", "WITHDRAW_RULES"), true);
  assert.equal(canAdminRolePerform("FINANCE_ADMIN", "CONVERSION"), true);
  assert.equal(canAdminRolePerform("FINANCE_ADMIN", "ADS"), false);
  assert.equal(canAdminRolePerform("FINANCE_ADMIN", "RBAC"), false);
});

test("Audit fix #1: Diamond credits/debits/refunds preserve lockedBalance and emit safe updateMask", async () => {
  const wallet = { balance: 40, lockedBalance: 150, totalEarned: 200, totalSpent: 150, totalRefunded: 0 };

  const credited = allocateDiamondCredit(wallet, 10);
  assert.equal(credited.ok, true);
  if (!credited.ok) return;
  assert.equal(credited.next.lockedBalance, 150);
  assert.equal(credited.next.balance, 50);

  const debited = allocateDiamondDebit(credited.next, 20);
  assert.equal(debited.ok, true);
  if (!debited.ok) return;
  assert.equal(debited.next.lockedBalance, 150);
  assert.equal(debited.next.balance, 30);

  const refunded = allocateDiamondRefund(debited.next, 20);
  assert.equal(refunded.ok, true);
  if (!refunded.ok) return;
  assert.equal(refunded.next.lockedBalance, 150);
  assert.equal(refunded.next.balance, 50);

  // Existing document write MUST use updateMask excluding lockedBalance so locked task budgets are never wiped.
  const existingWrite = buildDiamondWalletWrite({
    resourceName: "projects/p/databases/d/documents/diamond_wallets/u1",
    userId: "u1",
    hasExistingDoc: true,
    updateTime: "2026-12-25T00:00:00Z",
    next: credited.next,
    nowIso: "2026-12-25T01:00:00Z",
  });
  assert.deepEqual(existingWrite.currentDocument, { updateTime: "2026-12-25T00:00:00Z" });
  assert.ok(existingWrite.updateMask && Array.isArray(existingWrite.updateMask.fieldPaths));
  assert.equal(existingWrite.updateMask.fieldPaths.includes("lockedBalance"), false);

  // New document write initializes lockedBalance explicitly.
  const newWrite = buildDiamondWalletWrite({
    resourceName: "projects/p/databases/d/documents/diamond_wallets/u2",
    userId: "u2",
    hasExistingDoc: false,
    next: { balance: 10, lockedBalance: 0, totalEarned: 10, totalSpent: 0, totalRefunded: 0 },
    nowIso: "2026-12-25T01:00:00Z",
  });
  assert.deepEqual(newWrite.currentDocument, { exists: false });
  assert.equal(newWrite.update.fields.lockedBalance.integerValue, "0");

  // Retry helper propagates lockedBalance cleanly.
  let capturedLocked = -1;
  const retryRes = await executeDiamondCreditWithRetry({
    rewardDiamonds: 5,
    backoffMs: [0],
    readWalletAndLedger: async () => ({
      walletDoc: { updateTime: "2026-12-25T00:00:00Z" },
      existingLedger: null,
      currentBalance: 10,
      lockedBalance: 120,
      totalEarned: 130,
      totalSpent: 120,
      totalRefunded: 0,
    }),
    commitCredit: async ({ next }) => {
      capturedLocked = next.lockedBalance ?? -1;
      return { ok: true, status: 200 };
    },
    readFinalLedgerBalance: async () => null,
  });
  assert.equal(retryRes.rewardDiamonds, 5);
  assert.equal(capturedLocked, 120);

  // Production Worker writers all route through buildDiamondWalletWrite (no unmasked overwrites).
  const fs = await import("node:fs");
  const path = await import("node:path");
  const repoRoot = path.resolve(path.dirname(new URL(import.meta.url).pathname), "../../..");
  const workerSrc = fs.readFileSync(path.join(repoRoot, "backend/cloudflare-worker/src/index.ts"), "utf8");
  for (const fnName of ["creditDiamondsAfterBcpCommit", "reconcileMissingDiamondCredit", "refundDiamondTaskCreationOnce"]) {
    const start = workerSrc.indexOf(`async function ${fnName}(`);
    assert.ok(start > 0, `Expected ${fnName}`);
    const body = workerSrc.slice(start, start + 3500);
    assert.ok(body.includes("buildDiamondWalletWrite("), `${fnName} must use buildDiamondWalletWrite`);
  }
});

test("Audit fix #2: firestore.indexes.json covers real compound queries and Worker throws explicit FirestoreQueryError", async () => {
  const fs = await import("node:fs");
  const path = await import("node:path");
  const repoRoot = path.resolve(path.dirname(new URL(import.meta.url).pathname), "../../..");

  const firebaseJson = JSON.parse(fs.readFileSync(path.join(repoRoot, "firebase.json"), "utf8"));
  assert.equal(firebaseJson.firestore[0].indexes, "firestore.indexes.json");

  const indexesDoc = JSON.parse(fs.readFileSync(path.join(repoRoot, "firestore.indexes.json"), "utf8"));
  assert.ok(Array.isArray(indexesDoc.indexes));
  const hasIndex = (collection, fields) =>
    indexesDoc.indexes.some(
      (idx) =>
        idx.collectionGroup === collection &&
        idx.fields.map((f) => f.fieldPath).join(",") === fields.join(",")
    );

  // Verified against actual compound queries in index.ts and LudoRepository.kt
  assert.equal(hasIndex("transactions", ["userId", "source"]), true);
  assert.equal(hasIndex("diamond_ledger", ["userId", "type"]), true);
  assert.equal(hasIndex("referral_payouts", ["referrerUserId", "status"]), true);
  assert.equal(hasIndex("referrals", ["referrerUserId", "status"]), true);
  assert.equal(hasIndex("ludo_rooms", ["visibility", "roomCode"]), true);

  const wf = fs.readFileSync(path.join(repoRoot, ".github/workflows/deploy-production.yml"), "utf8");
  assert.ok(wf.includes("workflow_dispatch:"));
  assert.ok(wf.includes('if [ "$CONFIRM_PRODUCTION" != "DEPLOY" ]'));
  assert.ok(wf.includes('assert.equal(fb.firestore[0].indexes, "firestore.indexes.json"'));
  assert.ok(wf.includes("deploy --only firestore:rules,firestore:indexes --project lifereset-e709f --non-interactive"));
  assert.equal(wf.includes("deploy --only firestore:rules --project lifereset-e709f"), false);

  const missingIdxErr = buildFirestoreQueryFailureError(
    "transactions",
    400,
    "FAILED_PRECONDITION: The query requires an index."
  );
  assert.ok(missingIdxErr instanceof FirestoreQueryError);
  assert.equal(missingIdxErr.code, "FIRESTORE_INDEX_MISSING");
  assert.equal(missingIdxErr.status, 503);
  assert.match(missingIdxErr.message, /firestore\.indexes\.json/);

  const genericErr = buildFirestoreQueryFailureError("diamond_ledger", 500, "Internal error");
  assert.equal(genericErr.code, "FIRESTORE_QUERY_FAILED");
  assert.equal(genericErr.status, 502);

  // Ensure queryUserDocsSince no longer silently returns [] on !res.ok
  const workerSrc = fs.readFileSync(path.join(repoRoot, "backend/cloudflare-worker/src/index.ts"), "utf8");
  const qStart = workerSrc.indexOf("async function queryUserDocsSince(");
  const qBody = workerSrc.slice(qStart, qStart + 1800);
  assert.equal(qBody.includes("if (!res.ok) return []"), false);
  assert.ok(qBody.includes("throw buildFirestoreQueryFailureError("));
});

test("Audit fix #3 & #6: Full-UID Champion claim IDs, active filtering, and concurrency verify guard", async () => {
  const uidA = "abcdefghij123456_USER_ALPHA_01";
  const uidB = "abcdefghij123456_USER_BETA_02";
  const claimA = buildChampionClaimId("champ_monthly", uidA, "2026-12");
  const claimB = buildChampionClaimId("champ_monthly", uidB, "2026-12");

  // Two UIDs sharing the same 16-char prefix MUST produce distinct claim IDs containing their full UID.
  assert.notEqual(claimA, claimB);
  assert.ok(claimA.includes(uidA));
  assert.ok(claimB.includes(uidB));
  assert.ok(claimA.length <= 128);

  // Very long championId shrinks before ever truncating the full user UID.
  const longChamp = "c".repeat(80);
  const longClaim = buildChampionClaimId(longChamp, uidA, "2026-12-25");
  assert.ok(longClaim.length <= 128);
  assert.ok(longClaim.includes(uidA));

  // Legacy truncated ID preserved strictly for backward-compatible duplicate detection.
  const legacyA = buildLegacyChampionClaimId("champ_monthly", uidA, "2026-12");
  assert.equal(legacyA, `chc_champ_monthly_${uidA.slice(0, 16)}_2026-12`);

  // Inactive Champions are hidden from user-facing progress responses.
  const filtered = filterActiveChampionsForUser([
    { id: "c1", active: true },
    { id: "c2", active: false },
    { id: "c3", active: true },
  ]);
  assert.deepEqual(filtered.map((c) => c.id), ["c1", "c3"]);

  // Worker claim handler rejects inactive Champions and uses Firestore verify precondition.
  const fs = await import("node:fs");
  const path = await import("node:path");
  const repoRoot = path.resolve(path.dirname(new URL(import.meta.url).pathname), "../../..");
  const workerSrc = fs.readFileSync(path.join(repoRoot, "backend/cloudflare-worker/src/index.ts"), "utf8");
  const cStart = workerSrc.indexOf("async function handleChampionClaim(");
  const cEnd = workerSrc.indexOf("async function handleAdminChampionSave(", cStart);
  const cBody = workerSrc.slice(cStart, cEnd);
  assert.ok(cBody.includes("if (!c.active)"), "handleChampionClaim must reject inactive Champions");
  assert.ok(cBody.includes("buildChampionClaimId("), "handleChampionClaim must use full-UID claim ID");
  assert.ok(cBody.includes("verify: `${prefix}/champions/${championId}`"), "handleChampionClaim must verify champion updateTime");
});

test("Audit fix #5 & #7: Task claim checks parent task moderationStatus and eligibility counts only verified eligible BCP", async () => {
  assert.equal(
    evaluateTaskEligibilityForClaim({
      submissionStatus: "APPROVED",
      parentTaskExists: true,
      parentTaskModerationStatus: "APPROVED",
      parentTaskPaidWithDiamonds: true,
    }).ok,
    true
  );
  assert.equal(
    evaluateTaskEligibilityForClaim({
      submissionStatus: "APPROVED",
      parentTaskExists: true,
      parentTaskModerationStatus: "",
      parentTaskPaidWithDiamonds: false,
    }).ok,
    true
  );
  assert.equal(
    evaluateTaskEligibilityForClaim({
      submissionStatus: "APPROVED",
      parentTaskExists: true,
      parentTaskModerationStatus: "",
      parentTaskPaidWithDiamonds: true,
    }).ok,
    false
  );
  assert.equal(
    evaluateTaskEligibilityForClaim({
      submissionStatus: "APPROVED",
      parentTaskExists: true,
      parentTaskModerationStatus: "REJECTED",
      parentTaskPaidWithDiamonds: false,
    }).ok,
    false
  );
  assert.equal(
    evaluateTaskEligibilityForClaim({
      submissionStatus: "APPROVED",
      parentTaskExists: true,
      parentTaskModerationStatus: "PAUSED",
      parentTaskPaidWithDiamonds: true,
    }).ok,
    false
  );
  assert.equal(
    evaluateTaskEligibilityForClaim({
      submissionStatus: "APPROVED",
      parentTaskExists: false,
      parentTaskModerationStatus: "",
      parentTaskPaidWithDiamonds: false,
    }).ok,
    false
  );
  assert.equal(
    evaluateTaskEligibilityForClaim({
      submissionStatus: "PENDING",
      parentTaskExists: true,
      parentTaskModerationStatus: "APPROVED",
      parentTaskPaidWithDiamonds: false,
    }).ok,
    false
  );

  // Eligibility metric filter rejects unverified/non-eligible/GAME_POINTS task reward records
  assert.equal(
    isEligibleVerifiedTaskRewardTx({ status: "COMPLETED", withdrawableEligible: true, currencyBucket: "BCP", ssvVerified: true, verificationMode: "SSV" }),
    true
  );
  assert.equal(
    isEligibleVerifiedTaskRewardTx({ status: "COMPLETED", withdrawableEligible: false, currencyBucket: "BCP", ssvVerified: true, verificationMode: "SSV" }),
    false
  );
  assert.equal(
    isEligibleVerifiedTaskRewardTx({ status: "COMPLETED", withdrawableEligible: true, currencyBucket: "GAME_POINTS", ssvVerified: true, verificationMode: "SSV" }),
    false
  );
  assert.equal(
    isEligibleVerifiedTaskRewardTx({ status: "COMPLETED", withdrawableEligible: true, currencyBucket: "BCP", ssvVerified: false, verificationMode: "CLIENT_CALLBACK" }),
    false
  );
  assert.equal(
    isEligibleVerifiedTaskRewardTx({ status: "REVERSED", withdrawableEligible: true, currencyBucket: "BCP", ssvVerified: true, verificationMode: "SSV" }),
    false
  );

  // Sanity-check firestore.rules keeps non-cashable enforcement and clean tx_chc_ regex (no invalid JS ternary)
  const fs = await import("node:fs");
  const path = await import("node:path");
  const repoRoot = path.resolve(path.dirname(new URL(import.meta.url).pathname), "../../..");
  const rules = fs.readFileSync(path.join(repoRoot, "firestore.rules"), "utf8");
  assert.ok(rules.includes("tx_chc_[a-zA-Z0-9_\\\\-]+_"));
  assert.equal(rules.includes("request.auth.uid.size() >= 1 ?"), false);
  assert.ok(rules.includes("(d.source != 'ADMOB_REWARD' || d.withdrawableEligible == false)"));
  assert.ok(rules.includes("(d.source != 'UNITY_AD_REWARD' || d.withdrawableEligible == false)"));
  assert.ok(rules.includes("(d.source != 'META_AD_REWARD' || d.withdrawableEligible == false)"));
});

test("Super Admin BOOTSTRAP_ADMIN_EMAIL is synchronized to souvikpati22@gmail.com with strict authorization checks", async () => {
  const fs = await import("node:fs");
  const path = await import("node:path");
  const repoRoot = path.resolve(path.dirname(new URL(import.meta.url).pathname), "../../..");
  const EXPECTED_ADMIN = "souvikpati22@gmail.com";

  // 1. wrangler.toml
  const toml = fs.readFileSync(path.join(repoRoot, "backend/cloudflare-worker/wrangler.toml"), "utf8");
  const tomlAdmin = (toml.match(/^BOOTSTRAP_ADMIN_EMAIL\s*=\s*"([^"]*)"/m) || [])[1];
  assert.equal(tomlAdmin, EXPECTED_ADMIN);

  // 2. firestore.rules (all 3 bootstrap checks + email_verified guards + zero other @gmail.com emails)
  const rules = fs.readFileSync(path.join(repoRoot, "firestore.rules"), "utf8");
  const ruleEmails = [...rules.matchAll(/request\.auth\.token\.email\s*==\s*'([^']+)'/g)].map((m) => m[1]);
  assert.equal(ruleEmails.length, 3);
  for (const email of ruleEmails) {
    assert.equal(email, EXPECTED_ADMIN);
  }
  const uniqueRuleGmails = [...new Set([...rules.matchAll(/[a-zA-Z0-9._%+-]+@gmail\.com/gi)].map((m) => m[0]))];
  assert.deepEqual(uniqueRuleGmails, [EXPECTED_ADMIN]);
  // Verify email_verified guard accompanies every bootstrap admin email check in firestore.rules
  assert.equal((rules.match(/email_verified['"]?\s*(?:in\s+request\.auth\.token|==\s*true)/g) || []).length >= 6, true);
  assert.ok(rules.includes("request.resource.data.role in ['SUPER_ADMIN', 'MODERATOR', 'FINANCE_ADMIN']"));
  assert.ok(rules.includes("userId != request.auth.uid"));

  // 3. Android RewardDomainLogic.kt
  const kt = fs.readFileSync(path.join(repoRoot, "app/src/main/java/com/example/domain/RewardDomainLogic.kt"), "utf8");
  const ktAdmin = (kt.match(/const\s+val\s+BOOTSTRAP_ADMIN_EMAIL\s*=\s*"([^"]+)"/) || [])[1];
  assert.equal(ktAdmin, EXPECTED_ADMIN);
  assert.ok(kt.includes("if (!isEmailVerified || email.isNullOrBlank()) return false"));

  // 4. deploy-production.yml fail-closed guard checks all three files against EXPECTED_ADMIN
  const wf = fs.readFileSync(path.join(repoRoot, ".github/workflows/deploy-production.yml"), "utf8");
  const wfAdmin = (wf.match(/const\s+EXPECTED_ADMIN\s*=\s*"([^"]+)";/) || [])[1];
  assert.equal(wfAdmin, EXPECTED_ADMIN);
  assert.ok(wf.includes('assert.equal(readVar("BOOTSTRAP_ADMIN_EMAIL"), EXPECTED_ADMIN'));
  assert.ok(wf.includes("firestore.rules bootstrap admin email mismatch"));
  assert.ok(wf.includes("RewardDomainLogic.kt BOOTSTRAP_ADMIN_EMAIL mismatch"));

  // 5. Worker index.ts never hardcodes another admin email and requires emailVerified on every bootstrap check
  const workerSrc = fs.readFileSync(path.join(repoRoot, "backend/cloudflare-worker/src/index.ts"), "utf8");
  assert.equal(/[a-zA-Z0-9._%+-]+@gmail\.com/i.test(workerSrc), false);
  const bootstrapChecks = workerSrc.match(/user\.emailVerified\s*&&\s*user\.email\.toLowerCase\(\)\s*===\s*env\.BOOTSTRAP_ADMIN_EMAIL\.toLowerCase\(\)/g) || [];
  assert.equal(bootstrapChecks.length, 3);
  assert.ok(workerSrc.includes('return { authorized: true, role: "SUPER_ADMIN" };'));
  assert.ok(workerSrc.includes('return { authorized: false, role: "NONE" };'));
});

test("Regression: fixed-only withdrawals fail closed when empty and ignore legacy min/max bounds", () => {
  const emptyRes = validateFixedWithdrawalAmountSelection(100, [], true);
  assert.equal(emptyRes.ok, false);
  if (!emptyRes.ok) {
    assert.equal(emptyRes.status, 403);
    assert.equal(emptyRes.message, "Withdrawal temporarily unavailable");
  }

  const allDisabled = validateFixedWithdrawalAmountSelection(
    100,
    [{ id: "b100", amountBcp: 100, enabled: false, label: "100 BCP" }],
    false
  );
  assert.equal(allDisabled.ok, false);
  if (!allDisabled.ok) {
    assert.equal(allDisabled.status, 403);
    assert.equal(allDisabled.message, "Withdrawal temporarily unavailable");
  }

  // Fixed box amount (e.g. 5 BCP or 2000 BCP) outside legacy min/max still computes breakdown when enforceRuleBounds = false
  const baseRule = DEFAULT_WITHDRAWAL_RULES.UPI ?? {
    method: "UPI",
    enabled: true,
    exchangeRatePerBcp: 0.1,
    currencyCode: "INR",
    minBcp: 100,
    maxBcp: 500,
    feePercent: 10,
    fixedFeeBcp: 0,
  };
  const rule = { ...baseRule, enabled: true, minBcp: 100, maxBcp: 500, feePercent: 10, fixedFeeBcp: 0 };
  assert.equal(calculateWithdrawalBreakdown(50, rule, true).ok, false);
  const fixedBypass = calculateWithdrawalBreakdown(50, rule, false);
  assert.equal(fixedBypass.ok, true);
  if (fixedBypass.ok) {
    assert.equal(fixedBypass.breakdown.amountBcp, 50);
    assert.equal(fixedBypass.breakdown.feeBcp, 5);
    assert.equal(fixedBypass.breakdown.netBcp, 45);
  }
});

test("Regression: extractYouTubeVideoId parses all 5 URL formats and scheme-less links while blocking unsafe schemes", () => {
  const id = "dQw4w9WgXcQ";
  assert.equal(extractYouTubeVideoId(`https://www.youtube.com/watch?v=${id}`), id);
  assert.equal(extractYouTubeVideoId(`https://youtu.be/${id}?t=12`), id);
  assert.equal(extractYouTubeVideoId(`https://www.youtube.com/shorts/${id}`), id);
  assert.equal(extractYouTubeVideoId(`https://www.youtube.com/embed/${id}`), id);
  assert.equal(extractYouTubeVideoId(`https://www.youtube.com/live/${id}?feature=share`), id);
  assert.equal(extractYouTubeVideoId(`youtube.com/watch?v=${id}`), id);
  assert.equal(extractYouTubeVideoId(`youtu.be/${id}`), id);
  assert.equal(extractYouTubeVideoId(`javascript:alert('${id}')`), "");
  assert.equal(extractYouTubeVideoId(`https://evil.example/watch?v=${id}`), "");
});

test("Regression: task claim eligibility accepts approved Admin-created tasks (empty moderationStatus) and blocks unapproved user tasks", () => {
  const adminYtTask = evaluateTaskEligibilityForClaim({
    submissionStatus: "APPROVED",
    parentTaskExists: true,
    parentTaskModerationStatus: "",
    parentTaskPaidWithDiamonds: false,
  });
  assert.equal(adminYtTask.ok, true);

  const approvedUserTask = evaluateTaskEligibilityForClaim({
    submissionStatus: "APPROVED",
    parentTaskExists: true,
    parentTaskModerationStatus: "APPROVED",
    parentTaskPaidWithDiamonds: true,
  });
  assert.equal(approvedUserTask.ok, true);

  const pendingUserTask = evaluateTaskEligibilityForClaim({
    submissionStatus: "APPROVED",
    parentTaskExists: true,
    parentTaskModerationStatus: "PENDING_REVIEW",
    parentTaskPaidWithDiamonds: true,
  });
  assert.equal(pendingUserTask.ok, false);
});

test("Six Updates: Admin submission review transitions support atomic auto-credit, legacy reconciliation, and idempotency", () => {
  // PENDING -> CLAIMED (normal auto-credit approval)
  const approvePending = evaluateAdminSubmissionReviewTransition({
    currentStatus: "PENDING",
    approve: true,
  });
  assert.deepEqual(approvePending, {
    ok: true,
    alreadyCredited: false,
    legacyReconciliation: false,
    nextStatus: "CLAIMED",
  });

  // Legacy APPROVED -> CLAIMED (reconcile/retry without duplicate credit)
  const reconcileApproved = evaluateAdminSubmissionReviewTransition({
    currentStatus: "APPROVED",
    approve: true,
  });
  assert.deepEqual(reconcileApproved, {
    ok: true,
    alreadyCredited: false,
    legacyReconciliation: true,
    nextStatus: "CLAIMED",
  });

  // Already CLAIMED -> idempotent no-op
  const alreadyClaimed = evaluateAdminSubmissionReviewTransition({
    currentStatus: "CLAIMED",
    approve: true,
  });
  assert.deepEqual(alreadyClaimed, {
    ok: true,
    alreadyCredited: true,
    legacyReconciliation: false,
    nextStatus: "CLAIMED",
  });

  // Rejecting CLAIMED is blocked (409)
  const rejectClaimed = evaluateAdminSubmissionReviewTransition({
    currentStatus: "CLAIMED",
    approve: false,
  });
  assert.equal(rejectClaimed.ok, false);
  if (!rejectClaimed.ok) assert.equal(rejectClaimed.status, 409);

  // Rejecting PENDING -> REJECTED
  const rejectPending = evaluateAdminSubmissionReviewTransition({
    currentStatus: "PENDING",
    approve: false,
  });
  assert.deepEqual(rejectPending, {
    ok: true,
    alreadyCredited: false,
    legacyReconciliation: false,
    nextStatus: "REJECTED",
  });
});

test("Six Updates: 8 exact task categories and server-enforced Diamond reward & proof mode validation", () => {
  assert.equal(DEFAULT_TASK_CATEGORIES.length, 8);
  const byName = new Map(DEFAULT_TASK_CATEGORIES.map((c) => [c.name, c]));
  assert.equal(byName.get("Telegram Channel Join")?.diamondRewardPerParticipant, 20);
  assert.equal(byName.get("Telegram Channel Join")?.proofMode, "SCREENSHOT");
  assert.equal(byName.get("Telegram Post Reaction")?.diamondRewardPerParticipant, 10);
  assert.equal(byName.get("YouTube Subscribe")?.diamondRewardPerParticipant, 30);
  assert.equal(byName.get("YouTube Like")?.diamondRewardPerParticipant, 20);
  assert.equal(byName.get("YouTube Views")?.diamondRewardPerParticipant, 20);
  assert.equal(byName.get("YouTube Views")?.proofMode, "AUTO_VIEW_60S");
  assert.equal(byName.get("YouTube Views")?.autoViewSeconds, 60);
  assert.equal(byName.get("Instagram Followers")?.diamondRewardPerParticipant, 30);
  assert.equal(byName.get("Instagram Likes")?.diamondRewardPerParticipant, 20);
  assert.equal(byName.get("Instagram Comment")?.diamondRewardPerParticipant, 20);

  assert.equal(isYouTubeViewsCategory("YouTube Views"), true);
  assert.equal(isYouTubeViewsCategory("YouTube Subscribe"), false);
  assert.equal(isYouTubeViewsCategory("Telegram Channel Join", "AUTO_VIEW_60S"), true);

  // Admin overrides normalize safely and disable works
  const normalized = normalizeTaskCategories(
    JSON.stringify({
      categories: [
        { key: "telegram_post_reaction", diamondRewardPerParticipant: 15, enabled: false },
      ],
    })
  );
  const reaction = resolveTaskCategoryConfig(normalized, "Telegram Post Reaction");
  assert.equal(reaction?.diamondRewardPerParticipant, 15);
  assert.equal(reaction?.enabled, false);

  // Disabled category rejected with 403
  const disabledRes = validateUserTaskCreatePayload(
    {
      title: "Community Update Post",
      description: "Read our official announcement post",
      instructions: "Visit the link and submit a confirmation screenshot",
      category: "Telegram Post Reaction",
      requiredParticipants: 10,
      diamondCostPerParticipant: 15,
      externalUrl: "https://t.me/bcp_official",
    },
    { categoryConfigs: normalized }
  );
  assert.equal(disabledRes.ok, false);
  if (!disabledRes.ok) assert.equal(disabledRes.status, 403);

  // Client attempting to override fixed Diamond reward rejected with 403
  const spoofDiamond = validateUserTaskCreatePayload(
    {
      title: "Community Channel Invite",
      description: "Join our official community updates channel",
      instructions: "Open the link and attach a screenshot",
      category: "Telegram Channel Join",
      requiredParticipants: 10,
      diamondCostPerParticipant: 1,
      externalUrl: "https://t.me/bcp_official",
    },
    { categoryConfigs: DEFAULT_TASK_CATEGORIES }
  );
  assert.equal(spoofDiamond.ok, false);
  if (!spoofDiamond.ok) assert.equal(spoofDiamond.status, 403);

  // Compliant screenshot category derives proof flags strictly from server config
  const validScreenshot = validateUserTaskCreatePayload(
    {
      title: "Official Channel Announcement",
      description: "Check out our latest study update",
      instructions: "Open the link and upload your screenshot proof",
      category: "Telegram Channel Join",
      requiredParticipants: 5,
      externalUrl: "https://t.me/bcp_official",
      requiresScreenshot: false,
      requiresText: true,
    },
    { categoryConfigs: DEFAULT_TASK_CATEGORIES }
  );
  assert.equal(validScreenshot.ok, true);
  if (validScreenshot.ok) {
    assert.equal(validScreenshot.task.diamondCostPerParticipant, 20);
    assert.equal(validScreenshot.task.proofMode, "SCREENSHOT");
    assert.equal(validScreenshot.task.requiresScreenshot, true);
    assert.equal(validScreenshot.task.requiresText, false);
    assert.equal(validScreenshot.task.isYoutubeTask, false);
  }

  // YouTube Views enforces valid YouTube video URL and sets AUTO_VIEW_60S
  const badYtUrl = validateUserTaskCreatePayload(
    {
      title: "Watch Study Session Video",
      description: "Watch our short educational clip",
      instructions: "Stay on the video for the required duration",
      category: "YouTube Views",
      requiredParticipants: 5,
      externalUrl: "https://example.com/not-youtube",
    },
    { categoryConfigs: DEFAULT_TASK_CATEGORIES }
  );
  assert.equal(badYtUrl.ok, false);

  const validYt = validateUserTaskCreatePayload(
    {
      title: "Watch Study Session Video",
      description: "Watch our short educational clip",
      instructions: "Stay on the video for the required duration",
      category: "YouTube Views",
      requiredParticipants: 5,
      externalUrl: "https://youtu.be/dQw4w9WgXcQ",
    },
    { categoryConfigs: DEFAULT_TASK_CATEGORIES }
  );
  assert.equal(validYt.ok, true);
  if (validYt.ok) {
    assert.equal(validYt.task.proofMode, "AUTO_VIEW_60S");
    assert.equal(validYt.task.autoViewSeconds, 60);
    assert.equal(validYt.task.requiresScreenshot, false);
    assert.equal(validYt.task.isYoutubeTask, true);
    assert.equal(validYt.task.youtubeVideoId, "dQw4w9WgXcQ");
  }
});

test("Six Updates: withdrawal eligibility excludes Referral BCP & Fixed BCP while including eligible Task & Quiz BCP", () => {
  assert.equal(isExcludedFromWithdrawalEligibilitySource("REFERRAL_BONUS"), true);
  assert.equal(isExcludedFromWithdrawalEligibilitySource("REFERRAL"), true);
  assert.equal(isExcludedFromWithdrawalEligibilitySource("FIXED_BCP"), true);
  assert.equal(isExcludedFromWithdrawalEligibilitySource("FIXED_BONUS"), true);
  assert.equal(isExcludedFromWithdrawalEligibilitySource("TASK_REWARD"), false);
  assert.equal(isExcludedFromWithdrawalEligibilitySource("QUIZ_REWARD"), false);

  assert.equal(
    isEligibleWithdrawalEarningTx({
      type: "CREDIT",
      source: "TASK_REWARD",
      status: "COMPLETED",
      withdrawableEligible: true,
      verificationMode: "ADMIN_APPROVED",
    }),
    true
  );
  assert.equal(
    isEligibleWithdrawalEarningTx({
      type: "CREDIT",
      source: "QUIZ_REWARD",
      status: "COMPLETED",
      withdrawableEligible: true,
    }),
    true
  );
  assert.equal(
    isEligibleWithdrawalEarningTx({
      type: "CREDIT",
      source: "TASK_REWARD",
      status: "COMPLETED",
      withdrawableEligible: true,
      verificationMode: "CLIENT_CALLBACK",
      ssvVerified: false,
    }),
    false
  );
  assert.equal(
    isEligibleWithdrawalEarningTx({
      type: "CREDIT",
      source: "REFERRAL_BONUS",
      status: "COMPLETED",
      withdrawableEligible: true,
    }),
    false
  );
  assert.equal(
    isEligibleWithdrawalEarningTx({
      type: "CREDIT",
      source: "FIXED_REWARD",
      status: "COMPLETED",
      withdrawableEligible: true,
    }),
    false
  );
  assert.equal(
    isEligibleWithdrawalEarningTx({
      type: "DEBIT",
      source: "TASK_REWARD",
      status: "COMPLETED",
      withdrawableEligible: true,
    }),
    false
  );
});

test("Six Updates: leaderboards rank accurately, exclude invalid data, paginate, and sanitize PII", () => {
  assert.equal(sanitizePublicDisplayName("alice.secret@gmail.com"), "alice.secret***");
  assert.equal(sanitizePublicDisplayName("+91 9876543210"), "BCP Player");
  assert.equal(sanitizePublicPhotoUrl("http://insecure.example/a.png"), "");
  assert.equal(sanitizePublicPhotoUrl("https://cdn.example/a.png"), "https://cdn.example/a.png");

  const profiles = new Map([
    ["u1", { userId: "u1", displayName: "alice@example.com", photoUrl: "https://cdn.example/u1.png" }],
    ["u2", { userId: "u2", displayName: "Bob", photoUrl: "javascript:alert(1)" }],
    ["u3", { userId: "u3", displayName: "Cara", photoUrl: "" }],
  ]);

  const highBcp = buildHighBcpLeaderboard(
    [
      { userId: "u1", totalBalance: 300 },
      { userId: "u2", totalBalance: 500 },
      { userId: "u3", totalBalance: 0 },
    ],
    profiles
  );
  assert.equal(highBcp.length, 2);
  assert.equal(highBcp[0].userId, "u2");
  assert.equal(highBcp[0].photoUrl, "");
  assert.equal(highBcp[1].displayName, "alice***");

  const mostRefer = buildMostReferLeaderboard(
    [
      { referrerUserId: "u1", referredUserId: "u2", status: "CREDITED" },
      { referrerUserId: "u1", referredUserId: "u1", status: "CREDITED" }, // self-referral excluded
      { referrerUserId: "u1", referredUserId: "u3", status: "PENDING" }, // pending excluded
      { referrerUserId: "u2", referredUserId: "u3", status: "CREDITED" },
      { referrerUserId: "u2", referredUserId: "u4", status: "CREDITED" },
    ],
    profiles
  );
  assert.equal(mostRefer.length, 2);
  assert.equal(mostRefer[0].userId, "u2");
  assert.equal(mostRefer[0].score, 2);
  assert.equal(mostRefer[1].userId, "u1");
  assert.equal(mostRefer[1].score, 1);

  const dayStart = Date.parse("2026-12-28T00:00:00Z");
  const nowMs = Date.parse("2026-12-28T12:00:00Z");
  const today = buildTodayEarningLeaderboard(
    [
      { userId: "u1", type: "CREDIT", source: "TASK_REWARD", status: "COMPLETED", withdrawableEligible: true, amount: 40, createdAtMs: dayStart + 1000 },
      { userId: "u1", type: "CREDIT", source: "QUIZ_REWARD", status: "COMPLETED", withdrawableEligible: true, amount: 20, createdAtMs: dayStart + 2000 },
      { userId: "u1", type: "CREDIT", source: "REFERRAL_BONUS", status: "COMPLETED", withdrawableEligible: true, amount: 500, createdAtMs: dayStart + 3000 },
      { userId: "u1", type: "CREDIT", source: "FIXED_BCP", status: "COMPLETED", withdrawableEligible: true, amount: 900, createdAtMs: dayStart + 4000 },
      { userId: "u2", type: "CREDIT", source: "TASK_REWARD", status: "COMPLETED", withdrawableEligible: true, amount: 100, createdAtMs: dayStart - 5000 }, // yesterday
      { userId: "u3", type: "CREDIT", source: "TASK_REWARD", status: "COMPLETED", withdrawableEligible: true, amount: 50, createdAtMs: dayStart + 5000 },
    ],
    dayStart,
    nowMs,
    profiles
  );
  assert.equal(today.length, 2);
  assert.equal(today[0].userId, "u1");
  assert.equal(today[0].score, 60);
  assert.equal(today[1].userId, "u3");
  assert.equal(today[1].score, 50);

  const page1 = paginateLeaderboardEntries(highBcp, 1, 1, "u1");
  assert.equal(page1.entries.length, 1);
  assert.equal(page1.hasMore, true);
  assert.equal(page1.currentUserEntry?.rank, 2);
});

test("Five Updates: resolveQuizRewardRule prevents silent 0 BCP and handles case-insensitive Admin config", () => {
  const defaultRes = resolveQuizRewardRule("");
  assert.equal(defaultRes.ok, true);
  assert.equal(defaultRes.rewardBcp, 10);

  const upperKey = resolveQuizRewardRule(
    JSON.stringify({ games: [{ gameKey: "QUIZ", enabled: true, rewardBcp: 15, rewardedAdEnabled: false, dailyRewardLimit: 5 }] })
  );
  assert.equal(upperKey.ok, true);
  assert.equal(upperKey.rewardBcp, 15);
  assert.equal(upperKey.rewardedAdEnabled, false);
  assert.equal(upperKey.dailyLimit, 5);

  const stringNum = resolveQuizRewardRule(
    JSON.stringify({ games: [{ gameKey: "quiz", enabled: true, rewardBcp: "25" }] })
  );
  assert.equal(stringNum.ok, true);
  assert.equal(stringNum.rewardBcp, 25);

  const zeroCfg = resolveQuizRewardRule(
    JSON.stringify({ games: [{ gameKey: "quiz", enabled: true, rewardBcp: 0 }] })
  );
  assert.equal(zeroCfg.ok, false);
  assert.equal(zeroCfg.status, 400);

  const disabledCfg = resolveQuizRewardRule(
    JSON.stringify({ games: [{ gameKey: "quiz", enabled: false, rewardBcp: 15 }] })
  );
  assert.equal(disabledCfg.ok, false);
  assert.equal(disabledCfg.status, 403);

  const emptyStringCfg = resolveQuizRewardRule(
    JSON.stringify({ games: [{ gameKey: "quiz", enabled: true, rewardBcp: "" }] })
  );
  assert.equal(emptyStringCfg.ok, false);
  assert.equal(emptyStringCfg.status, 500);

  const badNumberCfg = resolveQuizRewardRule(
    JSON.stringify({ games: [{ gameKey: "quiz", enabled: true, rewardBcp: "15 BCP" }] })
  );
  assert.equal(badNumberCfg.ok, false);
  assert.equal(badNumberCfg.status, 500);

  const badJsonCfg = resolveQuizRewardRule("{not valid json");
  assert.equal(badJsonCfg.ok, false);
  assert.equal(badJsonCfg.status, 500);
});

test("Five Updates: withdrawal eligibility counts all valid BCP earning sources including legacy withdrawableEligible=false while excluding Referral and Fixed BCP", () => {
  const expectedEligible = [
    "SCRATCH_CARD",
    "SPIN_WHEEL",
    "DAILY_CHECKIN",
    "TASK_REWARD",
    "QUIZ_REWARD",
    "ADMOB_REWARD",
    "UNITY_AD_REWARD",
    "META_AD_REWARD",
    "MINI_GAME_REWARD",
    "WINNER_AD_BONUS",
    "LUDO_MATCH",
    "CHAMPION_BONUS",
    "GAME_POINTS_BONUS",
    "CAMPAIGN",
    "ADMIN_ADJUSTMENT",
  ];
  for (const src of expectedEligible) {
    assert.equal(ELIGIBLE_WITHDRAWAL_EARNING_SOURCES.has(src), true, `${src} should be in allowlist`);
    assert.equal(
      isEligibleWithdrawalEarningTx({
        type: "CREDIT",
        source: src,
        status: "COMPLETED",
        withdrawableEligible: false,
        currencyBucket: "BCP",
      }),
      true,
      `${src} must count toward withdrawal eligibility even when bucket flag is false`
    );
  }

  for (const excluded of ["REFERRAL", "REFERRAL_BONUS", "FIXED_BCP", "FIXED_BONUS", "FIXED_REWARD", "WITHDRAWAL", "REMOVE_ADS", "BCP_TO_DIAMOND_CONVERSION", "UNKNOWN_SOURCE"]) {
    assert.equal(
      isEligibleWithdrawalEarningTx({
        type: "CREDIT",
        source: excluded,
        status: "COMPLETED",
        withdrawableEligible: true,
        currencyBucket: "BCP",
      }),
      false,
      `${excluded} must be excluded from withdrawal eligibility`
    );
  }

  // Non-COMPLETED, non-BCP, DEBIT, and unverified CLIENT_CALLBACK remain strictly excluded.
  assert.equal(
    isEligibleWithdrawalEarningTx({ type: "CREDIT", source: "SCRATCH_CARD", status: "FAILED", currencyBucket: "BCP" }),
    false
  );
  assert.equal(
    isEligibleWithdrawalEarningTx({ type: "CREDIT", source: "SPIN_WHEEL", status: "COMPLETED", currencyBucket: "GAME_POINTS" }),
    false
  );
  assert.equal(
    isEligibleWithdrawalEarningTx({ type: "CREDIT", source: "ADMOB_REWARD", status: "COMPLETED", currencyBucket: "BCP", verificationMode: "CLIENT_CALLBACK", ssvVerified: false }),
    false
  );

  // Today Most Earning includes Scratch Card, Spin Wheel, Reward Ads, Quiz & excludes Referral/Fixed BCP
  const dayStart = Date.parse("2026-12-29T00:00:00Z");
  const nowMs = Date.parse("2026-12-29T12:00:00Z");
  const profiles = new Map([["u1", { userId: "u1", displayName: "Player 1", photoUrl: "" }]]);
  const today = buildTodayEarningLeaderboard(
    [
      { userId: "u1", type: "CREDIT", source: "SCRATCH_CARD", status: "COMPLETED", withdrawableEligible: false, amount: 12, createdAtMs: dayStart + 1000 },
      { userId: "u1", type: "CREDIT", source: "SPIN_WHEEL", status: "COMPLETED", withdrawableEligible: false, amount: 8, createdAtMs: dayStart + 2000 },
      { userId: "u1", type: "CREDIT", source: "ADMOB_REWARD", status: "COMPLETED", withdrawableEligible: false, ssvVerified: true, verificationMode: "SSV", amount: 5, createdAtMs: dayStart + 3000 },
      { userId: "u1", type: "CREDIT", source: "QUIZ_REWARD", status: "COMPLETED", withdrawableEligible: false, amount: 15, createdAtMs: dayStart + 4000 },
      { userId: "u1", type: "CREDIT", source: "REFERRAL_BONUS", status: "COMPLETED", withdrawableEligible: true, amount: 500, createdAtMs: dayStart + 5000 },
      { userId: "u1", type: "CREDIT", source: "FIXED_BCP", status: "COMPLETED", withdrawableEligible: true, amount: 300, createdAtMs: dayStart + 6000 },
    ],
    dayStart,
    nowMs,
    profiles
  );
  assert.equal(today.length, 1);
  assert.equal(today[0].score, 40);
});

test("Five Issues: aggregateEligibleBcpEarnings deduplicates idempotency keys, excludes reversals, Referral/Fixed/incomplete/unverified, and counts AUTO_VIEW_60S", () => {
  const nowMs = Date.parse("2026-12-30T12:00:00Z");
  const windowStart = nowMs - 86_400_000;
  const agg = aggregateEligibleBcpEarnings(
    [
      // Eligible valid credits
      { id: "tx_1", idempotencyKey: "k_scratch", type: "CREDIT", source: "SCRATCH_CARD", status: "COMPLETED", currencyBucket: "BCP", amount: 12, createdAtMs: nowMs - 1000 },
      // Duplicate idempotencyKey must be ignored
      { id: "tx_1_dup", idempotencyKey: "k_scratch", type: "CREDIT", source: "SCRATCH_CARD", status: "COMPLETED", currencyBucket: "BCP", amount: 12, createdAtMs: nowMs - 900 },
      // Eligible Spin Wheel, Quiz, AdMob SSV, AUTO_VIEW_60S Task Reward
      { id: "tx_2", idempotencyKey: "k_spin", type: "CREDIT", source: "SPIN_WHEEL", status: "COMPLETED", currencyBucket: "BCP", amount: 8, createdAtMs: nowMs - 1000 },
      { id: "tx_3", idempotencyKey: "k_quiz", type: "CREDIT", source: "QUIZ_REWARD", status: "COMPLETED", currencyBucket: "BCP", amount: 15, createdAtMs: nowMs - 1000 },
      { id: "tx_4", idempotencyKey: "k_ytv", type: "CREDIT", source: "TASK_REWARD", status: "COMPLETED", currencyBucket: "BCP", verificationMode: "AUTO_VIEW_60S", amount: 20, createdAtMs: nowMs - 1000 },
      { id: "tx_5", idempotencyKey: "k_admob", type: "CREDIT", source: "ADMOB_REWARD", status: "COMPLETED", currencyBucket: "BCP", verificationMode: "SSV", ssvVerified: true, amount: 5, createdAtMs: nowMs - 1000 },
      // Reversed transaction via status=REVERSED
      { id: "tx_rev_self", idempotencyKey: "k_rev_self", type: "CREDIT", source: "SCRATCH_CARD", status: "REVERSED", currencyBucket: "BCP", amount: 100, createdAtMs: nowMs - 1000 },
      // Reversed transaction via companion REVERSAL entry referencing idempotencyKey
      { id: "tx_orig", idempotencyKey: "k_orig", type: "CREDIT", source: "TASK_REWARD", status: "COMPLETED", currencyBucket: "BCP", amount: 50, createdAtMs: nowMs - 1000 },
      { id: "tx_rev_entry", type: "REVERSAL", referenceId: "k_orig", status: "COMPLETED", currencyBucket: "BCP", amount: 50, createdAtMs: nowMs - 500 },
      // Excluded sources & invalid statuses/buckets/callbacks
      { id: "tx_ref", type: "CREDIT", source: "REFERRAL_BONUS", status: "COMPLETED", currencyBucket: "BCP", amount: 500, createdAtMs: nowMs - 1000 },
      { id: "tx_fixed", type: "CREDIT", source: "FIXED_BCP", status: "COMPLETED", currencyBucket: "BCP", amount: 300, createdAtMs: nowMs - 1000 },
      { id: "tx_pending", type: "CREDIT", source: "TASK_REWARD", status: "PENDING", currencyBucket: "BCP", amount: 90, createdAtMs: nowMs - 1000 },
      { id: "tx_failed", type: "CREDIT", source: "TASK_REWARD", status: "FAILED", currencyBucket: "BCP", amount: 90, createdAtMs: nowMs - 1000 },
      { id: "tx_gp", type: "CREDIT", source: "LUDO_MATCH", status: "COMPLETED", currencyBucket: "GAME_POINTS", amount: 90, createdAtMs: nowMs - 1000 },
      { id: "tx_cb", type: "CREDIT", source: "ADMOB_REWARD", status: "COMPLETED", currencyBucket: "BCP", verificationMode: "CLIENT_CALLBACK", ssvVerified: false, amount: 40, createdAtMs: nowMs - 1000 },
      // Outside window
      { id: "tx_old", idempotencyKey: "k_old", type: "CREDIT", source: "TASK_REWARD", status: "COMPLETED", currencyBucket: "BCP", amount: 200, createdAtMs: windowStart - 5000 },
    ],
    windowStart
  );
  // 12 + 8 + 15 + 20 + 5 = 60 BCP across 5 transactions
  assert.deepEqual(agg, { totalBcp: 60, txCount: 5 });
});

test("Five Issues: buildAdminUserEarningsList ranks strictly by eligible BCP transactions (not wallet balance) with search and pagination", () => {
  const users = [
    { userId: "u_rich_wallet", displayName: "Rich Wallet", email: "rich@example.com", accountStatus: "ACTIVE", walletBalance: 9999 },
    { userId: "u_top_earner", displayName: "Top Earner", email: "top@example.com", accountStatus: "ACTIVE", walletBalance: 10 },
    { userId: "u_mid_earner", displayName: "Mid Earner", email: "mid@example.com", accountStatus: "SUSPENDED", walletBalance: 50 },
  ];
  const txs = [
    { id: "a", userId: "u_rich_wallet", type: "CREDIT", source: "REFERRAL_BONUS", status: "COMPLETED", currencyBucket: "BCP", amount: 9000 },
    { id: "b", userId: "u_rich_wallet", type: "CREDIT", source: "FIXED_BCP", status: "COMPLETED", currencyBucket: "BCP", amount: 999 },
    { id: "c", userId: "u_top_earner", idempotencyKey: "c1", type: "CREDIT", source: "TASK_REWARD", status: "COMPLETED", currencyBucket: "BCP", amount: 80 },
    { id: "c_dup", userId: "u_top_earner", idempotencyKey: "c1", type: "CREDIT", source: "TASK_REWARD", status: "COMPLETED", currencyBucket: "BCP", amount: 80 },
    { id: "d", userId: "u_top_earner", type: "CREDIT", source: "QUIZ_REWARD", status: "COMPLETED", currencyBucket: "BCP", amount: 15 },
    { id: "e", userId: "u_mid_earner", type: "CREDIT", source: "SCRATCH_CARD", status: "COMPLETED", currencyBucket: "BCP", amount: 40 },
  ];

  const page1 = buildAdminUserEarningsList(users, txs, { page: 1, limit: 2 });
  assert.equal(page1.totalCount, 3);
  assert.equal(page1.hasMore, true);
  assert.deepEqual(page1.entries.map((r) => [r.userId, r.eligibleBcpEarned, r.txCount, r.walletBalance]), [
    ["u_top_earner", 95, 2, 10],
    ["u_mid_earner", 40, 1, 50],
  ]);

  const page2 = buildAdminUserEarningsList(users, txs, { page: 2, limit: 2 });
  assert.equal(page2.hasMore, false);
  assert.deepEqual(page2.entries.map((r) => [r.userId, r.eligibleBcpEarned, r.walletBalance]), [
    ["u_rich_wallet", 0, 9999],
  ]);

  const searched = buildAdminUserEarningsList(users, txs, { search: "mid@example" });
  assert.equal(searched.totalCount, 1);
  assert.equal(searched.entries[0].userId, "u_mid_earner");
});

test("Five Issues: resolveQuizRewardRule accepts snake_case reward_bcp and still rejects zero or invalid configs", () => {
  const snakeWithKey = resolveQuizRewardRule(
    JSON.stringify({ games: [{ gameKey: "quiz", enabled: true, reward_bcp: 15 }] })
  );
  assert.equal(snakeWithKey.ok, true);
  assert.equal(snakeWithKey.rewardBcp, 15);

  const snakeZero = resolveQuizRewardRule(
    JSON.stringify({ games: [{ gameKey: "quiz", enabled: true, reward_bcp: 0 }] })
  );
  assert.equal(snakeZero.ok, false);
  assert.equal(snakeZero.status, 400);
});

test("Five Issues: YouTube watch session enforces active playback, clamps skip deltas, rejects premature completion, and honors terminal states", () => {
  const startMs = Date.parse("2026-12-30T12:00:00Z");
  let session = {
    status: "ACTIVE",
    startedAtMs: startMs,
    lastHeartbeatAtMs: startMs,
    lastPlaying: false,
    accumulatedPlayedMs: 0,
    requiredSeconds: 60,
    expiresAtMs: startMs + 30 * 60 * 1000,
    lastPlayerTimeSeconds: 0,
  };

  // While paused/buffering (lastPlaying=false), even after 10s wall time, zero active ms accrue.
  const pausedBeat = advanceYouTubeWatchSession(session, { isPlaying: false, nowMs: startMs + 10_000, playerTimeSeconds: 0 });
  assert.equal(pausedBeat.ok, true);
  assert.equal(pausedBeat.deltaCreditedMs, 0);
  assert.equal(pausedBeat.nextAccumulatedPlayedMs, 0);

  // First transition to playing credits 0 for the prior paused window, starts tracking.
  const startPlay = advanceYouTubeWatchSession(
    { ...session, lastHeartbeatAtMs: startMs + 10_000, lastPlaying: false },
    { isPlaying: true, nowMs: startMs + 10_000, playerTimeSeconds: 0 }
  );
  assert.equal(startPlay.deltaCreditedMs, 0);
  assert.equal(startPlay.nextLastPlaying, true);
  session = {
    ...session,
    lastHeartbeatAtMs: startPlay.nextLastHeartbeatAtMs,
    lastPlaying: startPlay.nextLastPlaying,
    accumulatedPlayedMs: startPlay.nextAccumulatedPlayedMs,
    lastPlayerTimeSeconds: 0,
  };

  // Trying to cheat with a huge 120s gap between heartbeats clamps delta to YOUTUBE_WATCH_HEARTBEAT_MAX_MS (15s).
  const hugeGap = advanceYouTubeWatchSession(session, { isPlaying: true, nowMs: startMs + 130_000, playerTimeSeconds: 120 });
  assert.equal(hugeGap.ok, true);
  assert.equal(hugeGap.deltaCreditedMs, YOUTUBE_WATCH_HEARTBEAT_MAX_MS);
  assert.equal(hugeGap.readyToComplete, false);
  assert.equal(hugeGap.remainingSeconds, 45);

  // Rewind attempt (< -0.5s delta) caps credited ms to <= 1000ms.
  const rewindBeat = advanceYouTubeWatchSession(
    { ...session, lastHeartbeatAtMs: startMs + 15_000, lastPlaying: true, lastPlayerTimeSeconds: 10 },
    { isPlaying: true, nowMs: startMs + 25_000, playerTimeSeconds: 2 }
  );
  assert.equal(rewindBeat.deltaCreditedMs, 1000);

  // Premature complete rejected
  const premature = evaluateYouTubeWatchCompletion(session, startMs + 20_000);
  assert.equal(premature.ok, false);
  assert.equal(premature.status, 400);

  // Four valid 15s active beats reach 60s -> completion succeeds
  let t = startMs;
  session = {
    status: "ACTIVE",
    startedAtMs: startMs,
    lastHeartbeatAtMs: startMs,
    lastPlaying: true,
    accumulatedPlayedMs: 0,
    requiredSeconds: 60,
    expiresAtMs: startMs + 30 * 60 * 1000,
    lastPlayerTimeSeconds: 0,
  };
  for (let i = 1; i <= 4; i++) {
    t += 15_000;
    const step = advanceYouTubeWatchSession(session, { isPlaying: true, nowMs: t, playerTimeSeconds: i * 15 });
    assert.equal(step.ok, true);
    session = {
      ...session,
      lastHeartbeatAtMs: step.nextLastHeartbeatAtMs,
      lastPlaying: step.nextLastPlaying,
      accumulatedPlayedMs: step.nextAccumulatedPlayedMs,
      lastPlayerTimeSeconds: i * 15,
    };
  }
  assert.equal(session.accumulatedPlayedMs, 60_000);
  assert.equal(evaluateYouTubeWatchCompletion(session, t).ok, true);

  // Terminal states (REWARDED, CANCELLED, expired) reject further heartbeats and completions
  const rewardedRes = advanceYouTubeWatchSession({ ...session, status: "REWARDED" }, { isPlaying: true, nowMs: t + 1000 });
  assert.equal(rewardedRes.ok, false);
  assert.equal(rewardedRes.status, 409);
  const rewardedComplete = evaluateYouTubeWatchCompletion({ ...session, status: "REWARDED" }, t + 1000);
  assert.equal(rewardedComplete.ok, false);
  assert.equal(rewardedComplete.status, 409);

  const cancelledBeat = advanceYouTubeWatchSession({ ...session, status: "CANCELLED" }, { isPlaying: true, nowMs: t + 1000 });
  assert.equal(cancelledBeat.ok, false);
  assert.equal(cancelledBeat.status, 400);

  const expiredBeat = advanceYouTubeWatchSession(session, { isPlaying: true, nowMs: session.expiresAtMs + 1000 });
  assert.equal(expiredBeat.ok, false);
  assert.equal(expiredBeat.status, 410);
});

test("Five Issues: handleAdminChampionDelete checks Firestore delete status and does not fake success", async () => {
  const fs = await import("node:fs");
  const path = await import("node:path");
  const repoRoot = path.resolve(path.dirname(new URL(import.meta.url).pathname), "../../..");
  const workerSrc = fs.readFileSync(path.join(repoRoot, "backend/cloudflare-worker/src/index.ts"), "utf8");
  const start = workerSrc.indexOf("async function handleAdminChampionDelete(");
  assert.ok(start > 0, "Expected handleAdminChampionDelete");
  const body = workerSrc.slice(start, start + 1800);
  assert.ok(body.includes("if (!delRes.ok)"), "handleAdminChampionDelete must check delRes.ok");
  assert.ok(body.includes("delRes.status === 404"), "handleAdminChampionDelete must return 404 when missing");
});
