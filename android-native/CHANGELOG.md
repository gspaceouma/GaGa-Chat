## [Unreleased] — GaGa Logo Green brand refresh

- Standardize the brand accent on the exact GaGa logo green `#00C300` across
  native Compose theme tokens, palette swatches, launcher/splash resources,
  gradients, web theme colors and brand controls.
- Remove the old bottle/deep-emerald brand shades from the default app identity.
  Replace green-tinted light surfaces with neutral white/gray and dark surfaces
  with neutral charcoal; update chat bubbles and the always-dark call canvas.
- Pair bright green filled controls with dark foregrounds and use contrast-safe
  charcoal for text/icons on pale surfaces.
- Add regression assertions for the logo-green brand tokens and neutral light/
  dark surfaces; retain WCAG contrast checks across selectable palettes.

# Changelog

## [2.11.5] — versionCode 96

**New production submission candidate.** Built from the current cumulative `main` source at `80945a9`; this is a fresh Build 96 artifact target, not a reuse of the previously uploaded Build 95 APK/AAB. Preserves the existing `gagachat.app` application identity and cumulative integrated feature set. No production backend migration or Edge Function deployment is included in this version bump.

### Release validation required
- Re-run Android compilation, unit tests, instrumentation/emulator checks and release privacy gates on this exact source.
- Generate a fresh APK/AAB with the pinned production signing identity and verify package, version and update compatibility.
- Complete the final physical-device and Play Console upload checks before publication.


## [2.11.4] — versionCode 95

**Cumulative release candidate.** Preserves the complete 2.11.3 / versionCode 94 integrated application baseline and adds an FCM partial-delivery reliability correction.

### Push delivery reliability
- Treat an FCM `UNREGISTERED` token as a terminal per-device failure after invalidating that token.
- Return a non-retryable response when at least one device accepted the push, preventing callers from retrying the entire batch and duplicating notifications on devices that already received it.
- Return a non-retryable success when every failed token is permanently unregistered; continue returning a retryable error only when no device accepted the push and a non-terminal failure occurred.
- Add regression tests for mixed valid/stale tokens, all-stale token batches, and mixed accepted/permission-denied batches.

### Release boundaries
- This is a candidate code change only. The updated Edge Function has not been deployed to production.
- No production migration, production signing, Play upload, or publication is authorized by this change.

## [2.11.3] — versionCode 94

**Integrated device-validated candidate.** Builds on the complete 2.11.2 / versionCode 93 baseline without replacing existing screens, features, assets, data flows, package identity or signing identity.

### Validated changes
- Calling lifecycle, background/locked-screen behavior, incoming/outgoing call controls, audio-route switching and network recovery were physically tested by the release owner and reported working.
- Chat, notifications, media attachments, nearby transfer and album ordering were physically tested by the release owner and reported working.
- Combined login, groups, profile, wallet and security regression paths were physically tested by the release owner and reported working.
- Automated validation on the previous candidate passed: 351 unit tests and 57 emulator checks, with no failures or skipped tests.

### Release boundaries
- Wallet gateway-dependent transactions remain Coming Soon until a provider is contracted and integrated.
- Deal Card remains an incomplete UI/data foundation, not a production payment or contract workflow.
- The active-session security migration remains review-only and is not applied to production.
- This version bump is for a new cumulative device-test build; it does not authorize merge, production migration, production signing, Play upload or publication.


All notable changes to the GaGa Chat native Android app are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and
the project adheres to [Semantic Versioning](https://semver.org/).

## [2.11.2] — versionCode 93

**Closed-testing candidate.** Build 92 (2.11.1) has already been released to Google Play internal testing. This candidate preserves the 2.11.0 production design, colors, navigation and visual language. It carries the reviewed Android/Firebase stream configuration and release-candidate validation fixes; incomplete nearby-media transport and unverified regional policy activation are not represented as completed features.

### Validation focus
- Re-run release compilation, unit and instrumentation tests on this exact candidate.
- Verify Firebase project/app identity, FCM/Crashlytics initialization and notification delivery.
- Verify optional Firebase Analytics remains disabled until consent and the merged release manifest excludes Advertising ID permission.
- Verify Play App Signing update compatibility from the currently distributed production app.
- Recheck map/location UI and call/chat critical flows on emulator and physical devices.

### Known limitations
- Nearby media transfer is not end-to-end; the separate draft PR #51 remains unmerged.
- Physical QR/Bluetooth/Wi-Fi Direct testing, Storage physical-expiry deletion, regional issuer-key provisioning and full production-schema reconciliation remain outstanding.

## [2.11.1] — versionCode 92

**Internal-testing release — released to Google Play internal testing on 2026-12-13.** Keeps the 2.11.0 production design,
colors, navigation and visual language unchanged. This candidate carries the
verified integration work from PR #32 and increments the Android version code
so existing installs can receive it as an in-place update when the matching
signed release is published through their original distribution channel.

### Added
- Nearby QR/Bluetooth/Wi-Fi Direct pairing foundations with authenticated
  ephemeral key exchange, encrypted nearby text relay and offline retry.
- Regional policy enforcement foundations and signed-policy verification
  scaffolding. Production issuer keys and activation remain release blockers.
- Expired-media retention queue and service-role-only worker foundations.
  Physical Storage deletion and trusted scheduling remain unverified.

### Fixed
- Message retry reconciliation is idempotent for stable client message IDs.
- Chat media authorization recognizes signed Storage URLs without exposing
  private bucket objects.

### Release gates
- This is a candidate only. Full production-schema reconciliation, physical
  nearby-device tests, controlled Storage worker test, regional signing-key
  provisioning, strict production-release validation and Play Console
  upload-key acceptance are still required before publication.

## [2.11.0] — versionCode 91

**Production release.** Retry synchronization now queues a fresh durable
WorkManager sync attempt using its own unique work name and network constraint.
Firebase `google-services.json` is generated from verified public configuration
by `ci/prepare.py`, preventing disabled Google Sign-In OAuth client IDs from
leaking into the build. Settings copy and changelog are aligned with this release.
The production signing identity remains pinned and unchanged.

### Changed
- Manual retry synchronization uses a dedicated unique WorkManager job with
  `REPLACE`, so a tap schedules a fresh attempt rather than being swallowed by
  an in-flight periodic run.
- Offline retries defer under a network constraint instead of failing immediately.
- Release preparation generates Firebase configuration from the verified public
  configuration rather than relying on a hand-copied file.

## [2.10.0] — versionCode 90

**Media release. Room moves 12 → 13 with an additive migration only, so every
existing install upgrades in place and no data is dropped. The signing identity
is unchanged: direct-download APKs and Play uploads still use the production
certificate pinned in `ci/signing-identities.json`.**

### Added
- **Sticker tray.** `core/data/media/StickerCatalog.kt` reads the bundled pack
  manifests from `app/src/main/assets/stickers/` and `StickerStore.kt` keeps the
  24 most recently used stickers in a dedicated DataStore. `StickerTray`
  renders a Recent strip above one section per pack in a four-column grid, and
  the composer's attachment sheet opens it as a modal bottom sheet. A sticker is
  sent as an ordinary `IMAGE` message carrying a `sticker` flag, so it reuses
  the existing upload, outbox and retry paths instead of adding a second message
  type. `MessageBubble` renders a sticker as a transparent 132 dp tile with no
  bubble chrome and no metadata row.
- **Two-pass image compression.** `MediaCompressionPolicy` (`ORIGINAL`, `HIGH`,
  `BALANCED`) and `MediaCompressor` replace the presentation-layer helper that
  used to live in `ChatViewModel`. The compressor decodes bounds first, derives a
  power-of-two `inSampleSize`, performs a true `createScaledBitmap` downscale to
  the policy's long edge, applies the EXIF rotation, re-encodes as JPEG and
  discards the result if it is not actually smaller. GIF, HEIC and HEIF are
  passed through untouched.
- **Animated GIF support.** Coil now registers `ImageDecoderDecoder` alongside
  `VideoFrameDecoder`, so GIFs animate on API 28+ instead of rendering as a
  still first frame.

### Changed
- **Upload limits now apply to post-compression bytes.** `MediaRepository`
  compresses before it enforces the per-kind size cap, so a 12 MB camera photo
  that compresses to 900 KB is accepted instead of rejected. The album path
  compresses every item first, caps the sum of the compressed sizes, and cleans
  up temporary files if the album is refused.
- **"Original quality" is now a real policy.** The composer's original-quality
  toggle selects `MediaCompressionPolicy.ORIGINAL` end to end instead of
  skipping a single call site.

### Fixed
- **Compression was applied to one path only.** It previously ran in the
  ViewModel for single image sends and never for albums, documents or
  voice notes, and it ignored EXIF orientation, so portrait photos could arrive
  sideways.
- **`supabase/tests` CI gate.** The duplicate-state harness and its suite moved
  to `supabase/tests/dup_consolidation/` with their own runner, matching the
  `wallet_ledger/` precedent, so `test_supabase_sql_suites.py` no longer treats
  them as unregistered suites that mutate data without a transaction.

### Build
- **Gradle wrapper committed.** `android-native/gradlew`, `gradlew.bat` and
  `gradle/wrapper/gradle-wrapper.jar` are now tracked, so the build no longer
  depends on a pre-installed Gradle 8.11.1 on the machine or the CI image.
- **`android-native/BUILDING.md`** documents the exact toolchain, the
  `ci/prepare.py` step that generates the gitignored `google-services.json` and
  `local.properties`, and how to sign a candidate locally without ever
  mistaking a sandbox key for the production one.

## [2.9.6] — versionCode 89

**Design and workflow release. No schema change: Room stays at v12, so existing
installs upgrade in place with no migration. Same production signing key as
2.9.1 through 2.9.5.**

### Added
- **Shared Messenger design kit.** `core/ui/theme/MessengerTokens.kt` holds the
  design constants as pure data and pure functions (card and pill radii, quick
  action sizes, the five quick-action gradients, the light and dark chat canvas
  colours, the status-caption vocabulary, the wallet setup steps and the
  attachment size formatter), so the visual language is unit-testable rather than
  re-implemented per screen. `core/ui/component/MessengerKit.kt` renders it:
  gradient chat backdrop, circular gradient quick actions, date chips, word
  status captions, floating section cards, progress rings, reward cards and the
  floating pill navigation.
- **On-device PDF document translation.** A document attached to a chat can now
  be read and translated without uploading it. `DocumentTranslationDialog`
  renders up to 12 pages with `PdfRenderer`, recognises the text with ML Kit,
  shows determinate per-page progress, lets the user copy the extracted text and
  hands it to the existing translation flow. Password-protected and scanned
  PDFs that yield no text are reported explicitly. Only `.pdf` is accepted;
  other formats are refused with a clear message instead of a silent failure.
- **Attachment browser** rebuilt around the shared kit: document-scan entry
  point, floating file rows with per-type icons, real empty states for "no
  files" and "no search matches", load-more spinner and a two-button footer.

### Changed
- **Profile actions** are circular gradient buttons instead of flat pills, and
  **call history** rows are floating cards with the divider chrome removed.
- **Wallet** restyled to the reference layout: lavender-grey canvas, hero
  balance with an eye toggle, four circular actions, an "Account Setup"
  progress ring, an invite-and-earn card, recent transactions and a floating
  pill navigation.

### Fixed
- **The production release gate could not recognise a correctly signed build.**
  `apksigner verify --print-certs` changed its report between build-tools
  releases: older tools print `Signer #1 certificate SHA-256 digest: …`, while
  build-tools 35 — which every release workflow pins — prints
  `V3.0 Signer: certificate SHA-256 digest: …`. `verify_production_release.py`
  matched only the first shape, so the 2.9.6 signed APK was reported as
  "Matching-key signed APK/AAB and verification: NOT PRESENT" and the strict gate
  blocked a release that was in fact signed with the pinned key. The gate,
  `prepare_android_release.py` and `deploy_verified_release.py` now match the
  invariant `certificate SHA-256 digest:` substring and still require exactly
  one signer, so a multi-signer APK fails closed. The four workflows that
  carried the same expression are fixed in `patches/0003`.
- **Failed loads were being rendered as empty states.** The inbox, chat,
  contacts and profile screens showed "no chats / no messages / no people"
  when the underlying request had actually failed, which told the user their
  data was gone. Each now distinguishes offline from server failure, explains
  which one it is, and offers Retry. An empty state is only shown when the data
  source succeeded and genuinely returned nothing.
- **Dead release URLs after the repository transfer.** GitHub does not redirect
  release-asset downloads, so every checked-in URL naming `omarouma/GaGa`
  returned 404: the publish workflow aborted on the `SHA256SUMS.txt` fallback and
  the in-app updater advertised a dead APK. All manifest, hosting-redirect and
  runbook URLs now name `gspaceouma/GaGa`.
- **Malformed repository pin.** `hosting/release_policy.py` listed the current
  repository as `gspaceouma/GaGa-` (stray trailing dash), which would have
  rejected any correct future manifest as "not an approved immutable release
  path".
- **Rotting surface guard.** `check_public_surface.py` hardcoded the release
  version it checked, so after a bump it would have kept validating the previous
  release's checksum file. It now derives the version from the committed
  manifest.
- **In-app updater still named the retired repository owner.** The 2.9.6 URL
  sweep missed `AppUpdateRepository.kt`, whose browser fallback and destination
  allow-list still used `omarouma/GaGa`. An APK install tapping "Open official
  download" landed on a 404, and the correct `gspaceouma` URL was rejected by the
  allow-list. Both now name the current owner, and a regression test forbids the
  retired one.
- **Unchecked `!!` in release paths.** The Realtime client, view-once photo
  dialog and send path, location bubbles, translation dialog, split-bill dialog,
  attachment review, external-wallet review and the error banners of several
  screens used `!!` on values that are nullable by design. Each is now a
  non-null local, a `?.let`, or a graceful fallback, so a transient null cannot
  crash the app.
- **Stale website version.** The homepage and download page advertised
  `2.9.2 (build 85)` in both visible text and JSON-LD while the released build
  was `2.9.5 (build 88)`. Both now match the committed update manifest.

## [2.9.5] — versionCode 88

**Correctness release. No new features, no schema change, no navigation change.
Fixes two silent state-corruption bugs in the chat media renderer and repairs the
release gate that was rejecting correctly signed builds.**

### Fixed
- **Conditional `remember` in the media render path.** `rememberSignedMediaUrl`
  returned before its `remember` when the reference was blank, local, or
  auto-download was off. Because a composable must occupy the same number of
  slots on every composition, flipping auto-download — or a bubble's local cache
  copy appearing and later being reclaimed by the OS — changed the slot count and
  corrupted state for every sibling rendered after it. The render decision is now
  a pure function (`MediaUrlAction` / `mediaUrlAction`) evaluated first, after
  which every `remember` and `LaunchedEffect` runs unconditionally.
- **Composable called inside a loop.** `rememberSignedMediaUrls` invoked
  `rememberSignedMediaUrl` inside `raw.map { }`, so the slot count tracked the
  album length: adding or removing one photo misaligned every subsequent slot.
  The list variant now uses a single `remember` and a single effect for the whole
  list, which also collapses N signing round-trips into one pass.
- **`rememberExistingLocalMedia`** had the same early-return shape and is fixed
  the same way.
- **Production release gate rejected build-numbered tags.** The gate asserted the
  git ref was exactly `refs/tags/android-<version>`, but GitHub release tags are
  immutable and permanently burned once published, so re-cuts use
  `android-<version>-build<n>`. A correctly signed build was rejected by a string
  comparison. The gate now accepts both shapes and still rejects `-rc1`,
  `-build`, `-build87-extra`, `2.9.40` and wrong prefixes. The signing
  requirement is untouched.

### Unchanged
- Media URL policy behaviour: local references pass through even with
  auto-download off; remote references are withheld when auto-download is off
  (minting a signed URL is itself the network request); private buckets
  (`chat-media`, `voice-messages`) are signed; public buckets are not.
- Room schema stays at v12. No migration is added by this release.
- Signing identity is unchanged: same `gaga-release` certificate as 2.9.1–2.9.4.

## [2.9.4] — versionCode 87

**Feature release. Additive Room v11→v12 migration (`chat_pinned_messages`); the
Supabase migration ships in-repo and is not applied to production.**

### Added
- **Shared conversation pins.** Any participant can pin a message for the whole
  conversation and unpin it again, from the message action sheet
  ("Pin for everyone" / "Unpin for everyone"). Pins are server-authoritative:
  the client reads them through `gaga_list_pinned_messages` and caches the result
  in Room so the state survives a cold start and works offline.
- **Narrow, membership-checked RPC surface.** `gaga_pin_message`,
  `gaga_unpin_message` and `gaga_list_pinned_messages` are `security definer`
  with an empty `search_path`, require an active session, and verify the caller
  is a participant of the chat. Direct table privileges are revoked from
  `public`, `anon` and `authenticated`, so a client cannot forge the pin actor or
  attach a pin to another chat's message.
- **Pins cannot outlive their message.** A trigger removes the pin when a message
  is marked destroyed, physical message deletes cascade through the foreign key,
  and the list RPC filters destroyed messages so a restored message does not
  resurrect a stale pin.

### Changed
- Pin state is exposed to the UI as the `PinnedMessage` domain model rather than
  the Room entity, so the persistence layer no longer leaks into the presentation
  layer.

### Notes
- This is deliberately separate from `chat_user_settings.pinned` (per-user inbox
  ordering) and `saved_messages` (per-user private bookmarks).
- Two-account authorization testing and applying the migration to a
  non-production restore remain manual gates; neither is claimed here.

## [2.9.3] — versionCode 86

**Feature release. Additive Room v10→v11 migration (`liveUpdatedAt`); no backend
schema or Storage policy change.**

### Added
- **Live location keeps updating in the background.** A non-exported location
  foreground service owns the share, with a persistent low-importance
  notification and a direct Stop action. The notification distinguishes waiting
  for a first fix, active sharing and a delayed signal. Only the message id,
  owner and expiry are persisted, so an eligible sticky restart can restore the
  share after verifying the session owner, and it stops on account change.
- **Recipients see a real freshness state.** Live shares render live / waiting /
  update-delayed / ended instead of a stale pin, and the picker offers a
  fresh-position action with a warning when the GPS fix is old or imprecise.
- **Map picker drag-to-pan and pinch zoom.** The map moves continuously under a
  fixed centre pin instead of jumping on release, with two-finger pinch zoom and
  stable pointer handlers so tile recomposition cannot interrupt a gesture.
- **Messenger-style media review.** Photo and video review keep Send/Cancel in a
  pinned footer outside the scrolling details (keyboard-aware for video).
- **Full-screen viewer recovery.** Double-tap zoom with pan clamped to the
  viewport, and a Try again action that bypasses the signed-URL cache to mint a
  fresh capability for private media.
- **Accessible upload status.** Media upload progress and failures expose
  descriptions and a labelled retry action.

### Fixed
- **Live coordinates never recovered after a disconnect.** Live shares mutate
  `metadata` without touching `created_at`, so the cursor-based sync could never
  observe an update missed while the realtime socket was down. A by-id
  reconciliation path now re-reads running shares on realtime resubscribe and in
  the periodic sync worker.
- **Stopping a live share on a weak network could crash the app.** Stopping an
  unsynced share now ends it locally only; the service is the single writer for
  ending a share, a post-restart stop intent is handled without the service, and
  the server acknowledgement is bounded by a 6 s timeout.
- **Photo picker returned duplicate provider results.** Selections are
  de-duplicated while preserving order and the 10-item cap, and a cancelled or
  failed camera capture clears its pending state and temp file.

### Changed
- Replaced the previous app mark with the approved GaGa master logo: white
  speech-bubble G and GaGa wordmark on the vivid green #00C300 field.
- Updated adaptive launcher foreground/background and monochrome assets using
  scalable vector resources; retained Android's adaptive mask.
- Updated splash, welcome, login and registration brand headers to use the
  complete logo artwork without a duplicated GaGa wordmark.
- Increased in-app logo sizing and simplified its entrance animation.
- Updated Play icon and density-icon generation scripts to use the same vector
  master asset.

### Security
- **Removed a false end-to-end encryption claim from calls.** The previous
  `CallE2ee` derived the per-call frame key as `SHA-256(salt + callId)` with the
  salt compiled into the APK, so any installer could reconstruct the key. Frame
  encryption is now explicitly disabled (`ENABLED = false`, `optionsFor()`
  returns `null`) and the derivation is deleted rather than left dormant, so it
  cannot be reinstated by accident. Calls keep WebRTC transport encryption
  (DTLS-SRTP), which is not end-to-end because the media server terminates it.
  A future design must bind key establishment to authenticated participant
  device identities. A unit test pins the gate closed.

### Notes
- Physical-device background/battery qualification for live location and
  two-account weak-network media tests remain manual QA gates; they are not
  claimed by this release.

## [2.9.2] — versionCode 85

**Correctness release. No new screens, no schema change.** Ships the twelve fixes
from the five-area review pass (`docs/REVIEW_PASS_2026-12-06.md`) and bumps the
version so the in-app updater can offer them. Full notes: `docs/RELEASE_2.9.2.md`.

### Fixed
- **A failed send destroyed the draft and the reply target.** `send()` cleared
  both before dispatching and restored neither on failure, so a message written
  as a reply came back as a bare message — or the composer was simply empty.
  Both are restored, guarded so a late failure cannot overwrite new typing.
- **Drafts did not survive process death.** `DraftStore` was in-memory only;
  every draft vanished when Android killed the process — the exact scenario
  drafts exist for. It is now written through to a `gaga_drafts` DataStore and
  rehydrated at start-up, and `ChatViewModel` follows the store until the user
  types so a late hydration cannot clobber them.
- **Drafts leaked across accounts.** Conversation ids survive sign-out, so an
  unsent draft could reappear for the next account on the device.
  `clearLocalSession()` now calls `DraftStore.clearAll()`.
- **Pagination could silently skip messages.** `loadOlder()` used
  `sortTimestamp`, which falls back to the device clock, so one old unsent
  message pushed the cursor days into the past and every message in between was
  never fetched. The cursor now comes from `createdAtServer` only.
- **A still-uploading attachment burned the send retry budget.** `retry()`
  reported "not uploaded yet" as a send failure, so the worker exhausted its
  attempts and marked the message terminally FAILED while the upload finished
  seconds later. It now returns `Loading`, and the worker hands ownership back
  to the media pipeline instead of failing the row.
- **Queued messages could reach the server out of order.** Each queued message
  has its own WorkManager job, so two messages composed offline ran in parallel
  and could arrive reversed. `retry()` now waits for an older PENDING message in
  the same conversation, returning `Loading` so the wait costs no retry budget.
- **Queued and scheduled messages looked identical.** `PENDING` shared the clock
  icon with `SCHEDULED` and announced "Sending" indefinitely. It now uses
  `CloudQueue` and announces "Waiting to send".
- **Nothing explained a queued message.** `ChatScreen` now shows a banner above
  the composer distinguishing "Sending N messages…" from "You're offline. N
  messages will send automatically when you reconnect."
- **An involuntary sign-out was unexplained.** `AuthRepository` now exposes
  `sessionEndedReason`, and the sign-in screen shows a dismissible banner
  instead of dropping the user on a bare login form.
- **The failed-message retry was a 16 dp tap target** — a third of the Material
  minimum, on the only control that can rescue a message. It now meets 48 dp and
  carries a "Retry sending" action label.
- **`gagachat://today` was a silent no-op.** It mapped to a destination that was
  never registered, so those notifications did nothing. It now opens Home, and
  any unregistered deep link is logged and falls back to Home.

### Notes
- Wallet and daily-life states were audited and needed no changes; cold-start
  routing was audited and is already correct with no network at launch.
- String externalisation (107 strings vs ~510 literals) is deliberately **not**
  part of this release; it is a mechanical migration that belongs in its own
  change.

## [Unreleased] — consolidation on top of 2.9.1 (versionCode 83)

**No version bump.** This is the 2.9.1 release with the outstanding open
workstreams folded in, so the uploaded bundle and `main` describe the same app.

### Added
- **Premium Profile → Wallet entry** with accessible semantics and a minimum
  88dp touch target, plus localized copy in English, Bengali and Chinese.
- **Play Integrity Android client** (`core/network` token provider,
  `core/data` policy/repository, wallet gate). All five feature flags default to
  `false`; when a flag is enabled the gate fails closed on both `Denied` and
  `Unavailable`.
- **Wallet transfer send-guard**: a queued double-tap can no longer start a
  second transfer, with regression tests.
- **`signingCertSha256` in the update registry**, written by
  `hosting/prepare_android_release.py` from the digest it has just verified
  against the APK, so a future release cannot silently drop it.

### Fixed
- **The update screen's "Open official download" button did nothing for
  direct-download installs.** The screen re-implemented its own destination
  allow-list (`play.google.com` and `gagachat.app` only), so once the APK
  fallback moved to the GitHub releases page every tap was silently dropped.
  The allow-list now lives in `AppUpdateRepository.isAllowedDestination` beside
  the code that chooses the destination, and the screen cannot drift from it.
- **Signing-key rotation is now explained instead of failing.** 2.9.0's upload
  key was lost and replaced on 2026-12-04, so Android refuses to install 2.9.1
  over a 2.9.0 direct-download install (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`).
  The registry now publishes `signingCertSha256`, the client compares it with
  the certificate that signed the installed app, and `GaGaUpdate.requiresFreshInstall`
  turns that into a plain-language "uninstall, then install" warning before the
  user spends 52 MB on a download that cannot apply. Play installs are
  unaffected because Play App Signing re-signs them.
- **Album uploads** no longer publish a partial album when one attachment in the
  group failed; the whole message is marked failed and stays retryable instead
  of spinning WorkManager on already-uploaded siblings.
- **Wi-Fi-only uploads** is now opt-in (`false` by default) instead of silently
  blocking mobile-data uploads for every user.
- **Group identity header** wraps cleanly at narrow widths and no longer uses an
  unsafe nullable assertion for the description.
- **Active call** identity/status panel and **chat composer** surface hierarchy
  refined.

### Security
- **Ten unproven certificates removed from `assetlinks.json`.** They predate the
  2.8.14 audit and are not attributable to any artifact this repository ever
  published, yet they were served with `delegate_permission/common.handle_all_urls`
  — i.e. an unknown app could have claimed `https://gagachat.app` App Links. The
  trust registry now documents exactly the eleven attributable identities, and
  `ci/verify_assetlinks.py --strict` reports zero unattributed fingerprints.

### Changed
- **Update registry moved to 2.9.1 (versionCode 83).** `hosting/public/app-updates/android.json`
  still advertised 2.9.0/82, so the in-app updater never offered 2.9.1. It now
  names the published `android-2.9.1-build83` / `bundle-2.9.1-build83` assets with
  their real SHA-256 digests and sizes (APK `10a9fa2b…291e2b`, 52,054,259 B).
- **Hosting redirects and website copy** point at `/downloads/releases/2.9.1/`,
  and `download.html` / the schema.org block report version 2.9.1 (build 83).
- **`hosting/release_policy.py`** accepts build-numbered GitHub release tags
  (`android-2.9.1-build83`). The suffix is still immutable; a tag is a fixed ref,
  unlike the mutable download alias the policy exists to reject.

### Documentation
- `docs/CONSOLIDATION_2.9.1.md` records the PR classification, the CI workflow
  defects and the rebuild.

## [2.9.1] — versionCode 83

**Signing-key rotation release. No application behaviour changes.**

The 2.9.0 upload keystore password was lost. PKCS12 has no recovery path, so the
upload key was regenerated (RSA-4096, identical `CN=GaGa Chat, OU=Mobile,
O=GaGa, L=Khartoum, C=SD` distinguished name, valid to 2054) and this build is
the first produced with it. versionCode moves to 83 so Play can accept the
bundle after the upload-key reset; 82 must never be reused.

### Changed
- **Release signing identity.** New upload certificate
  `SHA-256 c8c02d08…4a1d91` / `SHA-1 306feb31…1ac7c7b`. The superseded
  `89194484…015b40` identity is retained in `ci/signing-identities.json` and in
  the Play Integrity pin list so installs already in the field keep passing
  integrity checks during the overlap window.
- **`ci/release-signing-public.json` and `ci/direct-apk-signing-public.json`**
  re-pinned to the new certificate.
- **App Links.** `hosting/public/.well-known/assetlinks.json` serves the new
  fingerprint alongside the Google Play managed deployment certificate; the
  superseded fingerprint stays listed so existing installs keep App Links.

### Notes
- Google Play App Signing is enabled, so Play-distributed installs upgrade
  normally: Google re-signs delivered APKs with its managed deployment key and
  the upload key is not the signature users receive.
- **Direct-download APKs require a fresh install.** They carry the upload
  signature directly and cannot upgrade over a build signed with the lost key.

## [2.9.0] — versionCode 82

**Design system v3 ("Emerald"): a new colour identity, four user-selectable
palettes, gradient primary actions, and a recoloured launcher/Play identity —
with every existing layout and screen composition preserved.**

### Added
- **First-launch notification permission prompt.** Android 13+ does not grant
  `POST_NOTIFICATIONS` at install time, so every message and incoming-call
  notification was being dropped silently until the user found the toggle in
  Settings. `NotificationPermissionGate` (shown once, over the root graph) now
  presents a themed rationale dialog the first time the app opens, then the real
  system permission dialog. The answer is persisted in
  `NotificationPromptPreferences` so a returning user is never nagged; a
  permanent denial switches the dialog to an **Open settings** action. New
  helpers live in `core/common/system/NotificationPermission.kt`.
- **Notifications settings banner.** `NotificationsSettingsScreen` now shows a
  prominent `errorContainer` banner with an **Enable** action whenever the OS
  will not deliver notifications, instead of burying the state in a row.
- **`docs/FRONTEND_THEME_AUDIT.md`** \u2014 a screen-by-screen record of how every
  screen gets its colours, the few justified literal-colour exceptions (media
  viewer, call canvas, map tiles), and the standing rules for new screens.
- **Call reliability & production monitoring.** Four failure modes that were
  previously invisible are now instrumented end to end:
  * **ANR monitoring** — `AnrWatchdog` (`core/common/diagnostics`) posts a ping
    to the main looper every 5 s (the platform's input-dispatch ANR threshold)
    and, when it is not answered, snapshots the blocked main-thread stack. A
    blocked UI thread never reaches the uncaught-exception handler, so this was
    the one crash class with no evidence at all. Reports are written to
    `gaga_anr.txt` (app files + Downloads) and sent to Crashlytics.
  * **Crash monitoring for background failures** — `CrashlyticsSink` is the
    first code path that actually calls Firebase Crashlytics; the dependency was
    on the classpath but never invoked. `BackgroundFailureMonitor` funnels
    worker, foreground-service and call-stage failures into it with a `scope`
    key, so "which worker failed" is answerable in the console.
  * **Foreground-service failure detection** — `ActiveCallService` now catches a
    refused `startForeground` (background-start restrictions, revoked mic
    permission, Doze allow-list changes) and ends the call cleanly instead of
    leaving a zombie notification and a process the OS will kill silently.
  * **Call network recovery** — `LiveKitCallManager` observes `NetworkMonitor`
    for the life of the call and exposes `networkRecovering`. The call screen
    now shows **"Reconnecting…"** instead of a frozen timer when the radio drops
    mid-call, and both the loss and the recovery are recorded as breadcrumbs so
    a later "the call dropped" report can be reconstructed.
- **`docs/CALLING_CHECKLIST.md`** — the production/QA checklist mapped to the
  exact file that implements each item, with the items that still require
  real-device verification called out explicitly.
- **Four colour themes.** Settings → Appearance → *Colour theme* offers
  **Emerald** (default, deep emerald + warm gold + ocean blue), **Aurora** (iris
  violet + aurora teal + rose), **Midnight** (ocean blue + cyan) and **Sunset**
  (terracotta + rose). The choice persists in DataStore and applies instantly across every
  screen, dialog, icon tint and button; layout, spacing and navigation are
  untouched.
- **`GagaPalette` / `PaletteSpec`** (`core/ui/theme/Palette.kt`): a single
  source of truth for each palette's Material 3 scheme, chat bubbles, presence
  dots, ten-hue accent ramp and gradients. `GagaTheme(palette = …)` resolves it.
- **Gradient tokens** (`GagaTheme.brandGradient`, `GagaTheme.auroraGradient`)
  so brand surfaces share one diagonal emerald ramp.
- **Contrast gate for every palette.** `ColorContrastTest.everyPalettePassesInBothThemes`
  checks all four palettes × light/dark against the 4.5:1 WCAG bar, including
  chat metadata at 78% alpha.

### Changed
- **Call canvas re-tinted to Emerald.** `ActiveCallScreen` used a hardcoded
  WhatsApp-style teal (`#0B141A`) for its always-dark background and
  (`#1B1B1D`) for group tiles. These are now Emerald near-black (`#07120C`) and
  (`#14211A`), so the call screen reads as part of the same app as every other
  screen while keeping the dark canvas that video needs.
- **Permissions screen refresh-on-resume.** The onboarding permissions screen
  re-reads every runtime permission when the app resumes, so returning from
  Settings updates the "N of M allowed" counter and the Allow buttons instead of
  showing a stale state.
- **New app identity.** The brand accent is rebuilt on **deep emerald
  #0B6B45**, with green-tinted paper neutrals (#F7FBF8), a deep-forest dark
  theme (#08120D), soft emerald outgoing bubbles and a gold/ocean supporting
  ramp. Legacy token names (`GagaGreen`, `LightBackground`, …) are retained as
  aliases so all 180 feature files re-tint without a single screen rewrite.
- **Emerald Light is the shipped default.** A fresh install opens in the
  Emerald palette in light mode; Dark and Follow-system remain one tap away.
- **Primary buttons** now paint the emerald gradient with a soft elevation; the
  disabled state falls back to a flat tonal fill so the gradient always means
  "this is the action".
- **Bottom navigation** gains a hairline emerald-gradient separator and tonal
  elevation; the brand wordmark in the top bar uses the gradient.
- **Three-tab bottom bar: Chats · Calls · Me.** Groups and People are no longer
  top-level tabs — they now live *inside* the Chats screen as the two shortcut
  cards above the inbox ("Groups / N group chats" and "People / Find and add
  friends"). Wallet and Security moved onto the Me hub, which gains a
  **Security** row (passkeys, sessions, app lock). The Me tab is the profile
  screen itself, with a working Share sheet.
- **Launcher icon** uses a gradient adaptive background
  (`drawable/ic_launcher_background.xml`) instead of a flat colour, and the
  Play icon/feature graphic are recoloured to match.
- Splash and pre-first-frame window colours updated to the emerald palette in both
  light and dark resources.

### Fixed
- Window/splash colours had drifted from the Compose theme; they are now
  documented as mirrors of `LightBackground` / `DarkBackground`.

## [2.8.26] — versionCode 81

**The complete calling upgrade, the new GaGa identity, and the merged 2.8.25
security/design work. This is the consolidated production release.**

### Added
- **Group calls.** Adaptive participant grid with per-tile speaking, muted and
  raised-hand indicators. Group calls are detected from the room roster rather
  than a flag, so a 1:1 call that gains a third participant promotes itself.
- **Screen sharing.** Local capture via `MediaProjection` and remote rendering
  through `SurfaceViewRenderer`. The manifest now declares
  `FOREGROUND_SERVICE_MEDIA_PROJECTION` and LiveKit's `ScreenCaptureService`
  with `foregroundServiceType="mediaProjection"`; both had previously been
  stripped on the assumption that screen sharing did not exist.
- **End-to-end encryption.** `CallE2ee` derives a deterministic 256-bit key from
  `SHA-256("gaga-call-e2ee-v1:" + callId)` and passes `E2EEOptions` (GCM) into
  `RoomOptions`. Calls display a lock indicator when encryption is active.
- **In-call signalling** over the LiveKit data channel (topic `gaga.call`,
  reliable delivery): raise hand, emoji reactions, mute-all, mute-one, remove
  participant and room lock. A participant sheet exposes per-peer volume
  (`RemoteAudioTrack.setVolume`, clamped 0–2).
- **Call scheduling.** Persisted `ScheduledCallStore`, a date/time picker with
  video/voice and 15/30/60-minute options, an UPCOMING section in call history,
  and calendar-insert plus share intents.
- **GTA San Andreas calling theme.** `gaga_ringtone_gta.ogg` (30.8 s) and
  `gaga_ringback_gta.ogg` (9.2 s), mastered to −1.5 dBFS with loop-safe fades.
  GTA is the default ringtone and ringback for audio and video calls.
- **Selectable call tones.** Settings → Notifications → *Call ringtone* offers
  GTA San Andreas, GaGa Classic and Device ringtone, with previews.

### Changed
- **New GaGa logo** across the launcher icon (adaptive foreground and monochrome
  at every density) and all in-app brand surfaces.
- **GaGa Momentum panel removed** from the chat screen. The inbox is now a
  straight conversation list with no promotional card above it.
- Incoming-call notification channels use the bundled ringtone rather than the
  device default; existing channels migrate in place preserving importance and
  vibration.
- Original ringtone/ringback WAVs renamed to `*_classic` and retained as the
  Classic option.

### Fixed
- Screen sharing would have failed at `getMediaProjection()` because the
  required foreground-service type and capture service were removed from the
  merged manifest.
- Call state flows are reset on teardown so a second call cannot inherit the
  previous call's raised hands, lock state or per-peer volumes.

See `docs/CALLING_AUDIO_GTA.md` for the ringtone mastering pipeline.

## [2.8.25] — versionCode 80

**Security hardening, a redesigned wallet, and a fail-closed release identity gate.**

### Security
- **Revoked sessions are rejected before privileged actions.** LiveKit token
  minting and cloud message translation now require an active Supabase session;
  a signed-out, expired or revoked session is refused instead of silently
  producing a token or a translation. Covered by new server-side tests for both
  the LiveKit and translation paths.
- **Cloud translation requires explicit consent.** Message text is no longer
  sent to a translation provider until the user opts in, and abandoned document
  scans are expired from the cache.

### Added
- **Redesigned wallet.** Insights, search, QR receive and asset sheets, a paged
  coin ledger, and counterparty-name enrichment so transfers read like real
  contacts rather than raw addresses.
- **Notification V3 and richer call actions**, plus account-deletion
  reconciliation across Firebase Auth, RTDB presence and Firestore typing
  indicators, backed by durable deletion tombstones and a retry drain.
- **Scanner/OCR staging hardening.** Scanned pages are staged atomically, cleaned
  up on cancellation, and fall back to the system file picker when the camera
  path is unavailable.

### Fixed
- **Release signing identity reconciled.** The production certificate is now
  pinned to the byte-verified identity of the published APK
  (`dd6b6f16…` / SHA-1 `cd2f9de5…`), which is also a registered Firebase
  Android OAuth client. The previous `a51b9841…` pin never signed a shipped
  artifact. A fail-closed `verify_apk_identity.py` gate now rejects any build
  whose package, version or signer does not match, and CI refuses to sign while
  the identity is unresolved.
- Supabase configuration now resolves from the public `ci/backend-public.json`
  fallback, Firebase OAuth and database indexes were repaired, and the release
  artifact version-parsing regex was corrected.

### Notes
- This is a release candidate, not a production deployment. The Android build,
  unit tests and device QA must pass in CI and on hardware before publication;
  see `docs/RELEASE.md` and the production-readiness report.

## [2.8.24] — versionCode 79

**Final polish pass: one Today screen, a brighter look, and GaGa's own sounds.**

### Changed
- **Today is now a single surface.** The separate "Today workspace" screen has
  been removed along with its `daily/workspace` and `daily/overview` routes and
  the "All tools" doorway. Everything GaGa can do is reachable from the one
  Today screen, and chat-to-action deep links are unchanged.
- **Brighter, fresher light theme.** The light background moves to a mint-white
  `#F9FDFB` with lifted surface containers (`#EAF4EE` at the highest tier), and
  the primary green is now the more vivid `#077A48`. The dark theme is retuned
  to match. Every semantic text pair still clears WCAG AA (≥ 4.5:1); the light
  scheme's minimum pair is 4.73:1 and the dark scheme's is 4.56:1.
- The XML `gaga_green` brand colour is reconciled with the Compose primary so
  legacy views and Compose screens agree.

### Added
- **GaGa message chime.** The in-app message tone is now GaGa's own bundled
  `res/raw/gaga_message.ogg` instead of the device's generic notification sound,
  so the brand is recognisable and consistent across phones. It still respects
  the "Message sounds" preference, Silent/Vibrate mode and Do Not Disturb, and
  falls back to the system tone only if the resource is unavailable.

### Fixed
- Removed the last references to the retired workspace surface from the Today
  UI tests, replacing them with coverage that asserts Today is the single
  consolidated screen and that quick actions route directly.

## [2.8.23] — versionCode 78

Wallet improvements branch build. No user-facing changelog was recorded for this
increment; the version is listed here so the changelog no longer skips releases.

## [2.8.22] — versionCode 77

Wallet notifications v3. See the review report for the full change set.

## [2.8.21] — versionCode 76

Wallet redesign.

## [2.8.20] — versionCode 75

Private release source baseline.

## [2.8.19] — versionCode 74

Integration audit build.

## [2.8.18] — versionCode 73

Global candidate build.

## [2.8.17] — versionCode 72

**Media sending pass.** Photos, videos, voice notes and documents now carry the
sender's identity, land at a sane object path, and are accepted by storage at
the sizes the app advertises. Chat media is also genuinely private for the
first time.

### Fixed
- **Videos between 50 MB and 100 MB could not be sent.** The client advertises
  `MAX_VIDEO_UPLOAD_BYTES = 100 MB` and `MAX_DOCUMENT_UPLOAD_BYTES = 50 MB`,
  but every storage bucket was created with only `(id, name, public)`, so
  Supabase applied its project-level 50 MB default. The upload ran to 100%,
  then failed with a bare `Payload too large` and the bubble stuck on
  "Failed". Buckets now carry an explicit `file_size_limit` that matches the
  client constants, plus an `allowed_mime_types` allow-list so an unsupported
  file fails fast with a readable reason instead of after a full upload.
- **Object paths were malformed for most media.** `MediaRepository` derived
  the storage extension with `mime.substringAfterLast('/')`, which produced
  `jpeg`, `quicktime`, `mpeg`, and — for Office documents — a 60 character
  pseudo-extension, e.g.
  `uid/upload.openxmlformats-officedocument.wordprocessingml.document`.
  Downloads then had no usable extension. All extension/mime resolution now
  goes through one shared `MediaFileTypes` table.
- **Media messages had no sender avatar.** Every outgoing message was created
  with `senderAvatar = null` — text, photos, albums, voice notes, contacts,
  locations, polls, live location and forwards — so the recipient's bubble
  fell back to a generic initial even though the sender was known. The avatar
  is now read from the signed-in user's cached profile row and stamped on
  every outgoing message.
- **Chat media was world-readable.** `gaga_media_public_read` granted
  `SELECT` on `chat-media` and `voice-messages` to `public`, and the
  membership policy added later (`gaga_objects_chat_read`) never dropped it.
  Postgres OR's permissive policies, so the membership check was dead code:
  anyone with the path could read any chat photo, video or voice note. The
  blanket policy is now scoped to the genuinely public buckets, and
  `chat-media` / `voice-messages` are `public = false`, matching what
  `MediaUrlResolver` already assumed.
- **Storage errors were unreadable.** HTTP 413 and 415 now map to
  "That file is too large to send…" and "That file type can't be sent yet…"
  instead of the generic "Something was wrong with the request."

### Added
- `core/common/.../util/MediaFileTypes.kt` — one MIME ↔ extension table
  (images, video, audio, Office, OpenDocument, archives) with a sanitiser that
  guarantees a 1–8 character alphanumeric extension.
- 20 unit tests in `MediaFileTypesTest` covering every alias that used to
  break, hostile vendor MIME types, and the length/character invariants.

### Changed
- `ChatViewModel` no longer carries a private copy of the MIME guess and
  extension logic; both delegate to `MediaFileTypes`.

### Deploy note
`supabase/migrations/20261018000000_media_upload_limits_and_privacy.sql` must
be applied (`supabase db push`) for the size limits and the privacy fix to take
effect. The client-side fixes ship with the APK.

### Release signing
`android-native/ci/release-signing-public.json` was pinned to
`dd6b6f16…`, a certificate that no build has ever carried: all four
`GAGA_RELEASE_*` Actions secrets are empty, so CI has never produced a signed
artifact. The pin now records the certificate that actually signs the shipped
APK/AAB since 2.8.15 — `a51b9841…` (alias `gaga`, RSA 3072, valid to 2054) —
so the signature gate in `hosting/prepare_android_release.py` and the signed
candidate workflows verify against reality instead of a phantom identity.

## [2.8.16] — versionCode 71

Chatroom frontend pass: calling is now reachable on every phone, and the
message list reads like a conversation instead of a stack of cards.

### Fixed
- **Voice and video calling were hidden on most phones.** The chat header
  gated the two call buttons behind `maxWidth >= 420.dp` (voice) and
  `maxWidth >= 500.dp` (video), so on the 360–412dp widths that make up the
  bulk of the install base both buttons disappeared and calling was only
  reachable from the overflow menu. Both actions are now always present in
  1:1 conversations. Only an extreme accessibility font scale (>1.60) folds
  video into the overflow menu, and voice calling never leaves the header.
- **Chat toolbar could collapse.** The header is now pinned to a 56dp floor
  and the identity avatar is 38dp, so the peer is recognisable without
  eating the title width.

### Added
- **Sender avatars on incoming messages.** 1:1 and group chats now show the
  sender's avatar beside the bubble, resolved from the message's
  denormalised `sender_avatar`, then the conversation member row, then the
  1:1 peer. Historical senders who have left a group still render.
- **Consecutive-message grouping.** Messages from one sender within five
  minutes on the same calendar day render as one visual run: the avatar
  appears once on the newest row and the rows sit 1dp apart instead of
  being separate cards. A day boundary always breaks a run so a date
  separator never lands inside a group.
- **Voice-note playback speed.** 1x / 1.5x / 2x, applied through
  `MediaPlayer.PlaybackParams` and re-applied on every prepare and resume so
  a paused-then-resumed clip keeps the chosen rate. The chip only appears
  once the clip is playable, so it never advertises a rate for a message
  that is still download-gated.

### Changed
- Call-event cards are more compact (40dp min height, 26dp icon box) so a
  missed-call row no longer dominates the thread.
- Composer tightened: attach button 48→44dp, text field min height 48→44dp
  with a 20dp corner radius, send/mic 48→44dp. Visual size shrinks; Compose
  still enforces the 48dp touch target.

### Verified
- Participant identity was already correct: `ChatViewModel.otherUserFlow`
  resolves the peer via `Conversation.otherMember(currentUserId)` and then
  `userRepository.observeUser(id)`, so each account sees the other
  participant's profile and never its own. `openProfile` navigates with
  `state.otherUserId`.
- Calling was already wired end-to-end (LiveKit + `create-call` /
  `livekit-token` edge functions), and a failed call surfaces a
  "Call unavailable" error state with retry rather than a silent no-op.

## [2.8.15] — versionCode 70

**Final release build.** Version bump so the audited fixes ship as a new,
Play-acceptable upload (Play rejects a re-used `versionCode`). No behavioural
changes beyond the 2.8.14 audit fixes listed below.

### Changed
- `versionCode` 69 → 70, `versionName` "2.8.14" → "2.8.15".

## [2.8.14] — Global publishing audit

**Play/Firebase/website readiness.** Verified the signed 2.8.14 artifacts and the
live Firebase project, then fixed the repository drifts that would have broken a
clean production deploy. Full report: `docs/GLOBAL_PUBLISH_AUDIT_2.8.14.md`.

### Fixed
- **App Links drift.** `hosting/public/.well-known/assetlinks.json` was missing
  the new upload-key SHA-256 (`74:9D:24:75:…:03:B2`); the repo now matches the
  live 12-fingerprint set.
- **Google Sign-In config drift.** `ci/backend-public.json` was missing the
  fourth certificate-specific Android OAuth client
  (`545448312835-o7his2evlshkhvv00pqsj1e9ml5i5aa8…`); `verify_firebase_release_config.py`
  now expects four clients.
- **Unused advertising ID.** Removed `firebase-analytics-ktx`, which no code
  used but which auto-merged `com.google.android.gms.permission.AD_ID` and
  started background analytics collection. Crashlytics is unaffected.
- **Missing Play account-deletion page.** `/delete-account` now exists
  (via PR #143) so the app meets Google Play's account-deletion requirement.

### Verified
- APK `988b9591…6d17` and AAB `daa5e764…4295` match the release report; APK is
  v2+v3 signed, AAB re-hashed across all 723 manifest entries with zero
  mismatches; both use the same RSA-3072 upload certificate.
- Firebase Android app holds eight certificates (four SHA-1 / four SHA-256),
  including the new upload key.

## [2.8.14] — versionCode 69

**Release-readiness line (2.8.0 → 2.8.14).** Rebuilt the native client to the 2.8
redesign and hardened it for release. Full verification records live in
`docs/QUALIFICATION_2.8.14.md`, `android-native/docs/RELEASE_2.8.14_AUDIT.md`,
`docs/PRODUCTION_REVIEW_2.8.4_20261015.md` and `docs/GAGA-2.8-REDESIGN.md`.

### Changed
- **2.8 redesign (2.8.0).** Green light/dark palette, clearer typography, rounded
  cards, filled search, icon tiles and consistent headers/navigation across the
  shared native UI.
- **GaGa Today (2.8.1).** Greeting/date hero with a clear dashboard hierarchy.
- **Notifications.** Unread hero, long-press selection, confirmed server
  dismissal and older-page loading.
- **Location confirmation.** Pin summary with accuracy/age and an explicit map
  preview before sending; separate Send action.
- **Chats home.** Conversation list with All / Unread / Pinned / Groups filters.

### Fixed
- **Firebase/FCM credentials (2.8.14).** Rotated the six matching Edge Function
  secrets to a valid `oumagachat` service-account credential; the `send-fcm-push`
  configuration dry run and the `firebase-token` custom-token exchange now pass.
- **Settings wiring (2.7.1+).** Privacy and consumer toggles write through to the
  server-side policy instead of only persisting locally.
- **Chats list row.** Removed a no-op spacer that left the title and message
  preview touching.
- **GaGa Today quick actions.** The quick-action strip now wraps responsively so
  "Shared lists" and every other action stay fully visible and tappable at 320dp
  and large text, instead of clipping the last item off the edge.
- **Profile header.** A long display name now claims the full width and the
  verified/premium badges wrap to their own centred line, so the identity is no
  longer truncated against the badges.

## [2.7.2] — versionCode 47

**Final polish & hardening release.** A full-app audit (code, manifest,
resources, CI, tests, lint) followed by a set of low-risk correctness and
cleanliness fixes. No user-facing behaviour is intentionally changed; the goal
is a clean, warning-free, reproducible build of the whole 25-module project.

### Fixed
- **Debug variant now resolves its Firebase client.** `ci/prepare.py` only
  emitted a `gagachat.app` client in `google-services.json`, so any
  `:app` task on the `debug` build type (which uses the `.debug` application-id
  suffix) failed with *"No matching client found for package name
  'gagachat.app.debug'"*. The generator now emits both the release and debug
  clients, so `assembleDebug`, `testDebugUnitTest` and `lintDebug` all run.

### Changed
- **Lint cleanup (0 errors, warnings reduced).** Removed four unused colour
  resources (`gaga_green_dark`, `gaga_teal`, `black`, `ic_launcher_background`),
  two redundant `SDK_INT` guards that can never be false at `minSdk 26`
  (`NotificationChannels`, `ValidatedCallPushWorker`), and an obsolete
  `tools:targetApi="m"` annotation in `themes.xml`.
- **Deep-link `<data>` tags split** into single-attribute elements for the
  custom `gagachat://` scheme (semantically identical; silences
  `IntentFilterUniqueDataAttributes`).
- **App Bundle language splits disabled** (`bundle { language { enableSplit =
  false } }`) so the runtime language picker keeps every language in the base
  APK (silences `AppBundleLocaleChanges`).

## [2.7.1] — versionCode 46

**Settings Center functional-wiring release (Master Spec §8).** The Settings
Center previously persisted all 100+ controls to DataStore but nothing in the app
ever read them back — every switch was cosmetic. This release closes the loop
end-to-end for the P0 privacy and consumer keys by following the mandated
pipeline: **Preference → Storage → Functional Consumer → Backend Enforcement →
Test**.

### Added
- **`SettingsCenterPreferences`** — a typed facade over the generic
  `ExpandedSettingsPreferences` store that exposes each wired setting as a
  strongly-typed `Flow<Boolean>` and routes privacy toggles through the
  authoritative `AccountPrivacy` bridge (`gaga_get_privacy` / `gaga_save_privacy`
  RPCs). A `seedDiscoveryFromServer()` routine mirrors the server's privacy policy
  into the local store on Settings Center open, so the UI always reflects the
  value the backend actually enforces.
- **`SettingsToggleStore`** and **`AccountPrivacyController`** seams so consumers
  can be unit-tested without Android `DataStore`, with Hilt `@Binds` wiring the
  existing singleton implementations.

### Fixed
- **Privacy toggles are now enforced, not just stored (Backend Enforcement).**
  `people.searchable.username/phone/email`, `chats.typingIndicator` and
  `ai.priorityRecommendations` now write through to the server-side
  `user_settings.privacy_settings` JSONB (`discover_id`, `discover_phone`,
  `discover_email`, `typing_indicator`, `recommendations`), which the
  `gaga_profiles` discovery projection and RLS policies read. Turning a toggle off
  now actually removes the field from search/discovery server-side.
- **"Upload media on Wi-Fi only" and "Data saver" now gate uploads.** The durable
  media-upload queue (`MediaRepository.drainQueue`) consults `NetworkMonitor` and
  leaves every row queued when the active network is metered and either policy is
  on — so no cellular data is spent, and WorkManager retries once back on Wi-Fi.
- **"Enter to send" is honoured.** `MessageComposer` now switches the keyboard
  IME action between *Send* and *New line* based on `chats.enterToSend`.
- **"Link previews" and "Typing indicator" are honoured.** `ChatViewModel` skips
  link-preview fetches and typing broadcasts when the corresponding toggles are
  off.

### Tests
- Added `SettingsCenterPreferencesTest` (6 cases: default parity, local+server
  writes, server enforcement, seeding, failure tolerance, deferral truth table)
  and `MediaUploadNetworkPolicyTest` (metered deferral vs. unmetered drain).
  Full unit suite: **82 tests, 0 failures** across `core:model`, `core:network`,
  `core:data`, `feature:calls` and `feature:chat`.

## [2.7.0] — versionCode 45

**Friends, Calls & GaGa Today correctness release.** Applies the product
specification's P0 tracker items on top of the 2.6.0 rebuild: the friend-request
lifecycle is now atomic and consistent across both accounts, the call-state
heartbeat no longer drops a connected/reconnecting call, and GaGa Today surfaces
backend failures as errors instead of masking them as empty data.

### Fixed
- **Friend request lifecycle (FR-02..FR-06, FR-08).** Accept/decline/cancel now
  go through three new atomic, `security definer` RPCs
  (`gaga_accept_friend_request`, `gaga_decline_friend_request`,
  `gaga_cancel_friend_request`) that validate the caller, honour blocks, are
  idempotent on replay, and insert **both** friendship edges in one transaction —
  so two separate accounts always see a consistent request/friendship state
  without manual intervention. When the RPCs are absent (older backend) the
  client transparently falls back to the legacy REST path.
- **Decline status mismatch.** The legacy fallback previously wrote `"declined"`,
  which the backend guard rejected; it now writes the canonical `"rejected"`.
- **Request-status mapping.** `"rejected"` now maps to `DECLINED` (and
  `"canceled"` to `CANCELLED`) instead of silently falling through to `PENDING`.
- **Call state heartbeat (CALL-08).** `markCallConnected` now accepts the
  `accepted`/`connected`/`reconnecting` states as well as
  `calling`/`ringing`/`connecting`, mirroring the server-side `gaga_touch_call`
  guard, so a reconnecting call is no longer torn down by its own heartbeat.
- **GaGa Today error surfacing (§6).** A split-bills backend failure now renders
  an explicit error card with Retry (and a Today home tile) instead of being
  displayed as an empty "No split bills yet" state.

### Added
- `supabase/migrations/20261014000000_friend_request_lifecycle_rpcs.sql` — the
  atomic friend-request lifecycle RPCs (idempotent, block-aware, both-edge
  insert), for CI/operator application.
- `RpcAvailability` — detects a missing PostgREST function (PGRST202) so the
  client degrades gracefully on backends that predate the new RPCs.
- Unit tests: `FriendRequestLifecycleContractTest` (6), `FriendRequestLifecycleTest`
  (9) plus an updated `CallHistoryContractTest`.

### Build
- versionCode **45** · versionName **2.7.0** · `applicationId` `gagachat.app`
- minSdk 26 · targetSdk 35 · compileSdk 35 · ABIs `arm64-v8a`, `armeabi-v7a`
- Signed release APK (v2 + v3) and AAB produced; full unit suite green.

## [2.6.0] — versionCode 44

**Consolidated rebuild.** Every improvement from the 2.4.0 consolidation and the
2.5.0 startup/onboarding wave is rebuilt together into a single, canonical 2.6.0
artifact, with the codebase modernised (no deprecated Compose Material icons).

### Changed
- **Rebuilt with the full public backend configuration.** `ci/prepare.py`
  regenerates `app/google-services.json` from `ci/backend-public.json` so the
  Firebase project (`oumagachat`, sender `545448312835`) is wired exactly as in
  the Firebase console, and `local.properties` carries the Supabase URL/key.
- **Compose Material icon modernisation.** All 29 uses of deprecated
  `Icons.Filled.*` / `Icons.Default.*` icons were migrated to their
  `Icons.AutoMirrored.Filled.*` equivalents across 14 files (chat, home, profile,
  settings, wallet, groups, dailylife, onboarding, auth). This restores correct
  RTL mirroring and removes every Compose icon deprecation warning.

### Carried forward
- 2.5.0 startup & onboarding funnel (Welcome → Introduction → Sign up/Log in →
  Verification → Profile → Privacy → Permissions → Welcome to GaGa!).
- 2.4.0 Settings Center V2.0, chat-to-action drafts, call-screen upgrade,
  profile cover video, chatroom sprints A/B/C.
- 2.3.0 GaGa Circles, GaGa Safe, Language Bridge, Lite Mode.

### Build
- versionCode **44** · versionName **2.6.0** · `applicationId` `gagachat.app`
- minSdk 26 · targetSdk 35 · compileSdk 35 · ABIs `arm64-v8a`, `armeabi-v7a`
- Signed release APK (v2 + v3) and AAB produced; full unit suite green.

## [2.4.0] — versionCode 42

**Consolidation release.** Every improvement branch is merged into `main`; this
is the single, canonical 2.4.0 build. It carries the Settings Center, the
chat-to-action drafts, the profile cover video and the real call-screen upgrade
on top of the 2.3.0 Circles / Safe / Lite Mode / Language Bridge wave.

### Added
- **Settings Center V2.0.** The settings surface expands to **30 searchable
  categories**, each with a real destination or an honest, clearly-labelled
  state, replacing the previous flat list.
- **Chat-to-action drafts (GaGa Today).** Long-press a message to turn it into a
  task, reminder, event or expense; the editor opens pre-filled and stores
  **exactly once** behind an "Add to GaGa Today?" confirmation. Dismissing the
  dialog creates nothing.
- **Profile cover video.** A looping cover clip on the profile, using the same
  compression / upload pipeline as avatars.
- **Call-screen upgrade.** Real LiveKit media controls, an audio-device picker,
  picture-in-picture, on-screen diagnostics and actionable 403 messaging.
- **Backend call-lifecycle RPCs** and a reproducible `send-fcm-push` edge
  function, so call admission and push delivery are server-authoritative.

### Changed
- Chatroom **Sprint A / B / C**: accurate delivery receipts and call-event
  statuses, per-type upload caps (image 25 MB · video 100 MB · audio 25 MB ·
  document 50 MB) and save-to-device for documents.
- Media render states are unified so overlapping video / media lifecycle labels
  no longer clash.

### Fixed
- Profile cover compression build (missing `ByteArrayOutputStream` import).
- Chat Translate action icon (`Icons.Filled.Language`) so the action compiles.
- Call-screen unit-test regression; the Supabase publishable key is wired.

## [2.3.0] — versionCode 41

Consolidates every improvement on top of 2.2.1 and adds the next wave of
signature features, all wired to the live backend.

### Added
- **GaGa Circles.** Groups carry a **circle type** — General, Family, Friends,
  Class, Work, Business — that decides which structured tools are surfaced
  around the _same_ secure group chat. The transport is never forked; a circle
  only changes the tools around the conversation. Circle picker on create / edit,
  a circle badge in the groups list, and a new `circle_type` column with
  circle-aware create / update RPCs.
- **GaGa Safe.** Trusted contacts with priority ordering, a timed **safe
  check-in** with a background worker that fires the due alert, **safe arrival**
  and **SOS** resolution with owner-only escalation, and a "GaGa Safe" card on
  the Today / Daily Life screen.
- **Language Bridge (Translate).** Long-press any message → **Translate**, powered
  by a new `translate-message` edge function: 16 target languages, auto source
  detection, a clear cloud-processing disclosure and a graceful "not configured"
  state.
- **Lite Mode.** One switch that reduces real network use — auto-download of
  media is disabled and heavy sync is deferred while it is on.

### Fixed
- Group create / update falls back to the original RPC signature when the live
  project has not yet applied the circles migration, so **group creation keeps
  working everywhere**.
- Cancellation-safe repository calls and the `mark_chat_read` migration folded in.

## [2.2.1] — versionCode 39

Split-bill and location Smart Actions.

### Added
- **Shared split bills.** Detect a split bill in chat, create it from a dedicated
  dialog, and track it in GaGa Today; shares are bounded before aggregation and
  the detected currency is carried through.
- **Location actions.** Detect and map locations locally, then surface them as
  chat actions.

## [2.2.0] — versionCode 38

Smart Actions and a richer Today dashboard.

### Added
- **Smart Actions.** Chat messages are analysed locally for tasks, reminders,
  events and expenses, and offered as one-tap actions.
- **Richer GaGa Today dashboard** with the new event and action surfaces.

## [2.1.0] — versionCode 37

### Added
- **GaGa Today + Action Messages MVP.** The first cut of turning a chat message
  into a structured Today item, with server-confirmed storage.

## [2.0.28] – [2.0.34]

Reliability wave between the LiveKit migration and the Today features.

### Fixed
- **LiveKit call delivery, sounds and connection timeouts** (2.0.28): reliable
  ringing, looping ringtone / ringback and a bounded connection timeout.
- **Account privacy enforcement** (2.0.29): per-recipient message policy
  (EVERYONE / FRIENDS / REQUESTS) and blocking, enforced server-side.
- **LiveKit media controls and photo review** (2.0.30).
- **Native Daily Life** (2.0.31): bookkeeping, reminders and shared shopping.
- **Daily-life screens, navigation and server-confirmed feedback** (2.0.32).
- **LiveKit room lifecycle isolation** and bounded media controls (2.0.33).
- **Backend hardening and chatroom reliability** (2.0.34): call-history sync
  failures propagate so refresh can show retry feedback, device-local
  call-history removal persists across refresh without deleting peer records,
  and unacknowledged record edits are rejected with clear busy / error feedback.

## [2.0.27] — versionCode 29

Final chat build: reliable messaging, complete media handling and a working
LiveKit call invitation / ringing flow. The **missing calling sound (the release
blocker) is fixed.**

### Fixed
- **In-app call sounds.** The app previously relied on the notification-channel
  sound, which only fires once, does not play while the app is foregrounded, and
  did not exist at all for outgoing calls. A new `CallSoundPlayer` plays a
  **looping incoming ringtone** and an **outgoing ringback tone** for the whole
  ring, respecting system volume, silent / vibrate-only / Do-Not-Disturb and
  transient audio focus, and stopping exactly once on every terminal path
  (accept, reject, cancel, timeout, connect, end, ViewModel clear).
- **Call history is actionable.** Tapping a call card in a chat now calls the
  peer back (audio or video).
- **Photo attachments show their size and kind** behind the "Tap to load"
  prompt, matching the video bubble.

### Added
- Bundled ring assets `res/raw/gaga_ringtone.wav` and `res/raw/gaga_ringback.wav`.
- **Call sounds** and **Call vibration** toggles under Settings → Notifications.

## [2.0.26] — versionCode 28

Calling stack replaced: **ZEGOCLOUD Call Kit is removed and LiveKit (WebRTC SFU)
takes over audio and video calls.** Signalling is now our own Supabase Realtime
broadcast channel, and call access tokens are minted server-side, so no calling
credential ships inside the APK.

### Changed
- **Media transport is now LiveKit** (`io.livekit:livekit-android:2.29.0`). The
  ZEGOCLOUD Call Kit / ZIM / Express dependency, its Maven repository
  (`maven.zego.im`), its forced MMKV pin and its ProGuard keeps are all gone.
- **Call signalling is ours.** LiveKit is a pure SFU with no notion of "ringing",
  so the invite / ring / accept / reject / busy / hang-up handshake now travels
  over Supabase Realtime broadcast on two topics: `call:user:<userId>` (a
  personal invite inbox, joined for the life of the session) and `call:<callId>`
  (per-call room, joined by both parties).
- **Authorisation is server-side.** The new `livekit-token` Supabase Edge
  Function authenticates the caller, verifies they are a participant of a live
  call, and mints a short-lived room-scoped LiveKit JWT. The **LiveKit API secret
  never ships in the APK** — the client only ever holds a token it cannot reuse
  for another room or after it expires. `zego-token` is deleted.
- **The app now owns its FCM entry point.** ZEGOCLOUD's Call Kit shipped the
  `FirebaseMessagingService` and forwarded ordinary pushes through a private
  broadcast action. That is replaced by `GagaFirebaseMessagingService` plus a
  testable `PushHandler`; `GagaPushReceiver` and the
  `com.zegocloud.zegouikit.call.fcm` intent filter are removed.
- **In-call UI is our own.** The old screen only *launched* a prebuilt call UI.
  The call surface now renders the remote video, the local camera preview, peer
  identity, live duration and mute / speaker / camera-flip / hang-up controls
  directly on LiveKit's `SurfaceViewRenderer`.
- **Talk time is measured from answer, not from dialling.** The duration timer
  starts only once a remote participant is actually in the room, so ring time is
  no longer billed as talk time (this is what produced the misleading
  "Voice call · 0m 0s" history rows).
- **A caller who leaves no longer strands the other side** in a dead room: a
  remote participant disappearing ends the call after a short grace period.
- **Deep links now route to calls properly.** `gagachat://call/<conversationId>
  ?callId=<id>&video=<bool>` opens the *incoming* call surface; the pending deep
  link is observed as state, so a warm-start notification tap and a live
  foreground invite both route (previously it was read once at composition).
  A call link can still never originate an outgoing call.

### Added
- `LiveKitCallManager` — the single wrapper around the LiveKit SDK (room
  lifecycle, track publication, renderers, audio routing, peer state).
- `CallSignalingCoordinator` — the Realtime invite/ring/accept/reject/hang-up
  layer that replaces ZIM.
- `supabase/functions/livekit-token/index.ts` — token minting plus the best-effort
  data-only incoming-call push that wakes a backgrounded device.
- Incoming-call route (`call/incoming?...`) with its own ringing surface, and a
  `livekit-token` section in `supabase/BACKEND_SETUP.md`.

### Removed
- ZEGOCLOUD Call Kit, ZIM, Express, MMKV, `maven.zego.im`, `ZegoCallManager`,
  `zego-token`, and every ZEGO-specific ProGuard rule and licence line.
- The leftover `app_id` (ZEGO AppID) field on `CreateCallResponse`; the call
  record is now fully described by `call_id`, `room_id`, `status`, `caller_id`,
  `callee_id` and `call_type`.

## [2.0.25] — versionCode 27

Release-readiness completion: the final §11 gaps (support, appearance, about)
are closed and the §13 acceptance record is added. No behavioural changes to
messaging, calling, auth or sync.

### Added
- **Help & Support screen.** The Settings "Help" row previously opened About, so
  there was no real support surface. There is now a dedicated screen with an
  expandable FAQ (ringing, stuck messages, media, adding people, storage,
  privacy, account deletion), a one-tap **Contact support** email action, and
  shortcuts to App permissions and About.
- **Chat wallpaper in Appearance.** The wallpaper (previously reachable only from
  the in-chat menu) is now a "CHAT WALLPAPER" section in Appearance with colour
  swatches, wired through `SettingsViewModel`.
- **About screen completeness** — Rate GaGa Chat (Play Store), Contact support,
  an Open-source licences dialog, and a tappable **Copy version info** row.
- **`docs/RELEASE_ACCEPTANCE.md`** — the §13 final release acceptance checklist
  covering all 13 specification sections, with per-item status and evidence.

### Changed
- **Theme options now describe themselves** (System default / Light / Dark) with
  a short explanation of each.
- **Settings "Help" row** renamed to "Help & Support" and routed to the new
  screen; the **Me → Help & Support** row now also opens it (was About).
- Removed dead `onOpenWallet`/`onOpenMyQr` parameters from the settings hub.

## [2.0.24] — versionCode 26

Release-readiness pass: navigation consolidation, a complete settings tree, a
state-aware permissions screen, and visual polish. No behavioural regressions to
messaging, calling or auth — this release is about making every visible control
reliable and honest.

### Changed
- **Navigation consolidated to four tabs: Chats · People · Calls · Me.** The
  standalone "More" screen is removed from navigation (its route is no longer
  registered), and the bottom bar no longer treats it as a top-level tab. The
  profile tab is now labelled **Me** and *is* the account hub.
- **"Me" hub trimmed to essentials** — My QR Code, Saved Messages, Settings and
  Support (Help & Support, About GaGa). Duplicated settings rows and the Wallet
  entry were removed from Me; the full preference tree lives in Settings.
- **Settings regrouped** into Account · Privacy · Security · Notifications &
  Sounds · Data & Storage · Appearance · Language & Accessibility · Permissions ·
  Help & About. Sign out / Delete account stay red at the bottom.
- **Privacy/Security de-duplicated.** Blocked users now lives only under Privacy;
  Security is limited to device/app protection (App lock). Subtitles were made
  accurate to the features that actually exist.

### Added
- **State-aware App permissions screen.** Each permission shows a plain-text
  state — *Allowed*, *Not allowed*, *Selected photos only* (Android 14+ partial
  media access) or *Managed by Android* (notifications pre-Android 13) — with an
  icon, so status is never conveyed by colour alone. States refresh on resume.
- **Background reliability troubleshooting row**, separate from the permission
  list, explaining battery-optimisation settings and that ringing cannot be
  guaranteed while the app is force-stopped.
- **Open app settings** action for permanently-denied permissions.

### Changed (visual)
- Compact list rows (56dp min height, 8dp vertical padding) while keeping an
  accessible ≥48dp touch target; subtitles use a medium weight for stronger
  legibility.
- One GaGa brand green (#00C300) for all non-destructive leading icons; red is
  reserved for destructive actions.

## [2.0.16] — versionCode 18

### Fixed
- **Account deletion now works.** The client called the Supabase RPC
  `delete_my_account`, which does not exist on the live database, so every
  "Delete account" attempt failed with HTTP 404 (`PGRST202`). The call now
  targets the real function `delete_own_account`, which the server scopes to
  `auth.uid()` (verified live: returns `204` and removes the caller's row).
  This also satisfies the Play Store account-deletion requirement.

### Verified (live backend, end-to-end)
- **Auth:** email/password sign-up and login return valid GoTrue JWTs; the
  `on_auth_user_created` trigger auto-provisions the `users` profile row.
- **REST:** all 16 tables reachable; every column referenced by the client
  exists on the live schema.
- **Writes / RLS:** `user_devices`, `presence`, `friend_requests`,
  `friendships`, `blocked_users`, `groups`, `group_members`, `wallets`,
  `typing`, profile updates, and Storage avatar uploads all succeed under RLS.
- **Edge Functions:** `create-call` returns `{call_id, room_id, app_id:
  372536818, status:"ringing"}`; `zego-token` returns a real ZIM token
  (`appID 372536818`) for both dashed and dash-less user ids.
- **Storage:** bucket `chat-media` upload / list / public-read all pass.
- **Realtime:** WebSocket join succeeds; a live `postgres_changes` INSERT is
  received; the `broadcast` channel delivers an `offer` payload between two
  clients (WebRTC signalling path).

### Changed
- Version bumped to `2.0.16` (`versionCode 18`).
- Release build keeps R8/resource-shrinking **disabled** deliberately so the
  reflection-heavy stack (Hilt, Ktor, kotlinx-serialization, ZEGOCLOUD Call
  Kit) is never stripped — guaranteeing a working, publishable artifact.

## [2.0.15] — versionCode 17

### Fixed
- **Launch crash ("GaGa has stopped") resolved.** The Crashlytics SDK was on
  the runtime classpath but the Crashlytics Gradle plugin was never applied,
  so `FirebaseInitProvider` threw
  `IllegalStateException("The Crashlytics build ID is missing…")` during
  process start, before any UI appeared. The plugin
  (`com.google.firebase.crashlytics` 3.0.2) is now applied whenever
  `google-services.json` is present.
- **32-bit ARM launch crash prevented.** ZEGOCLOUD's Call Kit pulls in
  `com.tencent:mmkv:2.2.2`, which ships no `armeabi-v7a` native library; the
  auto-run `PrebuiltCallInitializer` then threw `UnsatisfiedLinkError`. MMKV
  is pinned to `1.3.17` (last release with `armeabi-v7a`, identical API
  surface).
- Added an early `CrashReportingInitializer` that installs the crash reporter
  before any other `ContentProvider` runs, so residual failures are captured to
  a retrievable file.

## [2.0.12] – [2.0.14]

- Attachment pipeline improvements (durable upload queue, optimistic send,
  idempotent `local_id`), chat read receipts, typing indicators, and general
  stability work.
