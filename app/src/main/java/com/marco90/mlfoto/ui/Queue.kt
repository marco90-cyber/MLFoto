package com.marco90.mlfoto.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.marco90.mlfoto.backup.Backup
import com.marco90.mlfoto.backup.BackupService
import com.marco90.mlfoto.backup.Upload

/** I file dell'ultimo backup: in attesa, in corso, caricati e non riusciti. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueScreen(nav: Nav) {
    val ctx = LocalContext.current
    val queue by Backup.queue.collectAsState()
    val running by Backup.running.collectAsState()
    val progress by Backup.progress.collectAsState()
    // In alto quello che si sta caricando e quelli falliti, in fondo i caricati
    val sorted = remember(queue, progress?.files, running) {
        queue.withIndex().sortedBy { (i, f) ->
            when {
                running && i == progress?.files && f.state == Upload.WAITING -> 0
                f.state == Upload.FAILED -> 1
                f.state == Upload.WAITING -> 2
                f.state == Upload.WIFI -> 3
                else -> 4
            }
        }
    }
    val done = queue.count { it.state == Upload.DONE }
    val failed = queue.count { it.state == Upload.FAILED }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            TopAppBar(
                title = { Text("Coda dei caricamenti") },
                navigationIcon = { IconButton({ nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
            )
            if (queue.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$done caricati · ${queue.size - done - failed} in attesa · $failed falliti", Modifier.weight(1f))
                if (!running && done < queue.size) Button({
                    BackupService.start(ctx)
                    Backup.start(manual = true)
                }) { Text("Riprova") }
            }
            if (queue.isEmpty()) Text(
                if (running) "Controllo cosa c'è da caricare…" else "Nessun file in coda. La coda si riempie al prossimo backup con file nuovi.",
                Modifier.padding(24.dp),
            )
            LazyColumn(Modifier.weight(1f)) {
                items(sorted, key = { it.index }) { (i, f) ->
                    val sending = running && i == progress?.files && f.state == Upload.WAITING
                    ListItem(
                        headlineContent = { Text(f.name, maxLines = 1) },
                        supportingContent = {
                            Column {
                                Text(
                                    Formatter.formatFileSize(ctx, f.size) + " · " + when {
                                        sending -> "Caricamento…"
                                        f.state == Upload.DONE -> "Caricato"
                                        f.state == Upload.FAILED -> "Fallito: ${f.error}"
                                        f.state == Upload.WIFI -> "Aspetta il Wi-Fi"
                                        else -> "In attesa"
                                    }
                                )
                                if (sending) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
                            }
                        },
                        leadingContent = {
                            Icon(
                                when {
                                    sending -> Icons.Outlined.CloudUpload
                                    f.state == Upload.DONE -> Icons.Outlined.CheckCircle
                                    f.state == Upload.FAILED -> Icons.Outlined.ErrorOutline
                                    f.state == Upload.WIFI -> Icons.Outlined.Wifi
                                    else -> Icons.Outlined.Schedule
                                },
                                null,
                                tint = when (f.state) {
                                    Upload.DONE -> Color(0xFF34C759)
                                    Upload.FAILED -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        },
                    )
                }
            }
        }
    }
}
