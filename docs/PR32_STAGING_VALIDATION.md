# PR #32 staging validation record

Date: 2026-12-11

## Target

- Staging project: `nbwugievpiurxjdhkixo` (Oumaga.org, ap-southeast-2).
- Production project `fcjgbbmfqdkucfpqjxae` was inspected read-only and was not modified.
- Production Android source baseline remains 2.11.0 Build 91.

## Staging-only schema

The repository documents 27 unversioned production tables and explicitly requires capturing the real baseline rather than reconstructing it from memory (`docs/SCHEMA_BASELINE.md`). To avoid pretending the new project has a complete backend, the staging setup used a narrow test fixture only for the core message RPC contract:

- `public.users`, `public.chats`, `public.messages`, and `public.blocked_users`.
- Production-shaped message/chat columns and the observed global `local_id` and sender/local-ID unique indexes.
- Test equivalents of the message membership guard, block/rate-limit trigger, and last-message trigger.
- The fixture is not a replacement for a complete schema baseline or a full app staging environment.

## Checks performed

- Applied the PR #32 regional/reconciliation migration to the test fixture.
- Same sender + same local ID + same payload returns the original message UUID.
- Same sender + same local ID + altered payload is rejected.
- Cross-sender collision against the production-shaped global `local_id` unique index is rejected.
- A blocked direct-message send is rejected by the existing-style guard path.
- Chat unread count increments once on an idempotent send.
- The above idempotency checks still pass after direct API execution is revoked from trigger-only helper functions.
- Retention SQL queues all three sample private Storage URLs (image, voice object, thumbnail) before scrubbing the message row.
- Service-role-only queue RPCs return pending work, increment failure attempts, and acknowledge completed object deletion.
- All test data was wrapped in transactions and rolled back.

## Security changes

- Revoked API EXECUTE for `anon` and `authenticated` on the staging `public.rls_auto_enable()` helper.
- PR migration revokes API EXECUTE from message trigger-only helpers when present.
- Regional assignment and blocked-user lookup indexes added.
- Queue table is private in `gaga_private`; worker access is through public-schema RPCs granted only to `service_role`.
- Staging security advisor no longer reports anonymous-callable SECURITY DEFINER functions. The remaining two warnings are the intended authenticated RPCs `send_message` and `gaga_get_regional_policy`.

## Not yet complete

- Full production schema baseline capture and replay.
- End-to-end RPC testing against all real production triggers and RLS policies.
- Deploy and schedule `supabase/functions/gaga-storage-retention/index.ts` in staging; no Edge Function has been deployed. The queue and SQL wrappers are tested, but physical Storage object deletion has not yet been executed.
- Cryptographic regional-policy issuer and server-side signature verification. Do not assign or activate regional policies until this exists; client-side pinned-key verification remains fail-closed.
- Physical Android QR, Bluetooth, Wi-Fi Direct, media, voice, and call tests.
- Extend nearby transport beyond text.
- Play Console upload-key acceptance confirmation.

No production database, Firebase configuration, Play release, or main branch was changed.

## Follow-up verification — 2026-12-11

### Production schema inventory (read-only)

A read-only catalog inspection was completed against the live project using the project-linked Supabase connection. The inventory currently reports 77 tables in `public`, 3 in `gaga_private`, and 1 in `nx_private`. This is a live metadata inventory only; it is not a schema dump and contains no production row data. The older 27-table debt register in `docs/SCHEMA_BASELINE.md` still needs reconciliation against the current inventory and the migration-created table set before it can be called complete.

The production `messages` table currently has no `expires_at` column in its live catalog. PR #32's first migration adds it with `ADD COLUMN IF NOT EXISTS`; therefore the retention migration depends on applying the first migration before the queue migration. This ordering is preserved by the timestamped filenames. The production `chat-media` and `voice-messages` buckets both exist and are private. No retention cleanup cron job is currently registered in production; the PR migration schedules the cleanup RPC only when `cron.job` exists. None of these production settings were changed.

### Staging worker deployment

- Deployed `gaga-storage-retention` to the isolated staging project as Edge Function version 1.
- Gateway JWT verification is enabled (`verify_jwt=true`).
- Deployment status is ACTIVE.
- No production deployment was made.
- The function has not yet been invoked with a service-role JWT, and no physical Storage object deletion has been executed. A trusted scheduler and a controlled end-to-end object deletion test remain required.

### Remaining staging and release gates

- Staging still contains a narrow core-chat fixture, not the complete production schema. Its advisor reports seven RLS-enabled tables without table policies; these are expected in the isolated fixture/private-schema design but also confirm that it must not be treated as full application staging. The fixture's public core tables have broad SQL grants constrained by RLS; they are not a substitute for production's detailed policy set.
- The live schema baseline must be captured through an authenticated Supabase CLI schema dump and reconciled with all migration-created objects. The connector's catalog inventory is insufficient to reproduce all constraints, policies, indexes, grants, triggers, and function bodies safely.
- Regional policy signing is still not deployable: no private signing key has been provisioned, no public key is pinned in the production Android build, and the database's `signature_verified` field is not cryptographic proof. Do not activate policies.
- Nearby transfer remains text-only. Photo/document/voice/call relay and physical-device BLE/Wi-Fi Direct/QR lifecycle testing remain outstanding.
- Android build and emulator visual CI runs for the latest observed commit were cancelled; only the privacy workflow completed successfully. A successful current-head Android build and visual regression run are still required.
- No Play Console upload-key acceptance or physical-device validation was performed.

**Status:** staging SQL contract tests passed; staging retention function deployed but not end-to-end exercised; current-head release validation is incomplete. PR remains draft/open/unmerged. Production database, Firebase, main branch, and Play release remain unchanged.

### Retention worker host-boundary hardening — 2026-12-11

A review found that the worker parsed an allowlisted bucket/path but did not require the queued URL's host to belong to the same Supabase project. The worker now validates the URL origin against the configured `SUPABASE_URL` before it will construct a Storage deletion request. Credentials embedded in URLs are rejected. The updated function was redeployed to the isolated staging project as version 2 (ACTIVE, `verify_jwt=true`). This is a defense-in-depth check; it does not replace the still-required controlled object deletion test.


### Retention URL parser isolation and CI tests — 2026-12-11

- Extracted the Storage URL allowlist parser into `storage_object.ts`, imported by the worker.
- Added Deno tests for accepted public/signed/authenticated URLs; foreign-origin and credential rejection; bucket/mode/path allowlists; malformed URLs; encoded traversal; and control characters.
- Added a path-filtered GitHub Actions workflow to type-check and run these tests.
- The first CI attempt exposed a control-character validation bug; it was corrected to use explicit ASCII control-code ranges. The rerun passed type-checking and all four parser test groups (run `48768606083`, job `149926671422`). The staging deployment remains version 2 and still contains the prior inline parser; do not treat the new module as deployed until version 3 is deployed and verified.
