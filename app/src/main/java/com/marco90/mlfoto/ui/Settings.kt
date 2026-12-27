package com.marco90.mlfoto.ui

import com.marco.mltheme.MLSwitchRow
import com.marco90.mlfoto.data.Stacks
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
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
    val backup by Backup.config.collectAsState()
    val running by Backup.running.collectAsState()
    MLSettingsScaffold("Impostazioni", onBack = { nav.pop() }) {
        // Riquadro del backup in evidenza
        Surface(
            onClick = { nav.push(Screen.Backup) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CloudUpload, null)
                Column(Modifier.padding(start = 16.dp)) {
                    Text("Backup delle foto", style = MaterialTheme.typography.titleMedium)
                    Text(
                        when {
                            running -> "In corso…"
                            backup.auto -> "Automatico acceso"
                            else -> "Automatico spento"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        MLGroup("Galleria") {
            MLSwitchRow(
                "Raggruppa foto simili",
                "Raffiche e scatti quasi uguali diventano una pila",
                Stacks.enabled, icon = Icons.Outlined.Layers,
            ) { Stacks.enabled = it }
        }
        MLGroup("Server") {
            DeleteOnServerRow()
        }
        MLGroup("Libreria") {
            MLNavRow(
                "Cartelle nella Home",
                when {
                    HomeFolders.all -> "Tutte"
                    !HomeFolders.camera -> "${HomeFolders.extra.size} scelte"
                    HomeFolders.extra.isEmpty() -> "Solo DCIM"
                    else -> "DCIM e altre ${HomeFolders.extra.size}"
                },
                icon = Icons.Outlined.PhotoLibrary,
            ) { nav.push(Screen.PickHome) }
            MLNavRow("Mappa", "Le foto dove le hai scattate", icon = Icons.Outlined.Map) { nav.push(Screen.Map) }
            MLNavRow("Doppioni e simili", "Trova le foto ripetute", icon = Icons.Outlined.ContentCopy) { nav.push(Screen.Duplicates) }
            MLNavRow("Cestino", "Foto e video eliminati", icon = Icons.Outlined.Delete) { nav.push(Screen.Trash) }
        }
        MLThemeSettingsGroup()
        MLGroup("App") {
            MLNavRow("Aggiornamenti", "Versione ${AppUpdate.installedName(ctx)}", icon = Icons.Outlined.SystemUpdate) { AppUpdate.open(ctx) }
        }
    }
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
