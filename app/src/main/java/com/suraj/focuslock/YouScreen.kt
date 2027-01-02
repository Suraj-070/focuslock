package com.suraj.focuslock

import android.app.DatePickerDialog
import android.app.StatusBarManager
import android.app.TimePickerDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private const val PRIVACY = """FocusLock keeps your data on your phone. It has no accounts, no ads and no analytics.

Internet: only used to ask GitHub for a newer version of FocusLock and to download it. None of your data is sent. As with any download, GitHub sees your IP address.

Usage access: reads which app is open and how long apps were used.

Display over other apps: shows the block and pause screens.

Saved on your phone: your app lists, schedules, limits, name, message, chosen sound, session tasks, exam countdown, stats and unlock reasons. Focus history is kept for about 30 days. For apps you choose to watch, daily time, opens and hours are kept for about 100 days.

A backup file is written only when you ask, to the place you choose.

Uninstalling FocusLock or clearing its storage deletes the data on the phone.

Questions: github.com/Suraj-070/focuslock/issues"""

private val dayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

@Composable
fun YouScreen(modifier: Modifier, state: State, change: Change) {
    var page by remember { mutableStateOf("") }
    BackHandler(page.isNotEmpty()) { page = "" }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (page.isEmpty()) {
            Box(Modifier.padding(top = 12.dp)) { Heading("You") }
            Progress(state)
            Group {
                ListRow(
                    "Schedules",
                    "${state.schedules.count { it.on }} on",
                    leading = { IconSquare(R.drawable.ic_moon, Color(0xFF5E5CE6)) },
                    onClick = { page = "Schedules" },
                )
                ListRow(
                    "Appearance and icon",
                    leading = { IconSquare(R.drawable.ic_today, Color(0xFF0A84FF)) },
                    onClick = { page = "Appearance" },
                )
                ListRow(
                    "Strict and unlock rules",
                    leading = { IconSquare(R.drawable.ic_lock, Color(0xFF8E8E93)) },
                    onClick = { page = "Rules" },
                )
                ListRow(
                    "Block screen",
                    "Your name, message and sound",
                    leading = { IconSquare(R.drawable.ic_stop, Color(0xFFFF2D55)) },
                    onClick = { page = "Block screen" },
                )
                ListRow(
                    "Goal, countdown and backup",
                    leading = { IconSquare(R.drawable.ic_flame, Color(0xFFFF9500)) },
                    last = true,
                    onClick = { page = "More" },
                )
            }
        } else {
            TextButton(onClick = { page = "" }) { Text("‹ You") }
            Heading(page)
            when (page) {
                "Schedules" -> Schedules(state, change)
                "Appearance" -> Appearance(state, change)
                "Rules" -> UnlockRules(state, change)
                "Block screen" -> PersonalCard(state, change)
                else -> More(state, change)
            }
        }
        Spacer(Modifier.height(TabBarSpace))
    }
}

private fun plant(minutes: Int) = when {
    minutes == 0 -> "🥀"
    minutes < 25 -> "🌱"
    minutes < 45 -> "🌿"
    minutes < 90 -> "🌻"
    else -> "🌳"
}

@Composable
private fun Progress(state: State) {
    val week = state.week
    val garden = week.flatMap { it.garden }
    val level = Rules.level(state.focusMinutes)
    val reasons = week.flatMap { it.reasons.entries }.groupBy({ it.key }, { it.value })
    val leaf = Color(0xFF1D4D2B)

    Surface(shape = MaterialTheme.shapes.large, color = Color.Transparent, contentColor = leaf) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xFFCFEAFF), Color(0xFFDFF5D8))))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Your garden", style = MaterialTheme.typography.titleMedium)
                Text("${garden.count { it > 0 }} this week", style = MaterialTheme.typography.bodySmall)
            }
            if (garden.isEmpty()) Text("Finish a session of 10 minutes or more to grow your first plant.")
            else Text(garden.joinToString("  ") { plant(it) }, style = MaterialTheme.typography.headlineMedium)
        }
    }

    Tile {
        Text("Level $level", color = Muted, style = MaterialTheme.typography.bodySmall)
        Big("${Analytics.duration(state.focusMinutes)} focused")
        LinearProgressIndicator(
            progress = { (state.focusMinutes % 300) / 300f },
            modifier = Modifier.fillMaxWidth().height(10.dp),
            color = Color(0xFFFF7A2F),
        )
        Text(
            "${Analytics.duration(300 - state.focusMinutes % 300)} to level ${level + 1}",
            color = Muted,
            style = MaterialTheme.typography.bodySmall,
        )
        Text("Streak ${state.streak} days, best ${state.best}, freezes ${state.freezes} of 2")
        Text(
            "${state.sessions} sessions, ${state.attempts} blocked, ${state.unlocks} emergency unlocks",
            color = Muted,
            style = MaterialTheme.typography.bodySmall,
        )
    }

    Tile {
        Label("Focus this week")
        Chart(week.map { it.minutes }, Accented, {
            val day = LocalDate.ofEpochDay(week[it].day).format(DateTimeFormatter.ofPattern("EEEE"))
            "$day: ${Analytics.duration(week[it].minutes)}"
        })
    }

    if (reasons.isNotEmpty()) Tile {
        Label("Why you unlocked")
        reasons.forEach { (why, times) -> Text("$why: ${times.sum()}") }
    }

    Tile {
        Label("Badges")
        listOf(
            "First session" to (state.sessions >= 1),
            "10 sessions" to (state.sessions >= 10),
            "7 day streak" to (state.best >= 7),
            "10 focus hours" to (state.focusMinutes >= 600),
            "50 focus hours" to (state.focusMinutes >= 3000),
            "100 distractions blocked" to (state.attempts >= 100),
        ).forEach { (name, earned) -> Text(if (earned) "★ $name" else "☆ $name") }
    }
}

@Composable
private fun Schedules(state: State, change: Change) {
    val context = LocalContext.current
    var days by remember { mutableStateOf(setOf(1, 2, 3, 4, 5)) }
    var start by remember { mutableIntStateOf(9 * 60) }
    var end by remember { mutableIntStateOf(12 * 60) }
    var profile by remember { mutableStateOf("Study") }

    fun pick(current: Int, done: (Int) -> Unit) =
        TimePickerDialog(context, { _, h, m -> done(h * 60 + m) }, current / 60, current % 60, true).show()

    fun add(schedule: Schedule) = change { setSchedules(state.schedules + schedule) }

    Tile {
        Label("New schedule")
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            dayNames.forEachIndexed { i, name ->
                val day = i + 1
                FilterChip(
                    selected = day in days,
                    onClick = { days = if (day in days) days - day else days + day },
                    label = { Text(name) },
                )
            }
        }
        Choices(profileNames.map { it to it }, profile) { profile = it }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { pick(start) { start = it } }) { Text("From ${clock(start)}") }
            OutlinedButton(onClick = { pick(end) { end = it } }) { Text("To ${clock(end)}") }
        }
        Button(
            onClick = { add(Schedule(days, start, end, profile = profile)) },
            enabled = days.isNotEmpty() && start != end,
        ) { Text("Add schedule") }
    }

    if (state.schedules.none { it.label == "Bedtime" }) Tile(color = Color(0xFF4B47D6)) {
        Label("Bedtime mode")
        Text("Locks your Sleep apps from 22:30 to 06:30 every night.")
        Button(
            onClick = { add(Schedule((1..7).toSet(), 22 * 60 + 30, 6 * 60 + 30, profile = "Sleep", label = "Bedtime")) },
            colors = ButtonDefaults.buttonColors(Color.White, Color(0xFF1C1650)),
        ) { Text("Turn on bedtime") }
        if (state.profiles["Sleep"].isNullOrEmpty()) Text("Also tick some apps for Sleep in the Apps tab.")
    }

    state.schedules.forEachIndexed { i, s ->
        Tile {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.label.ifBlank { s.profile }, style = MaterialTheme.typography.titleMedium)
                    Text("${clock(s.start)} to ${clock(s.end)}")
                    Text(s.days.sorted().joinToString(" ") { dayNames[it - 1] })
                }
                Toggle(s.on, !(s.on && state.locked), "Schedule on") { on ->
                    change { setSchedules(state.schedules.mapIndexed { j, x -> if (j == i) x.copy(on = on) else x }) }
                }
            }
            TextButton(
                onClick = { change { setSchedules(state.schedules.filterIndexed { j, _ -> j != i }) } },
                enabled = !state.locked,
            ) { Text("Delete") }
        }
    }
}

@Composable
private fun Appearance(state: State, change: Change) {
    Tile {
        Label("Theme")
        Segmented(listOf("system" to "System", "light" to "Light", "dark" to "Dark"), state.theme) {
            change { setTheme(it) }
        }
        StylePicker(state, change)
    }
}

@Composable
private fun UnlockRules(state: State, change: Change) {
    var phrase by remember {
        mutableStateOf(if (state.phrase == Extras.DEFAULT_PHRASE) "" else state.phrase)
    }
    Group {
        ListRow("Strict mode", "You can't stop or loosen rules while focusing") {
            Toggle(state.strict, !state.locked, "Strict mode") { change { setStrict(it) } }
        }
        ListRow("Type to unlock", "Emergency unlock asks you to type a sentence") {
            Toggle(state.typeUnlock, !state.locked, "Type to unlock") { change { setTypeUnlock(it) } }
        }
        ListRow("Earn screen time", "30 focus minutes add 5 to daily limits, up to 30", last = true) {
            Toggle(state.earnOn, !state.locked, "Earn screen time") { change { setEarn(it) } }
        }
    }
    if (state.typeUnlock) OutlinedTextField(
        value = phrase,
        onValueChange = { phrase = it.take(80); change { setPhrase(phrase) } },
        label = { Text("Your sentence") },
        placeholder = { Text(Extras.DEFAULT_PHRASE) },
        enabled = !state.locked,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun More(state: State, change: Change) {
    val context = LocalContext.current
    var privacy by remember { mutableStateOf(false) }
    var examName by remember { mutableStateOf(state.exam?.name ?: "") }

    fun say(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) say(if (Backup.write(context, uri)) "Backup saved" else "Could not save the backup")
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val ok = Backup.read(context, uri)
            change {} // reload and restart the blocker
            say(if (ok) "Backup restored" else "That file is not a FocusLock backup")
        }
    }

    Tile {
        Label("Daily focus goal")
        Segmented(listOf(30 to "30 min", 60 to "1 h", 120 to "2 h", 240 to "4 h"), state.goal) { change { setGoal(it) } }
    }

    Tile {
        Label("Exam or deadline countdown")
        OutlinedTextField(
            value = examName,
            onValueChange = { examName = it.take(30) },
            label = { Text("Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        state.exam?.let { Text("${it.name}: ${LocalDate.ofEpochDay(it.day).format(DateTimeFormatter.ofPattern("d MMMM yyyy"))}") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val now = LocalDate.now()
                    DatePickerDialog(context, { _, y, m, d ->
                        change { setExam(Exam(examName.trim(), LocalDate.of(y, m + 1, d).toEpochDay())) }
                    }, now.year, now.monthValue - 1, now.dayOfMonth).show()
                },
                enabled = examName.isNotBlank(),
            ) { Text("Pick date") }
            if (state.exam != null) TextButton(onClick = { change { setExam(null) }; examName = "" }) { Text("Remove") }
        }
    }

    Tile {
        Label("Backup")
        Text("Save your settings and history to a file, or bring them back.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { save.launch("focuslock-backup.json") }) { Text("Back up") }
            OutlinedButton(
                onClick = { load.launch(arrayOf("*/*")) },
                enabled = !state.locked && !state.sessionActive,
            ) { Text("Restore") }
        }
    }

    val scope = rememberCoroutineScope()
    var found by remember { mutableStateOf<Update?>(null) }
    found?.let { UpdateCard(it, state.locked) }
    TextButton(onClick = {
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { Updates.latest(context) } }
            found = result.getOrNull()
            if (result.isFailure) say("Could not check. Are you online?")
            else if (found == null) say("You have the newest version")
        }
    }) { Text("Check for updates") }
    TextButton(onClick = { privacy = true }) { Text("Privacy policy") }
    TextButton(onClick = { change { setOnboarded(false) } }) { Text("Run setup again") }

    if (privacy) AlertDialog(
        onDismissRequest = { privacy = false },
        title = { Text("Privacy policy") },
        text = { Text(PRIVACY, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { privacy = false }) { Text("Close") } },
    )
}

/** Colour themes and app icons. Some unlock with levels. */
@Composable
private fun StylePicker(state: State, change: Change) {
    val context = LocalContext.current
    val level = Rules.level(state.focusMinutes)
    var icon by remember { mutableStateOf(AppIcons.current(context)) }

    Label("Colour")
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        accents.forEach {
            val open = level >= it.level
            Pill(
                if (open) it.name else "${it.name} · level ${it.level}",
                selected = state.accent == it.key,
                enabled = open,
            ) { change { setAccent(it.key) } }
        }
    }
    Label("App icon")
    Choices(AppIcons.all, icon) {
        AppIcons.set(context, it)
        icon = it
    }
    Text("Your home screen may take a few seconds to show a new icon.", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun PersonalCard(state: State, change: Change) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(state.userName) }
    var message by remember { mutableStateOf(state.message) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            change { setSound(uri.toString()) }
        }
    }

    Tile {
        Label("Block screen")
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
        Choices(
            listOf("womp" to "Womp womp", "boing" to "Boing", "alarm" to "Alarm", "none" to "Silent"),
            state.sound,
        ) { change { setSound(it) } }
        OutlinedButton(onClick = { picker.launch(arrayOf("audio/*")) }) {
            Text(if (state.sound.startsWith("content:")) "Own sound selected" else "Pick your own sound")
        }
        if (Build.VERSION.SDK_INT >= 33) {
            TextButton(onClick = { addTile(context) }) { Text("Add Quick Settings tile") }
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
