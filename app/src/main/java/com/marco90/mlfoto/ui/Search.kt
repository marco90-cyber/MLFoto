package com.marco90.mlfoto.ui

import com.marco90.mlfoto.data.searchPhotos
import com.marco90.mlfoto.data.SmartAlbums
import com.marco90.mlfoto.data.SmartAlbum
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.outlined.AutoAwesome
import com.marco90.mlfoto.data.Server
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import com.marco90.mlfoto.data.Texts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import com.marco90.mlfoto.data.Photo
import com.marco90.mlfoto.data.Place
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.marco.mltheme.MLSearchField
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.Places
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(nav: Nav) {
    val ctx = LocalContext.current
    val photos by Library.photos.collectAsState()
    val places by Places.places.collectAsState()
    val indexing by Places.indexing.collectAsState()
    val texts by Texts.texts.collectAsState()
    val reading by Texts.left.collectAsState()
    val things by Texts.things.collectAsState()
    val problem by Texts.problem.collectAsState()
    val server by Server.config.collectAsState()
    LaunchedEffect(photos, server) {
        if (photos == null) return@LaunchedEffect
        while (Texts.update()) delay(20_000)
    }
    var text by rememberSaveable { mutableStateOf("") }
    // Intervallo di date come giorni (epochDay); -1 = nessun filtro
    var from by rememberSaveable { mutableStateOf(-1L) }
    var to by rememberSaveable { mutableStateOf(-1L) }
    var picking by remember { mutableStateOf(false) }

    val results = remember(photos, places, texts, things, text, from, to) {
        searchPhotos(photos.orEmpty(), places, texts, things, text, from, to)
    }
    var saving by remember { mutableStateOf(false) }
    PhotoGrid(
        nav, "Cerca", results,
        emptyContent = if (text.isBlank() && from < 0) ({
            Explore(nav, photos.orEmpty(), places, things) { text = it }
        }) else null,
        empty = if (text.isBlank() && from < 0) "Cerca per luogo, data o nome" else "Nessun risultato",
        header = {
            Column(Modifier.fillMaxWidth()) {
                MLSearchField(text, { text = it }, placeholder = if (server.ready) "Cane, mare, Milano, scontrino…" else "Milano, agosto, screenshot…")
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (from >= 0) {
                        val f = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ITALY)
                        InputChip(
                            selected = true,
                            onClick = { from = -1; to = -1 },
                            label = { Text("${LocalDate.ofEpochDay(from).format(f)} – ${LocalDate.ofEpochDay(to).format(f)}") },
                            trailingIcon = { Icon(Icons.Filled.Close, "Togli le date") },
                        )
                    } else {
                        AssistChip(onClick = { picking = true }, label = { Text("Date") }, leadingIcon = { Icon(Icons.Outlined.DateRange, null) })
                    }
                    if (text.isNotBlank() || from >= 0) {
                        AssistChip(onClick = { saving = true }, label = { Text("Salva come album") }, leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null) })
                    }
                }
                if (reading > 0 || problem.isNotEmpty()) Text(
                    problem.ifEmpty { "Il server sta analizzando le foto: ne restano $reading" },
                    Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!server.ready) Text(
                    "Per cercare cose e scritte nelle foto collega un server MLFileManager",
                    Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (indexing) {
                    Text("Sto leggendo i luoghi delle foto…", Modifier.padding(horizontal = 16.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                }
            }
        },
    )

    if (saving) {
        var name by remember { mutableStateOf(text.trim().replaceFirstChar { it.uppercase() }) }
        AlertDialog(
            onDismissRequest = { saving = false },
            title = { Text("Album automatico") },
            text = { OutlinedTextField(name, { name = it }, label = { Text("Nome") }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    SmartAlbums.save(SmartAlbum(name.trim(), text.trim(), from, to))
                    saving = false
                    toast(ctx, "Salvato in Raccolte")
                }) { Text("Salva") }
            },
            dismissButton = { TextButton({ saving = false }) { Text("Annulla") } },
        )
    }

    if (picking) {
        val state = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedStartDateMillis != null,
                    onClick = {
                        // Il calendario restituisce la mezzanotte UTC del giorno scelto
                        val start = state.selectedStartDateMillis!! / 86_400_000L
                        from = start
                        to = state.selectedEndDateMillis?.let { it / 86_400_000L } ?: start
                        picking = false
                    },
                ) { Text("OK") }
            },
            dismissButton = { TextButton({ picking = false }) { Text("Annulla") } },
        ) {
            DateRangePicker(state, Modifier.weight(1f))
        }
    }
}

/** Prima di scrivere: luoghi e categorie con l'anteprima, come in Google Foto. */
@Composable
private fun Explore(
    nav: Nav, photos: List<Photo>, places: kotlin.collections.Map<Long, Place>,
    things: kotlin.collections.Map<String, String>, onPlace: (String) -> Unit,
) {
    val seen = remember(photos, things) {
        val byThing = LinkedHashMap<String, MutableList<Photo>>()
        photos.forEach { p ->
            things[Texts.key(p)]?.split('|')?.filter { it.isNotEmpty() }?.forEach { byThing.getOrPut(it) { ArrayList() }.add(p) }
        }
        byThing.entries.sortedByDescending { it.value.size }.take(20)
    }
    val cities = remember(photos, places) {
        photos.filter { !places[it.id]?.city.isNullOrBlank() }.groupBy { places.getValue(it.id).city }
            .entries.sortedByDescending { it.value.size }.take(20).map { Triple(it.key, it.value.size, it.value.first()) }
    }
    val categories = remember(photos) {
        val month = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
        listOf(
            "Video" to photos.filter { it.video },
            "Screenshot" to photos.filter { it.path.trim('/').substringAfterLast('/').equals("Screenshots", ignoreCase = true) },
            "Ultimi 30 giorni" to photos.filter { it.date >= month },
            "Panorami" to photos.filter { !it.video && it.height > 0 && it.width >= it.height * 2 },
        ).filter { it.second.isNotEmpty() }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
        if (cities.isNotEmpty()) {
            Text("Luoghi", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                cities.forEach { (city, count, cover) -> Tile(city, count, cover, Modifier.width(120.dp)) { onPlace(city) } }
            }
        }
        if (seen.isNotEmpty()) {
            Text("Cose", Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                seen.forEach { (name, list) ->
                    Tile(name.replaceFirstChar { it.uppercase() }, list.size, list.first(), Modifier.width(120.dp)) {
                        nav.push(Screen.Selection(name.replaceFirstChar { it.uppercase() }, list.map { it.id }))
                    }
                }
            }
        }
        Text("Categorie", Modifier.padding(horizontal = 16.dp, vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
        categories.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (name, list) ->
                    Tile(name, list.size, list.first(), Modifier.weight(1f)) { nav.push(Screen.Selection(name, list.map { it.id })) }
                }
                if (row.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Tile(title: String, count: Int, cover: Photo, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick)) {
        AsyncImage(
            cover.uri, title, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
        Text("$count", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
