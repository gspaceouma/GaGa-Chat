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
import app.gagachat.feature.calls.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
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

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Wall-clock start of the call; drives the notification chronometer. */
    private var startedAt: Long = 0L
    private var peerName: String? = null
    private var isVideo: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android may recreate a START_STICKY service with a null intent after
        // process death. A LiveKit Room is process-local, so never resurrect a
        // call notification unless the media room still exists in this process.
        if (intent == null) {
            if (!calls.isActive()) {
                stopSelf(startId)
                return START_NOT_STICKY
            }
            startedAt = System.currentTimeMillis() - calls.durationSeconds.value * 1_000L
            peerName = calls.peers.value.firstOrNull()?.name
            isVideo = calls.diagnostics.value.isVideo
        }
        when (intent?.action) {
            ACTION_END -> {
                calls.disconnect(initiatedLocally = false)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_MUTE -> {
                // Toggle off the main thread's critical path; the notification is
                // refreshed once the SDK confirms the new state.
                scope.launch {
                    try {
                        calls.setMicrophoneEnabled(!calls.isMicrophoneEnabled.value)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Keep the existing route and let the notification remain usable.
                    }
                    postNotification()
                }
                return START_STICKY
            }
        }
        if (startedAt == 0L) startedAt = System.currentTimeMillis()
        peerName = intent?.getStringExtra(EXTRA_NAME)?.takeIf { it.isNotBlank() } ?: peerName
        isVideo = intent?.getBooleanExtra(EXTRA_VIDEO, isVideo) ?: isVideo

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
        private const val ACTION_END = "app.gagachat.END_ACTIVE_CALL"
        private const val ACTION_TOGGLE_MUTE = "app.gagachat.TOGGLE_ACTIVE_CALL_MUTE"
        private const val CHANNEL = "gaga_active_call"
        private const val NOTIFICATION_ID = 90032
    }
}
