package com.marco90.mlfoto.ui

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.BrightnessMedium
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.marco90.mlfoto.data.Crop
import com.marco90.mlfoto.data.Editing
import com.marco90.mlfoto.data.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Ritaglio, rotazione e luminosità. Salva sempre una copia. */
@Composable
fun EditorScreen(nav: Nav, id: Long) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val photos by Library.photos.collectAsState()
    val photo = remember(id) { photos?.firstOrNull { it.id == id } }
    var base by remember { mutableStateOf<Bitmap?>(null) }
    var degrees by remember { mutableIntStateOf(0) }
    var crop by remember { mutableStateOf(Crop()) }
    var brightness by remember { mutableFloatStateOf(0f) }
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
    val shown = remember(base, degrees) { base?.let { Editing.rotate(it, degrees) } }
    val changed = degrees != 0 || crop != Crop() || brightness != 0f

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ nav.pop() }) { Icon(Icons.Filled.Close, "Annulla", tint = Color.White) }
            Box(Modifier.weight(1f))
            Button(
                enabled = changed && !saving && photo != null && shown != null,
                onClick = {
                    saving = true
                    scope.launch {
                        val error = withContext(Dispatchers.IO) {
                            try {
                                Editing.save(ctx.applicationContext, photo!!, degrees, crop, brightness)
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
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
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
                Canvas(
                    Modifier.fillMaxSize().pointerInput(area) {
                        detectDragGestures(
                            onDragStart = { at ->
                                val corners = corners(area, crop)
                                val nearest = corners.indices.minBy { (corners[it] - at).getDistance() }
                                handle = if ((corners[nearest] - at).getDistance() < 48.dp.toPx()) nearest else 4
                            },
                            onDrag = { change, drag ->
                                change.consume()
                                crop = move(crop, handle, drag.x / area.width, drag.y / area.height)
                            },
                        )
                    }
                ) {
                    drawImage(
                        image,
                        dstOffset = IntOffset(area.left.roundToInt(), area.top.roundToInt()),
                        dstSize = IntSize(area.width.roundToInt(), area.height.roundToInt()),
                        colorFilter = ColorFilter.colorMatrix(ColorMatrix(Editing.brightnessMatrix(brightness))),
                    )
                    val c = corners(area, crop)
                    val tl = c[0]
                    val br = c[2]
                    val shade = Color(0x99000000)
                    drawRect(shade, area.topLeft, Size(area.width, tl.y - area.top))
                    drawRect(shade, Offset(area.left, br.y), Size(area.width, area.bottom - br.y))
                    drawRect(shade, Offset(area.left, tl.y), Size(tl.x - area.left, br.y - tl.y))
                    drawRect(shade, Offset(br.x, tl.y), Size(area.right - br.x, br.y - tl.y))
                    drawRect(Color.White, tl, Size(br.x - tl.x, br.y - tl.y), style = Stroke(2.dp.toPx()))
                    c.forEach { drawCircle(Color.White, 9.dp.toPx(), it) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.BrightnessMedium, "Luminosità", tint = Color.White)
            Slider(brightness, { brightness = it }, valueRange = -1f..1f, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
            Text("${(brightness * 100).roundToInt()}", color = Color.White)
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton({ degrees = (degrees + 90) % 360; crop = Crop() }) {
                Icon(Icons.Outlined.RotateRight, null)
                Text(" Ruota")
            }
            TextButton({ degrees = 0; crop = Crop(); brightness = 0f }) {
                Icon(Icons.Outlined.RestartAlt, null)
                Text(" Ripristina")
            }
        }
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
