package app.gagachat.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.gagachat.core.database.entity.MessageEntity
import app.gagachat.core.database.entity.NearbyMessageAttachmentEntity
import java.io.File

internal fun nearbyAlbumParentsMatch(
    stored: MessageEntity,
    incoming: MessageEntity,
): Boolean =
    stored.clientMessageId == incoming.clientMessageId &&
        stored.localId == incoming.localId &&
        stored.conversationId == incoming.conversationId &&
        stored.senderId == incoming.senderId &&
        stored.type == incoming.type &&
        stored.createdAtClient == incoming.createdAtClient

internal fun nearbyAlbumAttachmentManifestsMatch(
    stored: List<NearbyMessageAttachmentEntity>,
    incoming: List<NearbyMessageAttachmentEntity>,
): Boolean {
    val old = stored.sortedBy { it.position }
    val new = incoming.sortedBy { it.position }
    return old.size == new.size && old.zip(new).all { (a, b) ->
        a.id == b.id &&
            a.clientMessageId == b.clientMessageId &&
            a.position == b.position &&
            a.mime.equals(b.mime, ignoreCase = true) &&
            a.sizeBytes == b.sizeBytes &&
            a.sha256.equals(b.sha256, ignoreCase = true) &&
            a.createdAtEpochMillis == b.createdAtEpochMillis
    }
}

@Dao
interface NearbyMessageAttachmentDao {
    /**
     * Atomically inserts the one timeline message and its ordered local album.
     * A retry is accepted when the stable parent identity matches, even if realtime
     * sync advanced mutable fields while the nearby transfer was in flight.
     */
    @Transaction
    suspend fun insertMessageAlbum(
        message: MessageEntity,
        attachments: List<NearbyMessageAttachmentEntity>,
    ): Boolean {
        validateAlbum(message.clientMessageId, attachments)
        val inserted = insertMessageIfAbsent(message) != -1L
        val storedMessage = getMessage(message.clientMessageId)
            ?: error("Nearby album parent message was not persisted.")
        check(nearbyAlbumParentsMatch(storedMessage, message)) {
            "Nearby album retry conflicts with the existing parent message."
        }

        val expected = attachments.sortedBy { it.position }
        val existing = getForMessage(message.clientMessageId)
        if (!inserted) {
            if (existing.isEmpty()) {
                insertAll(expected)
                updateParentMedia(
                    message.clientMessageId,
                    message.localMediaPath ?: expected.first().localPath,
                    message.mediaMime ?: expected.first().mime,
                    message.mediaSize ?: expected.sumOf { it.sizeBytes },
                    message.mediaUrls,
                )
            } else {
                check(nearbyAlbumAttachmentManifestsMatch(existing, expected)) {
                    "Nearby album retry does not match the previously persisted attachment manifest."
                }
                val storedFilesAvailable = existing.all { attachment ->
                    val file = File(attachment.localPath)
                    file.isFile && file.canRead() && file.length() == attachment.sizeBytes
                }
                if (!storedFilesAvailable) {
                    // The manifest identity and hashes match the verified retry;
                    // replace stale local paths atomically rather than ACKing a
                    // message whose previous files have disappeared.
                    deleteForMessage(message.clientMessageId)
                    insertAll(expected)
                    updateParentMedia(
                        message.clientMessageId,
                        message.localMediaPath ?: expected.first().localPath,
                        message.mediaMime ?: expected.first().mime,
                        message.mediaSize ?: expected.sumOf { it.sizeBytes },
                        message.mediaUrls,
                    )
                }
            }
            check(nearbyAlbumAttachmentManifestsMatch(getForMessage(message.clientMessageId), expected)) {
                "Nearby album was only partially persisted or conflicts with existing attachment IDs."
            }
            return false
        }

        insertAll(expected)
        check(getForMessage(message.clientMessageId) == expected) {
            "Nearby album was only partially persisted or conflicts with existing attachment IDs."
        }
        return true
    }

    /** Inserts a parent only when its local ID or stable client ID is unused. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessageIfAbsent(message: MessageEntity): Long

    @Query("SELECT * FROM messages WHERE clientMessageId = :clientMessageId LIMIT 1")
    suspend fun getMessage(clientMessageId: String): MessageEntity?

    /** Inserts an already-verified album in one transaction, preserving order. */
    @Transaction
    suspend fun insertAlbum(attachments: List<NearbyMessageAttachmentEntity>) {
        validateAlbum(attachments.firstOrNull()?.clientMessageId.orEmpty(), attachments)
        insertAll(attachments.sortedBy { it.position })
        check(getForMessage(attachments.first().clientMessageId) == attachments.sortedBy { it.position }) {
            "Nearby album was only partially persisted or conflicts with existing attachment IDs."
        }
    }

    private fun validateAlbum(
        clientMessageId: String,
        attachments: List<NearbyMessageAttachmentEntity>,
    ) {
        require(clientMessageId.isNotBlank() && attachments.isNotEmpty()) {
            "A nearby album must contain a parent message and at least one attachment."
        }
        require(attachments.all { it.clientMessageId == clientMessageId }) {
            "All album attachments must belong to the parent message."
        }
        require(attachments.map { it.id }.distinct().size == attachments.size) {
            "Nearby album attachment IDs must be unique."
        }
        val positions = attachments.map { it.position }.sorted()
        require(positions == attachments.indices.toList()) {
            "Nearby album attachment positions must be contiguous and start at zero."
        }
        require(
            attachments.all {
                it.localPath.isNotBlank() &&
                    it.mime.isNotBlank() &&
                    it.sizeBytes > 0L &&
                    it.createdAtEpochMillis > 0L &&
                    it.sha256.matches(Regex("[0-9a-fA-F]{64}"))
            },
        ) {
            "Nearby album attachment metadata is invalid."
        }
    }

    @Query(
        "UPDATE messages SET localMediaPath = :localPath, mediaMime = :mime, " +
            "mediaSize = :size, mediaUrls = :mediaUrls WHERE clientMessageId = :clientMessageId",
    )
    suspend fun updateParentMedia(
        clientMessageId: String,
        localPath: String,
        mime: String,
        size: Long,
        mediaUrls: String?,
    )

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(attachments: List<NearbyMessageAttachmentEntity>)

    @Query(
        "SELECT * FROM nearby_message_attachments " +
            "WHERE clientMessageId = :clientMessageId ORDER BY position ASC",
    )
    suspend fun getForMessage(clientMessageId: String): List<NearbyMessageAttachmentEntity>

    @Query("DELETE FROM nearby_message_attachments WHERE clientMessageId = :clientMessageId")
    suspend fun deleteForMessage(clientMessageId: String)
}
