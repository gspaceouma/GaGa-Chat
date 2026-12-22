package app.gagachat.feature.settings.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import javax.crypto.AEADBadTagException

class BackupChunkCipherTest {

    @Test
    fun encryptsAndDecryptsChunk() {
        val salt = BackupChunkCipher.newSalt()
        val cipher = BackupChunkCipher.create("correct horse battery".toCharArray(), salt, "archive-a")
        cipher.use {
            val original = "GaGa encrypted backup payload".toByteArray()
            val encrypted = it.encryptChunk(0, original)
            assertArrayEquals(original, it.decryptChunk(0, encrypted))
            assertNotEquals(0, encrypted.nonce.size)
        }
    }

    @Test
    fun rejectsWrongRecoveryPassphrase() {
        val salt = BackupChunkCipher.newSalt()
        val source = BackupChunkCipher.create("correct horse battery".toCharArray(), salt, "archive-a")
        val encrypted = source.use {
            it.encryptChunk(2, "private data".toByteArray())
        }
        val wrong = BackupChunkCipher.create("incorrect recovery phrase".toCharArray(), salt, "archive-a")
        wrong.use {
            assertThrows(AEADBadTagException::class.java) {
                it.decryptChunk(2, encrypted)
            }
        }
    }

    @Test
    fun rejectsModifiedCiphertext() {
        val salt = BackupChunkCipher.newSalt()
        val cipher = BackupChunkCipher.create("correct horse battery".toCharArray(), salt, "archive-a")
        cipher.use {
            val encrypted = it.encryptChunk(1, "private data".toByteArray())
            val changed = encrypted.copy(ciphertext = encrypted.ciphertext.copyOf().also { bytes ->
                bytes[0] = (bytes[0].toInt() xor 1).toByte()
            })
            assertThrows(AEADBadTagException::class.java) {
                it.decryptChunk(1, changed)
            }
        }
    }

    @Test
    fun bindsCiphertextToArchiveAndChunkIndex() {
        val salt = BackupChunkCipher.newSalt()
        val source = BackupChunkCipher.create("correct horse battery".toCharArray(), salt, "archive-a")
        val encrypted = source.use { it.encryptChunk(3, "private data".toByteArray()) }

        val otherArchive = BackupChunkCipher.create("correct horse battery".toCharArray(), salt, "archive-b")
        otherArchive.use {
            assertThrows(AEADBadTagException::class.java) { it.decryptChunk(3, encrypted) }
        }

        val sameArchive = BackupChunkCipher.create("correct horse battery".toCharArray(), salt, "archive-a")
        sameArchive.use {
            assertThrows(AEADBadTagException::class.java) { it.decryptChunk(4, encrypted) }
        }
    }
}
