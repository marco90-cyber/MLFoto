package com.marco90.mlfoto.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.marco90.mlfoto.backup.Backup
import com.marco90.mlfoto.data.HomeFolders
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.Photo

/** Una riga dell'albero: [leaves] sono le cartelle con file che stanno sotto. */
private data class Entry(val name: String, val prefix: String, val leaves: List<String>, val count: Int, val folder: Boolean)

/** Le sottocartelle di [prefix]; le catene di cartelle vuote (Android/media/…) si uniscono. */
private fun entries(counts: Map<String, Int>, prefix: String): List<Entry> {
    val under = counts.keys.filter { it.startsWith(prefix) && it != prefix }
    val folders = under.groupBy { it.removePrefix(prefix).substringBefore('/') }.map { (first, paths) ->
        var name = first
        var full = "$prefix$first/"
        while (full !in counts) {
            val next = paths.map { it.removePrefix(full).substringBefore('/') }.distinct()
            if (next.size != 1) break
            name += "/${next[0]}"
            full += "${next[0]}/"
        }
        Entry(name, full, paths, paths.sumOf { counts.getValue(it) }, folder = true)
    }.sortedWith(compareBy<Entry> { it.prefix != "DCIM/" }.thenBy { it.name.lowercase() })
    val own = counts[prefix]
    return if (prefix.isNotEmpty() && own != null) folders + Entry("File in questa cartella", prefix, listOf(prefix), own, folder = false)
    else folders
}

@Composable
private fun LocalTree(
    photos: List<Photo>,
    checked: (String) -> Boolean,
    onCheck: (List<String>, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    note: (String) -> String? = { null },
) {
    var prefix by rememberSaveable { mutableStateOf("") }
    val counts = remember(photos) { photos.filter { it.path.isNotEmpty() }.groupingBy { it.path }.eachCount() }
    val list = remember(counts, prefix) { entries(counts, prefix) }
    fun up(keep: Int) {
        val parts = prefix.split('/').filter { it.isNotEmpty() }.take(keep)
        prefix = if (parts.isEmpty()) "" else parts.joinToString("/", postfix = "/")
    }
    BackHandler(enabled = prefix.isNotEmpty()) { up(prefix.count { it == '/' } - 1) }

    Column(modifier) {
        Crumbs("Telefono", prefix, ::up)
        LazyColumn(Modifier.fillMaxSize()) {
            items(list, key = { "${it.folder}|${it.prefix}" }) { e ->
                val on = e.leaves.count(checked)
                val state = when (on) {
                    0 -> ToggleableState.Off
                    e.leaves.size -> ToggleableState.On
                    else -> ToggleableState.Indeterminate
                }
                val toggle = { onCheck(e.leaves, state != ToggleableState.On) }
                FileRow(
                    e.name,
                    listOfNotNull(if (e.count == 1) "1 file" else "${e.count} file", note(e.prefix)).joinToString(" · "),
                    leading = { if (e.folder) FolderIcon() else Icon(Icons.Outlined.Image, null) },
                    trailing = { TriStateCheckbox(state, toggle) },
                ) {
                    // Toccando il nome si entra, se dentro c'è qualcosa da scegliere
                    if (e.folder && e.leaves.any { it != e.prefix }) prefix = e.prefix else toggle()
                }
            }
        }
    }
}

@Composable
private fun Chips(options: List<Triple<String, Boolean, () -> Unit>>) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (label, selected, onClick) -> FilterChip(selected, onClick, { Text(label) }) }
    }
}

/** Le cartelle mostrate nella Home. */
@Composable
fun HomeFoldersScreen(nav: Nav) {
    val photos by Library.photos.collectAsState()
    val list = photos.orEmpty()
    val all = HomeFolders.all
    val camera = HomeFolders.camera
    val extra = HomeFolders.extra
    fun checked(path: String) = all || (camera && HomeFolders.isCamera(path)) || path in extra
    val onlyCamera = !all && camera && extra.isEmpty()

    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        FileBar("Cartelle nella Home", { nav.pop() })
        Chips(
            listOf(
                Triple("Tutte", all) { HomeFolders.set(true, extra) },
                Triple("Solo DCIM", onlyCamera) { HomeFolders.set(false, emptySet(), camera = true) },
                Triple("Scelte da me", !all && !onlyCamera) { HomeFolders.set(false, extra) },
            )
        )
        LocalTree(
            list, ::checked,
            onCheck = { leaves, on ->
                val paths = list.map { it.path }.filter { it.isNotEmpty() }.toSet()
                val now = paths.filter(::checked).toSet()
                val next = if (on) now + leaves else now - leaves.toSet()
                val whole = paths.filter(HomeFolders::isCamera).all { it in next }
                HomeFolders.set(false, if (whole) next.filterNot(HomeFolders::isCamera).toSet() else next, camera = whole)
            },
            modifier = Modifier.weight(1f),
        )
    }
}

/** Le cartelle copiate dal backup. */
@Composable
fun BackupFoldersScreen(nav: Nav) {
    val photos by Library.photos.collectAsState()
    val c by Backup.config.collectAsState()
    val list = photos.orEmpty()
    // Quali cartelle hanno foto e quali video, per sapere cosa è già compreso
    val kinds = remember(list) { list.groupBy { it.path }.mapValues { (_, files) -> files.map { it.video }.toSet() } }
    fun automatic(path: String) = kinds[path].orEmpty().any { Backup.automatic(c, path, it) }
    fun checked(path: String) = path in c.albums || (path !in c.excluded && automatic(path))

    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        FileBar("Cartelle da salvare", { nav.pop() })
        Chips(
            listOf(
                Triple("Solo DCIM", c.photos && c.videos && c.albums.isEmpty() && c.excluded.isEmpty()) {
                    Backup.update { it.copy(photos = true, videos = true, albums = emptySet(), excluded = emptySet()) }
                },
            )
        )
        Text(
            "Spunta le cartelle da copiare sul server.",
            Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall,
        )
        LocalTree(
            list, ::checked,
            onCheck = { leaves, on ->
                Backup.update { old ->
                    if (on) old.copy(albums = old.albums + leaves.filterNot(::automatic), excluded = old.excluded - leaves.toSet())
                    else old.copy(albums = old.albums - leaves.toSet(), excluded = old.excluded + leaves.filter(::automatic))
                }
            },
            modifier = Modifier.weight(1f),
        )
    }
}
