# BCP Arena — Android Earning & Ludo Application

**BCP Arena** is a production-oriented Kotlin & Jetpack Compose Android application featuring a unified single BCP Wallet, verified earning modules, an interactive multiplayer Ludo arena, Google AdMob integration, push/in-app notifications, and a zero-trust in-app Admin Panel.

## Key Features
- **Google Sign-In & RBAC**: Credential Manager (`GetSignInWithGoogleOption`) + Firebase Authentication + Firestore profile sync + server-controlled Admin role verification (`/admins/{uid}`).
- **Single BCP Wallet**: Unified wallet (`/wallets/{userId}`) with immutable transaction ledger (`/transactions/{txId}`), duplicate-claim idempotency keys, atomic balance transactions, and compliance separation between `eligibleBalance` and `nonCashableBalance`.
- **Earning Modules**:
  - 7-Day Streak Daily Check-In
  - Interactive Scratch Card (Canvas foil)
  - Disclosed-Odds Spin Wheel
  - Admin-Managed Tasks & Submission Verification
  - Policy-Compliant Google AdMob Rewarded Ads (strictly non-cashable BCP)
- **Withdrawal System**: Configurable rails (`UPI`, `GIFT_CARD`; with `IMPS`, `BINANCE`, `USDT` gated off by default pending compliance checks), locked rate & fee snapshots at request time, and full status workflow (`REQUESTED → PENDING → UNDER_REVIEW → APPROVED → PAID / REJECTED / CANCELLED`).
- **Ludo Game System**: 2P/3P/4P online real-time Firestore rooms, friend room codes, 15×15 interactive Jetpack Compose Canvas board, safe star tiles, captures, 3-six penalty, leaderboard, match history, and an offline Bot Practice Mode.
- **In-App Admin Panel**: User management, audited wallet adjustments, task CRUD & review queue, withdrawal processing & rail settings, reward/AdMob/Ludo configuration, announcements, campaigns, support ticket replies, and immutable audit logs.
- **Spark Plan Compatible**: Zero reliance on Firebase Cloud Functions, Cloud Storage, or Blaze billing. Includes a ready-to-deploy free-tier Cloudflare Worker (`/backend/cloudflare-worker`).

## Documentation Index
1. [Project Architecture](docs/PROJECT_ARCHITECTURE.md)
2. [Database Schema](docs/DATABASE_SCHEMA.md)
3. [Firestore Security Rules](docs/FIRESTORE_SECURITY_RULES.md)
4. [Firebase Setup](docs/FIREBASE_SETUP.md)
5. [Google Sign-In Setup](docs/GOOGLE_SIGN_IN_SETUP.md)
6. [AdMob Setup](docs/ADMOB_SETUP.md)
7. [Notification Setup](docs/NOTIFICATION_SETUP.md)
8. [Backend Setup (Cloudflare Workers)](docs/BACKEND_SETUP.md)
9. [Admin Setup & Bootstrap](docs/ADMIN_SETUP.md)
10. [Withdrawal Workflow](docs/WITHDRAWAL_WORKFLOW.md)
11. [Ludo Game Rules](docs/LUDO_GAME_RULES.md)
12. [GitHub Actions CI/CD Setup](docs/GITHUB_ACTIONS_SETUP.md)
13. [Build and Release Guide](docs/BUILD_AND_RELEASE.md)
14. [Security Model](docs/SECURITY.md)
15. [Deployment Guide](docs/DEPLOYMENT.md)
