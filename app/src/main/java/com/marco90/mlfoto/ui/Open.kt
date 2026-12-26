package com.marco90.mlfoto.ui

import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.marco.mltheme.MLTheme
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.Photo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Se la foto è nella galleria si apre il visualizzatore normale (si scorre nella sua cartella);
 * altrimenti si mostra solo il file ricevuto.
 */
@Composable
fun OpenRoot(uri: Uri, mime: String, onExit: () -> Unit) {
    val ctx = LocalContext.current
    var start by remember { mutableStateOf<Screen?>(null) }
    var alone by remember { mutableStateOf(false) }

    LaunchedEffect(uri) {
        val id = if (uri.authority == MediaStore.AUTHORITY) uri.lastPathSegment?.toLongOrNull() else null
        if (id != null && ctx.canRead()) {
            Library.reload()
            // Uno scatto appena fatto può comparire con un attimo di ritardo
            val list = withTimeoutOrNull(3000) { Library.photos.first { l -> l != null && l.any { it.id == id } } }
            val found = list?.firstOrNull { it.id == id }
            if (list != null && found != null) {
                val ids = list.filter { it.bucketId == found.bucketId }.map { it.id }
                start = Screen.Viewer(ids, ids.indexOf(id))
                return@LaunchedEffect
            }
        }
        alone = true
    }

    MLTheme {
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
            val screen = start
            when {
                screen != null -> Content(screen, onExit)
                alone -> SingleFile(uri, mime, onExit)
                else -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            }
        }
    }
}

/** Un file che non è nella galleria (allegato, file di un'altra app): si guarda e si condivide. */
@Composable
private fun SingleFile(uri: Uri, mime: String, onExit: () -> Unit) {
    val ctx = LocalContext.current
    val file = remember(uri) {
        Photo(-1, uri, mime.startsWith("video"), 0, 0, uri.lastPathSegment.orEmpty(), 0, "", "", 0, 0, 0, 0, mime)
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (file.video) VideoPage(file) else ImagePage(file, active = true, onTap = {}, onZoom = {})
        IconButton(onExit, Modifier.align(Alignment.TopStart).statusBarsPadding()) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro", tint = Color.White)
        }
        IconButton(
            onClick = {
                val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                try {
                    ctx.startActivity(Intent.createChooser(send, "Condividi"))
                } catch (_: Exception) {
                }
            },
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding(),
        ) { Icon(Icons.Outlined.Share, "Condividi", tint = Color.White) }
    }
}
