package app.gagachat.transport

import java.security.MessageDigest
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyMediaFrameTest {
    @Test fun manifestRoundTripsAndPreservesIntegrityMetadata() {
        val bytes = ByteArray(70_000) { (it % 251).toByte() }
        val manifest = NearbyMediaFrame.manifest(
            fileName = "photo.jpg",
            mimeType = "image/jpeg",
            sizeBytes = bytes.size.toLong(),
            sha256 = MessageDigest.getInstance("SHA-256").digest(bytes),
        )

        val decoded = NearbyMediaFrame.decodeManifest(NearbyMediaFrame.encodeManifest(manifest))

        assertEquals(manifest.transferId, decoded.transferId)
        assertEquals(manifest.fileName, decoded.fileName)
        assertEquals(manifest.mimeType, decoded.mimeType)
        assertEquals(manifest.sizeBytes, decoded.sizeBytes)
        assertEquals(2, decoded.chunkCount)
        assertArrayEquals(manifest.sha256, decoded.sha256)
        assertTrue(NearbyMediaFrame.verifyCompletedMedia(bytes, decoded))
        bytes[0] = (bytes[0].toInt() xor 0xff).toByte()
        assertFalse(NearbyMediaFrame.verifyCompletedMedia(bytes, decoded))
    }

    @Test fun chunksRoundTripWithExactExpectedLengths() {
        val bytes = ByteArray(NearbyMediaFrame.CHUNK_BYTES + 17) { (it % 127).toByte() }
        val manifest = NearbyMediaFrame.manifest(
            "clip.mp4", "video/mp4", bytes.size.toLong(),
            MessageDigest.getInstance("SHA-256").digest(bytes),
        )
        val first = bytes.copyOfRange(0, NearbyMediaFrame.CHUNK_BYTES)
        val last = bytes.copyOfRange(NearbyMediaFrame.CHUNK_BYTES, bytes.size)

        val decodedFirst = NearbyMediaFrame.decodeChunk(
            NearbyMediaFrame.encodeChunk(NearbyMediaFrame.MediaChunk(manifest.transferId, 0, first), manifest.chunkCount),
            manifest,
        )
        val decodedLast = NearbyMediaFrame.decodeChunk(
            NearbyMediaFrame.encodeChunk(NearbyMediaFrame.MediaChunk(manifest.transferId, 1, last), manifest.chunkCount),
            manifest,
        )

        assertEquals(0, decodedFirst.index)
        assertEquals(1, decodedLast.index)
        assertArrayEquals(first, decodedFirst.bytes)
        assertArrayEquals(last, decodedLast.bytes)
    }

    @Test fun rejectsChunkFromDifferentTransferAndWrongChunkLength() {
        val manifest = NearbyMediaFrame.manifest(
            "voice.ogg", "audio/ogg", 3L, MessageDigest.getInstance("SHA-256").digest(byteArrayOf(1, 2, 3)),
        )
        val foreignId = UUID.randomUUID().toString()
        val foreignFrame = NearbyMediaFrame.encodeChunk(
            NearbyMediaFrame.MediaChunk(foreignId, 0, byteArrayOf(1, 2, 3)), 1,
        )
        assertThrows(IllegalArgumentException::class.java) {
            NearbyMediaFrame.decodeChunk(foreignFrame, manifest)
        }

        // The encoder knows the chunk index/count, but only the receiver's
        // manifest knows the exact expected length of the final chunk.
        val shortFinalFrame = NearbyMediaFrame.encodeChunk(
            NearbyMediaFrame.MediaChunk(manifest.transferId, 0, byteArrayOf(1, 2)), 1,
        )
        assertThrows(IllegalArgumentException::class.java) {
            NearbyMediaFrame.decodeChunk(shortFinalFrame, manifest)
        }
    }

    @Test fun rejectsOversizedAndEmptyMedia() {
        assertThrows(IllegalArgumentException::class.java) {
            NearbyMediaFrame.manifest("empty.bin", "application/octet-stream", 0L, ByteArray(32))
        }
        assertThrows(IllegalArgumentException::class.java) {
            NearbyMediaFrame.manifest(
                "large.bin", "application/octet-stream", NearbyMediaFrame.MAX_MEDIA_BYTES + 1, ByteArray(32),
            )
        }
    }
}
