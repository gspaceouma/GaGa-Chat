package app.gagachat.core.database.dao

import app.gagachat.core.database.entity.MessageEntity
import app.gagachat.core.database.entity.NearbyMessageAttachmentEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyAlbumRetryPolicyTest {
    private fun album(
        conversationId: String = "chat-1",
        senderId: String = "sender-1",
        status: String = "DELIVERED",
    ): MessageEntity = MessageEntity(
        localId = "album-1",
        clientMessageId = "album-1",
        serverMessageId = null,
        conversationId = conversationId,
        senderId = senderId,
        type = "IMAGE",
        text = "Album",
        mediaUrl = null,
        thumbnailUrl = null,
        replyToMessageId = null,
        createdAtClient = 1234L,
        createdAtServer = null,
        sortTimestamp = 1234L,
        status = status,
        editedAt = null,
        deletedAt = null,
        senderName = null,
        senderAvatar = null,
        uploadProgress = null,
        localMediaPath = "/private/album.jpg",
        mediaMime = "image/jpeg",
        mediaSize = 1024L,
        mediaDurationMs = null,
        latitude = null,
        longitude = null,
    )

    @Test
    fun realtimeStatusChangeDoesNotInvalidateStableAlbumRetry() {
        assertTrue(
            nearbyAlbumParentsMatch(
                album(status = "SENT"),
                album(status = "DELIVERED"),
            ),
        )
    }

    @Test
    fun conversationAndSenderStillIdentifyTheAlbumUnambiguously() {
        assertFalse(
            nearbyAlbumParentsMatch(
                album(conversationId = "chat-1"),
                album(conversationId = "chat-2"),
            ),
        )
        assertFalse(
            nearbyAlbumParentsMatch(
                album(senderId = "sender-1"),
                album(senderId = "sender-2"),
            ),
        )
    }
    private fun attachment(localPath: String, sha256: String = "a".repeat(64)) =
        NearbyMessageAttachmentEntity(
            id = "attachment-1",
            clientMessageId = "album-1",
            position = 0,
            localPath = localPath,
            mime = "image/jpeg",
            sizeBytes = 1024L,
            sha256 = sha256,
            createdAtEpochMillis = 1234L,
        )

    @Test
    fun retryManifestAllowsRepairedLocalPathWhenContentIdentityIsUnchanged() {
        assertTrue(
            nearbyAlbumAttachmentManifestsMatch(
                listOf(attachment("/cache/old-missing.jpg")),
                listOf(attachment("/cache/retry-restored.jpg")),
            ),
        )
    }

    @Test
    fun retryManifestRejectsChangedAttachmentContent() {
        assertFalse(
            nearbyAlbumAttachmentManifestsMatch(
                listOf(attachment("/cache/old.jpg")),
                listOf(attachment("/cache/retry.jpg", sha256 = "b".repeat(64))),
            ),
        )
    }

}
