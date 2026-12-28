package com.suraj.focuslock

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val tabs = listOf("Focus" to "◎", "Apps" to "▦", "Schedule" to "◷", "Stats" to "★")

@Composable
fun FocusApp(resumes: Int) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val colors = when {
        Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }

    val store = remember { Store(context) }
    var revision by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    var tab by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); tick++ } }

    val state = remember(revision, tick, resumes) { store.state() }
    val apps by produceState(emptyList<AppInfo>(), resumes) {
        value = withContext(Dispatchers.IO) { Apps.load(context) }
    }
    val change: (Store.() -> Unit) -> Unit = { action ->
        store.action()
        revision++
        BlockerService.sync(context)
    }

    MaterialTheme(colorScheme = colors) {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    tabs.forEachIndexed { i, (label, symbol) ->
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { tab = i },
                            icon = { Text(symbol) },
                            label = { Text(label) },
                        )
                    }
                }
            }
        ) { padding ->
            val modifier = Modifier.padding(padding).fillMaxSize()
            when (tab) {
                0 -> FocusTab(modifier, state, resumes, tick, change)
                1 -> AppsTab(modifier, state, apps, change)
                2 -> ScheduleTab(modifier, state, change)
                else -> StatsTab(modifier, state)
            }
        }
    }
}

@Composable
private fun FocusTab(
    modifier: Modifier,
    state: State,
    resumes: Int,
    tick: Int,
    change: (Store.() -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val usageOk = remember(resumes) { Usage.hasUsageAccess(context) }
    val overlayOk = remember(resumes) { Settings.canDrawOverlays(context) }
    var minutes by remember { mutableFloatStateOf(30f) }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("FocusLock", style = MaterialTheme.typography.headlineMedium)

        if (!usageOk) PermissionCard("Usage access", "Needed to see which app is open.") {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        if (!overlayOk) PermissionCard("Display over other apps", "Needed for the block screen.") {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                )
            )
        }

        if (state.sessionActive) {
            val left = remember(tick, state.sessionEnd) {
                ((state.sessionEnd - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
            }
            Text(
                "%d:%02d".format(left / 60, left % 60),
                style = MaterialTheme.typography.displayLarge,
            )
            Text("Focus session running")
            Button(onClick = { change { stopSession() } }, enabled = !state.strict) {
                Text(if (state.strict) "Locked by strict mode" else "Stop session")
            }
        } else {
            Text("${minutes.toInt()} minutes", style = MaterialTheme.typography.displaySmall)
            Slider(value = minutes, onValueChange = { minutes = it }, valueRange = 5f..180f, steps = 34)
            Button(
                onClick = { change { startSession(minutes.toInt()) } },
                enabled = usageOk && overlayOk && state.blocked.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Start focus") }
            if (state.blocked.isEmpty()) Text("Pick apps to block in the Apps tab first.")
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Strict mode", style = MaterialTheme.typography.titleMedium)
                Text("You can't stop or loosen rules while focusing.")
            }
            Switch(
                checked = state.strict,
                onCheckedChange = { change { setStrict(it) } },
                enabled = !state.locked,
            )
        }
    }
}

@Composable
private fun PermissionCard(title: String, why: String, grant: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(why)
            TextButton(onClick = grant) { Text("Grant") }
        }
    }
}

@Composable
private fun AppsTab(
    modifier: Modifier,
    state: State,
    apps: List<AppInfo>,
    change: (Store.() -> Unit) -> Unit,
) {
    var search by remember { mutableStateOf("") }
    var limitFor by remember { mutableStateOf<AppInfo?>(null) }
    val shown = remember(apps, search) { apps.filter { it.name.contains(search, ignoreCase = true) } }

    Column(modifier) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Search apps (${state.blocked.size} blocked)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(12.dp),
        )
        LazyColumn(Modifier.fillMaxSize()) {
            items(shown, key = { it.pkg }) { app ->
                val blocked = app.pkg in state.blocked
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(app.icon.asImageBitmap(), null, Modifier.size(40.dp))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(app.name)
                        TextButton(
                            onClick = { limitFor = app },
                            enabled = !state.locked,
                            contentPadding = PaddingValues(0.dp),
                        ) {
                            Text(state.limits[app.pkg]?.let { "Limit: $it min a day" } ?: "Set daily limit")
                        }
                    }
                    Checkbox(
                        checked = blocked,
                        onCheckedChange = { change { setBlocked(app.pkg, it) } },
                        enabled = !(blocked && state.locked),
                    )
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

private val dayNames = listOf("M", "T", "W", "T", "F", "S", "S")

private fun clock(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

@Composable
private fun ScheduleTab(modifier: Modifier, state: State, change: (Store.() -> Unit) -> Unit) {
    val context = LocalContext.current
    var days by remember { mutableStateOf(setOf(1, 2, 3, 4, 5)) }
    var start by remember { mutableIntStateOf(9 * 60) }
    var end by remember { mutableIntStateOf(12 * 60) }

    fun pick(current: Int, done: (Int) -> Unit) =
        TimePickerDialog(context, { _, h, m -> done(h * 60 + m) }, current / 60, current % 60, true).show()

    LazyColumn(
        modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("New schedule", style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                dayNames.forEachIndexed { i, name ->
                    val day = i + 1
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(name)
                        Checkbox(
                            checked = day in days,
                            onCheckedChange = { days = if (it) days + day else days - day },
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { pick(start) { start = it } }) { Text("From ${clock(start)}") }
                OutlinedButton(onClick = { pick(end) { end = it } }) { Text("To ${clock(end)}") }
            }
            Button(
                onClick = { change { setSchedules(state.schedules + Schedule(days, start, end)) } },
                enabled = days.isNotEmpty() && start != end,
            ) { Text("Add schedule") }
            Text("Schedules block the apps ticked in the Apps tab.")
        }
        items(state.schedules.size) { i ->
            val s = state.schedules[i]
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${clock(s.start)} to ${clock(s.end)}", style = MaterialTheme.typography.titleMedium)
                        Text(s.days.sorted().joinToString(" ") {
                            listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[it - 1]
                        })
                        TextButton(
                            onClick = { change { setSchedules(state.schedules.filterIndexed { j, _ -> j != i }) } },
                            enabled = !state.locked,
                        ) { Text("Delete") }
                    }
                    Switch(
                        checked = s.on,
                        enabled = !(s.on && state.locked),
                        onCheckedChange = { on ->
                            change {
                                setSchedules(state.schedules.mapIndexed { j, x -> if (j == i) x.copy(on = on) else x })
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsTab(modifier: Modifier, state: State) {
    Column(modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Your progress", style = MaterialTheme.typography.headlineSmall)
        listOf(
            "Focus time" to "${state.focusMinutes / 60} h ${state.focusMinutes % 60} min",
            "Sessions" to "${state.sessions}",
            "Day streak" to "${state.streak}",
            "Distractions blocked" to "${state.attempts}",
        ).forEach { (label, value) ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(label)
                    Text(value, style = MaterialTheme.typography.headlineMedium)
                }
            }
        }
    }
}
