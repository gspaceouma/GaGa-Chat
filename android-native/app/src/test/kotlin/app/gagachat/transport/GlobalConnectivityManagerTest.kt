package app.gagachat.transport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalConnectivityManagerTest {
    @Test fun invalidNetworkIsOfflineRegardlessOfAdvertisedBandwidth() {
        assertEquals(LinkQuality.OFFLINE, NetworkSnapshot.quality(false, 10_000))
    }

    @Test fun conservativeBandwidthBandsAreStable() {
        assertEquals(LinkQuality.VERY_POOR, NetworkSnapshot.quality(true, 149))
        assertEquals(LinkQuality.POOR, NetworkSnapshot.quality(true, 511))
        assertEquals(LinkQuality.FAIR, NetworkSnapshot.quality(true, 1_999))
        assertEquals(LinkQuality.GOOD, NetworkSnapshot.quality(true, 2_000))
        assertEquals(LinkQuality.UNKNOWN, NetworkSnapshot.quality(true, null))
    }

    @Test fun meteredNetworkIsClassifiedAsLowConnectivity() {
        val snapshot = NetworkSnapshot(
            connected = true,
            validatedInternet = true,
            metered = true,
            kind = NetworkKind.CELLULAR,
            downstreamKbps = 5_000,
            upstreamKbps = 1_000,
            quality = LinkQuality.GOOD,
        )
        assertTrue(snapshot.lowConnectivity)
        assertTrue(snapshot.usableForRealtime)
    }

    @Test fun offlineSnapshotCannotBeUsedForRealtime() {
        val snapshot = NetworkSnapshot.offline()
        assertFalse(snapshot.usableForRealtime)
        assertTrue(snapshot.lowConnectivity)
    }
}
