package app.gagachat.transport

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.util.ArrayDeque
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NearbyMediaAlbumTransferSessionTest {
    private class QueueChannel(
        private val frames: ArrayDeque<ByteArray>,
        private val beforeSend: () -> Unit = {},
    ) : NearbyFrameChannel {
        override fun send(payload: ByteArray) {
            beforeSend()
            frames.addLast(payload.copyOf())
        }
        override fun receive(): ByteArray = frames.pollFirst() ?: throw EOFException("Nearby peer disconnected.")
    }

    @Test
    fun transfersOrderedAlbumAndVerifiesEveryImageDigest() {
        val first = File.createTempFile("gaga-album-first", ".jpg")
        val second = File.createTempFile("gaga-album-second", ".png")
        val firstBytes = ByteArray(NearbyMediaFrame.CHUNK_BYTES + 13) { (it % 239).toByte() }
        val secondBytes = ByteArray(777) { (it % 193).toByte() }
        first.writeBytes(firstBytes)
        second.writeBytes(secondBytes)
        val frames = ArrayDeque<ByteArray>()
        var receiptRegistered = false
        var registeredManifest: NearbyMediaAlbumManifest? = null
        try {
            val senderChannel = QueueChannel(frames) {
                org.junit.Assert.assertTrue(
                    "Receipt registration must happen before the first album frame is sent.",
                    receiptRegistered,
                )
            }
            val sender = NearbyMediaAlbumTransferSession(senderChannel, "sender", "recipient", "conversation")
            val receiver = NearbyMediaAlbumTransferSession(QueueChannel(frames), "recipient", "sender", "conversation")
            val sent = sender.sendAlbum(
                listOf(
                    NearbyMediaAlbumTransferSession.Source(first, "image/jpeg"),
                    NearbyMediaAlbumTransferSession.Source(second, "image/png"),
                ),
                clientMessageId = "album-message-1",
                caption = "two photos",
                onManifestCreated = { manifest ->
                    registeredManifest = manifest
                    receiptRegistered = true
                },
            )
            assertEquals(sent, registeredManifest)
            // The session runner consumes the album control frame and passes
            // its bytes to receiveAlbum; only per-item GMED frames remain here.
            assertArrayEquals(NearbyMediaAlbumCodec.encode(sent), frames.removeFirst())
            val outputs = mutableListOf<ByteArrayOutputStream>()
            val received = receiver.receiveAlbum(NearbyMediaAlbumCodec.encode(sent), "conversation") { item ->
                ByteArrayOutputStream().also { outputs.add(it) }
            }
            assertEquals("album-message-1", received.manifest.clientMessageId)
            assertEquals(listOf(0, 1), received.items.map { it.item.position })
            assertEquals(2, received.items.size)
            assertArrayEquals(firstBytes, outputs[0].toByteArray())
            assertArrayEquals(secondBytes, outputs[1].toByteArray())
            received.items.forEachIndexed { index, item ->
                assertEquals(item.item.sha256Hex, item.verifiedSha256.joinToString("") { "%02x".format(it) })
                assertEquals(sent.items[index].transferId, item.item.transferId)
            }
            assertEquals(0, frames.size)
        } finally {
            first.delete()
            second.delete()
        }
    }

    @Test
    fun retryWithSameMessageIdKeepsAttachmentTransferIdsStable() {
        val first = File.createTempFile("gaga-album-retry-a", ".jpg")
        val second = File.createTempFile("gaga-album-retry-b", ".jpg")
        first.writeBytes(byteArrayOf(1, 2, 3, 4))
        second.writeBytes(byteArrayOf(5, 6, 7, 8))
        try {
            val sender = NearbyMediaAlbumTransferSession(
                QueueChannel(ArrayDeque()), "sender", "recipient", "conversation",
            )
            fun send() = sender.sendAlbum(
                listOf(
                    NearbyMediaAlbumTransferSession.Source(first, "image/jpeg"),
                    NearbyMediaAlbumTransferSession.Source(second, "image/jpeg"),
                ),
                clientMessageId = "stable-album-message",
            )
            val initial = send()
            val retry = send()
            assertEquals(
                initial.items.map { it.transferId },
                retry.items.map { it.transferId },
            )
        } finally {
            first.delete()
            second.delete()
        }
    }

    @Test
    fun senderRejectsImageMutationDuringStreaming() {
        val image = File.createTempFile("gaga-album-mutating", ".jpg")
        val original = ByteArray(NearbyMediaFrame.CHUNK_BYTES * 2) { (it % 251).toByte() }
        image.writeBytes(original)
        val frames = ArrayDeque<ByteArray>()
        var mutated = false
        val channel = object : NearbyFrameChannel {
            override fun send(payload: ByteArray) {
                frames.addLast(payload.copyOf())
                if (!mutated && payload.size > 6 && payload[5].toInt() == 2) {
                    mutated = true
                    image.writeBytes(original.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 0x7f).toByte() })
                }
            }
            override fun receive(): ByteArray = throw EOFException("not used")
        }
        try {
            val sender = NearbyMediaAlbumTransferSession(channel, "sender", "recipient", "conversation")
            assertThrows(IllegalArgumentException::class.java) {
                sender.sendAlbum(
                    listOf(
                        NearbyMediaAlbumTransferSession.Source(image, "image/jpeg"),
                        NearbyMediaAlbumTransferSession.Source(File.createTempFile("gaga-album-other", ".jpg").apply { writeBytes(byteArrayOf(1)) }, "image/jpeg"),
                    ),
                    "album-mutated",
                )
            }
            org.junit.Assert.assertTrue(mutated)
        } finally {
            image.delete()
        }
    }

    @Test
    fun interruptedAlbumDoesNotReturnACompletedAlbum() {
        val first = File.createTempFile("gaga-album-interrupt-a", ".jpg")
        val second = File.createTempFile("gaga-album-interrupt-b", ".jpg")
        first.writeBytes(ByteArray(NearbyMediaFrame.CHUNK_BYTES + 10) { 1 })
        second.writeBytes(ByteArray(NearbyMediaFrame.CHUNK_BYTES + 10) { 2 })
        val frames = ArrayDeque<ByteArray>()
        try {
            val sender = NearbyMediaAlbumTransferSession(QueueChannel(frames), "sender", "recipient", "conversation")
            val sent = sender.sendAlbum(
                listOf(
                    NearbyMediaAlbumTransferSession.Source(first, "image/jpeg"),
                    NearbyMediaAlbumTransferSession.Source(second, "image/jpeg"),
                ),
                "album-interrupted",
            )
            // The album control frame is supplied separately to receiveAlbum.
            assertArrayEquals(NearbyMediaAlbumCodec.encode(sent), frames.removeFirst())
            // Keep the first item's GMED manifest and only its first chunk.
            val truncated = ArrayDeque<ByteArray>()
            repeat(2) { truncated.addLast(frames.removeFirst()) }
            val receiver = NearbyMediaAlbumTransferSession(
                object : NearbyFrameChannel {
                    override fun send(payload: ByteArray) = error("not used")
                    override fun receive(): ByteArray = truncated.pollFirst() ?: throw EOFException("Interrupted")
                },
                "recipient", "sender", "conversation",
            )
            assertThrows(EOFException::class.java) {
                receiver.receiveAlbum(NearbyMediaAlbumCodec.encode(sent), "conversation") { ByteArrayOutputStream() }
            }
        } finally {
            first.delete()
            second.delete()
        }
    }
}
