package app.gagachat.feature.settings.backup

import app.gagachat.core.network.config.SupabaseConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.DataOutputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Serializes the paginated account export and its authorized private media into a
 * framed plaintext stream. The caller must pipe this stream directly into
 * StreamingBackupArchiveCodec.encode; it must never be written to persistent
 * plaintext storage.
 *
 * Frame types: 1 = JSON page, 2 = media metadata, 3 = media byte chunk,
 * 4 = end of media object, 5 = final export summary.
 */
internal class StreamingBackupPayloadWriter(
    private val pageClient: PaginatedBackupExportClient,
    private val mediaDownloader: BackupMediaDownloader,
    private val supabaseConfig: SupabaseConfig,
) {
    data class Summary(
        val accountId: String,
        val pageCount: Int,
        val rowCount: Long,
        val mediaObjectCount: Int,
        val mediaBytes: Long,
        val completedAtEpochMillis: Long,
    )

    suspend fun write(
        destination: OutputStream,
        callerAccessToken: String,
        expectedAccountId: String,
    ): Summary {
        val output = DataOutputStream(destination)
        output.write(MAGIC)
        val seenMedia = HashSet<String>()
        var mediaObjectCount = 0
        var mediaBytes = 0L

        val export = pageClient.export(callerAccessToken, expectedAccountId) { page ->
            writeJsonFrame(output, PAGE_FRAME, buildJsonObject {
                put("section", page.section)
                put("offset", page.offset)
                put("rows", page.rows)
                put("section_complete", page.sectionComplete)
                put("export_complete", page.exportComplete)
            })

            page.mediaManifest.forEach { element ->
                val manifest = element.jsonObject
                val bucket = manifest.requiredString("bucket")
                val objectPath = manifest.requiredString("object_path")
                require(bucket == "chat-media" || bucket == "voice-messages") {
                    "The export returned a media bucket outside the backup allowlist."
                }
                val references = manifest["references"]?.jsonArray
                    ?: error("The media manifest omitted its message references.")
                require(references.isNotEmpty()) { "The media manifest has no eligible source message." }
                val senders = references.map { it.jsonObject.requiredString("sender_id") }.distinct()
                require(senders.size == 1) { "The media manifest has ambiguous ownership." }
                val senderId = senders.single()
                val key = "$bucket:$objectPath"
                if (!seenMedia.add(key)) return@forEach
                require(mediaObjectCount < MAX_MEDIA_OBJECTS) {
                    "The account contains too many media objects for one backup."
                }

                val metadata = buildJsonObject {
                    put("bucket", bucket)
                    put("object_path", objectPath)
                    put("references", references)
                }
                writeJsonFrame(output, MEDIA_METADATA_FRAME, metadata)

                val mediaSink = ChunkedMediaFrameOutputStream(output)
                val durableUrl = buildDurableReference(bucket, objectPath)
                val copiedBytes = mediaDownloader.copyAuthorizedMediaToSink(
                    durableUrl = durableUrl,
                    expectedSenderId = senderId,
                    callerAccessToken = callerAccessToken,
                    destination = mediaSink,
                    maxBytes = MAX_MEDIA_OBJECT_BYTES,
                )
                mediaSink.finish()
                mediaBytes += copiedBytes
                require(mediaBytes <= MAX_MEDIA_TOTAL_BYTES) {
                    "The account media exceeds the backup transfer limit."
                }
                mediaObjectCount++
            }
        }

        writeJsonFrame(output, SUMMARY_FRAME, buildJsonObject {
            put("account_id", export.accountId)
            put("page_count", export.pageCount)
            put("row_count", export.totalRows)
            put("media_object_count", mediaObjectCount)
            put("media_bytes", mediaBytes)
            put("completed_at_epoch_millis", export.completedAtEpochMillis)
        })
        output.flush()
        return Summary(
            accountId = export.accountId,
            pageCount = export.pageCount,
            rowCount = export.totalRows,
            mediaObjectCount = mediaObjectCount,
            mediaBytes = mediaBytes,
            completedAtEpochMillis = export.completedAtEpochMillis,
        )
    }

    private fun JsonObject.requiredString(name: String): String =
        this[name]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
            ?: error("The media manifest omitted $name.")

    private fun buildDurableReference(bucket: String, objectPath: String): String {
        val encodedPath = objectPath.split('/').joinToString("/") { segment ->
            URLEncoder.encode(segment, StandardCharsets.UTF_8.name()).replace("+", "%20")
        }
        return "${supabaseConfig.storageUrl.trimEnd('/')}/object/public/$bucket/$encodedPath"
    }

    private fun writeJsonFrame(output: DataOutputStream, type: Int, value: JsonObject) {
        val bytes = Json.encodeToString(JsonObject.serializer(), value).toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_JSON_FRAME_BYTES) { "A backup export frame exceeded its safe size." }
        output.writeByte(type)
        output.writeInt(bytes.size)
        output.write(bytes)
        bytes.fill(0)
    }

    private class ChunkedMediaFrameOutputStream(
        private val output: DataOutputStream,
    ) : OutputStream() {
        private val buffer = ByteArray(MEDIA_FRAME_BYTES)
        private var used = 0
        private var finished = false

        override fun write(value: Int) {
            check(!finished) { "The media frame is already complete." }
            buffer[used++] = value.toByte()
            if (used == buffer.size) flushFrame()
        }

        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            check(!finished) { "The media frame is already complete." }
            require(offset >= 0 && length >= 0 && offset + length <= bytes.size)
            var cursor = offset
            var remaining = length
            while (remaining > 0) {
                val count = minOf(remaining, buffer.size - used)
                bytes.copyInto(buffer, used, cursor, cursor + count)
                used += count
                cursor += count
                remaining -= count
                if (used == buffer.size) flushFrame()
            }
        }

        override fun flush() {
            check(!finished) { "The media frame is already complete." }
            flushFrame()
            output.flush()
        }

        fun finish() {
            check(!finished) { "The media frame is already complete." }
            flushFrame()
            output.writeByte(MEDIA_END_FRAME)
            output.flush()
            finished = true
            buffer.fill(0)
        }

        private fun flushFrame() {
            if (used == 0) return
            output.writeByte(MEDIA_DATA_FRAME)
            output.writeInt(used)
            output.write(buffer, 0, used)
            buffer.fill(0)
            used = 0
        }
    }

    private companion object {
        val MAGIC = "GAGAPAY1".toByteArray(Charsets.US_ASCII)
        const val PAGE_FRAME = 1
        const val MEDIA_METADATA_FRAME = 2
        const val MEDIA_DATA_FRAME = 3
        const val MEDIA_END_FRAME = 4
        const val SUMMARY_FRAME = 5
        const val MAX_JSON_FRAME_BYTES = 2 * 1024 * 1024
        const val MEDIA_FRAME_BYTES = 64 * 1024
        const val MAX_MEDIA_OBJECTS = 10_000
        const val MAX_MEDIA_OBJECT_BYTES = 100L * 1024 * 1024
        const val MAX_MEDIA_TOTAL_BYTES = 10L * 1024 * 1024 * 1024
    }
}
