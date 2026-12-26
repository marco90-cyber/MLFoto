package com.marco90.mlfoto.ui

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
    val photos by Library.photos.collectAsState()
    val places by Places.places.collectAsState()
    val indexing by Places.indexing.collectAsState()
    var text by rememberSaveable { mutableStateOf("") }
    // Intervallo di date come giorni (epochDay); -1 = nessun filtro
    var from by rememberSaveable { mutableStateOf(-1L) }
    var to by rememberSaveable { mutableStateOf(-1L) }
    var picking by remember { mutableStateOf(false) }

    val results = remember(photos, places, text, from, to) {
        val words = text.lowercase(Locale.ITALY).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty() && from < 0) emptyList()
        else {
            val format = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy dd/MM/yyyy", Locale.ITALY)
            photos.orEmpty().filter { p ->
                val day = dayOf(p.date)
                if (from >= 0 && day.toEpochDay() !in from..to) return@filter false
                val all = "${p.name} ${p.bucket} ${places[p.id]?.name.orEmpty()} ${day.format(format)} ${if (p.video) "video" else "foto"}"
                    .lowercase(Locale.ITALY)
                words.all { it in all }
            }
        }
    }
    val cities = remember(places) {
        places.values.map { it.city }.filter { it.isNotBlank() }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.take(20).map { it.key }
    }

    PhotoGrid(
        nav, "Cerca", results,
        empty = if (text.isBlank() && from < 0) "Cerca per luogo, data o nome" else "Nessun risultato",
        header = {
            Column(Modifier.fillMaxWidth()) {
                MLSearchField(text, { text = it }, placeholder = "Milano, dicembre 2025…")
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
                    cities.forEach { c -> AssistChip(onClick = { text = c }, label = { Text(c) }) }
                }
                if (indexing) {
                    Text("Sto leggendo i luoghi delle foto…", Modifier.padding(horizontal = 16.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                }
            }
        },
    )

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
