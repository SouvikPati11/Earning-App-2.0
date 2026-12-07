# Firestore Security Rules

`/firestore.rules` implements zero-trust authorization and financial invariant checks designed for Firebase Spark Plan deployments.

## Key Security Properties
1. **Strict Authentication Gate**: Every collection denies unauthenticated (`request.auth == null`) reads and writes.
2. **PII & Cross-User Isolation**:
   - Users can only read/write their own `/users/{uid}`, `/wallets/{uid}`, `/transactions`, `/withdrawals`, `/task_submissions`, `/daily_checkins`, `/scratch_sessions`, `/spin_sessions`, `/ad_rewards`, `/support_requests`, and `/users/{uid}/notifications`.
3. **Zero Client Self-Escalation**:
   - `users` documents reject updates that modify `accountStatus`.
   - `admins/{uid}` is readable by its owner (so the UI knows whether to show Admin affordances) and writable ONLY by verified Admins.
   - `isBootstrapAdmin()` explicitly requires BOTH `request.auth.token.email_verified == true` AND matching the designated bootstrap admin email.
4. **Single BCP Wallet & AdMob Policy Enforcement**:
   - `wallets/{uid}` enforces `totalBalance == eligibleBalance + nonCashableBalance` and non-negative balances on every write.
   - `ad_rewards` rejects any document where `withdrawableEligible != false`.
   - `transactions` is append-only (`allow update, delete: if false` for everyone—even admins—preserving immutable ledger auditing).
   - `audit_logs` is append-only for verified admins (`allow update, delete: if false`).
5. **Ludo Authorization**:
   - `PRIVATE` Ludo rooms are readable only by joined `playerUids` or admins.
   - Room updates during `ACTIVE` gameplay verify turn integrity (`activePlayerUid()` / participant membership) and prevent arbitrary non-participant edits.

## Local Emulator Verification
Rules are verified with `@firebase/rules-unit-testing` in `/firestore.test.js`:
```bash
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```
