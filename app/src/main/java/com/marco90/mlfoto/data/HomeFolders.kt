package com.marco90.mlfoto.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Quali cartelle mostrare nella Home: tutte, oppure la fotocamera (DCIM) più quelle scelte. */
object HomeFolders {
    private lateinit var app: Context
    var all by mutableStateOf(true)
        private set
    var extra by mutableStateOf(emptySet<String>())
        private set

    private val prefs get() = app.getSharedPreferences("home", Context.MODE_PRIVATE)

    fun init(ctx: Context) {
        app = ctx.applicationContext
        all = prefs.getBoolean("all", true)
        extra = prefs.getStringSet("extra", null)?.toSet().orEmpty()
    }

    fun set(all: Boolean, extra: Set<String>) {
        this.all = all
        this.extra = extra
        prefs.edit().putBoolean("all", all).putStringSet("extra", extra).apply()
    }

    fun isCamera(path: String) = path.startsWith("DCIM/")

    fun shows(p: Photo) = all || isCamera(p.path) || p.path in extra
}
