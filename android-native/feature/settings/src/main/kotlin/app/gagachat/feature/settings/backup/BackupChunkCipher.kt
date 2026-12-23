package app.gagachat.feature.settings.backup

import java.io.Closeable
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Client-side authenticated encryption for independently resumable backup chunks.
 *
 * The passphrase is never retained. Callers should keep the returned cipher in a
 * short-lived scope and close it as soon as the archive operation finishes.
 * The salt and archive ID are non-secret metadata; the passphrase is not.
 */
internal class BackupChunkCipher private constructor(
    private val keyMaterial: ByteArray,
    private val archiveId: String,
) : Closeable {

    data class EncryptedChunk(
        val nonce: ByteArray,
        val ciphertext: ByteArray,
    )

    fun encryptChunk(index: Int, plaintext: ByteArray): EncryptedChunk {
        require(index >= 0) { "Chunk index must not be negative." }
        val nonce = ByteArray(NONCE_BYTES).also(secureRandom::nextBytes)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(associatedData(index))
        return EncryptedChunk(nonce, cipher.doFinal(plaintext))
    }

    @Throws(AEADBadTagException::class)
    fun decryptChunk(index: Int, chunk: EncryptedChunk): ByteArray {
        require(index >= 0) { "Chunk index must not be negative." }
        require(chunk.nonce.size == NONCE_BYTES) { "Invalid backup chunk nonce." }
        require(chunk.ciphertext.size >= TAG_BYTES) { "Backup chunk is truncated." }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, chunk.nonce))
        cipher.updateAAD(associatedData(index))
        return cipher.doFinal(chunk.ciphertext)
    }

    override fun close() {
        keyMaterial.fill(0)
    }

    private fun secretKey() = SecretKeySpec(keyMaterial, KEY_ALGORITHM)

    private fun associatedData(index: Int): ByteArray =
        "$FORMAT_LABEL:$archiveId:$index".toByteArray(Charsets.UTF_8)

    companion object {
        const val SALT_BYTES = 16
        const val NONCE_BYTES = 12
        const val TAG_BITS = 128
        const val TAG_BYTES = TAG_BITS / 8
        const val PBKDF2_ITERATIONS = 600_000

        private const val KEY_BYTES = 32
        private const val KEY_ALGORITHM = "AES"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val FORMAT_LABEL = "GaGaBackupChunkV1"
        private val secureRandom = SecureRandom()

        fun newSalt(): ByteArray = ByteArray(SALT_BYTES).also(secureRandom::nextBytes)

        fun create(
            recoveryPassphrase: CharArray,
            salt: ByteArray,
            archiveId: String,
        ): BackupChunkCipher {
            require(recoveryPassphrase.size >= 12) {
                "Use a recovery passphrase with at least 12 characters."
            }
            require(salt.size == SALT_BYTES) { "Invalid backup salt." }
            require(archiveId.isNotBlank() && archiveId.length <= 128) {
                "Invalid backup archive identifier."
            }

            val spec = PBEKeySpec(recoveryPassphrase, salt, PBKDF2_ITERATIONS, KEY_BYTES * 8)
            val key = try {
                SecretKeyFactory.getInstance(KDF_ALGORITHM).generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
                recoveryPassphrase.fill('\u0000')
            }
            return BackupChunkCipher(key, archiveId)
        }
    }
}
