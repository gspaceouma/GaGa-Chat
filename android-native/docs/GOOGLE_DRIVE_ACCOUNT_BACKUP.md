# GaGa Google Account Backup & Restore

Status: implementation specification / staged feature branch. This document is not a claim that backup is already live.

## Product outcome

A user can link and verify a Google account from GaGa, create a private full-account backup in that user's Google Drive, see backup status/history, and restore supported data on a replacement device. Google identity linking is separate from GaGa phone/email authentication: the existing Supabase Auth user ID remains the permanent GaGa identity.

## Storage decision

Use a user-visible `GaGa Chat Backups` folder in the user's My Drive. GaGa creates and manages only its own folder and archive files, and the user can see, copy, or delete those encrypted backups. Request the narrow, non-sensitive `drive.file` OAuth scope only when the user explicitly connects Drive or starts a backup; this scope is limited to files the app creates or the user explicitly opens with the app. Do not request broad `drive` or `drive.readonly` access. This avoids relying on the hidden `appDataFolder`, which is not visible in Drive and may be deleted when the app is uninstalled from the user's Drive.

The Google account must be verified and linked to the existing GaGa account before a backup is created. Never create a second GaGa identity simply because the user selected another Google account. If the Google email is already attached to a different GaGa user, stop and require explicit account recovery/linking; never merge accounts silently.

## Security model

- Google sign-in/linking proves control of the selected Google identity. It is not itself encryption.
- Encrypt backup contents on-device before upload using authenticated encryption (AES-256-GCM), unique random nonce per encrypted chunk, and a versioned manifest.
- A portable recovery secret / backup passphrase is required to decrypt on a new device. Derive the wrapping key with a reviewed memory-hard KDF (Argon2id where supported; otherwise a documented, calibrated PBKDF2-HMAC-SHA256 fallback). Never upload the raw recovery secret or encryption key.
- Store only KDF parameters, salt, nonce, ciphertext, checksum, schema version, and non-sensitive manifest metadata in Drive.
- Use Android Keystore to protect local cached key material; do not assume Keystore keys can move to another phone.
- Exclude passwords, Supabase access/refresh tokens, OTPs, Google tokens, service-role keys, FCM/device tokens, wallet PIN hashes, call signaling, ephemeral presence/typing, and other credentials/secrets.
- Require explicit confirmation before restore. Restore must be staged, validated, idempotent, and non-destructive. Never overwrite server-authoritative financial state or merge a second person's identity into the current account.

## Data coverage

The export inventory must be generated from the live production schema and the client data model, not guessed from old migrations. Expected categories include:

1. GaGa account/profile fields and user-owned profile preferences.
2. Chats, accessible message history, saved messages, reactions, replies, pinned/archived/muted state, and user-owned chat preferences.
3. Groups/circles the user belongs to, membership metadata, and group settings visible to that user.
4. Friendships, pending requests, blocks, and user-managed contact metadata, respecting privacy and current permissions.
5. User-visible notification history and call history.
6. User settings, appearance, privacy, notification, accessibility, language, and storage preferences.
7. User-owned media and documents, plus media referenced by accessible conversations when the current user is authorized to read it. Preserve MIME type, original name, timestamps, and hashes.
8. Offline-only drafts and unsent outbox items only when they are safe to export; mark pending sends clearly and never replay automatically without user confirmation.
9. A read-only wallet/subscription history export for reference only. Live balances, entitlements, payment state, PIN hashes, and financial ledgers remain server-authoritative and are never restored from a client backup.

Deleted, expired, view-once, or disappearing content must remain deleted/expired and must not be resurrected by restore. Ephemeral and security-sensitive records are excluded.

## Restore behavior

- Re-authenticate to the same GaGa account first (phone/email/linked Google).
- Verify the selected Google identity matches the identity linked to that GaGa user.
- Decrypt and validate the manifest, signature/checksum, schema version, owner ID, and archive bounds before importing anything.
- Default to restoring local preferences, offline-only drafts, and local cache metadata; server records re-sync from Supabase using the same immutable GaGa user ID.
- Offer a separate export/import pathway for account portability only if backend policy and RLS permit it. Do not replay historical messages, wallet transactions, subscriptions, or group membership as new writes.
- Show a preview (backup date, size, categories, media count) and progress; support pause/resume, retry, and rollback of the local restore staging area.
- After restore, run normal delta sync and reconcile with server timestamps/tombstones.

## Backend and Android architecture

- Android: dedicated `:feature:backup` module or settings-owned feature with a repository contract, Google Drive authorization, WorkManager scheduling, resumable upload/download, archive streaming, encryption, checksums, and restore staging.
- Google account linking: this branch now reuses the native Credential Manager proof helper and calls Supabase GoTrue's authenticated native-ID-token linking flow with an explicit `link_identity` flag. The repository verifies the returned Supabase user ID matches the current GaGa account. The normal Google sign-in button remains disabled; production provider/manual-linking configuration and physical-device account-collision tests are still required.
- Backend: authenticated export endpoint / Edge Function that uses the caller's JWT and explicit allowlisted per-table queries. Never expose service-role credentials to Android. Generate a manifest from verified table definitions and apply user ownership / membership filters to every row.
- Storage: inspect bucket policies and object ownership before copying. Existing private `chat-media` and `voice-messages` buckets require authenticated downloads; public buckets still need user-ownership filtering. Do not assume every object referenced by a URL belongs to the requesting user.
- Schema: production has legacy/unversioned tables. Capture and reconcile the actual live schema before adding backup metadata migrations; do not infer a production schema from stale migration files.
- Observability: record backup start/completion/failure, size, duration, item counts and schema version without logging message content, media URLs, tokens, or secrets.

## UX

Settings → Backup & Restore:
- Google account: Not linked / Verified [masked email] / Reconnect.
- Backup destination: Google Drive → `GaGa Chat Backups` (visible folder; encrypted archive files).
- Last backup, size, included categories, and status.
- Back up now; automatic backup (off/daily/weekly; Wi-Fi only default); pause/resume.
- Restore backup with preview and explicit confirmation.
- Manage backups / delete backup.
- Recovery secret setup and confirmation, with a clear warning that Google account access alone cannot decrypt a protected archive.
- Clear distinction between cloud-synced GaGa data and the encrypted portable backup.

## Release gates

1. Verify Google OAuth configuration for debug, release, and Play App Signing certificates; verify consent screen and privacy disclosures.
2. Implement and test Supabase identity linking without changing the existing GaGa user ID.
3. Audit all production tables, RLS policies, and storage bucket policies; produce a reviewed allowlist and data classification.
4. Implement export manifest and ownership tests before enabling any backup button.
5. Implement chunked encrypted archive and resumable Drive transfer; test large accounts, low storage, network loss, and app process death.
6. Test restore to a clean device, wrong Google account, wrong recovery secret, corrupted archive, old schema version, duplicate restore, deleted/expired messages, and account switching.
7. Complete privacy policy, Google OAuth disclosures, data deletion behavior, and Play Data Safety updates.
8. Keep feature visibly disabled until the complete end-to-end test suite passes on physical devices.

## Current repository / backend findings

- A Backup & Restore settings screen exists, but its action rows are explicitly marked Coming Soon; the text saying backup is available is inconsistent and must be corrected when implementation begins.
- Google Credential Manager proof generation and Supabase Google ID-token sign-in code exist. This branch adds existing-account identity linking for backup, while the normal Google sign-in button remains intentionally disabled. The production Supabase Google provider and manual identity-linking settings have not yet been verified.
- Supabase Storage currently has private `chat-media` and `voice-messages` buckets, plus public media-related buckets. Their policies and per-object ownership need review before export.
- The production schema includes `chats`, `messages`, `profiles`, `groups`, `group_members`, `friendships`, `friend_requests`, `saved_messages`, `notifications`, `call_history`, `subscriptions`, and `wallets`. This list is a starting inventory, not the complete allowlist.
- The app architecture is local-first with Supabase as backend authority and Room as offline cache/outbox. Reinstall recovery should first restore the same GaGa identity and re-sync canonical server data, then restore device-local data from the archive.

## Important non-goals

- Do not use Gmail inbox or email attachments as backup storage.
- Do not store backups in a public Supabase bucket.
- Do not treat Google login as a replacement for the existing GaGa account ID.
- Do not promise "entire account backup" until every in-scope table, object bucket, and local-only data source is inventoried and tested.

## Implementation progress (2026-12-22)

- Corrected the Android Backup & Restore screen so it no longer claims backup is available, does not offer a nonfunctional schedule toggle, and explicitly excludes the deferred Today feature set.
- Added an Android AES-256-GCM chunk-encryption primitive using a fresh 96-bit nonce per chunk, archive-and-index authenticated associated data, and PBKDF2-HMAC-SHA256 (600,000 iterations) for the current portable recovery-key derivation.
- Added unit tests for round-trip decryption, wrong recovery passphrase, ciphertext tampering, and archive/chunk binding. These tests still require CI execution before the primitive is considered validated.

- Added a native Google ID-token identity-linking path through Supabase GoTrue using the current GaGa access token and `link_identity=true`; the repository verifies the returned user ID matches the signed-in GaGa user before replacing the local session.
- Added linked Google identity status and an explicit account-link action to Settings → Backup & Restore. This is separate from Google Drive permission; Drive authorization and same-Google-subject verification are still pending.
- The production Supabase project still requires Google Auth provider configuration and manual identity linking to be enabled and verified. No production auth settings were changed by this code work.

- Added a Google Drive authorization flow using the narrow `drive.file` scope plus OIDC email/subject verification. It checks that the selected Drive account has the same stable Google subject as the identity linked to the GaGa account, then finds or creates a visible `GaGa Chat Backups` folder. This path still requires physical-device verification.
- The Android archive codec now wraps the caller-scoped JSON export in a versioned binary archive and encrypts each chunk with AES-256-GCM. The Backup & Restore flow now has recovery-passphrase and confirmation inputs, and the ViewModel contains the in-memory export → encrypt → Google Drive resumable-session upload path. The current uploader sends the archive as one final upload request; it does not yet persist session offsets or resume after process death. Plaintext and ciphertext byte buffers are cleared after the operation, and the filename contains no account identifier. The upload path is guarded by BACKUP_UPLOAD_ENABLED = false, so users cannot create backups yet.

## Live production schema audit (2026-12-22)

A read-only inspection of the connected production database found 97 public tables, all with Row Level Security enabled. RLS being enabled is not, by itself, approval to export a table: the backup implementation must still use explicit per-table allowlists, explicit columns, caller-scoped filters, and tests proving that another user's rows cannot enter the archive.

High-risk schema details discovered:
- `messages` contains `destroyed`, `expires_at`, and disappearing-message fields. Expired, destroyed, view-once, or disappearing content must never be restored.
- `chats` contains `lock_value`; this field must not be included in an archive. Chat drafts require an explicit `draft_user_id = auth.uid()` ownership check.
- `call_history` contains signaling/room/diagnostic fields. Export only a reviewed, user-visible call-history projection; exclude signaling, room identifiers, heartbeat and diagnostic payloads.
- `call_signaling`, `presence`, `typing`, `qr_sessions`, `user_devices`, idempotency records, and Play Integrity challenge/verdict records are operational/security data, not backup content.
- Wallet and payment tables remain server-authoritative and must not be restored from an archive.
- Today-related tables and features are excluded from this launch scope, including `today_preferences`, `gaga_daily_records`, `gaga_daily_contributions`, `daily_challenges`, `challenge_participations`, and action-related preferences.
- Storage bucket policies and object-level ownership are not yet fully audited; media export remains blocked until that audit is complete.

No production schema, RLS policy, storage object, or user data was changed by this audit.


## Export endpoint progress

A draft caller-JWT-only export endpoint now exists in the branch. It uses fixed table and column allowlists, derives the account ID from the verified Supabase JWT, applies caller RLS, and fails closed on a section error. It is not deployed. Media bytes, resumable export, Android encryption integration, and restore remain incomplete. See `android-native/docs/GOOGLE_DRIVE_BACKUP_EXPORT_V1.md`.


## Encrypted export and Drive transfer implementation (2026-12-22)

- The Android client calls only the fixed account-backup-export function using the current GaGa session JWT and public anon key; the function derives account identity from the verified JWT.
- The export response is held in memory, encoded with the versioned GAGABKP1 archive envelope, and encrypted client-side using AES-256-GCM chunk encryption and PBKDF2-HMAC-SHA256.
- Google Drive upload creates a resumable-upload session in the app-created GaGa Chat Backups folder, then sends the encrypted archive as a single final request. Persisted session recovery, chunk-offset continuation after process death, and backup history management are not implemented yet.
- The UI asks for a recovery passphrase and confirmation, explains that Google sign-in cannot decrypt the archive, and discloses that media bytes/documents are not included.
- The implementation is deliberately gated by BACKUP_UPLOAD_ENABLED = false. Do not enable this flag until production endpoint deployment, two-account isolation tests, Android build/tests, and physical-device Google/Drive tests pass.
- The archive limit remains 12 MiB of plaintext. Large-account export needs a paginated/streamed export design before production use.

## Live media and Storage ownership audit (2026-12-22)

The live project was identified from the checked-in Android CI backend configuration and confirmed through the connected Supabase project listing: `zgahmufhyiioewsxotjr` (GaGa Chat Production, `ACTIVE_HEALTHY`, Seoul region). The audit was read-only.

Live Storage inventory:
- `chat-media`: private; 100 MiB object limit; image, video, audio, and document MIME allow-list.
- `voice-messages`: private; 25 MiB object limit; audio MIME allow-list.
- `avatars`, `media`, `posts`, `stories`, and `reels`: public buckets. Their public status does not establish that every object belongs to the requesting account.
- `gaga-app-releases` and `gaga-private-builds`: application distribution/build storage, not account backup data.
- `gaga-view-once`: private ephemeral media; explicitly excluded from backup.

The live `storage.objects` policy set includes:
- Public SELECT only for `avatars`, `posts`, `stories`, `reels`, and `media`.
- Authenticated SELECT for `chat-media` and `voice-messages` through `gaga_private.can_read_chat_media(bucket_id,name)`.
- Restrictive active-session and regional-policy guards. Chat-media reads additionally pass the conversation-membership / object-owner check.
- No broad public SELECT policy remains for the two private chat buckets.

The live chat-media authorization function recognizes the current owner-first path shape and a legacy `messages/<sender-id>/...` shape. The Android Storage client generates deterministic object paths as `<userId>/<uploadId>.<extension>`; upload policies require the first path segment to equal the authenticated user's ID. Message-linked reads require the stored object path to match the message sender and the requester to be a participant in a non-destroyed message's chat, subject to regional authorization. The Android client stores durable `/object/public/...` URL strings for compatibility, then resolves private-bucket URLs to short-lived signed URLs; the URL prefix is not evidence that the bucket is public.

Live inventory counts at audit time:
- `storage.objects`: 0 objects across all buckets.
- `public.messages`: 0 rows.
- No live media references were available to validate actual object naming, MIME metadata, original filenames, or message-to-object joins. Therefore, the path and authorization rules above are code/policy-derived, not validated against a populated production sample.

Backup media inclusion rules:
1. Only consider `chat-media` and `voice-messages` objects referenced by an eligible exported message (or another explicitly reviewed account-owned record).
2. Parse only exact URLs from the configured production Supabase Storage origin and the two allowlisted private bucket names. Reject foreign origins, public bucket names, malformed paths, query-string tricks, and unsupported URL forms.
3. Re-authorize each object at export time with the caller's JWT through the existing Storage policy; do not use a service-role bypass or trust the path prefix alone.
4. Require the message row to pass the export's existing eligibility rules (not destroyed, expired, disappearing, or view-once) and ensure the object path's owner matches the referenced message sender.
5. Keep object metadata and source record IDs in a manifest, but never persist signed URLs or bearer tokens in the archive. Mint short-lived signed URLs only for the immediate download, and discard them afterward.
6. Do not enumerate or copy all objects from public buckets. Avatar/feed media requires a separate owner-reference audit before it can be included.
7. Treat missing objects, authorization failures, expired references, and ambiguous ownership as explicit exclusions; do not silently substitute a URL or broaden access.

No Storage bucket, object, policy, database row, or production setting was modified during this audit. Media bytes remain excluded from the current export and the Android upload gate remains disabled. The next implementation stage must extend the archive format and transfer pipeline to support encrypted media entries and large-account streaming; the current 12 MiB JSON export limit and JSON-only archive payload are insufficient for this purpose.



## Media reference validation implementation (2026-12-22)

- Added `BackupMediaReferencePolicy`, a strict Android-side parser for durable Supabase Storage references. It accepts only HTTPS URLs from the configured Storage origin, the private `chat-media` / `voice-messages` buckets, and owner-first or legacy `messages/<owner-id>/...` paths whose owner matches the source message sender.
- It rejects foreign origins, public buckets, query strings/fragments (including signed URL tokens), malformed owner IDs, encoded/traversal path segments, and unsupported bucket names.
- Added unit tests for valid owner paths, legacy paths, foreign origins, public buckets, owner mismatch, signed URL query rejection, and traversal attempts.
- This parser is a validation primitive only; it does not download media and is not yet wired into the export/upload flow. Each object must still be fetched with the caller JWT so Storage RLS and regional/session checks run at transfer time. Media bytes remain excluded and the Drive upload gate remains disabled.
- The connected production project currently has zero users, chats, messages, and objects in `chat-media`, `voice-messages`, `avatars`, and `gaga-view-once`. Consequently, no real object sample or two-account media-access test can be performed against this empty project; use dedicated disposable test accounts and objects before enabling media transfer.

## Media reference manifest implementation (2026-12-22)

- Added a pure media-reference parser used by the caller-JWT export endpoint. It accepts only HTTPS URLs from the configured Supabase origin, only the private `chat-media` / `voice-messages` buckets, and only paths whose owner segment matches the sender ID of the eligible message.
- It rejects foreign origins, public buckets, mismatched sender IDs, signed URLs/query tokens, fragments, malformed paths, encoded path separators, traversal segments, and null bytes.
- The export now includes a deduplicated `media_manifest` containing bucket, object path, and message/chat/sender reference metadata. It does not contain signed URLs or access tokens.
- This is a reference inventory only. It does not prove that the object still exists, fetch its MIME/size/hash metadata, or authorize a later download. The Android client must request a fresh signed URL with its current GaGa JWT for each object, allowing the live Storage RLS, membership and regional guards to decide access again.
- Node tests cover accepted current/legacy path shapes, URL-origin and bucket restrictions, sender ownership, query-token rejection, path traversal and duplicate references. The media-manifest test file was executed locally: 5/5 passed. CI for the latest PR head has not yet been observed; the full workflow must pass before this stage is considered validated.
- Media bytes remain excluded. The archive format still needs a streamed multi-entry design, metadata/hash verification, encrypted attachment chunks, and resumable Drive transfer before the backup can claim media coverage.



## Streaming archive v2 implementation (2026-12-23)

- Added `StreamingBackupArchiveCodec` with a versioned `GAGABKS2` stream envelope. It reads and writes 1 MiB chunks and does not buffer the complete account export or media payload in memory.
- Each chunk uses AES-256-GCM with a unique random nonce and archive-ID/chunk-index AAD. The stream ends with an independently authenticated footer containing the final chunk count and plaintext byte total; decode rejects missing, reordered, tampered, truncated, oversized, or trailing data.
- Current format limits are 10 GiB total plaintext and 10,240 chunks. The caller supplies the source and destination streams, so a future implementation can connect paginated export and authenticated Storage downloads directly to the encrypted archive writer.
- Added tests for a multi-chunk round trip, wrong recovery passphrase, ciphertext tampering, truncated archive, and empty input.
- Important restore contract: decode writes plaintext to a caller-owned staging destination before the footer is verified. The caller MUST keep that staging destination private and discard it on any exception; it must not import or expose partial plaintext until decode returns successfully.
- This codec is not yet wired to the export, media download, or Drive uploader. The existing 12 MiB JSON export and GAGABKP1 upload path remain the only connected path, and uploads remain disabled. This v2 codec is an implementation primitive, not proof of complete media backup or restore.


## Additional validation (2026-12-23)

- A read-only production-schema comparison checked every column explicitly selected by the current export function against `information_schema.columns`. No missing table/column references were found.
- The draft export correctly filters `message_drafts` by its actual `user_id` column. The separate `chats.draft_user_id` field is not used as a substitute owner for draft rows.
- A regression test now protects the reviewed projections: chat lock secrets (`lock_value`, `lock_type`, `chat_locked`, invite codes) and call transport/diagnostic fields (`signaling`, `room_id`, `diagnostics`, heartbeat timestamps) must remain excluded.
- This schema check does not prove row-level isolation. The production tables currently contain no account/chat/message fixtures, so cross-account export behavior and real Storage object downloads still require controlled test accounts and sample media objects.
- PR #63's latest Android validation workflow passed, including compilation, matching-key artifact signing, checksums, and its configured development release gate. The workflow ran with `GAGA_PRODUCTION_RELEASE=false`; its own report says Play Store/App Signing account validation remains required. This is not a Play-ready release certification.


## Paginated export endpoint (implementation draft)

A separate `account-backup-export-page` Edge Function now provides bounded account export pages:

- Fixed server-side section order and explicit table/column projections; the client can submit only the opaque pagination cursor, never a table name, account ID, filter, or projection.
- Page size is 250 rows, with a 5,000-row per-section safety ceiling. Stable per-table ordering is declared. A one-row overflow probe prevents silently treating a section over the ceiling as complete.
- Every page re-verifies the caller through Supabase Auth and uses the same caller JWT for PostgREST reads, preserving RLS. Group and message sections derive their parent IDs from caller-visible memberships/chats, and message exclusions for destroyed, expired, disappearing, and view-once content remain in force.
- The message page includes only a reference manifest for eligible private chat media. It does not download media bytes or authorize access to an object.
- Request bodies are limited to 512 bytes and accept only the cursor field. Cursor values control pagination, not identity or authorization; the Android client must consume only the returned cursor, enforce exact section/offset order, reject repeats/gaps, and discard the staged export if a page is missing.
- The endpoint is explicitly configured with `verify_jwt = true`, but it has **not been deployed** and is not yet called by Android. The existing connected Android export still calls the legacy single-response endpoint and remains capped at 12 MiB.
- Pagination is not a transactional database snapshot. A later integration must surface the export window and handle concurrent changes conservatively; this endpoint must not be used to claim a perfectly consistent point-in-time snapshot.

Validation added: static security tests cover caller-JWT identity, bounded cursor input, fixed projections/order, dependent parent lookup, message exclusions, and overflow behavior. CI results for these new commits are pending.


## Authenticated private-media transfer primitive

The Android backup module now contains a bounded streaming Storage downloader. It accepts only references that pass `BackupMediaReferencePolicy` (configured Supabase origin, private chat-media/voice-messages bucket, sender-owned path, no signed query token), then requests the private object endpoint using the current GaGa session JWT and public anon key. It streams through a 64 KiB buffer, checks declared and observed byte counts, enforces a default 100 MiB per-object ceiling, and clears its transfer buffer on success or failure. A Storage denial aborts the transfer.

Unit tests cover the caller Authorization header, exact object path, byte-for-byte streaming, foreign-origin rejection, Storage denial, and declared-size rejection.

**Not yet connected to the archive:** the downloader requires a caller-owned destination that is already encrypted or disposable staging. The page endpoint currently emits media references only. The Android backup flow still does not fetch or include media bytes, and no production Storage objects exist to validate actual path conventions or cross-account RLS behavior. Do not enable backup upload on the strength of these helper tests alone.


## Android pagination client and bounded query windows

A strict Android `PaginatedBackupExportClient` now consumes the page protocol sequentially. It verifies the authenticated account ID, protocol version, fixed section order, offsets, page size, section-completion markers, cursor uniqueness, and final completion marker before reporting success. It passes one page at a time to a caller-owned staging callback; any page or callback failure requires discarding the complete staged export. Unit tests cover full section traversal, caller JWT headers, cross-account response rejection, and out-of-order response rejection.

The Edge Function also caps each JSON page at 2 MiB. Parent-derived `IN` filters are limited to 100 chat/group IDs per dependent section to avoid oversized HTTP request URLs; if an account exceeds that limit, the endpoint fails closed rather than silently omitting conversations. This is a temporary conservative ceiling, not a claim that very large accounts are fully supported.

The Android page client is not yet wired into `BackupRestoreViewModel` or the Drive uploader. The existing connected flow remains on the legacy 12 MiB export path until encrypted streaming, page-to-archive assembly, and resumable Drive transfer are integrated and validated.


## CI validation checkpoint (2026-12-23)

The latest PR head `435c91ffcf9cc7ab4fdade10739d0e1db90dfb1a` passed the configured GaGa Android repair validation workflow and native redesign visual checks. The Android workflow completed compilation, backup/export security tests, packaging, matching-key signing, checksums, and its configured development release gate. Release privacy checks also passed. The workflow ran with `GAGA_PRODUCTION_RELEASE=false`; this is not Play Store release certification and does not establish Play App Signing account validation.

The next engineering stage is integration, not activation: connect the paginated export and authenticated media downloader to a framed streaming payload, encrypt it with `StreamingBackupArchiveCodec`, then transfer the encrypted stream through a genuinely resumable Drive session. This integration must preserve bounded memory, discard all partial staging on any page/media/archive failure, and retain the upload-disabled gate. The live production project currently has no user/message/media fixtures, so populated disposable-account and two-account Storage authorization tests remain mandatory before enabling uploads.


## Framed export/media payload writer (2026-12-23)

Added `StreamingBackupPayloadWriter` as the bounded-memory bridge between the strict paginated export client and the private Storage media downloader. It writes an explicit `GAGAPAY1` frame stream: ordered JSON page frames, deduplicated media metadata frames, 64 KiB media-data frames, per-object terminators, and a final export summary. Media entries are revalidated and downloaded with the current caller JWT; bucket, sender ownership, object count, per-object size, and aggregate media-size limits are enforced. The writer does not close its caller-owned output stream and does not create a plaintext file.

This is a stream-assembly primitive only. It has not yet been connected to the streaming archive encoder or Drive transfer in `BackupRestoreViewModel`; no backup can be created through the UI. The next step is to pipe this producer directly into the v2 authenticated archive encoder, stage only encrypted bytes, and implement Drive's chunk-offset resumable protocol. Any page, media, framing, encryption, or transfer failure must abort the entire backup and discard the encrypted staging artifact.


## Streaming export, encrypted Drive transfer, and backup management (2026-12-23 — draft)

The earlier implementation-progress notes above describe historical checkpoints and are superseded where they say media export, pagination, or Drive chunking are not connected. The current branch now contains the following integration:

- `BackupRestoreViewModel` calls the paginated export client and streams page frames plus eligible private chat/voice media into `StreamingBackupPayloadWriter`.
- `StreamingBackupArchiveBuilder` connects that producer through a bounded pipe to `StreamingBackupArchiveCodec`. Only the encrypted archive is staged on disk; partial ciphertext is deleted when payload generation, media authorization, or archive encoding fails.
- `ResumableDriveArchiveUploader` uploads the encrypted archive in 8 MiB chunks aligned to Drive's 256 KiB protocol boundary. It validates the session host, advances only from the server-confirmed `Range` header, handles Drive's HTTP 308 acknowledgement despite the app client's strict HTTP policy, and bounds retries for transient failures and no-progress responses.
- The ViewModel requires Drive to return a file ID and a complete byte confirmation before reporting success. The temporary encrypted archive is deleted in `finally`.
- Backup management now lists only `application/vnd.gagachat.backup` archives inside GaGa's app-created Drive folder, and supports deletion only for a currently listed GaGa archive after an explicit UI confirmation. It does not enumerate or delete unrelated Drive files.
- The Backup & Restore screen discloses eligible private chat/voice media coverage and keeps restore unavailable until a verified, non-destructive import pipeline exists.

## Validation and activation status

- CI on commit `77d5155` passed release privacy checks and native visual checks, but Android validation failed in `StreamingBackupArchiveBuilderTest` because its MockEngine test client did not install JSON content negotiation. The production Kotlin sources compiled in that run; the failure was isolated to the new test harness.
- The test client was updated to install Ktor `ContentNegotiation { json() }`. A subsequent Android workflow is running against the integration branch; its result must be checked before this code is considered validated.
- Later changes add scoped Drive listing/deletion, update the UI disclosures, and bound no-progress retries. Their latest CI results are still pending.
- `BACKUP_UPLOAD_ENABLED` remains `false`. Do not enable it, deploy the draft Edge Functions, or merge this PR until the latest Android tests pass, the export functions are deployed and verified, populated disposable accounts prove cross-account isolation, private media is exercised against real objects, and physical-device OAuth/Drive/network-loss tests pass.
- Restore/import is not implemented. The archive can be generated and uploaded only after the gate is deliberately enabled; it cannot yet be safely restored by the app. No client archive may overwrite server-authoritative wallet balances, payment ledgers, subscription entitlements, credentials, or identity data.
- Drive upload retries currently cover an active process/session. Session URL persistence, process-death continuation, auth-token refresh, archive download, authenticated decryption preview, staged restore, idempotent server reconciliation, and rollback remain open work.
- The production Supabase project currently has no representative account/message/media fixtures. The code-derived Storage path rules are not a substitute for real two-account RLS and object-ownership tests.
