package com.agrim.focuslock

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Strict mode's escape hatch: a 30 second wait and a written reason, which is logged in Stats. */
@Composable
fun EmergencyExitDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var secs by remember { mutableIntStateOf(30) }
    var reason by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (secs > 0) {
            delay(1000)
            secs--
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Emergency exit") },
        text = {
            Column {
                if (secs > 0) {
                    Text("Wait ${secs}s. Is this really worth ending your session?")
                } else {
                    Text("Why are you quitting? (at least 10 characters). It will show in your stats.")
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it.take(120) },
                        minLines = 2
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = secs == 0 && reason.trim().length >= 10,
                onClick = { onConfirm(reason.trim()) }
            ) { Text("End session") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep going") } }
    )
}
