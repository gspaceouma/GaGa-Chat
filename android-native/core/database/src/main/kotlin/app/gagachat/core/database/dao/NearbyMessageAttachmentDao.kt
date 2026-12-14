package app.gagachat.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.gagachat.core.database.entity.NearbyMessageAttachmentEntity

@Dao
interface NearbyMessageAttachmentDao {
    /**
     * Inserts an already-verified album in one transaction, preserving order.
     *
     * Retries are idempotent only when the complete persisted manifest matches.
     * IGNORE alone is insufficient: it can silently accept a partial/conflicting
     * insert, so the rows are read back and compared before the transaction commits.
     */
    @Transaction
    suspend fun insertAlbum(attachments: List<NearbyMessageAttachmentEntity>) {
        require(attachments.isNotEmpty()) { "A nearby album must contain at least one attachment." }
        val clientMessageIds = attachments.map { it.clientMessageId }.distinct()
        require(clientMessageIds.size == 1 && clientMessageIds.single().isNotBlank()) {
            "All album attachments must belong to one message."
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

        val clientMessageId = clientMessageIds.single()
        val expected = attachments.sortedBy { it.position }
        val existing = getForMessage(clientMessageId)
        if (existing.isNotEmpty()) {
            check(existing == expected) {
                "Nearby album retry does not match the previously persisted attachment manifest."
            }
            return
        }

        insertAll(expected)
        val persisted = getForMessage(clientMessageId)
        check(persisted == expected) {
            "Nearby album was only partially persisted or conflicts with existing attachment IDs."
        }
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
