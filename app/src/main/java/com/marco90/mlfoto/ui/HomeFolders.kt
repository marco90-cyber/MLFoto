package com.marco90.mlfoto.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.marco90.mlfoto.data.HomeFolders
import com.marco90.mlfoto.data.Library

/** Scelta delle cartelle mostrate nella Home. */
@Composable
fun HomeFoldersDialog(onDismiss: () -> Unit) {
    val photos by Library.photos.collectAsState()
    val folders = remember(photos) {
        photos.orEmpty().filter { it.path.isNotEmpty() && !HomeFolders.isCamera(it.path) }
            .groupBy { it.path }.toList().sortedByDescending { it.second.size }
    }
    val all = HomeFolders.all
    val extra = HomeFolders.extra
    val row = Modifier.fillMaxWidth()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cartelle nella Home") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Row(row.clickable { HomeFolders.set(true, extra) }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(all, { HomeFolders.set(true, extra) })
                    Text("Tutte le cartelle")
                }
                Row(row.clickable { HomeFolders.set(false, extra) }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(!all, { HomeFolders.set(false, extra) })
                    Text("Fotocamera (DCIM) e quelle scelte")
                }
                if (!all) folders.forEach { (path, list) ->
                    val on = path in extra
                    val toggle = { HomeFolders.set(false, if (on) extra - path else extra + path) }
                    Row(row.clickable(onClick = toggle).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(on, { toggle() })
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(list.first().bucket)
                            Text("$path · ${list.size}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Fatto") } },
    )
}
