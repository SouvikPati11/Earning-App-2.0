const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";
const ADMIN_UID = "admin_uid_001";
const ADMIN_EMAIL = "souvikpati22@gmail.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 2000) {
  return new Date(Date.now() - msOffset);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users are denied across protected collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("wallets").doc(ALICE_UID).get());
  await assertFails(unauth.collection("transactions").get());
  await assertFails(unauth.collection("tasks").get());
  await assertFails(unauth.collection("withdrawals").get());
  await assertFails(unauth.collection("ludo_rooms").get());
  await assertFails(unauth.collection("admins").doc(ALICE_UID).get());
  await assertFails(unauth.collection("audit_logs").get());
});

test("User profile creation, PII isolation, and self-escalation denial", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();

  const ts = pastDate(5000);
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      accountStatus: "ACTIVE",
      ludoWins: 0,
      ludoMatchesPlayed: 0,
      totalBcpEarned: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Cross-user PII read denied
  await assertFails(bob.collection("users").doc(ALICE_UID).get());

  // User cannot change accountStatus or grant admin role
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      accountStatus: "SUSPENDED",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("admins").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      role: "SUPER_ADMIN",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Spoofed unverified admin email is rejected; verified bootstrap admin succeeds", async () => {
  const spoofAdmin = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_EMAIL,
    email_verified: false,
  }).firestore();
  const otherVerifiedUser = testEnv.authenticatedContext("other_verified_uid", {
    email: "souvikpatiofficial@gmail.com",
    email_verified: true,
  }).firestore();
  const randomVerifiedUser = testEnv.authenticatedContext("random_verified_uid", {
    email: "someoneelse@gmail.com",
    email_verified: true,
  }).firestore();
  const realAdmin = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  const ts = pastDate(5000);
  await assertFails(
    spoofAdmin.collection("admins").doc("spoof_uid").set({
      userId: "spoof_uid",
      email: ADMIN_EMAIL,
      role: "SUPER_ADMIN",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    otherVerifiedUser.collection("admins").doc("other_verified_uid").set({
      userId: "other_verified_uid",
      email: "souvikpatiofficial@gmail.com",
      role: "SUPER_ADMIN",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    randomVerifiedUser.collection("admins").doc("random_verified_uid").set({
      userId: "random_verified_uid",
      email: "someoneelse@gmail.com",
      role: "SUPER_ADMIN",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    realAdmin.collection("admins").doc(ADMIN_UID).set({
      userId: ADMIN_UID,
      email: ADMIN_EMAIL,
      role: "SUPER_ADMIN",
      active: true,
      permissions: ["ALL"],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    otherVerifiedUser.collection("admins").doc(ADMIN_UID).delete()
  );
  await assertFails(
    realAdmin.collection("admins").doc(ADMIN_UID).delete()
  );
});

test("Single BCP Wallet invariants, AdMob non-cashable enforcement, and ledger query parity", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  // Non-zero initial wallet must fail
  await assertFails(
    alice.collection("wallets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      totalBalance: 500,
      eligibleBalance: 500,
      nonCashableBalance: 0,
      pendingReserved: 0,
      lifetimeEarned: 500,
      lifetimeWithdrawn: 0,
      updatedAt: ts,
    })
  );

  // Valid zero-balance wallet creation
  await assertSucceeds(
    alice.collection("wallets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      totalBalance: 0,
      eligibleBalance: 0,
      nonCashableBalance: 0,
      pendingReserved: 0,
      lifetimeEarned: 0,
      lifetimeWithdrawn: 0,
      updatedAt: ts,
    })
  );

  // Client wallet updates are denied (backend service account & Admin only)
  await assertFails(
    alice.collection("wallets").doc(ALICE_UID).update({
      totalBalance: 100,
      eligibleBalance: 50,
      nonCashableBalance: 10,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("wallets").doc(ALICE_UID).update({
      totalBalance: 100,
      eligibleBalance: 0,
      nonCashableBalance: 100,
      lifetimeEarned: 100,
      updatedAt: pastDate(1000),
    })
  );

  // Direct client writes to ad_rewards and checkins are strictly denied (Worker only)
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("ad_rewards").doc("ad_1").set({
      userId: ALICE_UID,
      dateKey: "2026-12-07",
      adUnitId: "ca-app-pub-3940256099942544/5224354917",
      rewardBcp: 25,
      withdrawableEligible: true,
      idempotencyKey: "ad_idem_1",
      createdAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("ad_rewards").doc("ad_1").set({
      userId: ALICE_UID,
      dateKey: "2026-12-07",
      adUnitId: "ca-app-pub-3940256099942544/5224354917",
      rewardBcp: 25,
      withdrawableEligible: false,
      idempotencyKey: "ad_idem_1",
      createdAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("checkins").doc("2026-12-07").set({
      userId: ALICE_UID,
      dateKey: "2026-12-07",
      streakDay: 1,
      rewardBcp: 20,
      createdAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("checkins").doc("2026-12-07").get()
  );
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("checkins").doc("2026-12-07").get()
  );

  // Direct client transaction ledger creation is strictly denied
  await assertFails(
    alice.collection("transactions").doc("tx_1").set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "DAILY_CHECKIN",
      amount: 20,
      withdrawableEligible: false,
      status: "COMPLETED",
      description: "Day 1 check-in bonus",
      idempotencyKey: "checkin_2026-12-07",
      balanceAfter: 20,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("transactions").doc("tx_2").set({
      userId: ALICE_UID,
      type: "ADJUSTMENT",
      source: "ADMIN_ADJUSTMENT",
      amount: 5000,
      withdrawableEligible: true,
      status: "COMPLETED",
      description: "Fake adjustment",
      idempotencyKey: "fake_adj",
      balanceAfter: 5020,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("transactions").doc("tx_ad_bad").set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "ADMOB_REWARD",
      amount: 20,
      withdrawableEligible: true,
      status: "COMPLETED",
      description: "Invalid withdrawable ad reward",
      idempotencyKey: "ad_bad_1",
      balanceAfter: 40,
      createdAt: pastDate(900),
      updatedAt: pastDate(900),
    })
  );

  // Seed tx_1 via backend privilege and verify filtered read succeeds, unfiltered & cross-user fail
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("transactions").doc("tx_1").set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "DAILY_CHECKIN",
      amount: 20,
      withdrawableEligible: false,
      status: "COMPLETED",
      description: "Day 1 check-in bonus",
      idempotencyKey: "checkin_2026-12-07",
      balanceAfter: 20,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    });
  });

  await assertSucceeds(
    alice.collection("transactions").where("userId", "==", ALICE_UID).get()
  );
  await assertFails(alice.collection("transactions").get());
  await assertFails(bob.collection("transactions").doc("tx_1").get());
});

test("Tasks, task submissions, withdrawals, and admin workflow enforcement", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const ts = pastDate(5000);

  // Regular user cannot create task
  await assertFails(
    alice.collection("tasks").doc("task_1").set({
      title: "Unauthorized Task",
      description: "Should fail",
      instructions: "Do nothing",
      category: "SURVEY",
      rewardBcp: 100,
      withdrawableEligible: true,
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Admin creates task
  await assertSucceeds(
    admin.collection("tasks").doc("task_1").set({
      title: "Verified Sponsor Survey",
      description: "Complete product survey",
      instructions: "Visit partner link and enter confirmation code",
      category: "SPONSORED",
      rewardBcp: 250,
      withdrawableEligible: true,
      requiresReference: true,
      requiresUrl: false,
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // User submits task
  await assertSucceeds(
    alice.collection("task_submissions").doc("sub_1").set({
      userId: ALICE_UID,
      taskId: "task_1",
      taskTitle: "Verified Sponsor Survey",
      rewardBcp: 250,
      withdrawableEligible: true,
      answerText: "Completed survey",
      referenceNumber: "REF-991",
      status: "PENDING",
      createdAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );

  // User cannot self-approve
  await assertFails(
    alice.collection("task_submissions").doc("sub_1").update({
      status: "APPROVED",
      updatedAt: pastDate(1000),
    })
  );

  // Admin approves
  await assertSucceeds(
    admin.collection("task_submissions").doc("sub_1").update({
      status: "APPROVED",
      reviewNote: "Verified reference",
      reviewedBy: ADMIN_UID,
      updatedAt: pastDate(1000),
    })
  );

  // Direct client withdrawal creation is strictly denied (trusted Worker only)
  await assertFails(
    alice.collection("withdrawals").doc("wd_1").set({
      userId: ALICE_UID,
      method: "UPI",
      amountBcp: 500,
      feeBcp: 10,
      netBcp: 490,
      exchangeRateAtRequest: 0.1,
      currencyCode: "INR",
      estimatedPayoutAmount: 49.0,
      paymentDetails: "alice@upi",
      status: "REQUESTED",
      idempotencyKey: "wd_idem_1",
      createdAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );

  // Seed withdrawal as backend Worker
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("withdrawals").doc("wd_1").set({
      userId: ALICE_UID,
      method: "UPI",
      amountBcp: 500,
      feeBcp: 10,
      netBcp: 490,
      exchangeRateAtRequest: 0.1,
      currencyCode: "INR",
      estimatedPayoutAmount: 49.0,
      paymentDetails: "alice@upi",
      status: "REQUESTED",
      idempotencyKey: "wd_idem_1",
      createdAt: pastDate(2000),
      updatedAt: pastDate(2000),
    });
  });

  // User cannot mark withdrawal PAID
  await assertFails(
    alice.collection("withdrawals").doc("wd_1").update({
      status: "PAID",
      paymentReference: "FAKE_UTR",
      updatedAt: pastDate(1000),
    })
  );

  // Admin marks withdrawal PAID
  await assertSucceeds(
    admin.collection("withdrawals").doc("wd_1").update({
      status: "PAID",
      paymentReference: "UTR8839201",
      adminNote: "Settled via UPI",
      paidAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
});

test("Ludo room visibility, active player move authorization, and leaderboard", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const carol = testEnv.authenticatedContext("carol_uid").firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    alice.collection("ludo_rooms").doc("room_1").set({
      roomCode: "LUDO42",
      hostUserId: ALICE_UID,
      mode: "TWO_PLAYER",
      visibility: "PRIVATE",
      entryFeeBcp: 0,
      rewardBcp: 0,
      freePlay: true,
      status: "WAITING",
      playerUids: [ALICE_UID],
      playerNames: { [ALICE_UID]: "Alice" },
      currentTurnIndex: 0,
      lastDiceValue: 0,
      awaitingMove: false,
      consecutiveSixes: 0,
      tokensJson: "{}",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Private room hidden from non-members in list query
  await assertSucceeds(
    alice.collection("ludo_rooms").where("playerUids", "array-contains", ALICE_UID).get()
  );
  await assertFails(carol.collection("ludo_rooms").get());

  // Bob joins and room starts
  await assertSucceeds(
    bob.collection("ludo_rooms").doc("room_1").update({
      playerUids: [ALICE_UID, BOB_UID],
      playerNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      status: "ACTIVE",
      updatedAt: pastDate(2000),
    })
  );

  // Carol (not in room) cannot mutate active game
  await assertFails(
    carol.collection("ludo_rooms").doc("room_1").update({
      lastDiceValue: 6,
      updatedAt: pastDate(1000),
    })
  );

  // Alice rolls dice
  await assertSucceeds(
    alice.collection("ludo_rooms").doc("room_1").update({
      lastDiceValue: 6,
      awaitingMove: true,
      consecutiveSixes: 1,
      updatedAt: pastDate(1000),
    })
  );
});

test("App Config and Task edit/delete admin enforcement", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const ts = pastDate(3000);

  // Regular user cannot update app_config
  await assertFails(
    alice.collection("app_settings").doc("app_config").set({
      settingKey: "app_config",
      payloadJson: '{"maintenanceMode":true}',
      updatedBy: ALICE_UID,
      updatedAt: ts,
    })
  );

  // Admin writes app_config and Alice can read it
  await assertSucceeds(
    admin.collection("app_settings").doc("app_config").set({
      settingKey: "app_config",
      payloadJson: '{"maintenanceMode":false,"accentThemePreset":"OCEAN_BLUE"}',
      updatedBy: ADMIN_UID,
      updatedAt: ts,
    })
  );
  await assertSucceeds(alice.collection("app_settings").doc("app_config").get());

  // Admin creates, updates, and deletes task; user denied
  await assertSucceeds(
    admin.collection("tasks").doc("task_edit_1").set({
      title: "Original Task",
      description: "Desc",
      instructions: "Instr",
      category: "QUIZ",
      rewardBcp: 50,
      withdrawableEligible: true,
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(alice.collection("tasks").doc("task_edit_1").delete());
  await assertSucceeds(
    admin.collection("tasks").doc("task_edit_1").update({
      title: "Updated Task",
      description: "Desc",
      instructions: "Instr",
      category: "QUIZ",
      rewardBcp: 75,
      withdrawableEligible: true,
      active: false,
      createdAt: ts,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(admin.collection("tasks").doc("task_edit_1").delete());
});

test("Game Points isolation and anti-fraud referral rules enforcement", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(4000);

  // Wallet zero initialization + LUDO_MATCH withdrawableEligible=true blocked
  await assertSucceeds(
    alice.collection("wallets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      totalBalance: 0,
      eligibleBalance: 0,
      nonCashableBalance: 0,
      gamePointsBalance: 0,
      pendingReserved: 0,
      lifetimeEarned: 0,
      lifetimeWithdrawn: 0,
      updatedAt: ts,
    })
  );

  // User cannot convert game points increase into eligibleBalance increase
  await assertFails(
    alice.collection("wallets").doc(ALICE_UID).update({
      gamePointsBalance: 20,
      eligibleBalance: 20,
      totalBalance: 20,
      updatedAt: pastDate(1000),
    })
  );

  await assertFails(
    alice.collection("transactions").doc("tx_ludo_bad").set({
      userId: ALICE_UID,
      type: "LUDO_REWARD",
      source: "LUDO_MATCH",
      amount: 20,
      withdrawableEligible: true,
      currencyBucket: "GAME_POINTS",
      status: "COMPLETED",
      description: "Illegal cashable Ludo reward",
      idempotencyKey: "ludo_bad_1",
      balanceAfter: 20,
      createdAt: pastDate(900),
      updatedAt: pastDate(900),
    })
  );

  // Referral code registration & anti-self-referral enforcement
  await assertSucceeds(
    bob.collection("referral_codes").doc("BCPBOB123").set({
      referralCode: "BCPBOB123",
      userId: BOB_UID,
      displayName: "Bob",
      createdAt: ts,
    })
  );

  // Direct client referral creation is strictly denied (Worker only)
  await assertFails(
    bob.collection("referrals").doc(BOB_UID).set({
      referrerUserId: BOB_UID,
      referredUserId: BOB_UID,
      referredUserName: "Bob",
      referralCode: "BCPBOB123",
      referrerRewardBcp: 30,
      refereeRewardBcp: 20,
      withdrawableEligible: false,
      status: "PENDING_REFERRER_CLAIM",
      createdAt: pastDate(500),
    })
  );
  await assertFails(
    alice.collection("referrals").doc(ALICE_UID).set({
      referrerUserId: BOB_UID,
      referredUserId: ALICE_UID,
      referredUserName: "Alice",
      referralCode: "BCPBOB123",
      referrerRewardBcp: 30,
      refereeRewardBcp: 20,
      withdrawableEligible: false,
      status: "PENDING_REFERRER_CLAIM",
      createdAt: pastDate(500),
    })
  );
  await assertFails(
    alice.collection("referrals").doc(ALICE_UID).set({
      referrerUserId: BOB_UID,
      referredUserId: ALICE_UID,
      referredUserName: "Alice",
      referralCode: "BCPBOB123",
      referrerRewardBcp: 30,
      refereeRewardBcp: 20,
      withdrawableEligible: false,
      status: "PENDING_REFERRER_CLAIM",
      createdAt: pastDate(200),
    })
  );
});

test("Unity Ad & Winner Ad Bonus non-cashable rules, ad_cooldowns, and single Winner Ad claim", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(4000);

  // UNITY_AD_REWARD and WINNER_AD_BONUS claiming withdrawableEligible=true must be rejected
  await assertFails(
    alice.collection("transactions").doc("tx_unity_bad").set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "UNITY_AD_REWARD",
      amount: 20,
      withdrawableEligible: true,
      status: "COMPLETED",
      description: "Illegal withdrawable Unity ad",
      idempotencyKey: "unity_bad_1",
      balanceAfter: 20,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    alice.collection("transactions").doc("tx_winad_bad").set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "WINNER_AD_BONUS",
      amount: 15,
      withdrawableEligible: true,
      status: "COMPLETED",
      description: "Illegal withdrawable winner bonus",
      idempotencyKey: "winad_bad_1",
      balanceAfter: 35,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Direct client writes to ad_cooldowns, winner_ad_claims, minigame_claims, quiz_claims are strictly denied (Worker only)
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("ad_cooldowns").doc("watch_ad").set({
      userId: ALICE_UID,
      featureKey: "watch_ad",
      dateKey: "2026-12-10",
      dailyCount: 1,
      totalCount: 1,
      lastAdNumber: 1,
      cooldownSecondsApplied: 20,
      cooldownUntilMillis: Date.now() + 20000,
      lastAdWatchedAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("ad_cooldowns").doc("watch_ad").get()
  );
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("ad_cooldowns").doc("watch_ad").get()
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("winner_ad_claims").doc("room_win_1").set({
      userId: ALICE_UID,
      roomId: "room_win_1",
      rewardBcp: 15,
      adNetwork: "UNITY",
      idempotencyKey: "win_ad_room_win_1",
      createdAt: ts,
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("minigame_claims").doc("mg_1").set({
      userId: ALICE_UID,
      gameKey: "tap_blitz",
      rewardBcp: 10,
      createdAt: ts,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("minigame_claims").doc("mg_1").get()
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("quiz_claims").doc("qz_1").set({
      userId: ALICE_UID,
      questionId: "q1",
      rewardBcp: 10,
      createdAt: ts,
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("quiz_claims").doc("qz_1").get()
  );
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("quiz_claims").doc("qz_1").get()
  );
});

test("Single-use ad_claims replay protection and ALERT announcement priority", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const ts = pastDate(3000);

  // Direct client ad_claims creation is strictly denied (server-controlled only)
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("ad_claims").doc("claim_xyz_1").set({
      userId: ALICE_UID,
      claimId: "claim_xyz_1",
      featureKey: "spin_wheel",
      rewardBcp: 25,
      createdAt: ts,
    })
  );

  // Seed via trusted backend privilege
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).collection("ad_claims").doc("claim_xyz_1").set({
      userId: ALICE_UID,
      claimId: "claim_xyz_1",
      featureKey: "spin_wheel",
      rewardBcp: 25,
      createdAt: ts,
    });
  });

  // Owner can read; replay, mutation, delete, and cross-user read are denied
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("ad_claims").doc("claim_xyz_1").get()
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("ad_claims").doc("claim_xyz_1").update({
      rewardBcp: 50,
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("ad_claims").doc("claim_xyz_1").delete()
  );
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("ad_claims").doc("claim_xyz_1").get()
  );

  // Admin can publish ALERT announcement
  await assertSucceeds(
    admin.collection("announcements").doc("ann_alert_1").set({
      title: "Maintenance Window",
      body: "Scheduled update tonight.",
      priority: "ALERT",
      active: true,
      createdBy: ADMIN_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Admin creates AUTOMATIC task and link-only campaign
  await assertSucceeds(
    admin.collection("tasks").doc("task_auto_1").set({
      title: "Auto Verified Link",
      description: "Open partner guide",
      instructions: "Visit partner guide",
      category: "GENERAL",
      rewardBcp: 35,
      withdrawableEligible: true,
      verificationMode: "AUTOMATIC",
      requiresScreenshot: false,
      requiresText: false,
      externalUrl: "https://example.com",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Client cannot self-approve task submissions (even AUTOMATIC); must submit PENDING
  await assertFails(
    alice.collection("task_submissions").doc(`auto_${ALICE_UID}_task_auto_1`).set({
      userId: ALICE_UID,
      taskId: "task_auto_1",
      taskTitle: "Auto Verified Link",
      rewardBcp: 35,
      withdrawableEligible: true,
      verificationMode: "AUTOMATIC",
      answerText: "",
      status: "APPROVED",
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    alice.collection("task_submissions").doc(`auto_${ALICE_UID}_task_auto_1`).set({
      userId: ALICE_UID,
      taskId: "task_auto_1",
      taskTitle: "Auto Verified Link",
      rewardBcp: 35,
      withdrawableEligible: true,
      verificationMode: "AUTOMATIC",
      answerText: "",
      status: "PENDING",
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );
  // Spoofing wrong rewardBcp fails
  await assertFails(
    alice.collection("task_submissions").doc("spoof_auto").set({
      userId: ALICE_UID,
      taskId: "task_auto_1",
      taskTitle: "Auto Verified Link",
      rewardBcp: 350,
      withdrawableEligible: true,
      verificationMode: "AUTOMATIC",
      answerText: "",
      status: "PENDING",
      createdAt: pastDate(500),
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    admin.collection("campaigns").doc("cmp_link_1").set({
      title: "Campus Scholarship Fair",
      description: "Explore partner scholarship links.",
      externalUrl: "https://example.com/fair",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("End-to-end referral apply, privacy isolation, anti-circular, duplicate block, settlement & history", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const CHARLIE_UID = "charlie_789";
  const charlie = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(5000);

  // Seed Bob, Alice, and Charlie profiles, wallets, and referral codes
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    for (const [uid, name, code] of [
      [BOB_UID, "Bob", "BCPBOB1"],
      [ALICE_UID, "Alice", "BCPALI1"],
      [CHARLIE_UID, "Charlie", "BCPCHA1"],
    ]) {
      await db.collection("users").doc(uid).set({
        userId: uid,
        displayName: name,
        referralCode: code,
        referralCount: 0,
        accountStatus: "ACTIVE",
        ludoWins: 0,
        ludoMatchesPlayed: 0,
        totalBcpEarned: 0,
        createdAt: ts,
        updatedAt: ts,
      });
      await db.collection("wallets").doc(uid).set({
        userId: uid,
        totalBalance: 0,
        eligibleBalance: 0,
        nonCashableBalance: 0,
        gamePointsBalance: 0,
        pendingReserved: 0,
        lifetimeEarned: 0,
        lifetimeWithdrawn: 0,
        updatedAt: ts,
      });
      await db.collection("referral_codes").doc(code).set({
        referralCode: code,
        userId: uid,
        displayName: name,
        createdAt: ts,
      });
    }
  });

  // Unauthenticated access denied
  await assertFails(unauth.collection("referral_codes").doc("BCPBOB1").get());
  await assertFails(unauth.collection("referrals").where("referrerUserId", "==", BOB_UID).get());

  // Cross-user private docs remain strictly denied
  await assertFails(alice.collection("users").doc(BOB_UID).get());
  await assertFails(alice.collection("referrals").doc(BOB_UID).get());
  await assertFails(alice.collection("transactions").doc(`tx_ref_referee_${BOB_UID}`).get());
  await assertFails(alice.collection("referrals").get());
  await assertFails(alice.collection("referral_payouts").get());

  // Empty Referral History queries succeed for authenticated owner
  await assertSucceeds(bob.collection("referrals").where("referrerUserId", "==", BOB_UID).get());
  await assertSucceeds(bob.collection("referral_payouts").where("referrerUserId", "==", BOB_UID).get());

  // Pre-transaction existence checks for Alice's own non-existent referral & tx docs succeed
  await assertSucceeds(alice.collection("referrals").doc(ALICE_UID).get());
  await assertSucceeds(alice.collection("transactions").doc(`tx_ref_referee_${ALICE_UID}`).get());

  // Direct client referral, payout, and user referral/earnings mutations are strictly denied (Worker only)
  await assertFails(
    alice.collection("referrals").doc(ALICE_UID).set({
      referrerUserId: BOB_UID,
      referredUserId: ALICE_UID,
      referredUserName: "Alice",
      referralCode: "BCPBOB1",
      level: 1,
      referrerRewardBcp: 100,
      refereeRewardBcp: 20,
      withdrawableEligible: false,
      status: "PENDING_REFERRER_CLAIM",
      createdAt: ts,
    })
  );
  await assertFails(
    alice.collection("referral_payouts").doc(`payout_${ALICE_UID}_L1`).set({
      referrerUserId: BOB_UID,
      referredUserId: ALICE_UID,
      referredUserName: "Alice",
      referralCode: "BCPBOB1",
      level: 1,
      referrerRewardBcp: 100,
      refereeRewardBcp: 20,
      withdrawableEligible: false,
      status: "PENDING_REFERRER_CLAIM",
      createdAt: ts,
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      referredBy: BOB_UID,
      referredByCode: "BCPBOB1",
      referralChain: [BOB_UID],
      totalBcpEarned: 20,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("wallets").doc(ALICE_UID).update({
      totalBalance: 20,
      eligibleBalance: 0,
      nonCashableBalance: 20,
      lifetimeEarned: 20,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("transactions").doc(`tx_ref_referee_${ALICE_UID}`).set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "REFERRAL_BONUS",
      amount: 20,
      withdrawableEligible: false,
      currencyBucket: "BCP",
      status: "COMPLETED",
      description: "Welcome referral bonus (code BCPBOB1)",
      referenceId: "BCPBOB1",
      idempotencyKey: `ref_referee_${ALICE_UID}`,
      balanceAfter: 20,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );

  // Seed referral docs as backend Worker and verify privacy isolation & client update denial
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("referrals").doc(ALICE_UID).set({
      referrerUserId: BOB_UID,
      referredUserId: ALICE_UID,
      referredUserName: "Alice",
      referralCode: "BCPBOB1",
      level: 1,
      referrerRewardBcp: 100,
      refereeRewardBcp: 20,
      withdrawableEligible: false,
      status: "PENDING_REFERRER_CLAIM",
      createdAt: ts,
    });
    await db.collection("referral_payouts").doc(`payout_${ALICE_UID}_L1`).set({
      referrerUserId: BOB_UID,
      referredUserId: ALICE_UID,
      referredUserName: "Alice",
      referralCode: "BCPBOB1",
      level: 1,
      referrerRewardBcp: 100,
      refereeRewardBcp: 20,
      withdrawableEligible: false,
      status: "PENDING_REFERRER_CLAIM",
      createdAt: ts,
    });
    await db.collection("users").doc(CHARLIE_UID).update({
      referredBy: ALICE_UID,
      referredByCode: "BCPALI1",
      referralChain: [ALICE_UID, BOB_UID],
      updatedAt: ts,
    });
  });

  // Bob reads his own referral history, cannot directly mutate status to CREDITED
  await assertSucceeds(bob.collection("referrals").where("referrerUserId", "==", BOB_UID).get());
  await assertSucceeds(bob.collection("referral_payouts").where("referrerUserId", "==", BOB_UID).get());
  await assertSucceeds(bob.collection("transactions").doc(`tx_ref_L1_${ALICE_UID}_${BOB_UID}`).get());
  await assertSucceeds(bob.collection("transactions").doc(`tx_ref_comm_demo_L1_${BOB_UID}`).get());
  await assertSucceeds(bob.collection("transactions").doc(`tx_ref_host_${BOB_UID}_${ALICE_UID}`).get());
  await assertFails(
    bob.collection("referral_payouts").doc(`payout_${ALICE_UID}_L1`).update({ status: "CREDITED" })
  );
  await assertFails(
    bob.collection("referrals").doc(ALICE_UID).update({ status: "CREDITED" })
  );
  // Cross-user referral and tx reads remain denied
  await assertFails(charlie.collection("referrals").doc(ALICE_UID).get());
  await assertFails(
    alice.collection("transactions").doc(`tx_ref_L1_${ALICE_UID}_${BOB_UID}`).get()
  );
  await assertFails(
    alice.collection("transactions").doc(`tx_ref_host_${BOB_UID}_${ALICE_UID}`).get()
  );
});

test("Scratch Card claim flow: own non-existent tx pre-read, +30 BCP credit, isolation & replay protection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);
  const roundId = "a1b2c3d4e5f6";
  const idemKey = `scratch_${ALICE_UID}_${roundId}`;
  const txId = `tx_${idemKey}`;
  const claimId = `ad_${ALICE_UID}_2026-12-16_deadbeef1234`;

  // Seed Alice with 20 BCP wallet balance matching the reported production state
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      accountStatus: "ACTIVE",
      ludoWins: 0,
      ludoMatchesPlayed: 0,
      totalBcpEarned: 20,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("wallets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      totalBalance: 20,
      eligibleBalance: 0,
      nonCashableBalance: 20,
      pendingReserved: 0,
      lifetimeEarned: 20,
      lifetimeWithdrawn: 0,
      updatedAt: ts,
    });
    await db.collection("app_settings").doc("referral").set({
      settingKey: "referral",
      payloadJson: "{}",
      updatedBy: ADMIN_UID,
      updatedAt: ts,
    });
  });

  // Pre-transaction existence checks for Alice's own non-existent scratch docs succeed
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("scratch_sessions").doc(idemKey).get());
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("ad_claims").doc(claimId).get());
  await assertSucceeds(alice.collection("transactions").doc(txId).get());
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("ad_cooldowns").doc("scratch").get());
  await assertSucceeds(alice.collection("app_settings").doc("referral").get());

  // Cross-user and unauthenticated probes on Alice's scratch tx ID remain strictly denied
  await assertFails(bob.collection("transactions").doc(txId).get());
  await assertFails(unauth.collection("transactions").doc(txId).get());
  await assertFails(alice.collection("transactions").doc(`tx_scratch_${BOB_UID}_${roundId}`).get());

  // Direct client ad_claims, wallet, and transaction writes are denied (backend Worker only)
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("ad_claims").doc(claimId).set({
      userId: ALICE_UID,
      claimId,
      featureKey: "scratch_card",
      rewardBcp: 30,
      createdAt: pastDate(1000),
    })
  );
  // Direct client scratch_sessions, ad_cooldowns, user earnings, wallet, and transaction writes are strictly denied (Worker only)
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("scratch_sessions").doc(idemKey).set({
      userId: ALICE_UID,
      dateKey: "2026-12-16",
      rewardBcp: 30,
      verifiedByBackend: false,
      createdAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("ad_cooldowns").doc("scratch").set({
      userId: ALICE_UID,
      featureKey: "scratch",
      dateKey: "2026-12-16",
      dailyCount: 1,
      totalCount: 1,
      lastAdNumber: 1,
      cooldownSecondsApplied: 30,
      cooldownUntilMillis: Date.now() + 30000,
      lastAdWatchedAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("wallets").doc(ALICE_UID).update({
      totalBalance: 50,
      eligibleBalance: 0,
      nonCashableBalance: 50,
      lifetimeEarned: 50,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      totalBcpEarned: 50,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("transactions").doc(txId).set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "SCRATCH_CARD",
      amount: 30,
      withdrawableEligible: false,
      status: "COMPLETED",
      description: "Scratch Card reward (+30 BCP)",
      referenceId: idemKey,
      idempotencyKey: idemKey,
      balanceAfter: 50,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );

  // Seed backend-committed tx and verify isolation + immutability
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("transactions").doc(txId).set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "SCRATCH_CARD",
      amount: 30,
      withdrawableEligible: false,
      status: "COMPLETED",
      description: "Scratch Card reward (+30 BCP)",
      referenceId: idemKey,
      idempotencyKey: idemKey,
      balanceAfter: 50,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    });
  });

  // Replay / duplicate session and cross-user read of existing tx are strictly denied
  await assertFails(bob.collection("transactions").doc(txId).get());
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("scratch_sessions").doc(idemKey).set({
      userId: ALICE_UID,
      dateKey: "2026-12-16",
      rewardBcp: 30,
      verifiedByBackend: false,
      createdAt: pastDate(500),
    })
  );
  await assertFails(
    alice.collection("transactions").doc(txId).update({
      amount: 999,
      updatedAt: pastDate(500),
    })
  );
  // Existing scratch tx remains readable by its owner
  await assertSucceeds(alice.collection("transactions").doc(txId).get());
});

test("13. Spin Wheel, Daily Check-In, AdMob & Unity Ads pre-reads and claims are caller-scoped", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauth = testEnv.unauthenticatedContext().firestore();
  const ts = pastDate(10000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("wallets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      totalBalance: 100,
      eligibleBalance: 0,
      nonCashableBalance: 100,
      pendingReserved: 0,
      lifetimeEarned: 100,
      lifetimeWithdrawn: 0,
      updatedAt: ts,
    });
  });

  const spinTx = `tx_spin_${ALICE_UID}_round01`;
  const checkinTx = `tx_checkin_${ALICE_UID}_2026-12-16`;
  const badCheckinTx = `tx_checkin_${ALICE_UID}_not-a-date`;
  const admobTx = `tx_ad_${ALICE_UID}_2026-12-16_deadbeef1234`;
  const unityTx = `tx_ad_unity_${ALICE_UID}_2026-12-16_abcd123456`;

  // Positive: owner pre-reads of non-existent tx docs succeed
  await assertSucceeds(alice.collection("transactions").doc(spinTx).get());
  await assertSucceeds(alice.collection("transactions").doc(checkinTx).get());
  await assertSucceeds(alice.collection("transactions").doc(admobTx).get());
  await assertSucceeds(alice.collection("transactions").doc(unityTx).get());

  // Negative: invalid checkin suffix, cross-user, and unauthenticated probes fail
  await assertFails(alice.collection("transactions").doc(badCheckinTx).get());
  await assertFails(alice.collection("transactions").doc(`tx_spin_${BOB_UID}_round01`).get());
  await assertFails(alice.collection("transactions").doc(`tx_checkin_${BOB_UID}_2026-12-16`).get());
  await assertFails(alice.collection("transactions").doc(`tx_ad_${BOB_UID}_2026-12-16_deadbeef1234`).get());
  await assertFails(alice.collection("transactions").doc(`tx_ad_unity_${BOB_UID}_2026-12-16_abcd123456`).get());
  for (const txId of [spinTx, checkinTx, admobTx, unityTx]) {
    await assertFails(bob.collection("transactions").doc(txId).get());
    await assertFails(unauth.collection("transactions").doc(txId).get());
  }

  // Direct client ledger creation is denied for both ADMOB_REWARD and UNITY_AD_REWARD
  await assertFails(
    alice.collection("transactions").doc(admobTx).set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "ADMOB_REWARD",
      amount: 10,
      withdrawableEligible: false,
      status: "COMPLETED",
      description: "Watch Ad reward (+10 BCP)",
      idempotencyKey: `ad_${ALICE_UID}_2026-12-16_deadbeef1234`,
      balanceAfter: 110,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("transactions").doc(unityTx).set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "UNITY_AD_REWARD",
      amount: 10,
      withdrawableEligible: true,
      status: "COMPLETED",
      description: "Forged withdrawable Unity ad",
      idempotencyKey: `ad_unity_${ALICE_UID}_2026-12-16_abcd123456`,
      balanceAfter: 120,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("transactions").doc(admobTx).set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "ADMOB_REWARD",
      amount: 10,
      withdrawableEligible: false,
      status: "COMPLETED",
      description: "Watch Ad reward (+10 BCP)",
      idempotencyKey: `ad_${ALICE_UID}_2026-12-16_deadbeef1234`,
      balanceAfter: 110,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    });
  });

  // Negative: cross-user read / update / delete of existing ad tx blocked
  await assertFails(bob.collection("transactions").doc(admobTx).get());
  await assertFails(alice.collection("transactions").doc(admobTx).update({ amount: 999, updatedAt: pastDate(500) }));
  await assertFails(alice.collection("transactions").doc(admobTx).delete());
});

test("14. Auto Tasks submission and transaction pre-reads & claim are caller-scoped", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauth = testEnv.unauthenticatedContext().firestore();
  const ts = pastDate(10000);
  const taskId = "task_auto_01";
  const subId = `auto_${ALICE_UID}_${taskId}`;
  const txId = `tx_task_auto_${ALICE_UID}_${taskId}`;

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("tasks").doc(taskId).set({
      title: "Auto Check Task",
      description: "Complete automatic verification",
      rewardBcp: 25,
      withdrawableEligible: false,
      verificationMode: "AUTOMATIC",
      category: "GENERAL",
      active: true,
      createdBy: ADMIN_UID,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  // Positive: owner pre-reads for non-existent auto submission and tx succeed
  await assertSucceeds(alice.collection("task_submissions").doc(subId).get());
  await assertSucceeds(alice.collection("transactions").doc(txId).get());

  // Negative: cross-user, unauth, and non-auto missing submission pre-reads fail
  await assertFails(bob.collection("task_submissions").doc(subId).get());
  await assertFails(unauth.collection("task_submissions").doc(subId).get());
  await assertFails(alice.collection("task_submissions").doc(`auto_${BOB_UID}_${taskId}`).get());
  await assertFails(alice.collection("task_submissions").doc(`manual_${ALICE_UID}_${taskId}`).get());
  await assertFails(bob.collection("transactions").doc(txId).get());
  await assertFails(unauth.collection("transactions").doc(txId).get());
  await assertFails(alice.collection("transactions").doc(`tx_task_auto_${BOB_UID}_${taskId}`).get());

  // Client cannot self-approve submissions or write transactions directly
  await assertFails(
    alice.collection("task_submissions").doc(subId).set({
      userId: ALICE_UID,
      taskId,
      taskTitle: "Auto Check Task",
      rewardBcp: 25,
      withdrawableEligible: false,
      verificationMode: "AUTOMATIC",
      answerText: "Completed",
      status: "APPROVED",
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    alice.collection("task_submissions").doc(subId).set({
      userId: ALICE_UID,
      taskId,
      taskTitle: "Auto Check Task",
      rewardBcp: 25,
      withdrawableEligible: false,
      verificationMode: "AUTOMATIC",
      answerText: "Completed",
      status: "PENDING",
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("transactions").doc(txId).set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "TASK_REWARD",
      amount: 25,
      withdrawableEligible: false,
      status: "COMPLETED",
      description: "Auto task reward",
      referenceId: subId,
      idempotencyKey: `task_auto_${ALICE_UID}_${taskId}`,
      balanceAfter: 125,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("transactions").doc(txId).set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "TASK_REWARD",
      amount: 25,
      withdrawableEligible: false,
      status: "COMPLETED",
      description: "Auto task reward",
      referenceId: subId,
      idempotencyKey: `task_auto_${ALICE_UID}_${taskId}`,
      balanceAfter: 125,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    });
  });

  // Negative: cross-user read and tampering fail
  await assertFails(bob.collection("task_submissions").doc(subId).get());
  await assertFails(alice.collection("task_submissions").doc(subId).update({ rewardBcp: 500, updatedAt: pastDate(500) }));
  await assertFails(alice.collection("transactions").doc(txId).update({ amount: 500, updatedAt: pastDate(500) }));
  await assertSucceeds(alice.collection("task_submissions").doc(subId).get());
  await assertSucceeds(alice.collection("transactions").doc(txId).get());
});

test("15. Mini Games and Quiz transaction pre-reads and non-cashable rules", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauth = testEnv.unauthenticatedContext().firestore();

  const mgTx = `tx_mg_2048_${ALICE_UID}_sess01`;
  const qzTx = `tx_qz_q42_${ALICE_UID}_att01`;

  // Positive: owner pre-reads succeed
  await assertSucceeds(alice.collection("transactions").doc(mgTx).get());
  await assertSucceeds(alice.collection("transactions").doc(qzTx).get());

  // Negative: cross-user & unauth probes fail
  for (const txId of [mgTx, qzTx]) {
    await assertFails(bob.collection("transactions").doc(txId).get());
    await assertFails(unauth.collection("transactions").doc(txId).get());
  }
  await assertFails(alice.collection("transactions").doc(`tx_mg_2048_${BOB_UID}_sess01`).get());
  await assertFails(alice.collection("transactions").doc(`tx_qz_q42_${BOB_UID}_att01`).get());

  // Direct client mini game & quiz ledger writes are strictly denied
  await assertFails(
    alice.collection("transactions").doc(mgTx).set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "MINI_GAME_REWARD",
      amount: 15,
      withdrawableEligible: false,
      status: "COMPLETED",
      description: "Mini game reward",
      idempotencyKey: `mg_2048_${ALICE_UID}_sess01`,
      balanceAfter: 15,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("transactions").doc(qzTx).set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "QUIZ_REWARD",
      amount: 10,
      withdrawableEligible: true,
      status: "COMPLETED",
      description: "Forged withdrawable quiz",
      idempotencyKey: `qz_q42_${ALICE_UID}_att01`,
      balanceAfter: 25,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("transactions").doc(mgTx).set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "MINI_GAME_REWARD",
      amount: 15,
      withdrawableEligible: false,
      status: "COMPLETED",
      description: "Mini game reward",
      idempotencyKey: `mg_2048_${ALICE_UID}_sess01`,
      balanceAfter: 15,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    });
  });
  await assertFails(bob.collection("transactions").doc(mgTx).get());
});

test("16. Ludo victories, winner ad bonuses, and missing ludo_matches pre-read are participant-scoped", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauth = testEnv.unauthenticatedContext().firestore();
  const ts = pastDate(10000);
  const roomId = "room_online_01";
  const privateRoomId = "room_private_bob";
  const matchId = `match_${roomId}`;

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("ludo_rooms").doc(roomId).set({
      roomCode: "123456",
      hostUserId: ALICE_UID,
      mode: "ONLINE",
      visibility: "PRIVATE",
      status: "FINISHED",
      entryFeeBcp: 0,
      rewardBcp: 50,
      freePlay: true,
      playerUids: [ALICE_UID, BOB_UID],
      playersJson: "[]",
      turnIndex: 0,
      diceValue: 6,
      diceRolled: false,
      consecutiveSixes: 0,
      tokensJson: "{}",
      winnerUserId: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("ludo_rooms").doc(privateRoomId).set({
      roomCode: "654321",
      hostUserId: BOB_UID,
      mode: "ONLINE",
      visibility: "PRIVATE",
      status: "FINISHED",
      entryFeeBcp: 0,
      rewardBcp: 50,
      freePlay: true,
      playerUids: [BOB_UID],
      playersJson: "[]",
      turnIndex: 0,
      diceValue: 6,
      diceRolled: false,
      consecutiveSixes: 0,
      tokensJson: "{}",
      winnerUserId: BOB_UID,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  // Positive: missing ludo_matches/{match_roomId} pre-read allowed only for room participants
  await assertSucceeds(alice.collection("ludo_matches").doc(matchId).get());
  await assertSucceeds(bob.collection("ludo_matches").doc(matchId).get());
  // Negative: non-participant, unauth, and non-existent room fail
  await assertFails(alice.collection("ludo_matches").doc(`match_${privateRoomId}`).get());
  await assertFails(alice.collection("ludo_matches").doc("match_nonexistent_room").get());
  await assertFails(unauth.collection("ludo_matches").doc(matchId).get());

  // Transaction pre-reads for Ludo victory, Bot victory, Online Winner Ad, Local Winner Ad
  const ludoWinTx = `tx_ludo_win_${roomId}_${ALICE_UID}`;
  const botWinTx = `tx_bot_win_${ALICE_UID}_local01`;
  const winnerAdTx = `tx_winner_ad_${roomId}_${ALICE_UID}`;
  const winnerLocalTx = `tx_winner_local_sess01_${ALICE_UID}`;

  for (const txId of [ludoWinTx, botWinTx, winnerAdTx, winnerLocalTx]) {
    await assertSucceeds(alice.collection("transactions").doc(txId).get());
    await assertFails(bob.collection("transactions").doc(txId).get());
    await assertFails(unauth.collection("transactions").doc(txId).get());
  }
  await assertFails(alice.collection("transactions").doc(`tx_ludo_win_${roomId}_${BOB_UID}`).get());
  await assertFails(alice.collection("transactions").doc(`tx_bot_win_${BOB_UID}_local01`).get());
  await assertFails(alice.collection("transactions").doc(`tx_winner_ad_${roomId}_${BOB_UID}`).get());
  await assertFails(alice.collection("transactions").doc(`tx_winner_local_sess01_${BOB_UID}`).get());

  // Direct client winner ad bonus tx creation is denied
  await assertFails(
    alice.collection("transactions").doc(winnerAdTx).set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "WINNER_AD_BONUS",
      amount: 20,
      withdrawableEligible: false,
      status: "COMPLETED",
      description: "Winner ad bonus",
      referenceId: roomId,
      idempotencyKey: `winner_ad_${roomId}_${ALICE_UID}`,
      balanceAfter: 20,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("transactions").doc(winnerLocalTx).set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "WINNER_AD_BONUS",
      amount: 20,
      withdrawableEligible: true,
      status: "COMPLETED",
      description: "Forged withdrawable local bonus",
      idempotencyKey: `winner_local_sess01_${ALICE_UID}`,
      balanceAfter: 40,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("transactions").doc(winnerAdTx).set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "WINNER_AD_BONUS",
      amount: 20,
      withdrawableEligible: false,
      status: "COMPLETED",
      description: "Winner ad bonus",
      referenceId: roomId,
      idempotencyKey: `winner_ad_${roomId}_${ALICE_UID}`,
      balanceAfter: 20,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    });
  });
  await assertFails(bob.collection("transactions").doc(winnerAdTx).get());
});

test("17. Cancel withdrawal tx_wd_rel pre-read requires matching existing withdrawal owner", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauth = testEnv.unauthenticatedContext().firestore();
  const ts = pastDate(10000);
  const aliceWdId = "wd_alice_01";
  const bobWdId = "wd_bob_01";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("withdrawals").doc(aliceWdId).set({
      userId: ALICE_UID,
      userName: "Alice",
      amountBcp: 100,
      inrValue: 1,
      paymentMethod: "UPI",
      payoutAccount: "alice@upi",
      status: "PENDING",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("withdrawals").doc(bobWdId).set({
      userId: BOB_UID,
      userName: "Bob",
      amountBcp: 100,
      inrValue: 1,
      paymentMethod: "UPI",
      payoutAccount: "bob@upi",
      status: "PENDING",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("wallets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      totalBalance: 100,
      eligibleBalance: 0,
      nonCashableBalance: 0,
      pendingReserved: 100,
      lifetimeEarned: 100,
      lifetimeWithdrawn: 0,
      updatedAt: ts,
    });
  });

  // Positive: owner pre-read of tx_wd_rel_<ownWdId> succeeds
  await assertSucceeds(alice.collection("transactions").doc(`tx_wd_rel_${aliceWdId}`).get());

  // Negative: other user's withdrawal, non-existent withdrawal, and unauth fail
  await assertFails(alice.collection("transactions").doc(`tx_wd_rel_${bobWdId}`).get());
  await assertFails(bob.collection("transactions").doc(`tx_wd_rel_${aliceWdId}`).get());
  await assertFails(alice.collection("transactions").doc("tx_wd_rel_does_not_exist").get());
  await assertFails(unauth.collection("transactions").doc(`tx_wd_rel_${aliceWdId}`).get());

  // Confirm wallet > 1,000 BCP delta anti-minting cap remains enforced
  await assertFails(
    alice.collection("wallets").doc(ALICE_UID).update({
      totalBalance: 1200,
      eligibleBalance: 1100,
      pendingReserved: 0,
      updatedAt: pastDate(500),
    })
  );
});

test("18. Support ticket multi-turn thread, anti-spoof, and v1.0.1 compatibility", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const ts = pastDate(10000);

  // Alice creates a v1.0.1-compatible support ticket
  await assertSucceeds(
    alice.collection("support_requests").doc("sup_1").set({
      userId: ALICE_UID,
      subject: "Payout status check",
      category: "WITHDRAWAL",
      message: "Please check my withdrawal status.",
      status: "OPEN",
      adminReply: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Admin replies with both adminReply scalar and chronological messages array
  await assertSucceeds(
    admin.collection("support_requests").doc("sup_1").update({
      status: "IN_PROGRESS",
      adminReply: "Checking your UPI payout reference now.",
      messages: [
        {
          id: "m1",
          senderRole: "ADMIN",
          senderId: ADMIN_UID,
          senderName: "Admin",
          text: "Checking your UPI payout reference now.",
          createdAtMillis: Date.now() - 2000,
        },
      ],
      lastRepliedBy: ADMIN_UID,
      lastRepliedAtMillis: Date.now() - 2000,
      updatedAt: pastDate(2000),
    })
  );

  // Alice sends a follow-up message without modifying adminReply or original message
  await assertSucceeds(
    alice.collection("support_requests").doc("sup_1").update({
      status: "OPEN",
      messages: [
        {
          id: "m1",
          senderRole: "ADMIN",
          senderId: ADMIN_UID,
          senderName: "Admin",
          text: "Checking your UPI payout reference now.",
          createdAtMillis: Date.now() - 2000,
        },
        {
          id: "m2",
          senderRole: "USER",
          senderId: ALICE_UID,
          senderName: "Alice",
          text: "Thank you, my UPI is alice@upi.",
          createdAtMillis: Date.now() - 1000,
        },
      ],
      lastRepliedBy: ALICE_UID,
      lastRepliedAtMillis: Date.now() - 1000,
      updatedAt: pastDate(1000),
    })
  );

  // Alice cannot forge adminReply or overwrite original message
  await assertFails(
    alice.collection("support_requests").doc("sup_1").update({
      adminReply: "Forged reply",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    bob.collection("support_requests").doc("sup_1").get()
  );
});

test("19. Meta ad non-cashable enforcement, ad_analytics_events, ad_revenue_reports, and user lastActiveAt", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const ts = pastDate(10000);

  // User profile supports phone + lastActiveAt updates
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      phone: "+919999999999",
      accountStatus: "ACTIVE",
      ludoWins: 0,
      ludoMatchesPlayed: 0,
      totalBcpEarned: 0,
      createdAt: ts,
      lastActiveAt: ts,
      updatedAt: ts,
    })
  );

  // META_AD_REWARD pre-read succeeds for owner, direct client ledger creation denied for all values
  const metaTx = `tx_ad_meta_${ALICE_UID}_2026-12-17_abc123`;
  await assertSucceeds(alice.collection("transactions").doc(metaTx).get());
  await assertFails(bob.collection("transactions").doc(metaTx).get());
  await assertFails(
    alice.collection("transactions").doc(metaTx).set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "META_AD_REWARD",
      amount: 10,
      withdrawableEligible: true,
      status: "COMPLETED",
      description: "Ad Reward",
      idempotencyKey: `ad_meta_${ALICE_UID}_2026-12-17_abc123`,
      balanceAfter: 10,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("transactions").doc(metaTx).set({
      userId: ALICE_UID,
      type: "CREDIT",
      source: "META_AD_REWARD",
      amount: 10,
      withdrawableEligible: false,
      status: "COMPLETED",
      description: "Ad Reward",
      idempotencyKey: `ad_meta_${ALICE_UID}_2026-12-17_abc123`,
      balanceAfter: 10,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );

  // Analytics event: user can create own event, cannot read/list analytics, admin can read
  await assertSucceeds(
    alice.collection("ad_analytics_events").doc("evt_1").set({
      userId: ALICE_UID,
      network: "ADMOB",
      format: "REWARDED",
      placement: "watch_ad",
      eventType: "IMPRESSION",
      countryCode: "IN",
      dateKey: "2026-12-17",
      monthKey: "2026-12",
      createdAt: pastDate(1000),
    })
  );
  await assertFails(alice.collection("ad_analytics_events").get());
  await assertFails(
    alice.collection("ad_analytics_events").doc("evt_spoof").set({
      userId: BOB_UID,
      network: "ADMOB",
      format: "REWARDED",
      placement: "watch_ad",
      eventType: "IMPRESSION",
      dateKey: "2026-12-17",
      monthKey: "2026-12",
      createdAt: pastDate(1000),
    })
  );
  await assertSucceeds(admin.collection("ad_analytics_events").get());

  // Revenue reports: admin-only CRUD
  await assertFails(
    alice.collection("ad_revenue_reports").doc("rep_1").set({
      dateKey: "2026-12-17",
      monthKey: "2026-12",
      network: "ADMOB",
      placement: "watch_ad",
      format: "REWARDED",
      countryCode: "IN",
      reportedImpressions: 1200,
      reportedEcpmUsd: 3.45,
      reportedRevenueUsd: 4.14,
      sourceLabel: "MANUAL_OR_NETWORK_REPORT",
      updatedBy: ALICE_UID,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    admin.collection("ad_revenue_reports").doc("rep_1").set({
      dateKey: "2026-12-17",
      monthKey: "2026-12",
      network: "ADMOB",
      placement: "watch_ad",
      format: "REWARDED",
      countryCode: "IN",
      reportedImpressions: 1200,
      reportedEcpmUsd: 3.45,
      reportedRevenueUsd: 4.14,
      sourceLabel: "MANUAL_OR_NETWORK_REPORT",
      updatedBy: ADMIN_UID,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(admin.collection("ad_revenue_reports").get());
});

test("20. All-BCP withdrawal allocation pre-reads, exact bucket restoration, and tamper resistance", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(10000);
  const wdId = `wd_${ALICE_UID}_mix01`;
  const resTxId = `tx_wd_res_${wdId}`;
  const relTxId = `tx_wd_rel_${wdId}`;

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("wallets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      totalBalance: 600,
      eligibleBalance: 200,
      nonCashableBalance: 400,
      pendingReserved: 0,
      lifetimeEarned: 600,
      lifetimeWithdrawn: 0,
      updatedAt: ts,
    });
  });

  // Positive: caller-scoped pre-reads on wd_<uid>_* and tx_wd_res_wd_<uid>_* succeed for owner
  await assertSucceeds(alice.collection("withdrawals").doc(wdId).get());
  await assertSucceeds(alice.collection("transactions").doc(resTxId).get());

  // Negative: Bob cannot pre-read Alice's withdrawal or reserve tx
  await assertFails(bob.collection("withdrawals").doc(wdId).get());
  await assertFails(bob.collection("transactions").doc(resTxId).get());

  // Negative: ALL direct client withdrawal creations & balance mutations are strictly denied (Worker-only)
  await assertFails(
    alice.collection("withdrawals").doc(wdId).set({
      userId: ALICE_UID,
      method: "UPI",
      amountBcp: 500,
      feeBcp: 10,
      netBcp: 490,
      amountFromEligible: 200,
      amountFromNonCashable: 300,
      eligibleBalanceBefore: 200,
      nonCashableBalanceBefore: 400,
      exchangeRateAtRequest: 0.1,
      currencyCode: "INR",
      estimatedPayoutAmount: 49.0,
      paymentDetails: "UPI: Alice | alice@upi",
      status: "REQUESTED",
      idempotencyKey: `wd_res_${wdId}`,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    alice.runTransaction(async (tx) => {
      const wdRef = alice.collection("withdrawals").doc(wdId);
      const txRef = alice.collection("transactions").doc(resTxId);
      const walletRef = alice.collection("wallets").doc(ALICE_UID);
      tx.update(walletRef, {
        totalBalance: 100,
        eligibleBalance: 0,
        nonCashableBalance: 100,
        pendingReserved: 500,
        updatedAt: pastDate(5000),
      });
      tx.set(wdRef, {
        userId: ALICE_UID,
        method: "UPI",
        amountBcp: 500,
        feeBcp: 1,
        netBcp: 499,
        amountFromEligible: 200,
        amountFromNonCashable: 300,
        eligibleBalanceBefore: 200,
        nonCashableBalanceBefore: 400,
        exchangeRateAtRequest: 0.1,
        currencyCode: "INR",
        estimatedPayoutAmount: 49.9,
        paymentDetails: "UPI: Alice | alice@upi",
        status: "REQUESTED",
        idempotencyKey: `wd_res_${wdId}`,
        createdAt: pastDate(5000),
        updatedAt: pastDate(5000),
      });
      tx.set(txRef, {
        userId: ALICE_UID,
        type: "WITHDRAWAL_RESERVE",
        source: "WITHDRAWAL",
        amount: 500,
        withdrawableEligible: true,
        status: "PENDING",
        description: "Reserved 500 BCP",
        referenceId: wdId,
        idempotencyKey: `wd_res_${wdId}`,
        balanceAfter: 100,
        amountFromEligible: 200,
        amountFromNonCashable: 300,
        createdAt: pastDate(5000),
        updatedAt: pastDate(5000),
      });
    })
  );

  // Seed backend-committed active withdrawal and verify owner read works but direct client cancel is denied
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("withdrawals").doc(wdId).set({
      userId: ALICE_UID,
      method: "UPI",
      amountBcp: 500,
      feeBcp: 1,
      netBcp: 499,
      amountFromEligible: 200,
      amountFromNonCashable: 300,
      eligibleBalanceBefore: 200,
      nonCashableBalanceBefore: 400,
      exchangeRateAtRequest: 0.1,
      currencyCode: "INR",
      estimatedPayoutAmount: 49.9,
      paymentDetails: "UPI: Alice | alice@upi",
      status: "REQUESTED",
      idempotencyKey: `wd_res_${wdId}`,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  await assertSucceeds(alice.collection("withdrawals").doc(wdId).get());
  await assertFails(
    alice.collection("withdrawals").doc(wdId).update({
      status: "CANCELLED",
      updatedAt: pastDate(2000),
    })
  );
  await assertFails(
    alice.collection("transactions").doc(relTxId).set({
      userId: ALICE_UID,
      type: "WITHDRAWAL_RELEASE",
      source: "WITHDRAWAL",
      amount: 500,
      withdrawableEligible: true,
      status: "COMPLETED",
      description: "Forged release",
      referenceId: wdId,
      idempotencyKey: `wd_rel_${wdId}`,
      balanceAfter: 600,
      createdAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );
});

test("21. Admin approval/payout/rejection/failed transitions, terminal locks, and v1.0.1 legacy compatibility", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const ts = pastDate(10000);
  const wdPayId = `wd_${ALICE_UID}_pay01`;
  const wdFailId = `wd_${ALICE_UID}_fail01`;
  const wdLegacyId = "wd_legacy_v101";

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("wallets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      totalBalance: 100,
      eligibleBalance: 0,
      nonCashableBalance: 100,
      pendingReserved: 1000,
      lifetimeEarned: 1100,
      lifetimeWithdrawn: 0,
      updatedAt: ts,
    });
    await db.collection("withdrawals").doc(wdPayId).set({
      userId: ALICE_UID,
      method: "UPI",
      amountBcp: 500,
      feeBcp: 10,
      netBcp: 490,
      amountFromEligible: 300,
      amountFromNonCashable: 200,
      eligibleBalanceBefore: 300,
      nonCashableBalanceBefore: 300,
      exchangeRateAtRequest: 0.1,
      currencyCode: "INR",
      estimatedPayoutAmount: 49.0,
      paymentDetails: "UPI: Alice | alice@upi",
      status: "REQUESTED",
      idempotencyKey: `wd_res_${wdPayId}`,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("withdrawals").doc(wdFailId).set({
      userId: ALICE_UID,
      method: "UPI",
      amountBcp: 500,
      feeBcp: 0,
      netBcp: 500,
      amountFromEligible: 0,
      amountFromNonCashable: 500,
      eligibleBalanceBefore: 0,
      nonCashableBalanceBefore: 600,
      exchangeRateAtRequest: 0.1,
      currencyCode: "INR",
      estimatedPayoutAmount: 50.0,
      paymentDetails: "UPI: Alice | alice@upi",
      status: "APPROVED",
      idempotencyKey: `wd_res_${wdFailId}`,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  // Positive: Admin approves wdPayId with approvedAt
  await assertSucceeds(
    admin.collection("withdrawals").doc(wdPayId).update({
      status: "APPROVED",
      adminNote: "Approved for payout",
      approvedAt: pastDate(4000),
      updatedAt: pastDate(4000),
    })
  );

  // Negative: Duplicate APPROVED -> APPROVED transition blocked by rules
  await assertFails(
    admin.collection("withdrawals").doc(wdPayId).update({
      status: "APPROVED",
      adminNote: "Duplicate approve",
      approvedAt: pastDate(3000),
      updatedAt: pastDate(3000),
    })
  );

  // Negative: Non-admin cannot forge PAID status or tamper with allocation fields
  await assertFails(
    alice.collection("withdrawals").doc(wdPayId).update({
      status: "PAID",
      updatedAt: pastDate(2500),
    })
  );
  await assertFails(
    admin.collection("withdrawals").doc(wdPayId).update({
      amountFromEligible: 500,
      amountFromNonCashable: 0,
      status: "PAID",
      paymentReference: "UTR998877",
      paidAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );

  // Positive: Admin marks wdPayId as PAID
  await assertSucceeds(
    admin.collection("withdrawals").doc(wdPayId).update({
      status: "PAID",
      paymentReference: "UTR998877",
      paidAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );

  // Negative: Terminal PAID status cannot be altered or reverted
  await assertFails(
    admin.collection("withdrawals").doc(wdPayId).update({
      status: "REJECTED",
      updatedAt: pastDate(1000),
    })
  );

  // Positive: Admin transitions wdFailId -> FAILED + restores exact nonCashableBalance and blocks subsequent transitions
  await assertSucceeds(
    admin.runTransaction(async (tx) => {
      const wdRef = admin.collection("withdrawals").doc(wdFailId);
      const relRef = admin.collection("transactions").doc(`tx_wd_rel_${wdFailId}`);
      const walletRef = admin.collection("wallets").doc(ALICE_UID);

      const wdSnap = await tx.get(wdRef);
      const walletSnap = await tx.get(walletRef);
      const d = wdSnap.data();
      const newElig = walletSnap.data().eligibleBalance + d.amountFromEligible;
      const newNonCash = walletSnap.data().nonCashableBalance + d.amountFromNonCashable;
      const newTotal = newElig + newNonCash;

      tx.update(wdRef, {
        status: "FAILED",
        adminNote: "Bank rejected UPI handle",
        updatedAt: pastDate(2000),
      });
      tx.update(walletRef, {
        totalBalance: newTotal,
        eligibleBalance: newElig,
        nonCashableBalance: newNonCash,
        pendingReserved: walletSnap.data().pendingReserved - d.amountBcp,
        updatedAt: pastDate(2000),
      });
      tx.set(relRef, {
        userId: ALICE_UID,
        type: "WITHDRAWAL_RELEASE",
        source: "WITHDRAWAL",
        amount: d.amountBcp,
        withdrawableEligible: d.amountFromEligible > 0,
        status: "COMPLETED",
        description: "Withdrawal FAILED: funds released",
        referenceId: wdFailId,
        idempotencyKey: `wd_rel_${wdFailId}`,
        balanceAfter: newTotal,
        amountFromEligible: d.amountFromEligible,
        amountFromNonCashable: d.amountFromNonCashable,
        createdAt: pastDate(2000),
        updatedAt: pastDate(2000),
      });
    })
  );
  await assertFails(
    admin.collection("withdrawals").doc(wdFailId).update({
      status: "PAID",
      paymentReference: "UTR000",
      updatedAt: pastDate(1000),
    })
  );

  // Direct client withdrawal creation (even legacy shape) is strictly denied (Worker-only)
  await assertFails(
    alice.collection("withdrawals").doc(wdLegacyId).set({
      userId: ALICE_UID,
      method: "UPI",
      amountBcp: 100,
      feeBcp: 2,
      netBcp: 98,
      exchangeRateAtRequest: 0.1,
      currencyCode: "INR",
      estimatedPayoutAmount: 9.8,
      paymentDetails: "UPI: Alice | alice@upi",
      status: "REQUESTED",
      idempotencyKey: `wd_res_${wdLegacyId}`,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("22. v1.1.0 withdrawal_daily counters, tx_task_claim pre-read, APPROVED->CLAIMED transition, and PENDING/REPLIED support statuses", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const ts = pastDate(10000);
  const dateKey = "2026-12-18";

  // 1) withdrawal_daily is strictly server-controlled (clients cannot create/modify/delete)
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("withdrawal_daily").doc(dateKey).set({
      userId: ALICE_UID,
      dateKey,
      count: 1,
      totalBcp: 500,
      methodCounts: { UPI: 1 },
      methodBcp: { UPI: 500 },
      updatedAt: ts,
    })
  );
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(ALICE_UID).collection("withdrawal_daily").doc(dateKey).set({
      userId: ALICE_UID,
      dateKey,
      count: 1,
      totalBcp: 500,
      methodCounts: { UPI: 1 },
      methodBcp: { UPI: 500 },
      updatedAt: ts,
    });
  });
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("withdrawal_daily").doc(dateKey).get()
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("withdrawal_daily").doc(dateKey).update({
      count: 0,
      totalBcp: 0,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("withdrawal_daily").doc(dateKey).delete()
  );
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("withdrawal_daily").doc(dateKey).get()
  );
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("withdrawal_daily").doc(dateKey).set({
      userId: ALICE_UID,
      dateKey,
      count: 2,
      totalBcp: 900,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    admin.collection("users").doc(ALICE_UID).collection("withdrawal_daily").doc(dateKey).get()
  );

  // 2) tx_task_claim_<uid>_<submissionId> caller-scoped pre-read
  const aliceClaimTx = `tx_task_claim_${ALICE_UID}_sub_1`;
  await assertSucceeds(alice.collection("transactions").doc(aliceClaimTx).get());
  await assertFails(bob.collection("transactions").doc(aliceClaimTx).get());

  // 3) task_submissions APPROVED -> CLAIMED is strictly server-controlled (clients cannot self-claim)
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("task_submissions").doc("sub_claim_1").set({
      userId: ALICE_UID,
      taskId: "task_1",
      taskTitle: "Verify Profile",
      rewardBcp: 50,
      withdrawableEligible: true,
      answerText: "Done",
      status: "APPROVED",
      createdAt: ts,
      updatedAt: ts,
    });
  });
  await assertFails(
    bob.collection("task_submissions").doc("sub_claim_1").update({
      status: "CLAIMED",
      claimTransactionId: `tx_task_claim_${BOB_UID}_sub_claim_1`,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("task_submissions").doc("sub_claim_1").update({
      status: "CLAIMED",
      rewardBcp: 500,
      claimTransactionId: `tx_task_claim_${ALICE_UID}_sub_claim_1`,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("task_submissions").doc("sub_claim_1").update({
      status: "CLAIMED",
      claimTransactionId: `tx_task_claim_${ALICE_UID}_sub_claim_1`,
      claimAdNetwork: "ADMOB",
      verifiedAdClaimId: "forged_claim_123",
      claimedAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    admin.collection("task_submissions").doc("sub_claim_1").update({
      status: "CLAIMED",
      claimTransactionId: `tx_task_claim_${ALICE_UID}_sub_claim_1`,
      updatedAt: pastDate(1000),
    })
  );

  // 4) support_requests PENDING creation & Admin REPLIED transition
  await assertSucceeds(
    alice.collection("support_requests").doc("sup_v110").set({
      userId: ALICE_UID,
      subject: "Need help with task",
      category: "TASK",
      message: "My task screenshot is clear, please check.",
      status: "PENDING",
      adminReply: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    admin.collection("support_requests").doc("sup_v110").update({
      status: "REPLIED",
      adminReply: "Reviewed — please claim your reward in Tasks.",
      lastRepliedBy: ADMIN_UID,
      lastRepliedAtMillis: Date.now() - 1000,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    alice.collection("support_requests").doc("sup_v110").update({
      status: "REPLIED",
      messages: [
        {
          id: "m_user_followup",
          senderRole: "USER",
          senderId: ALICE_UID,
          senderName: "Alice",
          text: "Thanks, I see the claim button now!",
          createdAtMillis: Date.now() - 500,
        },
      ],
      lastRepliedBy: ALICE_UID,
      lastRepliedAtMillis: Date.now() - 500,
      updatedAt: pastDate(500),
    })
  );
});

test("23. Server-only SSV verification and ad_claims registry deny all client mutations and cross-user reads", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const ts = pastDate(5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("ssv_verifications").doc("tx_ssv_1").set({
      transactionId: "tx_ssv_1",
      userId: ALICE_UID,
      verified: true,
      consumed: false,
      createdAt: ts,
    });
    await db.collection("ssv_custom_claims").doc("tc_sub_1_nonce").set({
      transactionId: "tx_ssv_1",
      userId: ALICE_UID,
      submissionId: "sub_1",
      createdAt: ts,
    });
    await db.collection("ad_claims").doc("admob_tx_ssv_1").set({
      userId: ALICE_UID,
      submissionId: "sub_1",
      adNetwork: "ADMOB",
      ssvTransactionId: "tx_ssv_1",
      createdAt: ts,
    });
  });

  // ssv_verifications & ssv_custom_claims deny ALL reads and writes (even Admin)
  for (const ctxDb of [alice, bob, admin]) {
    await assertFails(ctxDb.collection("ssv_verifications").doc("tx_ssv_1").get());
    await assertFails(ctxDb.collection("ssv_verifications").doc("tx_ssv_2").set({ verified: true }));
    await assertFails(ctxDb.collection("ssv_custom_claims").doc("tc_sub_1_nonce").get());
    await assertFails(ctxDb.collection("ssv_custom_claims").doc("tc_sub_2").set({ userId: ALICE_UID }));
  }

  // ad_claims registry: owner/admin get allowed, bob get denied, alice list denied, admin list allowed, all writes denied
  await assertSucceeds(alice.collection("ad_claims").doc("admob_tx_ssv_1").get());
  await assertSucceeds(admin.collection("ad_claims").doc("admob_tx_ssv_1").get());
  await assertFails(bob.collection("ad_claims").doc("admob_tx_ssv_1").get());
  await assertFails(alice.collection("ad_claims").get());
  await assertSucceeds(admin.collection("ad_claims").get());
  await assertFails(alice.collection("ad_claims").doc("forged").set({ userId: ALICE_UID }));
  await assertFails(admin.collection("ad_claims").doc("forged").set({ userId: ALICE_UID }));
  await assertFails(alice.collection("ad_claims").doc("admob_tx_ssv_1").update({ consumed: false }));
  await assertFails(admin.collection("ad_claims").doc("admob_tx_ssv_1").delete());
});

test("24. Server-only ludo_claims denies client/admin writes and cross-user reads; client auto task APPROVED creation denied", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const ts = pastDate(5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).collection("ludo_claims").doc("bot_win_alice_m1").set({
      userId: ALICE_UID,
      claimType: "LOCAL_BOT_WIN",
      contestId: "c1",
      dateKey: "2026-12-19",
      rewardBcp: 50,
      createdAt: ts,
    });
    await db.collection("tasks").doc("task_auto_1").set({
      title: "Auto Check Task",
      description: "Complete automatically",
      instructions: "Tap submit",
      category: "SURVEY",
      rewardBcp: 50,
      withdrawableEligible: true,
      verificationMode: "AUTOMATIC",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  // ludo_claims read/write isolation
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("ludo_claims").doc("bot_win_alice_m1").get());
  await assertSucceeds(admin.collection("users").doc(ALICE_UID).collection("ludo_claims").doc("bot_win_alice_m1").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("ludo_claims").doc("bot_win_alice_m1").get());
  await assertFails(alice.collection("users").doc(ALICE_UID).collection("ludo_claims").doc("forged").set({ userId: ALICE_UID, rewardBcp: 500 }));
  await assertFails(admin.collection("users").doc(ALICE_UID).collection("ludo_claims").doc("forged").set({ userId: ALICE_UID, rewardBcp: 500 }));
  await assertFails(alice.collection("users").doc(ALICE_UID).collection("ludo_claims").doc("bot_win_alice_m1").delete());

  // Client cannot directly create APPROVED or CLAIMED task submission (must go through POST /api/tasks/submit-auto)
  await assertFails(
    alice.collection("task_submissions").doc(`auto_${ALICE_UID}_task_auto_1`).set({
      userId: ALICE_UID,
      taskId: "task_auto_1",
      taskTitle: "Auto Check Task",
      rewardBcp: 50,
      withdrawableEligible: true,
      verificationMode: "AUTOMATIC",
      answerText: "done",
      status: "APPROVED",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    alice.collection("task_submissions").doc(`auto_${ALICE_UID}_task_auto_1`).set({
      userId: ALICE_UID,
      taskId: "task_auto_1",
      taskTitle: "Auto Check Task",
      rewardBcp: 50,
      withdrawableEligible: true,
      verificationMode: "AUTOMATIC",
      answerText: "done",
      status: "CLAIMED",
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("v1.1.0 Final hardening: removeAdsUnlocked self-grant and paid Ludo room tampering are denied", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const carol = testEnv.authenticatedContext("carol_uid").firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const ts = pastDate(5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      accountStatus: "ACTIVE",
      ludoWins: 0,
      ludoMatchesPlayed: 0,
      totalBcpEarned: 0,
      removeAdsUnlocked: false,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("ludo_rooms").doc("paid_room_1").set({
      roomCode: "PAID01",
      hostUserId: ALICE_UID,
      mode: "TWO_PLAYER",
      visibility: "PUBLIC",
      entryFeeBcp: 25,
      rewardBcp: 40,
      winnerAdBonusBcp: 10,
      winnerAdBonusClaimed: false,
      freePlay: false,
      status: "WAITING",
      playerUids: [ALICE_UID],
      playerNames: { [ALICE_UID]: "Alice" },
      currentTurnIndex: 0,
      lastDiceValue: 0,
      awaitingMove: false,
      consecutiveSixes: 0,
      tokensJson: "{}",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("ludo_rooms").doc("finished_room_1").set({
      roomCode: "FIN001",
      hostUserId: ALICE_UID,
      mode: "TWO_PLAYER",
      visibility: "PUBLIC",
      entryFeeBcp: 25,
      rewardBcp: 40,
      winnerAdBonusBcp: 10,
      winnerAdBonusClaimed: false,
      freePlay: false,
      status: "FINISHED",
      winnerUserId: ALICE_UID,
      playerUids: [ALICE_UID, BOB_UID],
      playerNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      currentTurnIndex: 0,
      lastDiceValue: 6,
      awaitingMove: false,
      consecutiveSixes: 0,
      tokensJson: "{}",
      createdAt: ts,
      updatedAt: ts,
    });
  });

  // Regular user cannot self-grant removeAdsUnlocked
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      removeAdsUnlocked: true,
      updatedAt: pastDate(1000),
    })
  );

  // Admin CAN update removeAdsUnlocked
  await assertSucceeds(
    admin.collection("users").doc(ALICE_UID).update({
      removeAdsUnlocked: true,
      updatedAt: pastDate(1000),
    })
  );

  // Client cannot directly create a paid or reward-bearing Ludo room
  await assertFails(
    alice.collection("ludo_rooms").doc("forged_paid_room").set({
      roomCode: "MINT99",
      hostUserId: ALICE_UID,
      mode: "TWO_PLAYER",
      visibility: "PRIVATE",
      entryFeeBcp: 10,
      rewardBcp: 400000,
      winnerAdBonusBcp: 500,
      freePlay: false,
      status: "WAITING",
      playerUids: [ALICE_UID],
      playerNames: { [ALICE_UID]: "Alice" },
      currentTurnIndex: 0,
      lastDiceValue: 0,
      awaitingMove: false,
      consecutiveSixes: 0,
      tokensJson: "{}",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Client cannot create a "freePlay" room with non-zero rewardBcp
  await assertFails(
    alice.collection("ludo_rooms").doc("forged_free_room").set({
      roomCode: "FREE99",
      hostUserId: ALICE_UID,
      mode: "TWO_PLAYER",
      visibility: "PRIVATE",
      entryFeeBcp: 0,
      rewardBcp: 400000,
      winnerAdBonusBcp: 0,
      freePlay: true,
      status: "WAITING",
      playerUids: [ALICE_UID],
      playerNames: { [ALICE_UID]: "Alice" },
      currentTurnIndex: 0,
      lastDiceValue: 0,
      awaitingMove: false,
      consecutiveSixes: 0,
      tokensJson: "{}",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Non-member cannot mutate a paid WAITING room directly
  await assertFails(
    bob.collection("ludo_rooms").doc("paid_room_1").update({
      playerUids: [ALICE_UID, BOB_UID],
      playerNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      status: "ACTIVE",
      updatedAt: pastDate(1000),
    })
  );

  // Host cannot tamper with rewardBcp or entryFeeBcp on an existing room
  await assertFails(
    alice.collection("ludo_rooms").doc("paid_room_1").update({
      rewardBcp: 400000,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    carol.collection("ludo_rooms").doc("paid_room_1").update({
      entryFeeBcp: 0,
      freePlay: true,
      updatedAt: pastDate(1000),
    })
  );

  // Client cannot mark winnerAdBonusClaimed directly on a FINISHED room (Worker-only)
  await assertFails(
    alice.collection("ludo_rooms").doc("finished_room_1").update({
      winnerAdBonusClaimed: true,
      updatedAt: pastDate(1000),
    })
  );
});

test("Diamond wallet & ledger: client writes denied, owner reads work, cross-user denied, admin access works, diamond_config & Diamond tasks enforced", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();
  const ts = pastDate(5000);

  // Seed Diamond wallet, ledger, config, and Diamond-created task as trusted backend Worker
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("diamond_wallets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      balance: 100,
      totalEarned: 150,
      totalSpent: 50,
      totalRefunded: 0,
      updatedAt: ts,
    });
    await db.collection("diamond_wallets").doc(BOB_UID).set({
      userId: BOB_UID,
      balance: 20,
      totalEarned: 20,
      totalSpent: 0,
      totalRefunded: 0,
      updatedAt: ts,
    });
    await db.collection("diamond_ledger").doc("dia_cr_alice_1").set({
      transactionId: "dia_cr_alice_1",
      userId: ALICE_UID,
      type: "CREDIT",
      amount: 10,
      source: "WATCH_AD",
      referenceId: "ref_1",
      description: "Watch Ad Diamond bonus",
      status: "COMPLETED",
      balanceAfter: 100,
      createdAt: ts,
    });
    await db.collection("diamond_ledger").doc("dia_cr_bob_1").set({
      transactionId: "dia_cr_bob_1",
      userId: BOB_UID,
      type: "CREDIT",
      amount: 20,
      source: "DAILY_CHECKIN_AD",
      referenceId: "ref_2",
      description: "Daily check-in Diamond bonus",
      status: "COMPLETED",
      balanceAfter: 20,
      createdAt: ts,
    });
    await db.collection("tasks").doc("utask_dia_1").set({
      title: "Diamond Funded Task",
      description: "Community follow task paid with Diamonds.",
      instructions: "Open channel and submit handle.",
      category: "Social",
      rewardBcp: 25,
      externalUrl: "https://example.com/channel",
      requiresScreenshot: false,
      requiresText: true,
      requiresReference: false,
      requiresUrl: false,
      withdrawableEligible: false,
      verificationMode: "MANUAL",
      active: true,
      paidWithDiamonds: true,
      createdByUserId: ALICE_UID,
      diamondFeePaid: 50,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  // 1. Unauthenticated reads/writes strictly denied
  await assertFails(unauth.collection("diamond_wallets").doc(ALICE_UID).get());
  await assertFails(unauth.collection("diamond_wallets").get());
  await assertFails(unauth.collection("diamond_ledger").doc("dia_cr_alice_1").get());
  await assertFails(unauth.collection("diamond_ledger").get());
  await assertFails(
    unauth.collection("diamond_wallets").doc(ALICE_UID).set({ userId: ALICE_UID, balance: 999 })
  );

  // 2. Client writes (create/update/delete) strictly denied for users AND admins on diamond_wallets / diamond_ledger
  await assertFails(
    alice.collection("diamond_wallets").doc(ALICE_UID).set({
      userId: ALICE_UID,
      balance: 9999,
      totalEarned: 9999,
      totalSpent: 0,
      totalRefunded: 0,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("diamond_wallets").doc(ALICE_UID).update({ balance: 500 })
  );
  await assertFails(alice.collection("diamond_wallets").doc(ALICE_UID).delete());
  await assertFails(
    admin.collection("diamond_wallets").doc(ALICE_UID).update({ balance: 500 })
  );
  await assertFails(
    alice.collection("diamond_ledger").doc("dia_cr_forged").set({
      transactionId: "dia_cr_forged",
      userId: ALICE_UID,
      type: "CREDIT",
      amount: 500,
      source: "FORGED",
      status: "COMPLETED",
      balanceAfter: 600,
      createdAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("diamond_ledger").doc("dia_cr_alice_1").update({ amount: 999 })
  );
  await assertFails(
    alice.collection("diamond_ledger").doc("dia_cr_alice_1").delete()
  );
  await assertFails(
    admin.collection("diamond_ledger").doc("dia_cr_alice_1").delete()
  );

  // 3. Authorized owner reads work; cross-user & unfiltered list queries denied
  await assertSucceeds(alice.collection("diamond_wallets").doc(ALICE_UID).get());
  await assertFails(bob.collection("diamond_wallets").doc(ALICE_UID).get());
  await assertFails(alice.collection("diamond_wallets").get());

  await assertSucceeds(alice.collection("diamond_ledger").doc("dia_cr_alice_1").get());
  await assertSucceeds(
    alice.collection("diamond_ledger").where("userId", "==", ALICE_UID).get()
  );
  await assertFails(bob.collection("diamond_ledger").doc("dia_cr_alice_1").get());
  await assertFails(alice.collection("diamond_ledger").get());
  await assertFails(
    alice.collection("diamond_ledger").where("userId", "==", BOB_UID).get()
  );

  // 4. Admin get & list access works on both diamond_wallets and diamond_ledger
  await assertSucceeds(admin.collection("diamond_wallets").doc(ALICE_UID).get());
  await assertSucceeds(admin.collection("diamond_wallets").get());
  await assertSucceeds(admin.collection("diamond_ledger").doc("dia_cr_bob_1").get());
  await assertSucceeds(admin.collection("diamond_ledger").get());

  // 5. app_settings/diamond_config: user cannot write; admin writes; user reads
  await assertFails(
    alice.collection("app_settings").doc("diamond_config").set({
      settingKey: "diamond_config",
      payloadJson: '{"enabled":false}',
      updatedBy: ALICE_UID,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    admin.collection("app_settings").doc("diamond_config").set({
      settingKey: "diamond_config",
      payloadJson: '{"enabled":true,"taskCreationFeeDiamonds":50}',
      updatedBy: ADMIN_UID,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(alice.collection("app_settings").doc("diamond_config").get());

  // 6. Diamond-created task with additive fields: user read allowed, user write denied, admin edit allowed
  await assertSucceeds(alice.collection("tasks").doc("utask_dia_1").get());
  await assertFails(
    alice.collection("tasks").doc("utask_dia_1").update({
      rewardBcp: 500,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    admin.collection("tasks").doc("utask_dia_1").update({
      active: false,
      updatedAt: pastDate(1000),
    })
  );
});

test("Six Updates: app_settings/task_categories is admin-write/user-read and campaigns can only be deleted by Admin", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("campaigns").doc("camp_del_1").set({
      title: "Winter Bonus Campaign",
      description: "Limited time",
      active: true,
      updatedAt: pastDate(2000),
    });
  });

  const alice = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  await assertFails(
    alice.collection("app_settings").doc("task_categories").set({
      settingKey: "task_categories",
      payloadJson: '{"categories":[]}',
      updatedBy: ALICE_UID,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    admin.collection("app_settings").doc("task_categories").set({
      settingKey: "task_categories",
      payloadJson: '{"categories":[]}',
      updatedBy: ADMIN_UID,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(alice.collection("app_settings").doc("task_categories").get());

  await assertFails(alice.collection("campaigns").doc("camp_del_1").delete());
  await assertSucceeds(admin.collection("campaigns").doc("camp_del_1").delete());
});

test("Five Issues: youtube_watch_sessions is strictly server-only and non-admins cannot delete champions", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("youtube_watch_sessions").doc("yws_alice_1").set({
      userId: ALICE_UID,
      taskId: "task_yt_1",
      status: "ACTIVE",
      requiredSeconds: 60,
      accumulatedPlayedMs: 0,
    });
    await db.collection("champions").doc("champ_del_1").set({
      id: "champ_del_1",
      name: "Weekly Champion",
      active: true,
      requiredTaskBcp: 50,
      requiredDiamonds: 10,
      bonusBcp: 25,
    });
  });

  const unauth = testEnv.unauthenticatedContext().firestore();
  const alice = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const admin = testEnv.authenticatedContext(ADMIN_UID, {
    email: ADMIN_EMAIL,
    email_verified: true,
  }).firestore();

  // youtube_watch_sessions denies all client access (unauth, owner, and Admin)
  for (const ctx of [unauth, alice, admin]) {
    await assertFails(ctx.collection("youtube_watch_sessions").doc("yws_alice_1").get());
    await assertFails(ctx.collection("youtube_watch_sessions").get());
    await assertFails(
      ctx.collection("youtube_watch_sessions").doc("yws_forged").set({
        userId: ALICE_UID,
        status: "ACTIVE",
        accumulatedPlayedMs: 60000,
      })
    );
    await assertFails(
      ctx.collection("youtube_watch_sessions").doc("yws_alice_1").update({
        accumulatedPlayedMs: 60000,
      })
    );
    await assertFails(ctx.collection("youtube_watch_sessions").doc("yws_alice_1").delete());
  }

  // champions is readable by authenticated users, mutated strictly via trusted Admin Worker endpoints
  await assertSucceeds(alice.collection("champions").doc("champ_del_1").get());
  await assertFails(unauth.collection("champions").doc("champ_del_1").delete());
  await assertFails(alice.collection("champions").doc("champ_del_1").delete());
  await assertFails(admin.collection("champions").doc("champ_del_1").delete());
});





