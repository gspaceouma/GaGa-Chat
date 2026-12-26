package app.gagachat.push

import app.gagachat.core.common.util.AppLogger
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

/**
 * The app's FCM entry point (PDF §8 / Master Spec §C — notifications).
 *
 * All push interpretation is delegated to PushPayload and PushHandler. Incoming
 * call pushes are admitted through expedited WorkManager work so the server
 * validation and notification post can finish beyond FCM's short callback window.
 */
@AndroidEntryPoint
class GagaFirebaseMessagingService : FirebaseMessagingService() {

    @Inject
    lateinit var pushHandler: PushHandler

    @Inject
    lateinit var tokenRegistrar: PushTokenRegistrar

    @Inject
    lateinit var logger: AppLogger

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val payload = PushPayload.from(data)

        if (payload.isIncomingCall) {
            // A call without its server call id cannot be validated or answered.
            // Do not enqueue an unkeyed job that could collide with another invite.
            val callId = payload.callId ?: return
            val workInput = androidx.work.Data.Builder()
                .putLong("received_at", System.currentTimeMillis())
                .apply { data.forEach { (key, value) -> putString(key, value) } }
                .build()
            val work = androidx.work.OneTimeWorkRequestBuilder<ValidatedCallPushWorker>()
                .setInputData(workInput)
                .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()

            // WorkManager KEEP now deduplicates camelCase and legacy snake_case
            // pushes against the same trimmed call id.
            androidx.work.WorkManager.getInstance(this).enqueueUniqueWork(
                "call-push:$callId",
                androidx.work.ExistingWorkPolicy.KEEP,
                work,
            )
            return
        }

        val title = message.notification?.title
        val body = message.notification?.body
        try {
            runBlocking {
                withTimeout(4_000L) {
                    pushHandler.handle(data = data, notificationTitle = title, notificationBody = body)
                }
            }
        } catch (error: Exception) {
            logger.w("GagaFCM", "Could not display push notification", error)
        }
    }

    /** FCM rotates tokens at will; refresh the binding for the signed-in device. */
    override fun onNewToken(token: String) {
        if (token.isBlank()) return
        tokenRegistrar.enqueueRegistration()
    }
}
