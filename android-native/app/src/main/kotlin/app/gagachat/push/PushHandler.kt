package app.gagachat.push

import android.content.Context
import app.gagachat.core.data.preferences.SettingsPreferences
import app.gagachat.core.data.updates.AppUpdateRepository
import app.gagachat.core.data.updates.UpdatePreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns an inbound FCM `data` payload into the right notification (PDF \u00a78 /
 * Master Spec \u00a7C \u2014 notifications).
 *
 * This is the single place that decides *what* a push looks like; the transport
 * that delivered it ([GagaFirebaseMessagingService]) stays deliberately thin.
 * Keeping the routing here also means the logic is unit-testable without an
 * Android service, and that a future transport (e.g. a WorkManager-driven
 * fallback) can reuse it unchanged.
 *
 * Every notification respects the user's in-app preferences: if notifications
 * are disabled nothing is posted, and if message sounds are disabled the message
 * notification is silent. Nothing here touches the database directly \u2014 it only
 * posts notifications and records the pending deep link so the UI can react when
 * it comes to the foreground.
 *
 * ## Call pushes and LiveKit
 *
 * LiveKit is a pure media transport and has no concept of "ring this phone", so
 * the incoming-call push is what wakes a backgrounded or killed app. It is sent
 * by `create-call` / `send-fcm-push` as a *data-only* message, which is why
 * the payload (not the notification block) is authoritative here. The tap
 * deep-links into the incoming-call surface, which then asks the server for its
 * own LiveKit access token \u2014 no credential ever travels in the push.
 */
@Singleton
class PushHandler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsPreferences: SettingsPreferences,
    private val sessionStore: app.gagachat.core.network.session.SessionStore,
    private val privacyApi: app.gagachat.core.network.rest.SupabaseRestApi,
    private val updates: AppUpdateRepository,
    private val updatePreferences: UpdatePreferences,
    private val conversationDao: app.gagachat.core.database.dao.ConversationDao,
) {

    /**
     * Routes one push. [notificationTitle]/[notificationBody] are the optional
     * `notification` block values, used only as a fallback when the data payload
     * does not carry its own title/body.
     */
    suspend fun handle(
        data: Map<String, String>,
        notificationTitle: String? = null,
        notificationBody: String? = null,
    ) {
        val currentUser = sessionStore.userId() ?: return
        // FCM's current data-only payload addresses recipients with
        // recipient_user_id. Old clients used user_id/callee_id/recipient_id.
        // Reject conflicting fields AND account-switch leftovers.
        if (!app.gagachat.core.model.PushRecipientPolicy.canDisplay(currentUser, data)) return
        val preview = settingsPreferences.notificationPreview.first()
        val locked = settingsPreferences.appLockEnabled.first()
        val notificationsEnabled = settingsPreferences.notificationsEnabled.first()
        val soundsEnabled = settingsPreferences.messageSoundsEnabled.first()

        val payload = PushPayload.from(data)
        val type = payload.type
        val conversationId = payload.conversationId
        val callId = payload.callId
        val callerName = payload.callerName
        val rawTitle = data["title"] ?: callerName ?: notificationTitle ?: "GaGa Chat"
        val title = if (locked || preview == app.gagachat.core.data.preferences.NotificationPreview.NONE) "GaGa Chat" else rawTitle
        val body = if (!locked && preview == app.gagachat.core.data.preferences.NotificationPreview.FULL) data["body"] ?: data["message_preview"] ?: notificationBody ?: "New message" else "Open GaGa to view"
        val isVideo = payload.isVideo
        val isGroup = payload.isGroup

        when (type) {
            "app_update" -> {
                // FCM is only a wake-up hint. Trust the first-party registry,
                // not any version or APK URL from the incoming push. Share the
                // same dedup/dismiss preference as periodic background checks.
                if (!updatePreferences.autoCheckEnabled.first()) return
                val available = updates.availableUpdate(force = true) ?: return
                if (!updatePreferences.shouldNotify(available.versionCode)) return
                val posted = NotificationHelper.showAppUpdate(
                    context = context,
                    versionName = available.versionName,
                    required = available.required,
                    notificationsEnabled = notificationsEnabled,
                )
                if (posted) updatePreferences.markNotified(available.versionCode)
            }
            "call", "incoming_call" -> {
                if (callId == null || !privacyApi.validateIncomingCall(callId, data["caller_id"] ?: data["callerId"])) return
                if (conversationId != null) {
                    if (androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                        PendingDeepLink.set(app.gagachat.feature.calls.navigation.CallRoutes.incomingCall(conversationId, callId, isVideo))
                        return
                    }
                    NotificationHelper.showIncomingCall(
                        context = context,
                        conversationId = conversationId,
                        callId = callId,
                        soundEnabled = settingsPreferences.callSoundsEnabled.first(),
                        vibrationEnabled = settingsPreferences.callVibrationEnabled.first(),
                        callerName = title,
                        isVideo = isVideo,
                        notificationsEnabled = notificationsEnabled,
                    )
                }
            }

            "call_cancel", "call_ended" -> {
                conversationId?.let { NotificationHelper.cancelIncomingCall(context, it) }
            }

            "missed_call" -> {
                NotificationHelper.showMissedCall(
                    context = context,
                    conversationId = conversationId ?: title,
                    callerName = title,
                    isVideo = isVideo,
                    notificationsEnabled = notificationsEnabled,
                )
            }

            "friend_request", "friend_accepted", "friend" -> {
                NotificationHelper.showGeneral(
                    context = context,
                    id = (data["notification_id"] ?: data["request_id"] ?: conversationId ?: title).hashCode(),
                    title = title,
                    body = body,
                    route = if (type == "friend_accepted") "friends" else "requests",
                    friendEvent = true,
                    soundEnabled = soundsEnabled,
                    notificationsEnabled = notificationsEnabled,
                )
            }

            "security" -> {
                NotificationHelper.showGeneral(
                    context = context,
                    id = (data["id"] ?: title).hashCode(),
                    title = title,
                    body = body,
                    route = "security",
                    security = true,
                    soundEnabled = true,
                    notificationsEnabled = notificationsEnabled,
                )
            }

            else -> {
                if (conversationId != null) {
                    // A muted conversation is silent and produces no notification,
                    // matching the in-app mute switch the user set in Home/Chat.
                    val muted = conversationDao.getById(conversationId)?.isMuted == true
                    if (!PushNotificationPolicy.shouldPostMessage(muted, notificationsEnabled)) return
                    NotificationHelper.showMessage(
                        context = context,
                        conversationId = conversationId,
                        title = title,
                        body = body,
                        isGroup = isGroup,
                        soundEnabled = soundsEnabled,
                        notificationsEnabled = notificationsEnabled,
                        messageId = data["messageId"] ?: data["message_id"],
                        senderName = data["senderName"] ?: data["sender_name"] ?: title,
                        senderAvatar = data["senderAvatar"] ?: data["sender_avatar"],
                    )
                }
            }
        }
    }
}

/**
 * Pure decision helpers for push routing, kept separate from the Android
 * dependencies so they can be unit-tested without a device.
 */
internal object PushNotificationPolicy {
    /** A message notification is posted only when enabled and not muted. */
    fun shouldPostMessage(isMuted: Boolean, notificationsEnabled: Boolean): Boolean =
        notificationsEnabled && !isMuted
}
