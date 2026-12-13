package app.gagachat.feature.chat.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sinh
import kotlin.math.tan

/** Coordinate maths for the in-app tile map. Degrees are clamped to Web Mercator. */
internal fun mapWorld(latitude: Double, longitude: Double, zoom: Int): Pair<Double, Double> {
    val z = 2.0.pow(zoom)
    val lat = latitude.coerceIn(-85.0511, 85.0511)
    val y = (1 - ln(tan(Math.toRadians(lat)) + 1.0 / cos(Math.toRadians(lat))) / PI) / 2 * z
    return Pair(((longitude + 180.0) / 360.0 * z), y)
}

internal fun worldCoordinate(x: Double, y: Double, zoom: Int): Pair<Double, Double> {
    val n = 2.0.pow(zoom)
    val lat = Math.toDegrees(atan(sinh(PI * (1 - 2 * y / n))))
    val lon = x / n * 360 - 180
    return Pair(lat.coerceIn(-85.0511, 85.0511),
        ((lon + 540) % 360) - 180)
}

/** One raster tile is 256dp square in the Web Mercator scheme. */
private const val TILE_DP = 256

/** Tile top-left position relative to the viewport centre, in dp. */
internal fun mapTileOffsetDp(tileIndex: Int, centerCoordinate: Double): Double =
    (tileIndex - centerCoordinate) * TILE_DP

/** Request the centre tile first, then expand outward so the pin's map is visible
 * before peripheral tiles finish loading on slow or rate-limited connections. */
internal fun mapTileRequestOrder(halfX: Int, halfY: Int): List<Pair<Int, Int>> =
    buildList {
        for (dy in -halfY..halfY) {
            for (dx in -halfX..halfX) add(dx to dy)
        }
    }.sortedWith(
        compareBy<Pair<Int, Int>> { abs(it.first) + abs(it.second) }
            .thenBy { abs(it.second) }
            .thenBy { abs(it.first) }
            .thenBy { it.second }
            .thenBy { it.first },
    )

/** Load a useful 3×3 neighbourhood immediately; queue the remaining viewport
 * tiles in small batches so Compose screenshot/idle passes and slow networks
 * never leave the map showing only its centre tile for an extended period. */
internal fun mapTileInitialRequestOffsets(halfX: Int, halfY: Int): List<Pair<Int, Int>> {
    val immediate = mapTileRequestOrder(1, 1)
    return immediate.filter { (dx, dy) ->
        dx in -halfX..halfX && dy in -halfY..halfY
    }
}

/**
 * Zoom range. The floor keeps the whole world in view without the projection
 * degenerating; the ceiling is 19 because that is the deepest level the street
 * basemap carries — at 17-19 individual buildings and house footprints are
 * drawn, which is what makes a shared pin land on the right house rather than
 * the right block.
 */
internal const val MAP_MIN_ZOOM = 3
internal const val MAP_MAX_ZOOM = 19

/** Basemap tile endpoint. Esri's street map is key-free and carries roads,
 *  building footprints and house numbers down to zoom 19. */
private fun tileUrl(zoom: Int, x: Int, y: Int): String =
    "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/$zoom/$y/$x"

/**
 * Real, interactive map tiles inside GaGa, rather than launching another app
 * just to pick a location.
 *
 * The camera is owned by this composable, not by the caller. Dragging updates
 * the internal centre and the tiles move on the very next frame; the previous
 * implementation derived its centre from the `latitude`/`longitude` parameters,
 * so every drag frame had to round-trip through the parent before anything
 * moved, which read as sticky, laggy panning. [onSelected] is still invoked on
 * every camera change so the parent can track the chosen point, but rendering
 * no longer waits for it.
 *
 * Zoom is fractional while a pinch is in flight: the tile layer is scaled by
 * the leftover fraction so crossing a whole zoom level glides instead of
 * snapping. Tiles are requested through Coil with an explicit memory + disk
 * cache key, so panning back over ground you have already seen is instant and
 * a re-opened pin renders from disk instead of the network.
 */
@Composable
fun GagaTiledMap(
    latitude: Double,
    longitude: Double,
    zoom: Int,
    onSelected: ((Double, Double) -> Unit)?,
    modifier: Modifier = Modifier.height(205.dp),
    onZoomChanged: ((Int) -> Unit)? = null,
) {
    // Camera state. Seeded from the parameters, then owned locally.
    var centerLat by remember { mutableDoubleStateOf(latitude) }
    var centerLon by remember { mutableDoubleStateOf(longitude) }
    var zoomLevel by remember { mutableIntStateOf(zoom.coerceIn(MAP_MIN_ZOOM, MAP_MAX_ZOOM)) }
    // Residual 0..1 of the next zoom step, used to scale tiles mid-pinch.
    var fractional by remember { mutableFloatStateOf(0f) }
    var centerState by remember { mutableStateOf("Loading map…") }

    // Adopt a new pin pushed down by the parent (a different shared location).
    // Guarded by an epsilon so the parent echoing our own pan back down does
    // not fight the drag.
    LaunchedEffect(latitude, longitude) {
        if (abs(latitude - centerLat) > 1e-9 || abs(longitude - centerLon) > 1e-9) {
            centerLat = latitude
            centerLon = longitude
        }
    }
    LaunchedEffect(zoom) {
        val target = zoom.coerceIn(MAP_MIN_ZOOM, MAP_MAX_ZOOM)
        if (target != zoomLevel) {
            zoomLevel = target
            fractional = 0f
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        val density = LocalDensity.current
        val context = LocalContext.current
        val visibleWidth = maxWidth
        val visibleHeight = maxHeight
        val wPx = with(density) { visibleWidth.toPx() }
        val hPx = with(density) { visibleHeight.toPx() }
        val tilePx = with(density) { TILE_DP.dp.toPx() }

        val (centerX, centerY) = mapWorld(centerLat, centerLon, zoomLevel)
        val maxTile = 1 shl zoomLevel

        // Cover the viewport with the tiles it can actually display plus a compact
        // one-tile safety margin. Keep the request fan-out bounded: the former
        // extra ring on both axes could enqueue 49+ raster requests for a single
        // location preview, leaving visible gaps while the tile server throttled
        // or queued the rest.
        val halfX = ceil(wPx / (2f * tilePx)).toInt()
        val halfY = ceil(hPx / (2f * tilePx)).toInt()

        // Smooth zoom: scale the layer by the in-flight fraction.
        val layerScale = 2.0.pow(fractional.toDouble()).toFloat()

        val tileRequestOrder = remember(halfX, halfY) {
            mapTileRequestOrder(halfX, halfY)
        }
        val centerTileX = floor(centerX).toInt()
        val centerTileY = floor(centerY).toInt()

        // Compose starts every AsyncImage request as soon as it enters the tree.
        // Merely sorting the children does not serialize network work. Add tiles
        // in a short centre-out queue so a large viewport cannot burst 20–30
        // requests at once against the public raster endpoint.
        var activeTileOffsets by remember { mutableStateOf(listOf(0 to 0)) }
        LaunchedEffect(centerTileX, centerTileY, zoomLevel, halfX, halfY) {
            val initialBatch = mapTileInitialRequestOffsets(halfX, halfY)
            activeTileOffsets = initialBatch
            val initialSet = initialBatch.toSet()
            tileRequestOrder.filterNot { it in initialSet }.chunked(8).forEach { batch ->
                // The initial 3×3 neighbourhood is already active. Advance the
                // remaining visible tiles quickly enough to avoid a persistent
                // cross-shaped map while still limiting request bursts.
                delay(35)
                activeTileOffsets = activeTileOffsets + batch
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    transformOrigin = TransformOrigin.Center
                    scaleX = layerScale
                    scaleY = layerScale
                },
        ) {
            for ((dx, dy) in activeTileOffsets) {
                val tx = centerTileX + dx
                val ty = centerTileY + dy
                // No vertical wrap: past the poles there is no map.
                if (ty < 0 || ty >= maxTile) continue
                val wrapped = ((tx % maxTile) + maxTile) % maxTile
                val url = tileUrl(zoomLevel, wrapped, ty)
                AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(url)
                            .memoryCacheKey(url)
                            .diskCacheKey(url)
                            .crossfade(false)
                            .build(),
                        contentDescription = null,
                        onState = { state ->
                            if (dx == 0 && dy == 0) {
                                centerState = when (state) {
                                    is AsyncImagePainter.State.Success -> ""
                                    is AsyncImagePainter.State.Error -> "Map preview unavailable"
                                    else -> "Loading map…"
                                }
                            }
                        },
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .offset(
                                // Half a tile back, because offset() places the
                                // tile's top-left corner, not its centre.
                                x = visibleWidth / 2 + mapTileOffsetDp(tx, centerX).dp,
                                y = visibleHeight / 2 + mapTileOffsetDp(ty, centerY).dp,
                            )
                            .size(TILE_DP.dp),
                    )
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .then(
                    if (onSelected != null || onZoomChanged != null) {
                        Modifier
                            .pointerInput(Unit) {
                                detectTapGestures { pos: Offset ->
                                    // Read the camera at gesture time so the tap
                                    // lands on what the user is actually seeing.
                                    val (cx, cy) = mapWorld(centerLat, centerLon, zoomLevel)
                                    val effectiveTilePx = tilePx * layerScale
                                    val x = cx + (pos.x - wPx / 2f) / effectiveTilePx
                                    val y = cy + (pos.y - hPx / 2f) / effectiveTilePx
                                    val (lat, lon) = worldCoordinate(x, y, zoomLevel)
                                    centerLat = lat
                                    centerLon = lon
                                    onSelected?.invoke(lat, lon)
                                }
                            }
                            // One finger pans continuously; two fingers pinch to
                            // zoom. Pointer input stays alive while Compose
                            // redraws tiles, so a drag never stutters mid-gesture.
                            .pointerInput(tilePx) {
                                detectTransformGestures { _, pan, gestureZoom, _ ->
                                    if (pan != Offset.Zero) {
                                        val (cx, cy) = mapWorld(centerLat, centerLon, zoomLevel)
                                        val effectiveTilePx = tilePx * layerScale
                                        val x = cx - pan.x / effectiveTilePx
                                        val y = cy - pan.y / effectiveTilePx
                                        val (lat, lon) = worldCoordinate(x, y, zoomLevel)
                                        centerLat = lat
                                        centerLon = lon
                                        onSelected?.invoke(lat, lon)
                                    }
                                    if (gestureZoom.isFinite() &&
                                        abs(gestureZoom - 1f) > 0.003f &&
                                        onZoomChanged != null
                                    ) {
                                        fractional += (ln(gestureZoom.toDouble()) / ln(2.0)).toFloat()
                                        // Consume whole steps. Each one is
                                        // reported up so the parent's zoom
                                        // buttons and label stay in sync.
                                        while (fractional >= 1f || fractional <= -1f) {
                                            val step = if (fractional >= 1f) 1 else -1
                                            fractional -= step
                                            val next = (zoomLevel + step)
                                                .coerceIn(MAP_MIN_ZOOM, MAP_MAX_ZOOM)
                                            if (next != zoomLevel) {
                                                zoomLevel = next
                                                onZoomChanged.invoke(next)
                                            } else {
                                                // Already at the limit: drop the
                                                // residual so the layer does not
                                                // stay visually stretched.
                                                fractional = 0f
                                                break
                                            }
                                        }
                                    }
                                }
                            }
                    } else {
                        Modifier
                    },
                ),
        )

        Icon(
            Icons.Outlined.LocationOn,
            contentDescription = "Selected location pin",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = (-17).dp)
                .size(34.dp),
        )

        if (centerState.isNotEmpty()) {
            Text(
                centerState,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.95f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }

        Text(
            "© Esri · World Street Map",
            // Cartographic attribution stays compact when app body text grows;
            // Android's system font scaling still applies to these sp values.
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .background(Color.Black.copy(alpha = 0.65f))
                .padding(horizontal = 5.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun LocationMapViewerDialog(
    title: String,
    latitude: Double,
    longitude: Double,
    onDismiss: () -> Unit,
) {
    var zoom by remember { mutableIntStateOf(16) }
    var centerLat by remember(latitude, longitude) { mutableDoubleStateOf(latitude) }
    var centerLon by remember(longitude) { mutableDoubleStateOf(longitude) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GagaTiledMap(
                    latitude = centerLat,
                    longitude = centerLon,
                    zoom = zoom,
                    onSelected = { lat, lon -> centerLat = lat; centerLon = lon },
                    onZoomChanged = { zoom = it },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        String.format(Locale.US, "%.5f, %.5f", centerLat, centerLon),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { zoom = (zoom - 1).coerceAtLeast(MAP_MIN_ZOOM) }) {
                        Icon(Icons.Outlined.Remove, contentDescription = "Zoom out")
                    }
                    IconButton(onClick = { zoom = (zoom + 1).coerceAtMost(MAP_MAX_ZOOM) }) {
                        Icon(Icons.Default.Add, contentDescription = "Zoom in")
                    }
                }
                Text(
                    "Shared pin · viewable inside GaGa. Directions can still open your preferred navigation app.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
