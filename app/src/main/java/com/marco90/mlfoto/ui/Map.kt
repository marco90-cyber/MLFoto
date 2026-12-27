package com.marco90.mlfoto.ui

import android.content.Context
import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.location.LocationManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.ui.Alignment
import android.text.format.DateFormat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.osmdroid.util.BoundingBox
import org.osmdroid.views.overlay.TilesOverlay
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.Photo
import com.marco90.mlfoto.data.Place
import com.marco90.mlfoto.data.Places
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay
import org.osmdroid.views.overlay.Marker
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt

private val markerThumbs = LruCache<Long, Bitmap>(200)

/** Miniatura quadrata con il numero di foto del punto. */
private fun icon(ctx: Context, p: Photo, count: Int): BitmapDrawable {
    val d = ctx.resources.displayMetrics.density
    val side = (56 * d).roundToInt()
    val thumb = markerThumbs.get(p.id) ?: try {
        ctx.contentResolver.loadThumbnail(p.uri, Size(side, side), null).also { markerThumbs.put(p.id, it) }
    } catch (_: Exception) {
        null
    }
    val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    c.drawColor(Color.WHITE)
    val b = (3 * d).roundToInt()
    if (thumb != null) {
        val s = minOf(thumb.width, thumb.height)
        val x = (thumb.width - s) / 2
        val y = (thumb.height - s) / 2
        c.drawBitmap(thumb, android.graphics.Rect(x, y, x + s, y + s), android.graphics.Rect(b, b, side - b, side - b), null)
    }
    if (count > 1) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.rgb(43, 91, 181)
        c.drawCircle(side - 12 * d, 12 * d, 11 * d, paint)
        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 11 * d
        c.drawText(if (count > 999) "999+" else "$count", side - 12 * d, 16 * d, paint)
    }
    return BitmapDrawable(ctx.resources, out)
}

private class Pin(val lat: Double, val lon: Double, val photos: List<Photo>)

/** Raggruppa le foto vicine: la distanza dipende dallo zoom. */
private fun cluster(points: List<Pair<Photo, Place>>, zoom: Int): List<Pin> {
    val cell = 360.0 / 2.0.pow(zoom) / 3.0
    return points.groupBy { floor(it.second.lat / cell).toLong() to floor(it.second.lon / cell).toLong() }.values.map { g ->
        Pin(g.sumOf { it.second.lat } / g.size, g.sumOf { it.second.lon } / g.size, g.map { it.first })
    }
}

private val locationPermissions = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

private fun Context.canLocate() = locationPermissions.any { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

/** Dove ti trovi: prima l'ultima posizione nota, poi quella aggiornata. false se la posizione è spenta. */
@SuppressLint("MissingPermission")
private fun locate(ctx: Context, onFound: (GeoPoint) -> Unit): Boolean {
    val manager = ctx.getSystemService(LocationManager::class.java) ?: return false
    if (!manager.isLocationEnabled) return false
    val providers = manager.getProviders(true).filter { it != LocationManager.PASSIVE_PROVIDER }
    providers.mapNotNull { try { manager.getLastKnownLocation(it) } catch (_: Exception) { null } }
        .maxByOrNull { it.time }?.let { onFound(GeoPoint(it.latitude, it.longitude)) }
    val provider = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull { it in providers }
        ?: return true
    try {
        manager.getCurrentLocation(provider, null, ctx.mainExecutor) { l -> if (l != null) onFound(GeoPoint(l.latitude, l.longitude)) }
    } catch (_: Exception) {
    }
    return true
}

/** Il pallino blu "sei qui". */
private fun dot(ctx: Context): BitmapDrawable {
    val d = ctx.resources.displayMetrics.density
    val side = (24 * d).roundToInt()
    val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = Color.WHITE
    c.drawCircle(side / 2f, side / 2f, 11 * d, paint)
    paint.color = Color.rgb(26, 115, 232)
    c.drawCircle(side / 2f, side / 2f, 8 * d, paint)
    return BitmapDrawable(ctx.resources, out)
}

/** Mappa come in Google Foto: a tutto schermo, con sotto le foto della zona che si sta guardando. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(nav: Nav) {
    val ctx = LocalContext.current
    val photos by Library.photos.collectAsState()
    val places by Places.places.collectAsState()
    val indexing by Places.indexing.collectAsState()
    val points = remember(photos, places) { photos.orEmpty().mapNotNull { p -> places[p.id]?.let { p to it } } }
    var zoom by rememberSaveable { mutableStateOf(0.0) }
    var lat by rememberSaveable { mutableStateOf(0.0) }
    var lon by rememberSaveable { mutableStateOf(0.0) }
    // Cresce quando la mappa si muove: si ricalcolano le foto visibili
    var moved by remember { mutableIntStateOf(0) }
    var area by remember { mutableStateOf<BoundingBox?>(null) }
    val dark = isSystemInDarkTheme()
    // Il centro si può impostare solo dopo che la mappa ha una misura, altrimenti finisce nell'oceano
    var ready by remember { mutableStateOf(false) }
    var me by remember { mutableStateOf<GeoPoint?>(null) }
    var wentToMe by rememberSaveable { mutableStateOf(false) }

    val map = remember {
        Configuration.getInstance().load(ctx, ctx.getSharedPreferences("mappa", Context.MODE_PRIVATE))
        Configuration.getInstance().userAgentValue = ctx.packageName
        MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            isTilesScaledToDpi = true
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 3.0
            addOnFirstLayoutListener { _, _, _, _, _ -> ready = true }
        }
    }
    LaunchedEffect(dark) { map.overlayManager.tilesOverlay.setColorFilter(if (dark) TilesOverlay.INVERT_COLORS else null) }
    // Si parte dal luogo della foto più recente
    LaunchedEffect(ready, points.isNotEmpty()) {
        if (!ready) return@LaunchedEffect
        if (zoom == 0.0 || (!wentToMe && me == null && points.isNotEmpty() && lat == 42.0)) {
            val first = points.firstOrNull()?.second
            zoom = if (first == null) 5.0 else 11.0
            lat = first?.lat ?: 42.0
            lon = first?.lon ?: 12.5
        }
        map.controller.setZoom(zoom)
        map.controller.setCenter(GeoPoint(lat, lon))
        moved++
    }
    DisposableEffect(map) {
        val listener = object : MapListener {
            private fun remember(): Boolean {
                if (!ready || zoom == 0.0) return false
                zoom = map.zoomLevelDouble
                lat = map.mapCenter.latitude
                lon = map.mapCenter.longitude
                moved++
                return false
            }
            override fun onScroll(event: ScrollEvent?) = remember()
            override fun onZoom(event: ZoomEvent?) = remember()
        }
        map.addMapListener(listener)
        map.onResume()
        onDispose {
            map.removeMapListener(listener)
            map.onPause()
            map.onDetach()
        }
    }
    fun goToMe(point: GeoPoint) {
        wentToMe = true
        zoom = 13.0
        lat = point.latitude
        lon = point.longitude
        map.controller.setZoom(zoom)
        map.controller.setCenter(point)
        moved++
    }
    fun find(move: Boolean) {
        var go = move
        val on = locate(ctx) { point ->
            me = point
            if (go) {
                go = false
                goToMe(point)
            }
        }
        if (!on && move && wentToMe) Toast.makeText(ctx, "Attiva la posizione del telefono", Toast.LENGTH_SHORT).show()
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (ctx.canLocate()) find(move = true)
    }
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        // La prima volta si apre dove sei
        if (ctx.canLocate()) find(move = !wentToMe) else if (!wentToMe) ask.launch(locationPermissions)
    }
    // Si aspetta che il dito si fermi un attimo
    LaunchedEffect(moved) {
        delay(200)
        if (map.width > 0) area = map.boundingBox
    }
    LaunchedEffect(points, zoom.toInt(), me) {
        if (zoom == 0.0) return@LaunchedEffect
        val pins = withContext(Dispatchers.IO) {
            cluster(points, zoom.toInt()).sortedByDescending { it.photos.size }.take(150).map { it to icon(ctx, it.photos.first(), it.photos.size) }
        }
        map.overlays.clear()
        map.overlays.add(CopyrightOverlay(ctx))
        pins.forEach { (pin, image) ->
            map.overlays.add(Marker(map).apply {
                position = GeoPoint(pin.lat, pin.lon)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = image
                setInfoWindow(null)
                setOnMarkerClickListener { _, _ ->
                    if (pin.photos.size == 1) nav.push(Screen.Viewer(listOf(pin.photos[0].id), 0))
                    else map.controller.animateTo(position, map.zoomLevelDouble + 2.0, 500L)
                    // Un gruppo che non si divide più si apre come elenco
                    if (pin.photos.size > 1 && map.zoomLevelDouble >= 18.0) nav.push(Screen.Selection("${pin.photos.size} foto qui", pin.photos.map { it.id }))
                    true
                }
            })
        }
        me?.let { point ->
            map.overlays.add(Marker(map).apply {
                position = point
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = dot(ctx)
                setInfoWindow(null)
                setOnMarkerClickListener { _, _ -> true }
            })
        }
        map.invalidate()
    }

    val visible = remember(points, area) {
        val box = area
        if (box == null) emptyList() else points.filter { box.contains(it.second.lat, it.second.lon) }
    }
    val shown = remember(visible) { visible.map { it.first } }
    val ids = remember(shown) { shown.map { it.id } }
    // Le foto della zona divise per mese
    val months = remember(shown) { shown.groupBy { DateFormat.format("LLLL yyyy", it.date).toString() }.toList() }
    val city = remember(visible) {
        visible.mapNotNull { it.second.city.ifBlank { null } }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
    }
    val peek = 240.dp

    BottomSheetScaffold(
        sheetPeekHeight = peek,
        sheetContent = {
            Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f)) {
                Text(
                    when {
                        points.isEmpty() -> if (indexing) "Leggo le posizioni delle foto…" else "Nessuna foto con posizione"
                        shown.isEmpty() -> "Nessuna foto in questa zona"
                        else -> (if (shown.size == 1) "1 foto" else "${shown.size} foto") + (city?.let { " · $it" } ?: "")
                    },
                    Modifier.padding(horizontal = 20.dp).padding(bottom = 10.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
                LazyVerticalGrid(
                    GridCells.Fixed(4),
                    Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    months.forEach { (month, list) ->
                        item(span = { GridItemSpan(maxLineSpan) }, key = month) {
                            Text(
                                month.replaceFirstChar { it.uppercase() },
                                Modifier.padding(start = 16.dp, top = 10.dp, bottom = 6.dp),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        items(list, key = { "${it.video}${it.id}" }) { p ->
                            Thumb(p, false, onClick = { nav.push(Screen.Viewer(ids, ids.indexOf(p.id))) }, onLongClick = null)
                        }
                    }
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            AndroidView({ map }, Modifier.fillMaxSize().padding(bottom = peek - 24.dp).clipToBounds())
            FilledTonalIconButton({ nav.pop() }, Modifier.statusBarsPadding().padding(12.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro")
            }
            FilledTonalIconButton(
                onClick = {
                    when {
                        !ctx.canLocate() -> ask.launch(locationPermissions)
                        ctx.getSystemService(LocationManager::class.java)?.isLocationEnabled != true ->
                            Toast.makeText(ctx, "Attiva la posizione del telefono", Toast.LENGTH_SHORT).show()
                        else -> {
                            me?.let(::goToMe)
                            find(move = me == null)
                        }
                    }
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = peek + 16.dp).size(52.dp),
            ) { Icon(Icons.Outlined.MyLocation, "La mia posizione") }
        }
    }
}

@Composable
fun SelectionScreen(nav: Nav, title: String, ids: List<Long>) {
    val photos by Library.photos.collectAsState()
    val list = remember(photos) {
        val set = ids.toSet()
        photos?.filter { it.id in set }
    }
    PhotoGrid(nav, title, list, back = true)
}
