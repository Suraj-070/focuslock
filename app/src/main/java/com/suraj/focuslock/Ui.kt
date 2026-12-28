package com.suraj.focuslock

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val tabs = listOf(
    "Today" to R.drawable.ic_today,
    "Insights" to R.drawable.ic_insights,
    "Apps" to R.drawable.ic_apps,
    "You" to R.drawable.ic_you,
)

typealias Change = (Store.() -> Unit) -> Unit

@Composable
fun FocusApp(resumes: Int, wasStopped: Boolean) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var revision by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    var tab by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { while (true) { delay(1000); tick++ } }

    val state = remember(revision, tick, resumes) { store.state() }
    val apps by produceState(emptyList<AppInfo>(), resumes) {
        value = withContext(Dispatchers.IO) { Apps.load(context) }
    }
    val history by produceState<History>(emptyMap(), resumes, state.watched) {
        value = withContext(Dispatchers.IO) { Tracker.capture(context) }
    }
    val change: Change = { action ->
        store.action()
        revision++
        BlockerService.sync(context)
        FocusWidget.update(context)
    }
    val open: (String) -> Unit = { detail = it }

    BackHandler(detail != null || tab != 0) {
        if (detail != null) detail = null else tab = 0
    }

    FocusTheme(state.theme) {
        if (!state.onboarded) {
            Onboarding(resumes) { change { setOnboarded(true) } }
        } else Scaffold(
            bottomBar = {
                NavBar(tab) { tab = it; detail = null }
            }
        ) { padding ->
            val modifier = Modifier.padding(padding).fillMaxSize()
            val pkg = detail
            if (pkg != null) {
                AppDetail(modifier, state, history, pkg, apps.firstOrNull { it.pkg == pkg }, change) { detail = null }
            } else when (tab) {
                0 -> TodayScreen(modifier, state, history, apps, resumes, wasStopped, tick, change, open) { tab = 1 }
                1 -> InsightsScreen(modifier, state, history, apps, change, open)
                2 -> AppsScreen(modifier, state, apps, change)
                else -> YouScreen(modifier, state, change)
            }
        }
    }
}

/** The floating dark pill at the bottom. */
@Composable
private fun NavBar(selected: Int, pick: (Int) -> Unit) {
    Row(
        Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth().clip(CircleShape).background(Color(0xFF16181E)).padding(6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        tabs.forEachIndexed { i, (label, icon) ->
            val on = i == selected
            Row(
                Modifier.clip(CircleShape).background(if (on) Lime else Color.Transparent)
                    .clickable { pick(i) }.padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(icon), label, Modifier.size(22.dp), tint = if (on) Ink else Color.White)
                if (on) Text(label, color = Ink, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun TodayScreen(
    modifier: Modifier,
    state: State,
    history: History,
    apps: List<AppInfo>,
    resumes: Int,
    wasStopped: Boolean,
    tick: Int,
    change: Change,
    open: (String) -> Unit,
    insights: () -> Unit,
) {
    val context = LocalContext.current
    val usageOk = remember(resumes) { Usage.hasUsageAccess(context) }
    val overlayOk = remember(resumes) { Settings.canDrawOverlays(context) }
    val batteryOk = remember(resumes) {
        context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName)
    }
    val today = LocalDate.now()

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Label(today.format(DateTimeFormatter.ofPattern("EEEE d MMMM")))
        Heading(if (state.userName.isBlank()) "Today" else "Hi, ${state.userName.trim()}")

        if (!usageOk) Warning("Usage access", "Needed to see which app is open.") {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        if (!overlayOk) Warning("Display over other apps", "Needed for the block screen.") {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}"),
                )
            )
        }
        if (wasStopped) Tile(color = Coral) {
            Text("Your phone had stopped the blocker. It has been restarted. Set battery use to Unrestricted to prevent this.")
        }
        if (!batteryOk) Warning("Battery restriction", "Your phone may stop the blocker.") {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }

        if (state.sessionActive) Running(state, tick, change)
        else Starter(state, usageOk && overlayOk, change)

        Tile {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ring(state.todayMinutes.toFloat() / state.goal, Cobalt, Modifier.size(112.dp)) {
                    Text("${(state.todayMinutes * 100 / state.goal).coerceAtMost(999)}%", style = MaterialTheme.typography.titleLarge)
                }
                Column(Modifier.padding(start = 16.dp)) {
                    Label("Daily goal")
                    Big(Analytics.duration(state.todayMinutes))
                    Text("of ${Analytics.duration(state.goal)} focus")
                    if (state.bonus > 0) Text("+${state.bonus} min earned on your limits")
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(Modifier.weight(1f), Lilac) {
                Label("Streak")
                Big("${state.streak}")
                Text(if (state.streak == 1) "day" else "days")
            }
            Tile(Modifier.weight(1f), Coral) {
                Label("Blocked today")
                Big("${state.week.lastOrNull()?.attempts ?: 0}")
                Text("tries")
            }
        }

        state.exam?.let { exam ->
            val days = Analytics.daysUntil(exam.day, today.toEpochDay())
            if (days >= 0) Tile(color = Cobalt, ink = Color.White) {
                Label("Countdown")
                Big(if (days == 0L) "Today" else "$days days")
                Text(exam.name)
            }
        }

        if (state.watched.isEmpty()) Tile(color = Lime) {
            Label("Analytics")
            Text("Pick the apps you want to keep an eye on to see time, opens and trends.")
            Button(onClick = insights, colors = ButtonDefaults.buttonColors(Ink, Color.White)) { Text("Choose apps") }
        } else Tile {
            val day = today.toEpochDay()
            val total = state.watched.sumOf { history[day]?.get(it)?.minutes ?: 0 }
            Label("Watched apps today")
            Big(Analytics.duration(total))
            state.watched.sortedByDescending { history[day]?.get(it)?.minutes ?: 0 }.take(4).forEach { pkg ->
                val app = apps.firstOrNull { it.pkg == pkg }
                Row(
                    Modifier.fillMaxWidth().clickable { open(pkg) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(app, 36)
                    Text(app?.name ?: pkg, Modifier.weight(1f).padding(start = 12.dp))
                    Text(Analytics.duration(history[day]?.get(pkg)?.minutes ?: 0))
                }
            }
        }
    }
}

/** The black card with lime digits while a session runs. */
@Composable
private fun Running(state: State, tick: Int, change: Change) {
    var confirmUnlock by remember { mutableStateOf(false) }
    val phase = remember(tick, state.sessionEnd) { state.phase() }
    val left = ((phase.endsAt - System.currentTimeMillis()) / 1000).coerceAtLeast(0)

    Tile(color = Color(0xFF16181E), ink = Color.White) {
        Label(
            (if (phase.rest) "Break" else "${state.sessionProfile} focus") +
                if (state.rounds > 1) " · round ${phase.round} of ${state.rounds}" else ""
        )
        Text(
            "%d:%02d".format(left / 60, left % 60),
            style = MaterialTheme.typography.displayLarge,
            color = if (phase.rest) Lilac else Lime,
        )
        if (state.task.isNotBlank()) Text(state.task, style = MaterialTheme.typography.titleMedium)
        if (phase.rest) Text("Apps are open until the break ends.")
        Button(
            onClick = { change { stopSession() } },
            enabled = !state.strict,
            colors = ButtonDefaults.buttonColors(Lime, Ink, Color(0xFF2A2C35), Color.White),
        ) { Text(if (state.strict) "Locked by strict mode" else "Stop session") }
        TextButton(onClick = { confirmUnlock = true }) { Text("Emergency unlock", color = Coral) }
    }

    if (confirmUnlock) AlertDialog(
        onDismissRequest = { confirmUnlock = false },
        title = { Text("Why unlock?") },
        text = {
            Column {
                Text("Choosing one ends your session and resets your streak.")
                listOf("Urgent message", "Work or study", "Something important", "Just bored").forEach {
                    TextButton(onClick = { confirmUnlock = false; change { emergencyUnlock(null, it) } }) {
                        Text(it)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { confirmUnlock = false }) { Text("Keep focusing") } },
    )
}

@Composable
private fun Starter(state: State, allowed: Boolean, change: Change) {
    var minutes by remember { mutableFloatStateOf(state.minutes.toFloat()) }
    var rounds by remember { mutableIntStateOf(1) }
    var task by remember { mutableStateOf("") }

    Tile(color = Lime) {
        Label("Start a focus session")
        Big("${minutes.toInt()} min" + if (rounds > 1) " × $rounds" else "")
        Slider(
            value = minutes,
            onValueChange = { minutes = it },
            valueRange = 5f..180f,
            steps = 34,
            colors = SliderDefaults.colors(thumbColor = Ink, activeTrackColor = Ink, inactiveTrackColor = Color(0x330E0F13)),
        )
        Choices(profileNames.map { it to it }, state.profile) { change { setProfile(it) } }
        Choices(listOf(1 to "No breaks", 2 to "2 rounds", 3 to "3 rounds", 4 to "4 rounds"), rounds) { rounds = it }
        if (rounds > 1) Text("5 minute break between rounds.")
        OutlinedTextField(
            value = task,
            onValueChange = { task = it.take(60) },
            label = { Text("What are you working on?") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Ink, unfocusedTextColor = Ink, cursorColor = Ink,
                focusedBorderColor = Ink, unfocusedBorderColor = Ink,
                focusedLabelColor = Ink, unfocusedLabelColor = Ink,
            ),
        )
        Button(
            onClick = { change { startSession(minutes.toInt(), rounds, 5, task.trim()) } },
            enabled = allowed && state.blocked.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(Ink, Color.White, Color(0x550E0F13), Color.White),
            shape = RoundedCornerShape(32.dp),
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text("Start focus") }
        if (state.blocked.isEmpty()) Text("Pick apps for ${state.profile} in the Apps tab first.")
    }
}

@Composable
private fun Warning(title: String, why: String, grant: () -> Unit) {
    Tile(color = Coral) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(why)
        Button(onClick = grant, colors = ButtonDefaults.buttonColors(Ink, Color.White)) { Text("Grant") }
    }
}
