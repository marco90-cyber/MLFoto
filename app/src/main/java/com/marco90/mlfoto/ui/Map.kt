package com.marco90.mlfoto.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(nav: Nav) {
    val ctx = LocalContext.current
    val photos by Library.photos.collectAsState()
    val places by Places.places.collectAsState()
    val points = remember(photos, places) { photos.orEmpty().mapNotNull { p -> places[p.id]?.takeIf { !p.video }?.let { p to it } } }
    var zoom by rememberSaveable { mutableStateOf(0.0) }
    var lat by rememberSaveable { mutableStateOf(0.0) }
    var lon by rememberSaveable { mutableStateOf(0.0) }

    val map = remember {
        Configuration.getInstance().load(ctx, ctx.getSharedPreferences("mappa", Context.MODE_PRIVATE))
        Configuration.getInstance().userAgentValue = ctx.packageName
        MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 3.0
        }
    }
    // Si parte dal luogo della foto più recente
    LaunchedEffect(points.isNotEmpty()) {
        if (zoom == 0.0) {
            val first = points.firstOrNull()?.second
            zoom = if (first == null) 5.0 else 9.0
            lat = first?.lat ?: 42.0
            lon = first?.lon ?: 12.5
        }
        map.controller.setZoom(zoom)
        map.controller.setCenter(GeoPoint(lat, lon))
    }
    DisposableEffect(map) {
        val listener = object : MapListener {
            private fun remember(): Boolean {
                zoom = map.zoomLevelDouble
                lat = map.mapCenter.latitude
                lon = map.mapCenter.longitude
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
    LaunchedEffect(points, zoom.toInt()) {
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
                    else nav.push(Screen.Selection("${pin.photos.size} foto qui", pin.photos.map { it.id }))
                    true
                }
            })
        }
        map.invalidate()
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(if (points.isEmpty()) "Nessuna foto con posizione" else "Mappa") },
            navigationIcon = { IconButton({ nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
        )
        AndroidView({ map }, Modifier.fillMaxSize().navigationBarsPadding().clipToBounds())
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
