package com.marco90.mlfoto.ui

import com.marco90.mlfoto.data.searchPhotos
import com.marco90.mlfoto.data.Texts
import com.marco90.mlfoto.data.SmartAlbums
import com.marco90.mlfoto.data.Places
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.Alignment
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.marco90.mlfoto.data.Albums
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.Photo

@Composable
private fun Cover(title: String, count: Int, cover: Photo?, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            if (cover != null) AsyncImage(cover.uri, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
        Text("$count", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Raccolte, come in Google Foto: scorciatoie in alto (con il cestino), poi le raccolte e i tuoi album. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumsScreen(nav: Nav) {
    val photos by Library.photos.collectAsState()
    val albums by Albums.albums.collectAsState()
    val smart by SmartAlbums.albums.collectAsState()
    val places by Places.places.collectAsState()
    val texts by Texts.texts.collectAsState()
    val things by Texts.things.collectAsState()
    LaunchedEffect(smart.isNotEmpty()) { if (smart.isNotEmpty()) Texts.update() }
    val list = photos.orEmpty()
    val byId = remember(list) { list.associateBy { it.id } }
    val folders = remember(list) { list.groupBy { it.bucketId }.values.sortedByDescending { it.size } }
    val videos = remember(list) { list.filter { it.video } }
    val screenshots = remember(list) { list.filter { it.path.trim('/').substringAfterLast('/').equals("Screenshots", ignoreCase = true) } }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Raccolte", fontWeight = FontWeight.SemiBold) })
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(16.dp),
        ) {
            item { Shortcut("Cestino", Icons.Outlined.Delete) { nav.push(Screen.Trash) } }
            item { Shortcut("Mappa", Icons.Outlined.Map) { nav.push(Screen.Map) } }
            item { Shortcut("Sul server", Icons.Outlined.Dns) { nav.push(Screen.ServerFolder("")) } }
            item { Shortcut("Doppioni", Icons.Outlined.ContentCopy) { nav.push(Screen.Duplicates) } }

            item {
                Collection("Sul dispositivo", "${folders.size} cartelle", folders.take(4).map { it.first() }) {
                    nav.push(Screen.DeviceFolders)
                }
            }
            if (videos.isNotEmpty()) item {
                Collection("Video", "${videos.size}", videos.take(4)) {
                    nav.push(Screen.Selection("Video", videos.map { it.id }))
                }
            }
            if (screenshots.isNotEmpty()) item {
                Collection("Screenshot", "${screenshots.size}", screenshots.take(4)) {
                    nav.push(Screen.Selection("Screenshot", screenshots.map { it.id }))
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) { Text("Album", style = MaterialTheme.typography.titleMedium) }
            if (albums.isEmpty() && smart.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Nessun album: seleziona le foto e tocca \"Aggiungi a un album\".",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(albums.keys.toList(), key = { "a$it" }, span = { GridItemSpan(maxLineSpan) }) { name ->
                val mine = albums[name].orEmpty().mapNotNull { byId[it] }
                BigCover(name, "${mine.size} elementi", mine.maxByOrNull { it.date }) { nav.push(Screen.Album(name)) }
            }
            items(smart, key = { "s${it.name}" }, span = { GridItemSpan(maxLineSpan) }) { album ->
                val mine = remember(list, places, texts, things, album) {
                    searchPhotos(list, places, texts, things, album.text, album.from, album.to)
                }
                BigCover(album.name, "Automatico · ${mine.size} elementi", mine.firstOrNull()) { nav.push(Screen.SmartFolder(album.name)) }
            }
        }
    }
}

/** Copertina grande di un album, con il titolo al centro. */
@Composable
private fun BigCover(title: String, subtitle: String, cover: Photo?, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().aspectRatio(1.6f).clip(RoundedCornerShape(32.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (cover != null) {
            AsyncImage(cover.uri, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color(0x59000000)))
        }
        val color = if (cover != null) Color.White else MaterialTheme.colorScheme.onSurface
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, color = color, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = color, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun SmartAlbumScreen(nav: Nav, name: String) {
    val photos by Library.photos.collectAsState()
    val albums by SmartAlbums.albums.collectAsState()
    val places by Places.places.collectAsState()
    val texts by Texts.texts.collectAsState()
    val things by Texts.things.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    val album = albums.firstOrNull { it.name == name }
    LaunchedEffect(Unit) { Texts.update() }
    val list = remember(photos, album, places, texts, things) {
        photos?.let { all -> album?.let { searchPhotos(all, places, texts, things, it.text, it.from, it.to) }.orEmpty() }
    }
    PhotoGrid(
        nav, name, list, back = true, empty = "Ancora nessuna foto per questa ricerca",
        actions = { IconButton({ confirm = true }) { Icon(Icons.Outlined.Delete, "Elimina album") } },
    )
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Eliminare l'album?") },
        text = { Text("Le foto restano sul telefono.") },
        confirmButton = { TextButton({ confirm = false; SmartAlbums.delete(name); nav.pop() }) { Text("Elimina") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Annulla") } },
    )
}

/** Le cartelle del telefono. */
@Composable
fun DeviceFoldersScreen(nav: Nav) {
    val photos by Library.photos.collectAsState()
    val folders = remember(photos) { photos.orEmpty().groupBy { it.bucketId }.values.sortedByDescending { it.size } }

    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        FileBar("Sul dispositivo", { nav.pop() })
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(16.dp),
        ) {
            items(folders, key = { "f${it.first().bucketId}" }) { f ->
                Cover(f.first().bucket, f.size, f.first()) { nav.push(Screen.Folder(f.first().bucketId, f.first().bucket)) }
            }
        }
    }
}

@Composable
private fun Shortcut(title: String, icon: ImageVector, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Text(title, Modifier.padding(start = 12.dp), maxLines = 1, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Riquadro di una raccolta: quattro anteprime in un quadrato. */
@Composable
private fun Collection(title: String, subtitle: String, photos: List<Photo>, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick)) {
        Column(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            repeat(2) { row ->
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    repeat(2) { col ->
                        val p = photos.getOrNull(row * 2 + col)
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            if (p != null) AsyncImage(p.uri, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun FolderScreen(nav: Nav, bucketId: Long, title: String) {
    val photos by Library.photos.collectAsState()
    val list = remember(photos) { photos?.filter { it.bucketId == bucketId } }
    PhotoGrid(nav, title, list, back = true)
}

@Composable
fun AlbumScreen(nav: Nav, name: String) {
    val photos by Library.photos.collectAsState()
    val albums by Albums.albums.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    val list = remember(photos, albums) {
        val ids = albums[name].orEmpty().toSet()
        photos?.filter { it.id in ids }
    }
    PhotoGrid(
        nav, name, list, back = true, empty = "Album vuoto: aggiungi le foto dalla galleria",
        onRemove = { Albums.remove(name, it) },
        actions = { IconButton({ confirm = true }) { Icon(Icons.Outlined.Delete, "Elimina album") } },
    )
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Eliminare l'album?") },
        text = { Text("Le foto restano sul telefono.") },
        confirmButton = { TextButton({ confirm = false; Albums.delete(name); nav.pop() }) { Text("Elimina") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Annulla") } },
    )
}
