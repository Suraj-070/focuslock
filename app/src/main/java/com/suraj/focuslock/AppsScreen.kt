package com.suraj.focuslock

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun AppsScreen(modifier: Modifier, state: State, apps: List<AppInfo>, change: Change) {
    var search by remember { mutableStateOf("") }
    var limitFor by remember { mutableStateOf<AppInfo?>(null) }
    val shown = remember(apps, search) { apps.filter { it.name.contains(search, ignoreCase = true) } }

    Column(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(Modifier.height(8.dp))
        Heading("Apps")
        Choices(profileNames.map { it to it }, state.profile) { change { setProfile(it) } }
        Text(
            "Tick to block during focus. Pause adds a 10 second wait at any time.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Search apps (${state.blocked.size} blocked)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.pkg }) { app ->
                val blocked = app.pkg in state.blocked
                val paused = app.pkg in state.pause
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(app)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(app.name, style = MaterialTheme.typography.titleMedium)
                            TextButton(
                                onClick = { limitFor = app },
                                enabled = !state.locked,
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                Text(state.limits[app.pkg]?.let { "Limit: $it min a day" } ?: "Set daily limit")
                            }
                        }
                        FilterChip(
                            selected = paused,
                            onClick = { change { setPause(app.pkg, !paused) } },
                            label = { Text("Pause") },
                            enabled = !(paused && state.locked),
                        )
                        Checkbox(
                            checked = blocked,
                            onCheckedChange = { change { setBlocked(app.pkg, it) } },
                            enabled = !(blocked && state.strict && state.inUse(state.profile)),
                        )
                    }
                }
            }
        }
    }

    limitFor?.let { app ->
        AlertDialog(
            onDismissRequest = { limitFor = null },
            title = { Text("Daily limit for ${app.name}") },
            text = {
                Column {
                    listOf(0, 15, 30, 60, 120).forEach { m ->
                        TextButton(onClick = { change { setLimit(app.pkg, m) }; limitFor = null }) {
                            Text(if (m == 0) "No limit" else "$m minutes")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { limitFor = null }) { Text("Cancel") } },
        )
    }
}
