# GaGa Chat 2.11.5 Build 96 — Communications Reliability QA

**Baseline:** `main` at the Build 96 source line  
**Purpose:** record automated regression coverage and the remaining two-device / OEM acceptance checks.  
**Release safety:** this QA work is isolated from `main`. It does not change app versioning, signing, backend configuration, Play Console, Firebase Hosting, or production data.

## Evidence rules

- A source review or passing unit test is not a physical-device pass.
- A GitHub Actions emulator run is not evidence for Bluetooth hardware routing, OEM background restrictions, cellular handoff, or two-account push delivery.
- Record device model, Android version/API level, app build, network type, test account pair, result, and relevant log/recording for every manual case.
- Do not mark a manual case PASS without observing the recipient device and the sender device.

## A. Media upload and message delivery

| ID | Scenario | Procedure | Expected result | Evidence status |
|---|---|---|---|---|
| M01 | Foreground media upload | Send one image, one video, one voice note, and one document on stable Wi-Fi. | One local message per send; progress advances; recipient opens each item; delivery state advances from server evidence. | NOT RUN — physical devices |
| M02 | App backgrounded during upload | Start a large upload, press Home, lock the sender phone, wait for completion. | WorkManager continues or resumes; no permanently stuck “Preparing…” bubble; recipient receives one complete item. | NOT RUN — physical devices |
| M03 | Process death during upload | Start upload, force-stop the sender app while transfer is active, relaunch after connectivity returns. | Durable Room upload row is recovered; same upload ID/object key is reused; no duplicate message or object. | NOT RUN — physical devices |
| M04 | Network interruption | Start upload, disable Wi-Fi/mobile data mid-transfer, wait, then restore connectivity. | Failed attempt remains retryable; attempt/backoff is recorded; upload resumes without user recreating the message. | NOT RUN — physical devices |
| M05 | Wi-Fi to cellular handoff | Start upload on Wi-Fi, switch to mobile data; repeat with Wi-Fi-only/Data Saver enabled. | Allowed network policy is respected; Wi-Fi-only uploads stay queued on metered networks and resume on unmetered Wi-Fi. | NOT RUN — physical devices |
| M06 | Duplicate prevention | Tap Send once; simulate app resume/realtime echo and retry the same pending message. | One logical row per clientMessageId; server conflict handling does not create a second message; one recipient bubble. | AUTOMATED COVERAGE PARTIAL |
| M07 | Delivery recovery | Send while offline, restore network, relaunch app, observe sent/delivered/read transitions on both accounts. | Outbox rehydrates after process death; message arrives once and status is never downgraded by stale realtime events. | AUTOMATED COVERAGE PARTIAL |
| M08 | Album interruption | Send a multi-photo album, interrupt after one photo has uploaded, restore network. | Album remains atomic; recipient never sees a partial album; already-uploaded object URLs are reused. | NOT RUN — physical devices |
| M09 | Retry exhaustion and user retry | Force repeated upload failures until retry budget is exhausted, then use the in-app Retry action after restoring network. | Terminal failure is visible; user retry requeues only failed items; message completes once. | NOT RUN — physical devices |

Automated source coverage already present includes metered-network deferral, album atomicity, concurrent outbox retry serialization, incoming duplicate suppression, and monotonic delivery-state reconciliation. This branch adds a regression test that simulates a transient storage/network failure followed by a successful second drain using the same upload ID.

## B. Audio/video calling and notifications

| ID | Scenario | Procedure | Expected result | Evidence status |
|---|---|---|---|---|
| C01 | Outgoing 1:1 audio | Device A calls B; answer, mute/unmute, speaker/earpiece, hang up. | Correct ringing, connection, controls, call history and one end event. | NOT RUN — two physical devices |
| C02 | Incoming 1:1 audio | Call B while B is foregrounded, backgrounded, and screen-locked. | Incoming call notification and ringtone appear; Accept and Decline both work; no duplicate ringing. | PARTIAL — one earlier locked-screen incoming test reported by user; repeat full matrix |
| C03 | Outgoing 1:1 video | Call B with camera enabled; toggle camera and switch front/back. | Both participants see live video; audio remains stable; camera denial is handled safely. | NOT RUN — two physical devices |
| C04 | Incoming 1:1 video | Receive while backgrounded and locked; accept from notification and from app. | Correct full-screen/call UI, camera permission handling, and stable audio/video. | NOT RUN — two physical devices |
| C05 | Group call | Start group call; invite two participants; join/decline; one participant leaves; host ends. | Correct participant roster, invite state, audio/video publication, notifications and call history; no duplicate call events. | NOT RUN — three physical devices/accounts |
| C06 | Reconnection | During a live call, toggle Wi-Fi off/on; repeat Wi-Fi-to-cellular and brief airplane-mode transitions. | UI shows Reconnecting rather than Ended; room resumes within SDK recovery window or fails with a clear recoverable state. | NOT RUN — two physical devices |
| C07 | Bluetooth Automatic | Connect headset before call, start call, connect/disconnect headset during call. | Android/LiveKit automatic route is reflected in the output picker and actual audio path. | NOT RUN — physical Bluetooth headset |
| C08 | Bluetooth Ask each call | Select Ask each call; place and receive a call; select Bluetooth, speaker and earpiece. | Output picker appears once per call; selected output is audible and displayed accurately. | NOT RUN — physical Bluetooth headset |
| C09 | Bluetooth Phone only | Select Phone only with headset connected before and after call start; connect headset mid-call. | Bluetooth is not selected; active Bluetooth route returns to earpiece/speaker; no silent call. | NOT RUN — physical Bluetooth headset |
| C10 | Notification actions | Test Accept, Decline, callback/missed-call action where available, notification tap and duplicate taps. | Correct call/conversation opens; action is idempotent; stale actions do not resurrect ended calls. | NOT RUN — physical devices |
| C11 | Ringtone and sound | Test selected ringtone, device ringtone, silent mode, volume levels and sound disabled. | Incoming ringtone follows user setting; stops on accept/reject/expiry/end; no orphaned tone. | NOT RUN — physical devices |
| C12 | Lock screen and notification permission | Test Android 13+ with notifications allowed and denied; test lock-screen privacy/visibility. | Permission denial is handled clearly; privacy setting controls preview; call path degrades gracefully. | NOT RUN — physical devices |
| C13 | OEM background restrictions | On TECNO/Transsion and at least one other OEM, test screen-off, battery saver, app standby, autostart/background launch settings. | Incoming calls and messages remain reliable under documented supported settings; troubleshooting guidance is accurate. | NOT RUN — OEM physical devices |
| C14 | Logout/token lifecycle | Log out on B, then call/message B from A. Log back in and repeat. | No stale notification reaches the logged-out account; current session receives the correct notification. | NOT RUN — physical devices |

## C. Current code/CI observations

- The media scheduler on Build 96 already uses WorkManager `ExistingWorkPolicy.APPEND_OR_REPLACE` for the unique media-upload chain. The former `KEEP` enqueue race from draft PR #67 is therefore already addressed in the current source line; PR #67 itself is not to be merged as a separate stale-base branch.
- The current Build 96 call source already contains the Bluetooth preference state, the Phone-only route fallback, and the Ask-each-call picker trigger described in draft PR #69. PR #69 is based on an older integration branch and must not be merged wholesale over Build 96.
- Existing automated call tests cover connection timeout, reconnecting-vs-live UI state, media publication policy, and call history filters. They do not prove real Bluetooth audio routing or OEM background reliability.
- Existing notification tests cover notification category/target mapping, group policy and realtime notification behavior. They do not prove actual push delivery/ringtone on locked OEM devices.

## D. Deferred roadmap — deliberately excluded from this release QA branch

These are separate future projects and are not release blockers for the communications-first Build 96 baseline:

1. Nearby/offline media transfer (text relay is not proof of photo/video/document/voice transfer).
2. Google Drive backup and restore (must include account isolation, encryption, restore conflict handling and real-device validation).
3. Wallet gateway integration and real USD transactions (wait for a contracted provider, compliance review and test credentials).
4. Other roadmap features.

Do not add these to the current release candidate or advertise them as available until implemented, secured and independently tested.

## E. User-reported physical-device acceptance

The user reports that they installed and tested the Build 96 / 2.11.5 debug test APK and that the communications reliability flows they tested worked well. This is recorded as user-reported acceptance, not independently observed device telemetry. Exact device models, Android versions, network conditions, and per-case evidence were not supplied. Therefore, do not infer that every individual row in sections A and B was tested or independently verified. Keep the row-level evidence statuses above unchanged until the corresponding case details are confirmed.

## E. Manual test sign-off record

For each case above, attach:
- Sender and receiver device model + Android version/API level.
- App version/build and installation channel.
- Network conditions and whether Battery Saver/Data Saver was enabled.
- Timestamp, expected result, observed result, and PASS/FAIL/BLOCKED.
- Relevant sanitized logcat excerpt or screen recording.

**Current manual sign-off:** User reports tested communications flows working well. Detailed per-case / two-device / OEM evidence remains unrecorded; the evidence matrix is not independently complete.
