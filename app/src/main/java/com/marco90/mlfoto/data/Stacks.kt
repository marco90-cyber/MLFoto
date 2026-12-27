package com.marco90.mlfoto.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

/** Raffiche e scatti quasi uguali, fatti a pochi secondi: in galleria diventano una pila. */
object Stacks {
    private lateinit var app: Context
    private val prefs get() = app.getSharedPreferences("galleria", Context.MODE_PRIVATE)
    private var on by mutableStateOf(true)
    /** Le "impronte" già calcolate, per non rileggere le miniature ogni volta. */
    private var known: HashMap<String, Long>? = null

    var enabled: Boolean
        get() = on
        set(v) {
            on = v
            prefs.edit().putBoolean("pile", v).apply()
        }

    fun init(ctx: Context) {
        app = ctx.applicationContext
        on = prefs.getBoolean("pile", true)
    }

    private fun load(file: File): HashMap<String, Long> {
        val map = HashMap<String, Long>()
        try {
            if (file.exists()) file.forEachLine {
                it.substringAfterLast('=').toLongOrNull()?.let { h -> map[it.substringBeforeLast('=')] = h }
            }
        } catch (_: Exception) {
        }
        return map
    }

    /** Copertina della pila -> tutte le foto della pila (copertina compresa). */
    suspend fun find(photos: List<Photo>): Map<Long, List<Long>> = withContext(Dispatchers.IO) {
        val file = File(app.filesDir, "impronte.txt")
        val cache = synchronized(this@Stacks) { known ?: load(file).also { known = it } }
        val images = photos.filter { !it.video }.sortedBy { it.date }
        val added = StringBuilder()
        fun print(p: Photo): Long? {
            val key = "${p.name}|${p.size}"
            synchronized(cache) { cache[key] }?.let { return it }
            val h = Duplicates.look(app, p) ?: return null
            synchronized(cache) { cache[key] = h }
            added.append(key).append('=').append(h).append('\n')
            return h
        }
        val piles = ArrayList<List<Photo>>()
        var pile = ArrayList<Photo>()
        try {
            for (p in images) {
                coroutineContext.ensureActive()
                val last = pile.lastOrNull()
                val near = last != null && p.date - last.date < 20_000 && p.path == last.path && run {
                    val a = print(last)
                    val b = print(p)
                    a != null && b != null && java.lang.Long.bitCount(a xor b) <= 10
                }
                if (!near) {
                    if (pile.size > 1) piles.add(pile)
                    pile = ArrayList()
                }
                pile.add(p)
            }
            if (pile.size > 1) piles.add(pile)
        } finally {
            if (added.isNotEmpty()) try { file.appendText(added.toString()) } catch (_: Exception) { }
        }
        piles.associate { g ->
            val cover = g.maxBy { it.size }
            cover.id to g.map { it.id }
        }
    }
}
