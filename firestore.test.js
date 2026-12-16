const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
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

  // Wallet balance mismatch (total != eligible + nonCashable) must fail
  await assertFails(
    alice.collection("wallets").doc(ALICE_UID).update({
      totalBalance: 100,
      eligibleBalance: 50,
      nonCashableBalance: 10,
      updatedAt: pastDate(1000),
    })
  );

  // AdMob reward must be non-withdrawable (withdrawableEligible == false)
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
  await assertSucceeds(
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

  // Duplicate daily check-in rejected
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("checkins").doc("2026-12-07").set({
      userId: ALICE_UID,
      dateKey: "2026-12-07",
      streakDay: 1,
      rewardBcp: 20,
      createdAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("checkins").doc("2026-12-07").set({
      userId: ALICE_UID,
      dateKey: "2026-12-07",
      streakDay: 2,
      rewardBcp: 50,
      createdAt: pastDate(500),
    })
  );

  // Ledger creation & scoped query alignment
  await assertSucceeds(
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

  // User cannot fabricate ADJUSTMENT transactions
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

  // ADMOB_REWARD transaction claiming withdrawableEligible=true must be rejected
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

  // Filtered query succeeds, unfiltered fails, cross-user fails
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

  // Withdrawal request & cancellation vs admin payout
  await assertSucceeds(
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

  // Self-referral fails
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

  // Alice legitimately redeems Bob's referral code
  await assertSucceeds(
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

  // Duplicate referral create by Alice fails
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

  // User can persist own ad_cooldowns record with valid past timestamp, Bob cannot read it
  await assertSucceeds(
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
  await assertFails(
    bob.collection("users").doc(ALICE_UID).collection("ad_cooldowns").doc("watch_ad").get()
  );

  // Winner Ad Bonus claim allows one immutable claim per room
  await assertSucceeds(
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
    alice.collection("users").doc(ALICE_UID).collection("winner_ad_claims").doc("room_win_1").set({
      userId: ALICE_UID,
      roomId: "room_win_1",
      rewardBcp: 15,
      adNetwork: "UNITY",
      idempotencyKey: "win_ad_room_win_1_dup",
      createdAt: pastDate(500),
    })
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

  // First ad claim creation succeeds
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("ad_claims").doc("claim_xyz_1").set({
      userId: ALICE_UID,
      claimId: "claim_xyz_1",
      featureKey: "spin_wheel",
      rewardBcp: 25,
      createdAt: ts,
    })
  );

  // Replay or mutation or cross-user read denied
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("ad_claims").doc("claim_xyz_1").set({
      userId: ALICE_UID,
      claimId: "claim_xyz_1",
      featureKey: "watch_ad",
      rewardBcp: 20,
      createdAt: pastDate(1000),
    })
  );
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("ad_claims").doc("claim_xyz_1").update({
      rewardBcp: 50,
    })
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

  // Admin creates AUTOMATIC and MANUAL tasks, plus link-only campaign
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
  await assertSucceeds(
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
  // Spoofing APPROVED status with wrong rewardBcp or wrong doc id fails
  await assertFails(
    alice.collection("task_submissions").doc("spoof_auto").set({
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

  // Alice applies Bob's code atomically (+20 BCP referee bonus, +100 BCP L1 pending referrer bonus)
  await assertSucceeds(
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
  await assertSucceeds(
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
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      referredBy: BOB_UID,
      referredByCode: "BCPBOB1",
      referralChain: [BOB_UID],
      totalBcpEarned: 20,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    alice.collection("wallets").doc(ALICE_UID).update({
      totalBalance: 20,
      eligibleBalance: 0,
      nonCashableBalance: 20,
      lifetimeEarned: 20,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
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

  // Duplicate referredBy update on Alice's user profile is blocked
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      referredBy: CHARLIE_UID,
      referredByCode: "BCPCHA1",
      updatedAt: pastDate(500),
    })
  );

  // Direct 2-way circular swap (Bob tries to redeem Alice's code) is blocked server-side
  await assertFails(
    bob.collection("referrals").doc(BOB_UID).set({
      referrerUserId: ALICE_UID,
      referredUserId: BOB_UID,
      referredUserName: "Bob",
      referralCode: "BCPALI1",
      level: 1,
      referrerRewardBcp: 100,
      refereeRewardBcp: 20,
      withdrawableEligible: false,
      status: "PENDING_REFERRER_CLAIM",
      createdAt: pastDate(500),
    })
  );

  // Spoofed L1 payout pointing to wrong owner for BCPBOB1 is blocked
  await assertFails(
    charlie.collection("referral_payouts").doc(`payout_${CHARLIE_UID}_L1`).set({
      referrerUserId: ALICE_UID,
      referredUserId: CHARLIE_UID,
      referredUserName: "Charlie",
      referralCode: "BCPBOB1",
      level: 1,
      referrerRewardBcp: 100,
      refereeRewardBcp: 20,
      withdrawableEligible: false,
      status: "PENDING_REFERRER_CLAIM",
      createdAt: pastDate(500),
    })
  );

  // Multi-hop circular chain (Bob -> Charlie -> Bob) is blocked server-side
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(CHARLIE_UID).update({
      referredBy: ALICE_UID,
      referredByCode: "BCPALI1",
      referralChain: [ALICE_UID, BOB_UID],
      updatedAt: ts,
    });
  });
  await assertFails(
    bob.collection("referrals").doc(BOB_UID).set({
      referrerUserId: CHARLIE_UID,
      referredUserId: BOB_UID,
      referredUserName: "Bob",
      referralCode: "BCPCHA1",
      level: 1,
      referrerRewardBcp: 100,
      refereeRewardBcp: 20,
      withdrawableEligible: false,
      status: "PENDING_REFERRER_CLAIM",
      createdAt: pastDate(500),
    })
  );

  // Bob sees Alice in Referral History and settles pending L1 bonus cleanly
  await assertSucceeds(bob.collection("referrals").where("referrerUserId", "==", BOB_UID).get());
  await assertSucceeds(bob.collection("referral_payouts").where("referrerUserId", "==", BOB_UID).get());
  await assertSucceeds(bob.collection("transactions").doc(`tx_ref_L1_${ALICE_UID}_${BOB_UID}`).get());
  await assertSucceeds(bob.collection("transactions").doc(`tx_ref_comm_demo_L1_${BOB_UID}`).get());
  await assertSucceeds(bob.collection("transactions").doc(`tx_ref_host_${BOB_UID}_${ALICE_UID}`).get());
  await assertSucceeds(
    bob.collection("referral_payouts").doc(`payout_${ALICE_UID}_L1`).update({ status: "CREDITED" })
  );
  await assertSucceeds(
    bob.collection("referrals").doc(ALICE_UID).update({ status: "CREDITED" })
  );
  // Re-claiming already CREDITED referral is blocked
  await assertFails(
    bob.collection("referral_payouts").doc(`payout_${ALICE_UID}_L1`).update({ status: "CREDITED" })
  );
  await assertFails(
    bob.collection("referrals").doc(ALICE_UID).update({ status: "PENDING_REFERRER_CLAIM" })
  );
  // Alice cannot read Bob's pending tx id existence probe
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

  // Full Scratch Card claim writes (+30 BCP -> 50 BCP total) succeed
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("ad_claims").doc(claimId).set({
      userId: ALICE_UID,
      claimId,
      featureKey: "scratch_card",
      rewardBcp: 30,
      createdAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("scratch_sessions").doc(idemKey).set({
      userId: ALICE_UID,
      dateKey: "2026-12-16",
      rewardBcp: 30,
      verifiedByBackend: false,
      createdAt: pastDate(1000),
    })
  );
  await assertSucceeds(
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
  await assertSucceeds(
    alice.collection("wallets").doc(ALICE_UID).update({
      totalBalance: 50,
      eligibleBalance: 0,
      nonCashableBalance: 50,
      lifetimeEarned: 50,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      totalBcpEarned: 50,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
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

  // Replay / duplicate claim and cross-user read of existing tx are strictly denied
  await assertFails(bob.collection("transactions").doc(txId).get());
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("ad_claims").doc(claimId).set({
      userId: ALICE_UID,
      claimId,
      featureKey: "scratch_card",
      rewardBcp: 30,
      createdAt: pastDate(500),
    })
  );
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

