package com.marco90.mlfoto.ui

import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import com.marco90.mlfoto.backup.RemoteDelete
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
    data object Backup : Screen
    data object Cloud : Screen
    data object Trash : Screen
    data object DeviceFolders : Screen
    data object PickHome : Screen
    data object PickBackup : Screen
    data object Queue : Screen
    data object PickServer : Screen
    data object Map : Screen
    data class Selection(val title: String, val ids: List<Long>) : Screen
    data object Duplicates : Screen
    data object ServerSettings : Screen
    data class ServerFolder(val path: String) : Screen
    data class ServerFile(val item: ServerItem) : Screen
    data class Sphere(val id: Long) : Screen
    data class Slideshow(val ids: List<Long>, val index: Int = 0) : Screen
    data class SmartFolder(val name: String) : Screen
}

class Nav(private val stack: MutableList<Screen>, private val onExit: () -> Unit) {
    var tab by mutableIntStateOf(0)
    /** Ci sono foto selezionate: la barra in basso lascia il posto a quella delle azioni. */
    var selecting by mutableStateOf(false)
    fun push(s: Screen) { stack.add(s) }
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) else onExit() }
}

private fun Context.has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

fun Context.canRead() = if (Build.VERSION.SDK_INT >= 33) {
    has(Manifest.permission.READ_MEDIA_IMAGES) || has(Manifest.permission.READ_MEDIA_VIDEO) ||
        (Build.VERSION.SDK_INT >= 34 && has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
} else has(Manifest.permission.READ_EXTERNAL_STORAGE)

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
            var welcomed by remember { mutableStateOf(ctx.welcomeDone()) }
            if (!granted || !welcomed) {
                WelcomeScreen(resumed, onChange = { resumed++ }) {
                    ctx.setWelcomeDone()
                    welcomed = true
                }
            } else {
                LaunchedEffect(resumed) {
                    Library.reload()
                    Server.check()
                    RemoteDelete.retry()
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
    // Indietro predittivo: mentre si trascina dal bordo la pagina si rimpicciolisce e sotto si vede la precedente
    var back by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = stack.size > 1) { events ->
        try {
            events.collect { back = it.progress }
            nav.pop()
        } catch (_: CancellationException) {
        } finally {
            back = 0f
        }
    }
    Box(Modifier.fillMaxSize()) {
        // Il visualizzatore si apre sopra la schermata precedente, che resta disegnata sotto
        val overlay = stack.last() is Screen.Viewer && stack.size > 1
        val peek = back > 0f && stack.size > 1
        val shown = if (overlay || peek) listOf(stack.lastIndex - 1, stack.lastIndex) else listOf(stack.lastIndex)
        shown.forEach { i ->
            val screen = stack[i]
            key(i, screen) {
                val top = i == stack.lastIndex
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        if (top && !overlay && back > 0f) {
                            scaleX = 1f - 0.12f * back
                            scaleY = scaleX
                            shape = RoundedCornerShape(32.dp)
                            clip = true
                        }
                    }.background(if (screen is Screen.Viewer && i > 0) Color.Transparent else MaterialTheme.colorScheme.surface)
                ) {
                    holder.SaveableStateProvider("${i + 1}:${screen.hashCode()}") { Page(nav, screen) }
                }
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
            Screen.Backup -> BackupScreen(nav)
            Screen.Cloud -> CloudScreen(nav)
            Screen.Trash -> TrashScreen(nav)
            Screen.DeviceFolders -> DeviceFoldersScreen(nav)
            Screen.PickHome -> HomeFoldersScreen(nav)
            Screen.PickBackup -> BackupFoldersScreen(nav)
            Screen.Queue -> QueueScreen(nav)
            Screen.PickServer -> ServerPickScreen(nav)
            Screen.Map -> MapScreen(nav)
            is Screen.Selection -> SelectionScreen(nav, current.title, current.ids)
            Screen.Duplicates -> DuplicatesScreen(nav)
            Screen.ServerSettings -> ServerSettingsScreen(nav)
            is Screen.ServerFolder -> ServerScreen(nav, current.path)
            is Screen.ServerFile -> ServerFileScreen(nav, current.item)
            is Screen.Sphere -> SphereScreen(nav, current.id)
            is Screen.Slideshow -> SlideshowScreen(nav, current.ids, current.index)
            is Screen.SmartFolder -> SmartAlbumScreen(nav, current.name)
        }
}

@Composable
private fun Home(nav: Nav) {
    BackHandler(enabled = nav.tab != 0) { nav.tab = 0 }
    Scaffold(
        bottomBar = { if (!nav.selecting) FloatingBar(nav) else Spacer(Modifier.navigationBarsPadding()) }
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
private fun FloatingBar(nav: Nav) {
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 3.dp) {
            Row(Modifier.padding(6.dp)) {
                Tab("Foto", Icons.Outlined.PhotoLibrary, nav.tab == 0) { nav.tab = 0 }
                Tab("Raccolte", Icons.Outlined.PhotoAlbum, nav.tab == 1) { nav.tab = 1 }
            }
        }
        Surface(
            onClick = { nav.tab = 2 },
            shape = CircleShape,
            color = if (nav.tab == 2) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 3.dp,
        ) {
            Icon(Icons.Outlined.Search, "Cerca", Modifier.padding(18.dp))
        }
    }
}

@Composable
private fun Tab(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null)
            Text(label, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
        }
    }
}
