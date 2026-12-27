package com.marco90.mlfoto.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.marco.mltheme.MLSwitchRow
import com.marco90.mlfoto.backup.RemoteDelete

@Composable
fun DeleteOnServerRow() {
    val on by RemoteDelete.enabled.collectAsState()
    val waiting by RemoteDelete.waiting.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    MLSwitchRow(
        "Cancella anche sul server",
        when {
            waiting > 0 -> "$waiting file in attesa del server"
            on -> "Quando elimini per sempre una foto"
            else -> "Spento: sul server resta tutto"
        },
        on, icon = Icons.Outlined.DeleteForever,
    ) { wanted -> if (wanted) confirm = true else RemoteDelete.set(false) }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Cancellare anche sul server?") },
        text = {
            Text(
                "Quando elimini per sempre una foto dal cestino di MLFoto, viene cancellata anche la copia sul server. " +
                    "Non si può recuperare. Le foto eliminate da altre app restano sul server."
            )
        },
        confirmButton = { TextButton({ confirm = false; RemoteDelete.set(true) }) { Text("Attiva") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Annulla") } },
    )
}
