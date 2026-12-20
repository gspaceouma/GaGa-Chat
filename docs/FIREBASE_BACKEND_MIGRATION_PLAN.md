# GaGa Chat Firebase Backend Migration Plan

Status: approved for planning and isolated implementation; production cutover is NOT authorized by this document.

## Goal

Move GaGa Chat's authoritative backend from Supabase to Firebase while preserving the Android application identity (`gagachat.app`), Play signing lineage, existing accounts, conversations, attachments, calling, and the current native UI.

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
| Attachments | Cloud Storage for Firebase (requires Blaze) or an explicitly approved external object-storage design |
| LiveKit token issuance | Authenticated trusted server endpoint (Cloud Functions/Cloud Run on Blaze, or another explicitly approved trusted host); never mint tokens in the Android client |
| Offline cache and outbox | Existing Room + WorkManager implementation |

## Hard prerequisites / blockers

1. Obtain a verified schema and data export from the original Supabase production project. The repository migrations alone are incomplete.
2. Establish an identity mapping from each Supabase Auth user UUID to a Firebase Auth UID. Do not assume the IDs can be reused without checking.
3. Determine whether password hashes can be safely imported. If not, plan a secure account-recovery/password-reset or staged re-authentication flow; never collect users' existing passwords.
4. Export and inventory media objects and their references before replacing Supabase Storage.
5. Select and fund (if needed) a trusted server for LiveKit token minting. LiveKit secrets must not be placed in app config, GitHub, or the APK.
6. Confirm Firebase project quotas, indexes, rules, App Check, OAuth fingerprints, and notification delivery on a staging app before rollout.

## Billing constraint

The currently configured Firebase project is on Spark. Cloud Storage for Firebase requires Blaze, and Cloud Functions require Blaze. A Spark-only migration cannot provide the app's current attachment-storage and trusted LiveKit-token backend requirements. Do not upgrade billing or create billable resources without explicit owner approval. Set budget alerts and spending limits before any approved paid deployment.

## Migration sequence

### Phase 0 — preserve and inventory
- Keep the original Supabase project and its data untouched.
- Keep the current Play production release and app endpoint unchanged.
- Capture table definitions, indexes, constraints, RLS policies, RPCs, triggers, storage buckets, object manifests, Auth users/providers, and Edge Function behavior.
- Create a versioned source-to-target mapping and checksums/counts for each export.

### Phase 1 — Firebase foundation (staging only)
- Enable/configure Firebase Authentication providers to match current sign-in methods.
- Create Firestore collections and indexes for users, contacts, friend requests, groups, conversations, messages, receipts, and call metadata.
- Configure deny-by-default Firestore and RTDB rules with participant/ownership checks.
- Enable App Check and validate FCM token registration and rotation.
- Keep the production Supabase transport active.

### Phase 2 — data migration and identity
- Import profiles and relational records with deterministic IDs and idempotent upserts.
- Import Auth accounts only after validating password-hash compatibility and UID mapping.
- If password import is not possible, use a secure staged account-recovery flow.
- Migrate attachment metadata and object bytes only after storage target and billing are approved.
- Compare row counts, foreign-key relationships, message ordering, timestamps, and object checksums.

### Phase 3 — Android implementation
- Introduce Firebase-backed repository implementations behind interfaces; retain Supabase implementations as rollback adapters during testing.
- Replace Supabase auth/session handling with Firebase Auth, including session restoration and account recovery.
- Replace database/realtime subscriptions with Firestore/RTDB listeners and Room-backed paging/outbox.
- Replace media upload/download and signed URL handling.
- Replace server-side LiveKit token issuance with a trusted Firebase/Google Cloud endpoint.
- Keep FCM, Analytics, Crashlytics, app links, package name, and UI behavior stable.

### Phase 4 — verification
- Unit, emulator, rules-emulator, integration, offline/reconnect, duplicate-send, multi-device, and load tests.
- Verify user isolation, group membership, blocking/reporting, deletion, retention, and abuse controls.
- Verify push and incoming-call behavior with the app backgrounded and force-stopped where Android permits.
- Verify media upload/download, retries, cancellation, expiry, and access revocation.
- Verify LiveKit token scope and expiry; confirm no server secrets exist in the APK or repository.
- Build and install a signed internal-test AAB; do not publish to production until all gates pass.

### Phase 5 — controlled cutover and rollback
- Use a maintenance/read-only window or a dual-write/catch-up protocol designed to prevent lost messages.
- Reconcile final deltas and validate counts/checksums before switching clients.
- Roll out to internal testers first, then closed testing, then staged production.
- Keep the Supabase project available and unchanged through the agreed rollback window.
- Decommission Supabase only after explicit approval and verified backups.

## Release gates

- [ ] Complete production schema and data export obtained
- [ ] Auth UID mapping and password migration/recovery plan validated
- [ ] Media bytes and references migrated and verified
- [ ] Firebase security rules and App Check tested
- [ ] Trusted LiveKit token service deployed and security-tested
- [ ] No unapproved billing or secrets committed
- [ ] Android build, install, sign-in, messaging, calls, and media pass
- [ ] Internal/closed test sign-off
- [ ] Explicit production cutover approval

## Current action

This branch is isolated from `main`. No Firebase Console setting, production endpoint, Supabase data, Play release, or billing plan has been changed.
