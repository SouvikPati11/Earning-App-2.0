# Database Schema (Cloud Firestore)

The project schema is canonically defined in `/firebase-blueprint.json` and enforced by `/firestore.rules`.

## Core Collections
- **`users/{userId}`**: Public/profile metadata (`userId`, `displayName`, `email`, `photoUrl`, `fcmToken`, `referralCode`, `accountStatus`, `ludoWins`, `ludoMatchesPlayed`, `totalBcpEarned`, timestamps).
- **`users/{userId}/notifications/{notificationId}`**: User-scoped notification inbox (`title`, `body`, `category`, `deepLinkRoute`, `read`).
- **`admins/{userId}`**: Server-controlled RBAC documents (`userId`, `email`, `role`, `permissions`, `active`).
- **`wallets/{userId}`**: Single BCP Wallet per user (`totalBalance`, `eligibleBalance`, `nonCashableBalance`, `pendingReserved`, `lifetimeEarned`, `lifetimeWithdrawn`, `updatedAt`). Invariant: `totalBalance == eligibleBalance + nonCashableBalance`.
- **`transactions/{txId}`**: Immutable financial ledger (`userId`, `type`, `source`, `amount`, `withdrawableEligible`, `status`, `description`, `referenceId`, `idempotencyKey`, `balanceAfter`, `adminReason`, timestamps). Completed entries are never updated or deleted; corrections use `REVERSAL` entries.
- **`tasks/{taskId}`**: Admin-created earning missions (`title`, `description`, `instructions`, `category`, `rewardBcp`, `withdrawableEligible`, `requiresReference`, `requiresUrl`, `externalUrl`, `active`).
- **`task_submissions/{submissionId}`**: User task proof submissions (`userId`, `taskId`, `answerText`, `referenceNumber`, `proofUrl`, `status`, `reviewNote`, `reviewedBy`).
- **`reward_configs/{featureKey}`**: Dynamic configs for `daily_checkin`, `scratch_card`, `spin_wheel`.
- **`daily_checkins/{checkinId}`**, **`scratch_sessions/{sessionId}`**, **`spin_sessions/{sessionId}`**, **`ad_rewards/{rewardId}`**: Activity & fraud/daily-cap records (`ad_rewards` enforces `withdrawableEligible == false`).
- **`withdrawals/{withdrawalId}`**: Payout requests (`method`, `amountBcp`, `feeBcp`, `netBcp`, `exchangeRateAtRequest`, `currencyCode`, `estimatedPayoutAmount`, `paymentDetails`, `status`, `paymentReference`, `idempotencyKey`, `paidAt`).
- **`ludo_rooms/{roomId}`**, **`ludo_matches/{matchId}`**, **`leaderboard/{userId}`**: Real-time multiplayer Ludo state, completed match audit records, and player rankings.
- **`app_settings/{settingKey}`**: JSON payloads for `withdrawals`, `admob`, and `ludo`.
- **`announcements/{announcementId}`**, **`campaigns/{campaignId}`**, **`support_requests/{requestId}`**, **`audit_logs/{logId}`**: Operations, sponsor campaigns, user support, and immutable admin audit logs.
