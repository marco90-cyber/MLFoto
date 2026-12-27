package com.marco90.mlfoto.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.marco90.mlfoto.backup.Backup
import com.marco90.mlfoto.data.Server
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** La cartella del backup: si sfoglia il server e si spunta quella voluta. */
@Composable
fun ServerPickScreen(nav: Nav) {
    val ctx = LocalContext.current
    val server by Server.config.collectAsState()
    val backup by Backup.config.collectAsState()
    val scope = rememberCoroutineScope()
    var chosen by rememberSaveable { mutableStateOf(backup.folder.trim('/')) }
    var path by rememberSaveable { mutableStateOf(backup.folder.trim('/').substringBeforeLast('/', "")) }
    var folders by remember { mutableStateOf<List<String>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    fun child(n: String) = if (path.isEmpty()) n else "$path/$n"

    LaunchedEffect(path, attempt) {
        folders = null
        error = null
        if (!server.ready) {
            error = "Il server non è impostato"
            return@LaunchedEffect
        }
        withContext(Dispatchers.IO) {
            try {
                folders = Server.folders(path)
            } catch (e: Exception) {
                error = e.message ?: "Server non raggiungibile"
            }
        }
    }
    BackHandler(enabled = path.isNotEmpty()) { path = path.substringBeforeLast('/', "") }

    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        FileBar("Cartella sul server", { nav.pop() }) {
            IconButton({ name = "" }, enabled = folders != null) { Icon(Icons.Outlined.CreateNewFolder, "Nuova cartella") }
        }
        Crumbs("Server", path) { keep -> path = path.split('/').filter { it.isNotEmpty() }.take(keep).joinToString("/") }
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            val list = folders
            val problem = error
            when {
                problem != null -> Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(problem, color = MaterialTheme.colorScheme.error)
                    TextButton({ attempt++ }) { Text("Riprova") }
                    if (path.isNotEmpty()) TextButton({ path = "" }) { Text("Vai all'inizio") }
                    OutlinedTextField(chosen, { chosen = it }, singleLine = true, label = { Text("Oppure scrivi il percorso") })
                }
                list == null -> CircularProgressIndicator()
                list.isEmpty() -> Text("Nessuna sottocartella")
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(list, key = { it }) { folder ->
                        val full = child(folder)
                        FileRow(
                            folder,
                            if (chosen.startsWith("$full/")) "La cartella scelta è qui dentro" else null,
                            leading = { FolderIcon() },
                            trailing = { Checkbox(chosen == full, { chosen = full }) },
                        ) { path = full }
                    }
                }
            }
        }
        Text(
            "Cartella scelta: /$chosen",
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium,
        )
        Button(
            onClick = {
                val picked = chosen.trim().trim('/')
                Backup.update { it.copy(folder = picked) }
                Server.follow(picked)
                Toast.makeText(ctx, "Cartella salvata: /$picked", Toast.LENGTH_SHORT).show()
                nav.pop()
            },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) { Text("Salva") }
    }

    name?.let { text ->
        AlertDialog(
            onDismissRequest = { name = null },
            title = { Text("Nuova cartella") },
            text = { OutlinedTextField(text, { name = it }, singleLine = true, label = { Text("Nome della cartella") }) },
            confirmButton = {
                TextButton(
                    enabled = text.isNotBlank() && '/' !in text,
                    onClick = {
                        val target = child(text.trim())
                        scope.launch {
                            val failure = withContext(Dispatchers.IO) {
                                try {
                                    Server.makeFolder(target)
                                    null
                                } catch (e: Exception) {
                                    e.message ?: e.javaClass.simpleName
                                }
                            }
                            if (failure == null) {
                                name = null
                                chosen = target
                                attempt++
                            } else Toast.makeText(ctx, failure, Toast.LENGTH_LONG).show()
                        }
                    },
                ) { Text("Crea") }
            },
            dismissButton = { TextButton({ name = null }) { Text("Annulla") } },
        )
    }
}
