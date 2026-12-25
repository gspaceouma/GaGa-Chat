package app.gagachat.transport

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.UUID

/**
 * Bounded binary framing for media payloads carried inside NearbySecureChannel.
 *
 * This codec deliberately does not open files, write to storage, or mutate chat
 * messages. The caller must authenticate the peer/conversation, stream frames
 * through the encrypted channel, persist to an app-private temporary file, and
 * verify [MediaManifest.sha256] before exposing the attachment.
 */
object NearbyMediaFrame {
    private const val MAGIC = 0x474D4544 // "GMED"
    private const val VERSION: Byte = 1
    private const val MANIFEST = 1
    private const val CHUNK = 2
    const val CHUNK_BYTES = 48 * 1024
    const val MAX_MEDIA_BYTES = 50L * 1024L * 1024L
    const val MAX_NAME_BYTES = 255
    const val MAX_MIME_BYTES = 127
    private const val DIGEST_BYTES = 32
    private const val MANIFEST_FIXED_BYTES = 4 + 1 + 1 + 16 + 8 + 4 + 2 + 1 + DIGEST_BYTES

    data class MediaManifest(
        val transferId: String,
        val fileName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val chunkCount: Int,
        val sha256: ByteArray,
    ) {
        init {
            require(runCatching { UUID.fromString(transferId) }.isSuccess) { "Invalid media transfer ID." }
            require(fileName.isNotBlank() && fileName.toByteArray(Charsets.UTF_8).size <= MAX_NAME_BYTES)
            require(mimeType.isNotBlank() && mimeType.toByteArray(Charsets.UTF_8).size <= MAX_MIME_BYTES)
            require(sizeBytes in 1..MAX_MEDIA_BYTES)
            require(chunkCount == ((sizeBytes + CHUNK_BYTES - 1) / CHUNK_BYTES).toInt())
            require(sha256.size == DIGEST_BYTES)
        }
    }

    data class MediaChunk(val transferId: String, val index: Int, val bytes: ByteArray)

    fun manifest(
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        sha256: ByteArray,
        transferId: String = UUID.randomUUID().toString(),
    ): MediaManifest {
        require(sizeBytes in 1..MAX_MEDIA_BYTES)
        val count = ((sizeBytes + CHUNK_BYTES - 1) / CHUNK_BYTES).toInt()
        return MediaManifest(transferId, fileName, mimeType, sizeBytes, count, sha256.copyOf())
    }

    fun encodeManifest(value: MediaManifest): ByteArray {
        val name = value.fileName.toByteArray(Charsets.UTF_8)
        val mime = value.mimeType.toByteArray(Charsets.UTF_8)
        return ByteBuffer.allocate(MANIFEST_FIXED_BYTES + name.size + mime.size)
            .order(ByteOrder.BIG_ENDIAN)
            .putInt(MAGIC).put(VERSION).put(MANIFEST.toByte())
            .put(uuidBytes(value.transferId)).putLong(value.sizeBytes).putInt(value.chunkCount)
            .putShort(name.size.toShort()).put(name).put(mime.size.toByte())
            .put(mime).put(value.sha256).array()
    }

    fun decodeManifest(frame: ByteArray): MediaManifest {
        require(frame.size in MANIFEST_FIXED_BYTES..(MANIFEST_FIXED_BYTES + MAX_NAME_BYTES + MAX_MIME_BYTES))
        val input = ByteBuffer.wrap(frame).order(ByteOrder.BIG_ENDIAN)
        verifyHeader(input, MANIFEST)
        val id = uuidString(ByteArray(16).also(input::get))
        val size = input.long
        val count = input.int
        val nameLength = input.short.toInt() and 0xffff
        require(nameLength in 1..MAX_NAME_BYTES && input.remaining() >= nameLength + 1 + DIGEST_BYTES)
        val name = ByteArray(nameLength).also(input::get).toString(Charsets.UTF_8)
        val mimeLength = input.get().toInt() and 0xff
        require(mimeLength in 1..MAX_MIME_BYTES && input.remaining() == mimeLength + DIGEST_BYTES)
        val mime = ByteArray(mimeLength).also(input::get).toString(Charsets.UTF_8)
        val digest = ByteArray(DIGEST_BYTES).also(input::get)
        return MediaManifest(id, name, mime, size, count, digest)
    }

    fun encodeChunk(chunk: MediaChunk, expectedChunkCount: Int): ByteArray {
        require(expectedChunkCount > 0 && chunk.index in 0 until expectedChunkCount)
        require(runCatching { UUID.fromString(chunk.transferId) }.isSuccess)
        require(chunk.bytes.isNotEmpty() && chunk.bytes.size <= CHUNK_BYTES)
        if (chunk.index < expectedChunkCount - 1) require(chunk.bytes.size == CHUNK_BYTES)
        return ByteBuffer.allocate(4 + 1 + 1 + 16 + 4 + 4 + chunk.bytes.size)
            .order(ByteOrder.BIG_ENDIAN)
            .putInt(MAGIC).put(VERSION).put(CHUNK.toByte()).put(uuidBytes(chunk.transferId))
            .putInt(chunk.index).putInt(chunk.bytes.size).put(chunk.bytes).array()
    }

    fun decodeChunk(frame: ByteArray, manifest: MediaManifest): MediaChunk {
        require(frame.size in (4 + 1 + 1 + 16 + 4 + 4 + 1)..(4 + 1 + 1 + 16 + 4 + 4 + CHUNK_BYTES))
        val input = ByteBuffer.wrap(frame).order(ByteOrder.BIG_ENDIAN)
        verifyHeader(input, CHUNK)
        val id = uuidString(ByteArray(16).also(input::get))
        require(id == manifest.transferId) { "Media chunk belongs to another transfer." }
        val index = input.int
        val length = input.int
        require(index in 0 until manifest.chunkCount)
        val expectedLength = if (index == manifest.chunkCount - 1) {
            (manifest.sizeBytes - index.toLong() * CHUNK_BYTES).toInt()
        } else CHUNK_BYTES
        require(length == expectedLength && input.remaining() == length) { "Invalid media chunk length." }
        return MediaChunk(id, index, ByteArray(length).also(input::get))
    }

    fun verifyCompletedMedia(bytes: ByteArray, manifest: MediaManifest): Boolean {
        if (bytes.size.toLong() != manifest.sizeBytes) return false
        return MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(bytes), manifest.sha256)
    }

    private fun verifyHeader(input: ByteBuffer, expectedType: Int) {
        require(input.int == MAGIC && input.get() == VERSION && input.get().toInt() == expectedType) {
            "Unsupported nearby media frame."
        }
    }

    private fun uuidBytes(value: String): ByteArray {
        val uuid = UUID.fromString(value)
        return ByteBuffer.allocate(16).putLong(uuid.mostSignificantBits).putLong(uuid.leastSignificantBits).array()
    }

    private fun uuidString(bytes: ByteArray): String {
        val buffer = ByteBuffer.wrap(bytes)
        return UUID(buffer.long, buffer.long).toString()
    }
}
