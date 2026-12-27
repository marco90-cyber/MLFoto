package com.marco90.mlfoto.ui

import android.os.Build
import android.app.Activity
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.RotateLeft
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import coil.imageLoader
import kotlin.math.hypot
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material.icons.outlined.PhotoFilter
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.marco90.mlfoto.data.Crop
import com.marco90.mlfoto.data.Edit
import com.marco90.mlfoto.data.Editing
import com.marco90.mlfoto.data.Library
import com.marco90.mlfoto.data.Line
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val tools = listOf(
    "Ritaglia" to Icons.Outlined.Crop,
    "Regola" to Icons.Outlined.Tune,
    "Filtri" to Icons.Outlined.PhotoFilter,
    "Disegna" to Icons.Outlined.Draw,
)
private val colors = listOf(Color.White, Color.Black, Color.Red, Color(0xFFFFC83D), Color(0xFF34C759), Color(0xFF2B7BFF), Color(0xFFB04DFF))

private val ratios = listOf("Libero" to null, "Originale" to 0f, "1:1" to 1f, "4:3" to 4f / 3, "3:4" to 3f / 4, "16:9" to 16f / 9, "9:16" to 9f / 16)
private val adjustments = listOf("Luminosità", "Contrasto", "Colore", "Calore", "Tinta", "Sbiadito", "Vignetta")

/** Ritaglio, regolazioni, filtri e disegno. Si salva una copia oppure sopra l'originale. */
@Composable
fun EditorScreen(nav: Nav, id: Long) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val photos by Library.photos.collectAsState()
    val photo = remember(id) { photos?.firstOrNull { it.id == id } }
    var base by remember { mutableStateOf<Bitmap?>(null) }
    var edit by remember { mutableStateOf(Edit()) }
    var tool by remember { mutableIntStateOf(0) }
    var color by remember { mutableStateOf(Color.Red) }
    var width by remember { mutableFloatStateOf(0.012f) }
    var saving by remember { mutableStateOf(false) }
    var ratio by remember { mutableStateOf<Float?>(null) }
    var adjust by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    DarkStatusBar()

    fun store(overwrite: Boolean) {
        saving = true
        scope.launch {
            val error = withContext(Dispatchers.IO) {
                try {
                    if (overwrite) Editing.overwrite(ctx.applicationContext, photo!!, edit)
                    else Editing.save(ctx.applicationContext, photo!!, edit)
                    null
                } catch (e: Throwable) {
                    e.message ?: e.javaClass.simpleName
                }
            }
            saving = false
            val ok = if (overwrite) "Foto salvata" else "Copia salvata in DCIM/MLFoto"
            Toast.makeText(ctx, error?.let { "Non salvata: $it" } ?: ok, Toast.LENGTH_LONG).show()
            if (error == null) {
                // Le anteprime in memoria mostrerebbero ancora la foto di prima
                ctx.imageLoader.memoryCache?.clear()
                Library.reload()
                nav.pop()
            }
        }
    }
    // Android chiede conferma prima di lasciar modificare un file scattato da un'altra app
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) store(true)
    }

    LaunchedEffect(photo) {
        if (photo == null) {
            nav.pop()
            return@LaunchedEffect
        }
        try {
            base = withContext(Dispatchers.IO) { Editing.load(ctx, photo, 1600) }
        } catch (e: Exception) {
            Toast.makeText(ctx, "Impossibile aprire la foto", Toast.LENGTH_LONG).show()
            nav.pop()
        }
    }
    val shown = remember(base, edit.degrees, edit.flip, edit.flipV) { base?.let { Editing.transform(it, edit.degrees, edit.flip, edit.flipV) } }

    // Con una sola specchiatura attiva il verso di rotazione si inverte
    fun turn(degrees: Int) {
        val d = if (edit.flip != edit.flipV) 360 - degrees else degrees
        ratio = null
        edit = edit.copy(degrees = (edit.degrees + d) % 360, crop = Crop(), lines = emptyList())
    }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ nav.pop() }, Modifier.size(56.dp)) { Icon(Icons.Filled.Close, "Annulla", Modifier.size(32.dp), tint = Color.White) }
            Box(Modifier.weight(1f))
            IconButton({ edit = Edit(); ratio = null }, Modifier.size(56.dp), enabled = edit != Edit()) {
                Icon(Icons.Outlined.RestartAlt, "Ripristina", Modifier.size(32.dp), tint = Color.White)
            }
            Box {
                Button(
                    enabled = edit != Edit() && !saving && photo != null && shown != null,
                    onClick = { menu = true },
                    contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
                    colors = ButtonDefaults.buttonColors(disabledContainerColor = Color(0xFF333333), disabledContentColor = Color(0xFF999999)),
                ) { Text("Salva", style = MaterialTheme.typography.titleMedium) }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Salva una copia") }, onClick = { menu = false; store(false) })
                    if (photo != null && Editing.canOverwrite(photo)) {
                        DropdownMenuItem(text = { Text("Sovrascrivi l'originale") }, onClick = { menu = false; confirm = true })
                    }
                }
            }
        }
        if (confirm && photo != null) AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Sovrascrivere l'originale?") },
            text = {
                Text(
                    "La foto di prima non si potrà recuperare. La \"foto in movimento\" si perde." +
                        if (Build.VERSION.SDK_INT < 34 || edit.filter == 20) " Si perde anche la luminosità HDR." else ""
                )
            },
            confirmButton = {
                TextButton({
                    confirm = false
                    permission.launch(IntentSenderRequest.Builder(MediaStore.createWriteRequest(ctx.contentResolver, listOf(photo.uri)).intentSender).build())
                }) { Text("Sovrascrivi") }
            },
            dismissButton = { TextButton({ confirm = false }) { Text("Annulla") } },
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
            val bitmap = shown
            if (bitmap == null || saving) {
                CircularProgressIndicator()
            } else {
                val image = remember(bitmap) { bitmap.asImageBitmap() }
                val boxW = constraints.maxWidth.toFloat()
                val boxH = constraints.maxHeight.toFloat()
                val k = minOf(boxW / bitmap.width, boxH / bitmap.height)
                val w = bitmap.width * k
                val h = bitmap.height * k
                val area = Rect(Offset((boxW - w) / 2, (boxH - h) / 2), Size(w, h))
                // 0..3 = angoli (in alto a sinistra, in senso orario), 4 = sposta tutto
                var handle by remember { mutableIntStateOf(4) }
                val gestures = when (tool) {
                    0 -> Modifier.pointerInput(area, ratio) {
                        detectDragGestures(
                            onDragStart = { at ->
                                val corners = corners(area, edit.crop)
                                val nearest = corners.indices.minBy { (corners[it] - at).getDistance() }
                                handle = if ((corners[nearest] - at).getDistance() < 48.dp.toPx()) nearest else 4
                            },
                            onDrag = { change, drag ->
                                change.consume()
                                val moved = move(edit.crop, handle, drag.x / area.width, drag.y / area.height)
                                val r = ratio?.let { if (it == 0f) 1f else it / (area.width / area.height) }
                                edit = edit.copy(crop = if (r == null || handle == 4) moved else lock(moved, handle, r))
                            },
                        )
                    }
                    3 -> Modifier.pointerInput(area, color, width) {
                        fun point(o: Offset) = ((o.x - area.left) / area.width).coerceIn(0f, 1f) to ((o.y - area.top) / area.height).coerceIn(0f, 1f)
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            var line = Line(listOf(point(down.position)), color.toArgb(), width)
                            val before = edit.lines
                            edit = edit.copy(lines = before + line)
                            do {
                                val e = awaitPointerEvent()
                                e.changes.firstOrNull { it.id == down.id }?.let {
                                    line = line.copy(points = line.points + point(it.position))
                                    edit = edit.copy(lines = before + line)
                                    it.consume()
                                }
                            } while (e.changes.any { it.pressed })
                        }
                    }
                    else -> Modifier
                }
                Canvas(Modifier.fillMaxSize().then(gestures)) {
                    drawImage(
                        image,
                        dstOffset = IntOffset(area.left.roundToInt(), area.top.roundToInt()),
                        dstSize = IntSize(area.width.roundToInt(), area.height.roundToInt()),
                        colorFilter = ColorFilter.colorMatrix(ColorMatrix(Editing.matrix(edit))),
                    )
                    if (edit.vignette > 0f) {
                        val c = edit.crop
                        val at = Offset(area.left + c.left * area.width, area.top + c.top * area.height)
                        val cut = Size((c.right - c.left) * area.width, (c.bottom - c.top) * area.height)
                        drawRect(
                            Brush.radialGradient(
                                0f to Color.Transparent, 0.4f to Color.Transparent, 1f to Color.Black.copy(alpha = edit.vignette * 220 / 255),
                                center = Offset(at.x + cut.width / 2, at.y + cut.height / 2),
                                radius = hypot(cut.width / 2, cut.height / 2),
                            ),
                            at, cut,
                        )
                    }
                    val short = minOf(area.width, area.height)
                    edit.lines.forEach { line ->
                        val path = Path()
                        line.points.forEachIndexed { i, (x, y) ->
                            val px = area.left + x * area.width
                            val py = area.top + y * area.height
                            if (i == 0) path.moveTo(px, py)
                            path.lineTo(px, py)
                        }
                        drawPath(path, Color(line.color), style = Stroke(line.width * short, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                    val c = corners(area, edit.crop)
                    val tl = c[0]
                    val br = c[2]
                    val shade = Color(0x99000000)
                    drawRect(shade, area.topLeft, Size(area.width, tl.y - area.top))
                    drawRect(shade, Offset(area.left, br.y), Size(area.width, area.bottom - br.y))
                    drawRect(shade, Offset(area.left, tl.y), Size(tl.x - area.left, br.y - tl.y))
                    drawRect(shade, Offset(br.x, tl.y), Size(area.right - br.x, br.y - tl.y))
                    if (tool == 0) {
                        drawRect(Color.White, tl, Size(br.x - tl.x, br.y - tl.y), style = Stroke(2.dp.toPx()))
                        c.forEach { drawCircle(Color.White, 9.dp.toPx(), it) }
                    }
                }
            }
        }

        // Comandi dello strumento scelto
        Column(Modifier.fillMaxWidth().height(170.dp).padding(horizontal = 16.dp), verticalArrangement = Arrangement.Center) {
            when (tool) {
                0 -> {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ratios.forEach { (name, value) ->
                            Choice(name, ratio == value) {
                                ratio = value
                                val b = shown
                                if (value != null && b != null) {
                                    val r = if (value == 0f) 1f else value / (b.width.toFloat() / b.height)
                                    val w = minOf(1f, r)
                                    val h = minOf(1f, 1f / r)
                                    edit = edit.copy(crop = Crop((1 - w) / 2, (1 - h) / 2, (1 + w) / 2, (1 + h) / 2))
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Tool(Icons.Outlined.RotateLeft, "A sinistra") { turn(270) }
                        Tool(Icons.Outlined.RotateRight, "A destra") { turn(90) }
                        Tool(Icons.Outlined.Flip, "Specchia") {
                            ratio = null
                            edit = edit.copy(flip = !edit.flip, crop = Crop(), lines = emptyList())
                        }
                        Tool(Icons.Outlined.SwapVert, "Capovolgi") {
                            ratio = null
                            edit = edit.copy(flipV = !edit.flipV, crop = Crop(), lines = emptyList())
                        }
                    }
                }
                1 -> {
                    val value = when (adjust) {
                        0 -> edit.brightness
                        1 -> edit.contrast
                        2 -> edit.saturation
                        3 -> edit.warmth
                        4 -> edit.tint
                        5 -> edit.fade
                        else -> edit.vignette
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Slider(
                            value,
                            { v ->
                                edit = when (adjust) {
                                    0 -> edit.copy(brightness = v)
                                    1 -> edit.copy(contrast = v)
                                    2 -> edit.copy(saturation = v)
                                    3 -> edit.copy(warmth = v)
                                    4 -> edit.copy(tint = v)
                                    5 -> edit.copy(fade = v)
                                    else -> edit.copy(vignette = v)
                                }
                            },
                            valueRange = if (adjust >= 5) 0f..1f else -1f..1f,
                            modifier = Modifier.weight(1f),
                        )
                        Text("${(value * 100).roundToInt()}", color = Color.White, modifier = Modifier.width(44.dp).padding(start = 8.dp))
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        adjustments.forEachIndexed { i, name -> Choice(name, adjust == i) { adjust = i } }
                    }
                }
                2 -> {
                    val small = remember(shown) {
                        shown?.let {
                            val k = 160f / maxOf(it.width, it.height)
                            Bitmap.createScaledBitmap(it, (it.width * k).roundToInt().coerceAtLeast(1), (it.height * k).roundToInt().coerceAtLeast(1), true).asImageBitmap()
                        }
                    }
                    if (edit.filter != 0) Slider(edit.strength, { edit = edit.copy(strength = it) }, valueRange = 0f..1f)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(Editing.filters) { i, name ->
                            Column(
                                Modifier.clickable { edit = edit.copy(filter = i, strength = 1f) },
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                if (small != null) Image(
                                    small, name, contentScale = ContentScale.Crop,
                                    colorFilter = ColorFilter.colorMatrix(ColorMatrix(Editing.matrix(Edit(filter = i)))),
                                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(12.dp))
                                        .border(if (edit.filter == i) 3.dp else 0.dp, if (edit.filter == i) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(12.dp)),
                                )
                                Text(name, color = if (edit.filter == i) MaterialTheme.colorScheme.primary else Color.White, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                3 -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        colors.forEach {
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).background(it)
                                    .border(if (it == color) 3.dp else 1.dp, if (it == color) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                                    .clickable { color = it }
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Slider(width, { width = it }, valueRange = 0.004f..0.05f, modifier = Modifier.weight(1f))
                        IconButton({ edit = edit.copy(lines = edit.lines.dropLast(1)) }, enabled = edit.lines.isNotEmpty()) {
                            Icon(Icons.Outlined.Undo, "Annulla tratto", tint = Color.White)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            tools.forEachIndexed { i, (name, icon) ->
                val tint = if (tool == i) MaterialTheme.colorScheme.primary else Color.White
                Column(Modifier.clickable { tool = i }.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(icon, null, Modifier.size(28.dp), tint = tint)
                    Text(name, color = tint, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick, shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color(0xFF222222),
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
    ) {
        Text(label, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun Tool(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(28.dp), tint = Color.White)
        Text(label, color = Color.White, style = MaterialTheme.typography.labelMedium)
    }
}

/** Sugli sfondi scuri ora, batteria e notifiche vanno in bianco. */
@Composable
fun DarkStatusBar() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        val before = bars?.isAppearanceLightStatusBars
        bars?.isAppearanceLightStatusBars = false
        onDispose { if (before != null) bars.isAppearanceLightStatusBars = before }
    }
}

/** Riporta il ritaglio alle proporzioni scelte, tenendo fermo l'angolo opposto. [r] = larghezza/altezza in frazioni. */
private fun lock(c: Crop, handle: Int, r: Float): Crop {
    val left = handle == 0 || handle == 3
    val top = handle == 0 || handle == 1
    val maxW = if (left) c.right else 1f - c.left
    val maxH = if (top) c.bottom else 1f - c.top
    val w = minOf(c.right - c.left, maxW, maxH * r)
    val h = w / r
    return Crop(
        if (left) c.right - w else c.left,
        if (top) c.bottom - h else c.top,
        if (left) c.right else c.left + w,
        if (top) c.bottom else c.top + h,
    )
}

private fun corners(area: Rect, c: Crop): List<Offset> {
    val l = area.left + c.left * area.width
    val r = area.left + c.right * area.width
    val t = area.top + c.top * area.height
    val b = area.top + c.bottom * area.height
    return listOf(Offset(l, t), Offset(r, t), Offset(r, b), Offset(l, b))
}

private fun move(c: Crop, handle: Int, dx: Float, dy: Float): Crop {
    val min = 0.1f
    if (handle == 4) {
        val x = dx.coerceIn(-c.left, 1f - c.right)
        val y = dy.coerceIn(-c.top, 1f - c.bottom)
        return Crop(c.left + x, c.top + y, c.right + x, c.bottom + y)
    }
    var n = c
    n = if (handle == 0 || handle == 3) n.copy(left = (c.left + dx).coerceIn(0f, maxOf(0f, c.right - min)))
    else n.copy(right = (c.right + dx).coerceIn(minOf(1f, c.left + min), 1f))
    n = if (handle == 0 || handle == 1) n.copy(top = (c.top + dy).coerceIn(0f, maxOf(0f, c.bottom - min)))
    else n.copy(bottom = (c.bottom + dy).coerceIn(minOf(1f, c.top + min), 1f))
    return n
}
