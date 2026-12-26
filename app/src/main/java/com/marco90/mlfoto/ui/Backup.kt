package com.marco90.mlfoto.ui

import android.Manifest
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.produceState
import androidx.compose.material3.Surface
import androidx.compose.material3.Button
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import android.text.format.Formatter
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.CircularProgressIndicator
import android.widget.Toast
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.marco.mltheme.MLChoiceRow
import com.marco.mltheme.MLGroup
import com.marco.mltheme.MLNavRow
import com.marco.mltheme.MLSettingsScaffold
import com.marco.mltheme.MLSwitchRow
import com.marco90.mlfoto.backup.Alerts
import com.marco90.mlfoto.backup.Backup
import com.marco90.mlfoto.backup.BackupJob
import com.marco90.mlfoto.backup.Mobile
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.Server

/** Backup automatico di foto, video e album scelti sul server. */
@SuppressLint("BatteryLife")
@Composable
fun BackupScreen(nav: Nav) {
    val ctx = LocalContext.current
    val c by Backup.config.collectAsState()
    val running by Backup.running.collectAsState()
    val progress by Backup.progress.collectAsState()
    val server by Server.config.collectAsState()
    val photos by Library.photos.collectAsState()
    fun size(bytes: Long) = Formatter.formatFileSize(ctx, bytes)
    val copied by Server.copied.collectAsState()
    var choosing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    // Si rilegge tornando nell'app (dopo le richieste di sistema)
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val free = remember(tick) { ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) }
    val pending by produceState<Int?>(null, photos, copied, c, running) {
        value = photos?.let { list -> withContext(Dispatchers.IO) { Backup.pending(list, copied) } }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (server.ready) Backup.start(manual = true)
    }
    fun run() {
        val wanted = buildList {
            add(Manifest.permission.ACCESS_MEDIA_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        ask.launch(wanted.toTypedArray())
    }

    MLSettingsScaffold("Backup foto", onBack = { nav.pop() }) {
        // Riquadro con lo stato e l'azione principale
        val p = progress
        val left = pending
        val done = server.ready && !running && left == 0
        Surface(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
        ) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    when {
                        !server.ready -> Icons.Outlined.CloudOff
                        running -> Icons.Outlined.CloudUpload
                        done -> Icons.Outlined.CloudDone
                        else -> Icons.Outlined.CloudQueue
                    },
                    null, Modifier.size(56.dp),
                )
                Text(
                    when {
                        !server.ready -> "Collega il tuo server"
                        running -> "Backup in corso"
                        left == null -> "Controllo…"
                        left == 0 -> "Backup completato"
                        left == 1 -> "1 file da salvare"
                        else -> "$left file da salvare"
                    },
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
                )
                Text(
                    when {
                        !server.ready -> "Scegli il dispositivo e scrivi utente e password"
                        running && p != null -> "${p.files + 1} di ${p.totalFiles} · ${size(p.bytes)} di ${size(p.totalBytes)}\n${p.name}"
                        running -> "Preparazione…"
                        c.lastRun == 0L -> "Mai eseguito"
                        else -> "Ultimo: " + DateFormat.format("d MMM, HH:mm", c.lastRun) + "\n" + c.lastResult
                    },
                    Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                )
                if (running && p != null) LinearProgressIndicator({ p.percent / 100f }, Modifier.fillMaxWidth().padding(top = 16.dp))
                Button(
                    onClick = {
                        when {
                            !server.ready -> nav.push(Screen.ServerSettings)
                            running -> Backup.cancel()
                            else -> run()
                        }
                    },
                    modifier = Modifier.padding(top = 16.dp),
                ) {
                    Text(if (!server.ready) "Imposta il server" else if (running) "Ferma" else "Esegui backup ora")
                }
            }
        }

        MLGroup {
            MLSwitchRow(
                "Backup automatico",
                if (c.auto) "Parte da solo quando ci sono foto nuove" else "Spento",
                c.auto, icon = Icons.Outlined.Sync,
            ) { on ->
                if (on && !server.ready) nav.push(Screen.ServerSettings)
                else {
                    Backup.update { it.copy(auto = on) }
                    BackupJob.apply(ctx)
                    if (on) run()
                }
            }
        }

        MLGroup("Cosa salvare") {
            MLSwitchRow("Foto della fotocamera", "Cartella DCIM", c.photos, icon = Icons.Outlined.Image) { v -> Backup.update { it.copy(photos = v) } }
            MLSwitchRow("Video", "DCIM e Movies", c.videos, icon = Icons.Outlined.Movie) { v -> Backup.update { it.copy(videos = v) } }
            MLNavRow(
                "Altri album",
                if (c.albums.isEmpty()) "Nessuno" else c.albums.map { it.trimEnd('/').substringAfterLast('/') }.sorted().joinToString(", "),
                icon = Icons.Outlined.PhotoAlbum,
            ) { choosing = true }
        }

        MLGroup("Dove") {
            MLNavRow(
                "Server",
                if (server.ready) "${server.host}:${server.port}" else "Da impostare",
                icon = Icons.Outlined.Dns,
            ) { nav.push(Screen.ServerSettings) }
            MLNavRow("Cartella sul server", c.folder.ifEmpty { "/" }, icon = Icons.Outlined.Folder) { editing = true }
            MLNavRow("Foto sul server", "Sfoglia il backup", icon = Icons.Outlined.PhotoLibrary) { nav.push(Screen.ServerFolder("")) }
        }

        MLGroup("Quando") {
            MLChoiceRow(
                "Con i dati mobili",
                listOf(Mobile.PHOTOS to "Foto sì, video su Wi-Fi", Mobile.ALL to "Tutto", Mobile.NONE to "Aspetta il Wi-Fi"),
                c.mobile,
            ) { v -> Backup.update { it.copy(mobile = v) } }
            MLChoiceRow(
                "Notifiche",
                listOf(
                    Alerts.DAILY to "Una sola, con il totale di oggi",
                    Alerts.EACH to "Una a ogni backup",
                    Alerts.PROBLEMS to "Solo se non riesce da un giorno",
                    Alerts.OFF to "Nessuna",
                ),
                c.alerts,
            ) { v -> Backup.update { it.copy(alerts = v) } }
            if (!free) MLNavRow(
                "Consenti il lavoro in background",
                "Senza limiti di batteria anche i video lunghi arrivano in fondo",
                icon = Icons.Outlined.BatteryChargingFull,
            ) {
                try {
                    ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName)))
                } catch (_: Exception) {
                }
            }
        }

        MLGroup("Avanzate") {
            MLNavRow(
                "Ricontrolla tutto", "Ricopia anche i file che hai tolto dal server", icon = Icons.Outlined.Refresh,
            ) {
                Backup.forgetCopied()
                if (server.ready) run()
            }
        }
        Text(
            "Il backup copia solo dal telefono al server: non cancella nulla.",
            Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = MaterialTheme.typography.bodySmall,
        )
    }

    if (choosing) {
        val albums = remember(photos) {
            photos.orEmpty().groupBy { it.path }.filterKeys { it.isNotEmpty() }.toList().sortedByDescending { it.second.size }
        }
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text("Altri album") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    albums.forEach { (path, list) ->
                        val on = path in c.albums
                        val toggle = { Backup.update { it.copy(albums = if (on) it.albums - path else it.albums + path) } }
                        Row(Modifier.fillMaxWidth().clickable(onClick = toggle), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(on, { toggle() })
                            Column(Modifier.padding(vertical = 8.dp)) {
                                Text(list.first().bucket)
                                Text("$path · ${list.size}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ choosing = false }) { Text("Fatto") } },
        )
    }
    if (editing) {
        val choose = { path: String ->
            Backup.update { it.copy(folder = path) }
            Server.follow(path)
            editing = false
        }
        FolderDialog(c.folder, onDismiss = { editing = false }, onPick = choose)
    }
}

/** Sceglie la cartella sfogliando il server; se non risponde si può scrivere il percorso. */
@Composable
private fun FolderDialog(start: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val ctx = LocalContext.current
    val server by Server.config.collectAsState()
    val scope = rememberCoroutineScope()
    var path by remember { mutableStateOf(start.trim('/').substringBeforeLast('/', "")) }
    var folders by remember { mutableStateOf<List<String>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableStateOf(start) }
    var attempt by remember { mutableIntStateOf(0) }
    fun child(n: String) = if (path.isEmpty()) n else "$path/$n"

    LaunchedEffect(path, attempt) {
        folders = null
        error = null
        if (!server.ready) {
            error = "Il server non è impostato"
            return@LaunchedEffect
        }
        withContext(Dispatchers.IO) {
            try {
                folders = Server.folders(path)
            } catch (e: Exception) {
                error = e.message ?: "Server non raggiungibile"
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Cartella sul server") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text("/$path", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                val row = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                if (path.isNotEmpty()) Text("‹ Indietro", Modifier.clickable { path = path.substringBeforeLast('/', "") }.then(row))
                val list = folders
                val problem = error
                when {
                    problem != null -> {
                        Text(problem, color = MaterialTheme.colorScheme.error)
                        TextButton({ attempt++ }) { Text("Riprova") }
                        if (path.isNotEmpty()) TextButton({ path = "" }) { Text("Vai all'inizio") }
                        OutlinedTextField(typed, { typed = it }, singleLine = true, label = { Text("Oppure scrivi il percorso") })
                        TextButton({ onPick(typed.trim().trim('/')) }) { Text("Usa questo percorso") }
                    }
                    list == null -> CircularProgressIndicator()
                    else -> list.forEach { folder ->
                        Row(Modifier.clickable { path = child(folder) }.then(row)) {
                            Icon(Icons.Outlined.Folder, null)
                            Text(folder, Modifier.padding(start = 12.dp))
                        }
                    }
                }
                if (list != null) {
                    val new = name
                    if (new == null) TextButton({ name = "" }) { Text("Nuova cartella") }
                    else {
                        OutlinedTextField(new, { name = it }, singleLine = true, label = { Text("Nome della cartella") })
                        TextButton(
                            enabled = new.isNotBlank() && '/' !in new,
                            onClick = {
                                val target = child(new.trim())
                                scope.launch {
                                    val failure = withContext(Dispatchers.IO) {
                                        try {
                                            Server.makeFolder(target)
                                            null
                                        } catch (e: Exception) {
                                            e.message ?: e.javaClass.simpleName
                                        }
                                    }
                                    if (failure == null) {
                                        name = null
                                        path = target
                                    } else Toast.makeText(ctx, failure, Toast.LENGTH_LONG).show()
                                }
                            },
                        ) { Text("Crea") }
                    }
                }
            }
        },
        confirmButton = { TextButton({ onPick(path) }, enabled = folders != null) { Text("Scegli questa") } },
        dismissButton = { TextButton(onDismiss) { Text("Annulla") } },
    )
}
