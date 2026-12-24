# Settings Truth

> Status: enforced in code and CI as of the `feat/p0-settings-truth-wallet-hardening` branch.
> Backlog items: `SET-01`, `SET-02` in `docs/GAGA_ANDROID_ZIP_REVIEW_BACKLOG_2026-12-04.md`; GitHub issue #205.

## The problem this solves

A settings screen is the easiest place in an app to lie to a user. A row appears,
it flips, it shows a toast, and nothing downstream ever reads the value. The user
believes they turned something on; the product does nothing. Over time the
Settings Center accumulated more than a hundred persisted keys, and only a
handful had a real consumer. Several "actions" (back up now, retry
synchronisation, clear search history) were wired to a preference write and a
success message, which is worse than a dead toggle because it claims work
happened.

Settings Truth is the rule that a control may only be interactive if a value it
writes is actually read by production code, and that a control with no consumer
must say so plainly instead of pretending.

## The five layers

Every setting must satisfy all five. A setting that skips one is a bug, not a
nice-to-have.

| Layer | Requirement | Where it lives |
| --- | --- | --- |
| 1. Preference | The key is declared with a typed accessor and a documented default | `core/data/.../preferences/` |
| 2. Storage | The value persists (DataStore, or server-side for account-scoped settings) | `SettingsPreferences`, `SettingsCenterPreferences`, `ExpandedSettingsPreferences` |
| 3. Functional consumer | Some non-settings production code reads the value and changes behaviour | repositories, view models, workers, SQL |
| 4. Backend enforcement | If the setting is a privacy or safety claim, the server enforces it, not just the client | `supabase/migrations`, Edge Functions |
| 5. Test | The behaviour is covered, so a future refactor cannot silently orphan the key | unit tests, CI guard |

## The registry

`android-native/core/data/src/main/kotlin/app/gagachat/core/data/preferences/SettingsEffects.kt`
is the single source of truth. Each entry declares a key, a status, and the
consumer that makes it real:

```kotlin
SettingsEffect(
    key = "chats.enterToSend",
    status = SettingsStatus.LIVE,
    consumer = "ChatViewModel.enterToSend",
),
```

`LIVE` means a production consumer exists today. `PLANNED` means the key is
stored but nothing reads it, so the UI must not offer it as a working control.

The registry is deliberately plain Kotlin data so that a Python guard can parse
it without a Kotlin compiler. That keeps the check cheap enough to run on every
push, including on machines and CI images that have no Android SDK.

## The three enforcement points

Truth is enforced in three independent places. Any one of them alone would be
bypassable; together they fail closed.

**UI.** `ToggleRow` and `ChoiceRow` in `SettingsCenterComponents.kt` take an
optional `key`. When a key is supplied and it is not `LIVE`, the row renders as
`ComingSoonRow` instead: a non-interactive row with a "Soon" chip and a short
explanation. The switch never appears, so the user cannot flip it.

**ViewModel.** `SettingsCenterViewModel.setToggle` and `setChoice` reject writes
for non-live keys and surface "This setting is planned and is not active yet."
This is defence in depth: even if a future screen forgets to pass `key`, or a
deep link calls the view model directly, nothing is persisted.

**CI.** The guard runs on every push and pull request. `verify_release_privacy.py`
is the source scan that `.github/workflows/release-privacy.yml` already invokes,
so it now calls `check_settings_truth.validate()` and fails the job on any
problem. `ci/test_settings_truth.py` (8 cases) is run by the workflow's unittest
step. Wiring it into the existing scan rather than adding a new workflow step
means the guard cannot be skipped by a job-level path filter.

`android-native/ci/check_settings_truth.py` fails the build when:

- a row is wired to a key that is not in the registry;
- a user-driven toggle or choice is wired without `key = "<key>"`, which would
  let a planned control stay interactive;
- a `LIVE` entry names a consumer that does not appear anywhere in the
  production source tree outside the settings UI (the registry file itself is
  excluded, so an entry cannot satisfy its own check);
- an `ActionRow` fakes work by only clearing a preference;
- the UI or view model stops calling `SettingsEffects.isLive(key)`.

## Actions versus preferences

Not every write is a preference. "Stop location sharing now" writes a literal
`false` to `safe.sharingActive` and is a one-shot command, not a stored choice.
The guard distinguishes the two by the callback argument: a user-driven control
forwards the new value (`it`) and must be gated behind `key =`, while an action
that writes a constant is allowed to stay interactive. Both forms must still be
registered, so an unknown key can never slip through as an "action".

## How to add a setting

1. Add the key to the appropriate preferences facade with a default and a KDoc
   line describing the intended behaviour.
2. Write the consumer first. If you cannot point at the line of production code
   that reads the value, the setting is not ready.
3. If the setting is a privacy or safety claim, add the server-side enforcement
   in the same change. A client-only privacy toggle is a false promise.
4. Register the key in `SettingsEffects.kt` with the consumer symbol. Use the
   exact symbol name that appears in source, because CI greps for it.
5. Pass `key = "<key>"` at the call site in the Settings Center.
6. Add a test for the behaviour, then run:

```bash
python3 android-native/ci/check_settings_truth.py
cd android-native/ci && python3 -m unittest discover -s . -p 'test_settings_truth.py' -v
```

## How to ship something as "Soon"

Leave the key out of the registry's `LIVE` set. The row will render as
`ComingSoonRow` automatically, the view model will refuse writes, and CI will
stay green. When the consumer lands, flip the status to `LIVE` in the same pull
request that adds the consumer, so the UI becomes interactive only when the
behaviour is real.

## Current inventory

The registry holds 109 keys. Fifteen are `LIVE`:

| Key | Consumer |
| --- | --- |
| `people.confirmRemoveFriend` | `PeopleViewModel.confirmRemoveFriend` -> PeopleScreen / ChatInfoScreen confirmation gating |
| `people.searchable.username` | `AccountPrivacyController.savePrivacy` -> `gaga_save_privacy` |
| `people.searchable.phone` | `AccountPrivacyController.savePrivacy` -> `gaga_save_privacy` |
| `people.searchable.email` | `AccountPrivacyController.savePrivacy` -> `gaga_save_privacy` |
| `chats.typingIndicator` | `MessageRepository.sendTyping` -> `AccountPrivacy.typingIndicator` |
| `chats.enterToSend` | `ChatViewModel.enterToSend` |
| `chats.linkPreviews` | `ChatViewModel.linkPreviewsEnabled` |
| `chats.disappearingDefault` | `SettingsCenterPreferences.setDisappearingDefault` -> `gaga_save_chat_defaults` |
| `calls.bluetooth` | `CallViewModel.observeCallPreferences` -> `LiveKitCallManager.bluetoothBehaviour` |
| `calls.lowDataMode` | `CallViewModel.observeCallPreferences` -> `LiveKitCallManager.lowDataMode` |
| `calls.mirrorSelfView` | `CallViewModel.observeCallPreferences` -> `ActiveCallScreen` |
| `calls.qualityWarnings` | `CallViewModel.observeCallPreferences` -> `ActiveCallScreen.ConnectionQualityPill` |
| `calls.speakerDefault` | `CallViewModel.observeCallPreferences` -> `LiveKitCallManager.defaultSpeakerOn` / `defaultAudioRoute` (Bluetooth) |
| `network.wifiOnlyUploads` | `MediaRepository.shouldDeferMediaUpload` |
| `network.dataSaver` | `MediaRepository.shouldDeferMediaUpload` |

Three controls previously described as live were demoted to `PLANNED` because
there is no complete production consumer: `calls.callWaiting` (second-call busy
signalling and hold/resume are not implemented), `chats.saveToGallery`, and
`ai.priorityRecommendations`. The documentation was
wrong, not the code, and the honest classification is the point of the exercise.

Eight fake action rows that only cleared a preference while showing a success
message were replaced with `ComingSoonRow`: clear search history, delete
AI-generated drafts, retry synchronisation, back up now, preview restore,
delete backup, restore original layout, and call diagnostics.

## What this does not cover

The guard is a source-text check, not a compiler. It cannot prove that a
consumer behaves correctly, only that it exists and is reachable from the
production tree. Behavioural correctness still needs the unit tests named in
layer five, and privacy claims still need the server-side enforcement in layer
four. Physical-device verification of the "Soon" rendering and the App Lock
interaction remains a manual QA step, tracked in the backlog.
