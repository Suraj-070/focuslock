package com.suraj.focuslock

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private const val PRIVACY = """FocusLock keeps everything on your phone. It has no internet permission, no accounts, no ads and no analytics.

Usage access: reads which app is open and how long apps were used today.

Display over other apps: shows the block and pause screens.

Saved on your phone: your app lists, schedules, limits, name, message, chosen sound, stats and unlock reasons. Daily history is kept for about 30 days.

Uninstalling FocusLock or clearing its storage deletes this data.

Questions: github.com/Suraj-070/focuslock/issues"""

@Composable
fun SettingsTab(modifier: Modifier, state: State, change: (Store.() -> Unit) -> Unit) {
    var privacy by remember { mutableStateOf(false) }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Appearance", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("system" to "System", "light" to "Light", "dark" to "Dark").forEach { (key, label) ->
                FilterChip(
                    selected = state.theme == key,
                    onClick = { change { setTheme(key) } },
                    label = { Text(label) },
                )
            }
        }

        PersonalCard(state, change)

        TextButton(onClick = { privacy = true }) { Text("Privacy policy") }
        TextButton(onClick = { change { setOnboarded(false) } }) { Text("Run setup again") }
    }

    if (privacy) AlertDialog(
        onDismissRequest = { privacy = false },
        title = { Text("Privacy policy") },
        text = { Text(PRIVACY, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { privacy = false }) { Text("Close") } },
    )
}
