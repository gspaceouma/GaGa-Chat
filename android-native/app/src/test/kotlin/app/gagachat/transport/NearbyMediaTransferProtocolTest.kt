package app.gagachat.transport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class NearbyMediaTransferProtocolTest {
    private fun envelope(type: String = "IMAGE") = NearbyMediaTransferEnvelope(
        transferId = UUID.randomUUID().toString(),
        clientMessageId = "client-message-123",
        conversationId = "conversation-456",
        senderUserId = "sender-user",
        recipientUserId = "recipient-user",
        sentAtEpochMillis = 1_800_000_000_000L,
        messageType = type,
    )

    @Test
    fun metadataRoundTripsAndRetainsStableMessageIdentity() {
        val original = envelope()
        val decoded = NearbyMediaTransferCodec.decode(NearbyMediaTransferCodec.encode(original))
        assertEquals(original, decoded)
        assertEquals(original.clientMessageId, decoded.clientMessageId)
        assertEquals(original.transferId, decoded.transferId)
    }

    @Test
    fun metadataRejectsUnsupportedProtocolAndOversizedFrame() {
        val encoded = NearbyMediaTransferCodec.encode(envelope())
        val oversized = ByteArray(NearbyMediaTransferCodec.MAX_ENVELOPE_BYTES + 1)
        assertFalse(runCatching { NearbyMediaTransferCodec.decode(oversized) }.isSuccess)
        val unsupported = encoded.toString(Charsets.UTF_8)
            .replace("\"protocolVersion\":1", "\"protocolVersion\":2")
        assertFalse(runCatching {
            NearbyMediaTransferCodec.decode(unsupported.toByteArray(Charsets.UTF_8))
        }.isSuccess)
    }

    @Test
    fun metadataRejectsUnsupportedMessageType() {
        assertFalse(runCatching { NearbyMediaTransferCodec.encode(envelope(type = "CALL")) }.isSuccess)
    }

    @Test
    fun filenameSanitizationRemovesTraversalAndSeparators() {
        assertEquals("report final.pdf", NearbyMediaTransferCodec.safeFileName("../../report final.pdf"))
        assertEquals("nearby-attachment", NearbyMediaTransferCodec.safeFileName("..."))
    }

    @Test
    fun mimeAllowlistRejectsExecutableAndUnknownTypes() {
        assertTrue(NearbyMediaTransferCodec.isAllowedMime("image/jpeg"))
        assertTrue(NearbyMediaTransferCodec.isAllowedMime("application/pdf"))
        assertFalse(NearbyMediaTransferCodec.isAllowedMime("application/x-msdownload"))
        assertFalse(NearbyMediaTransferCodec.isAllowedMime("text/html"))
    }
}
