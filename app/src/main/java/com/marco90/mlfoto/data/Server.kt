package com.marco90.mlfoto.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.time.Duration

data class ServerConfig(
    val host: String = "",
    val port: Int = 6235,
    val user: String = "mlapps",
    val password: String = "",
    /** Secondo indirizzo per quando si è fuori casa (Tailscale). */
    val tailscale: String = "",
    /** Cartella del backup sul server. */
    val folder: String = "Backup",
) {
    val ready get() = host.isNotBlank()
}

data class ServerItem(val name: String, val path: String, val isDir: Boolean, val size: Long, val modified: Long)

/**
 * Collegamento diretto (FTP) al server del backup, in sola lettura.
 * Le funzioni che usano la rete sono bloccanti: vanno chiamate fuori dal thread principale.
 */
object Server {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _config = MutableStateFlow(ServerConfig())
    val config: StateFlow<ServerConfig> = _config

    private val _copied = MutableStateFlow<Set<String>>(emptySet())
    /** Quello che c'è sul server, come "nome|misura". */
    val copied: StateFlow<Set<String>> = _copied

    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status

    private var client: FTPClient? = null
    private var checking: Job? = null
    private var lastCheck = 0L

    private val copiedFile get() = File(app.filesDir, "sul_server.txt")

    fun init(ctx: Context) {
        app = ctx.applicationContext
        val p = app.getSharedPreferences("server", Context.MODE_PRIVATE)
        _config.value = ServerConfig(
            p.getString("host", "") ?: "", p.getInt("port", 6235), p.getString("user", "mlapps") ?: "",
            p.getString("password", "") ?: "", p.getString("tailscale", "") ?: "", p.getString("folder", "Backup") ?: "",
        )
        try {
            _copied.value = copiedFile.readLines().toHashSet()
        } catch (_: Exception) {
        }
    }

    fun save(c: ServerConfig) {
        app.getSharedPreferences("server", Context.MODE_PRIVATE).edit()
            .putString("host", c.host).putInt("port", c.port).putString("user", c.user)
            .putString("password", c.password).putString("tailscale", c.tailscale).putString("folder", c.folder).apply()
        checking?.cancel()
        _config.value = c
        _copied.value = emptySet()
        _status.value = ""
        copiedFile.delete()
        lastCheck = 0
        scope.launch { disconnect() }
    }

    fun key(p: Photo) = "${p.name}|${p.size}"

    // ---------- Collegamento ----------

    private fun open(c: ServerConfig, host: String, timeout: Int): FTPClient {
        val f = FTPClient()
        f.controlEncoding = "UTF-8"
        f.connectTimeout = timeout
        f.defaultTimeout = timeout
        f.setDataTimeout(Duration.ofSeconds(30))
        try {
            f.connect(host, c.port)
            if (!FTPReply.isPositiveCompletion(f.replyCode)) throw IOException("Il server ha rifiutato la connessione")
            f.soTimeout = 30000
            f.sendCommand("OPTS UTF8 ON")
            if (!f.login(c.user.ifBlank { "anonymous" }, c.password)) throw IOException("Nome utente o password errati")
            f.enterLocalPassiveMode()
            f.setFileType(FTP.BINARY_FILE_TYPE)
        } catch (e: IOException) {
            try { f.disconnect() } catch (_: Exception) { }
            throw e
        }
        return f
    }

    private fun connect(): FTPClient {
        val c = _config.value
        if (!c.ready) throw IOException("Il server non è impostato")
        return try {
            open(c, c.host.trim(), if (c.tailscale.isBlank()) 8000 else 3000)
        } catch (e: IOException) {
            if (c.tailscale.isBlank()) throw IOException("Il server non risponde: ${e.message}")
            try {
                open(c, c.tailscale.trim(), 10_000)
            } catch (e2: IOException) {
                throw IOException("Il server non risponde, né in casa né con Tailscale: ${e2.message}")
            }
        }
    }

    @Synchronized
    private fun disconnect() {
        try { client?.disconnect() } catch (_: Exception) { }
        client = null
    }

    /** Una sola connessione, riusata; se è caduta si riapre. */
    @Synchronized
    private fun <T> use(block: (FTPClient) -> T): T {
        val old = client?.takeIf { it.isConnected && try { it.sendNoOp() } catch (_: Exception) { false } }
        if (old != null) try {
            return block(old)
        } catch (_: IOException) {
        }
        disconnect()
        val fresh = connect()
        client = fresh
        return try {
            block(fresh)
        } catch (e: IOException) {
            disconnect()
            throw e
        }
    }

    private fun remote(path: String) =
        "/" + listOf(_config.value.folder.trim('/'), path.trim('/')).filter { it.isNotEmpty() }.joinToString("/")

    /** Il contenuto di una cartella del backup ([path] relativo alla cartella del backup). */
    fun list(path: String): List<ServerItem> = use { f ->
        val files = f.listFiles(remote(path))
        if (f.replyCode >= 400) throw IOException("Cartella non trovata sul server")
        files.filterNotNull().filter { !it.name.startsWith(".") }.map {
            ServerItem(
                it.name, if (path.isEmpty()) it.name else "$path/${it.name}", it.isDirectory,
                if (it.isDirectory) 0 else it.size, it.timestamp?.timeInMillis ?: 0,
            )
        }.sortedWith(compareBy<ServerItem> { !it.isDir }.thenByDescending { it.modified })
    }

    /** Scarica un file nella cache (al massimo circa 300 MB, poi si tolgono i più vecchi). */
    @Synchronized
    fun download(item: ServerItem): File {
        val dir = File(app.cacheDir, "server").apply { mkdirs() }
        val c = _config.value
        val key = Integer.toHexString("${c.host}|${c.folder}|${item.path}|${item.size}".hashCode())
        val file = File(dir, "$key.${item.name.substringAfterLast('.', "bin")}")
        if (file.isFile && file.length() == item.size) return file
        var total = 0L
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.forEach {
            total += it.length()
            if (total > 300L * 1024 * 1024) it.delete()
        }
        val part = File(dir, "$key.part")
        try {
            use { f ->
                FileOutputStream(part).use { os ->
                    if (!f.retrieveFile(remote(item.path), os)) throw IOException("Impossibile scaricare il file")
                }
            }
            if (part.length() != item.size) throw IOException("Download incompleto")
            if (!part.renameTo(file)) throw IOException("Impossibile salvare il file")
        } finally {
            part.delete()
        }
        return file
    }

    /** Legge tutte le cartelle del backup per sapere quali foto ci sono già. */
    fun check(force: Boolean = false) {
        if (!_config.value.ready || checking?.isActive == true) return
        if (!force && System.currentTimeMillis() - lastCheck < 10 * 60_000) return
        lastCheck = System.currentTimeMillis()
        checking = scope.launch {
            _status.value = "Controllo il server…"
            try {
                val found = HashSet<String>()
                val queue = ArrayDeque(listOf(""))
                var folders = 0
                while (queue.isNotEmpty() && folders < 2000) {
                    ensureActive()
                    folders++
                    list(queue.removeFirst()).forEach {
                        if (it.isDir) queue.add(it.path) else found += "${it.name}|${it.size}"
                    }
                }
                ensureActive()
                _copied.value = found
                copiedFile.writeText(found.joinToString("\n"))
                _status.value = "${found.size} file sul server"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("MLFoto", "Controllo del server non riuscito", e)
                lastCheck = 0
                _status.value = e.message ?: "Server non raggiungibile"
            }
        }
    }
}
