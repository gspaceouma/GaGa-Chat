package app.gagachat.transport

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class NearbyMediaAlbumProtocolTest {
    private fun item(position: Int, size: Long = 10L) = NearbyMediaAlbumItem(
        position = position,
        transferId = UUID.randomUUID().toString(),
        fileName = "photo-$position.jpg",
        mimeType = "image/jpeg",
        sizeBytes = size,
        sha256Hex = "a".repeat(64),
    )

    private fun manifest(items: List<NearbyMediaAlbumItem>) = NearbyMediaAlbumManifest(
        clientMessageId = "album-message-1",
        conversationId = "conversation-1",
        senderUserId = "sender",
        recipientUserId = "recipient",
        sentAtEpochMillis = System.currentTimeMillis(),
        caption = "Weekend",
        items = items,
    )

    @Test
    fun manifestRoundTripsWithOrderedItemsAndStableMessageId() {
        val original = manifest(listOf(item(0), item(1)))
        val decoded = NearbyMediaAlbumCodec.decode(NearbyMediaAlbumCodec.encode(original))
        assertEquals(original, decoded)
        assertEquals("album-message-1", decoded.clientMessageId)
        assertEquals(listOf(0, 1), decoded.items.map { it.position })
    }

    @Test
    fun rejectsNonContiguousPositionsAndDuplicateTransferIds() {
        assertFalse(runCatching { manifest(listOf(item(0), item(2))) }.isSuccess)
        val first = item(0)
        val duplicate = item(1).copy(transferId = first.transferId)
        assertFalse(runCatching { manifest(listOf(first, duplicate)) }.isSuccess)
    }

    @Test
    fun rejectsOversizedAggregateAndTooManyItems() {
        assertFalse(runCatching {
            manifest(listOf(item(0, 30L * 1024L * 1024L), item(1, 21L * 1024L * 1024L)))
        }.isSuccess)
        assertFalse(runCatching {
            manifest((0..NearbyMediaAlbumManifest.MAX_ITEMS).map { item(it) })
        }.isSuccess)
    }

    @Test
    fun rejectsNonImageMimeAndInvalidDigest() {
        assertFalse(runCatching { item(0).copy(mimeType = "application/pdf") }.isSuccess)
        assertFalse(runCatching { item(0).copy(sha256Hex = "bad") }.isSuccess)
    }

    @Test
    fun rejectsUnsupportedProtocolAndOversizedControlFrame() {
        val encoded = NearbyMediaAlbumCodec.encode(manifest(listOf(item(0), item(1))))
        val unsupported = encoded.toString(Charsets.UTF_8)
            .replace("\"protocolVersion\":1", "\"protocolVersion\":2")
        assertFalse(runCatching {
            NearbyMediaAlbumCodec.decode(unsupported.toByteArray(Charsets.UTF_8))
        }.isSuccess)
        assertFalse(runCatching {
            NearbyMediaAlbumCodec.decode(ByteArray(NearbyMediaAlbumManifest.MAX_MANIFEST_BYTES + 1))
        }.isSuccess)
    }
}
