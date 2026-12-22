package app.gagachat.feature.settings.backup

import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID

/**
 * Versioned binary archive envelope for encrypted backup chunks.
 *
 * The only plaintext input is supplied by the caller and is never written to
 * disk by this codec. The caller must encrypt before any persistent storage.
 */
internal object BackupArchiveCodec {
    private const val MAGIC = "GAGABKP1"
    private const val FORMAT = "gaga-account-backup"
    private const val VERSION = 1
    private const val CHUNK_BYTES = 1024 * 1024
    private const val MAX_PLAINTEXT_BYTES = 12 * 1024 * 1024
    private const val MAX_HEADER_BYTES = 128 * 1024
    private const val MAX_CHUNKS = 32
    private const val CIPHER_NAME = "AES-256-GCM"
    private const val KDF_NAME = "PBKDF2-HMAC-SHA256"
    private val json = Json { ignoreUnknownKeys = false; encodeDefaults = true }

    @Serializable
    private data class Header(
        val format: String,
        val version: Int,
        val archiveId: String,
        val salt: String,
        val cipher: String,
        val kdf: String,
        val iterations: Int,
        val plaintextBytes: Int,
        val chunkSizeBytes: Int,
        val chunks: List<ChunkHeader>,
    )

    @Serializable
    private data class ChunkHeader(
        val nonce: String,
        val plaintextBytes: Int,
        val ciphertextBytes: Int,
    )

    fun encode(
        plaintext: ByteArray,
        recoveryPassphrase: CharArray,
        archiveId: String = UUID.randomUUID().toString(),
    ): ByteArray {
        require(plaintext.isNotEmpty()) { "Backup data is empty." }
        require(plaintext.size <= MAX_PLAINTEXT_BYTES) { "Backup data exceeds the current archive limit." }
        require(archiveId.isNotBlank() && archiveId.length <= 128) { "Invalid archive identifier." }

        val salt = BackupChunkCipher.newSalt()
        val encrypted = mutableListOf<BackupChunkCipher.EncryptedChunk>()
        val descriptors = mutableListOf<ChunkHeader>()
        val cipher = BackupChunkCipher.create(recoveryPassphrase, salt, archiveId)
        try {
            var offset = 0
            var index = 0
            while (offset < plaintext.size) {
                require(index < MAX_CHUNKS) { "Backup contains too many chunks." }
                val end = minOf(offset + CHUNK_BYTES, plaintext.size)
                val chunk = plaintext.copyOfRange(offset, end)
                try {
                    val result = cipher.encryptChunk(index, chunk)
                    encrypted += result
                    descriptors += ChunkHeader(
                        nonce = Base64.getEncoder().withoutPadding().encodeToString(result.nonce),
                        plaintextBytes = chunk.size,
                        ciphertextBytes = result.ciphertext.size,
                    )
                } finally {
                    chunk.fill(0)
                }
                offset = end
                index++
            }
        } finally {
            cipher.close()
        }

        val header = Header(
            format = FORMAT,
            version = VERSION,
            archiveId = archiveId,
            salt = Base64.getEncoder().withoutPadding().encodeToString(salt),
            cipher = CIPHER_NAME,
            kdf = KDF_NAME,
            iterations = BackupChunkCipher.PBKDF2_ITERATIONS,
            plaintextBytes = plaintext.size,
            chunkSizeBytes = CHUNK_BYTES,
            chunks = descriptors,
        )
        val headerBytes = json.encodeToString(header).toByteArray(Charsets.UTF_8)
        require(headerBytes.size <= MAX_HEADER_BYTES) { "Backup manifest is too large." }

        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { stream ->
            stream.write(MAGIC.toByteArray(Charsets.US_ASCII))
            stream.writeInt(headerBytes.size)
            stream.write(headerBytes)
            encrypted.forEach { chunk ->
                stream.writeInt(chunk.ciphertext.size)
                stream.write(chunk.ciphertext)
            }
        }
        encrypted.forEach { chunk ->
            chunk.nonce.fill(0)
            chunk.ciphertext.fill(0)
        }
        salt.fill(0)
        return output.toByteArray()
    }

    fun decode(
        archive: ByteArray,
        recoveryPassphrase: CharArray,
    ): ByteArray {
        require(archive.size >= MAGIC.length + Int.SIZE_BYTES) { "Backup archive is truncated." }
        require(archive.size <= MAX_PLAINTEXT_BYTES + MAX_HEADER_BYTES + (MAX_CHUNKS * 64)) {
            "Backup archive exceeds the supported size."
        }

        val input = DataInputStream(ByteArrayInputStream(archive))
        val magic = ByteArray(MAGIC.length).also(input::readFully)
        require(magic.contentEquals(MAGIC.toByteArray(Charsets.US_ASCII))) { "This is not a GaGa backup archive." }

        val headerLength = input.readInt()
        require(headerLength in 1..MAX_HEADER_BYTES && headerLength <= input.available()) {
            "Backup manifest is invalid or truncated."
        }
        val headerBytes = ByteArray(headerLength).also(input::readFully)
        val header = json.decodeFromString<Header>(headerBytes.toString(Charsets.UTF_8))

        require(header.format == FORMAT && header.version == VERSION) { "Unsupported backup archive version." }
        require(header.cipher == CIPHER_NAME && header.kdf == KDF_NAME) { "Unsupported backup encryption format." }
        require(header.iterations == BackupChunkCipher.PBKDF2_ITERATIONS) { "Unsupported backup key derivation settings." }
        require(header.archiveId.isNotBlank() && header.archiveId.length <= 128) { "Invalid archive identifier." }
        require(header.plaintextBytes in 1..MAX_PLAINTEXT_BYTES) { "Invalid backup data size." }
        require(header.chunkSizeBytes == CHUNK_BYTES) { "Invalid backup chunk size." }
        require(header.chunks.isNotEmpty() && header.chunks.size <= MAX_CHUNKS) { "Invalid backup chunk manifest." }
        require(header.chunks.sumOf { it.plaintextBytes } == header.plaintextBytes) { "Backup chunk sizes do not match the manifest." }

        val salt = Base64.getDecoder().decode(header.salt)
        require(salt.size == BackupChunkCipher.SALT_BYTES) { "Invalid backup encryption salt." }
        val output = ByteArray(header.plaintextBytes)
        var outputOffset = 0
        val cipher = BackupChunkCipher.create(recoveryPassphrase, salt, header.archiveId)
        salt.fill(0)
        try {
            header.chunks.forEachIndexed { index, descriptor ->
                require(descriptor.plaintextBytes in 1..CHUNK_BYTES) { "Invalid backup chunk size." }
                require(descriptor.ciphertextBytes == descriptor.plaintextBytes + BackupChunkCipher.TAG_BYTES) {
                    "Invalid encrypted chunk length."
                }
                val actualLength = input.readInt()
                require(actualLength == descriptor.ciphertextBytes && actualLength <= input.available()) {
                    "Backup chunk is truncated or malformed."
                }
                val ciphertext = ByteArray(actualLength).also(input::readFully)
                val nonce = Base64.getDecoder().decode(descriptor.nonce)
                val decrypted = try {
                    cipher.decryptChunk(index, BackupChunkCipher.EncryptedChunk(nonce, ciphertext))
                } finally {
                    nonce.fill(0)
                    ciphertext.fill(0)
                }
                try {
                    require(decrypted.size == descriptor.plaintextBytes) { "Decrypted chunk size does not match the manifest." }
                    decrypted.copyInto(output, outputOffset)
                    outputOffset += decrypted.size
                } finally {
                    decrypted.fill(0)
                }
            }
            require(input.available() == 0 && outputOffset == output.size) { "Backup archive contains trailing or missing data." }
            return output
        } catch (failure: Throwable) {
            output.fill(0)
            throw failure
        } finally {
            cipher.close()
        }
    }
}
