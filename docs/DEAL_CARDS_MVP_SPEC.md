# Deal Cards MVP — implementation contract

Status: **Partially implemented in the Build 93 integration candidate.** The validated model, local Room persistence, durable message-outbox send path, initial composer dialog, and message-bubble rendering are present. Revision editing, participant confirmation/decline, append-only remote activity persistence, Supabase RLS/membership enforcement, localization, realtime reconciliation, and two-account device testing remain incomplete. Do not mark this feature Live.

This document defines the first roadmap feature in issue #70. It is a structured communication record inside an existing conversation, not a payment, escrow, invoice, legal contract, or financial instrument.

## User flow

1. A participant opens the existing chat composer attachment/actions surface and chooses **Deal Card**.
2. The creator enters an item or service, optional description, quantity and unit, unit price, currency, optional delivery date, and optional notes.
3. A preview shows the normalized values and a clear notice: “A Deal Card records what participants confirm in GaGa. It does not make a payment or create a legally binding contract.”
4. The card is sent as a normal ordered chat message and follows the existing pending/sent/failed, retry, offline outbox, and delivery receipt behavior.
5. Either participant can propose a revision. A revision is immutable history; it never silently overwrites a previously confirmed version.
6. Each participant can explicitly confirm or decline the current revision. Any edit after a confirmation creates a new revision and resets confirmation state for that revision.
7. The chat renders the current revision and a compact revision/activity history. Export/share summary is deferred until the core workflow is proven.

## MVP data contract

Use a versioned, strictly validated structured payload associated with a chat message. Do not overload free-form message text or use the existing poll/reaction fields.

Required fields:
- schema_version (integer, initially 1)
- deal_id (opaque UUID)
- revision (positive integer)
- item_name (trimmed, 1–120 Unicode code points)
- description (optional, max 1,000 code points)
- quantity (positive decimal, bounded precision)
- unit (optional, max 24 code points)
- unit_price (non-negative decimal, bounded precision)
- currency (ISO 4217 code; never infer from locale)
- delivery_date (optional ISO-8601 calendar date)
- notes (optional, max 1,000 code points)
- created_by (authenticated sender identity)
- created_at (server timestamp when available)

Activity events are append-only and scoped to deal_id + revision:
- revision_proposed
- revision_confirmed
- revision_declined

A confirmation must identify the authenticated actor and exact revision. Never accept a client-supplied actor identity as authorization. A participant may confirm or decline only if they are currently a member of the parent conversation. Duplicate retries must be idempotent.

## Persistence and authorization

- Keep the Deal Card attached to the existing conversation timeline and stable clientMessageId.
- Use a dedicated typed payload / backend representation rather than arbitrary unvalidated JSON hidden in text.
- Define the additive database migration, indexes, RLS policies, membership checks, and rollback before enabling remote writes.
- Ensure realtime updates and local Room cache preserve revision order and event idempotency.
- Offline creation may be queued locally; confirmation/decline must show pending state until the server accepts it.
- Do not expose cards across conversations or to non-members. Do not log item notes or price details in analytics/crash logs.

## Localization and accessibility

- Provide Bangla, English, and Chinese UI labels and number/date formatting.
- Preserve the user's entered item text; do not silently translate or change commercial terms.
- Currency must remain explicit and visible. Decimal arithmetic must use decimal-safe representations, never binary floating-point.
- TalkBack labels, large text, keyboard navigation, and narrow-screen layout are required.

## Failure and edge cases

- Invalid/overflowing quantity or price is rejected before send.
- Unsupported currency codes are rejected, not guessed.
- Stale revision actions are rejected with the latest revision reloaded.
- A second participant's confirmation is scoped to the exact revision.
- Edits after confirmation create a new revision and invalidate old confirmations for the current-state badge while retaining history.
- Decline does not delete the card or erase prior events.
- Network failure preserves a local pending event and supports safe retry.
- Deleted/expired parent messages follow the existing message-retention policy; no separate hidden copy is retained.

## Definition of done

- Kotlin domain model, serializer/validator, Room persistence, message rendering, composer, revision and confirmation UI.
- Additive Supabase migration with RLS and server-side membership/actor validation; migration tests and rollback notes.
- Unit tests for validation, decimal arithmetic, revision transitions, stale actions, idempotency, and localization boundaries.
- Repository and realtime integration tests, including offline/outbox retry and cross-conversation isolation.
- UI tests for create/edit/confirm/decline, accessibility, compact screens, and loading/error/empty states.
- Physical-device two-account test before marking the feature Live.
- Settings/roadmap labels remain **Planned** until all relevant gates pass.

## Explicit exclusions

No payments, escrow, money transfer, invoice settlement, signatures, legal enforceability claims, automated currency conversion, AI-generated commercial terms, or automatic translation of item/price fields.
