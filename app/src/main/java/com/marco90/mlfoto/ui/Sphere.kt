package com.marco90.mlfoto.ui

import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.marco90.mlfoto.data.Editing
import com.marco90.mlfoto.data.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI

/** Disegna la foto equirettangolare vista dal centro di una sfera. */
private class SphereRenderer(private val image: Bitmap) : GLSurfaceView.Renderer {
    @Volatile var yaw = 0f
    @Volatile var pitch = 0f
    @Volatile var fov = 1.4f

    private var program = 0
    private var aspect = 1f
    private val quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        position(0)
    }

    private val vertex = """
        attribute vec2 p;
        varying vec2 v;
        void main() { v = p; gl_Position = vec4(p, 0.0, 1.0); }
    """
    private val fragment = """
        #ifdef GL_FRAGMENT_PRECISION_HIGH
        precision highp float;
        #else
        precision mediump float;
        #endif
        varying vec2 v;
        uniform sampler2D tex;
        uniform float yaw, pitch, fov, aspect;
        void main() {
            float t = tan(fov / 2.0);
            vec3 d = normalize(vec3(v.x * t * aspect, v.y * t, -1.0));
            float cp = cos(pitch), sp = sin(pitch);
            d = vec3(d.x, d.y * cp - d.z * sp, d.y * sp + d.z * cp);
            float cy = cos(yaw), sy = sin(yaw);
            d = vec3(d.x * cy + d.z * sy, d.y, -d.x * sy + d.z * cy);
            float u = 0.5 + atan(d.x, -d.z) / 6.2831853;
            float h = 0.5 - asin(clamp(d.y, -1.0, 1.0)) / 3.1415927;
            gl_FragColor = texture2D(tex, vec2(fract(u), h));
        }
    """

    private fun shader(type: Int, code: String) = GLES20.glCreateShader(type).also {
        GLES20.glShaderSource(it, code)
        GLES20.glCompileShader(it)
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, shader(GLES20.GL_VERTEX_SHADER, vertex))
        GLES20.glAttachShader(program, shader(GLES20.GL_FRAGMENT_SHADER, fragment))
        GLES20.glLinkProgram(program)
        val id = IntArray(1)
        GLES20.glGenTextures(1, id, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        // lati non potenze di due: in OpenGL ES 2 va usato CLAMP_TO_EDGE
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, image, 0)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        aspect = width.toFloat() / height.coerceAtLeast(1)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glUseProgram(program)
        val p = GLES20.glGetAttribLocation(program, "p")
        GLES20.glEnableVertexAttribArray(p)
        GLES20.glVertexAttribPointer(p, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "yaw"), yaw)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "pitch"), pitch)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "fov"), fov)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "aspect"), aspect)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    fun turn(dYaw: Float, dPitch: Float) {
        yaw += dYaw
        pitch = (pitch + dPitch).coerceIn(-(PI / 2).toFloat(), (PI / 2).toFloat())
    }
}

/** Foto a 360°: si gira col dito, si ingrandisce con due dita, e segue il telefono. */
@Composable
fun SphereScreen(nav: Nav, id: Long) {
    val ctx = LocalContext.current
    val photos by Library.photos.collectAsState()
    var renderer by remember { mutableStateOf<SphereRenderer?>(null) }
    LaunchedEffect(id) {
        val p = photos?.firstOrNull { it.id == id }
        val image = withContext(Dispatchers.IO) {
            try {
                p?.let { Editing.load(ctx, it, 4096) }
            } catch (_: Throwable) {
                null
            }
        }
        if (image == null) nav.pop() else renderer = SphereRenderer(image)
    }

    Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
        val r = renderer
        if (r == null) CircularProgressIndicator() else {
            val view = remember(r) {
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(2)
                    setRenderer(r)
                }
            }
            DisposableEffect(view) {
                val sensors = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
                val listener = object : SensorEventListener {
                    private var last = 0L
                    override fun onSensorChanged(e: SensorEvent) {
                        val dt = if (last == 0L) 0f else (e.timestamp - last) / 1e9f
                        last = e.timestamp
                        r.turn(e.values[1] * dt, e.values[0] * dt)
                    }
                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                }
                sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let {
                    sensors.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME)
                }
                view.onResume()
                onDispose {
                    sensors.unregisterListener(listener)
                    view.onPause()
                }
            }
            AndroidView({ view }, Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxSize().pointerInput(r) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val perPixel = r.fov / size.height
                        r.turn(pan.x * perPixel, pan.y * perPixel)
                        r.fov = (r.fov / zoom).coerceIn(0.5f, 1.9f)
                    }
                }
            )
        }
        IconButton({ nav.pop() }, Modifier.align(Alignment.TopStart).statusBarsPadding()) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro", tint = Color.White)
        }
    }
}
