package app.gagachat.transport

import java.io.OutputStream
import java.security.MessageDigest

/**
 * Sequential, bounded-memory receiver for a single nearby media transfer.
 *
 * The caller supplies an app-private temporary-file stream. This class never
 * chooses a storage location or publishes the file: only call [finish] after
 * the returned digest is verified, then atomically promote the temporary file.
 */
class NearbyMediaAssembler(
    val manifest: NearbyMediaFrame.MediaManifest,
    private val output: OutputStream,
) {
    private val digest = MessageDigest.getInstance("SHA-256")
    private var nextChunkIndex = 0
    private var bytesWritten = 0L
    private var completed = false
    private var failed = false

    @Synchronized
    fun append(chunk: NearbyMediaFrame.MediaChunk) {
        check(!completed && !failed) { "Nearby media transfer is no longer writable." }
        try {
            require(chunk.transferId == manifest.transferId) { "Chunk belongs to another media transfer." }
            require(chunk.index == nextChunkIndex) { "Nearby media chunks must arrive in order without duplicates." }
            val expectedLength = if (nextChunkIndex == manifest.chunkCount - 1) {
                (manifest.sizeBytes - bytesWritten).toInt()
            } else NearbyMediaFrame.CHUNK_BYTES
            require(chunk.bytes.size == expectedLength) { "Nearby media chunk has an invalid length." }
            require(bytesWritten + chunk.bytes.size <= manifest.sizeBytes) { "Nearby media exceeds its declared size." }
            output.write(chunk.bytes)
            digest.update(chunk.bytes)
            bytesWritten += chunk.bytes.size
            nextChunkIndex++
        } catch (failure: Exception) {
            failed = true
            throw failure
        }
    }

    /** Flushes but does not close the caller-owned stream. */
    @Synchronized
    fun finish(): ByteArray {
        check(!completed && !failed) { "Nearby media transfer cannot be completed." }
        try {
            require(nextChunkIndex == manifest.chunkCount && bytesWritten == manifest.sizeBytes) {
                "Nearby media transfer is incomplete."
            }
            val actualDigest = digest.digest()
            require(MessageDigest.isEqual(actualDigest, manifest.sha256)) {
                "Nearby media integrity verification failed."
            }
            output.flush()
            completed = true
            return actualDigest
        } catch (failure: Exception) {
            failed = true
            throw failure
        }
    }

    @Synchronized
    fun abort() {
        if (!completed) failed = true
    }

    val receivedBytes: Long
        @Synchronized get() = bytesWritten
}
