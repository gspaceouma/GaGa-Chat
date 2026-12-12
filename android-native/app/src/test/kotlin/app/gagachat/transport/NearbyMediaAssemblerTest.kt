package app.gagachat.transport

import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NearbyMediaAssemblerTest {
    @Test fun assemblesChunksInOrderAndVerifiesDigest() {
        val bytes = ByteArray(NearbyMediaFrame.CHUNK_BYTES + 23) { (it % 239).toByte() }
        val manifest = NearbyMediaFrame.manifest(
            "recording.m4a", "audio/mp4", bytes.size.toLong(),
            MessageDigest.getInstance("SHA-256").digest(bytes),
        )
        val output = ByteArrayOutputStream()
        val assembler = NearbyMediaAssembler(manifest, output)

        assembler.append(NearbyMediaFrame.MediaChunk(
            manifest.transferId, 0, bytes.copyOfRange(0, NearbyMediaFrame.CHUNK_BYTES),
        ))
        assembler.append(NearbyMediaFrame.MediaChunk(
            manifest.transferId, 1, bytes.copyOfRange(NearbyMediaFrame.CHUNK_BYTES, bytes.size),
        ))
        val digest = assembler.finish()

        assertArrayEquals(bytes, output.toByteArray())
        assertArrayEquals(manifest.sha256, digest)
        assertEquals(bytes.size.toLong(), assembler.receivedBytes)
        assertThrows(IllegalStateException::class.java) {
            assembler.append(NearbyMediaFrame.MediaChunk(manifest.transferId, 1, byteArrayOf(1)))
        }
    }

    @Test fun rejectsOutOfOrderAndDuplicateChunks() {
        val bytes = ByteArray(NearbyMediaFrame.CHUNK_BYTES + 1)
        val manifest = NearbyMediaFrame.manifest(
            "large.bin", "application/octet-stream", bytes.size.toLong(),
            MessageDigest.getInstance("SHA-256").digest(bytes),
        )
        val assembler = NearbyMediaAssembler(manifest, ByteArrayOutputStream())
        assertThrows(IllegalArgumentException::class.java) {
            assembler.append(NearbyMediaFrame.MediaChunk(manifest.transferId, 1, byteArrayOf(0)))
        }
        assertThrows(IllegalStateException::class.java) { assembler.finish() }
    }

    @Test fun refusesToFinishWhenMediaDigestDoesNotMatch() {
        val bytes = byteArrayOf(1, 2, 3, 4)
        val wrongDigest = MessageDigest.getInstance("SHA-256").digest(byteArrayOf(4, 3, 2, 1))
        val manifest = NearbyMediaFrame.manifest("file.bin", "application/octet-stream", 4, wrongDigest)
        val assembler = NearbyMediaAssembler(manifest, ByteArrayOutputStream())
        assembler.append(NearbyMediaFrame.MediaChunk(manifest.transferId, 0, bytes))
        assertThrows(IllegalArgumentException::class.java) { assembler.finish() }
        assertThrows(IllegalStateException::class.java) { assembler.finish() }
    }
}
