package app.gagachat.transport

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/**
 * Versioned control frame describing one atomic nearby image album.
 * The receiver must collect and verify every item before publishing a message.
 */
@Serializable
data class NearbyMediaAlbumItem(
    val position: Int,
    val transferId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    /** Lowercase SHA-256 hex digest. */
    val sha256Hex: String,
) {
    init {
        require(position >= 0)
        require(runCatching { java.util.UUID.fromString(transferId) }.isSuccess)
        require(fileName == NearbyMediaTransferCodec.safeFileName(fileName))
        require(NearbyMediaTransferCodec.isAllowedMime(mimeType))
        require(mimeType.lowercase().startsWith("image/"))
        require(sizeBytes in 1..NearbyMediaAlbumManifest.MAX_TOTAL_BYTES)
        require(sha256Hex.matches(Regex("[0-9a-f]{64}")))
    }
}

@Serializable
data class NearbyMediaAlbumManifest(
    val protocolVersion: Int = 1,
    val kind: String = "MEDIA_ALBUM",
    val clientMessageId: String,
    val conversationId: String,
    val senderUserId: String,
    val recipientUserId: String,
    val sentAtEpochMillis: Long,
    val caption: String? = null,
    val items: List<NearbyMediaAlbumItem>,
) {
    init {
        require(kind == "MEDIA_ALBUM")
        require(clientMessageId.isNotBlank() && clientMessageId.length <= 128)
        require(conversationId.isNotBlank() && conversationId.length <= 128)
        require(senderUserId.isNotBlank() && senderUserId.length <= 128)
        require(recipientUserId.isNotBlank() && recipientUserId.length <= 128)
        require(sentAtEpochMillis > 0)
        require(caption == null || caption.length <= NearbyMediaTransferEnvelope.MAX_CAPTION_CHARS)
        require(items.size in 2..MAX_ITEMS)
        require(items.map { it.position } == items.indices.toList()) {
            "Nearby album positions must be contiguous and ordered."
        }
        require(items.map { it.transferId }.toSet().size == items.size) {
            "Nearby album transfer IDs must be unique."
        }
        require(items.sumOf { it.sizeBytes } <= MAX_TOTAL_BYTES) {
            "Nearby album exceeds the 50 MiB aggregate limit."
        }
    }

    companion object {
        const val MAX_ITEMS = 20
        const val MAX_TOTAL_BYTES = 50L * 1024L * 1024L
        const val MAX_MANIFEST_BYTES = 16 * 1024
    }
}

object NearbyMediaAlbumCodec {
    private val json = Json { ignoreUnknownKeys = false; encodeDefaults = true }

    fun encode(value: NearbyMediaAlbumManifest): ByteArray =
        json.encodeToString(value).toByteArray(Charsets.UTF_8).also {
            require(it.size <= NearbyMediaAlbumManifest.MAX_MANIFEST_BYTES) {
                "Nearby album manifest is too large."
            }
        }

    fun decode(bytes: ByteArray): NearbyMediaAlbumManifest {
        require(bytes.isNotEmpty() && bytes.size <= NearbyMediaAlbumManifest.MAX_MANIFEST_BYTES) {
            "Nearby album manifest is too large."
        }
        return json.decodeFromString<NearbyMediaAlbumManifest>(bytes.toString(Charsets.UTF_8)).also {
            require(it.protocolVersion == 1 && it.kind == "MEDIA_ALBUM") {
                "Unsupported nearby album protocol."
            }
        }
    }
}
