package com.marco90.mlfoto.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.marco.mltheme.MLGroup
import com.marco.mltheme.MLNavRow
import com.marco.mltheme.MLSettingsScaffold
import com.marco.mltheme.MLThemeSettingsGroup
import com.marco90.mlfoto.AppUpdate
import com.marco90.mlfoto.backup.Backup
import com.marco90.mlfoto.data.HomeFolders
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.Photo
import com.marco90.mlfoto.data.Server
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(nav: Nav) {
    val ctx = LocalContext.current
    val serverStatus by Server.status.collectAsState()
    val server by Server.config.collectAsState()
    val backup by Backup.config.collectAsState()
    val running by Backup.running.collectAsState()
    var folders by remember { mutableStateOf(false) }
    MLSettingsScaffold("Impostazioni", onBack = { nav.pop() }) {
        MLGroup("Backup") {
            MLNavRow(
                "Backup delle foto",
                when {
                    running -> "In corso…"
                    backup.auto -> "Automatico acceso"
                    else -> "Automatico spento"
                },
                icon = Icons.Outlined.CloudUpload,
            ) { nav.push(Screen.Backup) }
            MLNavRow(
                "Server", if (server.ready) "${server.host}:${server.port}" else "Da impostare",
                icon = Icons.Outlined.Dns,
            ) { nav.push(Screen.ServerSettings) }
            MLNavRow("Foto sul server", serverStatus.ifEmpty { "Sfoglia il backup" }, icon = Icons.Outlined.Folder) { nav.push(Screen.ServerFolder("")) }
        }
        MLGroup("Libreria") {
            MLNavRow(
                "Cartelle nella Home",
                if (HomeFolders.all) "Tutte" else if (HomeFolders.extra.isEmpty()) "Solo DCIM" else "DCIM e altre ${HomeFolders.extra.size}",
                icon = Icons.Outlined.PhotoLibrary,
            ) { folders = true }
            MLNavRow("Mappa", "Le foto dove le hai scattate", icon = Icons.Outlined.Map) { nav.push(Screen.Map) }
            MLNavRow("Doppioni e simili", "Trova le foto ripetute", icon = Icons.Outlined.ContentCopy) { nav.push(Screen.Duplicates) }
            MLNavRow("Cestino", "Foto e video eliminati", icon = Icons.Outlined.Delete) { nav.push(Screen.Trash) }
        }
        MLThemeSettingsGroup()
        MLGroup("App") {
            MLNavRow("Aggiornamenti", "Versione ${AppUpdate.installedName(ctx)}", icon = Icons.Outlined.SystemUpdate) { AppUpdate.open(ctx) }
        }
    }
    if (folders) HomeFoldersDialog { folders = false }
}

/** Cestino di Android: tocca per selezionare, poi ripristina o elimina per sempre. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TrashScreen(nav: Nav) {
    var version by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    // Quando la galleria si ricarica (dopo un ripristino) si rilegge anche il cestino
    val library by Library.photos.collectAsState()
    val items by produceState(emptyList<Photo>(), version, library) {
        value = withContext(Dispatchers.IO) { Library.query(trashed = true) }
    }
    val media = rememberMediaActions {
        selected = emptySet()
        version++
    }
    val chosen = items.filter { it.id in selected }.ifEmpty { items }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(if (selected.isEmpty()) "Cestino" else "${selected.size}") },
            navigationIcon = { IconButton({ nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
            actions = {
                IconButton({ media.restore(chosen) }, enabled = items.isNotEmpty()) { Icon(Icons.Outlined.RestoreFromTrash, "Ripristina") }
                IconButton({ media.delete(chosen) }, enabled = items.isNotEmpty()) { Icon(Icons.Outlined.DeleteForever, "Elimina per sempre") }
            },
        )
        if (items.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Il cestino è vuoto") }
        else LazyVerticalGrid(
            GridCells.Fixed(4),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(items, key = { "${it.video}${it.id}" }) { p ->
                val toggle = { selected = if (p.id in selected) selected - p.id else selected + p.id }
                Thumb(p, p.id in selected, onClick = toggle, onLongClick = toggle)
            }
        }
    }
}
