package com.marco90.mlfoto.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.marco.mltheme.MLGroup
import com.marco.mltheme.MLNavRow
import com.marco.mltheme.MLSettingsScaffold
import com.marco90.mlfoto.backup.BackupJob
import com.marco90.mlfoto.backup.Finder
import com.marco90.mlfoto.backup.Tailscale
import com.marco90.mlfoto.data.Server
import com.marco90.mlfoto.data.ServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val green = Color(0xFF34C759)

/** Un indirizzo IP completo, oppure un nome di dispositivo. */
private fun validAddress(a: String): Boolean {
    if (!a.matches(Regex("[A-Za-z0-9.-]+"))) return false
    if (a.any { it.isLetter() }) return true
    val parts = a.split('.')
    return parts.size == 4 && parts.all { (it.toIntOrNull() ?: -1) in 0..255 }
}

/** Toglie "ftp://" e la porta incollata in fondo. */
private fun cleanAddress(a: String): String {
    val t = a.trim().removePrefix("ftp://").trimEnd('/')
    val host = t.substringBeforeLast(':')
    return if (':' in t && t.substringAfterLast(':').toIntOrNull() != null && validAddress(host)) host else t
}

private fun wrong(a: String) = a.isNotBlank() && !validAddress(cleanAddress(a))

@Composable
fun ServerSettingsScreen(nav: Nav) {
    val saved by Server.config.collectAsState()
    var editing by rememberSaveable { mutableStateOf(!saved.ready) }
    // Esito dopo il salvataggio: null = nessun avviso, "" = sto provando
    var confirm by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    BackHandler(enabled = editing && saved.ready) { editing = false }
    MLSettingsScaffold(
        if (editing && saved.ready) "Modifica server" else "Server",
        onBack = { if (editing && saved.ready) editing = false else nav.pop() },
    ) {
        if (editing) ServerForm(saved) { config ->
            Server.save(config)
            BackupJob.apply(ctx)
            editing = false
            confirm = ""
            scope.launch {
                val problem = withContext(Dispatchers.IO) { Server.test() }
                failed = problem != null
                confirm = problem ?: "Collegamento riuscito."
                if (problem == null) Server.check(force = true)
            }
        } else SavedServer(nav, saved, onEdit = { editing = true }, onForget = {
            Server.forget()
            BackupJob.apply(ctx)
            editing = true
        })
    }

    confirm?.let { text ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            icon = {
                if (text.isEmpty()) CircularProgressIndicator()
                else Icon(Icons.Filled.CheckCircle, null, tint = if (failed) MaterialTheme.colorScheme.outline else green)
            },
            title = { Text("Server salvato") },
            text = {
                Text(
                    when {
                        text.isEmpty() -> "Provo il collegamento…"
                        failed -> "Per ora non risponde: $text"
                        else -> text
                    }
                )
            },
            confirmButton = { TextButton({ confirm = null }) { Text("OK") } },
        )
    }
}

/** Il server già salvato: si vede subito se risponde; toccandolo si modifica. */
@Composable
private fun SavedServer(nav: Nav, saved: ServerConfig, onEdit: () -> Unit, onForget: () -> Unit) {
    val status by Server.status.collectAsState()
    var attempt by remember { mutableIntStateOf(0) }
    var testing by remember { mutableStateOf(true) }
    var problem by remember { mutableStateOf<String?>(null) }
    var forget by remember { mutableStateOf(false) }
    LaunchedEffect(saved, attempt) {
        testing = true
        problem = withContext(Dispatchers.IO) { Server.test() }
        testing = false
        if (problem == null) Server.check()
    }

    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable(onClick = onEdit),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Dns, null, Modifier.size(40.dp))
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text("Server salvato", style = MaterialTheme.typography.labelMedium)
                    Text(Server.name() ?: saved.host, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
                Icon(Icons.Outlined.Edit, "Modifica")
            }
            val away = Tailscale.isTailscaleIp(saved.host)
            Text("IP normale: " + if (away) "non impostato" else saved.host, Modifier.padding(top = 8.dp))
            Text("IP Tailscale: " + if (away) saved.host else saved.tailscale.ifBlank { "non impostato" })
            Text("Porta: ${saved.port}")
            Text("Utente: ${saved.user}")
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                when {
                    testing -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    problem == null -> Icon(Icons.Filled.CheckCircle, null, tint = green)
                    else -> Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.outline)
                }
                Text(
                    when {
                        testing -> "Controllo…"
                        problem == null -> "Collegato" + if (status.isNotEmpty()) " · $status" else ""
                        else -> problem.orEmpty()
                    },
                    Modifier.padding(start = 8.dp), fontWeight = FontWeight.Medium,
                )
            }
            Text("Tocca per modificare", style = MaterialTheme.typography.bodySmall)
        }
    }

    MLGroup {
        MLNavRow("Sfoglia i file", icon = Icons.Outlined.PhotoLibrary) { nav.push(Screen.ServerFolder("")) }
        MLNavRow("Prova di nuovo", icon = Icons.Outlined.Dns, trailing = null) { attempt++ }
        MLNavRow("Dimentica questo server", icon = Icons.Outlined.Delete, trailing = null) { forget = true }
    }

    if (forget) AlertDialog(
        onDismissRequest = { forget = false },
        title = { Text("Dimenticare il server?") },
        text = { Text("Le foto sul server e sul telefono restano dove sono.") },
        confirmButton = { TextButton({ forget = false; onForget() }) { Text("Dimentica") } },
        dismissButton = { TextButton({ forget = false }) { Text("Annulla") } },
    )
}

@Composable
private fun Step(title: String) = Text(
    title,
    Modifier.padding(start = 32.dp), style = MaterialTheme.typography.titleSmall,
    fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
)

/** Tre passi: scegli il dispositivo (o scrivi gli indirizzi), scrivi l'accesso, salva. */
@Composable
private fun ServerForm(saved: ServerConfig, onSave: (ServerConfig) -> Unit) {
    val ctx = LocalContext.current
    // Un server salvato solo con l'indirizzo Tailscale va nel suo campo
    val onlyTailscale = Tailscale.isTailscaleIp(saved.host)
    var host by rememberSaveable { mutableStateOf(if (onlyTailscale) "" else saved.host) }
    var port by rememberSaveable { mutableStateOf(saved.port.toString()) }
    var user by rememberSaveable { mutableStateOf(saved.user) }
    var password by rememberSaveable { mutableStateOf(saved.password) }
    var tailscale by rememberSaveable { mutableStateOf(if (onlyTailscale) saved.host else saved.tailscale) }
    var found by remember { mutableStateOf(emptyList<Finder.Found>()) }
    var searching by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }
    val field = Modifier.fillMaxWidth().padding(horizontal = 16.dp)

    LaunchedEffect(round) {
        searching = true
        found = emptyList()
        val results = java.util.concurrent.ConcurrentHashMap<String, Finder.Found>()
        val job = launch(Dispatchers.IO) {
            Finder.search(ctx.applicationContext, 6235, Server.known()) { results[it.host] = it }
        }
        // L'elenco si aggiorna man mano che arrivano le risposte
        while (job.isActive) {
            delay(300)
            found = results.values.sortedBy { it.name.lowercase() }
        }
        found = results.values.sortedBy { it.name.lowercase() }
        searching = false
    }

    MLGroup("1. Scegli il dispositivo") {
        found.forEach { f ->
            MLNavRow(
                f.name, (if (f.viaTailscale) "Tailscale · " else "Rete locale · ") + f.host,
                icon = if (f.viaTailscale) Icons.Outlined.VpnKey else Icons.Outlined.Dns,
                trailing = { if (f.host == host || f.host == tailscale) Icon(Icons.Filled.CheckCircle, "Scelto", tint = MaterialTheme.colorScheme.primary) },
            ) {
                port = f.port.toString()
                // L'altro indirizzo è quello di questo stesso dispositivo, se lo si conosce
                if (f.viaTailscale) {
                    if (f.name != Server.name()) host = ""
                    tailscale = f.host
                } else {
                    host = f.host
                    tailscale = Server.known().firstOrNull { it.first == f.name }?.second
                        ?: tailscale.takeIf { f.name == Server.name() }.orEmpty()
                }
            }
        }
        MLNavRow(
            if (searching) "Ricerca in corso…" else "Cerca di nuovo",
            if (found.isEmpty() && !searching) "Nessuno: accendi l'Accesso da rete in MLFileManager sull'altro dispositivo" else null,
            trailing = { if (searching) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) },
        ) { if (!searching) round++ }
    }

    Step("2. Indirizzi")
    OutlinedTextField(
        host, { host = it.replace('\n', ' ').trim() }, field, singleLine = true,
        isError = wrong(host), supportingText = if (wrong(host)) ({ Text("Indirizzo non valido: 4 numeri separati da punti") }) else null,
        label = { Text("IP normale (rete di casa)") }, placeholder = { Text("es. 192.168.1.20") },
    )
    OutlinedTextField(
        tailscale, { tailscale = it.replace('\n', ' ').trim() }, field, singleLine = true,
        isError = wrong(tailscale), supportingText = if (wrong(tailscale)) ({ Text("Indirizzo non valido: 4 numeri separati da punti") }) else null,
        label = { Text("IP Tailscale (fuori casa)") }, placeholder = { Text("es. 100.x.y.z") },
    )
    OutlinedTextField(
        port, { port = it.filter(Char::isDigit) }, field, label = { Text("Porta") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    val app = ctx.packageManager.getLaunchIntentForPackage("com.tailscale.ipn")
    if (app != null) TextButton({ ctx.startActivity(app) }, field) { Text("Apri Tailscale per copiare l'IP") }

    Step("3. Accesso")
    OutlinedTextField(user, { user = it.trim() }, field, label = { Text("Nome utente") }, singleLine = true)
    OutlinedTextField(
        password, { password = it }, field, label = { Text("Password") }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
    Button(
        // Basta uno dei due indirizzi
        onClick = {
            val home = cleanAddress(host)
            val away = cleanAddress(tailscale)
            val first = home.ifBlank { away }
            onSave(ServerConfig(first, port.toIntOrNull() ?: 6235, user, password, if (first == away) "" else away, saved.folder))
        },
        enabled = (host.isNotBlank() || tailscale.isNotBlank()) && !wrong(host) && !wrong(tailscale),
        modifier = field,
    ) { Text("Salva") }
}
