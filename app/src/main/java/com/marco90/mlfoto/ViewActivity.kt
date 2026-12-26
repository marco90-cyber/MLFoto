package com.marco90.mlfoto

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.marco90.mlfoto.ui.OpenRoot

/** Apre una foto o un video chiesti da un'altra app (fotocamera, file, messaggi). Indietro torna lì. */
class ViewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri: Uri? = intent.data
        if (uri == null) {
            finish()
            return
        }
        val mime = intent.type ?: contentResolver.getType(uri) ?: "image/*"
        enableEdgeToEdge()
        setContent { OpenRoot(uri, mime) { finish() } }
    }
}
