# GaGa account backup export v1

Status: implementation draft only. This endpoint is not deployed to the production Supabase project and the Android backup action remains disabled.

## Request contract

- Function: `POST /functions/v1/account-backup-export`
- Edge Function JWT verification must remain enabled.
- The caller must also pass a valid Supabase access token in `Authorization: Bearer …`.
- The function verifies the token against `/auth/v1/user` and derives the account ID exclusively from that verified response.
- The request body cannot select tables, columns, filters, or a target account.
- Every PostgREST request uses the caller's JWT and the project's publishable/anon key. No service-role key is read or used by this function.
- Responses are private, no-store, and fail closed: a failed section aborts the complete export instead of returning a partial archive.

## Initial allowlist

The code uses literal table names, literal column lists, and account-specific filters. It does not use `select(*)`.

| Section | Ownership / scope filter | Export treatment |
| --- | --- | --- |
| `profiles`, `users` | `id = auth user` | Profile fields only; no admin, premium, coin, balance, referral, location-coordinate, hash, Firebase UID, or credential fields |
| `privacy_settings`, `notification_preferences`, `user_settings` | `owner_id/user_id = auth user` | Settings fields only; security settings excluded |
| `chats` | `participants contains auth user` | Visible chat metadata; lock values, invite codes, and arbitrary settings JSON excluded |
| `messages` | Chat IDs derived from the caller's own participant chats; RLS still applies | Text/content metadata only; destroyed, expired, disappearing, and view-once messages excluded; financial transfer payloads and arbitrary metadata excluded |
| `chat_user_settings`, `chat_preferences`, `chat_reads`, `chat_hidden_users`, `chat_pinned_messages` | User/owner/pinner ID equals auth user | Per-user chat state only |
| `friendships`, `friend_requests`, `blocked_users`, `favorite_friends` | Caller-owned side of relationship | User's own relationship state; no other user's private profile is exported |
| `group_members`, `group_join_requests` | `user_id = auth user` | Caller membership and join-request state only |
| `groups` | IDs derived from caller's membership rows | Minimal group metadata; no invite tokens or other members' rows |
| `saved_messages`, `message_drafts`, `scheduled_messages` | `user_id/sender_id = auth user` | Caller-owned saved content and drafts; scheduled items are archived as data only, never re-enqueued |
| `notifications` | `user_id = auth user` | Visible notification fields only; internal `data` payload excluded |
| `call_history` | Caller is caller, callee, or a listed participant | Sanitized user-visible history; signaling, room IDs, diagnostics, heartbeat and transport fields excluded |

The production schema and policies were inspected on 2026-12-22. Important protections include restrictive own-row policies on `users` and `profiles`, participant-scoped `messages`, own-row policies on drafts/settings/notifications/saved messages, and the active-session restrictive policies. These policies are still re-evaluated by PostgREST because requests use the caller's JWT.

## Explicit exclusions

- Today / daily routine / deferred action data.
- Wallet balances, ledger rows, payment intents, virtual cards, subscription entitlements, GaGa Coins, and other financial authority state.
- OTPs, OAuth access/refresh tokens, device and FCM tokens, recovery secrets, service credentials, admin/security internals.
- Presence, typing, call signaling, QR sessions, diagnostics, and ephemeral transport data.
- View-once, destroyed, expired, or disappearing content.
- Storage objects and media bytes. The current endpoint returns message media references only; it does not enumerate buckets, generate object URLs, or copy media.

## Safety limits

- Page size: 400 rows.
- Maximum rows per table: 5,000.
- Maximum serialized response: 12 MiB.
- Query timeout: 12 seconds per request.
- Any table/query error aborts the whole response.
- A size-limit response is not a completed backup; resumable chunked export is still required.

## Required validation before deployment

1. Run a Deno type check and automated unit tests for the function.
2. Use two dedicated test accounts with representative direct chats, group chats, friendships, blocked users, notifications, drafts, and calls.
3. Verify account A never receives account B's private rows, including rows returned by permissive policies combined with restrictive policies.
4. Verify the current user's group membership and chat participant filters work with production UUID/text array types.
5. Test expired, destroyed, disappearing, view-once, and blocked-chat cases.
6. Test a table with more than one page, row-cap and response-cap behavior, timeout, and a missing/denied table.
7. Do not deploy until the Android client encrypts the response in memory before any persistent write or Drive upload.
8. Do not enable backup until media transfer and the restore preview/staging/rollback flow are separately complete.

## Known incompleteness

This v1 endpoint is a bounded structured-data export foundation, not the user's full account backup. It does not yet include media/document bytes, every utility/social table, local Room-only state, chunked streaming, Drive upload, backup history, or restore. The PR must remain draft and this function must not be deployed until the required validation above is complete.


## Supabase function configuration

The branch declares `[functions.account-backup-export] verify_jwt = true` in `supabase/config.toml`. The handler independently validates the bearer token against Supabase Auth and derives the account ID from that verified user. The endpoint is not deployed to production.


## Media reference parser progress (2026-12-22)

The Android branch now includes a strict `BackupMediaReferencePolicy` parser and unit tests. It validates the configured Supabase Storage origin, private chat bucket allowlist, sender/owner path segment, and rejects signed URL query strings, foreign origins, public buckets, and path traversal. It is not yet called by the export or Drive transfer pipeline; media bytes remain excluded. Live production currently contains zero users/messages/storage objects, so object ownership and download authorization still require tests with disposable accounts and representative uploads.


## Streaming archive v2 implementation (2026-12-23)

A separate Android `StreamingBackupArchiveCodec` now implements bounded-memory AES-256-GCM archive framing in 1 MiB chunks, with an authenticated footer that validates total chunk count and plaintext bytes. Limits are 10 GiB and 10,240 chunks. Tests cover multi-chunk round trip, wrong passphrase, tampering, truncation, and empty input. This is not yet connected to the v1 JSON export or Drive uploader; v1 remains capped at 12 MiB and media bytes remain excluded. Decryption writes into a caller-owned staging sink; the caller must discard it unless the full decode including authenticated footer returns successfully.
