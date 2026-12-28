package com.marco90.mlfoto.data

import com.marco90.mlfoto.backup.Backup
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlin.coroutines.cancellation.CancellationException
import android.content.Context
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Le parole scritte nelle foto e le cose che si vedono, riconosciute sul telefono (ML Kit) e tenute solo lì. */
object Texts {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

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

    /**
     * Con un server impostato l'analisi la fa lui e qui si scaricano solo i risultati;
     * senza server si fa sul telefono. true = conviene richiedere tra poco.
     */
    suspend fun update(photos: List<Photo>): Boolean {
        if (!Server.config.value.ready) {
            _problem.value = ""
            index(photos)
            return false
        }
        synchronized(this) { job?.cancel() }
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
    }

    private val file get() = File(app.filesDir, "testi.txt")
    private val thingsFile get() = File(app.filesDir, "cose.txt")

    private fun read(file: File): HashMap<String, String> {
        val map = HashMap<String, String>()
        try {
            if (file.exists()) file.forEachLine { map[it.substringBefore('\t')] = it.substringAfter('\t', "") }
        } catch (_: Exception) {
        }
        return map
    }

    private suspend fun <T> Task<T>.result(): T = suspendCancellableCoroutine { c ->
        addOnSuccessListener { c.resume(it) }
        addOnFailureListener { c.resumeWithException(it) }
    }

    /** Guarda le foto non ancora viste, dalla più recente; riprende da dove era rimasto. */
    @Synchronized
    private fun index(photos: List<Photo>) {
        if (job?.isActive == true) return
        job = scope.launch {
            val words = read(file)
            val seen = read(thingsFile)
            _texts.value = HashMap(words)
            _things.value = HashMap(seen)
            val todo = photos.filter { !it.video && (key(it) !in words || key(it) !in seen) }
            if (todo.isEmpty()) return@launch
            val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val labeler = ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.7f).build())
            try {
                todo.forEachIndexed { i, p ->
                    _left.value = todo.size - i
                    val key = key(p)
                    try {
                        val image = InputImage.fromBitmap(Editing.load(app, p, 1600), 0)
                        if (key !in words) {
                            val clean = reader.process(image).result().text.replace(Regex("\\s+"), " ").trim().lowercase(Locale.ITALY)
                            words[key] = clean
                            file.appendText("$key\t$clean\n")
                        }
                        if (key !in seen) {
                            val found = labeler.process(image).result()
                                .mapNotNull { Labels.italian[it.text.lowercase(Locale.US)] }.joinToString("|")
                            seen[key] = found
                            thingsFile.appendText("$key\t$found\n")
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        Log.w("MLFoto", "Foto ${p.name} non analizzata: ${e.message}")
                    }
                    if (i % 20 == 0) {
                        _texts.value = HashMap(words)
                        _things.value = HashMap(seen)
                    }
                }
            } finally {
                _texts.value = HashMap(words)
                _things.value = HashMap(seen)
                _left.value = 0
                reader.close()
                labeler.close()
            }
        }
    }
}
