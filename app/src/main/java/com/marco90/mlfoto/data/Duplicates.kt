package com.marco90.mlfoto.data

import android.content.Context
import android.graphics.Bitmap
import android.util.Size
import kotlinx.coroutines.ensureActive
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** Un gruppo di copie identiche o di foto simili; la prima è quella da tenere. */
data class Group(val photos: List<Photo>, val exact: Boolean)

object Duplicates {
    /** Copie identiche (stesso contenuto) e foto scattate a meno di un minuto che si somigliano. */
    suspend fun find(ctx: Context, photos: List<Photo>, progress: (Float) -> Unit): List<Group> {
        val parent = HashMap<Long, Long>()
        fun root(x: Long): Long {
            var r = x
            while (true) r = parent[r] ?: return r
        }
        fun join(a: Long, b: Long) {
            val x = root(a)
            val y = root(b)
            if (x != y) parent[x] = y
        }
        // foto e video hanno numerazioni che possono coincidere
        fun key(p: Photo) = if (p.video) -p.id - 1 else p.id

        val sameSize = photos.filter { it.size > 0 }.groupBy { it.size }.values.filter { it.size > 1 }
        val images = photos.filter { !it.video }.sortedBy { it.date }
        val close = images.filterIndexed { i, p ->
            (i > 0 && p.date - images[i - 1].date < 60_000) || (i < images.lastIndex && images[i + 1].date - p.date < 60_000)
        }
        val total = (sameSize.sumOf { it.size } + close.size).coerceAtLeast(1)
        var done = 0

        val hashes = HashMap<Long, String>()
        for (group in sameSize) {
            val byHash = HashMap<String, Photo>()
            for (p in group) {
                coroutineContext.ensureActive()
                progress(++done / total.toFloat())
                val h = md5(ctx, p) ?: continue
                hashes[key(p)] = h
                val first = byHash.putIfAbsent(h, p)
                if (first != null) join(key(first), key(p))
            }
        }

        var window = listOf<Pair<Photo, Long>>()
        for (p in close) {
            coroutineContext.ensureActive()
            progress(++done / total.toFloat())
            val h = look(ctx, p) ?: continue
            window = window.filter { p.date - it.first.date < 60_000 }
            window.forEach { (other, o) -> if (java.lang.Long.bitCount(h xor o) <= 6) join(key(other), key(p)) }
            window = window + (p to h)
        }

        return photos.groupBy { root(key(it)) }.values.filter { it.size > 1 }.map { g ->
            val sorted = g.sortedWith(compareByDescending<Photo> { it.width.toLong() * it.height }.thenByDescending { it.size }.thenBy { it.date })
            val first = hashes[key(sorted[0])]
            Group(sorted, exact = first != null && sorted.all { hashes[key(it)] == first })
        }.sortedByDescending { g -> g.photos.maxOf { it.date } }
    }

    private fun md5(ctx: Context, p: Photo): String? = try {
        val digest = MessageDigest.getInstance("MD5")
        ctx.contentResolver.openInputStream(p.uri)?.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }
    } catch (_: Exception) {
        null
    }

    /** "Impronta" dell'aspetto: 64 confronti di luminosità tra punti vicini (dHash). */
    internal fun look(ctx: Context, p: Photo): Long? = try {
        val thumb = ctx.contentResolver.loadThumbnail(p.uri, Size(96, 96), null)
        val soft = if (thumb.config == Bitmap.Config.HARDWARE) thumb.copy(Bitmap.Config.ARGB_8888, false) else thumb
        val small = Bitmap.createScaledBitmap(soft, 9, 8, true)
        var hash = 0L
        for (y in 0 until 8) for (x in 0 until 8) {
            if (light(small.getPixel(x, y)) > light(small.getPixel(x + 1, y))) hash = hash or (1L shl (y * 8 + x))
        }
        hash
    } catch (_: Exception) {
        null
    }

    private fun light(c: Int) = ((c shr 16) and 255) * 3 + ((c shr 8) and 255) * 6 + (c and 255)
}
