package app.gagachat.feature.settings.backup

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Bounded-memory, independently authenticated streaming archive format v2.
 *
 * Decryption writes to a caller-owned staging sink. The caller MUST NOT expose or
 * commit that sink until decode() returns successfully: the authenticated footer
 * is what proves the stream was complete and not truncated.
 */
internal object StreamingBackupArchiveCodec {
    private const val MAGIC = "GAGABKS2"
    private const val CHUNK_BYTES = 1024 * 1024
    private const val MAX_CHUNKS = 10_240
    private const val MAX_TOTAL_BYTES = 10L * 1024 * 1024 * 1024
    private const val END_MARKER = -1
    private const val FOOTER_BYTES = Int.SIZE_BYTES + Long.SIZE_BYTES

    data class ArchiveStats(
        val archiveId: String,
        val plaintextBytes: Long,
        val chunkCount: Int,
    )

    fun encode(
        source: InputStream,
        destination: OutputStream,
        recoveryPassphrase: CharArray,
        archiveId: String = UUID.randomUUID().toString(),
    ): ArchiveStats {
        require(archiveId.isNotBlank() && archiveId.length <= 128)
        val salt = BackupChunkCipher.newSalt()
        val cipher = BackupChunkCipher.create(recoveryPassphrase, salt, archiveId)
        val output = DataOutputStream(destination)
        var total = 0L
        var count = 0
        val buffer = ByteArray(CHUNK_BYTES)
        try {
            output.write(MAGIC.toByteArray(Charsets.US_ASCII))
            output.writeUTF(archiveId)
            output.write(salt)
            output.writeInt(CHUNK_BYTES)

            while (true) {
                val size = readChunk(source, buffer)
                if (size == 0) break
                require(count < MAX_CHUNKS) { "Backup contains too many chunks." }
                total += size
                require(total <= MAX_TOTAL_BYTES) { "Backup exceeds the streaming archive limit." }
                val plaintext = buffer.copyOf(size)
                val encrypted = try {
                    cipher.encryptChunk(count, plaintext)
                } finally {
                    plaintext.fill(0)
                    buffer.fill(0)
                }
                try {
                    output.writeInt(size)
                    output.write(encrypted.nonce)
                    output.writeInt(encrypted.ciphertext.size)
                    output.write(encrypted.ciphertext)
                } finally {
                    encrypted.nonce.fill(0)
                    encrypted.ciphertext.fill(0)
                }
                count++
            }
            require(count > 0) { "Backup data is empty." }

            val footer = java.nio.ByteBuffer.allocate(FOOTER_BYTES)
                .putInt(count)
                .putLong(total)
                .array()
            val encryptedFooter = try {
                cipher.encryptChunk(count, footer)
            } finally {
                footer.fill(0)
            }
            try {
                output.writeInt(END_MARKER)
                output.write(encryptedFooter.nonce)
                output.writeInt(encryptedFooter.ciphertext.size)
                output.write(encryptedFooter.ciphertext)
                output.flush()
            } finally {
                encryptedFooter.nonce.fill(0)
                encryptedFooter.ciphertext.fill(0)
            }
            return ArchiveStats(archiveId, total, count)
        } finally {
            buffer.fill(0)
            salt.fill(0)
            cipher.close()
        }
    }

    fun decode(
        source: InputStream,
        stagingDestination: OutputStream,
        recoveryPassphrase: CharArray,
    ): ArchiveStats {
        val input = DataInputStream(source)
        val magic = ByteArray(MAGIC.length).also(input::readFully)
        require(magic.contentEquals(MAGIC.toByteArray(Charsets.US_ASCII))) {
            "Unsupported GaGa backup archive format."
        }
        val archiveId = input.readUTF()
        require(archiveId.isNotBlank() && archiveId.length <= 128) { "Invalid archive identifier." }
        val salt = ByteArray(BackupChunkCipher.SALT_BYTES).also(input::readFully)
        require(input.readInt() == CHUNK_BYTES) { "Unsupported streaming chunk size." }
        val cipher = BackupChunkCipher.create(recoveryPassphrase, salt, archiveId)
        salt.fill(0)

        var count = 0
        var total = 0L
        try {
            while (true) {
                val length = input.readInt()
                if (length == END_MARKER) break
                require(length in 1..CHUNK_BYTES) { "Invalid backup chunk length." }
                require(count < MAX_CHUNKS) { "Backup contains too many chunks." }
                val nonce = ByteArray(BackupChunkCipher.NONCE_BYTES).also(input::readFully)
                val cipherLength = input.readInt()
                require(cipherLength == length + BackupChunkCipher.TAG_BYTES) {
                    "Invalid encrypted backup chunk length."
                }
                val ciphertext = ByteArray(cipherLength).also(input::readFully)
                val plaintext = try {
                    cipher.decryptChunk(count, BackupChunkCipher.EncryptedChunk(nonce, ciphertext))
                } finally {
                    nonce.fill(0)
                    ciphertext.fill(0)
                }
                try {
                    require(plaintext.size == length) { "Backup chunk size mismatch." }
                    total += plaintext.size
                    require(total <= MAX_TOTAL_BYTES) { "Backup exceeds the streaming archive limit." }
                    stagingDestination.write(plaintext)
                } finally {
                    plaintext.fill(0)
                }
                count++
            }

            require(count > 0) { "Backup archive is empty." }
            val footerNonce = ByteArray(BackupChunkCipher.NONCE_BYTES).also(input::readFully)
            val footerLength = input.readInt()
            require(footerLength == FOOTER_BYTES + BackupChunkCipher.TAG_BYTES) {
                "Invalid backup footer length."
            }
            val footerCiphertext = ByteArray(footerLength).also(input::readFully)
            val footer = try {
                cipher.decryptChunk(count, BackupChunkCipher.EncryptedChunk(footerNonce, footerCiphertext))
            } finally {
                footerNonce.fill(0)
                footerCiphertext.fill(0)
            }
            try {
                require(footer.size == FOOTER_BYTES) { "Invalid backup footer." }
                val values = java.nio.ByteBuffer.wrap(footer)
                require(values.int == count && values.long == total) {
                    "Backup archive is incomplete or its totals do not match."
                }
            } finally {
                footer.fill(0)
            }
            require(input.read() == -1) { "Backup archive contains trailing data." }
            stagingDestination.flush()
            return ArchiveStats(archiveId, total, count)
        } catch (failure: Throwable) {
            // Caller must discard the staging destination on every failure.
            throw failure
        } finally {
            cipher.close()
        }
    }

    private fun readChunk(source: InputStream, buffer: ByteArray): Int {
        var offset = 0
        while (offset < buffer.size) {
            val read = source.read(buffer, offset, buffer.size - offset)
            if (read < 0) break
            if (read == 0) {
                val single = source.read()
                if (single < 0) break
                buffer[offset++] = single.toByte()
            } else {
                offset += read
            }
        }
        return offset
    }
}
