package com.marco90.mlfoto.ui

import com.marco90.mlfoto.backup.Upload
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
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
import android.annotation.SuppressLint
import android.widget.Toast
import androidx.compose.material.icons.outlined.SdCard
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
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
    val checking by Backup.checking.collectAsState()
    val server by Server.config.collectAsState()
    val photos by Library.photos.collectAsState()
    fun size(bytes: Long) = Formatter.formatFileSize(ctx, bytes)
    val copied by Server.copied.collectAsState()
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
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface) {
                        if (running) Box(Modifier.padding(8.dp)) { SyncingCloud(36.dp) }
                        else Icon(
                            when {
                                !server.ready -> Icons.Outlined.CloudOff
                                done -> Icons.Outlined.CloudDone
                                else -> Icons.Outlined.CloudQueue
                            },
                            null, Modifier.padding(12.dp).size(28.dp),
                            tint = if (done) Color(0xFF34C759) else MaterialTheme.colorScheme.primary,
                        )
                    }
                    Column(Modifier.weight(1f).padding(start = 16.dp)) {
                        Text(
                            when {
                                !server.ready -> "Collega il tuo server"
                                checking -> "Controllo il server"
                                running -> "Sincronizzazione"
                                left == null -> "Controllo…"
                                left == 0 -> "Backup completato"
                                left == 1 -> "1 file da sincronizzare"
                                else -> "$left file da sincronizzare"
                            },
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            when {
                                !server.ready -> "Scegli il dispositivo e scrivi utente e password"
                                running && p != null -> "${p.files + 1} di ${p.totalFiles} · ${size(p.bytes)} di ${size(p.totalBytes)}"
                                checking -> "Guardo cosa c'è già, per non ricopiarlo"
                                running -> "Preparazione…"
                                c.lastRun == 0L -> "Mai eseguito"
                                else -> "Ultimo: " + DateFormat.format("d MMM, HH:mm", c.lastRun)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (running && p != null) {
                    LinearProgressIndicator({ p.percent / 100f }, Modifier.fillMaxWidth().padding(top = 16.dp))
                    Text(p.name, maxLines = 1, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                } else if (server.ready && !running && c.lastResult.isNotEmpty()) {
                    Text(c.lastResult, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 12.dp))
                }
                Button(
                    onClick = {
                        when {
                            !server.ready -> nav.push(Screen.ServerSettings)
                            running -> Backup.cancel()
                            else -> run()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                ) {
                    Text(if (!server.ready) "Imposta il server" else if (running) "Ferma" else "Sincronizza")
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
            DeleteOnServerRow()
        }

        val queue by Backup.queue.collectAsState()
        MLGroup {
            val failed = queue.count { it.state == Upload.FAILED }
            MLNavRow(
                "Coda dei caricamenti",
                if (queue.isEmpty()) "File in attesa, caricati e falliti"
                else "${queue.count { it.state == Upload.DONE }} di ${queue.size} caricati" + if (failed > 0) ", $failed falliti" else "",
                icon = Icons.Outlined.CloudUpload,
            ) { nav.push(Screen.Queue) }
        }

        MLGroup("Cosa salvare") {
            MLSwitchRow("Foto della fotocamera", "Cartella DCIM", c.photos, icon = Icons.Outlined.Image) { v -> Backup.update { it.copy(photos = v) } }
            MLSwitchRow("Video", "DCIM e Movies", c.videos, icon = Icons.Outlined.Movie) { v -> Backup.update { it.copy(videos = v) } }
            MLNavRow(
                "Scegli le cartelle",
                listOfNotNull(
                    "DCIM".takeIf { c.photos || c.videos },
                    c.albums.size.takeIf { it > 0 }?.let { if (it == 1) "1 aggiunta" else "$it aggiunte" },
                    c.excluded.size.takeIf { it > 0 }?.let { if (it == 1) "1 esclusa" else "$it escluse" },
                ).joinToString(" · ").ifEmpty { "Nessuna" },
                icon = Icons.Outlined.PhotoAlbum,
            ) { nav.push(Screen.PickBackup) }
        }

        MLGroup("Dove") {
            MLNavRow(
                "Server",
                if (server.ready) "${server.host}:${server.port}" else "Da impostare",
                icon = Icons.Outlined.Dns,
            ) { nav.push(Screen.ServerSettings) }
            // Stessa cartella, ma dentro la microSD del server
            val onSd = c.sd.isNotEmpty() && c.folder.startsWith("${c.sd}/")
            var asking by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            MLSwitchRow(
                "Usa la microSD del server",
                when {
                    asking -> "Controllo il server…"
                    onSd -> "Il backup va sulla scheda ${c.sd}"
                    else -> "Il backup va nella cartella scelta qui sotto"
                },
                onSd, icon = Icons.Outlined.SdCard,
            ) { on ->
                fun use(folder: String, sd: String) {
                    Backup.update { it.copy(folder = folder, sd = sd) }
                    Server.follow(folder)
                }
                when {
                    asking -> {}
                    running -> Toast.makeText(ctx, "Aspetta la fine del backup", Toast.LENGTH_SHORT).show()
                    !server.ready -> nav.push(Screen.ServerSettings)
                    !on -> use(c.folder.removePrefix("${c.sd}/"), "")
                    else -> {
                        asking = true
                        scope.launch {
                            try {
                                val name = withContext(Dispatchers.IO) { Server.sdCard() }
                                val folder = Backup.config.value.folder.trim('/')
                                use(if (folder.startsWith("$name/")) folder else "$name/${folder.ifEmpty { "Backup" }}", name)
                            } catch (e: java.io.IOException) {
                                Toast.makeText(ctx, e.message ?: "Server non raggiungibile", Toast.LENGTH_LONG).show()
                            } finally {
                                asking = false
                            }
                        }
                    }
                }
            }
            MLNavRow("Cartella sul server", c.folder.ifEmpty { "/" }, icon = Icons.Outlined.Folder) { nav.push(Screen.PickServer) }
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
            "Il backup copia dal telefono al server. Cancella sul server solo se attivi \"Cancella anche sul server\".",
            Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = MaterialTheme.typography.bodySmall,
        )
    }
}
