package app.gagachat.core.data.preferences

/**
 * Settings Truth registry (Master Spec §8; issue #205).
 *
 * Every control exposed by the Settings Center must be classified here. A
 * control is [SettingsStatus.LIVE] only when production code consumes the
 * persisted value and changes real behaviour (and, for privacy controls, the
 * backend enforces it). Everything else is [SettingsStatus.PLANNED] and the UI
 * must render it as a non-interactive "Soon" row instead of a fake switch.
 *
 * This file is the single source of truth for
 * `android-native/ci/check_settings_truth.py`, which fails CI when:
 *  - a Settings Center row uses a key that is missing from this registry;
 *  - a LIVE entry has no verifiable consumer symbol outside the settings UI;
 *  - a PLANNED key is wired to an active toggle/choice row.
 *
 * Keep the `SettingsEffect(...)` blocks in the exact shape below so the guard
 * can parse them without a Kotlin compiler.
 */
enum class SettingsStatus { LIVE, PLANNED }

data class SettingsEffect(
    val key: String,
    val status: SettingsStatus,
    val consumer: String,
)

object SettingsEffects {

    val all: List<SettingsEffect> = listOf(
        SettingsEffect(
            key = "ai.allowConversations",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "ai.chatToAction",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "ai.dailySummary",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "ai.detectionLanguage",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "ai.enabled",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "ai.personalization",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "ai.priorityRecommendations",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "ai.responseLanguage",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "ai.suggestedReplies",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "ai.summarize",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "backup.schedule",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "calls.bluetooth",
            status = SettingsStatus.LIVE,
            consumer = "CallViewModel.observeCallPreferences -> LiveKitCallManager.bluetoothBehaviour",
        ),
        SettingsEffect(
            key = "calls.callWaiting",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "calls.lowDataMode",
            status = SettingsStatus.LIVE,
            consumer = "CallViewModel.observeCallPreferences -> LiveKitCallManager.lowDataMode",
        ),
        SettingsEffect(
            key = "calls.mirrorSelfView",
            status = SettingsStatus.LIVE,
            consumer = "CallViewModel.observeCallPreferences -> ActiveCallScreen local preview",
        ),
        SettingsEffect(
            key = "calls.missedFollowUp",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "calls.noiseCancellation",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "calls.qualityWarnings",
            status = SettingsStatus.LIVE,
            consumer = "CallViewModel.observeCallPreferences -> ActiveCallScreen ConnectionQualityPill",
        ),
        SettingsEffect(
            key = "calls.speakerDefault",
            status = SettingsStatus.LIVE,
            consumer = "CallViewModel.observeCallPreferences -> LiveKitCallManager.defaultSpeakerOn and defaultAudioRoute",
        ),
        SettingsEffect(
            key = "calls.unknownCallers",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "chats.autoTranslate",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "chats.disappearingDefault",
            status = SettingsStatus.LIVE,
            consumer = "SettingsCenterPreferences.setDisappearingDefault -> rpc/gaga_save_chat_defaults",
        ),
        SettingsEffect(
            key = "chats.enterToSend",
            status = SettingsStatus.LIVE,
            consumer = "ChatViewModel.enterToSend",
        ),
        SettingsEffect(
            key = "chats.linkPreviews",
            status = SettingsStatus.LIVE,
            consumer = "ChatViewModel.linkPreviewsEnabled",
        ),
        SettingsEffect(
            key = "chats.saveToGallery",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "chats.typingIndicator",
            status = SettingsStatus.LIVE,
            consumer = "MessageRepository.sendTyping -> AccountPrivacy.typingIndicator",
        ),
        SettingsEffect(
            key = "comingSoon.business.notify",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "comingSoon.delivery.notify",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "comingSoon.premium.notify",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "dashboard.currency",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "dashboard.dateFormat",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "dashboard.defaultTab",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "dashboard.density",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "dashboard.recommended",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "dashboard.rememberFilter",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "dashboard.welcomeSummary",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "devices.conflictPolicy",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "devices.reminderDevice",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "devices.syncPreferences",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "devices.syncToday",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "devices.wipeOnSignOut",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "network.adaptiveVideo",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "network.backgroundSync",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "network.dataSaver",
            status = SettingsStatus.LIVE,
            consumer = "MediaRepository.shouldDeferMediaUpload",
        ),
        SettingsEffect(
            key = "network.optimizeCalls",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "network.qualityIndicator",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "network.retryUploads",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "network.wifiOnlyUploads",
            status = SettingsStatus.LIVE,
            consumer = "MediaRepository.shouldDeferMediaUpload",
        ),
        SettingsEffect(
            key = "people.autoRejectRepeated",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "people.confirmRemoveFriend",
            status = SettingsStatus.LIVE,
            consumer = "PeopleViewModel.confirmRemoveFriend -> PeopleScreen and ChatInfoScreen",
        ),
        SettingsEffect(
            key = "people.contactSync",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "people.favoriteAlerts",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "people.inviteWithApproval",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "people.privateNicknames",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "people.requestExpiry",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "people.requestPolicy",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "people.searchable.email",
            status = SettingsStatus.LIVE,
            consumer = "AccountPrivacyController.savePrivacy -> gaga_save_privacy",
        ),
        SettingsEffect(
            key = "people.searchable.phone",
            status = SettingsStatus.LIVE,
            consumer = "AccountPrivacyController.savePrivacy -> gaga_save_privacy",
        ),
        SettingsEffect(
            key = "people.searchable.username",
            status = SettingsStatus.LIVE,
            consumer = "AccountPrivacyController.savePrivacy -> gaga_save_privacy",
        ),
        SettingsEffect(
            key = "people.sort",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "routines.dailyGoals",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "routines.eveningReview",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "routines.eveningTime",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "routines.focusDuration",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "routines.focusMode",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "routines.habitHistory",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "routines.habitReminders",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "routines.morningBriefing",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "routines.morningTime",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "routines.overdueTasks",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "routines.showProgress",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "routines.weekend",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "routines.weeklyDay",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "routines.weeklyPlanning",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "safe.arrival",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "safe.backgroundLocation",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "safe.checkIn",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "safe.locationAudience",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "safe.locationDuration",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "safe.lowBattery",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "safe.sessionExpiry",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "safe.sharingActive",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "safe.sosDelay",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "search.excludeArchived",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "search.filters",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "search.insideConversations",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "search.keepHistory",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "search.privateShortcuts",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "search.savedMessages",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "search.suggestions",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "trust.messageRequests",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "trust.repeatedInvites",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "trust.scamWarnings",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "trust.securityAlerts",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "trust.spamFilter",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "trust.unknownCallers",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "trust.urlWarnings",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "widgets.createReminder",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "widgets.favoriteContact",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "widgets.hideSensitive",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "widgets.lockScreenPrivacy",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "widgets.newChat",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "widgets.notificationActions",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "widgets.pinnedCircle",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "widgets.quickExpense",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "widgets.quickSos",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "widgets.reminders",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "widgets.tasks",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
        SettingsEffect(
            key = "widgets.today",
            status = SettingsStatus.PLANNED,
            consumer = "No production consumer yet",
        ),
    )

    private val byKey: Map<String, SettingsEffect> = all.associateBy { it.key }

    fun effect(key: String): SettingsEffect? = byKey[key]

    /** Unknown keys are treated as planned: never expose an unregistered control. */
    fun isLive(key: String?): Boolean =
        key != null && byKey[key]?.status == SettingsStatus.LIVE

    fun liveKeys(): Set<String> =
        all.asSequence().filter { it.status == SettingsStatus.LIVE }.map { it.key }.toSet()
}
