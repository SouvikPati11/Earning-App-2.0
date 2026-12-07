# Admin Setup & Role-Based Access Control

Only verified administrators may access **Admin Panel** controls and admin-scoped Firestore queries.

## First-Admin Bootstrap Procedure
1. A verified bootstrap admin email (`souvikpatiofficial@gmail.com`) is configured in:
   - `/firestore.rules` (`isBootstrapAdmin()` checks BOTH `request.auth.token.email_verified == true` AND matching lowercase email).
   - `AuthRepository.kt` (`BOOTSTRAP_ADMIN_EMAIL`).
   - `backend/cloudflare-worker/wrangler.toml` (`BOOTSTRAP_ADMIN_EMAIL`).
2. When that designated Google account signs in on first launch, `AuthRepository.ensureUserInitialized()` writes `/admins/{uid}` (`role = "SUPER_ADMIN"`, `active = true`).
3. Unverified or spoofed email tokens are explicitly rejected by `/firestore.rules`.
4. After first login, the Super Admin can grant or manage additional moderators/finance admins from **Admin Panel → Ops & RBAC → Admin Role Management**, writing signed role records to `/admins/{targetUid}`.

## Operational Controls
- **Overview**: Circulating BCP, pending submissions, open withdrawals, and immutable `/audit_logs`.
- **Users & Wallet**: Search accounts, suspend/ban/reactivate status, and execute credit/debit/reversal wallet adjustments with mandatory audit reasons.
- **Tasks & Queue**: Create/edit missions and approve/reject `PENDING` user submissions.
- **Withdrawals**: Advance payout lifecycle (`REQUESTED → PENDING → UNDER_REVIEW → APPROVED → PAID` or `REJECTED`) and configure payment method rails/rates/fees.
- **Config**: Live-update Check-in, Scratch, Spin, AdMob units/caps, and Ludo arena rules.
