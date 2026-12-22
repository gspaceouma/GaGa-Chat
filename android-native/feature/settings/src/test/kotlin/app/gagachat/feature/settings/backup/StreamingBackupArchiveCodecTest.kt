package app.gagachat.feature.settings.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class StreamingBackupArchiveCodecTest {
    @Test
    fun streamsMultiChunkArchiveWithBoundedBuffers() {
        val original = ByteArray(3 * 1024 * 1024 + 211) { (it % 239).toByte() }
        val encrypted = ByteArrayOutputStream()
        val stats = StreamingBackupArchiveCodec.encode(
            ByteArrayInputStream(original),
            encrypted,
            "correct horse battery".toCharArray(),
            "stream-test",
        )
        assertEquals(original.size.toLong(), stats.plaintextBytes)
        assertEquals(4, stats.chunkCount)

        val restored = ByteArrayOutputStream()
        val decoded = StreamingBackupArchiveCodec.decode(
            ByteArrayInputStream(encrypted.toByteArray()),
            restored,
            "correct horse battery".toCharArray(),
        )
        assertEquals(stats, decoded)
        assertArrayEquals(original, restored.toByteArray())
    }

    @Test
    fun rejectsWrongPassphraseAndTamperedCiphertext() {
        val encrypted = ByteArrayOutputStream()
        StreamingBackupArchiveCodec.encode(
            ByteArrayInputStream("private account backup payload".toByteArray()),
            encrypted,
            "correct horse battery".toCharArray(),
            "tamper-test",
        )
        val archive = encrypted.toByteArray()
        assertThrows(Exception::class.java) {
            StreamingBackupArchiveCodec.decode(
                ByteArrayInputStream(archive),
                ByteArrayOutputStream(),
                "wrong recovery phrase".toCharArray(),
            )
        }
        val changed = archive.copyOf().also { it[it.size / 2] = (it[it.size / 2].toInt() xor 1).toByte() }
        assertThrows(Exception::class.java) {
            StreamingBackupArchiveCodec.decode(
                ByteArrayInputStream(changed),
                ByteArrayOutputStream(),
                "correct horse battery".toCharArray(),
            )
        }
    }

    @Test
    fun rejectsTruncatedArchiveWithoutAcceptingPartialRestore() {
        val encrypted = ByteArrayOutputStream()
        StreamingBackupArchiveCodec.encode(
            ByteArrayInputStream(ByteArray(1_500_000) { 7 }),
            encrypted,
            "correct horse battery".toCharArray(),
            "truncate-test",
        )
        val bytes = encrypted.toByteArray()
        val truncated = bytes.copyOf(bytes.size - 7)
        assertThrows(Exception::class.java) {
            StreamingBackupArchiveCodec.decode(
                ByteArrayInputStream(truncated),
                ByteArrayOutputStream(),
                "correct horse battery".toCharArray(),
            )
        }
    }

    @Test
    fun rejectsEmptySource() {
        assertThrows(IllegalArgumentException::class.java) {
            StreamingBackupArchiveCodec.encode(
                ByteArrayInputStream(byteArrayOf()),
                ByteArrayOutputStream(),
                "correct horse battery".toCharArray(),
            )
        }
    }
}
