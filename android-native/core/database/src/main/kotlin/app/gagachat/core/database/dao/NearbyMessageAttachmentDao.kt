package app.gagachat.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.gagachat.core.database.entity.NearbyMessageAttachmentEntity

@Dao
interface NearbyMessageAttachmentDao {
    /** Inserts an already-verified album in one transaction, preserving order. */
    @Transaction
    suspend fun insertAlbum(attachments: List<NearbyMessageAttachmentEntity>) {
        require(attachments.isNotEmpty()) { "A nearby album must contain at least one attachment." }
        val messageIds = attachments.map { it.clientMessageId }.distinct()
        require(messageIds.size == 1) { "All album attachments must belong to one message." }
        require(attachments.map { it.position }.distinct().size == attachments.size) {
            "Nearby album attachment positions must be unique."
        }
        require(attachments.all { it.position >= 0 && it.sizeBytes > 0L && it.sha256.matches(Regex("[0-9a-fA-F]{64}")) }) {
            "Nearby album attachment metadata is invalid."
        }
        insertAll(attachments)
    }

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
