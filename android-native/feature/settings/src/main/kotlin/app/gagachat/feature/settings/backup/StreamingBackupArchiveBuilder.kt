package app.gagachat.feature.settings.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream

/**
 * Connects the framed account/media producer directly to the streaming AEAD
 * encoder. Only ciphertext is written to the caller-provided staging file;
 * plaintext exists only in a bounded pipe and short-lived codec buffers.
 *
 * The caller must delete the staging file on every failure and must not upload
 * it unless this method returns successfully.
 */
internal class StreamingBackupArchiveBuilder(
    private val payloadWriter: StreamingBackupPayloadWriter,
) {
    data class Result(
        val payload: StreamingBackupPayloadWriter.Summary,
        val archive: StreamingBackupArchiveCodec.ArchiveStats,
        val encryptedFile: File,
    )

    suspend fun build(
        callerAccessToken: String,
        expectedAccountId: String,
        recoveryPassphrase: CharArray,
        encryptedStagingFile: File,
    ): Result = coroutineScope {
        require(recoveryPassphrase.size >= 12)
        require(encryptedStagingFile.parentFile?.isDirectory == true)
        require(!encryptedStagingFile.exists() || encryptedStagingFile.delete()) {
            "Could not prepare encrypted backup staging file."
        }

        val pipeInput = PipedInputStream(PIPE_BUFFER_BYTES)
        val pipeOutput = PipedOutputStream(pipeInput)
        var completed = false
        try {
            val producer = async(Dispatchers.IO) {
                pipeOutput.use {
                    payloadWriter.write(
                        destination = it,
                        callerAccessToken = callerAccessToken,
                        expectedAccountId = expectedAccountId,
                    )
                }
            }

            val archiveStats = withContext(Dispatchers.IO) {
                FileOutputStream(encryptedStagingFile).use { destination ->
                    StreamingBackupArchiveCodec.encode(
                        source = pipeInput,
                        destination = destination,
                        recoveryPassphrase = recoveryPassphrase,
                    )
                }
            }
            val payloadSummary = producer.await()
            require(archiveStats.plaintextBytes > 0L && archiveStats.chunkCount > 0)
            completed = true
            Result(payloadSummary, archiveStats, encryptedStagingFile)
        } finally {
            // Close both ends before deleting: on cancellation the encoder may
            // still be unwinding its FileOutputStream.use block.
            recoveryPassphrase.fill('\\u0000')
            runCatching { pipeInput.close() }
            runCatching { pipeOutput.close() }
            if (!completed && encryptedStagingFile.exists()) {
                encryptedStagingFile.delete()
            }
        }
    }

    private companion object {
        const val PIPE_BUFFER_BYTES = 256 * 1024
    }
}
