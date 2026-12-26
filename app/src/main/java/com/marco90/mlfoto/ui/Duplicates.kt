package com.marco90.mlfoto.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.marco90.mlfoto.data.Duplicates
import com.marco90.mlfoto.data.Group
import com.marco90.mlfoto.data.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicatesScreen(nav: Nav) {
    val ctx = LocalContext.current
    val photos by Library.photos.collectAsState()
    var groups by remember { mutableStateOf<List<Group>?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    val media = rememberMediaActions { selected = emptySet() }

    // La ricerca si fa una volta; dopo un'eliminazione si tolgono solo le foto sparite
    LaunchedEffect(photos != null) {
        val all = photos ?: return@LaunchedEffect
        val found = withContext(Dispatchers.IO) { Duplicates.find(ctx.applicationContext, all) { progress = it } }
        // Le copie identiche partono già segnate; le foto simili le scegli tu
        selected = found.filter { it.exact }.flatMap { g -> g.photos.drop(1) }.map { "${it.video}${it.id}" }.toSet()
        groups = found
    }
    val alive = remember(photos) { photos.orEmpty().map { "${it.video}${it.id}" }.toHashSet() }
    val shown = groups?.map { g -> Group(g.photos.filter { "${it.video}${it.id}" in alive }, g.exact) }?.filter { it.photos.size > 1 }
    val chosen = shown.orEmpty().flatMap { it.photos }.filter { "${it.video}${it.id}" in selected }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Doppioni e simili") },
            navigationIcon = { IconButton({ nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
        )
        when {
            shown == null -> Column(Modifier.padding(24.dp)) {
                Text("Sto confrontando le foto…")
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            shown.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Nessun doppione trovato") }
            else -> {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(shown, key = { g -> "${g.photos.first().video}${g.photos.first().id}" }) { g ->
                        Text(
                            (if (g.exact) "Copie identiche" else "Foto simili") + " · " + g.photos.size,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp),
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(horizontal = 16.dp)) {
                            items(g.photos) { p ->
                                val key = "${p.video}${p.id}"
                                val toggle = { selected = if (key in selected) selected - key else selected + key }
                                Column(Modifier.width(120.dp)) {
                                    // Tocco: seleziona. Tieni premuto: apre la foto
                                    Thumb(p, key in selected, onClick = toggle, onLongClick = { nav.push(Screen.Viewer(g.photos.map { it.id }, g.photos.indexOf(p))) })
                                    Text("${p.width}×${p.height} · ${Formatter.formatShortFileSize(ctx, p.size)}", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
                Button(
                    onClick = { media.trash(chosen) },
                    enabled = chosen.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                ) { Text("Nel cestino: ${chosen.size} (${Formatter.formatShortFileSize(ctx, chosen.sumOf { it.size })})") }
            }
        }
    }
}
