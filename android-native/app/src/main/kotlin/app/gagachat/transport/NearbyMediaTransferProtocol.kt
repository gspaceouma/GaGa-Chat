package app.gagachat.transport

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/**
 * Authenticated-session metadata contract for a nearby media transfer.
 *
 * NearbySessionRunner sends this JSON control envelope in its own
 * NearbySecureChannel frame immediately before the GMED manifest. The secure
 * channel authenticates the transport peer; these fields bind the transfer to
 * the same GaGa conversation and stable message ID used by the normal sync path.
 * A receipt is returned only after the receiver verifies the digest and persists
 * the message through MessageRepository.
 */
@Serializable
data class NearbyMediaTransferEnvelope(
    val protocolVersion: Int = 1,
    val transferId: String,
    val clientMessageId: String,
    val conversationId: String,
    val senderUserId: String,
    val recipientUserId: String,
    val sentAtEpochMillis: Long,
    val messageType: String,
    val caption: String? = null,
    val durationMs: Long? = null,
) {
    init {
        require(runCatching { java.util.UUID.fromString(transferId) }.isSuccess)
        require(clientMessageId.isNotBlank() && clientMessageId.length <= 128)
        require(conversationId.isNotBlank() && conversationId.length <= 128)
        require(senderUserId.isNotBlank() && senderUserId.length <= 128)
        require(recipientUserId.isNotBlank() && recipientUserId.length <= 128)
        require(messageType in SUPPORTED_MESSAGE_TYPES)
        require(caption == null || caption.length <= MAX_CAPTION_CHARS)
        require(durationMs == null || durationMs in 0..MAX_DURATION_MS)
    }

    companion object {
        const val MAX_CAPTION_CHARS = 4_000
        const val MAX_DURATION_MS = 24L * 60L * 60L * 1_000L
        val SUPPORTED_MESSAGE_TYPES = setOf("IMAGE", "VIDEO", "AUDIO", "FILE")
    }
}

/**
 * Receipt emitted only after the receiving device has verified and persisted
 * the attachment under its original clientMessageId.
 */
@Serializable
data class NearbyMediaTransferAck(
    val protocolVersion: Int = 1,
    val kind: String = "MEDIA_ACK",
    val transferId: String,
    val clientMessageId: String,
    val accepted: Boolean,
    val reason: String? = null,
) {
    init {
        require(runCatching { java.util.UUID.fromString(transferId) }.isSuccess)
        require(clientMessageId.isNotBlank() && clientMessageId.length <= 128)
        require(kind == "MEDIA_ACK")
        require(reason == null || reason.length <= MAX_REASON_CHARS)
    }

    companion object {
        const val MAX_REASON_CHARS = 180
    }
}

/** Strict JSON codec for transfer metadata and receipts; unknown fields are rejected. */
object NearbyMediaTransferCodec {
    private val json = Json { ignoreUnknownKeys = false; encodeDefaults = true }
    const val MAX_ENVELOPE_BYTES = 8 * 1024

    fun encode(value: NearbyMediaTransferEnvelope): ByteArray =
        json.encodeToString(value).toByteArray(Charsets.UTF_8).also {
            require(it.size <= MAX_ENVELOPE_BYTES) { "Nearby media metadata is too large." }
        }

    fun decode(bytes: ByteArray): NearbyMediaTransferEnvelope {
        require(bytes.isNotEmpty() && bytes.size <= MAX_ENVELOPE_BYTES) {
            "Nearby media metadata is too large."
        }
        return json.decodeFromString<NearbyMediaTransferEnvelope>(bytes.toString(Charsets.UTF_8)).also {
            require(it.protocolVersion == 1) { "Unsupported nearby media protocol." }
        }
    }

    fun encodeAck(value: NearbyMediaTransferAck): ByteArray =
        json.encodeToString(value).toByteArray(Charsets.UTF_8).also {
            require(it.size <= MAX_ENVELOPE_BYTES) { "Nearby media receipt is too large." }
        }

    fun decodeAck(bytes: ByteArray): NearbyMediaTransferAck {
        require(bytes.isNotEmpty() && bytes.size <= MAX_ENVELOPE_BYTES) {
            "Nearby media receipt is too large."
        }
        return json.decodeFromString<NearbyMediaTransferAck>(bytes.toString(Charsets.UTF_8)).also {
            require(it.protocolVersion == 1 && it.kind == "MEDIA_ACK") {
                "Unsupported nearby media receipt."
            }
        }
    }

    /** Keep filenames display-safe and prevent path traversal on every platform. */
    fun safeFileName(value: String): String {
        val leaf = value.substringAfterLast('/').substringAfterLast('\\')
        val safe = leaf.filter { it.isLetterOrDigit() || it in " ._()-" }
            .trim().trim('.').take(120)
        return safe.ifBlank { "nearby-attachment" }
    }

    /** Allow common user media types; reject executable/script and ambiguous types. */
    fun isAllowedMime(value: String): Boolean {
        val mime = value.lowercase().substringBefore(';').trim()
        return (mime.startsWith("image/") && mime in IMAGE_MIMES) ||
            mime in VIDEO_MIMES || mime in AUDIO_MIMES ||
            mime in DOCUMENT_MIMES
    }

    private val IMAGE_MIMES = setOf("image/jpeg", "image/png", "image/webp", "image/heic")
    private val VIDEO_MIMES = setOf("video/mp4", "video/webm", "video/quicktime")
    private val AUDIO_MIMES = setOf("audio/mpeg", "audio/mp4", "audio/aac", "audio/ogg", "audio/wav", "audio/webm")
    private val DOCUMENT_MIMES = setOf(
        "application/pdf", "text/plain",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    )
}
