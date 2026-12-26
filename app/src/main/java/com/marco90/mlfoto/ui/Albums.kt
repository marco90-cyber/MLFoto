package com.marco90.mlfoto.ui

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.DeleteSweep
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumsScreen(nav: Nav) {
    val photos by Library.photos.collectAsState()
    val albums by Albums.albums.collectAsState()
    val list = photos.orEmpty()
    val byId = remember(list) { list.associateBy { it.id } }
    val folders = remember(list) { list.groupBy { it.bucketId }.values.sortedByDescending { it.size } }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Album", fontWeight = FontWeight.SemiBold) },
            actions = {
                IconButton({ nav.push(Screen.Map) }) { Icon(Icons.Outlined.Map, "Mappa") }
                IconButton({ nav.push(Screen.ServerFolder("")) }) { Icon(Icons.Outlined.Dns, "Sul server") }
                IconButton({ nav.push(Screen.Duplicates) }) { Icon(Icons.Outlined.ContentCopy, "Doppioni") }
                IconButton({ nav.push(Screen.Trash) }) { Icon(Icons.Outlined.DeleteSweep, "Cestino") }
            },
        )
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(16.dp),
        ) {
            if (albums.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { Text("I tuoi album", style = MaterialTheme.typography.titleMedium) }
                items(albums.keys.toList(), key = { "a$it" }) { name ->
                    val mine = albums[name].orEmpty().mapNotNull { byId[it] }
                    Cover(name, mine.size, mine.maxByOrNull { it.date }) { nav.push(Screen.Album(name)) }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { Text("Cartelle", style = MaterialTheme.typography.titleMedium) }
            items(folders, key = { "f${it.first().bucketId}" }) { f ->
                Cover(f.first().bucket, f.size, f.first()) { nav.push(Screen.Folder(f.first().bucketId, f.first().bucket)) }
            }
        }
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
