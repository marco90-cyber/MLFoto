package com.marco90.mlfoto.data

import android.graphics.ColorSpace
import android.graphics.Gainmap
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Build
import androidx.annotation.RequiresApi
import android.graphics.RadialGradient
import android.graphics.Shader
import java.io.File
import java.io.InputStream
import kotlin.math.hypot
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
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

/** Tratto disegnato: punti in frazioni della foto, spessore in frazione del lato corto. */
data class Line(val points: List<Pair<Float, Float>>, val color: Int, val width: Float)

/** Tutte le modifiche scelte nell'editor. */
data class Edit(
    val degrees: Int = 0,
    val flip: Boolean = false,
    val flipV: Boolean = false,
    val crop: Crop = Crop(),
    /** Da -1 a 1, 0 = invariata. */
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val warmth: Float = 0f,
    val tint: Float = 0f,
    /** Da 0 a 1. */
    val fade: Float = 0f,
    val vignette: Float = 0f,
    val filter: Int = 0,
    val strength: Float = 1f,
    val lines: List<Line> = emptyList(),
)

object Editing {
    private const val NEGATIVE = 20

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

    val filters = listOf(
        "Originale", "B/N", "Seppia", "Caldo", "Freddo", "Vivace", "Sbiadito",
        "Noir", "Argento", "Vintage", "Polaroid", "Tramonto", "Alba", "Oceano", "Bosco",
        "Rosa", "Lavanda", "Cinema", "Drammatico", "Morbido", "Negativo",
    )

    /** Filtro costruito da saturazione, contrasto, colori e luce aggiunta. */
    private fun look(saturation: Float, contrast: Float, r: Float = 1f, g: Float = 1f, b: Float = 1f, lift: Float = 0f) =
        ColorMatrix().apply {
            setSaturation(saturation)
            val shift = 128f * (1f - contrast) + lift
            postConcat(ColorMatrix(tint(r * contrast, g * contrast, b * contrast, shift)))
        }

    private fun tint(r: Float, g: Float, b: Float, lift: Float = 0f) = floatArrayOf(
        r, 0f, 0f, 0f, lift,
        0f, g, 0f, 0f, lift,
        0f, 0f, b, 0f, lift,
        0f, 0f, 0f, 1f, 0f,
    )

    private fun filterMatrix(filter: Int): ColorMatrix = when (filter) {
        1 -> ColorMatrix().apply { setSaturation(0f) }
        2 -> ColorMatrix().apply {
            setSaturation(0f)
            postConcat(ColorMatrix(tint(1.08f, 0.95f, 0.75f, 8f)))
        }
        3 -> ColorMatrix(tint(1.1f, 1.02f, 0.88f))
        4 -> ColorMatrix(tint(0.9f, 1f, 1.12f))
        5 -> ColorMatrix().apply { setSaturation(1.45f) }
        6 -> ColorMatrix().apply {
            setSaturation(0.7f)
            postConcat(ColorMatrix(tint(0.85f, 0.85f, 0.85f, 32f)))
        }
        7 -> look(0f, 1.45f, lift = -8f)
        8 -> look(0f, 0.9f, 0.98f, 1f, 1.05f, 14f)
        9 -> look(0.65f, 0.9f, 1.1f, 1f, 0.82f, 14f)
        10 -> look(0.85f, 0.92f, 1.06f, 1.02f, 0.94f, 20f)
        11 -> look(1.2f, 1.05f, 1.18f, 0.96f, 0.82f)
        12 -> look(1.05f, 0.95f, 1.1f, 0.98f, 0.98f, 12f)
        13 -> look(1.1f, 1.05f, 0.82f, 1.02f, 1.18f)
        14 -> look(1.1f, 1.08f, 0.9f, 1.1f, 0.88f, -4f)
        15 -> look(1f, 0.95f, 1.12f, 0.94f, 1.04f, 10f)
        16 -> look(0.9f, 0.95f, 1.04f, 0.94f, 1.14f, 8f)
        17 -> look(0.85f, 1.18f, 0.94f, 1f, 1.06f, -6f)
        18 -> look(1.15f, 1.35f, lift = -10f)
        19 -> look(0.95f, 0.82f, lift = 14f)
        20 -> ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f,
            )
        )
        else -> ColorMatrix()
    }

    /** Filtro, saturazione, contrasto e luminosità in un'unica matrice di colore. */
    fun matrix(e: Edit): FloatArray {
        // L'intensità mescola il filtro con la foto com'era
        val identity = ColorMatrix().array
        val full = filterMatrix(e.filter).array
        val m = ColorMatrix(FloatArray(20) { identity[it] + (full[it] - identity[it]) * e.strength })
        m.postConcat(ColorMatrix(tint(1f + e.warmth * 0.18f, 1f, 1f - e.warmth * 0.18f)))
        m.postConcat(ColorMatrix(tint(1f + e.tint * 0.09f, 1f - e.tint * 0.12f, 1f + e.tint * 0.09f)))
        val faded = 1f - e.fade * 0.3f
        m.postConcat(ColorMatrix(tint(faded, faded, faded, e.fade * 60f)))
        m.postConcat(ColorMatrix().apply { setSaturation(1f + e.saturation) })
        val c = 1f + e.contrast * 0.6f
        val shift = 128f * (1f - c) + e.brightness * 120f
        m.postConcat(ColorMatrix(tint(c, c, c, shift)))
        return m.array
    }

    fun transform(b: Bitmap, degrees: Int, flip: Boolean, flipV: Boolean): Bitmap =
        if (degrees % 360 == 0 && !flip && !flipV) b
        else Bitmap.createBitmap(
            b, 0, 0, b.width, b.height,
            Matrix().apply {
                postRotate(degrees.toFloat())
                postScale(if (flip) -1f else 1f, if (flipV) -1f else 1f)
            },
            true,
        )

    /** L'originale si può riscrivere solo nei formati che sappiamo creare. */
    fun canOverwrite(p: Photo) = p.mime.lowercase() in listOf("image/jpeg", "image/png", "image/webp")

    private fun render(ctx: Context, p: Photo, e: Edit, maxSide: Int): Bitmap {
        val src = transform(load(ctx, p, maxSide), e.degrees, e.flip, e.flipV)
        val crop = e.crop
        val x = (crop.left * src.width).roundToInt().coerceIn(0, src.width - 1)
        val y = (crop.top * src.height).roundToInt().coerceIn(0, src.height - 1)
        val w = ((crop.right - crop.left) * src.width).roundToInt().coerceIn(1, src.width - x)
        val h = ((crop.bottom - crop.top) * src.height).roundToInt().coerceIn(1, src.height - y)
        // Stesso spazio colore dell'originale (le foto della fotocamera sono spesso Display P3)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888, true, src.colorSpace ?: ColorSpace.get(ColorSpace.Named.SRGB))
        val canvas = Canvas(out)
        if (p.mime.lowercase() == "image/jpeg") canvas.drawColor(android.graphics.Color.WHITE)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix(e))
        }
        canvas.drawBitmap(src, -x.toFloat(), -y.toFloat(), paint)
        if (e.vignette > 0f) {
            val shade = Paint().apply {
                shader = RadialGradient(
                    w / 2f, h / 2f, hypot(w / 2f, h / 2f),
                    intArrayOf(0, 0, android.graphics.Color.argb((e.vignette * 220).roundToInt(), 0, 0, 0)),
                    floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), shade)
        }
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        e.lines.forEach { line ->
            pen.color = line.color
            pen.strokeWidth = line.width * minOf(src.width, src.height)
            val path = Path()
            line.points.forEachIndexed { i, (px, py) ->
                val cx = px * src.width - x
                val cy = py * src.height - y
                if (i == 0) path.moveTo(cx, cy)
                path.lineTo(cx, cy)
            }
            canvas.drawPath(path, pen)
        }
        // Con il negativo la mappa farebbe brillare le zone sbagliate
        if (Build.VERSION.SDK_INT >= 34 && e.filter != NEGATIVE) keepHdr(src, out, e, x, y)
        return out
    }

    /**
     * La mappa di luminosità delle foto Ultra HDR passa alla copia: Android la ritaglia e la ruota
     * insieme alla foto, qui si toglie solo la brillantezza sotto i tratti disegnati.
     */
    @RequiresApi(34)
    private fun keepHdr(src: Bitmap, out: Bitmap, e: Edit, x: Int, y: Int) {
        if (!src.hasGainmap()) return
        val map = Bitmap.createBitmap(src, x, y, out.width, out.height).gainmap ?: return
        if (e.lines.isEmpty()) {
            out.gainmap = map
            return
        }
        val old = map.gainmapContents
        val contents = old.copy(old.config ?: Bitmap.Config.ARGB_8888, true) ?: return
        val canvas = Canvas(contents)
        canvas.scale(contents.width / out.width.toFloat(), contents.height / out.height.toFloat())
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            // Nero (o trasparente nelle mappe a un solo canale) = nessuna spinta HDR
            color = android.graphics.Color.BLACK
            if (contents.config == Bitmap.Config.ALPHA_8) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        }
        e.lines.forEach { line ->
            pen.strokeWidth = line.width * minOf(src.width, src.height)
            val path = Path()
            line.points.forEachIndexed { i, (px, py) ->
                val cx = px * src.width - x
                val cy = py * src.height - y
                if (i == 0) path.moveTo(cx, cy)
                path.lineTo(cx, cy)
            }
            canvas.drawPath(path, pen)
        }
        out.gainmap = Gainmap(contents).also { g ->
            map.ratioMin.let { g.setRatioMin(it[0], it[1], it[2]) }
            map.ratioMax.let { g.setRatioMax(it[0], it[1], it[2]) }
            map.gamma.let { g.setGamma(it[0], it[1], it[2]) }
            map.epsilonSdr.let { g.setEpsilonSdr(it[0], it[1], it[2]) }
            map.epsilonHdr.let { g.setEpsilonHdr(it[0], it[1], it[2]) }
            g.minDisplayRatioForHdrTransition = map.minDisplayRatioForHdrTransition
            g.displayRatioForFullHdr = map.displayRatioForFullHdr
        }
    }

    /** Salva una copia in DCIM/MLFoto (l'originale non si tocca; DCIM entra nel backup). */
    fun save(ctx: Context, p: Photo, e: Edit) {
        val out = render(ctx, p, e, 8000)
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
            cr.openFileDescriptor(uri, "rw")?.use { copyExif(ctx, p, ExifInterface(it.fileDescriptor)) }
            cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            cr.delete(uri, null, null)
            throw e
        }
    }

    /**
     * Riscrive il file originale (serve il permesso di scrittura chiesto ad Android).
     * La foto nuova nasce in un file a parte e sostituisce la vecchia solo quando è completa;
     * finché la sostituzione non riesce, resta una copia di sicurezza dell'originale.
     */
    fun overwrite(ctx: Context, p: Photo, e: Edit) {
        val format = when (p.mime.lowercase()) {
            "image/png" -> Bitmap.CompressFormat.PNG
            "image/webp" -> Bitmap.CompressFormat.WEBP_LOSSY
            else -> Bitmap.CompressFormat.JPEG
        }
        val cr = ctx.contentResolver
        val ready = File.createTempFile("modifica", null, ctx.cacheDir)
        val backup = File(ctx.filesDir, "originale_${p.id}_${p.name}")
        try {
            val out = render(ctx, p, e, 9000)
            ready.outputStream().use { if (!out.compress(format, 95, it)) throw IOException("Salvataggio non riuscito") }
            if (format == Bitmap.CompressFormat.JPEG) copyExif(ctx, p, ExifInterface(ready))
            original(ctx, p)?.use { input -> backup.outputStream().use { input.copyTo(it) } }
                ?: throw IOException("Impossibile leggere l'originale")
            try {
                write(ctx, p, ready)
            } catch (e: Exception) {
                // Se anche il ripristino fallisce la copia di sicurezza resta nell'app
                write(ctx, p, backup)
                backup.delete()
                throw e
            }
            backup.delete()
            cr.notifyChange(p.uri, null)
        } finally {
            ready.delete()
        }
    }

    private fun write(ctx: Context, p: Photo, from: File) {
        ctx.contentResolver.openOutputStream(p.uri, "wt")?.use { out -> from.inputStream().use { it.copyTo(out) } }
            ?: throw IOException("Impossibile scrivere il file")
    }

    private fun original(ctx: Context, p: Photo): InputStream? = try {
        ctx.contentResolver.openInputStream(MediaStore.setRequireOriginal(p.uri))
    } catch (_: Exception) {
        ctx.contentResolver.openInputStream(p.uri)
    }

    /** Data di scatto, posizione e dati della fotocamera passano alla copia. */
    private fun copyExif(ctx: Context, p: Photo, to: ExifInterface) {
        try {
            val from = original(ctx, p)?.use { ExifInterface(it) } ?: return
            listOf(
                ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
                ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
                ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL,
                ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_EXPOSURE_TIME, ExifInterface.TAG_FOCAL_LENGTH,
                ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
                ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
                ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
                ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
            ).forEach { tag -> from.getAttribute(tag)?.let { to.setAttribute(tag, it) } }
            if (from.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) == null) {
                to.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date(p.date)))
            }
            to.saveAttributes()
        } catch (e: Exception) {
            Log.w("MLFoto", "Dati della foto non copiati", e)
        }
    }
}
