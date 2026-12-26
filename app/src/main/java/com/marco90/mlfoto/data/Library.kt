package com.marco90.mlfoto.data

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Una foto o un video della memoria del telefono. */
data class Photo(
    val id: Long,
    val uri: Uri,
    val video: Boolean,
    /** Data di scatto (millisecondi). */
    val date: Long,
    val modified: Long,
    val name: String,
    val bucketId: Long,
    val bucket: String,
    val path: String,
    val size: Long,
    val width: Int,
    val height: Int,
    val duration: Long,
    val mime: String,
)

/** Elenco di foto e video, aggiornato da solo quando qualcosa cambia. */
object Library {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val _photos = MutableStateFlow<List<Photo>?>(null)
    /** null finché il primo caricamento non è finito. */
    val photos: StateFlow<List<Photo>?> = _photos

    fun init(ctx: Context) {
        app = ctx.applicationContext
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = reload(700)
        }
        app.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
        app.contentResolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
    }

    @Synchronized
    fun reload(wait: Long = 0) {
        job?.cancel()
        job = scope.launch {
            delay(wait)
            val list = query(trashed = false)
            _photos.value = list
            Places.index(list)
        }
    }

    /** Foto e video, dal più recente. Con [trashed] solo quelli nel cestino di Android. */
    fun query(trashed: Boolean): List<Photo> {
        val out = ArrayList<Photo>()
        read(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, trashed, out)
        read(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, trashed, out)
        out.sortByDescending { it.date }
        return out
    }

    private fun read(base: Uri, video: Boolean, trashed: Boolean, out: MutableList<Photo>) {
        val c = MediaStore.MediaColumns._ID
        val columns = mutableListOf(
            c, MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME, MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.WIDTH, MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.MIME_TYPE,
        )
        if (video) columns += MediaStore.MediaColumns.DURATION
        val args = Bundle()
        if (trashed) args.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
        try {
            app.contentResolver.query(base, columns.toTypedArray(), args, null)?.use { q ->
                while (q.moveToNext()) {
                    val id = q.getLong(0)
                    val modified = q.getLong(2) * 1000
                    val taken = q.getLong(1)
                    out += Photo(
                        id = id,
                        uri = ContentUris.withAppendedId(base, id),
                        video = video,
                        date = if (taken > 0) taken else modified,
                        modified = modified,
                        name = q.getString(3) ?: "",
                        bucketId = q.getLong(4),
                        bucket = q.getString(5) ?: "Memoria",
                        path = q.getString(6) ?: "",
                        size = q.getLong(7),
                        width = q.getInt(8),
                        height = q.getInt(9),
                        mime = q.getString(10) ?: if (video) "video/*" else "image/*",
                        duration = if (video) q.getLong(11) else 0,
                    )
                }
            }
        } catch (e: Exception) {
            Log.w("MLFoto", "Lettura della galleria non riuscita", e)
        }
    }
}
