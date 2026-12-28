package com.marco90.mlfoto.ui

import android.app.Activity
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.marco90.mlfoto.data.Library
import kotlinx.coroutines.delay

/** Presentazione a schermo intero delle foto (senza i video), ogni 4 secondi. */
@Composable
fun SlideshowScreen(nav: Nav, ids: List<Long>, start: Int) {
    val photos by Library.photos.collectAsState()
    val list = remember(photos) {
        val byId = photos.orEmpty().associateBy { it.id }
        ids.mapNotNull { byId[it] }.filter { !it.video }
    }
    if (list.isEmpty()) {
        LaunchedEffect(Unit) { nav.pop() }
        return
    }
    var index by rememberSaveable {
        // Si parte dalla foto scelta, o dalla prima dopo di lei se era un video
        val from = ids.drop(start).firstNotNullOfOrNull { id -> list.indexOfFirst { it.id == id }.takeIf { it >= 0 } }
        mutableIntStateOf(from ?: 0)
    }
    var playing by rememberSaveable { mutableStateOf(true) }
    var controls by remember { mutableStateOf(true) }
    val current = list[index.mod(list.size)]

    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = true
        onDispose {
            bars?.show(WindowInsetsCompat.Type.systemBars())
            view.keepScreenOn = false
        }
    }
    LaunchedEffect(index, playing) {
        if (playing) {
            delay(4000)
            index = (index + 1).mod(list.size)
        }
    }
    LaunchedEffect(controls, playing) {
        if (controls && playing) {
            delay(2500)
            controls = false
        }
    }
    DarkStatusBar()

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(remember { MutableInteractionSource() }, indication = null) { controls = !controls }
    ) {
        val ctx = LocalContext.current
        Crossfade(current, animationSpec = tween(700), label = "presentazione") { p ->
            AsyncImage(
                model = ImageRequest.Builder(ctx).data(p.uri).size(Size(2400, 2400)).build(),
                contentDescription = p.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (controls) Surface(
            shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp),
        ) {
            Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ nav.pop() }) { Icon(Icons.Filled.Close, "Chiudi") }
                IconButton({ index = (index - 1).mod(list.size) }) { Icon(Icons.Filled.SkipPrevious, "Precedente") }
                IconButton({ playing = !playing }) { Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pausa" else "Riprendi") }
                IconButton({ index = (index + 1).mod(list.size) }) { Icon(Icons.Filled.SkipNext, "Successiva") }
                Text("${index.mod(list.size) + 1} / ${list.size}", Modifier.padding(horizontal = 12.dp))
            }
        }
    }
}
