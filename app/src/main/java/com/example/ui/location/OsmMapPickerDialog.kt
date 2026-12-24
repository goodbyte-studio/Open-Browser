package com.example.ui.location

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.engine.geolocation.GeocodedPlace
import com.example.engine.geolocation.LocationGeocodingService
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Pure Web Mercator math for OpenStreetMap slippy-map tiles (256px base tile size).
 */
internal object WebMercatorMath {
    const val TILE_SIZE = 256.0
    const val MIN_ZOOM = 2
    const val MAX_ZOOM = 18
    const val MAX_LAT = 85.05112878

    fun clampLat(lat: Double): Double = lat.coerceIn(-MAX_LAT, MAX_LAT)

    fun wrapLng(lng: Double): Double {
        var normalized = ((lng + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
        if (normalized == -180.0 && lng > 0.0) normalized = 180.0
        return normalized
    }

    fun latLngToWorldPx(lat: Double, lng: Double, zoom: Double): Pair<Double, Double> {
        val safeLat = clampLat(lat)
        val safeLng = lng.coerceIn(-180.0, 180.0)
        val mapSize = TILE_SIZE * 2.0.pow(zoom)
        val x = (safeLng + 180.0) / 360.0 * mapSize
        val latRad = safeLat * PI / 180.0
        val sinLat = kotlin.math.sin(latRad)
        val y = (0.5 - ln((1.0 + sinLat) / (1.0 - sinLat)) / (4.0 * PI)) * mapSize
        return x to y
    }

    fun worldPxToLatLng(worldX: Double, worldY: Double, zoom: Double): Pair<Double, Double> {
        val mapSize = TILE_SIZE * 2.0.pow(zoom)
        val clampedY = worldY.coerceIn(0.0, mapSize)
        val lng = wrapLng(worldX / mapSize * 360.0 - 180.0)
        val n = PI - 2.0 * PI * clampedY / mapSize
        val lat = clampLat((180.0 / PI) * atan(sinh(n)))
        return lat to lng
    }

    fun latLngToTileXY(lat: Double, lng: Double, zoom: Int): Pair<Int, Int> {
        val (wx, wy) = latLngToWorldPx(lat, lng, zoom.toDouble())
        val tileCount = 1 shl zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val tx = (floor(wx / TILE_SIZE).toInt()).coerceIn(0, tileCount - 1)
        val ty = (floor(wy / TILE_SIZE).toInt()).coerceIn(0, tileCount - 1)
        return tx to ty
    }

    fun isValidZoom(zoom: Double): Boolean = zoom.isFinite() && zoom in MIN_ZOOM.toDouble()..MAX_ZOOM.toDouble()
}

private object OsmTileCache {
    private const val MAX_CACHED_TILES = 64
    private const val TILE_USER_AGENT = "OpenBrowserAndroid/1.0 (interactive location picker)"
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 6_000

    private val cache = LruCache<String, Bitmap>(MAX_CACHED_TILES)

    fun key(z: Int, x: Int, y: Int): String = "$z/$x/$y"

    fun get(z: Int, x: Int, y: Int): Bitmap? = cache.get(key(z, x, y))

    suspend fun loadTile(z: Int, x: Int, y: Int): Bitmap? = withContext(Dispatchers.IO) {
        val tileKey = key(z, x, y)
        cache.get(tileKey)?.let { return@withContext it }
        runCatching {
            val url = URL("https://tile.openstreetmap.org/$z/$x/$y.png")
            val conn = (url.openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", TILE_USER_AGENT)
            }
            try {
                if (conn.responseCode !in 200..299) return@withContext null
                val bitmap = BitmapFactory.decodeStream(conn.inputStream) ?: return@withContext null
                cache.put(tileKey, bitmap)
                bitmap
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OsmMapPickerDialog(
    initialLatitude: Double,
    initialLongitude: Double,
    initialLabel: String?,
    onConfirm: (latitude: Double, longitude: Double, suggestedName: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var centerLat by remember { mutableDoubleStateOf(WebMercatorMath.clampLat(initialLatitude)) }
    var centerLng by remember { mutableDoubleStateOf(WebMercatorMath.wrapLng(initialLongitude)) }
    var zoomFloat by remember { mutableDoubleStateOf(13.0) }
    var selectedPlaceLabel by remember { mutableStateOf(initialLabel) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<GeocodedPlace>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var loadedTiles by remember { mutableStateOf<Map<String, Bitmap>>(emptyMap()) }
    var tilesFailedOffline by remember { mutableStateOf(false) }
    var tileFetchTick by remember { mutableIntStateOf(0) }

    val discreteZoom = zoomFloat.roundToInt().coerceIn(WebMercatorMath.MIN_ZOOM, WebMercatorMath.MAX_ZOOM)
    val tileScale = 2.0.pow(zoomFloat - discreteZoom).toFloat()
    val scaledTilePx = (WebMercatorMath.TILE_SIZE * tileScale).toFloat()

    // Fetch visible OSM tiles whenever the center, zoom, or canvas size changes
    LaunchedEffect(
        (centerLat * 1000).roundToInt(),
        (centerLng * 1000).roundToInt(),
        discreteZoom,
        canvasSize.width,
        canvasSize.height,
        tileFetchTick,
    ) {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) return@LaunchedEffect
        val tileCount = 1 shl discreteZoom
        val (centerWx, centerWy) = WebMercatorMath.latLngToWorldPx(centerLat, centerLng, discreteZoom.toDouble())
        val halfW = canvasSize.width / 2.0
        val halfH = canvasSize.height / 2.0
        val minTx = floor((centerWx - halfW) / WebMercatorMath.TILE_SIZE).toInt()
        val maxTx = ceil((centerWx + halfW) / WebMercatorMath.TILE_SIZE).toInt()
        val minTy = floor((centerWy - halfH) / WebMercatorMath.TILE_SIZE).toInt().coerceAtLeast(0)
        val maxTy = ceil((centerWy + halfH) / WebMercatorMath.TILE_SIZE).toInt().coerceAtMost(tileCount - 1)

        val needed = buildList {
            for (ty in minTy..maxTy) {
                for (txRaw in minTx..maxTx) {
                    val tx = ((txRaw % tileCount) + tileCount) % tileCount
                    add(Triple(discreteZoom, tx, ty))
                }
            }
        }.take(24)

        val immediate = loadedTiles.toMutableMap()
        val missing = mutableListOf<Triple<Int, Int, Int>>()
        for ((z, x, y) in needed) {
            val k = OsmTileCache.key(z, x, y)
            val cached = OsmTileCache.get(z, x, y)
            if (cached != null) {
                immediate[k] = cached
            } else {
                missing.add(Triple(z, x, y))
            }
        }
        if (immediate.size != loadedTiles.size) {
            loadedTiles = immediate
        }
        if (missing.isEmpty()) {
            tilesFailedOffline = false
            return@LaunchedEffect
        }

        val results = coroutineScope {
            missing.map { (z, x, y) ->
                async(Dispatchers.IO) {
                    OsmTileCache.key(z, x, y) to OsmTileCache.loadTile(z, x, y)
                }
            }.awaitAll()
        }
        val nextMap = loadedTiles.toMutableMap()
        var successCount = 0
        for ((k, bmp) in results) {
            if (bmp != null) {
                nextMap[k] = bmp
                successCount++
            }
        }
        // Keep map bounded to visible + recently viewed tiles
        if (nextMap.size > 64) {
            val trimmed = nextMap.entries.toList().takeLast(48).associate { it.key to it.value }
            loadedTiles = trimmed
        } else {
            loadedTiles = nextMap
        }
        tilesFailedOffline = successCount == 0 && needed.none { (z, x, y) -> nextMap.containsKey(OsmTileCache.key(z, x, y)) }
    }

    fun runSearch() {
        val q = searchQuery.trim()
        if (q.isEmpty()) return
        isSearching = true
        searchError = null
        scope.launch {
            val result = LocationGeocodingService.searchPlaces(context, q)
            isSearching = false
            result.onSuccess { places ->
                if (places.isEmpty()) {
                    searchResults = emptyList()
                    searchError = context.getString(R.string.location_search_no_results)
                } else if (places.size == 1) {
                    val only = places.first()
                    centerLat = WebMercatorMath.clampLat(only.latitude)
                    centerLng = WebMercatorMath.wrapLng(only.longitude)
                    zoomFloat = 15.0
                    selectedPlaceLabel = only.shortName
                    searchResults = emptyList()
                } else {
                    searchResults = places
                }
            }.onFailure { err ->
                searchResults = emptyList()
                searchError = err.message ?: context.getString(R.string.location_search_failed)
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("osm_map_picker_dialog"),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars),
            ) {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("osm_map_close_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.clear_dialog_cancel),
                            )
                        }
                    },
                    title = {
                        Text(
                            text = stringResource(R.string.location_map_picker_title),
                            style = MaterialTheme.typography.titleLarge,
                        )
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Inline pin-code / place jump bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = {
                                searchQuery = it
                                searchError = null
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.location_search_placeholder),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("osm_map_search_input"),
                        )
                        IconButton(
                            onClick = { runSearch() },
                            enabled = !isSearching,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .testTag("osm_map_search_button"),
                        ) {
                            if (isSearching) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = stringResource(R.string.location_search_action),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }

                    searchError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    if (searchResults.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 180.dp),
                        ) {
                            LazyColumn {
                                items(searchResults) { place ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                centerLat = WebMercatorMath.clampLat(place.latitude)
                                                centerLng = WebMercatorMath.wrapLng(place.longitude)
                                                zoomFloat = 15.0
                                                selectedPlaceLabel = place.shortName
                                                searchResults = emptyList()
                                            }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                    ) {
                                        Text(
                                            text = place.shortName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (place.subtitle.isNotBlank()) {
                                            Text(
                                                text = place.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                }
                            }
                        }
                    }
                }

                // Interactive OSM Tile Map Canvas
                val gridLineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                val mapBgColor = MaterialTheme.colorScheme.surfaceContainerHigh
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(mapBgColor)
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextZoom = (zoomFloat + ln(zoom.toDouble().coerceAtLeast(0.5)) / ln(2.0))
                                    .coerceIn(WebMercatorMath.MIN_ZOOM.toDouble(), WebMercatorMath.MAX_ZOOM.toDouble())
                                val (curWx, curWy) = WebMercatorMath.latLngToWorldPx(centerLat, centerLng, nextZoom)
                                val (newLat, newLng) = WebMercatorMath.worldPxToLatLng(
                                    worldX = curWx - pan.x.toDouble(),
                                    worldY = curWy - pan.y.toDouble(),
                                    zoom = nextZoom,
                                )
                                centerLat = newLat
                                centerLng = newLng
                                zoomFloat = nextZoom
                                selectedPlaceLabel = null
                            }
                        }
                        .testTag("osm_map_canvas"),
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val width = size.width
                        val height = size.height
                        if (width <= 0f || height <= 0f) return@Canvas

                        // Subtle grid fallback when tiles are loading or offline
                        val step = 64.dp.toPx()
                        var gx = (width / 2f) % step
                        while (gx < width) {
                            drawLine(gridLineColor, Offset(gx, 0f), Offset(gx, height), strokeWidth = 1f)
                            gx += step
                        }
                        var gy = (height / 2f) % step
                        while (gy < height) {
                            drawLine(gridLineColor, Offset(0f, gy), Offset(width, gy), strokeWidth = 1f)
                            gy += step
                        }

                        val tileCount = 1 shl discreteZoom
                        val (centerWx, centerWy) = WebMercatorMath.latLngToWorldPx(
                            centerLat,
                            centerLng,
                            discreteZoom.toDouble(),
                        )
                        val scaledCenterWx = centerWx * tileScale
                        val scaledCenterWy = centerWy * tileScale
                        val halfW = width / 2f
                        val halfH = height / 2f

                        val minTx = floor((scaledCenterWx - halfW) / scaledTilePx).toInt()
                        val maxTx = ceil((scaledCenterWx + halfW) / scaledTilePx).toInt()
                        val minTy = floor((scaledCenterWy - halfH) / scaledTilePx).toInt().coerceAtLeast(0)
                        val maxTy = ceil((scaledCenterWy + halfH) / scaledTilePx).toInt().coerceAtMost(tileCount - 1)

                        for (ty in minTy..maxTy) {
                            for (txRaw in minTx..maxTx) {
                                val tx = ((txRaw % tileCount) + tileCount) % tileCount
                                val bmp = loadedTiles[OsmTileCache.key(discreteZoom, tx, ty)] ?: continue
                                val drawX = (txRaw * scaledTilePx - scaledCenterWx + halfW).roundToInt()
                                val drawY = (ty * scaledTilePx - scaledCenterWy + halfH).roundToInt()
                                val drawSize = ceil(scaledTilePx).toInt().coerceAtLeast(1)
                                drawImage(
                                    image = bmp.asImageBitmap(),
                                    dstOffset = IntOffset(drawX, drawY),
                                    dstSize = IntSize(drawSize, drawSize),
                                )
                            }
                        }
                    }

                    // Centered pin crosshair
                    Box(
                        modifier = Modifier.align(Alignment.Center),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        )
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = stringResource(R.string.location_map_pin_cd),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .size(40.dp)
                                .offset { IntOffset(0, (-18.dp.toPx()).roundToInt()) },
                        )
                    }

                    // Offline fallback hint pill
                    if (tilesFailedOffline) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 12.dp, start = 16.dp, end = 16.dp)
                                .clickable { tileFetchTick++ },
                        ) {
                            Text(
                                text = stringResource(R.string.location_map_offline_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }

                    // Zoom + / - buttons (48.dp touch targets)
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 14.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            shadowElevation = 3.dp,
                            color = MaterialTheme.colorScheme.surface,
                        ) {
                            IconButton(
                                onClick = {
                                    zoomFloat = (zoomFloat + 1.0).coerceAtMost(WebMercatorMath.MAX_ZOOM.toDouble())
                                },
                                modifier = Modifier.testTag("osm_map_zoom_in"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(R.string.location_map_zoom_in_cd),
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            shadowElevation = 3.dp,
                            color = MaterialTheme.colorScheme.surface,
                        ) {
                            IconButton(
                                onClick = {
                                    zoomFloat = (zoomFloat - 1.0).coerceAtLeast(WebMercatorMath.MIN_ZOOM.toDouble())
                                },
                                modifier = Modifier.testTag("osm_map_zoom_out"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Remove,
                                    contentDescription = stringResource(R.string.location_map_zoom_out_cd),
                                )
                            }
                        }
                    }

                    // OSM Attribution
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 10.dp, bottom = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.location_map_attribution),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                // Bottom coordinate readout & confirm CTA
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = selectedPlaceLabel ?: stringResource(R.string.location_map_selected_pin),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = String.format(Locale.US, "%.5f, %.5f", centerLat, centerLng) +
                                        " · Z$discreteZoom",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Button(
                            onClick = { onConfirm(centerLat, centerLng, selectedPlaceLabel) },
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("osm_map_confirm_button"),
                        ) {
                            Text(stringResource(R.string.location_map_use_location))
                        }
                    }
                }
            }
        }
    }
}
