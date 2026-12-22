# GaGa Google Drive Backup — Live Production Schema Audit

Date: 2026-12-22
Environment: connected GaGa Chat Production Supabase project
Method: read-only inspection of `information_schema`, `pg_tables`, and `pg_policies`.

## Scope and result

The connected production database contains **97 public tables**. All 97 currently have Row Level Security enabled. This is a useful baseline, not a blanket export approval. RLS policies are permissive-policy sets and must be reviewed table by table; an export must not rely on a generic `SELECT *` or on RLS alone.

## Candidate account-data families

These are candidate sources for an explicit allowlist after their exact ownership predicates and selected columns are verified:

- Identity and profile: `users`, `profiles`.
- Conversations: `chats`, `messages`, `saved_messages`, `message_drafts`, `scheduled_messages`.
- Per-user chat state: `chat_user_settings`, `chat_preferences`, `per_chat_preferences_legacy`, `chat_reads`, `chat_hidden_users`, `chat_pinned_messages`.
- Social graph: `friendships`, `friend_requests`, `blocked_users`, `favorite_friends`, `gaga_contact_remarks`, subject to privacy and relationship filters.
- Groups: `groups`, `group_members`, `group_roles`, `group_invites`, `group_join_requests`, `group_events`, subject to membership and visibility checks.
- Preferences and notifications: `privacy_settings`, `notification_preferences`, `user_settings`, `notifications`, `action_preferences` only if still in the supported launch scope (Today/action functionality is currently deferred).
- User-created utility records: safety contacts/check-ins, shopping lists/items, split bills/members, saved places and other user-owned records, only after the feature's current launch status and RLS ownership are confirmed.
- Calls: a sanitized read-only projection of `call_history`; do not export signaling or diagnostic payloads.

A candidate is not automatically included. Each table must have an explicit column list, a documented owner or membership predicate, and a test using two separate authenticated users.

## Mandatory exclusions

- Today and deferred daily-routine data: `today_preferences`, `gaga_daily_records`, `gaga_daily_contributions`, `daily_challenges`, `challenge_participations`, plus action preferences tied to the deferred Today experience.
- Live/ephemeral transport state: `presence`, `typing`, `call_signaling`, `qr_sessions`, `friend_push_dispatches`.
- Device/security/operational data: `user_devices`, `idempotency_keys`, `security_events`, `play_integrity_challenges`, `play_integrity_verdicts`, moderation/reporting internals, and `_app_secrets`.
- Financial authority: `wallets`, `wallet_transactions`, `wallet_topup_intents`, `virtual_cards`, `virtual_card_events`, `wallet_limits`, wallet feature flags, and external-wallet credentials. Financial balances, ledgers, payment states and entitlements must re-sync from the server.
- OAuth/access tokens, OTPs, service credentials, FCM/device tokens, recovery secrets, and any other credentials.

## Column-level hazards already confirmed

- `messages`: `destroyed`, `expires_at`, disappearing-message fields and related metadata require explicit filtering. Never resurrect expired or destroyed records.
- `chats`: exclude `lock_value`. Include `draft_text` only when `draft_user_id = auth.uid()`; review other chat metadata before export.
- `call_history`: exclude `signaling`, `room_id`, `diagnostics`, heartbeat and other transport/debug fields. Keep only reviewed user-visible history fields.
- `call_signaling`: exclude the entire table.
- `notifications`: include only the authenticated user's rows and avoid exporting sensitive internal payloads without field-level review.

## Required implementation controls

1. Generate a reviewed schema manifest from the live production schema; fail closed when a table or column changes.
2. Use an authenticated caller context and explicit user ownership/membership predicates for every export query.
3. Never send a service-role key to Android. Do not use a service-role export that trusts client-supplied user IDs.
4. Validate storage bucket policies and object ownership separately before media export.
5. Test cross-user isolation with two accounts, including group membership and shared-chat edge cases.
6. Restore only local preferences and offline-only state by default. Server records re-sync; no historical messages, memberships, financial state or subscriptions are replayed as new writes.
7. Keep the feature disabled until export, encryption, Drive transfer and restore pass end-to-end device tests.

## Status

This is a read-only audit snapshot, not a final export allowlist. No production schema, RLS policy, storage object or user data was changed.

## Storage audit snapshot

The connected project currently has these ten buckets:

| Bucket | Visibility | Backup treatment |
| --- | --- | --- |
| `avatars` | Public | Candidate only when the object is the user's current profile image or explicitly referenced by an authorized account record. |
| `chat-media` | Private | Candidate for accessible chat attachments after message expiry/deletion and membership checks. |
| `voice-messages` | Private | Same chat authorization and expiry checks as chat media. |
| `gaga-view-once` | Private | Exclude entirely; view-once content must never be archived or restored. |
| `media`, `posts`, `stories`, `reels` | Public | Public readability is not proof of account ownership. Include only when the owning record and user permissions are established. |
| `gaga-app-releases`, `gaga-private-builds` | Public / private | GaGa distribution artifacts, not user account data; exclude. |

The `storage.objects` RLS policy set includes:
- Public read for `avatars`, `posts`, `stories`, `reels`, and `media`.
- Chat-media read for private `chat-media` and `voice-messages` objects through `gaga_private.can_read_chat_media(bucket_id, name)`.
- An active-session guard and a regional-policy guard.

The inspected `can_read_chat_media` helper permits access when the current user owns the object path or when the object is referenced by a non-destroyed message in a chat the user can read. The helper does not itself enforce message `expires_at` or all disappearing-message expiry semantics. The backup exporter must independently exclude expired/disappearing content even when Storage would still authorize a download.

For public buckets, a public URL or successful download is not enough to establish that an object belongs in this user's backup. Resolve ownership from the corresponding account record and include only explicitly authorized references. Never enumerate a public bucket and copy its contents wholesale.

This is an initial policy/metadata audit. It does not yet prove every object path convention or every owner-record relationship, so media export remains disabled.

## Drive destination decision update

The backup destination is now a user-visible `GaGa Chat Backups` folder in My Drive, using the narrow `drive.file` scope. The app creates and manages only the folder and archive files it creates; it does not need broad access to the user's Drive. This replaces the earlier `appDataFolder` proposal because that area is hidden from the user and Google documents that it can be deleted when the app is uninstalled from the user's Drive. Encrypted archives in the visible folder remain manageable by the user.
