package com.marco90.mlfoto.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.res.painterResource
import com.marco90.mlfoto.R
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.marco.mltheme.MLGroup
import com.marco.mltheme.MLNavRow

/** La schermata di benvenuto si mostra una volta sola (o se manca l'accesso alle foto). */
fun Context.welcomeDone() = getSharedPreferences("benvenuto", Context.MODE_PRIVATE).getBoolean("visto", false)

fun Context.setWelcomeDone() = getSharedPreferences("benvenuto", Context.MODE_PRIVATE).edit().putBoolean("visto", true).apply()

private fun Context.granted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

private fun photoPermissions(): List<String> =
    if (Build.VERSION.SDK_INT >= 33) buildList {
        add(Manifest.permission.READ_MEDIA_IMAGES)
        add(Manifest.permission.READ_MEDIA_VIDEO)
        if (Build.VERSION.SDK_INT >= 34) add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    } else listOf(Manifest.permission.READ_EXTERNAL_STORAGE)

/** [changed] cambia a ogni risposta o ritorno nell'app, per rileggere le spunte. */
@SuppressLint("BatteryLife")
@Composable
fun WelcomeScreen(changed: Int, onChange: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var asked by rememberSaveable { mutableStateOf(false) }
    var thenBattery by rememberSaveable { mutableStateOf(false) }

    val photos = remember(changed) { ctx.canRead() }
    val location = remember(changed) { ctx.granted(Manifest.permission.ACCESS_MEDIA_LOCATION) }
    val notify = remember(changed) { Build.VERSION.SDK_INT < 33 || ctx.granted(Manifest.permission.POST_NOTIFICATIONS) }
    val here = remember(changed) { ctx.granted(Manifest.permission.ACCESS_COARSE_LOCATION) }
    val hereList = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    val battery = remember(changed) { ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) }

    fun openBattery() {
        try {
            ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName)))
        } catch (_: Exception) {
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        asked = true
        onChange()
        if (thenBattery) {
            thenBattery = false
            openBattery()
        }
    }
    fun request(list: List<String>) = ask.launch(list.toTypedArray())

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(128.dp))
        Text("Benvenuto in MLFoto", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Bastano pochi permessi per iniziare.",
            Modifier.padding(horizontal = 32.dp), textAlign = TextAlign.Center,
        )
        MLGroup {
            Permission("Foto e video", "Necessario per mostrare la galleria", Icons.Outlined.PhotoLibrary, photos) {
                request(photoPermissions() + Manifest.permission.ACCESS_MEDIA_LOCATION)
            }
            Permission("Posizione nelle foto", "Per la mappa, la ricerca per luogo e il backup", Icons.Outlined.Place, location) {
                request(photoPermissions() + Manifest.permission.ACCESS_MEDIA_LOCATION)
            }
            Permission("Posizione attuale", "Per aprire la mappa dove ti trovi", Icons.Outlined.MyLocation, here) { request(hereList) }
            if (Build.VERSION.SDK_INT >= 33) Permission("Notifiche", "Per seguire il backup", Icons.Outlined.Notifications, notify) {
                request(listOf(Manifest.permission.POST_NOTIFICATIONS))
            }
            Permission("Lavoro in background", "Il backup non si ferma a metà", Icons.Outlined.BatteryChargingFull, battery) { openBattery() }
        }
        val missing = !photos || !location || !here || !notify || !battery
        if (missing) Button(
            onClick = {
                val list = buildList {
                    if (!photos || !location) {
                        addAll(photoPermissions())
                        add(Manifest.permission.ACCESS_MEDIA_LOCATION)
                    }
                    if (!here) addAll(hereList)
                    if (Build.VERSION.SDK_INT >= 33 && !notify) add(Manifest.permission.POST_NOTIFICATIONS)
                }
                if (list.isEmpty()) openBattery()
                else {
                    thenBattery = !battery
                    request(list)
                }
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) { Text("Consenti tutto") }
        if (photos) {
            if (missing) OutlinedButton(onDone, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Text("Continua") }
            else Button(onDone, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Text("Inizia") }
        }
        if (asked && (!photos || !location || !notify)) TextButton({
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
        }) { Text("Non compare la richiesta? Apri le impostazioni dell'app") }
    }
}

@Composable
private fun Permission(title: String, text: String, icon: ImageVector, on: Boolean, onClick: () -> Unit) {
    MLNavRow(
        title, text, icon = icon,
        trailing = {
            if (on) Icon(Icons.Filled.CheckCircle, "Concesso", tint = Color(0xFF34C759))
            else Icon(Icons.Outlined.RadioButtonUnchecked, "Da concedere", tint = MaterialTheme.colorScheme.outline)
        },
    ) { if (!on) onClick() }
}
