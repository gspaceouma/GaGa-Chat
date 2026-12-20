# GaGa Chat Firebase Backend Migration Plan

Status: approved for planning and isolated implementation; production cutover is NOT authorized by this document.

## Current execution constraint — Spark only

The owner has explicitly selected the Firebase Spark (free) plan and prohibited enabling billing. The current phase must therefore remain Spark-only. Follow [FIREBASE_SPARK_SETUP.md](FIREBASE_SPARK_SETUP.md) for Android-phone Console steps and strict billing guardrails.

This phase may prepare and test Firebase Authentication, Firestore, FCM, Analytics, and Crashlytics within their applicable free quotas. It must not link a Cloud Billing account, upgrade to Blaze, provision Cloud Storage, deploy Cloud Functions or Cloud Run, or create other billable resources.

A Spark-only setup is not a complete replacement for the existing Supabase backend. Media storage and trusted LiveKit token issuance remain on their existing trusted Supabase paths until a separately approved non-billable architecture or a new billing decision exists.

## Goal

Move GaGa Chat's authoritative backend from Supabase to Firebase only if a technically complete, secure, and affordable migration can be achieved, while preserving the Android application identity (`gagachat.app`), Play signing lineage, existing accounts, conversations, attachments, calling, and current native UI.

## Current repository facts

- The Android app is Kotlin/Compose and currently depends on Supabase Auth, PostgREST, Realtime, and Storage.
- Firebase is currently used for FCM, Analytics, and Crashlytics. The `:core:firebase` transport flag defaults to OFF.
- The current Firebase capability manifest says Spark, with Firebase Auth, Firestore mirror, and Realtime Database not yet enabled.
- Firestore rules currently describe a mirror-only model; RTDB rules deny most application data paths.
- LiveKit room JWTs are currently minted by the Supabase `livekit-token` Edge Function. Its signing secret must remain server-side.
- The repo's documented migration set is not a complete representation of production: manually-created production tables are known to exist. Replaying only committed migrations is not a valid data/schema migration.

## Target Firebase architecture

| Capability | Target |
| --- | --- |
| Identity and sessions | Firebase Authentication |
| Profiles, contacts, friend requests, groups | Cloud Firestore |
| Conversations, messages, receipts, typing state | Firestore, with RTDB only for high-frequency ephemeral presence/typing if load tests justify it |
| Push and incoming-call notifications | Firebase Cloud Messaging |
| Analytics and crash reports | Firebase Analytics + Crashlytics |
| Attachments | Cloud Storage for Firebase (not available on this project's Spark-only phase); alternatively an explicitly approved external object-storage design |
| LiveKit token issuance | Authenticated trusted server endpoint. Cloud Functions/Cloud Run are excluded from Spark-only scope; retain the existing trusted Supabase function unless a separately approved trusted host is available |
| Offline cache and outbox | Existing Room + WorkManager implementation |

## Hard prerequisites / blockers

1. Obtain a verified schema and data export from the original Supabase production project. The repository migrations alone are incomplete.
2. Establish an identity mapping from each Supabase Auth user UUID to a Firebase Auth UID. Do not assume the IDs can be reused without checking.
3. Determine whether password hashes can be safely imported. If not, plan a secure account-recovery/password-reset or staged re-authentication flow; never collect users' existing passwords.
4. Export and inventory media objects and their references before replacing Supabase Storage.
5. Keep LiveKit token issuance on a trusted server. Never mint tokens in the Android client or expose signing secrets. Cloud Functions/Cloud Run are out of scope while billing is prohibited.
6. Confirm Firebase project quotas, indexes, rules, App Check, OAuth fingerprints, and notification delivery on a staging app before rollout.

## Billing constraint

The project must remain on Spark. Do not upgrade to Blaze, attach or change a Cloud Billing account, add a payment method, or enable billing APIs. Cloud Storage for Firebase and Cloud Functions/Cloud Run are not part of this Spark-only implementation. Do not deploy resources that prompt for billing. No paid deployment or billing change is authorized.

## Migration sequence

### Phase 0 — preserve and inventory
- Keep the original Supabase project and its data untouched.
- Keep the current Play production release and app endpoint unchanged.
- Capture table definitions, indexes, constraints, RLS policies, RPCs, triggers, storage buckets, object manifests, Auth users/providers, and Edge Function behavior.
- Create a versioned source-to-target mapping and checksums/counts for each export.

### Phase 1 — Firebase Spark foundation (staging only)
- Verify the existing Firebase project remains on Spark and billing is not linked.
- Configure only the required Firebase Authentication providers for test accounts.
- Create Firestore in production mode only if needed; decide the database location carefully because it cannot be changed later.
- Keep Firestore access deny-by-default; do not treat the current mirror rules as a complete authoritative backend policy.
- Keep RTDB disabled unless a specific free-tier use case and rules test justify it.
- Validate FCM token registration/rotation and existing notification delivery.
- Use synthetic test identities and data only. Keep the production Supabase transport active.

### Phase 2 — data migration and identity (blocked for production data)
- Import no real production user data during Spark-only preparation.
- Validate identity mapping and password migration/recovery strategy using test identities only.
- Keep production media on Supabase Storage.
- Compare synthetic fixture counts, relationships, message ordering, timestamps, and access-control outcomes.

### Phase 3 — Android implementation (staging only)
- Introduce Firebase-backed repository implementations behind interfaces; retain Supabase implementations as rollback adapters.
- Do not switch production auth/session handling to Firebase until identity migration and account recovery are proven.
- Exercise Firestore listeners and Room-backed paging/outbox with synthetic staging data.
- Keep media upload/download and signed URL handling on Supabase Storage.
- Keep server-side LiveKit token issuance on the existing trusted Supabase Edge Function.
- Keep FCM, Analytics, Crashlytics, app links, package name, and UI behavior stable.
- Keep `FIREBASE_TRANSPORT_ENABLED` default OFF; do not enable it in a production release.

### Phase 4 — verification
- Unit, emulator, Firestore rules-emulator, integration, offline/reconnect, duplicate-send, multi-device, and load tests.
- Verify user isolation, group membership, blocking/reporting, deletion, retention, and abuse controls.
- Verify push and incoming-call behavior with the app backgrounded and force-stopped where Android permits.
- Verify no server secrets exist in the APK or repository.
- Build and install a staging/internal-test artifact; do not publish to production until all gates pass.

### Phase 5 — controlled cutover and rollback (not authorized)
- A production cutover requires a separate explicit approval.
- Reconcile final deltas and validate counts/checksums before switching clients.
- Keep the Supabase project available and unchanged through the agreed rollback window.
- Decommission Supabase only after explicit approval and verified backups.

## Release gates

- [ ] Complete production schema and data export obtained
- [ ] Auth UID mapping and password migration/recovery plan validated
- [ ] Media bytes and references migrated and verified
- [ ] Firebase security rules and App Check tested
- [ ] Trusted LiveKit token service remains server-side and is security-tested
- [ ] Spark-only restriction maintained; no billing account linked and no billable resources created
- [ ] Android build, install, sign-in, messaging, calls, and media pass
- [ ] Internal/closed test sign-off
- [ ] Explicit production cutover approval

## Current action

This branch is isolated from `main`. The Spark-only runbook has been added. No Firebase Console setting, production endpoint, Supabase data, Play release, or billing plan has been changed by these GitHub documentation commits.