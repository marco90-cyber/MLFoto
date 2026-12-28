package com.marco90.mlfoto.ui

import kotlin.math.abs
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.ui.graphics.Brush
import com.marco90.mlfoto.data.Stacks
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.runtime.produceState
import com.marco90.mlfoto.backup.Backup
import com.marco90.mlfoto.data.Places
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.app.Activity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.marco90.mlfoto.backup.RemoteDelete
import com.marco90.mlfoto.data.Albums
import com.marco90.mlfoto.data.HomeFolders
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.Photo
import com.marco90.mlfoto.data.Server
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun dayOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

private fun dayTitle(d: LocalDate): String {
    val today = LocalDate.now()
    return when (d) {
        today -> "Oggi"
        today.minusDays(1) -> "Ieri"
        else -> d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "EEEE d MMMM" else "d MMMM yyyy", Locale.ITALY))
            .replaceFirstChar { it.uppercase() }
    }
}

/** Foto divise per giorno o per mese. */
private fun sections(list: List<Photo>, byDay: Boolean, byMonth: Boolean): List<Pair<LocalDate?, List<Photo>>> =
    if (byDay) list.groupBy { dayOf(it.date).let { d -> if (byMonth) d.withDayOfMonth(1) else d } }.toList()
    else listOf(null to list)

/** Posizione di ogni foto nella griglia, contando i titoli. */
private fun positions(groups: List<Pair<LocalDate?, List<Photo>>>, start: Int = 0): kotlin.collections.Map<Long, Int> {
    var i = start
    return buildMap {
        groups.forEach { (d, g) ->
            if (d != null) i++
            g.forEach { put(it.id, i++) }
        }
    }
}

private fun monthTitle(d: LocalDate): String =
    d.format(DateTimeFormatter.ofPattern(if (d.year == LocalDate.now().year) "MMMM" else "MMMM yyyy", Locale.ITALY))
        .replaceFirstChar { it.uppercase() }

/** Colonne dei tre livelli di zoom. */
private val LEVELS = intArrayOf(3, 4, 6)

fun share(ctx: Context, photos: List<Photo>) {
    if (photos.isEmpty()) return
    val uris = ArrayList<Uri>(photos.map { it.uri })
    val type = when {
        photos.all { it.video } -> "video/*"
        photos.none { it.video } -> "image/*"
        else -> "*/*"
    }
    val i = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType(type)
    if (uris.size == 1) i.putExtra(Intent.EXTRA_STREAM, uris[0]) else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(i, "Condividi"))
}

/** Operazioni sul cestino di Android: la conferma la chiede il sistema. */
class MediaActions(val trash: (List<Photo>) -> Unit, val restore: (List<Photo>) -> Unit, val delete: (List<Photo>) -> Unit)

@Composable
fun rememberMediaActions(done: () -> Unit = {}): MediaActions {
    val ctx = LocalContext.current
    // Le foto in attesa di conferma per l'eliminazione definitiva
    var deleting by remember { mutableStateOf(emptyList<Photo>()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) {
            if (deleting.isNotEmpty()) RemoteDelete.deleted(deleting)
            deleting = emptyList()
            Library.reload()
            done()
        }
    }
    fun run(sender: android.content.IntentSender) = launcher.launch(IntentSenderRequest.Builder(sender).build())
    return MediaActions(
        trash = { l -> deleting = emptyList(); if (l.isNotEmpty()) run(MediaStore.createTrashRequest(ctx.contentResolver, l.map { it.uri }, true).intentSender) },
        restore = { l -> deleting = emptyList(); if (l.isNotEmpty()) run(MediaStore.createTrashRequest(ctx.contentResolver, l.map { it.uri }, false).intentSender) },
        delete = { l -> deleting = l; if (l.isNotEmpty()) run(MediaStore.createDeleteRequest(ctx.contentResolver, l.map { it.uri }).intentSender) },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Thumb(p: Photo, selected: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)?, onServer: Boolean = false, stack: Int = 0) {
    val ctx = LocalContext.current
    DisposableEffect(p.id) { onDispose { Hero.bounds.remove(p.id) } }
    Box(
        Modifier.aspectRatio(1f)
            .onGloballyPositioned { Hero.bounds[p.id] = Rect(it.positionInRoot(), it.size.toSize()) }
            .graphicsLayer { alpha = if (Hero.current == p.id) 0f else 1f }
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        AsyncImage(
            model = ImageRequest.Builder(ctx).data(p.uri).size(360).memoryCacheKey("t${p.id}-${p.modified}").build(),
            contentDescription = p.name,
            contentScale = ContentScale.Crop,
            onSuccess = {
                val d = it.result.drawable
                if (d.intrinsicWidth > 0 && d.intrinsicHeight > 0) Hero.aspect[p.id] = d.intrinsicWidth.toFloat() / d.intrinsicHeight
            },
            modifier = Modifier.fillMaxSize().padding(if (selected) 10.dp else 0.dp)
                .clip(RoundedCornerShape(if (selected) 14.dp else 0.dp)),
        )
        if (stack > 1) {
            Row(Modifier.align(Alignment.TopStart).padding(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Layers, "Foto simili", tint = Color.White, modifier = Modifier.size(20.dp))
                Text("$stack", color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 3.dp))
            }
        }
        if (p.video) {
            Row(Modifier.align(Alignment.TopEnd).padding(5.dp), verticalAlignment = Alignment.CenterVertically) {
                val s = p.duration / 1000
                if (s > 0) Text("%d:%02d".format(s / 60, s % 60), color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(end = 3.dp))
                Icon(Icons.Filled.PlayCircle, "Video", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
        if (onServer) {
            Icon(Icons.Filled.CloudDone, "Sul server", tint = Color.White, modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).size(16.dp))
        }
        if (selected) {
            Icon(Icons.Filled.CheckCircle, "Selezionata", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.TopStart).padding(2.dp))
        }
    }
}

/**
 * Griglia di foto con titolo, selezione multipla (tieni premuto) e azioni.
 * [byDay] divide le foto per giorno. [onRemove] aggiunge "Togli dall'album".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoGrid(
    nav: Nav,
    title: String,
    photos: List<Photo>?,
    byDay: Boolean = true,
    back: Boolean = false,
    empty: String = "Nessuna foto",
    onRemove: ((Set<Long>) -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    header: (@Composable () -> Unit)? = null,
    emptyContent: (@Composable () -> Unit)? = null,
    /** Riga che scorre con la griglia, prima della prima data. */
    top: (@Composable () -> Unit)? = null,
    /** Pile di foto simili: copertina -> tutte le foto; [hidden] sono quelle sotto le copertine. */
    stacks: kotlin.collections.Map<Long, List<Long>> = emptyMap(),
    hidden: List<Photo> = emptyList(),
) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("vista", Context.MODE_PRIVATE) }
    // 0 = comoda, 1 = giorno, 2 = mese
    var level by remember { mutableIntStateOf(prefs.getInt("livello", 1).coerceIn(0, 2)) }
    val columns = LEVELS[level]
    fun changeLevel(n: Int) {
        level = n.coerceIn(0, 2)
        prefs.edit().putInt("livello", level).apply()
    }
    val scope = rememberCoroutineScope()
    val zoom = remember { Animatable(1f) }
    val fade = remember { Animatable(1f) }
    var origin by remember { mutableStateOf(TransformOrigin.Center) }
    val grid = rememberLazyGridState()
    val haptic = LocalHapticFeedback.current
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    var addToAlbum by remember { mutableStateOf(false) }
    val media = rememberMediaActions { selected = emptySet() }
    BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }
    val selecting = selected.isNotEmpty()
    DisposableEffect(selecting) {
        nav.selecting = selecting
        onDispose { nav.selecting = false }
    }
    val files = rememberFileActions { selected = emptySet() }

    val list = photos.orEmpty()
    // Il luogo più frequente di ogni giorno, sotto la data
    val places by Places.places.collectAsState()
    val onServer by Server.copied.collectAsState()
    val month = level == 2
    val days = remember(list, byDay, month) { sections(list, byDay, month) }
    val first = if (top != null) 1 else 0
    val position = remember(days, first) { positions(days, first) }
    // Selezionare una copertina vuol dire selezionare tutta la pila
    val whole = selected + selected.flatMap { stacks[it].orEmpty() }
    val chosen = (list + hidden).filter { it.id in whole }
    val indexByKey = remember(list) { list.withIndex().associate { (i, p) -> "${p.video}${p.id}" to i } }
    val currentList by rememberUpdatedState(list)
    val currentIndex by rememberUpdatedState(indexByKey)
    // Scorrendo nel visualizzatore la griglia segue la foto, così la chiusura torna al suo posto
    val open = Hero.current
    LaunchedEffect(open) {
        val i = position[open ?: return@LaunchedEffect] ?: return@LaunchedEffect
        if (grid.layoutInfo.visibleItemsInfo.none { it.index == i }) grid.scrollToItem(i)
    }
    // Scorrimento automatico mentre si seleziona trascinando verso i bordi
    var autoScroll by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(autoScroll) {
        while (autoScroll != 0f) {
            grid.scrollBy(autoScroll)
            delay(10)
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (selected.isNotEmpty()) {
            TopAppBar(
                title = { Text("${chosen.size}") },
                navigationIcon = { IconButton({ selected = emptySet() }) { Icon(Icons.Filled.Close, "Annulla") } },
            )
        } else {
            TopAppBar(
                title = { Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold) },
                navigationIcon = { if (back) IconButton({ nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
                actions = {
                    actions()
                    if (back && list.any { !it.video }) IconButton({ nav.push(Screen.Slideshow(list.map { it.id })) }) {
                        Icon(Icons.Filled.PlayArrow, "Presentazione")
                    }
                    IconButton({ changeLevel((level + 1) % 3) }, Modifier.size(56.dp)) { Icon(Icons.Outlined.GridView, "Cambia griglia", Modifier.size(32.dp)) }
                },
            )
        }
        header?.invoke()
        when {
            photos == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            list.isEmpty() && emptyContent != null -> emptyContent()
            list.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { Text(empty) }
            else -> Box(Modifier.weight(1f).fillMaxWidth()) { LazyVerticalGrid(
                state = grid,
                columns = GridCells.Fixed(columns),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(bottom = if (selecting) 96.dp else 16.dp),
                modifier = Modifier.fillMaxSize().clipToBounds().pointerInput(Unit) {
                    // Pizzico: cambia le colonne. Tieni premuto e trascina: seleziona
                    fun indexAt(at: Offset): Int? = grid.layoutInfo.visibleItemsInfo.firstOrNull {
                        at.x >= it.offset.x && at.x < it.offset.x + it.size.width &&
                            at.y >= it.offset.y && at.y < it.offset.y + it.size.height
                    }?.let { currentIndex[it.key] }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var pinch = false
                        val interrupted = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                if (e.changes.count { it.pressed } > 1) {
                                    pinch = true
                                    break
                                }
                                val c = e.changes.firstOrNull { it.id == down.id } ?: break
                                if (!c.pressed || (c.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                            }
                            true
                        }
                        if (pinch) {
                            // La griglia segue le dita e passa di livello senza scatti
                            var z = 1f
                            do {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                if (e.changes.count { it.pressed } > 1) {
                                    z *= e.calculateZoom()
                                    val at = e.calculateCentroid()
                                    origin = TransformOrigin(at.x / size.width, at.y / size.height)
                                    val next = if (z > 1.2f) level - 1 else if (z < 0.83f) level + 1 else level
                                    if (next != level && next in 0..2) {
                                        // La foto sotto le dita resta dov'è
                                        val anchor = grid.layoutInfo.visibleItemsInfo.firstOrNull {
                                            at.y >= it.offset.y && at.y < it.offset.y + it.size.height &&
                                                at.x >= it.offset.x && at.x < it.offset.x + it.size.width
                                        }
                                        val id = anchor?.let { currentIndex[it.key] }?.let { currentList[it].id }
                                        z *= LEVELS[next].toFloat() / LEVELS[level]
                                        val target = id?.let { positions(sections(currentList, byDay, next == 2), first)[it] }
                                        changeLevel(next)
                                        if (target != null) grid.requestScrollToItem(target, -(anchor?.offset?.y ?: 0))
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        scope.launch {
                                            fade.snapTo(0.4f)
                                            fade.animateTo(1f, tween(220))
                                        }
                                    }
                                    val atEnd = (z > 1f && level == 0) || (z < 1f && level == 2)
                                    val shown = if (atEnd) z.coerceIn(0.96f, 1.04f) else z.coerceIn(0.75f, 1.35f)
                                    scope.launch { zoom.snapTo(shown) }
                                }
                                e.changes.forEach { it.consume() }
                            } while (e.changes.any { it.pressed })
                            scope.launch { zoom.animateTo(1f, tween(200)) }
                        } else if (interrupted == null) {
                            val first = indexAt(down.position) ?: return@awaitEachGesture
                            val before = selected
                            // Partendo da una foto già selezionata si deseleziona
                            val add = currentList[first].id !in before
                            fun select(to: Int) {
                                val range = currentList.subList(minOf(first, to), maxOf(first, to) + 1).map { it.id }
                                selected = if (add) before + range else before - range.toSet()
                            }
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            select(first)
                            do {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                val c = e.changes.firstOrNull { it.id == down.id }
                                if (c != null) {
                                    indexAt(c.position)?.let { select(it) }
                                    val edge = 72.dp.toPx()
                                    autoScroll = when {
                                        !c.pressed -> 0f
                                        c.position.y < edge -> -18f
                                        c.position.y > size.height - edge -> 18f
                                        else -> 0f
                                    }
                                }
                                e.changes.forEach { it.consume() }
                            } while (e.changes.any { it.pressed })
                            autoScroll = 0f
                        }
                    }
                }.graphicsLayer {
                    scaleX = zoom.value
                    scaleY = zoom.value
                    alpha = fade.value
                    transformOrigin = origin
                },
            ) {
                if (top != null) item(key = "top", span = { GridItemSpan(maxLineSpan) }) { top() }
                days.forEach { (day, group) ->
                    if (day != null) item(key = "d$day", span = { GridItemSpan(maxLineSpan) }) {
                        val all = group.all { it.id in selected }
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (month) monthTitle(day) else dayTitle(day), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                val city = if (month) null else remember(group, places) {
                                    group.mapNotNull { places[it.id]?.city?.ifBlank { null } }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                                }
                                if (city != null) Text(city, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton({
                                val ids = group.map { it.id }
                                selected = if (all) selected - ids.toSet() else selected + ids
                            }) {
                                Icon(
                                    if (all) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                                    "Seleziona il gruppo",
                                    tint = if (all) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                    }
                    items(group, key = { "${it.video}${it.id}" }) { p ->
                        Thumb(
                            p, p.id in selected,
                            onClick = {
                                val pile = stacks[p.id]
                                if (selected.isEmpty() && pile != null) nav.push(Screen.Selection("${pile.size} foto simili", pile))
                                else if (selected.isEmpty()) nav.push(Screen.Viewer(list.map { it.id }, list.indexOf(p)))
                                else selected = if (p.id in selected) selected - p.id else selected + p.id
                            },
                            onLongClick = null,
                            onServer = Server.key(p) in onServer,
                            stack = stacks[p.id]?.size ?: 0,
                        )
                    }
                }
            }
            if (list.size > 60) FastScroller(grid, list)
            if (selecting) Surface(
                shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            ) {
                var more by remember { mutableStateOf(false) }
                Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onRemove != null) TextButton({ onRemove(selected); selected = emptySet() }) { Text("Togli") }
                    IconButton({ share(ctx, chosen) }) { Icon(Icons.Outlined.Share, "Condividi") }
                    IconButton({ addToAlbum = true }) { Icon(Icons.Outlined.PlaylistAdd, "Aggiungi a un album") }
                    IconButton({ media.trash(chosen) }) { Icon(Icons.Outlined.Delete, "Nel cestino") }
                    Box {
                        IconButton({ more = true }) { Icon(Icons.Filled.MoreVert, "Altro") }
                        DropdownMenu(more, { more = false }) {
                            if (chosen.any { !it.video }) DropdownMenuItem({ Text("Presentazione") }, { more = false; nav.push(Screen.Slideshow(chosen.map { it.id })) })
                            DropdownMenuItem({ Text("Sposta in…") }, { more = false; files.move(chosen) })
                            DropdownMenuItem({ Text("Copia in…") }, { more = false; files.copy(chosen) })
                            if (chosen.size == 1) DropdownMenuItem({ Text("Rinomina") }, { more = false; files.rename(chosen.first()) })
                        }
                    }
                }
            }
            }
        }
    }
    if (addToAlbum) AlbumPicker(
        onDismiss = { addToAlbum = false },
        onPick = { name ->
            Albums.add(name, whole)
            addToAlbum = false
            selected = emptySet()
        },
    )
}

@Composable
fun AlbumPicker(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val albums by Albums.albums.collectAsState()
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Aggiungi a un album") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                albums.keys.forEach { a ->
                    Text(a, Modifier.fillMaxWidth().clickable { onPick(a) }.padding(vertical = 12.dp))
                }
                OutlinedTextField(name, { name = it }, label = { Text("Nuovo album") }, singleLine = true)
            }
        },
        confirmButton = { TextButton({ onPick(name.trim()) }, enabled = name.isNotBlank()) { Text("Crea") } },
        dismissButton = { TextButton(onDismiss) { Text("Annulla") } },
    )
}

@Composable
fun TimelineScreen(nav: Nav) {
    val library by Library.photos.collectAsState()
    val all = HomeFolders.all
    val extra = HomeFolders.extra
    val photos = remember(library, all, extra) { library?.filter { HomeFolders.shows(it) } }
    val on = Stacks.enabled
    val stacks by produceState(emptyMap<Long, List<Long>>(), photos, on) {
        value = if (on) photos?.let { Stacks.find(it) }.orEmpty() else emptyMap()
    }
    val under = remember(stacks) { stacks.flatMap { (cover, ids) -> ids - cover }.toHashSet() }
    val visible = remember(photos, under) { photos?.filter { it.id !in under } }
    val hidden = remember(photos, under) { photos.orEmpty().filter { it.id in under } }
    val memories = remember(photos) { memories(photos.orEmpty()) }
    PhotoGrid(
        nav, "MLFoto", visible,
        stacks = stacks,
        hidden = hidden,
        top = if (memories.isEmpty()) null else ({ Memories(nav, memories) }),
        actions = {
            BackupStatusButton(nav)
            IconButton({ nav.push(Screen.Settings) }) { Icon(Icons.Outlined.Settings, "Impostazioni", Modifier.size(32.dp)) }
        },
    )
}

/** Maniglia a destra: trascinala per scorrere veloce; mostra il mese. */
@Composable
private fun BoxScope.FastScroller(grid: LazyGridState, list: List<Photo>) {
    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(0f) }
    val visible = dragging || grid.isScrollInProgress
    val total = grid.layoutInfo.totalItemsCount
    val shown = if (dragging) fraction else if (total > 0) grid.firstVisibleItemIndex / total.toFloat() else 0f
    if (!visible) return
    BoxWithConstraints(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(180.dp)) {
        val handle = with(LocalDensity.current) { 56.dp.toPx() }
        val space = (constraints.maxHeight - handle).coerceAtLeast(1f)
        val first = grid.layoutInfo.visibleItemsInfo.firstNotNullOfOrNull { item -> list.firstOrNull { "${it.video}${it.id}" == item.key } }
        // Dove comincia ogni anno (o ogni mese, se le foto sono di un anno solo)
        val marks = remember(list) {
            val days = list.map { dayOf(it.date) }
            val years = days.distinctBy { it.year }.size > 1
            val format = DateTimeFormatter.ofPattern(if (years) "yyyy" else "MMM", Locale.ITALY)
            days.withIndex().distinctBy { if (years) it.value.year else it.value.monthValue }
                .map { format.format(it.value) to it.index / list.size.toFloat() }
        }
        if (dragging) {
            val gap = with(LocalDensity.current) { 30.dp.toPx() }
            var last = -gap
            marks.forEach { (label, at) ->
                val y = at * space
                if (y - last >= gap) {
                    last = y
                    Surface(
                        Modifier.align(Alignment.TopEnd).padding(end = 40.dp).offset { IntOffset(0, y.roundToInt()) },
                        shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 2.dp,
                    ) { Text(label, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium) }
                }
            }
        }
        Row(Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (shown * space).roundToInt()) }, verticalAlignment = Alignment.CenterVertically) {
            if (dragging && first != null) {
                Surface(modifier = Modifier.padding(end = 48.dp), shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(
                        DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ITALY).format(dayOf(first.date)),
                        Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
            Box(
                Modifier.padding(start = 8.dp).size(width = 28.dp, height = 56.dp)
                    .clip(RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .pointerInput(space) {
                        detectVerticalDragGestures(
                            onDragStart = {
                                dragging = true
                                fraction = grid.firstVisibleItemIndex / grid.layoutInfo.totalItemsCount.coerceAtLeast(1).toFloat()
                            },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false },
                        ) { change, dy ->
                            change.consume()
                            fraction = (fraction + dy / space).coerceIn(0f, 1f)
                            val count = grid.layoutInfo.totalItemsCount
                            scope.launch { grid.scrollToItem((fraction * (count - 1)).roundToInt().coerceAtLeast(0)) }
                        }
                    }
            )
        }
    }
}

/** La nuvoletta in alto dice a che punto è il backup. */
@Composable
private fun BackupStatusButton(nav: Nav) {
    val server by Server.config.collectAsState()
    val copied by Server.copied.collectAsState()
    val config by Backup.config.collectAsState()
    val running by Backup.running.collectAsState()
    val photos by Library.photos.collectAsState()
    val pending by produceState<Int?>(null, photos, copied, config, running) {
        value = photos?.let { list -> withContext(Dispatchers.IO) { Backup.pending(list, copied) } }
    }
    IconButton({ nav.push(Screen.Cloud) }, Modifier.size(56.dp)) {
        if (running) SyncingCloud(36.dp)
        else Icon(
            when {
                !server.ready -> Icons.Outlined.CloudOff
                pending == 0 -> Icons.Outlined.CloudDone
                else -> Icons.Outlined.CloudUpload
            },
            "Spazio e backup", Modifier.size(32.dp),
            tint = if (server.ready && pending == 0) Color(0xFF34C759) else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Nuvola con un anello che gira e la freccia che sale: si sta sincronizzando. */
@Composable
fun SyncingCloud(size: Dp, color: Color = MaterialTheme.colorScheme.primary) {
    val move = rememberInfiniteTransition(label = "sync")
    val angle by move.animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "anello")
    val up by move.animateFloat(2f, -2f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "freccia")
    Box(Modifier.size(size), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val line = 2.5.dp.toPx()
            drawArc(color, angle, 270f, false, Offset(line / 2, line / 2), androidx.compose.ui.geometry.Size(this.size.width - line, this.size.height - line), style = Stroke(line, cap = StrokeCap.Round))
        }
        Icon(Icons.Outlined.CloudUpload, "Sincronizzazione in corso", Modifier.size(size * 0.6f).offset(y = up.dp), tint = color)
    }
}

/** Le foto degli stessi giorni, un mese o alcuni anni fa. */
private fun memories(photos: List<Photo>): List<Pair<String, List<Photo>>> {
    if (photos.isEmpty()) return emptyList()
    val today = LocalDate.now()
    val byDay = photos.groupBy { dayOf(it.date) }
    fun around(d: LocalDate) = (-3L..3L).flatMap { byDay[d.plusDays(it)].orEmpty() }
    val out = ArrayList<Pair<String, List<Photo>>>()
    around(today.minusMonths(1)).takeIf { it.isNotEmpty() }?.let { out.add("Un mese fa" to it) }
    val oldest = dayOf(photos.minOf { it.date }).year
    for (years in 1..(today.year - oldest)) {
        val list = around(today.minusYears(years.toLong()))
        if (list.isNotEmpty()) out.add((if (years == 1) "Un anno fa" else "$years anni fa") to list)
    }
    return out
}

/** Ricordi in un carosello: la scheda al centro è la più grande. */
@Composable
private fun Memories(nav: Nav, memories: List<Pair<String, List<Photo>>>) {
    val pager = rememberPagerState { memories.size }
    HorizontalPager(
        pager,
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 96.dp),
        pageSpacing = 10.dp,
    ) { page ->
        val (title, list) = memories[page]
        Box(
            Modifier.fillMaxWidth().height(230.dp)
                .graphicsLayer {
                    val away = abs((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                    scaleY = 1f - 0.12f * away
                    shape = RoundedCornerShape(topStart = 56.dp, topEnd = 20.dp, bottomEnd = 56.dp, bottomStart = 20.dp)
                    clip = true
                }
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable { nav.push(Screen.Selection(title, list.map { it.id })) },
        ) {
            AsyncImage(list[list.size / 2].uri, title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color(0xC0000000))))
            Column(Modifier.align(Alignment.BottomStart).padding(start = 24.dp, bottom = 18.dp)) {
                Text(title, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("${list.size} elementi", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
