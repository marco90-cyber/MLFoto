package com.marco90.mlfoto.data

import com.marco90.mlfoto.backup.Backup
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Le parole scritte nelle foto e le cose che si vedono: le riconosce il server, qui arrivano solo i risultati. */
object Texts {
    private lateinit var app: Context
    private val _texts = MutableStateFlow<Map<String, String>>(emptyMap())
    val texts: StateFlow<Map<String, String>> = _texts

    /** Le cose riconosciute in ogni foto, in italiano, separate da "|". */
    private val _things = MutableStateFlow<Map<String, String>>(emptyMap())
    val things: StateFlow<Map<String, String>> = _things

    /** Quante foto restano da guardare; 0 = finito. */
    private val _left = MutableStateFlow(0)
    val left: StateFlow<Int> = _left

    /** Avviso sull'analisi fatta dal server ("" = tutto bene). */
    private val _problem = MutableStateFlow("")
    val problem: StateFlow<String> = _problem

    private val serverFile get() = File(app.filesDir, "indice_server.txt")

    /** Scarica dal server i risultati dell'analisi. true = conviene richiedere tra poco. */
    suspend fun update(): Boolean {
        if (!Server.config.value.ready) {
            _texts.value = emptyMap()
            _things.value = emptyMap()
            _left.value = 0
            _problem.value = ""
            return false
        }
        return withContext(Dispatchers.IO) {
            showServer()
            try {
                val left = Server.analysis(Backup.config.value.folder, serverFile)
                if (left == null) {
                    _problem.value = "Per la ricerca aggiorna MLFileManager sul server"
                    _left.value = 0
                    false
                } else {
                    _problem.value = ""
                    _left.value = left
                    showServer()
                    left > 0
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _problem.value = "Server non raggiungibile: cerco tra i risultati già scaricati"
                _left.value = 0
                false
            }
        }
    }

    private fun showServer() {
        val words = HashMap<String, String>()
        val seen = HashMap<String, String>()
        try {
            if (serverFile.exists()) serverFile.forEachLine {
                val parts = it.split('\t')
                if (parts.size >= 2) {
                    seen[parts[0]] = parts[1]
                    words[parts[0]] = parts.getOrElse(2) { "" }
                }
            }
        } catch (_: Exception) {
        }
        _texts.value = words
        _things.value = seen
    }

    fun key(p: Photo) = "${p.name}|${p.size}"

    fun init(ctx: Context) {
        app = ctx.applicationContext
        // Risultati della vecchia analisi sul telefono: non servono più
        listOf("testi.txt", "cose.txt").forEach { File(app.filesDir, it).delete() }
    }
}
