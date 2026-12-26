package com.marco90.mlfoto.ui

import android.app.Activity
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
import com.marco90.mlfoto.data.Albums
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
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) {
            Library.reload()
            done()
        }
    }
    fun run(sender: android.content.IntentSender) = launcher.launch(IntentSenderRequest.Builder(sender).build())
    return MediaActions(
        trash = { l -> if (l.isNotEmpty()) run(MediaStore.createTrashRequest(ctx.contentResolver, l.map { it.uri }, true).intentSender) },
        restore = { l -> if (l.isNotEmpty()) run(MediaStore.createTrashRequest(ctx.contentResolver, l.map { it.uri }, false).intentSender) },
        delete = { l -> if (l.isNotEmpty()) run(MediaStore.createDeleteRequest(ctx.contentResolver, l.map { it.uri }).intentSender) },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Thumb(p: Photo, selected: Boolean, onClick: () -> Unit, onLongClick: (() -> Unit)?, onServer: Boolean = false) {
    val ctx = LocalContext.current
    Box(
        Modifier.aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        AsyncImage(
            model = ImageRequest.Builder(ctx).data(p.uri).size(360).memoryCacheKey("t${p.id}-${p.modified}").build(),
            contentDescription = p.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().padding(if (selected) 10.dp else 0.dp)
                .clip(RoundedCornerShape(if (selected) 14.dp else 0.dp)),
        )
        if (p.video) {
            Icon(Icons.Filled.PlayCircle, "Video", tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp))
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
) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("vista", Context.MODE_PRIVATE) }
    var columns by remember { mutableIntStateOf(prefs.getInt("colonne", 4)) }
    fun setColumns(n: Int) {
        columns = n.coerceIn(2, 6)
        prefs.edit().putInt("colonne", columns).apply()
    }
    val grid = rememberLazyGridState()
    val haptic = LocalHapticFeedback.current
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    var addToAlbum by remember { mutableStateOf(false) }
    val media = rememberMediaActions { selected = emptySet() }
    BackHandler(enabled = selected.isNotEmpty()) { selected = emptySet() }

    val list = photos.orEmpty()
    val onServer by Server.copied.collectAsState()
    val days = remember(list, byDay) { if (byDay) list.groupBy { dayOf(it.date) }.toList() else listOf(null to list) }
    val chosen = list.filter { it.id in selected }
    val indexByKey = remember(list) { list.withIndex().associate { (i, p) -> "${p.video}${p.id}" to i } }
    val currentList by rememberUpdatedState(list)
    val currentIndex by rememberUpdatedState(indexByKey)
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
                actions = {
                    if (onRemove != null) TextButton({ onRemove(selected); selected = emptySet() }) { Text("Togli") }
                    IconButton({ share(ctx, chosen) }) { Icon(Icons.Outlined.Share, "Condividi") }
                    IconButton({ addToAlbum = true }) { Icon(Icons.Outlined.PlaylistAdd, "Aggiungi a un album") }
                    IconButton({ media.trash(chosen) }) { Icon(Icons.Outlined.Delete, "Nel cestino") }
                },
            )
        } else {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.SemiBold) },
                navigationIcon = { if (back) IconButton({ nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
                actions = {
                    actions()
                    IconButton({ setColumns(if (columns >= 5) 3 else columns + 1) }) { Icon(Icons.Outlined.GridView, "Cambia griglia") }
                },
            )
        }
        header?.invoke()
        when {
            photos == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            list.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { Text(empty) }
            else -> Box(Modifier.fillMaxSize()) { LazyVerticalGrid(
                state = grid,
                columns = GridCells.Fixed(columns),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.fillMaxSize().pointerInput(Unit) {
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
                            var zoom = 1f
                            do {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                zoom *= e.calculateZoom()
                                if (zoom > 1.3f) {
                                    setColumns(columns - 1)
                                    zoom = 1f
                                } else if (zoom < 0.77f) {
                                    setColumns(columns + 1)
                                    zoom = 1f
                                }
                                e.changes.forEach { it.consume() }
                            } while (e.changes.any { it.pressed })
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
                },
            ) {
                days.forEach { (day, group) ->
                    if (day != null) item(key = "d$day", span = { GridItemSpan(maxLineSpan) }) {
                        val all = group.all { it.id in selected }
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(dayTitle(day), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            IconButton({
                                val ids = group.map { it.id }
                                selected = if (all) selected - ids.toSet() else selected + ids
                            }) {
                                Icon(
                                    if (all) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                                    "Seleziona il giorno",
                                    tint = if (all) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                    }
                    items(group, key = { "${it.video}${it.id}" }) { p ->
                        Thumb(
                            p, p.id in selected,
                            onClick = {
                                if (selected.isEmpty()) nav.push(Screen.Viewer(list.map { it.id }, list.indexOf(p)))
                                else selected = if (p.id in selected) selected - p.id else selected + p.id
                            },
                            onLongClick = null,
                            onServer = Server.key(p) in onServer,
                        )
                    }
                }
            }
            if (list.size > 60) FastScroller(grid, list)
            }
        }
    }
    if (addToAlbum) AlbumPicker(
        onDismiss = { addToAlbum = false },
        onPick = { name ->
            Albums.add(name, selected)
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
    val ctx = LocalContext.current
    val photos by Library.photos.collectAsState()
    var missing by remember { mutableStateOf(false) }
    PhotoGrid(
        nav, "MLFoto", photos,
        actions = {
            IconButton({ if (!openBackup(ctx)) missing = true }) { Icon(Icons.Outlined.CloudUpload, "Backup") }
            IconButton({ nav.push(Screen.Settings) }) { Icon(Icons.Outlined.Settings, "Impostazioni") }
        },
    )
    if (missing) MissingFileManagerDialog { missing = false }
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
        Row(Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (shown * space).roundToInt()) }, verticalAlignment = Alignment.CenterVertically) {
            if (dragging && first != null) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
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
