# Security Model

BCP Arena applies defense-in-depth across client, database rules, and serverless edge verification:

1. **Zero Hardcoded Secrets**:
   - No API keys, service account JSON files, keystores, OAuth client secrets, or private tokens exist in source control.
   - `BACKEND_BASE_URL` and Worker credentials live strictly in environment secrets / `wrangler secret`.
2. **Authentication & App Check**:
   - Enforces Google Sign-In via Jetpack Credential Manager + Firebase Auth (`signInAnonymously()` and unauthenticated writes are disabled).
   - Initializes Firebase App Check (`PlayIntegrityAppCheckProviderFactory` in release builds).
3. **Zero-Trust Firestore Rules**:
   - All balance updates check `totalBalance == eligibleBalance + nonCashableBalance` and non-negative invariants.
   - Ledger transactions (`/transactions`) and Admin audit logs (`/audit_logs`) are strictly append-only (no client or admin updates/deletions).
   - Duplicate check-in, scratch, spin, ad reward, and withdrawal credits are prevented using deterministic document IDs and `idempotencyKey` fields.
4. **Role-Based Access Control (RBAC)**:
   - Unverified email tokens cannot escalate via `isBootstrapAdmin()`.
   - Admin listeners (`AdminViewModel`) are only composed in UI after admin authorization is verified, preventing unauthorized permission noise or exposure.
5. **AdMob & Financial Compliance**:
   - Rewarded Ads cannot mint cashable BCP (`withdrawableEligible == false` enforced at app, worker, and Firestore rules layers).
   - High-risk payout rails (`IMPS`, `BINANCE`, `USDT`) ship disabled until compliance verification is completed.
