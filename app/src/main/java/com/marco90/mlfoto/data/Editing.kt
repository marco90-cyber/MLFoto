package com.marco90.mlfoto.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/** Ritaglio in frazioni (0..1) della foto già ruotata. */
data class Crop(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f)

object Editing {
    /** La foto, già dritta, con il lato lungo ridotto a [maxSide]. */
    fun load(ctx: Context, p: Photo, maxSide: Int): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, p.uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val side = maxOf(info.size.width, info.size.height)
            if (side > maxSide) {
                val k = maxSide.toFloat() / side
                d.setTargetSize((info.size.width * k).roundToInt().coerceAtLeast(1), (info.size.height * k).roundToInt().coerceAtLeast(1))
            }
        }

    fun rotate(b: Bitmap, degrees: Int): Bitmap =
        if (degrees % 360 == 0) b
        else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(degrees.toFloat()) }, true)

    /** Luminosità da -1 a 1 (0 = invariata). */
    fun brightnessMatrix(value: Float): FloatArray {
        val v = value * 120f
        return floatArrayOf(
            1f, 0f, 0f, 0f, v,
            0f, 1f, 0f, 0f, v,
            0f, 0f, 1f, 0f, v,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    /** Salva una copia in DCIM/MLFoto (l'originale non si tocca; DCIM entra nel backup). */
    fun save(ctx: Context, p: Photo, degrees: Int, crop: Crop, brightness: Float) {
        val src = rotate(load(ctx, p, 8000), degrees)
        val x = (crop.left * src.width).roundToInt().coerceIn(0, src.width - 1)
        val y = (crop.top * src.height).roundToInt().coerceIn(0, src.height - 1)
        val w = ((crop.right - crop.left) * src.width).roundToInt().coerceIn(1, src.width - x)
        val h = ((crop.bottom - crop.top) * src.height).roundToInt().coerceIn(1, src.height - y)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix(brightnessMatrix(brightness)))
        }
        canvas.drawBitmap(src, -x.toFloat(), -y.toFloat(), paint)

        val cr = ctx.contentResolver
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "${p.name.substringBeforeLast('.')}_mod_$stamp.jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/MLFoto")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = cr.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: throw IOException("Impossibile creare il file")
        try {
            cr.openOutputStream(uri)?.use {
                if (!out.compress(Bitmap.CompressFormat.JPEG, 95, it)) throw IOException("Salvataggio non riuscito")
            } ?: throw IOException("Impossibile scrivere il file")
            copyExif(ctx, p, uri)
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            cr.delete(uri, null, null)
            throw e
        }
    }

    /** Data di scatto, posizione e dati della fotocamera passano alla copia. */
    private fun copyExif(ctx: Context, p: Photo, target: android.net.Uri) {
        try {
            val cr = ctx.contentResolver
            val original = try {
                cr.openInputStream(MediaStore.setRequireOriginal(p.uri))
            } catch (_: Exception) {
                cr.openInputStream(p.uri)
            } ?: return
            val from = original.use { ExifInterface(it) }
            cr.openFileDescriptor(target, "rw")?.use { fd ->
                val to = ExifInterface(fd.fileDescriptor)
                listOf(
                    ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
                    ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
                    ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
                    ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
                    ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
                    ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
                ).forEach { tag -> from.getAttribute(tag)?.let { to.setAttribute(tag, it) } }
                if (from.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) == null) {
                    to.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date(p.date)))
                }
                to.saveAttributes()
            }
        } catch (e: Exception) {
            Log.w("MLFoto", "Dati della foto non copiati", e)
        }
    }
}
