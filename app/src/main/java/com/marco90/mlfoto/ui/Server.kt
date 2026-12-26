package com.marco90.mlfoto.ui

import android.content.ContentValues
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.filled.CheckCircle
import com.marco90.mlfoto.backup.Finder
import com.marco.mltheme.MLNavRow
import com.marco.mltheme.MLGroup
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.ConnectivityManager
import android.os.Environment
import android.provider.MediaStore
import android.util.LruCache
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.text.KeyboardOptions
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.marco.mltheme.MLSettingsScaffold
import com.marco90.mlfoto.backup.BackupJob
import com.marco90.mlfoto.data.Server
import com.marco90.mlfoto.data.ServerConfig
import com.marco90.mlfoto.data.ServerItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

@Composable
fun ServerSettingsScreen(nav: Nav) {
    val ctx = LocalContext.current
    val saved by Server.config.collectAsState()
    val status by Server.status.collectAsState()
    var host by rememberSaveable { mutableStateOf(saved.host) }
    var port by rememberSaveable { mutableStateOf(saved.port.toString()) }
    var user by rememberSaveable { mutableStateOf(saved.user) }
    var password by rememberSaveable { mutableStateOf(saved.password) }
    var tailscale by rememberSaveable { mutableStateOf(saved.tailscale) }
    var manual by rememberSaveable { mutableStateOf(false) }
    var found by remember { mutableStateOf(emptyList<Finder.Found>()) }
    var searching by remember { mutableStateOf(false) }
    var round by remember { mutableStateOf(0) }
    val field = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)

    LaunchedEffect(round) {
        searching = true
        found = emptyList()
        val results = java.util.concurrent.ConcurrentHashMap<String, Finder.Found>()
        val job = launch(Dispatchers.IO) {
            Finder.search(ctx.applicationContext, 6235) { results[it.host] = it }
        }
        // L'elenco si aggiorna man mano che arrivano le risposte
        while (job.isActive) {
            delay(300)
            found = results.values.sortedBy { it.name.lowercase() }
        }
        found = results.values.sortedBy { it.name.lowercase() }
        searching = false
    }

    MLSettingsScaffold("Server", onBack = { nav.pop() }) {
        MLGroup("Dispositivi trovati in rete") {
            found.forEach { f ->
                MLNavRow(
                    f.name, "${f.host}:${f.port}",
                    icon = Icons.Outlined.Dns,
                    trailing = { if (f.host == host) Icon(Icons.Filled.CheckCircle, "Scelto", tint = MaterialTheme.colorScheme.primary) },
                ) {
                    // Un altro server: l'indirizzo Tailscale di prima non vale più
                    if (f.host != host) tailscale = ""
                    host = f.host
                    port = f.port.toString()
                    manual = false
                }
            }
            MLNavRow(
                if (searching) "Ricerca in corso…" else "Cerca di nuovo",
                if (found.isEmpty() && !searching) "Nessuno: accendi l'Accesso da rete in MLFileManager sull'altro dispositivo" else null,
                trailing = { if (searching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) },
            ) { if (!searching) round++ }
        }

        if (host.isNotBlank() && !manual) Text("Server scelto: $host:$port", field)
        OutlinedTextField(user, { user = it.trim() }, field, label = { Text("Nome utente") }, singleLine = true)
        OutlinedTextField(
            password, { password = it }, field, label = { Text("Password") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        if (manual) {
            OutlinedTextField(host, { host = it.trim() }, field, label = { Text("Indirizzo IP") }, singleLine = true)
            OutlinedTextField(
                port, { port = it.filter(Char::isDigit) }, field, label = { Text("Porta") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            OutlinedTextField(tailscale, { tailscale = it.trim() }, field, label = { Text("IP Tailscale (fuori casa, facoltativo)") }, singleLine = true)
        }
        Button(
            onClick = {
                Server.save(ServerConfig(host, port.toIntOrNull() ?: 6235, user, password, tailscale, saved.folder))
                Server.check(force = true)
                BackupJob.apply(ctx)
            },
            enabled = host.isNotBlank(),
            modifier = field,
        ) { Text("Salva e prova") }
        if (status.isNotEmpty()) Text(status, field)
        TextButton({ manual = !manual }, field) { Text(if (manual) "Nascondi i dati a mano" else "Inserisci a mano") }
    }
}

// ---------- Anteprime ----------

private val thumbs = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}
private val downloads = Semaphore(1)

private fun ServerItem.isImage() = name.substringAfterLast('.').lowercase() in setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp")
private fun ServerItem.isVideo() = name.substringAfterLast('.').lowercase() in setOf("mp4", "mov", "mkv", "webm", "3gp", "avi", "m4v")

private fun thumbFile(ctx: Context, item: ServerItem) =
    File(File(ctx.cacheDir, "anteprime_server").apply { mkdirs() }, Integer.toHexString("${item.path}|${item.size}".hashCode()) + ".jpg")

private fun decode(file: File, maxSide: Int): Bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d, info, _ ->
    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    val side = maxOf(info.size.width, info.size.height)
    if (side > maxSide) {
        val k = maxSide.toFloat() / side
        d.setTargetSize((info.size.width * k).roundToInt().coerceAtLeast(1), (info.size.height * k).roundToInt().coerceAtLeast(1))
    }
}

@Composable
private fun ServerThumb(item: ServerItem, load: Boolean, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val key = "${item.path}|${item.size}"
    var bitmap by remember(key) { mutableStateOf(thumbs.get(key)) }
    LaunchedEffect(key, load) {
        if (bitmap != null || !item.isImage()) return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) {
            try {
                val small = thumbFile(ctx, item)
                if (small.isFile) BitmapFactory.decodeFile(small.path)
                else if (!load) null
                else downloads.withPermit {
                    val b = decode(Server.download(item), 360)
                    small.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 80, it) }
                    b
                }
            } catch (_: IOException) {
                null
            }
        }
        bitmap?.let { thumbs.put(key, it) }
    }
    Box(Modifier.aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onClick), Alignment.Center) {
        val b = bitmap
        if (b != null) Image(b.asImageBitmap(), item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (item.isVideo()) Icons.Filled.PlayCircle else Icons.Outlined.Image, null)
            Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(4.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerScreen(nav: Nav, path: String) {
    val ctx = LocalContext.current
    val config by Server.config.collectAsState()
    var items by remember { mutableStateOf<List<ServerItem>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    // Sulla rete dati le anteprime si scaricano solo se lo chiedi
    val metered = remember { ctx.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered }
    var load by rememberSaveable { mutableStateOf(!metered) }

    LaunchedEffect(path, config, attempt) {
        if (!config.ready) return@LaunchedEffect
        items = null
        error = null
        withContext(Dispatchers.IO) {
            try {
                items = Server.list(path)
            } catch (e: Exception) {
                error = e.message ?: "Server non raggiungibile"
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(if (path.isEmpty()) "Sul server" else path.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { IconButton({ nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") } },
            actions = { IconButton({ nav.push(Screen.ServerSettings) }) { Icon(Icons.Outlined.Settings, "Server") } },
        )
        if (!load) TextButton({ load = true }) { Text("Rete dati: tocca per caricare le anteprime") }
        val list = items
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            when {
                !config.ready -> Button({ nav.push(Screen.ServerSettings) }) { Text("Imposta il server") }
                error != null -> Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error.orEmpty())
                    Button({ attempt++ }) { Text("Riprova") }
                }
                list == null -> CircularProgressIndicator()
                list.isEmpty() -> Text("Cartella vuota")
                else -> LazyVerticalGrid(
                    GridCells.Fixed(3),
                    Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(list, key = { it.path }) { item ->
                        if (item.isDir) Column(
                            Modifier.aspectRatio(1f).clickable { nav.push(Screen.ServerFolder(item.path)) }.padding(8.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(Icons.Filled.Folder, null, tint = MaterialTheme.colorScheme.primary)
                            Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        } else ServerThumb(item, load) {
                            if (item.isImage() || item.isVideo()) nav.push(Screen.ServerFile(item))
                        }
                    }
                }
            }
        }
    }
}

/** Copia un file del server nella memoria del telefono (Immagini o Film, cartella MLFoto). */
private fun saveToPhone(ctx: Context, item: ServerItem, file: File) {
    val video = item.isVideo()
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, item.name)
        put(MediaStore.MediaColumns.MIME_TYPE, MimeTypeMap.getSingleton().getMimeTypeFromExtension(item.name.substringAfterLast('.').lowercase()) ?: if (video) "video/mp4" else "image/jpeg")
        put(MediaStore.MediaColumns.RELATIVE_PATH, (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/MLFoto")
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val base = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    val cr = ctx.contentResolver
    val uri = cr.insert(base, values) ?: throw IOException("Impossibile creare il file")
    try {
        cr.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: throw IOException("Impossibile scrivere il file")
        cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (e: Exception) {
        cr.delete(uri, null, null)
        throw e
    }
}

@Composable
fun ServerFileScreen(nav: Nav, item: ServerItem) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var file by remember { mutableStateOf<File?>(null) }
    var picture by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    BackHandler { nav.pop() }
    LaunchedEffect(item) {
        withContext(Dispatchers.IO) {
            try {
                val f = Server.download(item)
                if (!item.isVideo()) picture = decode(f, 3000)
                file = f
            } catch (e: Exception) {
                error = e.message ?: "Download non riuscito"
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
        val f = file
        val b = picture
        when {
            error != null -> Text(error.orEmpty(), color = Color.White, modifier = Modifier.padding(32.dp))
            f == null -> CircularProgressIndicator()
            b != null -> Image(b.asImageBitmap(), item.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            else -> {
                val player = remember(f) {
                    ExoPlayer.Builder(ctx).build().apply {
                        setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(f)))
                        prepare()
                        playWhenReady = true
                    }
                }
                DisposableEffect(player) { onDispose { player.release() } }
                AndroidView({ PlayerView(it) }, Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), update = { it.player = player })
            }
        }
        Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color(0x88000000)).statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro", tint = Color.White) }
            Text(item.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (f != null) TextButton({
                scope.launch {
                    val problem = withContext(Dispatchers.IO) {
                        try {
                            saveToPhone(ctx.applicationContext, item, f)
                            null
                        } catch (e: Exception) {
                            e.message ?: e.javaClass.simpleName
                        }
                    }
                    Toast.makeText(ctx, problem?.let { "Non salvato: $it" } ?: "Salvato sul telefono", Toast.LENGTH_SHORT).show()
                }
            }) { Text("Salva sul telefono") }
        }
    }
}
