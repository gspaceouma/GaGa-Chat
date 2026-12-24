# GaGa Messenger Design Language

Status: implemented in `android-native/core/ui` (2.9.5 → 2.10 line)
Reference: Messenger chat / media / location screens and BUVEI wallet screens.

## Why a shared kit

The app already had deep chat, media, location, translation and wallet logic, but
every screen hand-rolled its own surfaces, circles and pills. That is why the
product looked like five different apps. The fix was **not** a rewrite: it was a
single token file plus a set of stateless composables that features adopt one
screen at a time.

Two files, both in `:core:ui`:

| File | Responsibility |
| --- | --- |
| `theme/MessengerTokens.kt` | Pure data + pure functions. No Compose runtime, fully unit-testable. |
| `component/MessengerKit.kt` | Stateless presentational composables. No business logic, no state. |

`theme/MessengerTokensTest.kt` covers the pure logic: status captions, setup
checklist ordering, attachment-size formatting, gradient shapes and the spacing
rhythm. These tests run on the JVM without an emulator.

## Tokens

| Token | Value | Used for |
| --- | --- | --- |
| `cardRadiusDp` | 24 | Inbox rows, section cards, wallet cards, progress card |
| `pillRadiusDp` | 26 | Composer field, action pills, date chips |
| `bubbleRadiusDp` | 20 | Message bubbles, live-location card |
| `quickActionDp` | 38 | Composer quick-action circles |
| `walletActionDp` | 56 | Wallet action circles |
| `bottomNavHeightDp` | 64 | Floating pill navigation |
| `runWindowMs` | 5 min | Live-location freshness window |

Gradients are index-based so a screen never hardcodes a colour pair:

- `quickActionGradients` — GaGa logo green, ocean, violet, plum, sky
- `walletActionGradients` — GaGa logo green, ocean, violet, amber
- `lightCanvas` / `darkCanvas` — three-stop soft chat backdrop

## Composable catalogue

`MessengerChatBackdrop` renders the soft three-stop canvas. It accepts
`overrideColor`, so a user-chosen wallpaper always wins over the default gradient.

`MessengerQuickCircle` is the circular gradient quick action used by the composer
rail and the attach button. Size defaults to `quickActionDp`.

`MessengerDateChip` is the uppercase grey date separator inside the chat.

`MessengerStatusCaption` is the word status under the newest outgoing bubble:
`Sending…`, `Sent`, `Delivered`, `Read`, `Scheduled`, `Not sent · Tap to retry`.
Older bubbles keep compact ticks, so the chat does not become noisy.

`MessengerSectionCard` is the floating white 24dp card with an optional title,
subtitle and trailing action. It is the backbone of the wallet and of the
inbox empty states.

`MessengerActionCircle` is the 56dp gradient circle with a label underneath.

`MessengerProgressCard` draws a real progress ring from `step`/`total` and shows
`n/total` in the middle. The wallet derives those numbers from actual account
facts, never from a hardcoded "1/3".

`MessengerRewardCard` is the tinted rewards card.

`MessengerFloatingNav` is the pill navigation with a selected-item capsule. It is
available but intentionally **not** wired into the wallet: GaGa already has its
own bottom navigation, and stacking two would be a regression.

`MessengerToolRailButton` is the 44dp translucent black circle used by the
full-screen media viewer rail.

`MessengerPillButton` is the 52dp pill with an optional leading icon and a filled
or outlined variant.

## Honesty rules baked into the kit

The reference wallet shows Swap, QR Pay, Apple Pay and Google Pay. GaGa does not
have those capabilities, so they were **not** copied. The wallet exposes Receive,
Send, Top up and Wallets — the four things the app can actually do.

`WalletFeatureFlags.VIRTUAL_CARD` remains `false`. The Cards card therefore reads
"No cards available" and its body explains that a virtual card needs an issuing
partner, identity verification and programme approval. The setup checklist marks
the card step as unavailable instead of pretending it is merely incomplete.

The live-location card only claims "LIVE" when a fix arrived inside the freshness
window; otherwise it degrades to `WAITING`, `UPDATE DELAYED` or `ENDED`. Stopping
a share is tinted as an error action and labelled "Stop sharing".

Translation errors distinguish offline from provider failure. Long documents show
real chunk progress (`part 2 of 5`) instead of an indefinite spinner.

## Adoption status

| Surface | Status |
| --- | --- |
| Inbox rows + section headings | Adopted |
| Chat canvas, date chips, status captions | Adopted |
| Composer quick actions + glassy pill | Adopted |
| Media review grid + viewer tool rail | Adopted |
| Location share dialog + live-location card | Adopted |
| Translation dialog + document progress | Adopted |
| Wallet hero, actions, setup, rewards, cards, activity | Adopted |
| Attachment browser (file cards, scan pill, send footer) | Adopted |
| Profile action row (circular gradient actions) | Adopted |
| Call history rows (floating cards, missed tint) | Adopted |
| Floating pill nav | Available, not wired (duplicate nav) |

## Adding a new screen

1. Use `MessengerSectionCard` for any grouped content block.
2. Use `MessengerPillButton` for primary and secondary actions; do not invent a
   third button shape.
3. Use `MessengerQuickCircle` for icon-only affordances that sit on a canvas.
4. Read spacing from `GagaDimens`, radii from `MessengerTokens`.
5. Render every async region through `GagaStateHost` / `ScreenState` so loading,
   empty, offline, error and success look the same everywhere.
6. Never add a token for a one-off value; if a value repeats three times, it
   belongs in `MessengerTokens` with a test.

## State coverage (loading / empty / offline / error / success)

The canonical vocabulary is `ScreenState<T>` + `GagaStateHost` in `:core:ui`.
Phase 3 closed the biggest honesty gaps where a screen rendered an *empty*
state for what was actually a *failed* load:

| Screen | Before | After |
| --- | --- | --- |
| Inbox | Spinner, then "No conversations yet" even when the sync failed | `isOnline` + `hasSyncError` drive an explicit "You're offline" / "Couldn't load chats" panel with Retry |
| Chat thread | "No messages yet" while offline | Explains that messages will deliver on reconnect |
| Contacts | Error rendered through `GagaEmptyState`, no way to retry | `GagaErrorState` + `ContactsViewModel.retry()` |
| Profile | Failed load rendered a header with a blank name | `GagaErrorState` + `ProfileViewModel.retry()` |
| Call history | Already complete | Unchanged (loading / error / empty all present) |

Rule: an empty state may only be shown when the data source *succeeded* and
returned nothing. If the last attempt failed and nothing is cached, show the
error/offline panel — never the empty state.

## Document translation

`DocumentTranslationDialog` (chat feature) adds the missing document workflow:

1. `PdfRenderer` renders up to 12 pages of the PDF to bitmaps (platform API,
   no new dependency).
2. ML Kit's Latin recogniser OCRs each page **on device**; progress is a real
   determinate bar ("Reading page 3 of 12").
3. Only the extracted text (capped at 20 000 chars) is offered to
   `TranslateDialog`, behind an explicit confirmation dialog.

Encrypted PDFs, unreadable files and non-PDF attachments each get a plain
explanation. The document is never uploaded, and the UI never claims support for
formats it cannot read (`isTranslatableDocument` is unit-tested).
