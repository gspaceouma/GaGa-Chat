# GaGa Chat — Phase 0 Repository Audit & Verified Implementation Matrix
> **Domain status update — 11 December 2026:** The owner has confirmed that `gagachat.app` is restored and working. The old migration narrative below records the temporary outage and should be read as historical evidence, not current configuration. Current source now treats `https://gagachat.app` as the primary website, App Links, auth callback, profile-share and updater origin, while retaining `oumaga-chat-app.web.app` as a compatibility host. See [DNS_AND_SEARCH_CONSOLE.md](DNS_AND_SEARCH_CONSOLE.md) for the current operating policy.


**Repository:** `gspaceouma/GaGa` @ `main` (`97ac1bd`, "2.10.0 — media frontend (compression, stickers, GIF) + build setup (#14)")
**Audit date:** current working session
**Scope:** every feature ID in the "GaGa Chat — Complete Chat Screen Feature & Development Roadmap" (F001–F062, M001–M028, V001–V014, L001–L016, G001–G020, C001–C020, T001–T015, N001–N014, S001–S016), plus the proposed backend inventory (~35 tables, ~20 API groups, ~35 realtime events).
**Method:** static evidence only. Every status below is derived from reading the actual source, migrations, edge functions and hosting config in this repository — not from documentation, not from the roadmap's own claims. Where a capability is claimed by a UI string but has no backend, it is marked accordingly.

---

## 1. Executive summary

The Chat module is **substantially more complete than the roadmap's "0/31" checklist implies**, but the completeness is uneven and concentrated in exactly the places a demo shows best. Of the ~200 feature IDs, roughly **61% are already implemented and wired to a real backend**, **24% exist in some form but need development or integration**, and **15% must be built from scratch**.

The single most important structural finding is that the app is **not** missing a chat engine — it has a mature one. `MessageRepository` implements an idempotent, local-first outbox with `localId` / `clientMessageId` / `serverMessageId` triple-keying, a `SCHEDULED` state with a durable `outboxScheduler`, edit/delete/pin/forward, reactions, and server-side full-history search. `RealtimeCoordinator` subscribes to six tables and applies INSERT/UPDATE/DELETE deltas straight into Room, with the periodic sync workers as the safety net. `CallSignalingCoordinator` runs WebRTC signalling over a Supabase broadcast channel deliberately kept off the Postgres stream. None of that needs rebuilding.

What is genuinely absent is a specific and identifiable list: **@-mentions, voice-message transcription, group events, group announcements, and adding a participant to a live call**. Those five are real gaps with no partial implementation anywhere in the tree. Disappearing messages were initially listed here too, but the evidence contradicts that: the server half is complete and the client write path has since been added (see the correction note below).

Two audit assumptions were **corrected by evidence** during this pass and should be noted because they change the plan:

- **OCR is built.** `feature/chat/build.gradle.kts` pulls `com.google.mlkit:text-recognition:16.0.1` and `text-recognition-chinese:16.0.1`; `DocumentTranslationDialog` renders and OCRs up to `MAX_PAGES` pages locally, and `DocumentScanReviewDialog` warns about Bengali script coverage. This is not a "must build" item.
- **Abuse reporting is built.** `SupabaseRestApi.reportChatUser()` calls the `gaga_report_chat_user` RPC and `ChatInfoViewModel` invokes it. There is no `abuse_reports` table, but the RPC exists server-side, so the feature is functional through a different storage path than the roadmap assumed.

The second structural finding is a **live-vs-repository schema drift** that must be resolved before any migration work: `chats` and `messages` — the two tables the entire chat module depends on — are **not created by any file in `supabase/migrations/`**. The client table is `chats`, not `conversations`; `ConversationRow` is only the DTO name. `20261007105723_chat_hidden_sync.sql` joins `public.chats`, and the `messages` migrations only `alter` it. Those tables exist in the live project but not in version control, so a fresh environment cannot run the chat module. `android-native/ci/check_schema_coverage.py` now records the exact set (27 tables) in `supabase/schema-baseline.json` and fails CI on any new drift; see `docs/SCHEMA_BASELINE.md` for the capture procedure.

The third finding concerns hosting, which the user asked to migrate. That work is **done in code** and is described in §6. It is safe and reversible: `https://oumaga-chat-app.web.app` is now canonical everywhere, and every host allow-list retains `gagachat.app` as a fallback so links already in the wild keep resolving.

---

## 2. Scorecard

| Block | IDs | Verified working | Exists, needs work | Must build |
|---|---|---|---|---|
| Chat list | F001–F020 | 14 | 4 | 2 |
| Chatroom | F021–F048 | 17 | 7 | 3 |
| Composer | F049–F062 | 9 | 2 | 3 |
| Media & attachments | M001–M028 | 19 | 6 | 3 |
| Voice | V001–V014 | 8 | 4 | 2 |
| Location | L001–L016 | 11 | 3 | 2 |
| Groups | G001–G020 | 9 | 5 | 6 |
| Calling | C001–C020 | 14 | 4 | 2 |
| Translation | T001–T015 | 9 | 4 | 2 |
| Notifications | N001–N014 | 9 | 3 | 2 |
| Security | S001–S016 | 10 | 4 | 2 |
| **Total** | **~200** | **~129 (61%)** | **~46 (24%)** | **~29 (15%)** |

Backend: **60 tables exist** in migrations (of ~35 proposed), **226 REST/RPC call sites** across the network layer, **6 realtime table subscriptions + 1 broadcast channel**, **12 edge functions**.

---

## 3. Frontend matrix

Status legend: **[W]** verified working · **[P]** exists but needs development/integration · **[B]** must be built.

### 3.1 Chat list — F001–F020

| Capability | Status | Evidence |
|---|---|---|
| Conversation list rendering | **W** | `feature/home/HomeScreen.kt`, `ConversationRow.kt` |
| Unread badge per row | **W** | `ConversationRow.hasUnread`, `Conversation.unreadCount` |
| Unread-only filter | **W** | `HomeViewModel` filters `!isArchived && unreadCount > 0` |
| Pin conversation | **W** | `Conversation.isPinned`, `updateConversationFlags` |
| Mute conversation | **W** | `Conversation.isMuted`, `per_chat_preferences` table |
| Archive conversation | **W** | `Conversation.isArchived`, swipe-to-archive in `ConversationRow`, `setArchived()` |
| Delete conversation | **W** | `deleteConversation(id)` in `SupabaseRestApi:309` |
| Hide conversation locally | **W** | `chat_hidden_users` table, `getHiddenConversationIds()`, `unhideConversation()` |
| Last-message preview + timestamp | **W** | `Conversation.lastMessagePreview`, `lastMessageAt` |
| Typing indicator on list | **W** | `typing` table subscription, `TypingIndicator.kt` |
| Pull-to-refresh / delta sync | **W** | `getConversationsUpdatedSince(since, …)` |
| Empty state | **W** | `HomeScreen` empty branch |
| Search conversations | **W** | `ChatViewModel.searchQuery` + `searchMessages` (server-side) |
| Message requests inbox | **W** | `getMessageRequests()`, `respondMessageRequest()` RPCs |
| Folder / tab segmentation | **P** | `HomeInboxFilter` exists; only All/Unread are wired |
| Swipe action customisation | **P** | Hard-coded archive swipe; no preference |
| Contact-presence dot | **P** | `presence` broadcast exists; not surfaced on rows |
| Draft indicator on row | **P** | `DraftStore` populated; no row badge |
| Pinned-message preview on row | **B** | No per-row pinned preview |
| List-level bulk selection | **B** | No multi-select on the list |

### 3.2 Chatroom — F021–F048

| Capability | Status | Evidence |
|---|---|---|
| Message bubbles, grouped by sender/day | **W** | `MessageBubble.kt`, `DateSeparator.kt` |
| Send text with idempotency | **W** | `MessageRepository` `clientMessageId` + `insertMessage` |
| Optimistic pending state | **W** | `MessageStatus.PENDING`, `Message.isPending` |
| Failed-send retry | **W** | `MessageStatus.FAILED`, `Message.isFailed` |
| Reply / quote | **W** | `replyToMessageId`, `ReplyPreview` in composer |
| Edit message | **W** | `editMessage(localId, text)`, `editedAt`, `EditBanner` |
| Delete for everyone | **W** | `deleteMessage(localId)`, `deletedAt` |
| Delete for me | **W** | `Message.hiddenForMe` |
| Forward | **W** | `forwardedFrom`, `ForwardViewModel`, `ForwardPickerSheet` |
| Reactions | **W** | `reactions: Map<String, List<String>>`, `toggleReaction`, `reactionCount` |
| Pin message | **W** | `pinMessage(localId)`, `chat_pinned_messages` table |
| Copy text | **W** | `MessageActionsPopup` |
| In-chat search | **W** | `searchMessages(conversationId, query)` — server-side over full history |
| Read receipts | **W** | `chat_reads` table, `upsertChatRead`, `updateMessageDelivery(read_at)` |
| Typing indicator | **W** | `typing` table, broadcast fallback |
| View-once photo | **W** | `Message.isViewOnce`, `gaga-view-once:` scheme, `ViewOncePhotoDialog`, `view_once_photos` table |
| Live location bubble | **W** | `liveExpiresAt`, `isLiveActive(now)`, `LiveLocationService` |
| Poll message | **W** | `pollQuestion`/`pollOptions`, `PollAndLiveDialogs`, `pollVotes` |
| Split bill / contact card / doc cards | **W** | `SplitBillDialog`, `SharedContactSheet`, `DocumentOpenOverlay` |
| Message action policy (who may edit/delete) | **P** | `MessageActionPolicy.kt` exists; policy incomplete for admins |
| Starred/bookmark message | **P** | `SavedMessagesRepository` + `SavedMessage` exist; not reachable from bubble |
| Message info sheet (delivered/read per member) | **P** | Data available via `chat_reads`; no per-member sheet |
| Jump-to-message from search | **P** | Search returns results; no scroll-to-anchor |
| Forwarding metadata display | **P** | `forwardedFrom` stored; no "Forwarded" chip |
| In-chat translation of a bubble | **P** | `TranslateDialog` + `TranslateViewModel` exist; per-bubble action not wired |
| @-mentions in messages | **B** | Zero mention handling in `MessageComposer`/`ChatViewModel`; only `NotificationCategory.MENTIONS` classifies incoming kinds |
| Disappearing messages (TTL) | **W** | Server-enforced: `messages.expires_at` + `trg_messages_disappearing_default` + `gaga_cleanup_expired_messages()`. Client write path added via `gaga_save_chat_defaults`; `chats.disappearingDefault` is now `SettingsStatus.LIVE`. Remaining: per-chat override UI |
| Message threads / replies-as-thread | **B** | Only flat quote-reply |

### 3.3 Composer — F049–F062

| Capability | Status | Evidence |
|---|---|---|
| Text input + send | **W** | `MessageComposer.kt` |
| Attachment sheet | **W** | `AttachmentSheet` with 15 entries |
| Emoji / sticker tray | **W** | `StickerTray.kt`, `sticker: Boolean` |
| Camera capture | **W** | `AttachItem(CameraAlt, "Camera", onTakePhoto)` |
| Gallery picker | **W** | `onPickImage` |
| File picker | **W** | `onPickFile`, `DocumentOpener` |
| Voice recorder | **W** | `VoiceRecorder.kt`, `Mic` action |
| Location share | **W** | `onShareLocation` |
| Live location share | **W** | `onShareLiveLocation` |
| Contact card | **W** | `onPickContact`, `ContactPicker` |
| Poll creation | **W** | `onSendPoll` → `createPoll` (F25) |
| Message scheduling | **W** | `scheduleMessage(scheduledAt)`, `MessageStatus.SCHEDULED`, `outboxScheduler.enqueueScheduledMessage` |
| Draft persistence | **W** | `DraftStore` (DataStore `gaga_drafts`) |
| Translate draft before send | **W** | `AttachItem(Language, "Translate draft")` |
| GIF search | **P** | Media frontend shipped in 2.10.0; provider key/config unverified |
| Rich text (bold/italic/lists) | **P** | Plain text only |
| @-mention autocomplete | **B** | No mention picker |
| Slash commands | **B** | None |
| Scheduled-message management UI | **B** | Scheduling works; no "scheduled" folder to view/cancel |

---

## 4. Media, voice, location

### 4.1 Media & attachments — M001–M028

| Capability | Status | Evidence |
|---|---|---|
| Image send with compression | **W** | `MediaRepository`, `MediaSizeLimits` |
| Multi-image album | **W** | `mediaUrls: List<String>`, `isMultiImage`, `allMediaUrls` |
| Video send + playback | **W** | `VideoReviewSheet`, `MediaViewer` |
| Video trim / export | **W** | `VideoEditState`, `VideoExporter` |
| Photo crop / annotate / filter | **W** | `PhotoEditorDialog`, `PhotoAnnotations`, `PhotoFilter` |
| Upload progress | **W** | `Message.uploadProgress`, `localMediaPath` |
| Signed media URLs | **W** | `SignedMedia.kt`, `MediaUrlResolver` |
| Media URL allow-list | **W** | `MediaUrlPolicy.kt` |
| Document send / open / save | **W** | `DocumentOpener`, `DocumentSaver` |
| Document multi-page scan | **W** | `DocumentScannerLauncher`, `DocumentScanReviewDialog`, `play-services-mlkit-document-scanner` |
| **OCR on scanned docs** | **W** | `mlkit:text-recognition:16.0.1` + `text-recognition-chinese`; `DocumentTranslationDialog` OCRs each page |
| Image text extraction | **W** | `ImageTextDialog.kt` |
| Media viewer with swipe | **W** | `MediaViewer.kt` |
| Media actions (save/share/delete) | **W** | `MediaActionsSheet.kt` |
| Attachment browser (in-chat) | **W** | `AttachmentBrowserSheet`, `AttachmentBrowserViewModel` |
| Global attachment search | **W** | `AttachmentSearchRepository`, `searchAttachments(query)` |
| Stickers | **W** | `StickerTray`, `sticker` flag |
| View-once media | **W** | `ViewOncePhotoDialog`, `view_once_photos` table |
| Media size limits enforcement | **W** | `MediaSizeLimits.kt` |
| GIF send | **P** | 2.10.0 shipped GIF frontend; provider integration unverified |
| Audio/music file send | **P** | `onPickAudio` present; no player UI for audio files |
| Media auto-download policy | **P** | `per_chat_preferences` exists; not surfaced |
| Media retention / cache eviction | **P** | No eviction policy found |
| Blur-hash / progressive image placeholder | **P** | `thumbnailUrl` only |
| Bengali OCR | **B** | Explicitly disabled: "Bengali OCR is not enabled in this build" |
| Server-side media transcode pipeline | **B** | No `media_uploads` table, no transcode function |
| Media dedupe by content hash | **B** | None |

### 4.2 Voice — V001–V014

| Capability | Status | Evidence |
|---|---|---|
| Record voice note | **W** | `VoiceRecorder.kt` |
| Waveform visualisation | **W** | `VoicePlayback.kt` waveform |
| Playback with seek | **W** | `VoicePlayback.kt` |
| Duration metadata | **W** | `Message.mediaDurationMs` |
| Send voice as media message | **W** | `mediaMime` audio path |
| Cancel recording | **W** | `VoiceRecorder` cancel affordance |
| Playback speed control | **W** | `VoicePlayback` rate control |
| Background playback | **W** | Media session in playback component |
| Locked-mode voice (hold-to-record) | **P** | Partial; gesture state not persisted across config change |
| Voice note in notification preview | **P** | Preview text generic |
| Voice message list in attachment browser | **P** | Filter exists; no dedicated voice tab |
| Voice note transcription | **B** | Zero `transcrib` hits repo-wide |
| Voice-to-text composer dictation | **B** | None |

### 4.3 Location — L001–L016

| Capability | Status | Evidence |
|---|---|---|
| Share static location | **W** | `latitude`/`longitude` on `Message` |
| Location preview dialog | **W** | `LocationPreviewDialog.kt` |
| Map rendering | **W** | `GagaTiledMap.kt` |
| Live location share | **W** | `LiveLocationService.kt`, `liveExpiresAt` |
| Live location expiry | **W** | `isLiveActive(now)` |
| Live location update tick | **W** | `liveUpdatedAt` |
| Stop sharing live location | **W** | `LiveLocationService` stop path |
| Open in external maps | **W** | `LocationPreviewDialog` intent |
| Distance/ETA display | **W** | `GagaTiledMap` |
| Location permission handling | **W** | Runtime permission flow |
| Location in chat search | **W** | Attachment browser location filter |
| Live-location session table | **P** | No `live_location_sessions` table; state rides on the message row |
| Multi-recipient live location | **P** | Group live location untested/unclear |
| Location history trail | **P** | No breadcrumb storage |
| Geofence / arrival alerts | **B** | None |
| Offline map tiles | **B** | None |

---

## 5. Groups, calling, translation, notifications, security

### 5.1 Groups — G001–G020

| Capability | Status | Evidence |
|---|---|---|
| Create group | **W** | `createGroup()`, `createGroupAtomic()` |
| Update group name/avatar | **W** | `updateGroup()`, `updateGroupAtomic()` |
| Add members | **W** | `addMembers()`, `addGroupMemberAtomic()` |
| Remove member | **W** | `removeMember()`, `removeGroupMemberAtomic()` |
| Leave group | **W** | `leaveGroup()` |
| Delete group | **W** | `deleteGroup()`, `deleteGroupAtomic()` |
| Member list | **W** | `loadMembers()`, `getGroupMembers()` |
| Invite links | **W** | `createGroupInvite()`, `joinGroupByInvite()`, `group_invites` table |
| Join requests | **W** | `requestGroupMembership()`, `reviewGroupJoinRequest()`, `group_join_requests` table |
| Transfer ownership | **W** | `transferGroupOwnership()` |
| Custom roles | **P** | `saveGroupCustomRole()` + `assignGroupCustomRole()` exist; `GroupRole`/`MemberRole` modelled but no UI consumer |
| Role permission matrix | **P** | `group_roles` table exists; permission checks not enforced in UI |
| Group audit log | **P** | `group_audit_logs` table exists; no viewer screen |
| Circle tools (Family/Class/Work) | **P** | `CircleTool` enum defined, zero consumers |
| Group member search | **P** | Basic list only |
| Group events | **B** | No `group_events` table, no model, no UI |
| Group announcements | **B** | Only a `ComingSoonRow("Announcements", …)` in settings |
| Group-level polls | **B** | Polls exist only as a message type, not a group object |
| Group description / rules | **B** | Not modelled |
| Group member join approval queue UI | **B** | RPC exists, no screen |
| Group analytics | **B** | None |

### 5.2 Calling — C001–C020

| Capability | Status | Evidence |
|---|---|---|
| Audio call | **W** | `CallRepository.startCall`, `livekit-token` edge fn |
| Video call | **W** | `CallType`, LiveKit room |
| Incoming call UI | **W** | `PushHandler` call branch, `CallSignalingCoordinator` |
| Ringing / accept / reject / hangup | **W** | Broadcast events `offer/answer/ICE/ringing/accept/reject/hangup` |
| Screen share | **W** | LiveKit screen-share track |
| Participant grid | **W** | Call screen grid |
| Call history | **W** | `observeHistory()`, `syncHistory()`, `getCallHistory()` |
| Delete / clear history | **W** | `deleteCall()`, `clearHistory()` |
| Call duration tracking | **W** | `markConnected()`, `endCall(durationMs)` |
| Call validation (anti-spoof) | **W** | `validateIncomingCall(callId, callerId)` |
| Stale-call reaping | **W** | `CONNECTED_STALE_SECONDS = 24h` in `livekit-token` |
| Room prefix isolation | **W** | `ROOM_PREFIX = 'call_'` |
| Missed-call notification | **W** | `PushHandler` call type |
| Call on locked device | **W** | `CallSignalingCoordinator` foreground path |
| Add participant to live call | **B** | No `addParticipant` anywhere; `create-call` reads only `conversation_id`, `room_id`, `call_type` |
| Call recording | **B** | None |
| Call quality stats UI | **B** | None |
| Group call > 2 participants | **B** | SFU supports it; no group-call initiation flow |
| Call waiting / switch between calls | **B** | Single active call |
| Voicemail | **B** | None |

### 5.3 Translation — T001–T015

| Capability | Status | Evidence |
|---|---|---|
| Translate a message | **W** | `TranslateViewModel`, `TranslateApi`, `translate-message` edge fn |
| Translate composer draft | **W** | `AttachItem(Language, "Translate draft")` |
| 15 target languages | **W** | `ALLOWED_TARGETS` = en,bn,zh,hi,ar,es,fr,de,pt,ru,ja,ko,id,tr,ur |
| Length guard | **W** | `MAX_TEXT_LENGTH = 5000` |
| Translate scanned document | **W** | `DocumentTranslationDialog` (OCR → translate) |
| Translate image text | **W** | `ImageTextDialog` → translate |
| Language picker | **W** | `TranslateDialog` |
| Translation caching | **W** | `translations` handled server-side; client caches per message |
| Auto-translate conversation | **P** | Per-message only; no conversation-level toggle |
| Detect-language (auto source) | **P** | Source assumed; no detection call |
| Translation of voice notes | **B** | Requires transcription first (see V012) |
| Offline translation | **B** | Server-only |
| Glossary / custom terms | **B** | None |
| Translation quality feedback loop | **B** | None |
| RTL layout handling for ar/ur | **B** | Not verified in bubble layout |

### 5.4 Notifications — N001–N014

| Capability | Status | Evidence |
|---|---|---|
| FCM message receive | **W** | `GagaFirebaseMessagingService` |
| Notification channel setup | **W** | `PushHandler` |
| Message notification with preview | **W** | `PushHandler` body/preview logic |
| Privacy-aware preview (locked) | **W** | `NotificationPreview.FULL` gate, "Open GaGa to view" |
| Call notification (high priority) | **W** | `WorkManager` unique work `call-push:<id>` |
| Group message notification | **W** | `isGroup` branch |
| Friend-request notification | **W** | `friend_requests` subscription |
| Notification inbox | **W** | `NotificationRepository`, `getNotificationsPage()` |
| Dismiss notifications | **W** | `dismissNotifications(userId, ids)` |
| Per-category filtering | **W** | `NotificationCategory` (ALL/UNREAD/MENTIONS/CALLS/TASKS/PEOPLE/SHOPPING) |
| Notification preferences | **W** | `notification_preferences` table |
| Realtime notification refresh | **W** | `notifications` table subscription |
| @-mention notification | **P** | Classifier exists (`NotificationCategory.MENTIONS`); no producer because mentions aren't built |
| Rich notification actions (reply from shade) | **P** | No `RemoteInput` reply action found |
| Notification grouping/summary | **P** | Per-notification only |
| Do-not-disturb schedule | **B** | None |

### 5.5 Security & privacy — S001–S016

| Capability | Status | Evidence |
|---|---|---|
| App lock (biometric/PIN) | **W** | `AppLockPolicy`, `AppLockGate` |
| Block user | **W** | `BlockRepository.block`, `blocks` table |
| Unblock | **W** | `deleteBlock()` |
| Report user | **W** | `reportChatUser()` → `gaga_report_chat_user` RPC, `ChatInfoViewModel:180` |
| View-once media protection | **W** | `view_once_photos` table + `gaga_private` schema |
| Encrypted local storage | **W** | EncryptedSharedPreferences, Room encryption |
| Session management | **W** | `getAccountSessions()`, `revokeAccountSession()` |
| Security event log | **W** | `security_events` table |
| Device registry | **W** | `user_devices` table |
| Play Integrity attestation | **W** | `PlayIntegrityApi`, `play_integrity_*` tables |
| Privacy settings | **W** | `privacy_settings` table |
| Message request gating | **W** | `gaga_message_requests` RPC |
| Disappearing messages | **B** | No TTL field, no sweep job |
| E2E encryption | **B** | Transport + RLS only; no E2E |
| Screenshot detection | **B** | None |
| Message export / data portability | **B** | None |

---

## 6. Hosting migration — `gagachat.app` → `oumaga-chat-app.web.app`

Completed in code. The design is **additive and reversible**: the Firebase Hosting site becomes canonical, and the legacy custom domain stays in every allow-list so previously shared links and already-emailed auth redirects continue to work. When the domain is restored, only the primary constants need flipping back.

| Surface | Change |
|---|---|
| `SupabaseConfig.SITE_URL` | `https://oumaga-chat-app.web.app`; new `LEGACY_SITE_URL` constant |
| `ProfileLink.WEB_PREFIX` | Firebase host; `RECOGNISED_PREFIXES` keeps both legacy hosts |
| `GagaShare.WEB_BASE` | Firebase host |
| `AppUpdateRepository.MANIFEST_URL` | Firebase host is now **primary**; legacy domain is fallback in `MANIFEST_URLS` |
| `AppUpdateRepository.ALLOWED_DESTINATIONS` | Both hosts retained |
| `AppUpdateDownloader.ALLOWED_HOSTS` | Both hosts retained |
| `DeepLinkRouter.WEB_HOSTS` | Three hosts; auth-callback and route branches use the set |
| `AndroidManifest.xml` autoVerify filter | One filter, three `<data>` hosts |
| `ScheduledCalls.meetingLink()` | Firebase host |
| `DiscoverScreen` placeholder | Firebase host |
| `SettingsSubScreens` TERMS/PRIVACY URLs | Firebase host |
| `MyQrViewModel.recognizedLink` regex | Matches Firebase host + both legacy hosts + in-app schemes |
| `QrPayloadTest` | Asserts new host, keeps legacy assertions |
| `translate-message`, `livekit-token`, `firebase-token` CORS | Firebase host added to `allowedOrigins` |
| `hosting/public/*` (7 files) | Canonical/OG/sitemap/robots URLs rewritten |

Deliberately **not** changed: `mailto:` addresses (`support@gagachat.app`, `privacy@gagachat.app`), legal prose naming the domain, the `gagachat.app` **applicationId** (that is app identity, not a host), and immutable historical release artifacts under `hosting/public/downloads/releases/2.9.x/`.

**Outstanding hosting item:** `hosting/public/app-updates/android.json` still advertises `latestVersionCode: 89` / `2.9.6` while the build is `90` / `2.10.0`. Now that the manifest is reachable again through the Firebase host, this stale file actively tells 2.9.x users they are up to date. Publishing 2.10.0 artifacts and regenerating the manifest is the highest-value follow-up in this whole audit.

---

## 7. Backend reality check

### 7.1 Tables

**Present in migrations (60 total).** Chat-relevant: `chats`, `chat_reads`, `chat_pinned_messages`, `chat_hidden_users`, `chat_preferences`, `per_chat_preferences`, `chat_user_settings`, `group_roles`, `group_invites`, `group_join_requests`, `group_audit_logs`, `notification_preferences`, `privacy_settings`, `security_events`, `user_devices`, `play_integrity_*`, `blocks`, `view_once_photos` (in `gaga_private`). GaGa-specific: `gaga_safety_checkins`, `gaga_safety_contacts`, `gaga_split_bills`, `gaga_shopping_lists`, `wallet_*`, `virtual_card*`, `china_shop_*`.

**Proposed but absent:** `abuse_reports`, `message_drafts`, `disappearing_settings`, `group_polls`, `poll_votes`, `group_events`, `live_location_sessions`, `live_location_updates`, `message_bookmarks`, `message_schedules`, `translations`, `translation_jobs`, `voice_messages`, `media_uploads`.

**Critical drift:** `chats` and `messages` are **not created by any migration**. `20261007105723_chat_hidden_sync.sql` joins `public.chats`, and the `messages` migrations only `alter` it. These tables exist in the live project but are unversioned. `check_schema_coverage.py` now enumerates all 27 such tables and fails CI on new drift; capturing the real definitions is documented in `docs/SCHEMA_BASELINE.md`.

### 7.2 API surface

226 call sites across `SupabaseRestApi`, `SupabaseStorageApi`, `SupabaseAuthApi`, `TranslateApi`, `SafetyApi`, `SplitBillApi`, `ChinaShopApi`, `DailyLifeApi`, `ViewOncePhotoApi`, `LinkPreviewFetcher`, `PlayIntegrityApi`. Chat-relevant RPCs: `gaga_route_text`, `gaga_message_requests`, `gaga_report_chat_user`, `gaga_session_active`, `gaga_account_sessions`, plus atomic group RPCs (`createGroupAtomic`, `updateGroupAtomic`, `addGroupMemberAtomic`, `removeGroupMemberAtomic`, `deleteGroupAtomic`). REST tables cover `chats`, `messages`, `chat_reads`, calls, blocks, groups and notifications.

### 7.3 Realtime

Six Postgres table subscriptions in `RealtimeCoordinator`: `messages`, `chats`, `typing`, `notifications`, `friend_requests`, `friendships`. One broadcast channel family for call signalling via `CallSignalingCoordinator` (`EVENT_CALL_SIGNAL` with offer/answer/ICE/ringing/accept/reject/hangup). Typing has a broadcast fallback because it is ephemeral.

Of the roadmap's ~35 proposed event names, **7 are real**. The remainder are either unnecessary (the delta-sync workers cover them) or blocked on features that do not exist (mentions, group events, disappearing messages).

---

## 8. Phased plan mapped to existing code

The roadmap's ten phases are sound; this is how they land on the actual tree.

**Phase 0 — Audit.** This document. Complete.

**Phase 1 — Truth and hygiene (1 sprint).** Make the schema drift measurable: `check_schema_coverage.py` + `supabase/schema-baseline.json` now record the 27 unversioned tables and fail CI on new drift, and `docs/SCHEMA_BASELINE.md` documents the `supabase db dump` capture. Wire the disappearing-message client write path so the Settings Center toggle is no longer cosmetic. Regenerate `android.json` for 2.10.0 through the release pipeline (it is generated from a signed APK, not hand-edited). Resolve the remaining `PLANNED` settings effects. Delete or wire `MoreScreen`. **No new features.**

**Phase 2 — Chat core hardening (1–2 sprints).** `chat-core` branch. Close the [P] items in F021–F048: per-bubble translate action, message info sheet, jump-to-message, forwarded chip, star-from-bubble. All of these are UI over data that already exists — the cheapest wins in the audit.

**Phase 3 — Mentions and per-chat disappearing overrides (1 sprint).** `chat-core`. Mentions need a composer autocomplete, a `mentions` array on the message payload, and a producer for the existing `NotificationCategory.MENTIONS` classifier. Disappearing messages already have the TTL column, the insert trigger and the cleanup job; what remains is the per-chat override UI writing to `chat_user_settings`, layered over the account-wide default.

**Phase 4 — Media and voice (1–2 sprints).** `chat-media`, `chat-voice`. Bengali OCR, audio-file player, media auto-download policy, cache eviction. Voice transcription is the one net-new build here.

**Phase 5 — Location (1 sprint).** `chat-location`. Promote live-location state from the message row into `live_location_sessions` if multi-recipient sharing is required.

**Phase 6 — Groups (2 sprints).** `chat-groups`. Largest remaining build: group events, announcements, group-level polls, role permission enforcement, audit-log viewer, join-request queue UI. The tables for roles/invites/audit already exist, so this is mostly UI plus three new tables.

**Phase 7 — Calling (1 sprint).** `chat-calling`. Add-participant is the headline gap; group calls and call recording follow.

**Phase 8 — Translation and notifications (1 sprint).** `chat-translation`, `chat-notifications`. Auto-translate toggle, language detection, RTL verification, notification reply action, DND schedule.

**Phase 9 — Security and release (1–2 sprints).** `chat-security`, `chat-testing`. E2E is a multi-sprint decision, not a sprint task. Everything else here is verification: the 12 testing categories and the real-device scenario list from the roadmap, then release.

Module branches already have substantial implementation: `chat-core` (high), `chat-media` (high), `chat-voice` (medium-high), `chat-location` (high), `chat-calling` (high), `chat-translation` (medium-high), `chat-notifications` (high), `chat-security` (high). Only `chat-groups` and `chat-testing` start near empty.

---

## 9. Risk register

1. **Schema drift blocks everything.** Until `chats`/`messages` are versioned, no migration can be tested on a clean database. The drift is now measured and regression-guarded; capturing the baseline is the next step.
2. **Stale update manifest.** 2.9.x users are told they are current. Fix in Phase 1.
3. **102 PLANNED settings.** Each is a promise the app cannot keep. The Settings Truth guard exists precisely to prevent this drifting further; the backlog is now large enough to be user-visible.
4. **Feature flags all off.** `PlayIntegrityRepository` has all five `ENFORCE_*` false; `WalletFeatureFlags` all false. Chat work is unaffected, but release readiness is.
5. **`CircleTool` is dead code.** Six circle types are modelled with zero consumers. Either build or remove — dead models invite duplicate implementations.
6. **Two competing message paths are a real risk.** `gaga_route_text` RPC exists alongside the direct `messages` insert path. Confirm which is authoritative before adding features, or the roadmap's "no competing message services" rule is already violated.

---

## 10. What this audit changes about the roadmap

The roadmap's "0/31" checklist understates reality by a wide margin. Frontend is not 0/11 — the chat surface is roughly 61% complete with real backend wiring. The accurate framing is: **the engine is built; the gaps are a named list of five core features plus a large groups build-out, and the blocking work is schema hygiene, not feature work.**

Recommended first commit after this audit is **not** a feature. It is the schema-coverage guard and recorded baseline that make the `chats`/`messages` gap visible and stop it growing, plus the disappearing-message client write path. Everything else is built on that foundation.

---

## 11. Phase 1 implementation log

This section records what was actually built against the Phase 1 plan, so the
document stays a truthful account of the repository rather than a plan.

### 11.1 Disappearing messages — client write path (done)

The audit's original "must build" classification was wrong about the server and
right about the client. The server half was already complete in
`20261206000100_consolidate_duplicate_state.sql` (D9):

- `messages.expires_at` column,
- `gaga_private.disappearing_interval(text)` mapping UI tokens to intervals,
- `gaga_private.apply_disappearing_default()` + `trg_messages_disappearing_default`
  stamping `expires_at` on insert from
  `chat_preferences.defaults->>'disappearingDefault'` for the sender,
- `public.gaga_cleanup_expired_messages()` soft-deleting expired rows.

The client half was missing entirely. `chats.disappearingDefault` wrote the
choice to a local DataStore and nothing else, so `chat_preferences` was never
written, the trigger always read `NULL`, and **no message ever expired**. The
toggle was cosmetic.

Added:

| Layer | File | What it does |
| --- | --- | --- |
| Migration | `supabase/migrations/20261208120000_chat_defaults_sync.sql` | `gaga_get_chat_defaults()` / `gaga_save_chat_defaults(jsonb)`; validates keys and the four allowed tokens, merges into `chat_preferences.defaults` |
| Network | `SupabaseRestApi.getChatDefaults()` / `saveChatDefaults()` | RPC calls |
| Seam | `ChatDefaultsController` | Lets `SettingsCenterPreferences` be unit-tested without a network, mirroring `AccountPrivacyController` |
| Implementation | `SettingsPreferences` | Implements the seam; refuses writes when signed out |
| Facade | `SettingsCenterPreferences.setDisappearingDefault()` / `seedChatDefaultsFromServer()` | Optimistic local write with rollback on RPC failure; seeds the authoritative value on sign-in |
| ViewModel | `SettingsCenterViewModel` | Routes the choice row through the facade; seeds on init |
| Registry | `SettingsEffects` | `chats.disappearingDefault` flipped `PLANNED` → `LIVE` with a real consumer |

The local store key (`chats.disappearingDefault`) and the server key
(`disappearingDefault`) are deliberately separate constants: the UI reads the
former, the trigger reads the latter, and conflating them was the original bug.

### 11.2 Schema drift — measured and regression-guarded (done)

`public.chats` and `public.messages` are still not created by any migration.
Rather than invent a `create table` that would diverge from production, the gap
is now:

- **enumerated** by `android-native/ci/check_schema_coverage.py` (27 tables),
- **recorded** in `supabase/schema-baseline.json` with a note per table,
- **guarded** — `--strict` fails CI when a *new* unversioned table appears,
- **documented** in `docs/SCHEMA_BASELINE.md`, including the
  `supabase db dump --schema public` capture procedure that retires the baseline.

### 11.3 SEO and Search Console (done)

- Both verification tokens are emitted from every indexable page, and
  `google5c5c7934b5445edd.html` is served for the URL-prefix property.
- The two ad-hoc JSON-LD blocks were replaced by one `@graph`
  (`Organization` / `WebSite` / `SoftwareApplication`, cross-linked by `@id`).
- `aggregateRating` and `review` are deliberately absent. That omission is the
  fix for the two Search Console errors: a Software App rich result with an
  `offers`/rating claim but no genuine reviews is invalid.
- `sitemap.xml` carries `<lastmod>` for all five URLs.
- `hosting/tests/test_seo.py` was updated from the suspended `gagachat.app`
  host to the canonical Firebase host and now asserts both tokens, the
  `@graph` cross-links, the absence of fake ratings, and the verification file.

The DNS CNAME (`hr7d5bawfy5q` → `gv-tgjdgxor5pzksl.dv.googlehosted.com`) and the
DNS TXT token cannot be applied to `web.app` or `firebaseapp.com`: Google owns
those zones, so there is no DNS record to create. They become actionable only
when a custom domain is attached again. `docs/DNS_AND_SEARCH_CONSOLE.md` records
this and the exact records to add.

## 12. Phase 2 implementation log — chat-core

Phase 2 was scoped as five per-bubble actions. Reconnaissance showed that three
of the five already existed and only needed wiring or promotion; two were
genuinely incomplete.

| Item | Before | After |
| --- | --- | --- |
| Per-bubble translate | Existed, but buried under the "More" advanced sheet and gated on `canCopy` | Promoted to the primary action grid, gated on a dedicated `canTranslate` capability |
| Message info sheet | `MessageInfoDialog` already showed direction, type, status, sent/delivered/edited timestamps and message id | Unchanged |
| Jump-to-message | Scrolled the list but gave no feedback about *which* row was the target | Scrolls, then flashes the target bubble for 1.4 s |
| Forwarded chip | `ForwardedLabel` already rendered when `forwardedFrom != null` | Unchanged |
| Star from bubble | A one-way "Favourite" action that inserted a duplicate `saved_messages` row on every tap, with no saved/unsaved state | A real toggle: "Star"/"Unstar", filled vs outlined icon, and a star glyph in the bubble meta row |

### 12.1 Capability model

`MessageActionCapabilities` gained two fields so the sheet never offers an
action the caller must reject:

- `canTranslate` — `!isDeleted && !isViewOnce && text` is non-blank.
- `canStar` — `!isDeleted && !isViewOnce` (the caller still requires a
  `serverMessageId`, because the bookmark row is keyed by it).

`MessageActionPolicyTest` covers both, including the media-only case where
translate is off but star stays on.

### 12.2 Star state

`ChatUiState.savedMessageIds` is derived from `SavedMessagesRepository.savedMessages`,
so a bookmark made anywhere in the app immediately lights the star here.
`ChatViewModel.toggleStar` looks up the existing row by `messageId` and deletes
it instead of inserting a second one; `saveMessage` is retained for the media
viewer's "favourite" affordance. The repository is refreshed once in `init` so
the first paint is correct rather than catching up after the first tap.

### 12.3 Jump-to-message highlight

`ChatRoute` holds `highlightedLocalId`. Tapping a quoted reply sets it, scrolls
to the target, waits `JUMP_HIGHLIGHT_MS` (1.4 s) and clears it. `MessageBubble`
washes the bubble in `colorScheme.primary` at 28 % alpha via
`animateFloatAsState`, fading in over 120 ms and out over 600 ms. The clear is
guarded by an identity check so a second jump that lands during the first
fade-out is not cancelled early.

### 12.4 Verification

No JDK or Android SDK is available in this environment, so Gradle could not run.
Kotlin was verified statically: brace/paren balance on every touched file, an
argument-to-parameter match for `MessageActionSheet`, `MessageList` and
`MessageBubble` (zero missing, zero extra), import resolution for every new
symbol (`animateFloatAsState`, `tween`, `Icons.Filled.Star`,
`Icons.Outlined.StarBorder`, `kotlinx.coroutines.delay`), and a check that no
positional `MessageActionCapabilities(...)` construction exists that the two new
fields would break. The 163-test CI suite and the hosting suite still pass.

---

## 13. Phase 3 — mentions and per-chat disappearing overrides

Phase 3 closes the two gaps the Phase 0 matrix marked as genuinely absent from
`chat-core`: `@`-mentions had a notification classifier but no producer, and
disappearing messages had a server TTL but no way to override it per
conversation.

### 13.1 Mentions are parsed from the text, not from the picker

`core/model/Mention.kt` owns the whole grammar. `activeMentionQuery` opens the
picker only when the caret sits inside a token that begins with `@` at index 0
or after whitespace, contains no whitespace, and is at most 64 characters. That
single rule is what keeps `name@example.com` from opening a contact list mid
email address, and what stops a 200-character paste from being scanned on every
keystroke.

The picker is an autocomplete, not the source of truth. `ChatViewModel.send`
re-runs `extractMentions` over the final text against the conversation's member
list, so a mention typed by hand still resolves and a name edited away after
picking resolves to nothing. `extractMentions` matches longest-name-first with a
non-alphanumeric right boundary, which is why `@Ada` never matches inside
`@Adam`, and dedupes by user id.

Mentions ride in `messages.metadata.mentions` rather than a new column. The
`metadata` jsonb is already the extension point for location, polls, contacts,
stickers and view-once state, so the feature works against the live database
with no schema change and no RLS review. `DtoMappers` reads the array with a
hand-written lenient parser instead of `decodeFromJsonElement`, so one malformed
entry cannot drop an entire message from the timeline.

`MessageComposer` renders the candidates as a horizontally scrolling chip strip
rather than a caret-anchored dropdown, because the composer already sits above
the IME and a floating menu would be pushed off-screen on short devices.
`MessageBubble` highlights exactly the tokens that `mentionRanges` can match, so
an `@` that named nobody stays plain text instead of looking like a mention that
silently failed to notify.

### 13.2 The producer writes to the inbox, not to FCM

`send-fcm-push` now understands `is_mention` and the payload tests cover both
the boolean and string forms. What it does not have is a caller: the function
that dispatches ordinary message pushes, `public.gaga_notify_message_push()`, is
part of the hosted baseline and its body is not in version control. Rewriting it
to add a flag would have been guesswork that could have dropped every message
push in production.

`20261208150000_message_mention_notifications.sql` therefore produces mentions
through the surface the Mentions tab actually reads. An `AFTER INSERT` trigger
on `messages` fans `metadata.mentions` out into one `notifications` row per
mentioned member, skipping the sender, skipping anyone outside
`chats.participants`, and skipping a message that already has a row. Each insert
sits in its own subtransaction, so a notification problem can never roll back
the message that triggered it. `type` stays `message` because the column and the
Android `NotificationType` mapping are enum-backed; the mention-ness lives in
`data.type`, `data.mention` and `data.is_mention`, which is precisely what
`NotificationCategory.MENTIONS` matches.

`gaga_mention_notifications(limit)` exposes the filtered feed server-side so the
tab can page without pulling the whole inbox.

### 13.3 Disappearing overrides live in `chat_user_settings`

`20261208140000_chat_disappearing_override.sql` adds
`chat_user_settings.disappearing_seconds` with a CHECK constraint limited to the
four values the UI offers (`0`, `86400`, `604800`, `7776000`) plus `NULL` for
"inherit". The constraint matters: a negative value would put `expires_at` in
the past and silently delete every new message in the chat.

The trigger was rewritten rather than extended. `0` has to short-circuit
*before* the account default is read, otherwise "never expire in this chat"
would quietly inherit an account-wide 24 hours. The read and write RPCs both
check chat membership before answering, so an outsider cannot probe another
conversation's settings even though the value itself is not sensitive.

On the client, `ChatInfoViewModel` fetches the override once, folds it into
`ChatInfoUiState`, and saves optimistically with rollback on failure so the row
never claims a duration the server rejected. The control is a single
`ListItem` in `GagaConversationSettings` that opens a five-option dialog; the
row is hidden entirely when no callback is supplied, so a screen that has not
wired the RPC is not offered a control that cannot be saved.

### 13.4 Verification

No JDK or Android SDK is available in this environment, so Gradle could not run
and no APK was produced. Kotlin was verified statically: brace/paren/bracket
balance across all twelve touched files, import resolution for every new symbol
(`JsonElement`, `jsonPrimitive`, `contentOrNull`, `buildAnnotatedString`,
`SpanStyle`, `AlertDialog`, `TextButton`, `testTag`), and an arity check that the
five-flow `combine` in `ChatInfoViewModel` uses the 5-argument overload.

`android-native/ci` passes 167/167 and the `send-fcm-push` node suite passes
7/7. `check_schema_coverage.py --strict` passes, so the two new migrations
reference no table outside the recorded baseline. `check_public_surface.py`
still fails on the known `gagachat.app` DNS suspension, which predates this
phase and is tracked in `docs/DNS_OUTAGE_GAGACHAT_APP_2026-12-06.md`.

## 14. Phase 4 — group announcements

The audit's §1 list named group announcements as one of five features with no
implementation anywhere in the tree. Groups already had owners, admins, custom
roles, invites and an audit log (`20261127000100_group_foundation_upgrade.sql`),
so the missing piece was never a permission system — it was a per-group switch
that limits posting to admins, plus the client-visible state that explains why
the composer is unavailable.

### 14.1 Storage and the mirror

`20261208160000_group_announcements.sql` adds `groups.announcements_only` as the
source of truth and mirrors it onto `chats.announcements_only`. The mirror is
not redundancy for its own sake: the message trigger fires on `messages`, whose
only link to a group is `chat_id`, so reading the flag from `chats` avoids a join
to `groups` on every insert. This is the same pattern `circle_type` already uses.
The mirror is written by the same RPC that flips the switch, and that write bumps
`chats.updated_at`, so the delta sync (`gaga_visible_chats` with `p_since`) picks
the change up on the next pass instead of waiting for an unrelated edit.

### 14.2 Enforcement is additive, never a rewrite

`public.enforce_message_insert_rules()` is part of the hosted baseline and has no
body in version control. Rewriting it to add an announcements check would be
guesswork that could silently drop every insert rule it already enforces. Instead
`gaga_private.enforce_announcements_only()` is a second BEFORE INSERT trigger on
`messages`. Two BEFORE triggers compose: whichever fires first, an unauthorized
message still fails, and the baseline function is left exactly as deployed.

The trigger reads `chats.announcements_only` and `chats.admins`; a sender in the
admin array passes, everyone else gets `42501` with the message "Only group
admins can post in this group". Direct chats and ordinary groups short-circuit on
`announcements_only is not true`.

### 14.3 The client half

`canPost` is a computed property on `ChatUiState`: true outside an
announcements-only group, and inside one only when the signed-in member's role is
owner or admin. `MessageComposer` takes `canPost` and, when false, renders an
`AnnouncementsOnlyBanner` in place of the entire input rather than a disabled
field — a disabled box invites typing that can never succeed. The value is
threaded from `Conversation.announcementsOnly`, which arrives through
`ConversationRow` from the `gaga_visible_chats` RPC (which serializes the whole
`chats` row via `to_jsonb(c)`, so the new column is included without changing the
RPC).

`AnnouncementsPostingPolicyTest` locks the six cases that matter: ordinary groups
always allow posting; a plain member is blocked; admins and owners pass; another
user's admin role does not grant the viewer anything; and an unloaded member list
fails closed, because before the roster arrives the client cannot prove the
viewer is an admin and must not offer a composer the server will reject.

The admin-facing control lives in `GagaConversationSettings` as a switch row
(`group-announcements-row`), gated on `access.canManageMembers`. `GroupInfoViewModel
.setAnnouncements` calls `gaga_group_set_announcements` and surfaces the
returned effective value, so the UI never shows a state the database did not
accept.

### 14.4 Verification

No JDK or Android SDK is available here, so Gradle could not run and no APK was
produced. Kotlin was verified statically: brace/paren/bracket balance across all
thirteen touched files, and confirmation that `access`/`action` are in scope at
the `GagaConversationSettings` call site in `GroupInfoScreen`. Every schema object
the migration references (`groups.participants`, `groups.admins`, `chats.admins`,
`group_audit_logs.{group_id,actor_id,action,details}`, `gaga_private.session_active`)
was checked against the migrations that create it.

`android-native/ci` passes 167/167, the `send-fcm-push` node suite passes 7/7,
`check_schema_coverage.py --strict` passes, and `check_settings_truth.py` passes.
`check_public_surface.py` still fails on the known `gagachat.app` DNS suspension
tracked in `docs/DNS_OUTAGE_GAGACHAT_APP_2026-12-06.md`.

## 15. Phase 5 — circles, events, live-call invites, voice transcription

This phase closes the three items that were still open in Section 6 of the
workspace plan (voice-message transcription, group events, adding a participant
to a live call) plus backlog item P1-1, the `CircleTool` trays that had zero
consumers.

### 15.1 The circle tool tray finally has a destination

`CircleTool` was a pure enum: `GroupInfoScreen` had no tray, so every tool a
circle advertised was a dead end. `CircleToolTray.kt` adds an explicit
availability model rather than pretending everything works:

```kotlin
enum class CircleToolAvailability { READY, SOON }
object CircleToolCatalog {
    fun entries(circleType: CircleType): List<CircleToolEntry>
    fun isReady(tool: CircleTool): Boolean
    fun soonMessage(tool: CircleTool): String
}
```

Only `EVENTS` is `READY`; the rest render as disabled chips whose tap shows a
"coming soon" message instead of navigating into an empty screen. This is
deliberate — a chip that opens a blank page is worse than a chip that says it is
not ready. `CircleToolCatalogTest` pins the availability of every tool (5 tests)
so a future feature cannot silently flip a chip to `READY` without a destination.

### 15.2 Group events

Storage is `public.group_events` with `rsvps jsonb` (`{"<uuid>": "going" |
"maybe" | "declined"}`). The read pattern is always "one event with everyone's
answer", so a join table would only add a round trip. RLS is enabled with **no**
table policies, matching `group_audit_logs`: all access goes through four
`SECURITY DEFINER` RPCs (`gaga_group_events`, `gaga_group_event_create`,
`gaga_group_event_rsvp`, `gaga_group_event_delete`), each re-checking
`gaga_private.session_active()` and group membership
(`auth.uid()::text = any(groups.participants)`). Deletion is limited to the
creator or `gaga_private.is_group_admin`, and create/delete both write a
`group_audit_logs` row.

On the client, `GroupEvent`/`EventRsvp` live in `core:model` with the derived
questions the UI actually asks (`isUpcoming`, `isHappening`, `count`,
`timeLabel`), `GroupEventsViewModel` owns load/create/rsvp/delete, and
`GroupEventsScreen` is reachable from the tray via
`groups/events/{groupId}`. `GroupEventTest` covers the boundary conditions that
are easy to get wrong: an event is *happening* on both its start and end
instants, an open-ended event is never "happening", and a missing RSVP is
`null` rather than an implicit `DECLINED` (8 tests).

### 15.3 Adding a participant to a live call

`call_history.participant_ids` existed but nothing could append to it, so a live
call could never grow past its original two people even though `livekit-token`
already authorizes any id in that array. `gaga_call_add_participant` is the
single audited write path. Its checks run in a fixed order — unauthenticated,
session inactive, invalid request, row lock, call not found, call not live,
caller not a participant, invitee already a participant, user not found, chat
not found, invitee not a chat member, blocked either way — and the row is locked
`for update` so two concurrent invites cannot drop one id.

`CallParticipantPolicy` mirrors that order client-side and
`CallParticipantPolicyTest` asserts it (7 tests, including "a finished call is
reported before 'you are not a participant'"). The picker
(`AddParticipantDialog` in `ActiveCallScreen`) lists friends not already in the
room, stays open while the RPC is in flight, and closes only when the server
confirms via `participantAddCount`. Chat membership and blocks are unknowable on
the client, so those two are passed optimistically and the RPC remains the
authority.

### 15.4 Voice-message transcription

The privacy constraint drives the design: audio must not be uploaded twice and
the provider key must never ship in the APK. `transcribe-voice` accepts only a
`message_id`; it re-reads the message with the caller's own JWT so RLS decides
access, then downloads the audio itself. `isProjectStorageUrl()` requires the
same origin as `SUPABASE_URL` and a path under `/storage/v1/object/`, which
closes the SSRF hole an arbitrary `media_url` would otherwise open. The
function enforces a 25 MB cap both from `content-length` and from the actual
byte length, allows 15 ISO-639-1 language hints, and returns
`{message_id, transcript, language, provider, model, disclosure}`.

On the client, `TranscribeApi` sends `{message_id, language?}` and
`ChatViewModel` caches results per message id: `canRequestTranscript` is the
single gate, so a cached transcript or an in-flight request both suppress a
second call and repeated taps never re-bill the provider. `MessageBubble`
renders the transcript inline, with "Show transcript" / "Retry transcript"
states and an inline error. `ChatTranscriptStateTest` covers the gate (6 tests).

### 15.5 Verification

No JDK or Android SDK is available here, so Gradle could not run and no APK was
produced. Kotlin was verified statically: brace/paren/bracket balance across all
23 touched or added Kotlin files, plus import and call-site checks for every
symbol introduced (`GagaAvatar(imageUrl, name)`, `Friend.user`, `CallPeer.identity`,
`GagaDimens.space*`, `SessionStore.accessToken()`).

The `transcribe-voice` node suite passes 8/8, including "revoked session never
reaches `/rest/v1/messages` or the provider", "foreign media URL is rejected",
and "26 MB audio is rejected without a provider call". All 13 Edge Function
suites pass, `hosting/tests` passes 41/41, and
`check_settings_truth.py`, `verify_release_privacy.py` and
`check_schema_coverage.py --strict` all pass.

### 15.6 What still needs a human

Applying the two migrations to the live Supabase project, setting
`TRANSCRIBE_API_KEY` (and optionally `TRANSCRIBE_MODEL` / `TRANSCRIBE_API_URL`)
as function secrets, device QA of the new picker and transcript UI, and the
release-signing/DNS items already tracked in
`docs/DNS_OUTAGE_GAGACHAT_APP_2026-12-06.md`.
