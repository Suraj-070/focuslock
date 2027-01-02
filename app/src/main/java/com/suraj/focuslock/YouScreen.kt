package com.suraj.focuslock

import androidx.compose.foundation.ScrollState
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
fun YouScreen(
    modifier: Modifier,
    state: State,
    apps: List<AppInfo>,
    page: String,
    open: (String) -> Unit,
    change: Change,
) {
    BackHandler(page.isNotEmpty()) { open("") }
    val top = rememberScrollState()
    val inner = remember(page) { ScrollState(0) }

    Column(
        modifier.verticalScroll(if (page.isEmpty()) top else inner).padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (page.isEmpty()) {
            Box(Modifier.padding(top = 12.dp)) { Heading("You") }
            Group {
                ListRow(
                    "My progress",
                    "Weekly report. Streak ${state.streak} days, ${Analytics.duration(state.focusMinutes)} focused",
                    leading = { IconSquare(R.drawable.ic_insights, Color(0xFF30D158)) },
                    onClick = { open("My progress") },
                )
                ListRow(
                    "Schedules",
                    "${state.schedules.count { it.on }} on",
                    leading = { IconSquare(R.drawable.ic_moon, Color(0xFF5E5CE6)) },
                    onClick = { open("Schedules") },
                )
                ListRow(
                    "Appearance and icon",
                    leading = { IconSquare(R.drawable.ic_today, Color(0xFF0A84FF)) },
                    onClick = { open("Appearance") },
                )
                ListRow(
                    "Strict and unlock rules",
                    leading = { IconSquare(R.drawable.ic_lock, Color(0xFF8E8E93)) },
                    onClick = { open("Rules") },
                )
                ListRow(
                    "Block screen",
                    "Your name, message and sound",
                    leading = { IconSquare(R.drawable.ic_stop, Color(0xFFFF2D55)) },
                    onClick = { open("Block screen") },
                )
                ListRow(
                    "Blocker health",
                    "Check that blocking works",
                    leading = { IconSquare(R.drawable.ic_plus, Color(0xFF30B0C7)) },
                    onClick = { open("Blocker health") },
                )
                ListRow(
                    "More",
                    "Goal, countdown, backup and updates",
                    leading = { IconSquare(R.drawable.ic_flame, Color(0xFFFF9500)) },
                    last = true,
                    onClick = { open("More") },
                )
            }
        } else {
            TextButton(onClick = { open("") }) { Text("‹ You") }
            Heading(page)
            when (page) {
                "My progress" -> {
                    WeekReport(state, apps, change)
                    Progress(state)
                }
                "Blocker health" -> HealthScreen(state)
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
private fun WeekReport(state: State, apps: List<AppInfo>, change: Change) {
    val report = Extras.report(state.month, LocalDate.now().toEpochDay(), state.goal)
    val app = apps.firstOrNull { it.pkg == report.topApp }
    Tile {
        Label("Last 7 days")
        Big("${Analytics.duration(report.minutes)} focused")
        val difference = report.minutes - report.before
        Text(
            when {
                report.before == 0 -> "Next week you'll see how this compares."
                difference >= 0 -> "${Analytics.duration(difference)} more than the week before."
                else -> "${Analytics.duration(-difference)} less than the week before."
            },
            color = if (report.before > 0 && difference >= 0) Good else Muted,
        )
        Text("Goal reached on ${report.daysAtGoal} of 7 days.")
        if (app != null) Text("You tried to open ${app.name} most: ${report.tries} times.")

        val hour = report.weakHour
        if (app != null && hour != null) {
            val start = hour * 60
            if (state.schedules.none { app.pkg in it.apps && it.start == start }) {
                OutlinedButton(onClick = {
                    change { addAppLock(app.pkg, "${app.name} lock", start, (hour + 2) % 24 * 60) }
                }) { Text("Lock ${app.name} from ${clock(start)} daily") }
            }
        }
    }
}

@Composable
private fun Progress(state: State) {
    val week = state.week
    val garden = week.flatMap { it.garden }
    val leaf = Color(0xFF1D4D2B)

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile(Modifier.weight(1f)) {
            Text("Streak", color = Muted, style = MaterialTheme.typography.bodySmall)
            Big("${state.streak} days")
            Text("Best ${state.best}", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Tile(Modifier.weight(1f)) {
            Text("All time", color = Muted, style = MaterialTheme.typography.bodySmall)
            Big(Analytics.duration(state.focusMinutes))
            Text("${state.sessions} sessions", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }

    Tile {
        Label("Focus this week")
        Chart(week.map { it.minutes }, Accented, {
            val day = LocalDate.ofEpochDay(week[it].day).format(DateTimeFormatter.ofPattern("EEEE"))
            "$day: ${Analytics.duration(week[it].minutes)}"
        })
    }

    Surface(shape = MaterialTheme.shapes.large, color = Color.Transparent, contentColor = leaf) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xFFCFEAFF), Color(0xFFDFF5D8))))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Your garden", style = MaterialTheme.typography.titleMedium)
            if (garden.isEmpty()) Text("Finish a session of 10 minutes or more to grow your first plant.")
            else Text(garden.joinToString("  ") { plant(it) }, style = MaterialTheme.typography.headlineMedium)
        }
    }
}

@Composable
private fun Schedules(state: State, change: Change) {
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Int?>(null) }

    fun add(schedule: Schedule) = change { setSchedules(state.schedules + schedule) }

    if (state.schedules.isEmpty()) Text("Schedules block apps at the same time each week.", color = Muted)
    else Group {
        state.schedules.forEachIndexed { i, s ->
            ListRow(
                "${clock(s.start)} to ${clock(s.end)}",
                s.label.ifBlank { s.profile } + " · " +
                    if (s.days.size == 7) "Every day" else s.days.sorted().joinToString(" ") { dayNames[it - 1] },
                last = i == state.schedules.lastIndex,
                onClick = { if (!state.locked) deleting = i },
            ) {
                Toggle(s.on, !(s.on && state.locked), "Schedule on") { on ->
                    change { setSchedules(state.schedules.mapIndexed { j, x -> if (j == i) x.copy(on = on) else x }) }
                }
            }
        }
    }

    PrimaryButton("New schedule") { adding = true }
    if (state.schedules.none { it.label == "Bedtime" }) Group {
        ListRow(
            "Add bedtime",
            "Sleep apps, 22:30 to 06:30 every night",
            leading = { IconSquare(R.drawable.ic_moon, Color(0xFF5E5CE6)) },
            last = true,
            onClick = { add(Schedule((1..7).toSet(), 22 * 60 + 30, 6 * 60 + 30, profile = "Sleep", label = "Bedtime")) },
        )
    }

    if (adding) NewSchedule({ adding = false }) { add(it); adding = false }

    deleting?.let { i ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this schedule?") },
            confirmButton = {
                TextButton(onClick = {
                    change { setSchedules(state.schedules.filterIndexed { j, _ -> j != i }) }
                    deleting = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep") } },
        )
    }
}

@Composable
private fun NewSchedule(close: () -> Unit, add: (Schedule) -> Unit) {
    val context = LocalContext.current
    var days by remember { mutableStateOf(setOf(1, 2, 3, 4, 5)) }
    var start by remember { mutableIntStateOf(9 * 60) }
    var end by remember { mutableIntStateOf(12 * 60) }
    var profile by remember { mutableStateOf("Study") }

    fun pick(current: Int, done: (Int) -> Unit) =
        TimePickerDialog(context, { _, h, m -> done(h * 60 + m) }, current / 60, current % 60, true).show()

    AlertDialog(
        onDismissRequest = close,
        title = { Text("New schedule") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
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
                Segmented(profileNames.map { it to it }, profile) { profile = it }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { pick(start) { start = it } }) { Text("From ${clock(start)}") }
                    OutlinedButton(onClick = { pick(end) { end = it } }) { Text("To ${clock(end)}") }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { add(Schedule(days, start, end, profile = profile)) },
                enabled = days.isNotEmpty() && start != end,
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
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

    var counting by remember { mutableStateOf(false) }
    var autoAt by remember { mutableStateOf(Backup.lastAuto(context)) }
    val automatic = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            Backup.setAuto(context, uri)
            autoAt = Backup.lastAuto(context)
        }
    }
    val scope = rememberCoroutineScope()
    var found by remember { mutableStateOf<Update?>(null) }
    val canRestore = !state.locked && !state.sessionActive

    found?.let { UpdateCard(it, state.locked) }

    Group {
        ListRow(
            "Countdown",
            state.exam?.let {
                "${it.name}, ${LocalDate.ofEpochDay(it.day).format(DateTimeFormatter.ofPattern("d MMMM"))}"
            } ?: "An exam or deadline",
            onClick = { counting = true },
        )
        ListRow(
            "Weekly automatic backup",
            when {
                autoAt == null -> "Keeps one file up to date"
                Backup.autoFailed(context) -> "Last save failed. Turn off and on again."
                else -> "On"
            },
        ) {
            Toggle(autoAt != null, description = "Weekly automatic backup") { on ->
                if (on) automatic.launch("focuslock-auto-backup.json")
                else {
                    Backup.setAuto(context, null)
                    autoAt = null
                }
            }
        }
        ListRow("Back up", "Save settings and history to a file", onClick = { save.launch("focuslock-backup.json") })
        ListRow(
            "Restore",
            if (canRestore) "Bring back a saved file" else "Available when you are not focusing",
            last = true,
            onClick = if (canRestore) ({ load.launch(arrayOf("*/*")) }) else null,
        )
    }

    Group {
        ListRow("Check for updates", onClick = {
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { Updates.latest(context) } }
                found = result.getOrNull()
                if (result.isFailure) say("Could not check. Are you online?")
                else if (found == null) say("You have the newest version")
            }
        })
        ListRow("Privacy policy", onClick = { privacy = true })
        ListRow("Run setup again", last = true, onClick = { change { setOnboarded(false) } })
    }

    if (counting) AlertDialog(
        onDismissRequest = { counting = false },
        title = { Text("Countdown") },
        text = {
            OutlinedTextField(
                value = examName,
                onValueChange = { examName = it.take(30) },
                label = { Text("Name") },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val now = LocalDate.now()
                    DatePickerDialog(context, { _, y, m, d ->
                        change { setExam(Exam(examName.trim(), LocalDate.of(y, m + 1, d).toEpochDay())) }
                        counting = false
                    }, now.year, now.monthValue - 1, now.dayOfMonth).show()
                },
                enabled = examName.isNotBlank(),
            ) { Text("Pick date") }
        },
        dismissButton = {
            TextButton(onClick = {
                if (state.exam != null) { change { setExam(null) }; examName = "" }
                counting = false
            }) { Text(if (state.exam != null) "Remove" else "Cancel") }
        },
    )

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
    }

    Label("Sound")
    Group {
        listOf("womp" to "Womp womp", "boing" to "Boing", "alarm" to "Alarm", "none" to "Silent")
            .forEach { (key, title) ->
                ListRow(title, onClick = { change { setSound(key) } }) {
                    if (state.sound == key) Text("✓", color = Accented)
                }
            }
        ListRow("Your own sound", last = true, onClick = { picker.launch(arrayOf("audio/*")) }) {
            Text(if (state.sound.startsWith("content:")) "✓" else "›", color = Accented)
        }
    }

    if (Build.VERSION.SDK_INT >= 33) Group {
        ListRow("Add Quick Settings tile", last = true, onClick = { addTile(context) })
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
