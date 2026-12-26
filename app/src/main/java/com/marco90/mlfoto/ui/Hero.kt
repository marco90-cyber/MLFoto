package com.marco90.mlfoto.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect

/** Collega le miniature al visualizzatore, per aprire e chiudere la foto "dal suo posto". */
object Hero {
    /** Foto aperta: la sua miniatura è nascosta e la griglia la tiene in vista. */
    var current by mutableStateOf<Long?>(null)
    val bounds = HashMap<Long, Rect>()
    /** Larghezza / altezza della miniatura, già orientata correttamente. */
    val aspect = HashMap<Long, Float>()
}
