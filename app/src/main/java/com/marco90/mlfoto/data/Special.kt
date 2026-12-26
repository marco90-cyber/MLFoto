package com.marco90.mlfoto.data

import android.content.Context
import java.io.File
import java.io.FileOutputStream

/** Foto in movimento e foto a 360°. */
object Special {

    fun is360(ctx: Context, p: Photo): Boolean {
        if (p.video) return false
        // Le informazioni GPano stanno nell'intestazione del file
        val head = try {
            ctx.contentResolver.openInputStream(p.uri)?.use { input ->
                val buffer = ByteArray(256 * 1024)
                var read = 0
                while (read < buffer.size) {
                    val n = input.read(buffer, read, buffer.size - read)
                    if (n < 0) break
                    read += n
                }
                String(buffer, 0, read, Charsets.ISO_8859_1)
            }
        } catch (_: Exception) {
            null
        }
        if (head != null && head.contains("equirectangular")) return true
        val long = maxOf(p.width, p.height)
        val short = minOf(p.width, p.height)
        return short > 0 && long >= 4000 && long == short * 2
    }

    /**
     * Le foto in movimento (Google, Samsung, Motorola) hanno un video MP4 in coda al file.
     * Se c'è, lo mette nella cache e lo restituisce.
     */
    fun motionVideo(ctx: Context, p: Photo): File? {
        if (p.video || p.size > 40L * 1024 * 1024) return null
        if (!p.mime.contains("jpeg") && !p.mime.contains("hei")) return null
        return try {
            val bytes = ctx.contentResolver.openInputStream(p.uri)?.use { it.readBytes() } ?: return null
            val start = find(bytes) ?: return null
            val dir = File(ctx.cacheDir, "movimento").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            File(dir, "${p.id}.mp4").also { f -> FileOutputStream(f).use { it.write(bytes, start, bytes.size - start) } }
        } catch (_: Throwable) {
            null
        }
    }

    /** Inizio del video: un blocco "ftyp" MP4 che non sia all'inizio del file. */
    private fun find(b: ByteArray): Int? {
        var i = 16
        while (i + 8 < b.size) {
            if (b[i] == 'f'.code.toByte() && b[i + 1] == 't'.code.toByte() && b[i + 2] == 'y'.code.toByte() && b[i + 3] == 'p'.code.toByte()) {
                val brand = String(b, i + 4, 4, Charsets.ISO_8859_1)
                if (brand.startsWith("mp4") || brand.startsWith("iso") || brand == "MSNV") return i - 4
            }
            i++
        }
        return null
    }
}
