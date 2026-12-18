package app.gagachat.transport

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.util.ArrayDeque
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NearbyMediaTransferSessionTest {
    private class QueueChannel(private val frames: ArrayDeque<ByteArray>) : NearbyFrameChannel {
        override fun send(payload: ByteArray) { frames.addLast(payload.copyOf()) }
        override fun receive(): ByteArray = frames.removeFirst()
    }

    @Test
    fun streamsLargeAttachmentWithStableMessageIdentityAndVerifiedDigest() {
        val source = File.createTempFile("gaga-nearby-source", ".mp4")
        val payload = ByteArray(NearbyMediaFrame.CHUNK_BYTES * 2 + 19) { (it % 251).toByte() }
        source.writeBytes(payload)
        val frames = ArrayDeque<ByteArray>()
        val sender = NearbyMediaTransferSession(QueueChannel(frames), "sender", "recipient", "conversation")
        val receiver = NearbyMediaTransferSession(QueueChannel(frames), "recipient", "sender", "conversation")
        try {
            val transferId = UUID.randomUUID().toString()
            val sent = sender.sendFile(
                file = source, mimeType = "video/mp4", clientMessageId = UUID.randomUUID().toString(),
                messageType = "VIDEO", caption = "test clip", durationMs = 1_200L,
                transferId = transferId,
            )
            assertEquals(transferId, sent.transferId)
            val output = ByteArrayOutputStream()
            val received = receiver.receiveFile(output, "conversation")
            assertEquals(sent.transferId, received.envelope.transferId)
            assertEquals(sent.clientMessageId, received.envelope.clientMessageId)
            assertEquals("sender", received.envelope.senderUserId)
            assertArrayEquals(payload, output.toByteArray())
            assertArrayEquals(received.manifest.sha256, received.verifiedSha256)
            assertEquals(0, frames.size)
        } finally {
            source.delete()
        }
    }

    @Test
    fun interruptedTransferNeverReturnsVerifiedMedia() {
        val source = File.createTempFile("gaga-nearby-interrupted", ".bin")
        val payload = ByteArray(NearbyMediaFrame.CHUNK_BYTES + 11) { (it % 197).toByte() }
        source.writeBytes(payload)
        val frames = ArrayDeque<ByteArray>()
        try {
            val sender = NearbyMediaTransferSession(QueueChannel(frames), "sender", "recipient", "conversation")
            sender.sendFile(source, "image/jpeg", "message-interrupted", "IMAGE")
            // Keep the envelope, manifest and first chunk, then simulate a dropped connection.
            frames.removeLast()
            val interruptedChannel = object : NearbyFrameChannel {
                override fun send(payload: ByteArray) = error("Receiver must not send during this transfer.")
                override fun receive(): ByteArray = frames.pollFirst() ?: throw EOFException("Nearby peer disconnected.")
            }
            val receiver = NearbyMediaTransferSession(interruptedChannel, "recipient", "sender", "conversation")
            val output = ByteArrayOutputStream()
            assertThrows(EOFException::class.java) {
                receiver.receiveFile(output, "conversation")
            }
            assertEquals(NearbyMediaFrame.CHUNK_BYTES, output.size())
            assertArrayEquals(payload.copyOfRange(0, NearbyMediaFrame.CHUNK_BYTES), output.toByteArray())
        } finally {
            source.delete()
        }
    }

    @Test
    fun refusesWrongConversationBeforeReadingFrames() {
        val receiver = NearbyMediaTransferSession(QueueChannel(ArrayDeque()), "recipient", "sender", "conversation-A")
        assertThrows(IllegalArgumentException::class.java) {
            receiver.receiveFile(ByteArrayOutputStream(), "conversation-B")
        }
    }

    @Test
    fun refusesExecutableMimeTypesBeforeSending() {
        val source = File.createTempFile("gaga-nearby-source", ".exe")
        source.writeBytes(byteArrayOf(1, 2, 3))
        try {
            val frames = ArrayDeque<ByteArray>()
            val sender = NearbyMediaTransferSession(QueueChannel(frames), "sender", "recipient", "conversation")
            assertThrows(IllegalArgumentException::class.java) {
                sender.sendFile(source, "application/x-msdownload", "message-1", "FILE")
            }
            assertEquals(0, frames.size)
        } finally {
            source.delete()
        }
    }

    @Test
    fun rejectsUnexpectedPeerBeforeReadingManifest() {
        val frames = ArrayDeque<ByteArray>()
        val manifest = NearbyMediaFrame.manifest(
            "image.jpg", "image/jpeg", 1L,
            java.security.MessageDigest.getInstance("SHA-256").digest(byteArrayOf(7)),
        )
        val envelope = NearbyMediaTransferEnvelope(
            transferId = manifest.transferId, clientMessageId = "message-1",
            conversationId = "conversation", senderUserId = "attacker",
            recipientUserId = "recipient", sentAtEpochMillis = System.currentTimeMillis(),
            messageType = "IMAGE",
        )
        frames.add(NearbyMediaTransferCodec.encode(envelope))
        val receiver = NearbyMediaTransferSession(QueueChannel(frames), "recipient", "sender", "conversation")
        assertThrows(IllegalArgumentException::class.java) {
            receiver.receiveFile(ByteArrayOutputStream(), "conversation")
        }
    }
}
