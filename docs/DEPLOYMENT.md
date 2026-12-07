# Deployment Guide

Follow this end-to-end checklist when deploying **BCP Arena** to production:

## 1. Firebase Spark Project
- Verify Firebase Auth Google provider is enabled and Debug + Release SHA-1/SHA-256 fingerprints are added.
- Deploy Firestore security rules:
  ```bash
  firebase deploy --only firestore:rules
  ```
- Confirm `app/google-services.json` and `app/src/main/res/values/firebase_applet_config.xml` match your production Firebase project and Firestore database ID.

## 2. Cloudflare Worker Backend (Optional Trusted Edge API)
- Configure `backend/cloudflare-worker/wrangler.toml`.
- Upload `GOOGLE_CLIENT_EMAIL` and `GOOGLE_PRIVATE_KEY` using `wrangler secret put`.
- Run `npm run deploy` inside `backend/cloudflare-worker/`.
- Add the worker URL to `BACKEND_BASE_URL` in CI/AI Studio Secrets.

## 3. AdMob Production Units
- Replace `manifestPlaceholders["admobAppId"]` in `app/build.gradle.kts` with your production AdMob App ID.
- Sign in as the Admin account (`souvikpatiofficial@gmail.com`) and configure production Rewarded/Banner Ad Unit IDs in **Admin Panel → Config → AdMob Controls**.

## 4. Build & Distribute
- Push a `v1.0.0` Git tag or trigger `build_release_apk_aab` in GitHub Actions with `KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD`, and `GOOGLE_SERVICES_JSON_BASE64` configured.
- Download `app-release.aab` and upload to Google Play Console (Internal Testing → Production).
