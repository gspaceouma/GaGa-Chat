package app.gagachat.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A verified local attachment belonging to one nearby-relayed chat message.
 * Rows are ordered by [position]; the parent message remains the single chat
 * timeline item for the entire album.
 */
@Entity(
    tableName = "nearby_message_attachments",
    foreignKeys = [
        ForeignKey(
            entity = MessageEntity::class,
            parentColumns = ["clientMessageId"],
            childColumns = ["clientMessageId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["clientMessageId", "position"], unique = true),
        Index(value = ["clientMessageId"]),
    ],
)
data class NearbyMessageAttachmentEntity(
    @PrimaryKey val id: String,
    val clientMessageId: String,
    val position: Int,
    val localPath: String,
    val mime: String,
    val sizeBytes: Long,
    val sha256: String,
    val createdAtEpochMillis: Long,
)
