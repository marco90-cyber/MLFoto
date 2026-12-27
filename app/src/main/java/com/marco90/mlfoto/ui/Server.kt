package com.marco90.mlfoto.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Environment
import android.provider.MediaStore
import android.text.format.DateFormat
import android.text.format.Formatter
import android.util.LruCache
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items as lazyItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.marco90.mlfoto.backup.unmetered
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.Photo
import com.marco90.mlfoto.data.Server
import com.marco90.mlfoto.data.ServerItem
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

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

/** Anteprima di un file: quella del telefono se c'è già, altrimenti si scarica dal server. */
@Composable
private fun Preview(item: ServerItem, local: Photo?, previews: Boolean, load: Boolean) {
    val ctx = LocalContext.current
    val key = "${item.path}|${item.size}"
    var bitmap by remember(key) { mutableStateOf(thumbs.get(key)) }
    LaunchedEffect(key, previews, load) {
        if (bitmap != null || !previews || local != null || !item.isImage()) return@LaunchedEffect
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
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), Alignment.Center) {
        val b = bitmap
        when {
            previews && local != null -> AsyncImage(local.uri, item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            previews && b != null -> Image(b.asImageBitmap(), item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else -> Icon(
                when {
                    item.isVideo() -> Icons.Outlined.Movie
                    item.isImage() -> Icons.Outlined.Image
                    else -> Icons.AutoMirrored.Outlined.InsertDriveFile
                },
                null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (previews && item.isVideo() && local != null) Icon(Icons.Filled.PlayCircle, null, tint = Color.White)
    }
}

/** Spunta verde: la foto è anche sul telefono. Nuvola: solo sul server. */
@Composable
private fun SyncMark(synced: Boolean, modifier: Modifier = Modifier) = Icon(
    if (synced) Icons.Filled.CheckCircle else Icons.Outlined.Cloud,
    if (synced) "Sincronizzata con il telefono" else "Solo sul server",
    modifier.size(20.dp),
    tint = if (synced) Color(0xFF34C759) else MaterialTheme.colorScheme.primary,
)

/** Ultimi elenchi letti, per non ripartire dal vuoto tornando indietro. */
private val listed = HashMap<String, List<ServerItem>>()

@Composable
fun ServerScreen(nav: Nav, start: String) {
    val ctx = LocalContext.current
    val config by Server.config.collectAsState()
    val photos by Library.photos.collectAsState()
    val phone = remember(photos) { photos.orEmpty().associateBy { Server.key(it) } }
    val prefs = remember { ctx.getSharedPreferences("server_vista", Context.MODE_PRIVATE) }
    var grid by remember { mutableStateOf(prefs.getBoolean("griglia", false)) }
    var previews by remember { mutableStateOf(prefs.getBoolean("anteprime", true)) }
    var filter by rememberSaveable { mutableStateOf(0) }
    var path by rememberSaveable { mutableStateOf(start) }
    val cacheKey = "${config.host}|${config.folder}|$path"
    var items by remember(cacheKey) { mutableStateOf(listed[cacheKey]) }
    var error by remember(cacheKey) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    // Sulla rete dati le anteprime si scaricano solo se lo chiedi
    var load by rememberSaveable { mutableStateOf(unmetered(ctx)) }

    LaunchedEffect(cacheKey, attempt) {
        if (!config.ready) return@LaunchedEffect
        error = null
        withContext(Dispatchers.IO) {
            try {
                val read = Server.list(path)
                    .sortedWith(compareBy<ServerItem> { !it.isDir }.thenBy { if (it.isDir) it.name.lowercase() else "" }.thenByDescending { it.modified })
                withContext(Dispatchers.Main) {
                    listed[cacheKey] = read
                    items = read
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Server non raggiungibile"
            }
        }
    }
    fun up() { path = path.substringBeforeLast('/', "") }
    BackHandler(enabled = path != start) { up() }

    fun detail(item: ServerItem) = listOfNotNull(
        Formatter.formatFileSize(ctx, item.size),
        item.modified.takeIf { it > 0 }?.let { DateFormat.format("d MMM yyyy", it).toString() },
    ).joinToString(" · ")

    fun open(item: ServerItem) {
        if (item.isDir) path = item.path
        else if (item.isImage() || item.isVideo()) nav.push(Screen.ServerFile(item))
    }

    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        FileBar("Sul server", { if (path != start) up() else nav.pop() }) {
            IconButton({
                previews = !previews
                prefs.edit().putBoolean("anteprime", previews).apply()
            }) { Icon(if (previews) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff, if (previews) "Nascondi le anteprime" else "Mostra le anteprime") }
            IconButton({
                grid = !grid
                prefs.edit().putBoolean("griglia", grid).apply()
            }) { Icon(if (grid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView, if (grid) "Elenco" else "Griglia") }
            IconButton({ nav.push(Screen.ServerSettings) }) { Icon(Icons.Outlined.Settings, "Server") }
        }
        Crumbs(config.folder.ifEmpty { "Server" }, path) { keep -> path = path.split('/').filter { it.isNotEmpty() }.take(keep).joinToString("/") }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(filter == 0, { filter = 0 }, { Text("Tutti") })
            FilterChip(filter == 1, { filter = 1 }, { Text("Sincronizzati") }, leadingIcon = { SyncMark(true) })
            FilterChip(filter == 2, { filter = 2 }, { Text("Solo server") }, leadingIcon = { SyncMark(false) })
        }
        if (previews && !load) TextButton({ load = true }) { Text("Rete dati: tocca per scaricare le anteprime") }
        val list = items?.filter { it.isDir || filter == 0 || (Server.key(it) in phone) == (filter == 1) }
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            when {
                !config.ready -> Button({ nav.push(Screen.ServerSettings) }) { Text("Imposta il server") }
                error != null -> Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error.orEmpty())
                    Button({ attempt++ }) { Text("Riprova") }
                }
                list == null -> CircularProgressIndicator()
                list.isEmpty() -> Text(if (items.isNullOrEmpty()) "Cartella vuota" else "Nessun file con questo filtro")
                grid -> LazyVerticalGrid(
                    GridCells.Fixed(3),
                    Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(8.dp),
                ) {
                    items(list, key = { it.path }) { item ->
                        val local = phone[Server.key(item)]
                        Column(Modifier.clickable { open(item) }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.fillMaxWidth().aspectRatio(1f), Alignment.Center) {
                                if (item.isDir) Icon(Icons.Filled.Folder, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                                else {
                                    Preview(item, local, previews, load)
                                    SyncMark(local != null, Modifier.align(Alignment.BottomEnd).padding(4.dp).background(MaterialTheme.colorScheme.surface, CircleShape))
                                }
                            }
                            Text(item.name, maxLines = if (item.isDir) 2 else 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                        }
                    }
                }
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    lazyItems(list, key = { it.path }) { item ->
                        val local = phone[Server.key(item)]
                        FileRow(
                            item.name,
                            if (item.isDir) item.modified.takeIf { it > 0 }?.let { DateFormat.format("d MMM yyyy", it).toString() } else detail(item),
                            leading = { if (item.isDir) FolderIcon() else Preview(item, local, previews, load) },
                            trailing = { if (!item.isDir) SyncMark(local != null, Modifier.padding(end = 8.dp)) },
                        ) { open(item) }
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
