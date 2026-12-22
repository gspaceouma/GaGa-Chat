package app.gagachat.feature.settings.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupArchiveCodecTest {

    @Test
    fun roundTripsMultiChunkArchive() {
        val original = ByteArray(2 * 1024 * 1024 + 137) { index -> (index % 251).toByte() }
        val archive = BackupArchiveCodec.encode(
            plaintext = original,
            recoveryPassphrase = "correct horse battery".toCharArray(),
            archiveId = "test-archive",
        )
        val restored = BackupArchiveCodec.decode(
            archive = archive,
            recoveryPassphrase = "correct horse battery".toCharArray(),
        )
        assertArrayEquals(original, restored)
    }

    @Test
    fun rejectsWrongRecoveryPassphrase() {
        val archive = BackupArchiveCodec.encode(
            plaintext = "private GaGa account data".toByteArray(),
            recoveryPassphrase = "correct horse battery".toCharArray(),
        )
        assertThrows(Exception::class.java) {
            BackupArchiveCodec.decode(archive, "wrong recovery phrase".toCharArray())
        }
    }

    @Test
    fun rejectsTamperedArchiveHeaderOrCiphertext() {
        val archive = BackupArchiveCodec.encode(
            plaintext = "private GaGa account data".toByteArray(),
            recoveryPassphrase = "correct horse battery".toCharArray(),
        )
        val changed = archive.copyOf().also { bytes -> bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte() }
        assertThrows(Exception::class.java) {
            BackupArchiveCodec.decode(changed, "correct horse battery".toCharArray())
        }
    }

    @Test
    fun rejectsUnknownArchiveMagic() {
        val archive = BackupArchiveCodec.encode(
            plaintext = "private GaGa account data".toByteArray(),
            recoveryPassphrase = "correct horse battery".toCharArray(),
        )
        archive[0] = 'X'.code.toByte()
        assertThrows(IllegalArgumentException::class.java) {
            BackupArchiveCodec.decode(archive, "correct horse battery".toCharArray())
        }
    }
}
