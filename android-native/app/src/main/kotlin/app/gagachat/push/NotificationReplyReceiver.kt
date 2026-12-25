package app.gagachat.push

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import app.gagachat.core.data.repository.MessageRepository
import app.gagachat.core.data.repository.UserRepository
import app.gagachat.core.network.session.SessionStore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Handles the notification actions attached to a message notification:
 * inline reply and mark-read. It runs off the main thread and finishes its
 * `goAsync` token once the local-first send pipeline has accepted the message,
 * so the notification action never blocks the system UI.
 */
@AndroidEntryPoint
class NotificationReplyReceiver : BroadcastReceiver() {

    @Inject lateinit var messages: MessageRepository
    @Inject lateinit var users: UserRepository
    @Inject lateinit var sessionStore: SessionStore

    override fun onReceive(context: Context, intent: Intent) {
        val conversationId = intent.getStringExtra(EXTRA_CONVERSATION_ID) ?: return
        val action = intent.action ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val userId = sessionStore.userId() ?: return@launch
                when (action) {
                    ACTION_REPLY -> {
                        val text = RemoteInput.getResultsFromIntent(intent)
                            ?.getCharSequence(EXTRA_REPLY)
                            ?.toString()
                            ?.trim()
                            ?: return@launch
                        if (text.isEmpty()) return@launch
                        val me = users.observeUser(userId).first()
                        messages.sendText(
                            conversationId = conversationId,
                            senderId = userId,
                            senderName = me?.displayLabel,
                            senderAvatar = me?.avatar,
                            text = text,
                        )
                        // The reply is now in the local outbox; drop the stale
                        // notification so the user is not shown it again.
                        NotificationHelper.cancelConversation(context, conversationId)
                    }
                    ACTION_MARK_READ -> {
                        messages.markRead(conversationId, userId)
                        NotificationHelper.cancelConversation(context, conversationId)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REPLY = "app.gagachat.push.ACTION_REPLY"
        const val ACTION_MARK_READ = "app.gagachat.push.ACTION_MARK_READ"
        const val EXTRA_CONVERSATION_ID = "conversation_id"
        const val EXTRA_REPLY = "reply_text"
    }
}
