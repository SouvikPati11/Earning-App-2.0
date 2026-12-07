# Withdrawal Workflow & Single Wallet Accounting

BCP Arena maintains **exactly one user-facing BCP Wallet** (`/wallets/{userId}`) tracking:
- `eligibleBalance`: BCP earned from approved tasks, eligible campaigns, daily check-ins (where configured), and admin credits.
- `nonCashableBalance`: In-app-only BCP from Google AdMob Rewarded Ads and non-cashable perks.
- `totalBalance = eligibleBalance + nonCashableBalance` (enforced by `/firestore.rules`).
- `pendingReserved`: BCP locked in active withdrawal requests.

## Supported Payment Rails
Managed dynamically in `/app_settings/withdrawals` via **Admin Panel → Withdrawals**:
- **UPI** (Enabled by default)
- **Digital Gift Voucher (`GIFT_CARD`)** (Enabled by default)
- **IMPS / Bank Transfer** (Disabled by default pending KYC/tax compliance)
- **Binance Pay (`BINANCE`)** (Disabled by default pending regional compliance)
- **USDT (`USDT`)** (Disabled by default pending regulatory review)

## Lifecycle & Ledger Transitions
1. **Request (`REQUESTED`)**: User selects an enabled rail and submits amount + destination details. `WithdrawalRepository.requestWithdrawal()` runs an atomic Firestore transaction that verifies `eligibleBalance >= amountBcp`, decrements `eligibleBalance`, increments `pendingReserved`, snapshots `exchangeRateAtRequest`, `feeBcp`, `netBcp`, and `estimatedPayoutAmount`, and appends an immutable `WITHDRAWAL_RESERVE` ledger transaction.
2. **Review (`PENDING` → `UNDER_REVIEW` → `APPROVED`)**: Finance Admin reviews payout details and optional UTR/reference.
3. **Completion (`PAID`)**: Admin marks payout as paid with payment reference; appends `WITHDRAWAL_PAID` transaction and updates `pendingReserved` / `lifetimeWithdrawn`.
4. **Cancellation or Rejection (`CANCELLED` / `REJECTED`)**: Executes a single-release atomic transaction moving `amountBcp` out of `pendingReserved` back to `eligibleBalance` and appending `WITHDRAWAL_RELEASE`—preventing duplicate refunds (`firestore.rules` blocks re-cancelling already-terminal requests).
