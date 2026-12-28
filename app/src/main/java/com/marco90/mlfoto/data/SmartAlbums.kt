package com.marco90.mlfoto.data

import android.content.Context
import android.content.SharedPreferences
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Una ricerca salvata. [from] e [to] sono giorni (epochDay); -1 = nessun filtro. */
data class SmartAlbum(val name: String, val text: String, val from: Long, val to: Long)

/** Le foto che corrispondono a parole e date: la stessa ricerca di "Cerca". */
fun searchPhotos(
    photos: List<Photo>, places: Map<Long, Place>, texts: Map<String, String>, things: Map<String, String>,
    text: String, from: Long, to: Long,
): List<Photo> {
    val words = text.lowercase(Locale.ITALY).split(' ').filter { it.isNotBlank() }
    if (words.isEmpty() && from < 0) return emptyList()
    val format = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy dd/MM/yyyy", Locale.ITALY)
    return photos.filter { p ->
        val day = Instant.ofEpochMilli(p.date).atZone(ZoneId.systemDefault()).toLocalDate()
        if (from >= 0 && day.toEpochDay() !in from..to) return@filter false
        val all = "${p.name} ${p.bucket} ${places[p.id]?.name.orEmpty()} ${day.format(format)} ${if (p.video) "video" else "foto"} ${texts[Texts.key(p)].orEmpty()} ${things[Texts.key(p)].orEmpty()}"
            .lowercase(Locale.ITALY)
        words.all { it in all }
    }
}

/** Album automatici: si riempiono da soli con quello che corrisponde alla ricerca salvata. */
object SmartAlbums {
    private lateinit var prefs: SharedPreferences
    private val _albums = MutableStateFlow<List<SmartAlbum>>(emptyList())
    val albums: StateFlow<List<SmartAlbum>> = _albums

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("album_auto", Context.MODE_PRIVATE)
        _albums.value = try {
            val a = JSONArray(prefs.getString("list", "[]"))
            (0 until a.length()).map {
                val o = a.getJSONObject(it)
                SmartAlbum(o.getString("name"), o.getString("text"), o.getLong("from"), o.getLong("to"))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun set(list: List<SmartAlbum>) {
        _albums.value = list
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("name", it.name).put("text", it.text).put("from", it.from).put("to", it.to)) }
        prefs.edit().putString("list", a.toString()).apply()
    }

    /** Un album con lo stesso nome viene sostituito. */
    fun save(album: SmartAlbum) = set(_albums.value.filter { it.name != album.name } + album)

    fun delete(name: String) = set(_albums.value.filter { it.name != name })
}
