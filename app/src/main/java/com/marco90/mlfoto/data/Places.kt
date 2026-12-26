package com.marco90.mlfoto.data

import android.content.Context
import android.location.Geocoder
import android.media.MediaMetadataRetriever
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Dove è stata scattata una foto. [name] è "città, provincia, regione, paese". */
data class Place(val lat: Double, val lon: Double, val name: String) {
    val city get() = name.substringBefore(',')
}

/**
 * Legge la posizione GPS dalle foto e la trasforma nel nome del luogo.
 * Il risultato resta salvato nel telefono: ogni foto si legge una volta sola.
 */
object Places {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    /** chiave foto -> "lat,lon", oppure "" se non ha la posizione. */
    private val coords = ConcurrentHashMap<String, String>()
    /** zona (circa 1 km) -> nome del luogo. */
    private val names = ConcurrentHashMap<String, String>()

    private val _places = MutableStateFlow<Map<Long, Place>>(emptyMap())
    val places: StateFlow<Map<Long, Place>> = _places

    private val _indexing = MutableStateFlow(false)
    val indexing: StateFlow<Boolean> = _indexing

    private val file get() = File(app.filesDir, "luoghi.json")

    fun init(ctx: Context) {
        app = ctx.applicationContext
        try {
            val o = JSONObject(file.readText())
            o.optJSONObject("coords")?.let { c -> c.keys().forEach { coords[it] = c.getString(it) } }
            o.optJSONObject("names")?.let { n -> n.keys().forEach { names[it] = n.getString(it) } }
        } catch (_: Exception) {
        }
    }

    private fun save() {
        try {
            file.writeText(
                JSONObject().put("coords", JSONObject(coords as Map<*, *>)).put("names", JSONObject(names as Map<*, *>)).toString()
            )
        } catch (_: Exception) {
        }
    }

    private fun key(p: Photo) = "${p.id}|${p.modified}"

    private fun area(lat: Double, lon: Double) = String.format(Locale.US, "%.2f,%.2f", lat, lon)

    @Synchronized
    fun index(photos: List<Photo>) {
        job?.cancel()
        job = scope.launch {
            _indexing.value = true
            publish(photos)
            var done = 0
            for (p in photos) {
                ensureActive()
                if (coords.containsKey(key(p))) continue
                val found = read(p) ?: continue
                coords[key(p)] = found
                if (++done % 100 == 0) {
                    save()
                    publish(photos)
                }
            }
            // Nomi dei luoghi (serve la rete: quelli mancanti si ritentano la volta dopo)
            val geocoder = Geocoder(app, Locale.ITALY)
            var errors = 0
            var fresh = 0
            for (p in photos) {
                ensureActive()
                if (errors >= 3) break
                val (lat, lon) = point(p) ?: continue
                val area = area(lat, lon)
                if (names.containsKey(area)) continue
                try {
                    @Suppress("DEPRECATION")
                    val a = geocoder.getFromLocation(lat, lon, 1)?.firstOrNull()
                    names[area] = listOfNotNull(a?.locality ?: a?.subAdminArea, a?.subAdminArea, a?.adminArea, a?.countryName)
                        .distinct().joinToString(", ")
                    if (++fresh % 10 == 0) {
                        save()
                        publish(photos)
                    }
                } catch (_: Exception) {
                    errors++
                }
            }
            save()
            publish(photos)
            _indexing.value = false
        }
    }

    private fun point(p: Photo): Pair<Double, Double>? {
        val s = coords[key(p)] ?: return null
        val lat = s.substringBefore(',', "").toDoubleOrNull() ?: return null
        val lon = s.substringAfter(',', "").toDoubleOrNull() ?: return null
        return lat to lon
    }

    private fun publish(photos: List<Photo>) {
        val map = HashMap<Long, Place>()
        for (p in photos) {
            val (lat, lon) = point(p) ?: continue
            map[p.id] = Place(lat, lon, names[area(lat, lon)].orEmpty())
        }
        _places.value = map
    }

    /** "lat,lon", "" se non c'è posizione, null se non si è potuto leggere (si riprova). */
    private fun read(p: Photo): String? = try {
        val uri = MediaStore.setRequireOriginal(p.uri)
        if (p.video) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(app, uri)
                // formato ISO 6709, es. +45.4642+009.1900/
                val iso = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION).orEmpty()
                val m = Regex("([+-]\\d+(?:\\.\\d+)?)([+-]\\d+(?:\\.\\d+)?)").find(iso)
                if (m == null) "" else "${m.groupValues[1].toDouble()},${m.groupValues[2].toDouble()}"
            } finally {
                r.release()
            }
        } else {
            app.contentResolver.openInputStream(uri)?.use { input ->
                val ll = ExifInterface(input).latLong
                if (ll == null || (ll[0] == 0.0 && ll[1] == 0.0)) "" else "${ll[0]},${ll[1]}"
            }
        }
    } catch (_: SecurityException) {
        null
    } catch (_: UnsupportedOperationException) {
        null
    } catch (_: Exception) {
        ""
    }
}
