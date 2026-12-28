package com.suraj.focuslock

import android.app.StatusBarManager
import android.app.TimePickerDialog
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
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
fun FocusApp(resumes: Int, wasStopped: Boolean) {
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
                0 -> FocusTab(modifier, state, resumes, wasStopped, tick, change)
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
    wasStopped: Boolean,
    tick: Int,
    change: (Store.() -> Unit) -> Unit,
) {
    val context = LocalContext.current
    var confirmUnlock by remember { mutableStateOf(false) }
    val usageOk = remember(resumes) { Usage.hasUsageAccess(context) }
    val overlayOk = remember(resumes) { Settings.canDrawOverlays(context) }
    val batteryOk = remember(resumes) {
        context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName)
    }
    var minutes by remember { mutableFloatStateOf(state.minutes.toFloat()) }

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

        if (wasStopped) Card(Modifier.fillMaxWidth()) {
            Text(
                "Your phone had stopped the blocker. It has been restarted. " +
                    "Set battery use to Unrestricted to prevent this.",
                Modifier.padding(16.dp),
            )
        }
        if (!batteryOk) PermissionCard("Battery restriction", "Your phone may stop the blocker.") {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }

        if (state.sessionActive) {
            val left = remember(tick, state.sessionEnd) {
                ((state.sessionEnd - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
            }
            Text(
                "%d:%02d".format(left / 60, left % 60),
                style = MaterialTheme.typography.displayLarge,
            )
            Text("${state.sessionProfile} focus session running")
            Button(onClick = { change { stopSession() } }, enabled = !state.strict) {
                Text(if (state.strict) "Locked by strict mode" else "Stop session")
            }
            TextButton(onClick = { confirmUnlock = true }) { Text("Emergency unlock") }
        } else {
            ProfilePicker(state.profile) { change { setProfile(it) } }
            Text("${minutes.toInt()} minutes", style = MaterialTheme.typography.displaySmall)
            Slider(value = minutes, onValueChange = { minutes = it }, valueRange = 5f..180f, steps = 34)
            Button(
                onClick = { change { startSession(minutes.toInt()) } },
                enabled = usageOk && overlayOk && state.blocked.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Start focus") }
            if (state.blocked.isEmpty()) Text("Pick apps for ${state.profile} in the Apps tab first.")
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

        PersonalCard(state, change)
    }

    if (confirmUnlock) AlertDialog(
        onDismissRequest = { confirmUnlock = false },
        title = { Text("Emergency unlock?") },
        text = { Text("This ends your session and resets your streak to 0.") },
        confirmButton = {
            TextButton(onClick = { confirmUnlock = false; change { emergencyUnlock(null) } }) {
                Text("Unlock")
            }
        },
        dismissButton = { TextButton(onClick = { confirmUnlock = false }) { Text("Keep focusing") } },
    )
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
        ProfilePicker(state.profile, Modifier.padding(horizontal = 12.dp)) { change { setProfile(it) } }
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
                        enabled = !(blocked && state.strict && state.inUse(state.profile)),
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
    var profile by remember { mutableStateOf("Study") }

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
            ProfilePicker(profile) { profile = it }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { pick(start) { start = it } }) { Text("From ${clock(start)}") }
                OutlinedButton(onClick = { pick(end) { end = it } }) { Text("To ${clock(end)}") }
            }
            Button(
                onClick = { change { setSchedules(state.schedules + Schedule(days, start, end, profile = profile)) } },
                enabled = days.isNotEmpty() && start != end,
            ) { Text("Add schedule") }
            Text("Each schedule blocks the apps in its profile.")
        }
        items(state.schedules.size) { i ->
            val s = state.schedules[i]
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${s.profile}: ${clock(s.start)} to ${clock(s.end)}", style = MaterialTheme.typography.titleMedium)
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
    Column(modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Your progress", style = MaterialTheme.typography.headlineSmall)
        listOf(
            "Focus time" to "${state.focusMinutes / 60} h ${state.focusMinutes % 60} min",
            "Sessions" to "${state.sessions}",
            "Day streak" to "${state.streak}",
            "Distractions blocked" to "${state.attempts}",
            "Emergency unlocks" to "${state.unlocks}",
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

@Composable
private fun ProfilePicker(selected: String, modifier: Modifier = Modifier, pick: (String) -> Unit) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        profileNames.forEach {
            FilterChip(selected = it == selected, onClick = { pick(it) }, label = { Text(it) })
        }
    }
}

@Composable
private fun PersonalCard(state: State, change: (Store.() -> Unit) -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(state.userName) }
    var message by remember { mutableStateOf(state.message) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            change { setSound(uri.toString()) }
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Block screen", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(30); change { setPersonal(name, message) } },
                label = { Text("Your name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = message,
                onValueChange = { message = it.take(160); change { setPersonal(name, message) } },
                label = { Text("Your motivation message") },
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Sound")
            listOf("womp" to "Womp womp", "boing" to "Boing", "alarm" to "Alarm", "none" to "Silent")
                .chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (key, label) ->
                            FilterChip(
                                selected = state.sound == key,
                                onClick = { change { setSound(key) } },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            OutlinedButton(onClick = { picker.launch(arrayOf("audio/*")) }) {
                Text(if (state.sound.startsWith("content:")) "Own sound selected" else "Pick your own sound")
            }
            if (Build.VERSION.SDK_INT >= 33) {
                TextButton(onClick = { addTile(context) }) { Text("Add Quick Settings tile") }
            }
        }
    }
}

@RequiresApi(33)
private fun addTile(context: Context) {
    context.getSystemService(StatusBarManager::class.java).requestAddTileService(
        ComponentName(context, FocusTile::class.java),
        context.getString(R.string.tile_name),
        Icon.createWithResource(context, R.drawable.ic_tile),
        context.mainExecutor,
    ) {}
}
