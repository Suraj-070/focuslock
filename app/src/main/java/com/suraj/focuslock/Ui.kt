package com.suraj.focuslock

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.ui.text.style.TextAlign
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

    FocusTheme(state.theme, state.accent) {
        if (!state.onboarded) {
            Onboarding(resumes, apps, change)
        } else Box {
            Scaffold(
                bottomBar = {
                    NavBar(tab) { tab = it; detail = null }
                }
            ) { padding ->
                val modifier = Modifier.padding(padding).fillMaxSize()
                val screen: Any = detail ?: tab
                AnimatedContent(
                    targetState = screen,
                    transitionSpec = {
                        (fadeIn(tween(250)) + slideInVertically(tween(300)) { it / 14 }) togetherWith
                            fadeOut(tween(120))
                    },
                    label = "screen",
                ) { target ->
                    when (target) {
                        is String -> AppDetail(
                            modifier, state, history, target, apps.firstOrNull { it.pkg == target }, change,
                        ) { detail = null }
                        0 -> TodayScreen(modifier, state, history, apps, resumes, wasStopped, tick, change, open) { tab = 1 }
                        1 -> InsightsScreen(modifier, state, history, apps, change, open)
                        2 -> AppsScreen(modifier, state, apps, change)
                        else -> YouScreen(modifier, state, change)
                    }
                }
            }
            if (state.celebrate > 0) Celebration(state.celebrate) { change { dismissCelebration() } }
        }
    }
}

/** The floating dark pill at the bottom. */
@Composable
private fun NavBar(selected: Int, pick: (Int) -> Unit) {
    val tap = rememberTap()
    Row(
        Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth().clip(CircleShape).background(Color(0xFF16181E)).padding(6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        tabs.forEachIndexed { i, (label, icon) ->
            val on = i == selected
            Row(
                Modifier.clip(CircleShape).background(if (on) Accented else Color.Transparent)
                    .clickable { tap(); pick(i) }.animateContentSize()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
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

        val day = today.toEpochDay()
        val score = Extras.score(
            state.goal,
            state.todayMinutes,
            state.week.lastOrNull()?.reasons?.values?.sum() ?: 0,
            state.streak,
            state.watched.mapNotNull { history[day]?.get(it)?.minutes }.takeIf { it.isNotEmpty() }?.sum(),
            Analytics.average(history, state.watched, day - 14, day - 1),
        )
        Tile(color = Color(0xFF16181E), ink = Color.White) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ring(score / 100f, Accented, Modifier.size(112.dp)) { Big("$score") }
                Column(Modifier.padding(start = 16.dp)) {
                    Label("Focus score")
                    Text(
                        when {
                            score >= 80 -> "Excellent day."
                            score >= 55 -> "Solid. One more session lifts it."
                            else -> "Start a session to lift it."
                        }
                    )
                }
            }
        }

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

        if (state.watched.isEmpty()) Tile(color = Accented) {
            Label("Analytics")
            Text("Pick the apps you want to keep an eye on to see time, opens and trends.")
            Button(onClick = insights, colors = ButtonDefaults.buttonColors(Ink, Color.White)) { Text("Choose apps") }
        } else Tile {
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

/** The dark card with the liquid timer while a session runs. */
@Composable
private fun Running(state: State, tick: Int, change: Change) {
    var confirmUnlock by remember { mutableStateOf(false) }
    val phase = remember(tick, state.sessionEnd) { state.phase() }
    val now = System.currentTimeMillis()
    val left = ((phase.endsAt - now) / 1000).coerceAtLeast(0)
    val total = (state.sessionEnd - state.sessionStart).coerceAtLeast(1)

    Tile(color = Color(0xFF16181E), ink = Color.White) {
        Label(
            (if (phase.rest) "Break" else "${state.sessionProfile} focus") +
                if (state.rounds > 1) " · round ${phase.round} of ${state.rounds}" else ""
        )
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            LiquidOrb(
                (now - state.sessionStart).toFloat() / total,
                if (phase.rest) Lilac else Accented,
                Modifier.size(240.dp),
            ) {
                Text(
                    "%d:%02d".format(left / 60, left % 60),
                    style = MaterialTheme.typography.displayLarge,
                    color = Color.White,
                )
            }
        }
        if (state.task.isNotBlank()) Text(state.task, style = MaterialTheme.typography.titleMedium)
        if (phase.rest) Text("Apps are open until the break ends.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(
                if (state.strict) "Locked by strict mode" else "Stop session",
                enabled = !state.strict,
            ) { change { stopSession() } }
            Pill("Emergency unlock", selected = false) { confirmUnlock = true }
        }
    }

    if (confirmUnlock) UnlockDialog(state, { confirmUnlock = false }) { why ->
        change { emergencyUnlock(null, why) }
    }
}

@Composable
private fun UnlockDialog(state: State, close: () -> Unit, unlock: (String) -> Unit) {
    var reason by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableStateOf("") }
    val chosen = reason

    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (chosen == null) "Why unlock?" else "Type to unlock") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (chosen == null) {
                    Text("Unlocking ends your session and resets your streak.")
                    listOf("Urgent message", "Work or study", "Something important", "Just bored").forEach { why ->
                        Pill(why, Modifier.fillMaxWidth(), selected = false) {
                            if (state.typeUnlock) reason = why else { close(); unlock(why) }
                        }
                    }
                } else {
                    Text(state.phrase, style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(value = typed, onValueChange = { typed = it }, modifier = Modifier.fillMaxWidth())
                    Pill("Unlock", Modifier.fillMaxWidth(), enabled = Extras.matches(typed, state.phrase)) {
                        close()
                        unlock(chosen)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Keep focusing") } },
    )
}

@Composable
private fun Starter(state: State, allowed: Boolean, change: Change) {
    var minutes by remember { mutableIntStateOf(state.minutes) }
    var rounds by remember { mutableIntStateOf(1) }
    var rest by remember { mutableIntStateOf(5) }
    var task by remember { mutableStateOf("") }
    var naming by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Preset?>(null) }

    Tile(color = Accented) {
        Label("Start a focus session")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Pill("−5", selected = false, enabled = minutes > 5) { minutes = (minutes - 5).coerceAtLeast(5) }
            Text(
                "$minutes" + if (rounds > 1) " × $rounds" else "",
                Modifier.weight(1f),
                style = MaterialTheme.typography.displayLarge,
                textAlign = TextAlign.Center,
            )
            Pill("+5", selected = false, enabled = minutes < 180) { minutes = (minutes + 5).coerceAtMost(180) }
        }
        Choices(listOf(15, 25, 45, 60, 90).map { it to "$it min" }, minutes) { minutes = it }

        Label("Presets")
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.presets.forEach { preset ->
                val on = preset.focus == minutes && preset.rounds == rounds && preset.rest == rest
                Pill("${preset.name} ${preset.focus}/${preset.rest}", selected = on) {
                    // A second tap on the chosen preset offers to remove it.
                    if (on) removing = preset
                    minutes = preset.focus
                    rest = preset.rest
                    rounds = preset.rounds
                }
            }
            Pill("+ Save", selected = false) { naming = true }
        }

        Label("Blocks")
        Choices(profileNames.map { it to it }, state.profile) { change { setProfile(it) } }
        Label("Rounds")
        Choices(listOf(1, 2, 3, 4).map { it to "$it" }, rounds) { rounds = it }
        if (rounds > 1) Choices(listOf(5, 10, 15).map { it to "$it min break" }, rest) { rest = it }
        OutlinedTextField(
            value = task,
            onValueChange = { task = it.take(60) },
            label = { Text("What are you working on?") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = CircleShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Ink, unfocusedTextColor = Ink, cursorColor = Ink,
                focusedBorderColor = Ink, unfocusedBorderColor = Ink,
                focusedLabelColor = Ink, unfocusedLabelColor = Ink,
            ),
        )
        HoldButton("Hold to start", allowed && state.blocked.isNotEmpty()) {
            change { startSession(minutes, rounds, rest, task.trim()) }
        }
        if (state.blocked.isEmpty()) Text("Pick apps for ${state.profile} in the Apps tab first.")
    }

    if (naming) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text("Name this preset") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it.take(20) }, singleLine = true) },
            confirmButton = {
                TextButton(
                    onClick = {
                        change { setPresets(state.presets + Preset(name.trim(), minutes, rest, rounds)) }
                        naming = false
                    },
                    enabled = name.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { naming = false }) { Text("Cancel") } },
        )
    }

    removing?.let { preset ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${preset.name}?") },
            confirmButton = {
                TextButton(onClick = { change { setPresets(state.presets - preset) }; removing = null }) {
                    Text("Remove")
                }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Keep") } },
        )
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
