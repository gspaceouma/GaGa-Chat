package app.gagachat.transport

import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.security.MessageDigest

/**
 * Streams an attachment through the authenticated nearby frame channel.
 * The receiver supplies an app-private temporary stream and publishes the
 * resulting file only after this method returns successfully.
 */
class NearbyMediaTransferSession(
    private val channel: NearbyFrameChannel,
    private val localUserId: String,
    private val pairedPeerUserId: String,
    private val allowedConversation: String,
    private val nowEpochMillis: () -> Long = System::currentTimeMillis,
) {
    init {
        require(localUserId.isNotBlank() && pairedPeerUserId.isNotBlank())
        require(localUserId != pairedPeerUserId && allowedConversation.isNotBlank())
    }

    data class ReceivedMedia(
        val envelope: NearbyMediaTransferEnvelope,
        val manifest: NearbyMediaFrame.MediaManifest,
        val verifiedSha256: ByteArray,
    )

    /** Reads the source twice: once for its digest, then for bounded chunk streaming. */
    fun sendFile(
        file: File,
        mimeType: String,
        clientMessageId: String,
        messageType: String,
        caption: String? = null,
        durationMs: Long? = null,
        transferId: String = java.util.UUID.randomUUID().toString(),
    ): NearbyMediaTransferEnvelope {
        require(file.isFile && file.canRead()) { "Nearby attachment is not a readable file." }
        require(file.length() in 1..NearbyMediaFrame.MAX_MEDIA_BYTES) { "Nearby attachment exceeds the 50 MiB limit." }
        require(NearbyMediaTransferCodec.isAllowedMime(mimeType)) { "This attachment type is not allowed for nearby transfer." }
        require(mimeMatchesMessageType(mimeType, messageType)) { "Attachment MIME type does not match its message type." }

        val manifest = NearbyMediaFrame.manifest(
            fileName = NearbyMediaTransferCodec.safeFileName(file.name),
            mimeType = mimeType.lowercase().substringBefore(';').trim(),
            sizeBytes = file.length(),
            sha256 = sha256(file),
            transferId = transferId,
        )
        val envelope = NearbyMediaTransferEnvelope(
            transferId = manifest.transferId,
            clientMessageId = clientMessageId,
            conversationId = allowedConversation,
            senderUserId = localUserId,
            recipientUserId = pairedPeerUserId,
            sentAtEpochMillis = nowEpochMillis(),
            messageType = messageType,
            caption = caption,
            durationMs = durationMs,
        )
        channel.send(NearbyMediaTransferCodec.encode(envelope))
        channel.send(NearbyMediaFrame.encodeManifest(manifest))
        BufferedInputStream(FileInputStream(file)).use { input ->
            val buffer = ByteArray(NearbyMediaFrame.CHUNK_BYTES)
            repeat(manifest.chunkCount) { index ->
                val expected = if (index == manifest.chunkCount - 1) {
                    (manifest.sizeBytes - index.toLong() * NearbyMediaFrame.CHUNK_BYTES).toInt()
                } else NearbyMediaFrame.CHUNK_BYTES
                readFully(input, buffer, expected)
                channel.send(NearbyMediaFrame.encodeChunk(
                    NearbyMediaFrame.MediaChunk(manifest.transferId, index, buffer.copyOf(expected)),
                    manifest.chunkCount,
                ))
            }
            require(input.read() == -1) { "Attachment changed while it was being sent." }
        }
        return envelope
    }

    /** Receives and verifies one transfer into a caller-owned temporary stream. */
    fun receiveFile(output: OutputStream, expectedConversationId: String, envelopeBytes: ByteArray? = null): ReceivedMedia {
        require(expectedConversationId == allowedConversation) { "Nearby media conversation does not match the paired session." }
        val envelope = NearbyMediaTransferCodec.decode(envelopeBytes ?: channel.receive())
        require(envelope.conversationId == allowedConversation)
        require(envelope.senderUserId == pairedPeerUserId && envelope.recipientUserId == localUserId) {
            "Nearby media identity does not match the authenticated peer."
        }
        require(envelope.sentAtEpochMillis > 0L && envelope.sentAtEpochMillis <= nowEpochMillis() + MAX_CLOCK_SKEW_MS) {
            "Nearby media timestamp is invalid."
        }
        val manifest = NearbyMediaFrame.decodeManifest(channel.receive())
        require(manifest.transferId == envelope.transferId) { "Nearby media transfer IDs do not match." }
        require(NearbyMediaTransferCodec.isAllowedMime(manifest.mimeType)) { "Nearby media MIME type is not allowed." }
        require(mimeMatchesMessageType(manifest.mimeType, envelope.messageType)) {
            "Nearby media MIME type does not match its message type."
        }
        val assembler = NearbyMediaAssembler(manifest, output)
        try {
            repeat(manifest.chunkCount) {
                assembler.append(NearbyMediaFrame.decodeChunk(channel.receive(), manifest))
            }
            return ReceivedMedia(envelope, manifest, assembler.finish())
        } catch (failure: Exception) {
            assembler.abort()
            throw failure
        }
    }

    private fun sha256(file: File): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        BufferedInputStream(FileInputStream(file)).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }
        return digest.digest()
    }

    private fun readFully(input: BufferedInputStream, buffer: ByteArray, length: Int) {
        var offset = 0
        while (offset < length) {
            val count = input.read(buffer, offset, length - offset)
            if (count < 0) throw IllegalStateException("Attachment changed or ended while it was being sent.")
            if (count > 0) offset += count
        }
    }

    private fun mimeMatchesMessageType(mimeType: String, messageType: String): Boolean {
        val mime = mimeType.lowercase().substringBefore(';').trim()
        return when (messageType) {
            "IMAGE" -> mime.startsWith("image/")
            "VIDEO" -> mime.startsWith("video/")
            "AUDIO" -> mime.startsWith("audio/")
            "FILE" -> true
            else -> false
        }
    }

    private companion object {
        const val MAX_CLOCK_SKEW_MS = 5 * 60_000L
    }
}
