package app.gagachat.feature.calls.call

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.gagachat.core.common.diagnostics.BackgroundFailureMonitor
import app.gagachat.core.data.call.CallSignalingCoordinator
import app.gagachat.core.data.repository.CallRepository
import app.gagachat.core.model.CallSignal
import app.gagachat.core.model.CallSignalKind
import app.gagachat.core.model.CallStatus
import app.gagachat.feature.calls.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * Foreground service that keeps an in-progress call alive while the app is in the
 * background or the screen is off (§5).
 *
 * It is started only from an accepted/outgoing call with the runtime permissions
 * already granted, and it publishes an ongoing, silent notification with the
 * peer's name, a live chronometer, a mute toggle and an end-call action — so the
 * user never has to hunt for the app to stop a call.
 */
@AndroidEntryPoint
class ActiveCallService : Service() {

    @Inject lateinit var calls: LiveKitCallManager
    @Inject lateinit var callSignaling: CallSignalingCoordinator
    @Inject lateinit var callRepository: CallRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Wall-clock start of the call; drives the notification chronometer. */
    private var startedAt: Long = 0L
    private var peerName: String? = null
    private var isVideo: Boolean = false
    private var activeCallId: String? = null
    private var conversationId: String = ""
    private var localUserId: String? = null
    private var peerUserId: String? = null
    private var isOutgoingCall: Boolean = false
    private var endingCall: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_END -> {
                if (!calls.isActive()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                if (endingCall) return START_NOT_STICKY
                endingCall = true
                scope.launch {
                    val callId = activeCallId
                    val userId = localUserId
                    val peerId = peerUserId ?: calls.peers.value.firstOrNull()?.identity
                    if (!callId.isNullOrBlank() && !userId.isNullOrBlank() && !peerId.isNullOrBlank()) {
                        val hangup = CallSignal(
                            callId = callId,
                            conversationId = conversationId,
                            fromUserId = userId,
                            toUserId = peerId,
                            kind = CallSignalKind.HANGUP,
                            payload = null,
                            createdAt = System.currentTimeMillis(),
                        )
                        // The callee may still be ringing and therefore not yet
                        // subscribed to the per-call topic. Publish to both paths
                        // for outgoing calls; duplicate signals are idempotent.
                        callSignaling.send(hangup)
                        if (isOutgoingCall) callSignaling.ring(peerId, hangup)
                    }
                    val hadPeer = calls.hasConnected
                    val status = if (hadPeer) CallStatus.ENDED else CallStatus.MISSED
                    val durationMs = calls.durationSeconds.value * 1_000L
                    val persisted = !callId.isNullOrBlank() && withTimeoutOrNull(5_000L) {
                        runCatching { callRepository.endCall(callId, status, durationMs) }.isSuccess
                    } == true
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    // This event closes the call UI as well. The persistence flag
                    // prevents the ViewModel from writing a duplicate CALL_EVENT.
                    calls.disconnect(
                        persistedExternally = persisted,
                        notificationAction = true,
                    )
                }
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_MUTE -> {
                // A notification action can outlive the process that owned the
                // LiveKit room. Do not leave a restarted, room-less service (or
                // its stale notification) running when that happens.
                if (!calls.isActive()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                // Toggle off the main thread's critical path; the notification is
                // refreshed once the SDK confirms the new state.
                scope.launch {
                    runCatching {
                        calls.setMicrophoneEnabled(!calls.isMicrophoneEnabled.value)
                    }
                    if (calls.isActive()) {
                        postNotification()
                    } else {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
                return START_STICKY
            }
        }
        // START_STICKY may restart this service with a null intent after Android
        // kills the app process. The LiveKit room is process-owned and cannot be
        // resumed from the notification alone, so remove the stale notification
        // instead of presenting a phantom call.
        if (intent == null && !calls.isActive()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (startedAt == 0L) startedAt = System.currentTimeMillis()
        peerName = intent?.getStringExtra(EXTRA_NAME)?.takeIf { it.isNotBlank() } ?: peerName
        isVideo = intent?.getBooleanExtra(EXTRA_VIDEO, isVideo) ?: isVideo
        activeCallId = intent?.getStringExtra(EXTRA_CALL_ID) ?: activeCallId
        conversationId = intent?.getStringExtra(EXTRA_CONVERSATION_ID) ?: conversationId
        localUserId = intent?.getStringExtra(EXTRA_USER_ID) ?: localUserId
        peerUserId = intent?.getStringExtra(EXTRA_PEER_ID) ?: peerUserId
        isOutgoingCall = intent?.getBooleanExtra(EXTRA_IS_OUTGOING, isOutgoingCall) ?: isOutgoingCall

        createChannel()
        val notification = buildNotification()
        // A foreground-service start can be refused (background start
        // restrictions, revoked mic permission, Doze allow-list changes). If it
        // is, the OS kills the process the moment the app leaves the foreground
        // and the call dies with no trace. Record it and end the call cleanly
        // instead of leaving a zombie notification behind.
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                var types = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
                if (isVideo && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                }
                startForeground(NOTIFICATION_ID, notification, types)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
        if (started.isFailure) {
            BackgroundFailureMonitor.recordServiceFailure(
                service = "ActiveCallService",
                throwable = started.exceptionOrNull(),
                detail = "startForeground refused",
            )
            runCatching { calls.disconnect() }
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Active calls", NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null)
                enableVibration(false)
                description = "Shown while a GaGa call is in progress"
            },
        )
    }

    private fun buildNotification(): android.app.Notification {
        val muted = !calls.isMicrophoneEnabled.value
        val end = PendingIntent.getService(
            this,
            1,
            Intent(this, ActiveCallService::class.java).setAction(ACTION_END),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val mute = PendingIntent.getService(
            this,
            3,
            Intent(this, ActiveCallService::class.java).setAction(ACTION_TOGGLE_MUTE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_call_status)
            .setContentTitle(peerName ?: "GaGa call")
            .setContentText(
                when {
                    muted -> "Muted \u00b7 tap to return to the call"
                    isVideo -> "Video call in progress"
                    else -> "Call in progress"
                },
            )
            .setWhen(startedAt)
            .setUsesChronometer(true)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(
                if (muted) android.R.drawable.ic_lock_silent_mode_off else android.R.drawable.ic_lock_silent_mode,
                if (muted) "Unmute" else "Mute",
                mute,
            )
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "End call", end)
            .apply {
                if (launch != null) {
                    setContentIntent(
                        PendingIntent.getActivity(
                            this@ActiveCallService,
                            2,
                            launch,
                            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                        ),
                    )
                }
            }
            .build()
    }

    /** Re-posts the ongoing notification after an in-service state change. */
    private fun postNotification() {
        runCatching {
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification())
        }
    }

    companion object {
        const val EXTRA_VIDEO = "video"
        const val EXTRA_NAME = "peerName"
        const val EXTRA_CALL_ID = "callId"
        const val EXTRA_CONVERSATION_ID = "conversationId"
        const val EXTRA_USER_ID = "userId"
        const val EXTRA_PEER_ID = "peerId"
        const val EXTRA_IS_OUTGOING = "isOutgoing"
        private const val ACTION_END = "app.gagachat.END_ACTIVE_CALL"
        private const val ACTION_TOGGLE_MUTE = "app.gagachat.TOGGLE_ACTIVE_CALL_MUTE"
        private const val CHANNEL = "gaga_active_call"
        private const val NOTIFICATION_ID = 90032
    }
}
