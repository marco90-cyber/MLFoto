package com.marco90.mlfoto.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Album creati dall'utente: raccolgono foto senza spostare i file. */
object Albums {
    private lateinit var prefs: SharedPreferences
    private val _albums = MutableStateFlow<Map<String, List<Long>>>(emptyMap())
    val albums: StateFlow<Map<String, List<Long>>> = _albums

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("album", Context.MODE_PRIVATE)
        val map = LinkedHashMap<String, List<Long>>()
        try {
            val a = JSONArray(prefs.getString("list", "[]"))
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val ids = o.getJSONArray("ids")
                map[o.getString("name")] = (0 until ids.length()).map { ids.getLong(it) }
            }
        } catch (_: Exception) {
        }
        _albums.value = map
    }

    private fun set(map: Map<String, List<Long>>) {
        _albums.value = map
        val a = JSONArray()
        map.forEach { (name, ids) -> a.put(JSONObject().put("name", name).put("ids", JSONArray(ids))) }
        prefs.edit().putString("list", a.toString()).apply()
    }

    fun add(name: String, ids: Collection<Long>) =
        set(_albums.value + (name to (_albums.value[name].orEmpty() + ids).distinct()))

    fun remove(name: String, ids: Collection<Long>) =
        set(_albums.value + (name to _albums.value[name].orEmpty().filter { it !in ids }))

    /** Toglie solo l'album: le foto restano. */
    fun delete(name: String) = set(_albums.value - name)
}
