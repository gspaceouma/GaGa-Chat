package app.gagachat.core.data.repository

import android.content.Context
import app.gagachat.core.common.di.DispatcherProvider
import app.gagachat.core.common.network.NetworkMonitor
import app.gagachat.core.common.result.AppResult
import app.gagachat.core.common.util.IdGenerator
import app.gagachat.core.common.util.TimeProvider
import app.gagachat.core.data.media.MediaCompressor
import app.gagachat.core.data.preferences.SettingsCenterPreferences
import app.gagachat.core.database.dao.MessageDao
import app.gagachat.core.database.dao.UploadDao
import app.gagachat.core.database.entity.PendingUploadEntity
import app.gagachat.core.database.mapper.toEntity
import app.gagachat.core.firebase.FirestoreChatMirror
import app.gagachat.core.model.Message
import app.gagachat.core.model.MessageStatus
import app.gagachat.core.model.MessageType
import app.gagachat.core.network.storage.SupabaseStorageApi
import app.gagachat.sync.outbox.OutboxScheduler
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

/**
 * Regression coverage for the durable media outbox.
 *
 * This simulates a storage connection dropping during an upload and a later
 * WorkManager drain retrying the same durable row. The same upload ID must be
 * reused, and the parent message must be handed to the message outbox once.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MediaUploadRecoveryTest {

    private fun dispatchers(dispatcher: CoroutineDispatcher) = object : DispatcherProvider {
        override val main = dispatcher
        override val io = dispatcher
        override val default = dispatcher
        override val computation = dispatcher
    }

    @Test
    fun transientNetworkFailureKeepsStableUploadIdentityAndRecoversDelivery() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val file = File.createTempFile("gaga-media-retry-", ".jpg").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4, 5))
        }

        try {
            val settings = mockk<SettingsCenterPreferences>()
            coEvery { settings.shouldDeferMediaUpload(any()) } returns false
            val network = mockk<NetworkMonitor>()
            every { network.isCurrentlyMetered() } returns false

            val messageDao = mockk<MessageDao>(relaxed = true)
            val uploadDao = mockk<UploadDao>(relaxed = true)
            val storage = mockk<SupabaseStorageApi>()
            val messageRepository = mockk<MessageRepository>()
            val queuedUpload = PendingUploadEntity(
                uploadId = "upload-stable-1",
                clientMessageId = "client-message-1",
                conversationId = "conversation-1",
                localPath = file.absolutePath,
                mime = "image/jpeg",
                size = file.length(),
                type = MessageType.IMAGE.name,
                progress = 0,
                attempts = 0,
                remoteUrl = null,
                thumbnailUrl = null,
                state = "QUEUED",
            )
            val pendingMessage = Message(
                localId = "client-message-1",
                clientMessageId = "client-message-1",
                conversationId = "conversation-1",
                senderId = "sender-1",
                type = MessageType.IMAGE,
                status = MessageStatus.PENDING,
                localMediaPath = file.absolutePath,
                mediaMime = "image/jpeg",
                mediaSize = file.length(),
            ).toEntity()

            coEvery { messageDao.getByClientMessageId("client-message-1") } returns pendingMessage
            coEvery { uploadDao.forMessage("client-message-1") } returns listOf(queuedUpload)

            // First drain sees the row at start and end, then the second drain
            // sees it at start but no pending rows after successful completion.
            var queueRead = 0
            coEvery { uploadDao.getQueued() } coAnswers {
                queueRead += 1
                if (queueRead <= 3) listOf(queuedUpload) else emptyList()
            }

            every {
                storage.objectPath("sender-1", "upload-stable-1", "jpg")
            } returns "sender-1/upload-stable-1.jpg"
            coEvery {
                storage.uploadFile("sender-1/upload-stable-1.jpg", any(), "image/jpeg", any())
            } throws IOException("simulated network interruption") andThen
                "https://storage.example.test/sender-1/upload-stable-1.jpg"
            coEvery { messageRepository.retry("client-message-1") } returns AppResult.Success(Unit)

            val repository = DefaultMediaRepository(
                context = mockk<Context>(relaxed = true),
                messageDao = messageDao,
                uploadDao = uploadDao,
                storageApi = storage,
                messageRepository = messageRepository,
                idGenerator = mockk<IdGenerator>(relaxed = true),
                timeProvider = mockk<TimeProvider> { every { nowMillis() } returns 10_000L },
                dispatchers = dispatchers(dispatcher),
                outboxScheduler = mockk<OutboxScheduler>(relaxed = true),
                compressor = mockk<MediaCompressor>(relaxed = true),
                settingsCenter = settings,
                networkMonitor = network,
                applicationScope = CoroutineScope(SupervisorJob() + dispatcher),
            )

            val firstAttempt = runCatching { repository.processQueue() }
            assertTrue("The interrupted upload must request a retry", firstAttempt.exceptionOrNull() is IOException)
            coVerify {
                uploadDao.updateState(
                    "upload-stable-1",
                    "QUEUED",
                    1,
                    null,
                    null,
                )
            }

            repository.processQueue()

            // Retry targets the exact same Storage object key, not a duplicate.
            coVerify(exactly = 2) {
                storage.objectPath("sender-1", "upload-stable-1", "jpg")
            }
            coVerify(exactly = 2) {
                storage.uploadFile("sender-1/upload-stable-1.jpg", any(), "image/jpeg", any())
            }
            coVerify(exactly = 1) {
                messageDao.updateMedia(
                    "client-message-1",
                    "https://storage.example.test/sender-1/upload-stable-1.jpg",
                    null,
                )
            }
            coVerify(exactly = 1) { messageRepository.retry("client-message-1") }
            coVerify(exactly = 1) { uploadDao.delete("upload-stable-1") }
            assertEquals(4, queueRead)
        } finally {
            file.delete()
        }
    }
}
