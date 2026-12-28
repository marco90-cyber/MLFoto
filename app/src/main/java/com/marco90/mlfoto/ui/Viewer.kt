package com.marco90.mlfoto.ui

import kotlin.coroutines.cancellation.CancellationException
import com.marco90.mlfoto.data.Texts
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.MoreVert
import androidx.activity.compose.PredictiveBackHandler
import android.content.Context
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Brush
import androidx.exifinterface.media.ExifInterface
import kotlin.math.roundToInt
import android.content.Intent
import android.view.LayoutInflater
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import com.marco90.mlfoto.R
import kotlinx.coroutines.launch
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.marco90.mlfoto.data.Albums
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.Photo
import com.marco90.mlfoto.data.Places
import com.marco90.mlfoto.data.Server
import com.marco90.mlfoto.data.Special
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Trascinamenti verticali e pizzico per chiudere: la foto li passa al visualizzatore. */
class PageGestures(val onDrag: (Offset) -> Unit, val onPinch: (Float, Offset) -> Unit, val onRelease: () -> Unit)

@Composable
fun ViewerScreen(nav: Nav, ids: List<Long>, index: Int) {
    val ctx = LocalContext.current
    val photos by Library.photos.collectAsState()
    val list = remember(photos) {
        val byId = photos.orEmpty().associateBy { it.id }
        ids.mapNotNull { byId[it] }
    }
    if (list.isEmpty()) {
        LaunchedEffect(Unit) { nav.pop() }
        return
    }
    val pager = rememberPagerState(initialPage = index.coerceIn(0, list.lastIndex)) { list.size }
    var bars by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var addToAlbum by remember { mutableStateOf(false) }
    val media = rememberMediaActions()
    val files = rememberFileActions()
    var more by remember { mutableStateOf(false) }
    var showText by remember { mutableStateOf(false) }
    val texts by Texts.texts.collectAsState()
    val server by Server.config.collectAsState()
    // Il testo delle foto arriva dal server
    LaunchedEffect(server) { Texts.update() }
    val current = list[pager.currentPage.coerceIn(0, list.lastIndex)]
    val scope = rememberCoroutineScope()

    // open: 0 = al posto della miniatura, 1 = a tutto schermo
    var opened by rememberSaveable { mutableStateOf(false) }
    val open = remember { Animatable(if (opened) 1f else 0f) }
    var closing by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf(Offset.Zero) }
    var dragScale by remember { mutableFloatStateOf(1f) }
    var infoShown by rememberSaveable { mutableStateOf(false) }
    val info = remember { Animatable(if (infoShown) 1f else 0f) }
    var origin by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(Unit) {
        open.animateTo(1f, tween(280))
        opened = true
    }
    LaunchedEffect(current.id) { Hero.current = current.id }
    DisposableEffect(Unit) { onDispose { Hero.current = null } }

    fun showInfo(show: Boolean) {
        infoShown = show
        scope.launch { info.animateTo(if (show) 1f else 0f, tween(240)) }
    }
    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            info.animateTo(0f, tween(120))
            open.animateTo(0f, tween(260))
            nav.pop()
        }
    }
    // Indietro predittivo: la foto si rimpicciolisce seguendo il gesto, poi torna alla miniatura
    PredictiveBackHandler { events ->
        try {
            events.collect { if (!infoShown) dragScale = 1f - 0.18f * it.progress }
            if (infoShown) showInfo(false) else close()
        } catch (_: CancellationException) {
            dragScale = 1f
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val panel = height * 0.55f
        val panelDp = with(LocalDensity.current) { panel.toDp() }
        val closeDistance = with(LocalDensity.current) { 110.dp.toPx() }

        // Un trascinamento è o "informazioni" o "chiusura": si decide all'inizio
        var dragKind by remember { mutableIntStateOf(0) }
        var infoStart by remember { mutableFloatStateOf(0f) }
        val gestures = PageGestures(
            onDrag = { total ->
                if (dragKind == 0) {
                    dragKind = if (info.value > 0.5f || total.y < 0) 1 else 2
                    infoStart = info.value
                }
                if (dragKind == 1) {
                    scope.launch { info.snapTo((infoStart - total.y / panel).coerceIn(0f, 1f)) }
                } else {
                    drag = total
                    dragScale = (1f - total.y.coerceAtLeast(0f) / height).coerceIn(0.5f, 1f)
                }
            },
            onPinch = { scale, pan ->
                dragKind = 2
                drag = pan
                dragScale = scale.coerceIn(0.4f, 1f)
            },
            onRelease = {
                if (dragKind == 1) {
                    val moved = info.value - infoStart
                    showInfo(if (moved > 0.1f) true else if (moved < -0.1f) false else infoStart > 0.5f)
                } else if (drag.y > closeDistance || dragScale < 0.8f) {
                    close()
                } else {
                    val from = drag
                    val scale = dragScale
                    scope.launch {
                        animate(1f, 0f, animationSpec = tween(180)) { v, _ ->
                            drag = from * v
                            dragScale = 1f + (scale - 1f) * v
                        }
                    }
                }
                dragKind = 0
            },
        )

        // Lo sfondo sfuma mentre la foto viene trascinata via
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = open.value * ((dragScale - 0.5f) * 2f).coerceIn(0f, 1f) }.background(Color.Black))

        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val o = open.value
                val thumb = Hero.bounds[current.id]?.translate(-origin.x, -origin.y)
                val ratio = Hero.aspect[current.id]
                    ?: if (current.width > 0 && current.height > 0) current.width.toFloat() / current.height else 1f
                val fitW = if (ratio > width / height) width else height * ratio
                val fitH = if (ratio > width / height) width / ratio else height
                val centerX = width / 2 + drag.x
                val centerY = height / 2 + drag.y - info.value * panel * 0.5f
                if (thumb != null) {
                    // Dal quadrato della miniatura alla foto intera
                    val side = minOf(fitW, fitH)
                    val s = lerp(thumb.width / side, dragScale, o)
                    scaleX = s
                    scaleY = s
                    translationX = lerp(thumb.center.x, centerX, o) - width / 2
                    translationY = lerp(thumb.center.y, centerY, o) - height / 2
                    val w = lerp(side, width, o)
                    val h = lerp(side, height, o)
                    clip = o < 1f
                    shape = GenericShape { _, _ -> addRect(Rect((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)) }
                } else {
                    val s = lerp(0.8f, 1f, o) * dragScale
                    scaleX = s
                    scaleY = s
                    translationX = centerX - width / 2
                    translationY = centerY - height / 2
                    alpha = o
                }
            }
        ) {
            HorizontalPager(pager, userScrollEnabled = !zoomed, key = { list[it.coerceIn(0, list.lastIndex)].id }) { page ->
                val p = list[page.coerceIn(0, list.lastIndex)]
                if (p.video) {
                    Box(Modifier.fillMaxSize().videoGestures(gestures)) {
                        if (opened && !closing && page == pager.settledPage) VideoPage(p) else Still(p)
                    }
                } else {
                    ImagePage(p, active = page == pager.settledPage, onTap = { bars = !bars }, onZoom = { zoomed = it }, gestures = gestures)
                }
            }
        }

        val still = opened && !closing && drag == Offset.Zero && dragScale == 1f
        // Foto a 360° e in movimento
        var sphere by remember { mutableStateOf(false) }
        var motion by remember { mutableStateOf<File?>(null) }
        var playing by remember { mutableStateOf(false) }
        LaunchedEffect(current.id, pager.settledPage) {
            sphere = false
            motion = null
            playing = false
            withContext(Dispatchers.IO) {
                sphere = Special.is360(ctx, current)
                motion = Special.motionVideo(ctx, current)
            }
        }
        val clip = motion
        if (playing && clip != null) MotionPlayer(clip) { playing = false }
        val plain = still && bars && info.value == 0f
        if (plain && !playing && (sphere || motion != null)) {
            Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 64.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (sphere) Button({ nav.push(Screen.Sphere(current.id)) }) { Text("Guarda a 360°") }
                if (motion != null) Button({ playing = true }) { Text("Foto in movimento") }
            }
        }
        DarkStatusBar()
        if (still && (bars || info.value > 0f)) {
            val places by Places.places.collectAsState()
            val at = remember(current.id) { Instant.ofEpochMilli(current.date).atZone(ZoneId.systemDefault()) }
            Row(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xB0000000), Color.Transparent)))
                    .statusBarsPadding().padding(bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton({ close() }, Modifier.size(56.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro", Modifier.size(32.dp), tint = Color.White) }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(at.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ITALY)), color = Color.White, style = MaterialTheme.typography.titleLarge)
                    Text(
                        listOfNotNull(at.format(DateTimeFormatter.ofPattern("HH:mm")), places[current.id]?.city?.ifBlank { null }).joinToString(" · "),
                        color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyLarge,
                    )
                }
                IconButton({ addToAlbum = true }, Modifier.size(56.dp)) { Icon(Icons.Outlined.PlaylistAdd, "Aggiungi a un album", Modifier.size(32.dp), tint = Color.White) }
                Box {
                    IconButton({ more = true }, Modifier.size(56.dp)) { Icon(Icons.Filled.MoreVert, "Altro", Modifier.size(32.dp), tint = Color.White) }
                    DropdownMenu(more, { more = false }) {
                        if (!current.video) {
                            DropdownMenuItem({ Text("Presentazione") }, { more = false; nav.push(Screen.Slideshow(list.map { it.id }, pager.currentPage)) })
                            DropdownMenuItem({ Text("Copia testo dalla foto") }, { more = false; showText = true })
                            DropdownMenuItem({ Text("Imposta come sfondo") }, { more = false; setAsWallpaper(ctx, current) })
                        }
                        DropdownMenuItem({ Text("Rinomina") }, { more = false; files.rename(current) })
                        DropdownMenuItem({ Text("Sposta in…") }, { more = false; files.move(listOf(current)) })
                        DropdownMenuItem({ Text("Copia in…") }, { more = false; files.copy(listOf(current)) })
                    }
                }
            }
        }
        if (plain) {
            // Per i video i comandi del lettore stanno in basso: la barra sale
            Surface(
                shape = CircleShape, color = Color(0xD9202124),
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                    .padding(bottom = if (current.video) 96.dp else 12.dp),
            ) {
              Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Action(Icons.Outlined.Share, "Condividi") { share(ctx, listOf(current)) }
                if (!current.video) Action(Icons.Outlined.Edit, "Modifica") { nav.push(Screen.Editor(current.id)) }
                Action(Icons.Outlined.Info, "Info") { showInfo(true) }
                Action(Icons.Outlined.Delete, "Cestino") { media.trash(listOf(current)) }
              }
            }
        }
        if (info.value > 0f) {
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                modifier = Modifier.fillMaxWidth().height(panelDp).align(Alignment.BottomCenter)
                    .graphicsLayer { translationY = (1f - info.value) * panel },
            ) {
                Column {
                    // Maniglia: trascinala in giù per chiudere le informazioni
                    Box(
                        Modifier.fillMaxWidth().height(32.dp).pointerInput(Unit) {
                            var total = 0f
                            detectVerticalDragGestures(
                                onDragStart = { total = 0f },
                                onDragEnd = { showInfo(total < closeDistance / 3) },
                                onDragCancel = { showInfo(true) },
                            ) { change, dy ->
                                change.consume()
                                total += dy
                                scope.launch { info.snapTo((1f - total / panel).coerceIn(0f, 1f)) }
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(width = 36.dp, height = 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant))
                    }
                    Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) { Info(current) }
                }
            }
        }
    }
    if (showText) PhotoTextDialog(texts[Texts.key(current)].orEmpty(), server.ready) { showText = false }
    if (addToAlbum) AlbumPicker(
        onDismiss = { addToAlbum = false },
        onPick = { Albums.add(it, listOf(current.id)); addToAlbum = false },
    )
}

/** Fotogramma fermo mostrato durante l'animazione e nelle pagine vicine. */
@Composable
private fun Still(p: Photo) {
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(p.uri).size(Size(1200, 1200))
            .placeholderMemoryCacheKey("t${p.id}-${p.modified}").build(),
        contentDescription = p.name,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize(),
    )
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/** Sui video il lettore riceve i tocchi: qui si intercettano solo i trascinamenti verticali. */
private fun Modifier.videoGestures(gestures: PageGestures) = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var total = Offset.Zero
        var kind = 0
        do {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            if (e.changes.count { it.pressed } > 1) break
            total += e.calculatePan()
            if (kind == 0 && total.getDistance() > viewConfiguration.touchSlop) {
                kind = if (abs(total.y) > abs(total.x) * 1.5f) 1 else 2
            }
            if (kind == 1) {
                gestures.onDrag(total)
                e.changes.forEach { it.consume() }
            }
        } while (e.changes.any { it.pressed })
        if (kind == 1) gestures.onRelease()
    }
}

@Composable
private fun Info(p: Photo) {
    val ctx = LocalContext.current
    val places by Places.places.collectAsState()
    val place = places[p.id]
    val server by Server.config.collectAsState()
    val onServer by Server.copied.collectAsState()
    val date = Instant.ofEpochMilli(p.date).atZone(ZoneId.systemDefault())
    val camera by produceState<Pair<String, String>?>(null, p.id) { value = withContext(Dispatchers.IO) { shotData(ctx, p) } }
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Text(
            date.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy · HH:mm", Locale.ITALY)).replaceFirstChar { it.uppercase() },
            Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium,
        )
        Text(
            "Dettagli", Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        )
        val megapixel = p.width.toLong() * p.height / 1_000_000.0
        Detail(
            if (p.video) Icons.Outlined.Videocam else Icons.Outlined.Image, p.name,
            listOfNotNull(
                if (!p.video && megapixel >= 0.1) String.format(Locale.ITALY, "%.1f MP", megapixel) else null,
                "${p.width} × ${p.height}", Formatter.formatFileSize(ctx, p.size),
            ).joinToString(" · "),
        )
        camera?.let { Detail(Icons.Outlined.CameraAlt, it.first, it.second) }
        if (place != null) Detail(
            Icons.Outlined.LocationOn,
            place.name.ifBlank { String.format(Locale.US, "%.5f, %.5f", place.lat, place.lon) },
            "Tocca per aprire la mappa",
        ) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${place.lat},${place.lon}?q=${place.lat},${place.lon}")))
            } catch (_: Exception) {
            }
        }
        Detail(Icons.Outlined.Folder, p.bucket, p.path)
        if (server.ready) {
            val done = Server.key(p) in onServer
            Detail(
                if (done) Icons.Outlined.CloudDone else Icons.Outlined.CloudQueue,
                if (done) "Salvata sul server" else "Non ancora sul server", null,
            )
        }
    }
}

@Composable
private fun Detail(icon: ImageVector, title: String, text: String?, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.padding(start = 20.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Fotocamera e dati dello scatto, se la foto li contiene. */
private fun shotData(ctx: Context, p: Photo): Pair<String, String>? {
    if (p.video) return null
    return try {
        ctx.contentResolver.openInputStream(p.uri)?.use { input ->
            val e = ExifInterface(input)
            val make = e.getAttribute(ExifInterface.TAG_MAKE)?.trim().orEmpty()
            val model = e.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
            val name = if (model.startsWith(make, ignoreCase = true)) model else "$make $model".trim()
            if (name.isEmpty()) return@use null
            val f = e.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0)
            val time = e.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0)
            val focal = e.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
            val iso = e.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
            name to listOfNotNull(
                if (f > 0) "ƒ/" + String.format(Locale.US, "%.1f", f) else null,
                if (time > 0) (if (time < 1) "1/${(1 / time).roundToInt()} s" else String.format(Locale.US, "%.1f s", time)) else null,
                if (focal > 0) String.format(Locale.US, "%.1f mm", focal) else null,
                iso?.let { "ISO $it" },
            ).joinToString(" · ")
        }
    } catch (_: Exception) {
        null
    }
}

@Composable
fun ImagePage(
    p: Photo,
    active: Boolean,
    onTap: () -> Unit,
    onZoom: (Boolean) -> Unit,
    gestures: PageGestures? = null,
) {
    val ctx = LocalContext.current
    var scale by remember(p.id) { mutableFloatStateOf(1f) }
    var offset by remember(p.id) { mutableStateOf(Offset.Zero) }
    val outer by rememberUpdatedState(gestures)
    fun apply(newScale: Float, newOffset: Offset, width: Int, height: Int) {
        scale = newScale.coerceIn(1f, 6f)
        val x = width * (scale - 1) / 2
        val y = height * (scale - 1) / 2
        offset = Offset(newOffset.x.coerceIn(-x, x), newOffset.y.coerceIn(-y, y))
        onZoom(scale > 1f)
    }
    LaunchedEffect(active) {
        if (!active) {
            scale = 1f
            offset = Offset.Zero
        } else onZoom(scale > 1f)
    }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(p.id) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { apply(if (scale > 1f) 1f else 2.5f, Offset.Zero, size.width, size.height) },
                )
            }
            .pointerInput(p.id) {
                // Due dita ingrandiscono; con la foto ingrandita un dito la sposta.
                // Senza zoom: trascina o pizzica per chiudere, scorri su per le informazioni
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var total = Offset.Zero
                    var pinch = 1f
                    // 0 = da decidere, 1 = verticale, 2 = pizzico per chiudere, 3 = zoom, 4 = scorrimento
                    var kind = 0
                    do {
                        val e = awaitPointerEvent()
                        val fingers = e.changes.count { it.pressed }
                        val pan = e.calculatePan()
                        if (fingers > 1 && kind != 1) {
                            val z = e.calculateZoom()
                            total += pan
                            pinch *= z
                            if (kind == 0 || kind == 4) {
                                if (scale > 1f || pinch > 1.03f) kind = 3
                                else if (pinch < 0.97f) kind = if (outer != null) 2 else 3
                            }
                            if (kind == 3) apply(scale * z, offset * z + pan, size.width, size.height)
                            if (kind == 2) outer?.onPinch?.invoke(pinch, total)
                            e.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else if (fingers == 1) {
                            if (scale > 1f) {
                                apply(scale, offset + pan, size.width, size.height)
                                e.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if ((kind == 0 || kind == 1) && outer != null) {
                                total += pan
                                if (kind == 0 && total.getDistance() > viewConfiguration.touchSlop) {
                                    kind = if (abs(total.y) > abs(total.x) * 1.5f) 1 else 4
                                }
                                if (kind == 1) {
                                    outer?.onDrag?.invoke(total)
                                    e.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        }
                    } while (e.changes.any { it.pressed })
                    if (kind == 1 || kind == 2) outer?.onRelease?.invoke()
                }
            }
    ) {
        AsyncImage(
            model = ImageRequest.Builder(ctx).data(p.uri).size(Size(3000, 3000))
                .placeholderMemoryCacheKey("t${p.id}-${p.modified}").build(),
            contentDescription = p.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
        )
    }
}

@Composable
fun VideoPage(p: Photo) {
    val ctx = LocalContext.current
    val player = remember(p.id) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(p.uri))
            prepare()
        }
    }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(player, owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) player.pause()
        }
        owner.lifecycle.addObserver(obs)
        onDispose {
            owner.lifecycle.removeObserver(obs)
            player.release()
        }
    }
    AndroidView(
        factory = { LayoutInflater.from(it).inflate(R.layout.player, null) as PlayerView },
        update = { it.player = player },
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
    )
}

/** Riproduce una volta il video di una foto in movimento. */
@Composable
private fun MotionPlayer(file: File, onEnd: () -> Unit) {
    val ctx = LocalContext.current
    val player = remember(file) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) onEnd()
            }
            override fun onPlayerError(error: PlaybackException) = onEnd()
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    AndroidView(
        factory = { PlayerView(it).apply { useController = false } },
        update = { it.player = player },
        modifier = Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onEnd),
    )
}

@Composable
private fun Action(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(28.dp), tint = Color.White)
        Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}
