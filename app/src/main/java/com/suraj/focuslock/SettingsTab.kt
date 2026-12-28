package com.suraj.focuslock

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private const val PRIVACY = """FocusLock keeps everything on your phone. It has no internet permission, no accounts, no ads and no analytics.

Usage access: reads which app is open and how long apps were used today.

Display over other apps: shows the block and pause screens.

Accessibility (optional): checks YouTube and Instagram for the Shorts or Reels player, then goes back. It does not save or send what is on screen.

Saved on your phone: your app lists, schedules, limits, name, message, chosen sound, stats and unlock reasons. Daily history is kept for about 30 days.

Uninstalling FocusLock or clearing its storage deletes this data.

Questions: github.com/Suraj-070/focuslock/issues"""

@Composable
fun SettingsTab(modifier: Modifier, state: State, change: (Store.() -> Unit) -> Unit) {
    val context = LocalContext.current
    var disclose by remember { mutableStateOf(false) }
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

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Block Shorts and Reels", style = MaterialTheme.typography.titleMedium)
                Text("Keeps the rest of YouTube and Instagram usable. Needs Accessibility access.")
            }
            Switch(
                checked = state.shorts,
                enabled = !(state.shorts && state.locked),
                onCheckedChange = { on ->
                    if (on) { disclose = true } else { change { setShorts(false) } }
                },
            )
        }

        PersonalCard(state, change)

        TextButton(onClick = { privacy = true }) { Text("Privacy policy") }
        TextButton(onClick = { change { setOnboarded(false) } }) { Text("Run setup again") }
    }

    if (disclose) AlertDialog(
        onDismissRequest = { disclose = false },
        title = { Text("Accessibility access") },
        text = {
            Text(
                "To block Shorts and Reels, FocusLock reads the screen layout of YouTube and Instagram. " +
                    "Nothing is saved or sent. In the next screen, turn on the FocusLock blocker."
            )
        },
        confirmButton = {
            TextButton(onClick = {
                disclose = false
                change { setShorts(true) }
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }) { Text("I agree") }
        },
        dismissButton = { TextButton(onClick = { disclose = false }) { Text("Not now") } },
    )

    if (privacy) AlertDialog(
        onDismissRequest = { privacy = false },
        title = { Text("Privacy policy") },
        text = { Text(PRIVACY, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { privacy = false }) { Text("Close") } },
    )
}
