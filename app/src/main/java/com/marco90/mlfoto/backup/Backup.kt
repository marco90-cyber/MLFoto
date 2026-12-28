package com.marco90.mlfoto.backup

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.text.format.Formatter
import android.util.Log
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.LoginException
import com.marco90.mlfoto.data.Photo
import com.marco90.mlfoto.data.Server
import com.marco90.mlfoto.ui.canRead
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.apache.commons.net.ftp.FTPClient
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.coroutines.coroutineContext

/** Cosa fare sulla rete dati. */
object Mobile {
    const val PHOTOS = "photos"   // foto sì, video solo con il Wi-Fi
    const val ALL = "all"
    const val NONE = "none"
}

data class BackupConfig(
    val auto: Boolean = false,
    /** Cartella sul server: la stessa usata da MLFileManager, così non nascono doppioni. */
    val folder: String = "",
    val photos: Boolean = true,
    val videos: Boolean = true,
    /** Altri album scelti (percorso come "Pictures/WhatsApp/"). */
    val albums: Set<String> = emptySet(),
    /** Cartelle della fotocamera a cui è stata tolta la spunta. */
    val excluded: Set<String> = emptySet(),
    val mobile: String = Mobile.PHOTOS,
    val alerts: String = Alerts.EACH,
    val lastRun: Long = 0,
    val lastResult: String = "",
    /** Nome della cartella della microSD del server, se si usa quella. */
    val sd: String = "",
)

object Upload {
    const val WAITING = 0
    const val DONE = 1
    const val FAILED = 2
    const val WIFI = 3
}

/** Un file della coda dell'ultimo backup. */
data class QueueItem(val name: String, val size: Long, val state: Int = Upload.WAITING, val error: String = "")

data class Progress(val name: String, val files: Int, val totalFiles: Int, val bytes: Long, val totalBytes: Long) {
    val percent get() = if (totalBytes > 0) (bytes * 100 / totalBytes).toInt().coerceIn(0, 100) else 0
}

/**
 * Backup a senso unico, telefono -> server. Non cancella e non sovrascrive nulla
 * (la cancellazione facoltativa sta in RemoteDelete).
 */
object Backup {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var again = false
    private var waiters = ArrayList<() -> Unit>()

    private val _config = MutableStateFlow(BackupConfig())
    val config: StateFlow<BackupConfig> = _config

    /** null quando non si sta copiando nulla. */
    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress

    /** I file dell'ultimo giro (si svuota chiudendo l'app). */
    private val _queue = MutableStateFlow(emptyList<QueueItem>())
    val queue: StateFlow<List<QueueItem>> = _queue

    private fun mark(i: Int, state: Int, error: String = "") {
        val list = _queue.value.toMutableList()
        if (i in list.indices) list[i] = list[i].copy(state = state, error = error)
        _queue.value = list
    }

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running

    /** true mentre si guarda cosa c'è già sul server. */
    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking

    private val prefs get() = app.getSharedPreferences("backup", Context.MODE_PRIVATE)

    fun init(ctx: Context) {
        app = ctx.applicationContext
        val name = (Settings.Global.getString(app.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() }
            ?: "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}")
            .replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().ifEmpty { "Telefono" }
        val p = prefs
        // Ora l'avviso arriva a ogni backup, anche per chi aveva quello unico giornaliero
        if (!p.getBoolean("alerts_each", false)) {
            val edit = p.edit().putBoolean("alerts_each", true)
            if (p.getString("alerts", null) == Alerts.DAILY) edit.putString("alerts", Alerts.EACH)
            edit.apply()
        }
        _config.value = BackupConfig(
            p.getBoolean("auto", false), p.getString("folder", null) ?: "Backup/$name",
            p.getBoolean("photos", true), p.getBoolean("videos", true),
            p.getStringSet("albums", null)?.toSet().orEmpty(),
            p.getStringSet("excluded", null)?.toSet().orEmpty(),
            p.getString("mobile", null) ?: Mobile.PHOTOS, p.getString("alerts", null) ?: Alerts.EACH,
            p.getLong("lastRun", 0), p.getString("lastResult", "") ?: "", p.getString("sd", "") ?: "",
        )
    }

    @Synchronized
    fun update(change: (BackupConfig) -> BackupConfig) {
        val c = change(_config.value)
        _config.value = c
        prefs.edit()
            .putBoolean("auto", c.auto).putString("folder", c.folder).putBoolean("photos", c.photos)
            .putBoolean("videos", c.videos).putStringSet("albums", c.albums).putStringSet("excluded", c.excluded).putString("mobile", c.mobile)
            .putString("alerts", c.alerts).putLong("lastRun", c.lastRun).putString("lastResult", c.lastResult).putString("sd", c.sd)
            .apply()
    }

    /** Avvia un backup; se ce n'è già uno, ne fa un altro giro alla fine. */
    @Synchronized
    fun start(manual: Boolean, done: (() -> Unit)? = null) {
        done?.let { waiters += it }
        if (job?.isActive == true) {
            again = true
            return
        }
        _running.value = true
        job = scope.launch {
            try {
                var first = true
                do {
                    synchronized(this@Backup) { again = false }
                    run(manual && first)
                    first = false
                } while (synchronized(this@Backup) { again })
            } finally {
                finished()
            }
        }
    }

    @Synchronized
    fun cancel() {
        job?.cancel()
    }

    @Synchronized
    private fun finished() {
        _progress.value = null
        _checking.value = false
        _running.value = false
        job = null
        val w = waiters
        waiters = ArrayList()
        w.forEach { it() }
    }

    // ---------- Diario dei file già copiati (uno per server e cartella) ----------

    private fun journal(): File {
        val s = Server.config.value
        val id = "${s.host}:${s.port}|${s.user}|${_config.value.folder}"
        return File(File(app.filesDir, "backup").apply { mkdirs() }, Integer.toHexString(id.hashCode()) + ".log")
    }

    /** Dimentica cosa è già stato copiato: il prossimo backup ricontrolla tutto. */
    fun forgetCopied() {
        File(app.filesDir, "backup").listFiles()?.forEach { it.delete() }
    }

    /** Foto eliminate per sempre: si tolgono dal diario e dall'elenco delle copiate. */
    fun forget(photos: List<Photo>) {
        val gone = photos.mapTo(HashSet()) { relative(it) + "|" + it.size }
        val journal = journal()
        try {
            if (journal.exists()) journal.writeText(
                journal.readLines().filterNot { it.substringBeforeLast('|') in gone }.joinToString("") { it + "\n" }
            )
        } catch (_: Exception) {
        }
        Server.unmark(photos.map { Server.key(it) })
    }

    // ---------- Cosa copiare ----------

    private fun relative(p: Photo) = listOf(p.path.trim('/'), p.name).filter { it.isNotEmpty() }.joinToString("/")

    private fun key(p: Photo) = "${relative(p)}|${p.size}|${p.modified}"

    /** true se la cartella viene salvata da sola grazie a "Foto della fotocamera" o "Video". */
    fun automatic(c: BackupConfig, path: String, video: Boolean): Boolean {
        if (path.trim('/').substringAfterLast('/').equals("Screenshots", ignoreCase = true)) return false
        return if (video) c.videos && (path.startsWith("DCIM/") || path.startsWith("Movies/"))
        else c.photos && path.startsWith("DCIM/")
    }

    private fun wanted(c: BackupConfig, p: Photo) =
        p.path in c.albums || (p.path !in c.excluded && automatic(c, p.path, p.video))

    private fun allowedOnMobile(c: BackupConfig, p: Photo) = when (c.mobile) {
        Mobile.ALL -> true
        Mobile.NONE -> false
        else -> !p.video
    }

    private suspend fun run(manual: Boolean) {
        val config = _config.value
        if (!Server.config.value.ready) return
        RemoteDelete.flush()
        if (!app.canRead() || app.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            save("Apri MLFoto e consenti l'accesso a foto e posizione")
            return
        }
        var copied = 0
        var bytes = 0L
        var problem: String? = null
        var present = 0
        var writer: Writer? = null
        val result: String
        try {
            val journal = journal()
            val done = if (journal.exists()) journal.readLines().toHashSet() else HashSet()
            // I file appena toccati potrebbero essere ancora in scrittura
            val limit = System.currentTimeMillis() - 5_000
            var todo = Library.query(trashed = false)
                .filter { it.size > 0 && it.modified <= limit && wanted(config, it) && key(it) !in done }
                .sortedWith(compareBy<Photo> { it.video }.thenByDescending { it.modified })
            var waiting = 0
            // Sincronizzazione: quello che è già sul server si segna come fatto, senza ricopiarlo
            // (dopo una reinstallazione l'app non ricorda più cosa aveva copiato)
            if (todo.isNotEmpty()) {
                _checking.value = true
                BackupService.start(app)
                val there = Writer(config.folder).also { writer = it }.existing(todo)
                if (there.isNotEmpty()) {
                    journal.appendText(there.joinToString("") { key(it) + "\n" })
                    Server.markCopied(there.map { Server.key(it) })
                    present = there.size
                    val skip = there.mapTo(HashSet()) { key(it) }
                    todo = todo.filter { key(it) !in skip }
                }
                _checking.value = false
            }
            _queue.value = emptyList()
            var later = emptyList<Photo>()
            if (!unmetered(app)) {
                later = todo.filter { !allowedOnMobile(config, it) }
                val now = todo.filter { allowedOnMobile(config, it) }
                waiting = todo.size - now.size
                todo = now
            }
            _queue.value = todo.map { QueueItem(it.name, it.size) } + later.map { QueueItem(it.name, it.size, Upload.WIFI) }
            if (todo.isEmpty()) {
                result = when {
                    waiting > 0 -> "$waiting file aspettano il Wi-Fi" + if (present > 0) ", $present già sul server" else ""
                    present > 0 -> "Sincronizzato: $present file erano già sul server"
                    else -> "Tutto già copiato"
                }
                save(result)
                if (waiting == 0) Alerts.ok(app)
                return
            }
            val total = todo.sumOf { it.size }
            var sent = 0L
            _progress.value = Progress("", 0, todo.size, 0, total)
            val out = writer ?: Writer(config.folder).also { writer = it }
            var failed = 0
            var lastError = ""
            var skipped = 0
            for ((i, p) in todo.withIndex()) {
                coroutineContext.ensureActive()
                // Il Wi-Fi può sparire a metà
                if (!unmetered(app) && !allowedOnMobile(config, p)) {
                    waiting++
                    skipped++
                    mark(i, Upload.WIFI)
                    continue
                }
                val before = sent
                _progress.value = Progress(p.name, i, todo.size, before, total)
                try {
                    out.copy(p) { at -> _progress.value = Progress(p.name, i, todo.size, before + at, total) }
                    journal.appendText(key(p) + "\n")
                    Server.markCopied(Server.key(p))
                    mark(i, Upload.DONE)
                    copied++
                    bytes += p.size
                    sent = before + p.size
                    failed = 0
                } catch (e: LoginException) {
                    throw e
                } catch (e: IOException) {
                    Log.w("MLFoto", "Backup di ${p.name}: ${e.message}")
                    lastError = e.message ?: e.javaClass.simpleName
                    mark(i, Upload.FAILED, lastError)
                    // Tre errori di fila: il server non c'è, si riprova più tardi
                    if (++failed >= 3) throw e
                    out.reset()
                    delay(2000)
                }
            }
            val left = todo.size - copied - skipped
            if (copied == 0 && left > 0 && lastError.isNotEmpty()) problem = lastError
            result = "Copiati $copied file (${Formatter.formatFileSize(app, bytes)})" +
                (if (present > 0) ", $present erano già sul server" else "") +
                (if (waiting > 0) ", $waiting aspettano il Wi-Fi" else "") +
                (if (left > 0 && lastError.isNotEmpty()) ", $left non riusciti: $lastError" else "")
        } catch (e: CancellationException) {
            save("Interrotto dopo $copied file, riprende al prossimo giro")
            throw e
        } catch (e: Exception) {
            Log.w("MLFoto", "Backup non riuscito", e)
            val why = e.message ?: e.javaClass.simpleName
            save("Errore dopo $copied file: $why")
            if (!manual) Alerts.failed(app, _config.value.alerts, why)
            return
        } finally {
            _checking.value = false
            writer?.close()
        }
        save(result)
        val failure = problem
        if (failure == null) Alerts.ok(app)
        val alerts = _config.value.alerts
        // Anche per una sola foto, e anche quando il backup lo avvii tu
        if (copied > 0) Alerts.copied(app, alerts, copied)
        if (!manual && failure != null) Alerts.failed(app, alerts, failure)
    }

    private fun save(result: String) = update { it.copy(lastRun = System.currentTimeMillis(), lastResult = result) }

    /** Quanti file scelti mancano ancora sul server. */
    fun pending(photos: List<Photo>, onServer: Set<String>): Int {
        val journal = journal()
        val done = if (journal.exists()) journal.readLines().toHashSet() else HashSet()
        val c = _config.value
        return photos.count { it.size > 0 && wanted(c, it) && key(it) !in done && Server.key(it) !in onServer }
    }

    // ---------- Scrittura sul server ----------

    private class Writer(private val folder: String) {
        private var client: FTPClient? = null
        private val made = HashSet<String>()

        private fun get(): FTPClient = client?.takeIf { it.isConnected } ?: Server.dial(search = true).also { client = it }

        /** Quali di questi file sono già sul server: stesso percorso, nome e misura. */
        suspend fun existing(files: List<Photo>): List<Photo> {
            val c = get()
            val context = coroutineContext
            // Una lettura per cartella, molto più veloce che chiedere file per file
            return files.groupBy { it.path.trim('/') }.flatMap { (dir, list) ->
                context.ensureActive()
                val path = "/" + listOf(folder.trim('/'), dir).filter { it.isNotEmpty() }.joinToString("/")
                val there = c.listFiles(path).filterNotNull().filter { it.isFile }.associate { it.name to it.size }
                list.filter { there[it.name] == it.size }
            }
        }

        suspend fun copy(p: Photo, at: (Long) -> Unit) {
            val c = get()
            val path = "/" + listOf(folder.trim('/'), relative(p)).filter { it.isNotEmpty() }.joinToString("/")
            val dir = path.substringBeforeLast('/').ifEmpty { "/" }
            mkdirs(c, dir)
            // Non si sovrascrive: stesso nome e stessa misura = già copiato, altrimenti "nome (1)"
            val name = path.substringAfterLast('/')
            val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
            var remote = path
            var n = 0
            while (true) {
                val size = size(c, remote)
                if (size < 0) break
                if (size == p.size) return
                n++
                remote = "${dir.trimEnd('/')}/${name.substring(0, dot)} ($n)${name.substring(dot)}"
            }
            // File temporaneo: se cade la linea si continua da dove era arrivato
            val part = "${dir.trimEnd('/')}/.$name.${p.size}-${p.modified / 1000}.mlpart"
            var offset = size(c, part)
            if (offset < 0 || offset > p.size) offset = 0
            at(offset)
            if (offset < p.size) {
                // L'originale, con la posizione dello scatto
                val uri: Uri = MediaStore.setRequireOriginal(p.uri)
                val input = try {
                    app.contentResolver.openInputStream(uri)
                } catch (e: Exception) {
                    throw IOException("Impossibile leggere ${p.name}: ${e.message}")
                } ?: throw IOException("Impossibile leggere ${p.name}")
                input.use {
                    var skip = offset
                    while (skip > 0) {
                        val k = input.skip(skip)
                        if (k <= 0) throw IOException("Impossibile riprendere ${p.name}")
                        skip -= k
                    }
                    c.restartOffset = offset
                    val os = c.storeFileStream(part) ?: throw IOException("Il server non accetta i file (sola lettura o spazio esaurito?)")
                    val context = coroutineContext
                    os.use { out ->
                        val buffer = ByteArray(256 * 1024)
                        var position = offset
                        while (true) {
                            context.ensureActive()
                            val r = input.read(buffer)
                            if (r < 0) break
                            out.write(buffer, 0, r)
                            position += r
                            at(position)
                        }
                    }
                    if (!c.completePendingCommand()) throw IOException("Invio di ${p.name} non completato")
                }
            }
            val arrived = size(c, part)
            if (arrived >= 0 && arrived != p.size) throw IOException("Invio di ${p.name} incompleto")
            if (!c.rename(part, remote)) throw IOException("Impossibile salvare ${p.name}")
            // Mantiene la data della foto (se il server lo permette)
            try {
                val stamp = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
                c.setModificationTime(remote, stamp.format(Date(p.modified)))
            } catch (_: Exception) {
            }
        }

        private fun size(c: FTPClient, path: String): Long {
            val code = c.sendCommand("SIZE", path)
            return if (code == 213) c.replyString.trim().substringAfter(' ').trim().toLongOrNull() ?: -1L else -1L
        }

        private fun mkdirs(c: FTPClient, dir: String) {
            var path = ""
            dir.split('/').filter { it.isNotEmpty() }.forEach {
                path += "/$it"
                if (made.add(path)) c.makeDirectory(path) // se esiste già il server risponde di no: va bene
            }
        }

        fun reset() {
            val c = client ?: return
            client = null
            made.clear()
            try { c.disconnect() } catch (_: Exception) { }
        }

        fun close() {
            client?.let {
                try {
                    it.logout()
                    it.disconnect()
                } catch (_: Exception) {
                }
            }
            client = null
        }
    }
}
