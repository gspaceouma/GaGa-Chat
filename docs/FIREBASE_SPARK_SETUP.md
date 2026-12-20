# GaGa Chat — Firebase Spark-only setup

Status: implementation preparation only. This runbook explicitly forbids enabling billing or creating billable resources.

## Project identity

- Firebase / Google Cloud project: `oumaga-chat-app`
- Project number: `685284450078`
- Android application ID: `gagachat.app`
- Firebase Android app ID: `1:685284450078:android:5c09355b760faa9fa5730f`
- Firebase plan: Spark (free)
- Production data authority: existing Supabase project until a separately approved migration and cutover.

## Allowed on Spark

1. Firebase Authentication for a staging sign-in experiment, after enabling only the providers the app actually supports.
2. Cloud Firestore on the free quota for a small, isolated staging dataset and rules testing.
3. Firebase Cloud Messaging (FCM) for push delivery.
4. Firebase Analytics and Crashlytics, subject to their product terms and quotas.
5. Firebase Hosting already configured for the website; do not change its production deployment as part of this backend exercise.

## Explicitly prohibited in this phase

- Do not upgrade to Blaze, attach or change a Cloud Billing account, add a payment method, or enable billing APIs.
- Do not create Cloud Storage buckets or deploy Firebase Storage rules. Cloud Storage for Firebase is not available on Spark for this project.
- Do not deploy Cloud Functions or Cloud Run services. Do not create other billable Google Cloud resources.
- Do not disable, delete, pause, or modify the original Supabase project, its Auth users, database, Storage buckets, or Edge Functions.
- Do not change Android production endpoints, turn on the Firebase transport flag in a release build, or switch the production app to Firebase.
- Do not import real user data or credentials into a test Firestore database. Use synthetic staging accounts and records only.
- Never put Firebase Admin credentials, service-account JSON, LiveKit secrets, or other private credentials in the repository or Android app.

## Android-phone Console checklist

Use the Google account that owns the existing Firebase project. Verify the project ID in both Firebase Console and Google Cloud Console before changing settings.

### 1. Confirm the plan without changing it

- Open Firebase Console and select `oumaga-chat-app`.
- Open Project settings / Usage and billing.
- Confirm the plan is Spark.
- Do not select Upgrade, Modify plan, or Link billing account.
- In Google Cloud Console, select the same project ID. Do not enable billing.

### 2. Authentication (staging only)

- Open Build → Authentication → Get started.
- Enable Email/Password only if it matches the current GaGa sign-in flow.
- Do not enable anonymous sign-in as a substitute for account migration.
- Do not disable or modify the existing Supabase authentication flow.
- Use a clearly marked test account; never ask existing users to re-register during this preparation phase.

### 3. Firestore (staging only)

- Open Build → Firestore Database → Create database.
- If a database must be created, choose production mode so access starts denied; do not choose test mode.
- Before selecting a location, confirm the intended user geography, data residency requirements, and latency. Firestore database location cannot be changed after creation.
- Do not import production records.
- Do not deploy the repository's current mirror-oriented rules as if they were a complete Firebase-authoritative policy. Those rules deliberately deny client-side chat creation and depend on trusted backend provisioning.
- Keep Firestore experimental and isolated until the Firebase repository adapters, authorization model, and Emulator Suite tests are complete.

### 4. FCM

- Keep the existing Firebase Android app registration and FCM configuration.
- Verify the app's package name and signing fingerprints match the existing registered Android app.
- FCM can be used for notification transport, but it does not replace the trusted backend needed to authorize call invitations or mint LiveKit tokens.
- Never place service-account credentials in the Android app.

### 5. Verify Google Cloud Console

- Confirm the selected project is `oumaga-chat-app`.
- Confirm billing remains unlinked / disabled for this project.
- Do not enable APIs that prompt for billing or create billable resources.
- If the Console displays a billing prompt, cancel and return without proceeding.

## Repository implementation gates

- Keep `firebase_capabilities.plan` set to `spark`.
- Keep `firebase_auth`, `firestore_mirror`, and `realtime_database` capability flags false until the Console configuration, Android integration, rules, and automated tests are actually verified. Do not treat a source-manifest flag as proof that a Console product is enabled.
- Keep `FIREBASE_TRANSPORT_ENABLED` default OFF.
- Keep Supabase as the production source of truth and preserve the existing rollback path.
- Add Firebase Auth / Firestore adapters behind interfaces; only exercise them with staging identities and synthetic data.
- Add Firebase Emulator Suite tests for authentication boundaries, user isolation, participant checks, and denied-by-default behavior before any client write path is enabled.
- Continue using the existing approved push path; FCM is a transport, not an authorization system.
- Leave media upload/download on the current Supabase Storage path. This is not a full Supabase replacement.
- Keep LiveKit token issuance on the existing trusted server path. Do not attempt to mint room tokens from Android or from a public Firebase client.

## What Spark-only does not deliver

A Spark-only implementation cannot complete the current full-backend migration requirements for Firebase Storage-backed attachments or Cloud Functions / Cloud Run-based trusted LiveKit token issuance. Those remain blocked until a separately approved, funded architecture is available. Do not claim the app is fully migrated while those dependencies remain.

## Completion evidence required

- Screenshot or written confirmation that the Firebase project is still on Spark and billing was not linked.
- Authentication provider state verified in Console.
- Firestore database location and production-mode state recorded, if a database was created.
- Emulator Suite rules tests passing.
- Android staging build and test results, with no production endpoint changes.
- A clear list of capabilities still served by Supabase.
