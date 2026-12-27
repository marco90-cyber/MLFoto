package com.marco90.mlfoto.ui

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.marco.mltheme.MLSettingsScaffold
import com.marco90.mlfoto.backup.Backup
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.Server
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Riepilogo come in Google Foto: spazio sul server e stato del backup. */
@Composable
fun CloudScreen(nav: Nav) {
    val ctx = LocalContext.current
    val server by Server.config.collectAsState()
    val copied by Server.copied.collectAsState()
    val config by Backup.config.collectAsState()
    val running by Backup.running.collectAsState()
    val progress by Backup.progress.collectAsState()
    val photos by Library.photos.collectAsState()

    var space by remember { mutableStateOf(Server.lastSpace()) }
    var problem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(server, config.folder, running) {
        if (!server.ready || running) return@LaunchedEffect
        Server.check()
        withContext(Dispatchers.IO) {
            try {
                space = Server.space(config.folder) ?: Server.lastSpace()
                problem = null
            } catch (e: Exception) {
                problem = e.message ?: "Server non raggiungibile"
            }
        }
    }
    // Spazio occupato dai file del backup, calcolato dall'elenco del server
    val backupBytes = remember(copied) { copied.sumOf { it.substringAfterLast('|').toLongOrNull() ?: 0L } }
    val pending by produceState<Int?>(null, photos, copied, config, running) {
        value = photos?.let { list -> withContext(Dispatchers.IO) { Backup.pending(list, copied) } }
    }
    fun size(bytes: Long) = Formatter.formatFileSize(ctx, bytes)

    MLSettingsScaffold("Spazio e backup", onBack = { nav.pop() }) {
        Card {
            Column(Modifier.padding(20.dp)) {
                val s = space
                val used = s?.let { ((it.first - it.second).toFloat() / it.first).coerceIn(0f, 1f) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Cloud, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        when {
                            !server.ready -> "Server non impostato"
                            used != null -> "In uso: ${(used * 100).roundToInt()}% su ${size(s.first)}"
                            else -> "Sul server: ${size(backupBytes)}"
                        },
                        Modifier.padding(start = 16.dp), style = MaterialTheme.typography.titleMedium,
                    )
                }
                if (used != null) {
                    LinearProgressIndicator({ used }, Modifier.fillMaxWidth().padding(vertical = 12.dp))
                    Text("${size(s.first - s.second)} di ${size(s.first)} · ${size(s.second)} liberi", style = MaterialTheme.typography.bodyMedium)
                    Text("Il tuo backup: ${size(backupBytes)}", style = MaterialTheme.typography.bodyMedium)
                } else if (server.ready) {
                    Text(
                        "Per vedere lo spazio libero aggiorna MLFileManager sul server.",
                        Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall,
                    )
                }
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Row(Modifier.padding(top = 8.dp)) {
                    if (server.ready) TextButton({ nav.push(Screen.ServerFolder("")) }) { Text("Sfoglia il server") }
                    else TextButton({ nav.push(Screen.ServerSettings) }) { Text("Imposta il server") }
                }
            }
        }
        Card(onClick = { nav.push(Screen.Backup) }) {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                val left = pending
                val done = server.ready && !running && left == 0
                Icon(
                    when {
                        !server.ready -> Icons.Outlined.CloudOff
                        running -> Icons.Outlined.CloudUpload
                        done -> Icons.Filled.CheckCircle
                        else -> Icons.Outlined.ErrorOutline
                    },
                    null,
                    Modifier.size(32.dp),
                    tint = if (done) Color(0xFF34C759) else MaterialTheme.colorScheme.primary,
                )
                Column(Modifier.padding(start = 16.dp)) {
                    Text("Backup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    val p = progress
                    Text(
                        when {
                            !server.ready -> "Non attivo"
                            running && p != null -> "In corso: ${p.files + 1} di ${p.totalFiles} · ${p.percent}%"
                            running -> "Preparazione…"
                            left == null -> "Controllo…"
                            left == 0 -> "Backup completato"
                            else -> "${if (left == 1) "1 file da sincronizzare" else "$left file da sincronizzare"}" + if (config.auto) "" else " · automatico spento"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun Card(onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
    Surface(
        modifier = if (onClick != null) modifier.clickable(onClick = onClick) else modifier,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        content = content,
    )
}
