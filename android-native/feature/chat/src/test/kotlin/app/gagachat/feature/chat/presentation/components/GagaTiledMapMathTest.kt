package app.gagachat.feature.chat.presentation.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GagaTiledMapMathTest {
    @Test
    fun equatorAndPrimeMeridianMapToWorldCenter() {
        val (x, y) = mapWorld(latitude = 0.0, longitude = 0.0, zoom = 3)
        assertEquals(4.0, x, 1e-9)
        assertEquals(4.0, y, 1e-9)
    }

    @Test
    fun tileOffsetsCenterTheSelectedWorldPointInItsTile() {
        assertEquals(-128.0, mapTileOffsetDp(4, 4.5), 1e-9)
        assertEquals(128.0, mapTileOffsetDp(5, 4.5), 1e-9)
        assertEquals(-128.0, mapTileOffsetDp(8, 8.5), 1e-9)
    }

    @Test
    fun tileRequestsPrioritizePinTileThenExpandOutward() {
        val order = mapTileRequestOrder(1, 2)
        assertEquals(15, order.size)
        assertEquals(15, order.distinct().size)
        assertEquals(0 to 0, order.first())
        assertTrue(order.indexOf(0 to 0) < order.indexOf(1 to 0))
        assertTrue(order.indexOf(1 to 0) < order.indexOf(1 to 1))
        assertTrue(order.indexOf(1 to 1) < order.indexOf(1 to 2))
    }

    @Test
    fun initialTileBatchCoversCentreAndImmediateNeighbourhood() {
        val initial = mapTileInitialRequestOffsets(2, 2)
        assertEquals(9, initial.size)
        assertEquals(9, initial.distinct().size)
        assertTrue(initial.containsAll(
            listOf(-1 to -1, 0 to -1, 1 to -1, -1 to 0, 0 to 0,
                1 to 0, -1 to 1, 0 to 1, 1 to 1)
        ))
    }

    @Test
    fun worldCoordinateRoundTripsRepresentativeCoordinate() {
        val originalLatitude = 37.7749
        val originalLongitude = -122.4194
        val (x, y) = mapWorld(originalLatitude, originalLongitude, zoom = 16)
        val (latitude, longitude) = worldCoordinate(x, y, zoom = 16)
        assertEquals(originalLatitude, latitude, 1e-7)
        assertEquals(originalLongitude, longitude, 1e-7)
    }

    @Test
    fun latitudeIsClampedToWebMercatorLimit() {
        val (_, northY) = mapWorld(90.0, 0.0, zoom = 10)
        val (_, southY) = mapWorld(-90.0, 0.0, zoom = 10)
        assertTrue(northY >= 0.0)
        assertTrue(northY < 1.0)
        assertTrue(southY > 1023.0)
        assertTrue(southY <= 1024.0)
    }

    @Test
    fun worldCoordinateWrapsLongitudeAcrossAntimeridian() {
        val (_, longitude) = worldCoordinate(2.0, 4.0, zoom = 3)
        assertEquals(-90.0, longitude, 1e-9)
    }
}
