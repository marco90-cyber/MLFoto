package com.marco90.mlfoto.data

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

/** Le parole scritte dentro le foto, lette sul telefono (ML Kit) e tenute solo lì. */
object Texts {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val _texts = MutableStateFlow<Map<String, String>>(emptyMap())
    val texts: StateFlow<Map<String, String>> = _texts

    /** Quante foto restano da leggere; 0 = finito. */
    private val _left = MutableStateFlow(0)
    val left: StateFlow<Int> = _left

    fun key(p: Photo) = "${p.name}|${p.size}"

    fun init(ctx: Context) {
        app = ctx.applicationContext
    }

    private val file get() = File(app.filesDir, "testi.txt")

    /** Legge le foto non ancora lette, dalla più recente; riprende da dove era rimasto. */
    @Synchronized
    fun index(photos: List<Photo>) {
        if (job?.isActive == true) return
        job = scope.launch {
            val done = HashMap<String, String>()
            try {
                if (file.exists()) file.forEachLine { done[it.substringBefore('\t')] = it.substringAfter('\t', "") }
            } catch (_: Exception) {
            }
            _texts.value = HashMap(done)
            val todo = photos.filter { !it.video && key(it) !in done }
            if (todo.isEmpty()) return@launch
            val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                todo.forEachIndexed { i, p ->
                    _left.value = todo.size - i
                    val text = try {
                        val image = InputImage.fromBitmap(Editing.load(app, p, 1600), 0)
                        suspendCancellableCoroutine<String> { c ->
                            reader.process(image)
                                .addOnSuccessListener { c.resume(it.text) }
                                .addOnFailureListener { c.resumeWithException(it) }
                        }
                    } catch (e: Throwable) {
                        Log.w("MLFoto", "Testo di ${p.name} non letto: ${e.message}")
                        return@forEachIndexed
                    }
                    val clean = text.replace(Regex("\\s+"), " ").trim().lowercase(Locale.ITALY)
                    done[key(p)] = clean
                    file.appendText(key(p) + "\t" + clean + "\n")
                    if (i % 20 == 0) _texts.value = HashMap(done)
                }
            } finally {
                _texts.value = HashMap(done)
                _left.value = 0
                reader.close()
            }
        }
    }
}
