package com.marco90.mlfoto.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log

/** Rinomina, sposta e copia con MediaStore: per i primi due serve prima il permesso chiesto da Android. */
object MediaFiles {
    /** Cartelle in cui Android lascia mettere quei file. */
    fun roots(photos: List<Photo>): List<String> = when {
        photos.none { it.video } -> listOf("DCIM/", "Pictures/")
        photos.all { it.video } -> listOf("DCIM/", "Movies/", "Pictures/")
        else -> listOf("DCIM/", "Pictures/")
    }

    fun rename(ctx: Context, p: Photo, name: String): Boolean =
        update(ctx, p, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name) })

    fun move(ctx: Context, p: Photo, path: String): Boolean =
        update(ctx, p, ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, path) })

    private fun update(ctx: Context, p: Photo, values: ContentValues): Boolean = try {
        ctx.contentResolver.update(p.uri, values, null, null) > 0
    } catch (e: Exception) {
        Log.w("MLFoto", "Modifica del file non riuscita", e)
        false
    }

    fun copy(ctx: Context, p: Photo, path: String): Boolean {
        val resolver = ctx.contentResolver
        var target: Uri? = null
        return try {
            val base = if (p.video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val out = resolver.insert(base, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, p.name)
                put(MediaStore.MediaColumns.MIME_TYPE, p.mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, path)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }) ?: return false
            target = out
            // Il file originale conserva anche il luogo dello scatto
            val input = try {
                resolver.openInputStream(MediaStore.setRequireOriginal(p.uri))
            } catch (_: Exception) {
                resolver.openInputStream(p.uri)
            } ?: error("File non leggibile")
            input.use { from -> resolver.openOutputStream(out)!!.use { from.copyTo(it) } }
            resolver.update(out, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            true
        } catch (e: Exception) {
            Log.w("MLFoto", "Copia non riuscita", e)
            target?.let { resolver.delete(it, null, null) }
            false
        }
    }
}
