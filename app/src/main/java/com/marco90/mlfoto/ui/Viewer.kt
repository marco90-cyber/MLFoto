package com.marco90.mlfoto.ui

import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.background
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.marco90.mlfoto.data.Albums
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.Photo
import com.marco90.mlfoto.data.Places
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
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
    var info by remember { mutableStateOf(false) }
    var addToAlbum by remember { mutableStateOf(false) }
    val media = rememberMediaActions()
    val current = list[pager.currentPage.coerceIn(0, list.lastIndex)]

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, userScrollEnabled = !zoomed, key = { list[it.coerceIn(0, list.lastIndex)].id }) { page ->
            val p = list[page.coerceIn(0, list.lastIndex)]
            if (p.video && page == pager.settledPage) VideoPage(p)
            else ImagePage(p, active = page == pager.settledPage, onTap = { bars = !bars }, onZoom = { zoomed = it })
        }
        if (bars) {
            Row(Modifier.fillMaxWidth().background(Color(0x88000000)).statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro", tint = Color.White) }
                Box(Modifier.weight(1f))
                IconButton({ info = true }) { Icon(Icons.Outlined.Info, "Informazioni", tint = Color.White) }
            }
            // Per i video i comandi del lettore stanno in basso: la barra sale
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = if (current.video) 96.dp else 0.dp)
                    .fillMaxWidth().background(Color(0x88000000)).navigationBarsPadding(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                IconButton({ share(ctx, listOf(current)) }) { Icon(Icons.Outlined.Share, "Condividi", tint = Color.White) }
                if (!current.video) IconButton({ nav.push(Screen.Editor(current.id)) }) { Icon(Icons.Outlined.Edit, "Modifica", tint = Color.White) }
                IconButton({ addToAlbum = true }) { Icon(Icons.Outlined.PlaylistAdd, "Aggiungi a un album", tint = Color.White) }
                IconButton({ media.trash(listOf(current)) }) { Icon(Icons.Outlined.Delete, "Nel cestino", tint = Color.White) }
            }
        }
    }
    if (info) ModalBottomSheet(onDismissRequest = { info = false }) { Info(current) }
    if (addToAlbum) AlbumPicker(
        onDismiss = { addToAlbum = false },
        onPick = { Albums.add(it, listOf(current.id)); addToAlbum = false },
    )
}

@Composable
private fun Info(p: Photo) {
    val ctx = LocalContext.current
    val places by Places.places.collectAsState()
    val place = places[p.id]
    val date = Instant.ofEpochMilli(p.date).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, HH:mm", Locale.ITALY))
    Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(date.replaceFirstChar { it.uppercase() })
        Text(p.name)
        Text("${Formatter.formatFileSize(ctx, p.size)} · ${p.width}×${p.height}")
        Text(p.path)
        if (place != null) {
            Text(place.name.ifBlank { String.format(Locale.US, "%.5f, %.5f", place.lat, place.lon) })
            TextButton(onClick = {
                try {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${place.lat},${place.lon}?q=${place.lat},${place.lon}")))
                } catch (_: Exception) {
                }
            }) { Text("Apri nella mappa") }
        }
    }
}

@Composable
private fun ImagePage(p: Photo, active: Boolean, onTap: () -> Unit, onZoom: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var scale by remember(p.id) { mutableFloatStateOf(1f) }
    var offset by remember(p.id) { mutableStateOf(Offset.Zero) }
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
                // Due dita per ingrandire; con la foto ingrandita un dito la sposta
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val e = awaitPointerEvent()
                        if (e.changes.count { it.pressed } > 1 || scale > 1f) {
                            val zoom = e.calculateZoom()
                            apply(scale * zoom, offset * zoom + e.calculatePan(), size.width, size.height)
                            e.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (e.changes.any { it.pressed })
                }
            }
    ) {
        AsyncImage(
            model = ImageRequest.Builder(ctx).data(p.uri).size(Size(3000, 3000)).build(),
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
private fun VideoPage(p: Photo) {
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
        factory = { PlayerView(it) },
        update = { it.player = player },
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
    )
}
