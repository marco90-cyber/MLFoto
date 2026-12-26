package com.marco90.mlfoto.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.marco.mltheme.MLTheme
import com.marco90.mlfoto.AppUpdateHost
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.Server
import com.marco90.mlfoto.data.ServerItem

/** Le schermate (una pila: Indietro torna alla precedente). */
sealed interface Screen {
    data object Home : Screen
    data class Folder(val bucketId: Long, val title: String) : Screen
    data class Album(val name: String) : Screen
    data class Viewer(val ids: List<Long>, val index: Int) : Screen
    data class Editor(val id: Long) : Screen
    data object Settings : Screen
    data object Trash : Screen
    data object Map : Screen
    data class Selection(val title: String, val ids: List<Long>) : Screen
    data object Duplicates : Screen
    data object ServerSettings : Screen
    data class ServerFolder(val path: String) : Screen
    data class ServerFile(val item: ServerItem) : Screen
    data class Sphere(val id: Long) : Screen
}

class Nav(private val stack: MutableList<Screen>, private val onExit: () -> Unit) {
    var tab by mutableIntStateOf(0)
    fun push(s: Screen) { stack.add(s) }
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) else onExit() }
}

private fun Context.has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

fun Context.canRead() = if (Build.VERSION.SDK_INT >= 33) {
    has(Manifest.permission.READ_MEDIA_IMAGES) || has(Manifest.permission.READ_MEDIA_VIDEO) ||
        (Build.VERSION.SDK_INT >= 34 && has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
} else has(Manifest.permission.READ_EXTERNAL_STORAGE)

private fun permissions(): Array<String> = buildList {
    if (Build.VERSION.SDK_INT >= 33) {
        add(Manifest.permission.READ_MEDIA_IMAGES)
        add(Manifest.permission.READ_MEDIA_VIDEO)
        if (Build.VERSION.SDK_INT >= 34) add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    } else add(Manifest.permission.READ_EXTERNAL_STORAGE)
    add(Manifest.permission.ACCESS_MEDIA_LOCATION)
}.toTypedArray()

@Composable
fun AppRoot() {
    MLTheme {
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
            val ctx = LocalContext.current
            var resumed by remember { mutableIntStateOf(0) }
            val owner = LocalLifecycleOwner.current
            DisposableEffect(owner) {
                val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) resumed++ }
                owner.lifecycle.addObserver(obs)
                onDispose { owner.lifecycle.removeObserver(obs) }
            }
            val granted = remember(resumed) { ctx.canRead() }
            if (!granted) {
                PermissionScreen { resumed++ }
            } else {
                LaunchedEffect(resumed) {
                    Library.reload()
                    Server.check()
                }
                Content()
            }
            AppUpdateHost()
        }
    }
}

@Composable
fun Content(start: Screen = Screen.Home, onExit: () -> Unit = {}) {
    val stack = remember { mutableStateListOf(start) }
    val nav = remember { Nav(stack, onExit) }
    val holder = rememberSaveableStateHolder()
    BackHandler(enabled = stack.size > 1) { nav.pop() }
    val current = stack.last()
    // Il visualizzatore si apre sopra la schermata precedente, che resta disegnata sotto
    val overlay = current is Screen.Viewer && stack.size > 1
    val below = if (overlay) stack.size - 2 else stack.lastIndex
    Box(Modifier.fillMaxSize()) {
        key(below, stack[below]) {
            holder.SaveableStateProvider("${below + 1}:${stack[below].hashCode()}") { Page(nav, stack[below]) }
        }
        if (current is Screen.Viewer && overlay) {
            key(stack.size, current) {
                holder.SaveableStateProvider("${stack.size}:${current.hashCode()}") { ViewerScreen(nav, current.ids, current.index) }
            }
        }
    }
}

@Composable
private fun Page(nav: Nav, current: Screen) {
        when (current) {
            Screen.Home -> Home(nav)
            is Screen.Folder -> FolderScreen(nav, current.bucketId, current.title)
            is Screen.Album -> AlbumScreen(nav, current.name)
            is Screen.Viewer -> ViewerScreen(nav, current.ids, current.index)
            is Screen.Editor -> EditorScreen(nav, current.id)
            Screen.Settings -> SettingsScreen(nav)
            Screen.Trash -> TrashScreen(nav)
            Screen.Map -> MapScreen(nav)
            is Screen.Selection -> SelectionScreen(nav, current.title, current.ids)
            Screen.Duplicates -> DuplicatesScreen(nav)
            Screen.ServerSettings -> ServerSettingsScreen(nav)
            is Screen.ServerFolder -> ServerScreen(nav, current.path)
            is Screen.ServerFile -> ServerFileScreen(nav, current.item)
            is Screen.Sphere -> SphereScreen(nav, current.id)
        }
}

@Composable
private fun Home(nav: Nav) {
    BackHandler(enabled = nav.tab != 0) { nav.tab = 0 }
    Scaffold(
        bottomBar = {
            NavigationBar {
                listOf(
                    "Foto" to Icons.Outlined.PhotoLibrary,
                    "Album" to Icons.Outlined.PhotoAlbum,
                    "Cerca" to Icons.Outlined.Search,
                ).forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(selected = nav.tab == i, onClick = { nav.tab = i }, icon = { Icon(icon, null) }, label = { Text(label) })
                }
            }
        }
    ) { pad ->
        val inside = Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding())
        Surface(inside) {
            when (nav.tab) {
                0 -> TimelineScreen(nav)
                1 -> AlbumsScreen(nav)
                else -> SearchScreen(nav)
            }
        }
    }
}

@Composable
private fun PermissionScreen(onResult: () -> Unit) {
    val ctx = LocalContext.current
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        asked = true
        onResult()
    }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Outlined.PhotoLibrary, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("Benvenuto in MLFoto", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        Text(
            "Per mostrare foto e video serve il permesso di accedervi. La posizione salvata nelle foto serve per cercarle per luogo.",
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = { ask.launch(permissions()) }) { Text("Consenti l'accesso") }
        if (asked) TextButton(onClick = {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
        }) { Text("Apri le impostazioni dell'app") }
    }
}

private const val FILE_MANAGER = "com.marco90.mlfilemanager"

/** Apre la pagina di backup di MLFileManager; false se non è installato. */
fun openBackup(ctx: Context): Boolean = try {
    ctx.startActivity(
        Intent(Intent.ACTION_MAIN)
            .setClassName(FILE_MANAGER, "$FILE_MANAGER.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("mlapps.open", "backup")
    )
    true
} catch (_: Exception) {
    false
}

@Composable
fun MissingFileManagerDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Serve MLFileManager") },
        text = { Text("Il backup delle foto lo fa MLFileManager. Installalo e poi torna qui.") },
        confirmButton = {
            Button(onClick = {
                onClose()
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/marco90-cyber/MLFileManager/releases/latest")))
            }) { Text("Scarica") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Chiudi") } },
    )
}
