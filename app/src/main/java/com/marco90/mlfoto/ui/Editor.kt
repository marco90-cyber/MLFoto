package com.marco90.mlfoto.ui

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
import androidx.compose.material.icons.outlined.PhotoSizeSelectLarge
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
    "Misura" to Icons.Outlined.PhotoSizeSelectLarge,
)
private val colors = listOf(Color.White, Color.Black, Color.Red, Color(0xFFFFC83D), Color(0xFF34C759), Color(0xFF2B7BFF), Color(0xFFB04DFF))

/** Ritaglio, regolazioni, filtri, disegno e misura. Salva sempre una copia. */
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
    val shown = remember(base, edit.degrees, edit.flip) { base?.let { Editing.transform(it, edit.degrees, edit.flip) } }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ nav.pop() }) { Icon(Icons.Filled.Close, "Annulla", tint = Color.White) }
            Box(Modifier.weight(1f))
            IconButton({ edit = Edit() }, enabled = edit != Edit()) { Icon(Icons.Outlined.RestartAlt, "Ripristina", tint = Color.White) }
            Button(
                enabled = edit != Edit() && !saving && photo != null && shown != null,
                onClick = {
                    saving = true
                    scope.launch {
                        val error = withContext(Dispatchers.IO) {
                            try {
                                Editing.save(ctx.applicationContext, photo!!, edit)
                                null
                            } catch (e: Throwable) {
                                e.message ?: e.javaClass.simpleName
                            }
                        }
                        saving = false
                        Toast.makeText(ctx, error?.let { "Non salvata: $it" } ?: "Copia salvata in DCIM/MLFoto", Toast.LENGTH_LONG).show()
                        if (error == null) {
                            Library.reload()
                            nav.pop()
                        }
                    }
                },
            ) { Text("Salva copia") }
        }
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
                    0 -> Modifier.pointerInput(area) {
                        detectDragGestures(
                            onDragStart = { at ->
                                val corners = corners(area, edit.crop)
                                val nearest = corners.indices.minBy { (corners[it] - at).getDistance() }
                                handle = if ((corners[nearest] - at).getDistance() < 48.dp.toPx()) nearest else 4
                            },
                            onDrag = { change, drag ->
                                change.consume()
                                edit = edit.copy(crop = move(edit.crop, handle, drag.x / area.width, drag.y / area.height))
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
        Column(Modifier.fillMaxWidth().height(150.dp).padding(horizontal = 16.dp), verticalArrangement = Arrangement.Center) {
            when (tool) {
                0 -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton({ edit = edit.copy(degrees = (edit.degrees + 90) % 360, crop = Crop(), lines = emptyList()) }) {
                        Icon(Icons.Outlined.RotateRight, null)
                        Text(" Ruota")
                    }
                    TextButton({ edit = edit.copy(flip = !edit.flip, crop = Crop(), lines = emptyList()) }) {
                        Icon(Icons.Outlined.Flip, null)
                        Text(" Specchia")
                    }
                }
                1 -> {
                    Adjust("Luminosità", edit.brightness) { edit = edit.copy(brightness = it) }
                    Adjust("Contrasto", edit.contrast) { edit = edit.copy(contrast = it) }
                    Adjust("Colore", edit.saturation) { edit = edit.copy(saturation = it) }
                }
                2 -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Editing.filters.forEachIndexed { i, name ->
                        FilterChip(selected = edit.filter == i, onClick = { edit = edit.copy(filter = i) }, label = { Text(name) })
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
                else -> {
                    Text("Lato della copia rispetto all'originale", color = Color.White)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(100, 75, 50, 25).forEach {
                            FilterChip(selected = edit.scale == it, onClick = { edit = edit.copy(scale = it) }, label = { Text("$it%") })
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            tools.forEachIndexed { i, (name, icon) ->
                val tint = if (tool == i) MaterialTheme.colorScheme.primary else Color.White
                Column(Modifier.clickable { tool = i }.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(icon, null, tint = tint)
                    Text(name, color = tint, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun Adjust(label: String, value: Float, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(84.dp))
        Slider(value, onChange, valueRange = -1f..1f, modifier = Modifier.weight(1f))
        Text("${(value * 100).roundToInt()}", color = Color.White, modifier = Modifier.width(40.dp).padding(start = 8.dp))
    }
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
