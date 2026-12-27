package com.marco90.mlfoto.backup

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.marco90.mlfoto.data.Photo
import com.marco90.mlfoto.data.Server
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * "Cancella anche sul server": solo quando elimini per sempre da MLFoto.
 * Se il server non risponde la richiesta resta in coda e si ritenta più tardi.
 */
object RemoteDelete {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Una riga della coda: cartella del backup, cartella della foto, nome, misura. */
    private data class Entry(val root: String, val dir: String, val name: String, val size: Long) {
        fun line() = listOf(root, dir, name, size.toString()).joinToString("\t")
    }

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled

    private val _waiting = MutableStateFlow(0)
    /** Quanti file aspettano il server. */
    val waiting: StateFlow<Int> = _waiting

    private val prefs get() = app.getSharedPreferences("cancella", Context.MODE_PRIVATE)
    private val queue get() = File(app.filesDir, "da_cancellare.txt")

    fun init(ctx: Context) {
        app = ctx.applicationContext
        _enabled.value = prefs.getBoolean("attivo", false)
        _waiting.value = read().size
    }

    @Synchronized
    fun set(on: Boolean) {
        _enabled.value = on
        prefs.edit().putBoolean("attivo", on).apply()
        // Spegnendo si annulla anche ciò che era in attesa
        if (!on) write(emptyList())
    }

    @Synchronized
    private fun read(): List<Entry> = try {
        queue.readLines().mapNotNull { line ->
            val p = line.split('\t')
            p.getOrNull(3)?.toLongOrNull()?.let { Entry(p[0], p[1], p[2], it) }
        }
    } catch (_: Exception) {
        emptyList()
    }

    @Synchronized
    private fun write(list: List<Entry>) {
        try {
            queue.writeText(list.joinToString("\n") { it.line() })
        } catch (_: Exception) {
        }
        _waiting.value = list.size
    }

    @Synchronized
    private fun add(list: List<Entry>) = write((read() + list).distinct())

    @Synchronized
    private fun remove(list: Set<Entry>) = write(read().filterNot { it in list })

    /** Chiamata dopo che il telefono ha eliminato per sempre queste foto. */
    fun deleted(photos: List<Photo>) {
        if (!_enabled.value || !Server.config.value.ready) return
        val root = Backup.config.value.folder.trim('/')
        add(photos.filter { it.size > 0 }.map {
            // Nel cestino di Android il file può avere il prefisso ".trashed-numero-"
            Entry(root, it.path.trim('/'), it.name.replace(Regex("^\\.trashed-\\d+-"), ""), it.size)
        })
        Backup.forget(photos)
        scope.launch {
            val done = flush()
            val left = _waiting.value
            val text = when {
                left > 0 -> "Il server non risponde: cancellerò $left file più tardi"
                done == 1 -> "Cancellato anche dal server"
                done > 1 -> "Cancellati $done file anche dal server"
                else -> null
            }
            if (text != null) Handler(Looper.getMainLooper()).post { Toast.makeText(app, text, Toast.LENGTH_SHORT).show() }
        }
    }

    fun retry() {
        if (_waiting.value > 0) scope.launch { flush() }
    }

    /** Cancella quello che è in coda; restituisce quanti file ha tolto. Bloccante. */
    private fun flushLocked(): Int {
        val root = Backup.config.value.folder.trim('/')
        // Solo nella cartella di backup scelta adesso
        val mine = read().filter { it.root == root }
        if (!_enabled.value || mine.isEmpty() || !Server.config.value.ready) return 0
        var removed = 0
        val handled = HashSet<Entry>()
        try {
            val f = Server.dial(search = true)
            try {
                for (e in mine) {
                    val dir = "/" + listOf(e.root, e.dir).filter { it.isNotEmpty() }.joinToString("/")
                    val dot = e.name.lastIndexOf('.').takeIf { it > 0 } ?: e.name.length
                    // Stesso nome (anche "nome (1)") e stessa misura: nient'altro viene toccato
                    val copy = Regex(Regex.escape(e.name.substring(0, dot)) + "( \\(\\d+\\))?" + Regex.escape(e.name.substring(dot)))
                    val same = f.listFiles(dir).filterNotNull().filter { it.isFile && it.size == e.size && copy.matches(it.name) }
                    var ok = true
                    same.forEach { if (f.deleteFile("$dir/${it.name}")) removed++ else ok = false }
                    // Se il server rifiuta (sola lettura) resta in coda
                    if (ok) handled += e
                }
            } finally {
                try { f.disconnect() } catch (_: Exception) { }
            }
        } catch (ex: Exception) {
            Log.w("MLFoto", "Cancellazione sul server rimandata: ${ex.message}")
        }
        remove(handled)
        return removed
    }

    private val sending = Any()

    fun flush(): Int = synchronized(sending) { flushLocked() }
}
