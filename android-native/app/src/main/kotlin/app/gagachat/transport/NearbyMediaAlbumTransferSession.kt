package app.gagachat.transport

import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID

/**
 * Streams one image album over an authenticated NearbyFrameChannel.
 *
 * The manifest is sent once, followed by each item's existing GMED manifest
 * and bounded chunks. The receiver writes only to caller-owned private
 * temporary streams and returns only after every item's digest is verified.
 * Publishing files and persisting the timeline row remain caller duties.
 */
class NearbyMediaAlbumTransferSession(
    private val channel: NearbyFrameChannel,
    private val localUserId: String,
    private val pairedPeerUserId: String,
    private val allowedConversation: String,
    private val nowEpochMillis: () -> Long = System::currentTimeMillis,
) {
    data class Source(val file: File, val mimeType: String)

    data class ReceivedItem(
        val item: NearbyMediaAlbumItem,
        val verifiedSha256: ByteArray,
    )

    data class ReceivedAlbum(
        val manifest: NearbyMediaAlbumManifest,
        val items: List<ReceivedItem>,
    )

    init {
        require(localUserId.isNotBlank() && pairedPeerUserId.isNotBlank())
        require(localUserId != pairedPeerUserId && allowedConversation.isNotBlank())
    }

    fun sendAlbum(
        sources: List<Source>,
        clientMessageId: String,
        caption: String? = null,
        sentAtEpochMillis: Long = nowEpochMillis(),
        onManifestCreated: (NearbyMediaAlbumManifest) -> Unit = {},
    ): NearbyMediaAlbumManifest {
        require(sources.size in 2..NearbyMediaAlbumManifest.MAX_ITEMS)
        val manifestItems = sources.mapIndexed { index, source ->
            val file = source.file
            require(file.isFile && file.canRead()) { "Nearby album image is not readable." }
            require(file.length() in 1..NearbyMediaAlbumManifest.MAX_TOTAL_BYTES) {
                "Nearby album image exceeds the size limit."
            }
            val mime = source.mimeType.lowercase().substringBefore(';').trim()
            require(NearbyMediaTransferCodec.isAllowedMime(mime) && mime.startsWith("image/")) {
                "Nearby albums support image attachments only."
            }
            NearbyMediaAlbumItem(
                position = index,
                // Stable per-message/per-position IDs make a retry of the same
                // album idempotent at the receiver's Room attachment table.
                transferId = UUID.nameUUIDFromBytes(
                    "$allowedConversation:$clientMessageId:$index".toByteArray(Charsets.UTF_8),
                ).toString(),
                fileName = NearbyMediaTransferCodec.safeFileName(file.name),
                mimeType = mime,
                sizeBytes = file.length(),
                sha256Hex = sha256(file).toHex(),
            )
        }
        val manifest = NearbyMediaAlbumManifest(
            clientMessageId = clientMessageId,
            conversationId = allowedConversation,
            senderUserId = localUserId,
            recipientUserId = pairedPeerUserId,
            sentAtEpochMillis = sentAtEpochMillis,
            caption = caption,
            items = manifestItems,
        )
        onManifestCreated(manifest)
        channel.send(NearbyMediaAlbumCodec.encode(manifest))
        sources.forEachIndexed { index, source -> sendItem(source.file, manifest.items[index]) }
        return manifest
    }

    /**
     * Receives all album items in manifest order. outputForItem must return a
     * fresh app-private temporary stream for each item; this method never
     * publishes or closes those streams.
     */
    fun receiveAlbum(
        manifestBytes: ByteArray,
        expectedConversationId: String,
        outputForItem: (NearbyMediaAlbumItem) -> OutputStream,
    ): ReceivedAlbum {
        require(expectedConversationId == allowedConversation)
        val manifest = NearbyMediaAlbumCodec.decode(manifestBytes)
        require(manifest.conversationId == allowedConversation)
        require(manifest.senderUserId == pairedPeerUserId && manifest.recipientUserId == localUserId) {
            "Nearby album identity does not match the authenticated peer."
        }
        require(manifest.sentAtEpochMillis > 0L &&
            manifest.sentAtEpochMillis <= nowEpochMillis() + MAX_CLOCK_SKEW_MS) {
            "Nearby album timestamp is invalid."
        }
        val received = manifest.items.map { item ->
            val frameManifest = NearbyMediaFrame.decodeManifest(channel.receive())
            require(frameManifest.transferId == item.transferId &&
                frameManifest.fileName == item.fileName &&
                frameManifest.mimeType.equals(item.mimeType, ignoreCase = true) &&
                frameManifest.sizeBytes == item.sizeBytes &&
                frameManifest.sha256.toHex() == item.sha256Hex) {
                "Nearby album item does not match its declared manifest."
            }
            val output = outputForItem(item)
            val assembler = NearbyMediaAssembler(frameManifest, output)
            try {
                repeat(frameManifest.chunkCount) {
                    assembler.append(NearbyMediaFrame.decodeChunk(channel.receive(), frameManifest))
                }
                ReceivedItem(item, assembler.finish())
            } catch (failure: Exception) {
                assembler.abort()
                throw failure
            }
        }
        return ReceivedAlbum(manifest, received)
    }

    private fun sendItem(file: File, item: NearbyMediaAlbumItem) {
        val digest = item.sha256Hex.hexToBytes()
        val frameManifest = NearbyMediaFrame.manifest(
            fileName = item.fileName,
            mimeType = item.mimeType,
            sizeBytes = item.sizeBytes,
            sha256 = digest,
            transferId = item.transferId,
        )
        channel.send(NearbyMediaFrame.encodeManifest(frameManifest))
        val streamedDigest = MessageDigest.getInstance("SHA-256")
        BufferedInputStream(FileInputStream(file)).use { input ->
            val buffer = ByteArray(NearbyMediaFrame.CHUNK_BYTES)
            repeat(frameManifest.chunkCount) { index ->
                val expected = if (index == frameManifest.chunkCount - 1) {
                    (frameManifest.sizeBytes - index.toLong() * NearbyMediaFrame.CHUNK_BYTES).toInt()
                } else NearbyMediaFrame.CHUNK_BYTES
                readFully(input, buffer, expected)
                streamedDigest.update(buffer, 0, expected)
                channel.send(NearbyMediaFrame.encodeChunk(
                    NearbyMediaFrame.MediaChunk(item.transferId, index, buffer.copyOf(expected)),
                    frameManifest.chunkCount,
                ))
            }
            require(input.read() == -1) { "Album image changed while it was being sent." }
        }
        require(MessageDigest.isEqual(streamedDigest.digest(), digest)) {
            "Album image content changed after its manifest was created."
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
            if (count < 0) throw IllegalStateException("Album image ended while it was being sent.")
            if (count > 0) offset += count
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray {
        require(matches(Regex("[0-9a-f]{64}")))
        return chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }

    private companion object {
        const val MAX_CLOCK_SKEW_MS = 5 * 60_000L
    }
}
