package com.suraj.focuslock

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shown when a newer version is out. [locked] waits until strict mode is over. */
@Composable
fun UpdateCard(update: Update, locked: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<Float?>(null) }
    var failed by remember { mutableStateOf(false) }

    Tile {
        Label("${update.name.ifBlank { "A new version" }} is ready")
        if (update.notes.isNotBlank()) Text(update.notes.take(300), color = Muted)
        val now = progress
        if (now != null) LinearProgressIndicator(progress = { now }, modifier = Modifier.fillMaxWidth())
        if (failed) Text("The download failed. Check your internet and try again.", color = Muted)
        if (locked) Text("You can update when strict mode ends.", color = Muted)
        PrimaryButton(
            if (now != null) "Downloading" else "Download and install",
            enabled = now == null && !locked,
        ) {
            failed = false
            progress = 0f
            scope.launch {
                val apk = withContext(Dispatchers.IO) {
                    runCatching { Updates.download(context, update) { progress = it } }.getOrNull()
                }
                progress = null
                if (apk == null) failed = true
                else failed = runCatching { Updates.install(context, apk) }.isFailure
            }
        }
    }
}
