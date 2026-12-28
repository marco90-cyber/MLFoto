package com.marco90.mlfoto.data

import android.content.Context
import android.util.Log
import com.marco90.mlfoto.backup.Finder
import com.marco90.mlfoto.backup.Tailscale
import com.marco90.mlfoto.backup.unmetered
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

/** Password sbagliata: inutile riprovare. */
class LoginException(message: String) : IOException(message)

/**
 * Collegamento diretto (FTP) al server del backup: sfogliare è in sola lettura, il backup aggiunge file.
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
            .putString("password", c.password).putString("tailscale", c.tailscale).putString("folder", c.folder)
            .remove("name").remove("total").remove("free").apply()
        checking?.cancel()
        _config.value = c
        _copied.value = emptySet()
        _status.value = ""
        copiedFile.delete()
        lastCheck = 0
        scope.launch { disconnect() }
    }

    fun key(p: Photo) = "${p.name}|${p.size}"
    fun key(i: ServerItem) = "${i.name}|${i.size}"

    // ---------- Collegamento ----------

    private val prefs get() = app.getSharedPreferences("server", Context.MODE_PRIVATE)

    /** [mlOnly]: la password va solo a un server MLFileManager. */
    private fun open(c: ServerConfig, host: String, timeout: Int, mlOnly: Boolean = false): FTPClient {
        val f = FTPClient()
        f.controlEncoding = "UTF-8"
        f.connectTimeout = timeout
        f.defaultTimeout = timeout
        f.setDataTimeout(Duration.ofSeconds(30))
        try {
            f.connect(host, c.port)
            if (!FTPReply.isPositiveCompletion(f.replyCode)) throw IOException("Il server ha rifiutato la connessione")
            val hello = f.replyString.trim()
            if (mlOnly && !hello.startsWith("220 MLFileManager")) throw IOException("All'indirizzo salvato risponde un altro apparecchio")
            f.soTimeout = 30000
            f.sendCommand("OPTS UTF8 ON")
            if (!f.login(c.user.ifBlank { "anonymous" }, c.password)) throw LoginException("Nome utente o password errati")
            f.enterLocalPassiveMode()
            f.setFileType(FTP.BINARY_FILE_TYPE)
            // Nome del server (per ritrovarlo se cambia indirizzo) e suo indirizzo Tailscale
            if (hello.startsWith("220 MLFileManager")) {
                val name = hello.substringAfter('|', "").trim()
                if (name.isNotEmpty()) prefs.edit().putString("name", name).apply()
                if (Tailscale.isTailscaleIp(host)) remember(name, host)
                else if (f.sendCommand("SITE", "TAILSCALE") == 200) {
                    val ip = f.replyString.trim().substringAfter(' ').trim()
                    if (Tailscale.isTailscaleIp(ip)) {
                        remember(name, ip)
                        if (_config.value.tailscale.isBlank() && ip != c.host) update(_config.value.copy(tailscale = ip))
                    }
                }
            }
        } catch (e: IOException) {
            try { f.disconnect() } catch (_: Exception) { }
            throw e
        }
        return f
    }

    // ---------- Server già visti con Tailscale (restano anche se si cambia server) ----------

    private val knownPrefs get() = app.getSharedPreferences("server_noti", Context.MODE_PRIVATE)

    /** Coppie (nome, indirizzo Tailscale). */
    fun known(): List<Pair<String, String>> = knownPrefs.all.mapNotNull { (ip, name) -> (name as? String)?.let { it to ip } }

    fun remember(name: String, ip: String) {
        val edit = knownPrefs.edit()
        // Un dispositivo ha un solo indirizzo Tailscale
        if (name.isNotEmpty()) known().filter { it.first == name && it.second != ip }.forEach { edit.remove(it.second) }
        edit.putString(ip, name).apply()
    }

    fun forget() {
        save(ServerConfig(folder = _config.value.folder))
    }

    /** Il nome che il server salvato ha detto l'ultima volta. */
    fun name(): String? = prefs.getString("name", null)

    /** Prova il collegamento: null se funziona, altrimenti il motivo. Bloccante. */
    fun test(): String? = try {
        dial().disconnect()
        null
    } catch (e: Exception) {
        e.message ?: "Server non raggiungibile"
    }

    /** Salva un indirizzo imparato, senza dimenticare cosa c'è sul server. */
    private fun update(c: ServerConfig) {
        prefs.edit().putString("host", c.host).putString("tailscale", c.tailscale).apply()
        _config.value = c
    }

    /**
     * Una nuova connessione: indirizzo di casa, poi (con [search]) ricerca del server in rete, poi Tailscale.
     */
    fun dial(search: Boolean = false): FTPClient {
        val c = _config.value
        if (!c.ready) throw IOException("Il server non è impostato")
        val away = c.tailscale.isNotBlank()
        if (Tailscale.isTailscaleIp(c.host.trim())) Tailscale.connectAndWait(app)
        val local = try {
            return open(c, c.host.trim(), if (away) 3000 else 8000, mlOnly = away)
        } catch (e: LoginException) {
            if (!away) throw e
            e
        } catch (e: IOException) {
            e
        }
        val name = prefs.getString("name", null)
        if (search && name != null && unmetered(app)) {
            val host = Finder.find(app, name, c.port)
            if (host != null && host != c.host) try {
                return open(c, host, 5000, mlOnly = true).also { update(_config.value.copy(host = host)) }
            } catch (e: LoginException) {
                throw e
            } catch (_: IOException) {
            }
        }
        if (!away) throw IOException("Il server non risponde: ${local.message}")
        Tailscale.connectAndWait(app)
        return try {
            open(_config.value, c.tailscale.trim(), 10_000)
        } catch (e: LoginException) {
            throw e
        } catch (e: IOException) {
            throw IOException("Il server non risponde, né in casa né con Tailscale: ${e.message}")
        }
    }

    /** Le cartelle dentro [path], partendo dalla cartella principale del server. */
    fun folders(path: String): List<String> = use { f ->
        val files = f.listFiles("/$path")
        if (f.replyCode >= 400) throw IOException("Cartella non trovata sul server")
        files.filterNotNull().filter { it.isDirectory && !it.name.startsWith(".") }.map { it.name }.sortedBy { it.lowercase() }
    }

    fun makeFolder(path: String) = use { f ->
        if (!f.makeDirectory("/$path")) throw IOException("Il server non permette di creare la cartella")
    }

    /** Spazio (totale, libero) dell'ultima lettura, se il server lo comunica. */
    fun lastSpace(): Pair<Long, Long>? {
        val total = prefs.getLong("total", 0)
        return if (total > 0) total to prefs.getLong("free", 0) else null
    }

    /** Chiede al server lo spazio della memoria del backup (serve MLFileManager aggiornato). */
    fun space(folder: String): Pair<Long, Long>? = use { f ->
        if (f.sendCommand("SITE", "SPACE /$folder") != 200) return@use null
        val n = f.replyString.trim().split(' ').mapNotNull { it.toLongOrNull() }.takeLast(2)
        if (n.size < 2 || n[0] <= 0) return@use null
        prefs.edit().putLong("total", n[0]).putLong("free", n[1]).apply()
        n[0] to n[1]
    }

    /** Il nome della cartella della microSD del server. Bloccante. */
    fun sdCard(): String = use { f ->
        val code = f.sendCommand("SITE", "SDCARD")
        val name = f.replyString.trim().substringAfter(' ', "").trim()
        when {
            code == 200 && name.isNotEmpty() -> name
            code == 550 -> throw IOException("Il server non ha una microSD")
            else -> throw IOException("Aggiorna MlServer sul server")
        }
    }

    /** La cartella sfogliata e controllata segue quella del backup. */
    fun follow(backupFolder: String) {
        // "Backup/…" nella memoria principale oppure "<scheda SD>/Backup/…"
        val parts = backupFolder.split('/')
        val at = parts.indexOf("Backup")
        val root = if (at == 0 || at == 1) parts.take(at + 1).joinToString("/") else backupFolder
        val c = _config.value
        if (root == c.folder) return
        checking?.cancel()
        prefs.edit().putString("folder", root).apply()
        _config.value = c.copy(folder = root)
        _copied.value = emptySet()
        copiedFile.delete()
        lastCheck = 0
        check()
    }

    /** Questi file sono stati trovati sul server. */
    @Synchronized
    fun markCopied(keys: List<String>) {
        val new = keys.filter { it !in _copied.value }
        if (new.isEmpty()) return
        _copied.value = _copied.value + new
        try { copiedFile.appendText(new.joinToString("") { "\n$it" }) } catch (_: Exception) { }
    }

    /** Questi file non ci sono più. */
    @Synchronized
    fun unmark(keys: List<String>) {
        _copied.value = _copied.value - keys.toSet()
        try { copiedFile.writeText(_copied.value.joinToString("\n")) } catch (_: Exception) { }
    }

    /** Il backup ha appena copiato questo file. */
    @Synchronized
    fun markCopied(key: String) {
        if (key in _copied.value) return
        _copied.value = _copied.value + key
        try { copiedFile.appendText("\n$key") } catch (_: Exception) { }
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
        val fresh = dial()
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

    /**
     * Chiede al server di analizzare le foto di [folder] e scarica in [into] quello che ha già visto.
     * Restituisce quante foto mancano, o null se il server non lo sa fare. Bloccante.
     */
    fun analysis(folder: String, into: File): Int? = use { f ->
        val path = "/" + folder.trim('/')
        if (f.sendCommand("SITE", "INDEX $path") != 200) return@use null
        val left = f.replyString.trim().substringAfter(' ').trim().toIntOrNull() ?: 0
        val part = File(into.path + ".part")
        val ok = FileOutputStream(part).use { f.retrieveFile("${path.trimEnd('/')}/.mlindex.txt", it) }
        if (!ok || !part.renameTo(into)) part.delete()
        left
    }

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
