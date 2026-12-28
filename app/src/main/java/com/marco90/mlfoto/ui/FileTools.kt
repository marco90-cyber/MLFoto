package com.marco90.mlfoto.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.MediaFiles
import com.marco90.mlfoto.data.Photo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun toast(ctx: Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()

fun setAsWallpaper(ctx: Context, p: Photo) {
    val intent = Intent(Intent.ACTION_ATTACH_DATA)
        .setDataAndType(p.uri, p.mime)
        .putExtra("mimeType", p.mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        ctx.startActivity(Intent.createChooser(intent, "Imposta come"))
    } catch (_: Exception) {
        toast(ctx, "Nessuna app può impostare lo sfondo")
    }
}

class FileActions(val rename: (Photo) -> Unit, val move: (List<Photo>) -> Unit, val copy: (List<Photo>) -> Unit)

/** Rinomina, sposta e copia, con le relative finestre. */
@Composable
fun rememberFileActions(done: () -> Unit = {}): FileActions {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var renaming by remember { mutableStateOf<Photo?>(null) }
    var moving by remember { mutableStateOf(emptyList<Photo>()) }
    var copying by remember { mutableStateOf(emptyList<Photo>()) }
    // Quello da fare quando Android concede il permesso di modificare i file
    var pending by remember { mutableStateOf<(suspend () -> Unit)?>(null) }

    fun finish(ok: Int, total: Int, what: String) {
        toast(ctx, if (ok == total) what else "Non riuscito per ${total - ok} file")
        Library.reload()
        done()
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        val action = pending
        pending = null
        if (it.resultCode == Activity.RESULT_OK && action != null) scope.launch { action() }
    }
    fun allowed(photos: List<Photo>, action: suspend () -> Unit) {
        pending = action
        launcher.launch(IntentSenderRequest.Builder(MediaStore.createWriteRequest(ctx.contentResolver, photos.map { it.uri }).intentSender).build())
    }

    renaming?.let { p ->
        val extension = p.name.substringAfterLast('.', "")
        var name by remember(p.id) { mutableStateOf(p.name.substringBeforeLast('.')) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rinomina") },
            text = { OutlinedTextField(name, { name = it.replace("/", "") }, singleLine = true, suffix = { if (extension.isNotEmpty()) Text(".$extension") }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    val full = if (extension.isEmpty()) name.trim() else "${name.trim()}.$extension"
                    renaming = null
                    allowed(listOf(p)) {
                        val ok = withContext(Dispatchers.IO) { MediaFiles.rename(ctx, p, full) }
                        finish(if (ok) 1 else 0, 1, "Rinominato")
                    }
                }) { Text("Rinomina") }
            },
            dismissButton = { TextButton({ renaming = null }) { Text("Annulla") } },
        )
    }
    if (moving.isNotEmpty()) FolderDialog("Sposta in", moving, { moving = emptyList() }) { path ->
        val chosen = moving
        moving = emptyList()
        allowed(chosen) {
            val ok = withContext(Dispatchers.IO) { chosen.count { MediaFiles.move(ctx, it, path) } }
            finish(ok, chosen.size, "Spostato in ${path.trimEnd('/')}")
        }
    }
    if (copying.isNotEmpty()) FolderDialog("Copia in", copying, { copying = emptyList() }) { path ->
        val chosen = copying
        copying = emptyList()
        scope.launch {
            val ok = withContext(Dispatchers.IO) { chosen.count { MediaFiles.copy(ctx, it, path) } }
            finish(ok, chosen.size, "Copiato in ${path.trimEnd('/')}")
        }
    }
    return FileActions(
        rename = { renaming = it },
        // Android accetta al massimo 2000 file per richiesta
        move = { moving = it.take(2000) },
        copy = { copying = it },
    )
}

@Composable
private fun FolderDialog(title: String, photos: List<Photo>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val library by Library.photos.collectAsState()
    val roots = remember(photos) { MediaFiles.roots(photos) }
    val folders = remember(library, roots) {
        library.orEmpty().map { it.path }.distinct().filter { path -> roots.any { path.startsWith(it, ignoreCase = true) } }.sorted()
    }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                folders.forEach { path ->
                    Text(path.trimEnd('/'), Modifier.fillMaxWidth().clickable { onPick(path) }.padding(vertical = 12.dp))
                }
                OutlinedTextField(name, { name = it.replace("/", "") }, label = { Text("Nuova cartella in Pictures") }, singleLine = true)
            }
        },
        confirmButton = { TextButton({ onPick("Pictures/${name.trim()}/") }, enabled = name.isNotBlank() && !name.startsWith(".")) { Text("Crea") } },
        dismissButton = { TextButton(onDismiss) { Text("Annulla") } },
    )
}

/** Il testo letto dal server nella foto, da selezionare o copiare tutto. */
@Composable
fun PhotoTextDialog(text: String, serverReady: Boolean, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Testo nella foto") },
        text = {
            if (text.isBlank()) Text(
                if (serverReady) "Il server non ha trovato testo in questa foto, o non l'ha ancora analizzata."
                else "Per leggere il testo collega un server MLFileManager."
            )
            else SelectionContainer(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) { Text(text) }
        },
        confirmButton = {
            if (text.isNotBlank()) TextButton({ clipboard.setText(AnnotatedString(text)); toast(ctx, "Testo copiato"); onDismiss() }) { Text("Copia tutto") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Chiudi") } },
    )
}
