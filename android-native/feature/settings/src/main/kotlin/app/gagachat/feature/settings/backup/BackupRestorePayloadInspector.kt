package app.gagachat.feature.settings.backup

import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Validates a decrypted GAGAPAY1 payload before any restore/import code can see it.
 * This is deliberately an inspection-only stage: it never writes server records.
 */
internal object BackupRestorePayloadInspector {
    data class Preview(
        val accountId: String,
        val pageCount: Int,
        val rowCount: Long,
        val mediaObjectCount: Int,
        val mediaBytes: Long,
        val sections: Map<String, Long>,
        val completedAtEpochMillis: Long,
    )

    fun inspect(file: File, expectedAccountId: String): Preview {
        require(file.isFile && file.length() in 1..MAX_PAYLOAD_BYTES) {
            "The decrypted backup payload is missing or exceeds the safe inspection limit."
        }
        return file.inputStream().buffered().use { inspect(it, expectedAccountId) }
    }

    fun inspect(source: InputStream, expectedAccountId: String): Preview {
        require(expectedAccountId.isNotBlank())
        val input = DataInputStream(source)
        val magic = ByteArray(MAGIC.size).also(input::readFully)
        require(magic.contentEquals(MAGIC)) { "Unsupported GaGa backup payload." }

        var pageCount = 0
        var rowCount = 0L
        var mediaCount = 0
        var mediaBytes = 0L
        var mediaOpen = false
        var summary: Preview? = null
        val sections = linkedMapOf<String, Long>()
        var frames = 0

        while (true) {
            val type = try { input.readUnsignedByte() } catch (_: java.io.EOFException) {
                break
            }
            require(summary == null) { "Backup payload contains data after its summary." }
            require(++frames <= MAX_FRAMES) { "Backup payload contains too many frames." }
            when (type) {
                PAGE_FRAME, MEDIA_METADATA_FRAME, SUMMARY_FRAME -> {
                    require(!mediaOpen) { "A JSON frame interrupted a media object." }
                    val size = input.readInt()
                    require(size in 1..MAX_JSON_FRAME_BYTES) { "Invalid backup JSON frame size." }
                    val bytes = ByteArray(size).also(input::readFully)
                    val json = try { Json.parseToJsonElement(bytes.decodeToString()).jsonObject }
                    finally { bytes.fill(0) }
                    when (type) {
                        PAGE_FRAME -> {
                            val section = json["section"]?.jsonPrimitive?.content
                                ?: error("Backup page omitted its section.")
                            require(section in ALLOWED_SECTIONS) { "Backup contains an unsupported data section." }
                            val rows = json["rows"]?.let { it.jsonArray.size } ?: error("Backup page omitted rows.")
                            val offset = json["offset"]?.jsonPrimitive?.content?.toIntOrNull()
                                ?: error("Backup page omitted its offset.")
                            require(offset >= 0)
                            pageCount++
                            rowCount += rows
                            sections[section] = (sections[section] ?: 0L) + rows
                        }
                        MEDIA_METADATA_FRAME -> {
                            require(json["bucket"]?.jsonPrimitive?.content in ALLOWED_MEDIA_BUCKETS) {
                                "Backup contains a media bucket outside the allowlist."
                            }
                            require(json["object_path"]?.jsonPrimitive?.content?.isNotBlank() == true)
                            require(json["references"]?.jsonArray?.isNotEmpty() == true)
                            mediaOpen = true
                        }
                        SUMMARY_FRAME -> {
                            val accountId = json["account_id"]?.jsonPrimitive?.content
                                ?: error("Backup summary omitted its account identity.")
                            require(accountId == expectedAccountId) {
                                "This backup belongs to a different GaGa account."
                            }
                            val summaryPages = json["page_count"]?.jsonPrimitive?.content?.toIntOrNull()
                                ?: error("Backup summary omitted page count.")
                            val summaryRows = json["row_count"]?.jsonPrimitive?.content?.toLongOrNull()
                                ?: error("Backup summary omitted row count.")
                            val summaryMedia = json["media_object_count"]?.jsonPrimitive?.content?.toIntOrNull()
                                ?: error("Backup summary omitted media count.")
                            val summaryMediaBytes = json["media_bytes"]?.jsonPrimitive?.content?.toLongOrNull()
                                ?: error("Backup summary omitted media size.")
                            val completedAt = json["completed_at_epoch_millis"]?.jsonPrimitive?.content?.toLongOrNull()
                                ?: error("Backup summary omitted completion time.")
                            require(summaryPages == pageCount && summaryRows == rowCount)
                            require(summaryMedia == mediaCount && summaryMediaBytes == mediaBytes)
                            summary = Preview(accountId, pageCount, rowCount, mediaCount, mediaBytes, sections.toMap(), completedAt)
                        }
                    }
                }
                MEDIA_DATA_FRAME -> {
                    require(mediaOpen) { "Media bytes appeared without metadata." }
                    val size = input.readInt()
                    require(size in 1..MEDIA_FRAME_BYTES) { "Invalid backup media frame size." }
                    skipFully(input, size)
                    mediaBytes += size
                    require(mediaBytes <= MAX_MEDIA_BYTES) { "Backup media exceeds the inspection limit." }
                }
                MEDIA_END_FRAME -> {
                    require(mediaOpen) { "Media terminator appeared without an open media object." }
                    mediaOpen = false
                    mediaCount++
                }
                else -> error("Backup payload contains an unknown frame type.")
            }
        }
        require(!mediaOpen) { "Backup payload ended inside a media object." }
        val result = summary ?: error("Backup payload has no authenticated export summary.")
        require(result.pageCount > 0 && input.available() == 0)
        return result
    }

    private fun skipFully(input: DataInputStream, count: Int) {
        var remaining = count
        val buffer = ByteArray(16 * 1024)
        try {
            while (remaining > 0) {
                val read = input.read(buffer, 0, minOf(buffer.size, remaining))
                if (read < 0) throw java.io.EOFException("Backup media frame is truncated.")
                remaining -= read
            }
        } finally {
            buffer.fill(0)
        }
    }

    private val MAGIC = "GAGAPAY1".toByteArray(Charsets.US_ASCII)
    private val ALLOWED_MEDIA_BUCKETS = setOf("chat-media", "voice-messages")
    private val ALLOWED_SECTIONS = setOf(
        "profile", "user_profile", "privacy_settings", "notification_preferences", "user_settings",
        "chats", "chat_user_settings", "chat_preferences", "chat_reads", "chat_hidden_users",
        "chat_pinned_messages", "friendships", "friend_requests", "blocked_users", "favorite_friends",
        "group_memberships", "group_join_requests", "saved_messages", "message_drafts", "notifications",
        "call_history", "scheduled_messages", "groups", "messages",
    )
    private const val PAGE_FRAME = 1
    private const val MEDIA_METADATA_FRAME = 2
    private const val MEDIA_DATA_FRAME = 3
    private const val MEDIA_END_FRAME = 4
    private const val SUMMARY_FRAME = 5
    private const val MAX_JSON_FRAME_BYTES = 2 * 1024 * 1024
    private const val MEDIA_FRAME_BYTES = 64 * 1024
    private const val MAX_MEDIA_BYTES = 10L * 1024 * 1024 * 1024
    private const val MAX_PAYLOAD_BYTES = 11L * 1024 * 1024 * 1024
    private const val MAX_FRAMES = 200_000
}
