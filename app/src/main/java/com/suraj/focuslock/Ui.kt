package com.suraj.focuslock

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val tabs = listOf(
    "Today" to R.drawable.ic_today,
    "Insights" to R.drawable.ic_insights,
    "Apps" to R.drawable.ic_apps,
    "You" to R.drawable.ic_you,
)

typealias Change = (Store.() -> Unit) -> Unit

private data class Snapshot(val state: State, val minute: Long, val active: Boolean, val scheduled: Boolean)

/** Room at the bottom of each tab, so the floating bar never hides anything. */
val TabBarSpace = 96.dp

@Composable
fun FocusApp(resumes: Int, wasStopped: Boolean) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var revision by remember { mutableIntStateOf(0) }
    var tab by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var minimised by remember { mutableStateOf(false) }
    // Read every second, but the screen is only redrawn when something is different.
    fun take(): Snapshot {
        val now = store.state()
        return Snapshot(now, System.currentTimeMillis() / 60_000, now.sessionActive, now.scheduleActive)
    }
    var snapshot by remember { mutableStateOf(take()) }
    LaunchedEffect(resumes) {
        while (true) {
            snapshot = take()
            delay(1000)
        }
    }
    val state = snapshot.state
    var youPage by rememberSaveable { mutableStateOf("") }
    val saved = rememberSaveableStateHolder()
    val apps by produceState(emptyList<AppInfo>(), resumes) {
        value = withContext(Dispatchers.IO) { Apps.load(context) }
    }
    val history by produceState<History>(emptyMap(), resumes, state.watched) {
        value = withContext(Dispatchers.IO) { Tracker.capture(context) }
    }
    // Looked up once each time the app starts. No internet just means no card.
    val update by produceState<Update?>(null) {
        value = withContext(Dispatchers.IO) { runCatching { Updates.latest(context) }.getOrNull() }
    }
    val usual = remember(revision, resumes) { store.suggestion() }
    val change: Change = { action ->
        store.action()
        snapshot = take()
        revision++
        BlockerService.sync(context)
        FocusWidget.update(context)
    }
    val open: (String) -> Unit = { detail = it }
    val running = state.sessionActive && !minimised
    // A new session always opens full screen again.
    LaunchedEffect(state.sessionActive) { if (!state.sessionActive) minimised = false }

    BackHandler(detail != null || tab != 0) {
        if (detail != null) detail = null else tab = 0
    }
    BackHandler(running) { minimised = true }
    BackHandler(creating) { creating = false }

    FocusTheme(state.theme, state.accent, darkBars = running) {
        if (!state.onboarded) {
            Onboarding(resumes, apps, change)
        } else Box(Modifier.fillMaxSize()) {
            val modifier = Modifier.fillMaxSize().statusBarsPadding().imePadding()
            // The bar hides while typing, so it never covers the field.
            val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
            val screen: Any = detail ?: tab
            AnimatedContent(
                targetState = screen,
                transitionSpec = {
                    (fadeIn(tween(250)) + slideInVertically(tween(300)) { it / 14 }) togetherWith
                        fadeOut(tween(120))
                },
                label = "screen",
            ) { target ->
                saved.SaveableStateProvider(target) { when (target) {
                    is String -> AppDetail(
                        modifier, state, history, target, apps.firstOrNull { it.pkg == target }, change,
                    ) { detail = null }
                    0 -> TodayScreen(
                        modifier, state, apps, usual, update, resumes, wasStopped, change,
                        chooseApps = { tab = 2 },
                        report = { youPage = "My progress"; tab = 3 },
                    ) {
                        if (state.sessionActive) minimised = false else creating = true
                    }
                    1 -> InsightsScreen(modifier, state, history, apps, change, open)
                    2 -> AppsScreen(modifier, state, apps, change)
                    else -> YouScreen(modifier, state, apps, youPage, { youPage = it }, change)
                } }
            }
            if (!typing) NavBar(tab, Modifier.align(Alignment.BottomCenter)) {
                // Tapping the tab you are on goes back to its first page.
                if (it == tab) youPage = ""
                tab = it
                detail = null
            }

            AnimatedVisibility(
                creating && !state.sessionActive,
                enter = slideInVertically { it },
                exit = slideOutVertically { it },
            ) {
                NewSession(state, Usage.ready(context), change) { creating = false }
            }
            AnimatedVisibility(running, enter = fadeIn(), exit = fadeOut()) {
                RunningScreen(state, apps, change) { minimised = true }
            }
            if (state.celebrate > 0) Celebration(state.celebrate) { change { dismissCelebration() } }
        }
    }
}

/** The floating, see-through bar at the bottom. */
@Composable
private fun NavBar(selected: Int, modifier: Modifier, pick: (Int) -> Unit) {
    val tap = rememberTap()
    Row(
        modifier.navigationBarsPadding().padding(horizontal = 18.dp, vertical = 12.dp)
            .fillMaxWidth().shadow(14.dp, CircleShape).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)).padding(5.dp),
    ) {
        tabs.forEachIndexed { i, (label, icon) ->
            val on = i == selected
            val ink = if (on) Accented else Muted
            Column(
                Modifier.weight(1f).clip(CircleShape)
                    .background(if (on) Accented.copy(alpha = 0.13f) else Color.Transparent)
                    .clickable { tap(); pick(i) }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(painterResource(icon), null, Modifier.size(23.dp), tint = ink)
                Text(label, color = ink, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun TodayScreen(
    modifier: Modifier,
    state: State,
    apps: List<AppInfo>,
    usual: Usual?,
    update: Update?,
    resumes: Int,
    wasStopped: Boolean,
    change: Change,
    chooseApps: () -> Unit,
    report: () -> Unit,
    start: () -> Unit,
) {
    val context = LocalContext.current
    val usageOk = remember(resumes) { Usage.hasUsageAccess(context) }
    val overlayOk = remember(resumes) { Settings.canDrawOverlays(context) }
    val batteryOk = remember(resumes) {
        context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName)
    }
    val today = LocalDate.now()
    val tries = state.week.lastOrNull()?.attempts ?: 0
    val done = state.todayMinutes
    val now = LocalDateTime.now()
    val next = state.schedules.mapNotNull { s -> Extras.nextStart(s, now)?.let { s to it } }.minByOrNull { it.second }
    val exam = state.exam?.takeIf { it.day >= today.toEpochDay() }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.padding(top = 12.dp)) {
            Text(
                today.format(DateTimeFormatter.ofPattern("EEEE d MMMM")).uppercase(),
                color = Muted,
                style = MaterialTheme.typography.labelMedium,
            )
            Heading(if (state.userName.isBlank()) "Today" else "Hi, ${state.userName.trim()}")
        }

        if (!usageOk) Warning("Usage access", "Needed to see which app is open.") {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        if (!overlayOk) Warning("Display over other apps", "Needed for the block screen.") {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            )
        }
        if (wasStopped) Tile(color = Color(0xFFC23B2A)) {
            Text("Your phone had stopped the blocker. It has been restarted. Set battery use to Unrestricted to prevent this.")
        }
        if (!batteryOk) Warning("Battery restriction", "Your phone may stop the blocker.") {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        update?.let { UpdateCard(it, state.locked) }
        UnlockedApps(state, apps, change)

        Tile {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Ring(done.toFloat() / state.goal.coerceAtLeast(1), Accented, Modifier.size(220.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$done", style = MaterialTheme.typography.displayLarge)
                        Text("of ${state.goal} minutes", color = Muted)
                    }
                }
                Text(
                    when {
                        done >= state.goal -> "Goal reached. Nice work."
                        done == 0 -> "No focus yet today."
                        else -> "${state.goal - done} minutes to reach your goal."
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
                if (state.bonus > 0) Text("+${state.bonus} min earned on your limits", color = Muted)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(Modifier.weight(1f)) {
                Text("Streak", color = Muted, style = MaterialTheme.typography.bodySmall)
                Big(if (state.streak == 1) "1 day" else "${state.streak} days")
            }
            Tile(Modifier.weight(1f)) {
                Text("Blocked today", color = Muted, style = MaterialTheme.typography.bodySmall)
                Big(if (tries == 1) "1 time" else "$tries times")
            }
        }

        if (usual != null && usageOk && overlayOk && !state.sessionActive) UsualCard(usual, state, apps, change)

        if (state.blocked.isEmpty() && !state.sessionActive) {
            Text("Nothing is blocked yet.", Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            PrimaryButton("Choose apps to block", onClick = chooseApps)
        } else {
            PrimaryButton(if (state.sessionActive) "Show running session" else "Start focusing", onClick = start)
        }

        val coming = listOfNotNull(
            next?.let {
                "${it.first.label.ifBlank { "${it.first.profile} schedule" }} starts in ${Analytics.duration(it.second.toInt())}"
            },
            exam?.let {
                val days = it.day - today.toEpochDay()
                if (days == 0L) "${it.name} is today" else "${it.name} in $days days"
            },
        )
        if (today.dayOfWeek == java.time.DayOfWeek.MONDAY && state.sessions > 0) {
            TextButton(onClick = report, modifier = Modifier.fillMaxWidth()) { Text("See your weekly report") }
        }
        coming.forEach {
            Text(it, Modifier.fillMaxWidth(), color = Muted, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(TabBarSpace))
    }
}

/** Offers the habit as a one-tap session or a daily schedule. */
@Composable
private fun UsualCard(usual: Usual, state: State, apps: List<AppInfo>, change: Change) {
    val names = apps.filter { it.pkg in state.profiles[usual.profile].orEmpty() }.map { it.name }
    Tile {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("You usually focus around ${clock(usual.start)}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { change { dismiss(usual.key) } }) { Text("Hide") }
        }
        Text(
            "${usual.profile}, ${usual.minutes} min" +
                if (names.isEmpty()) "" else " · " + names.take(2).joinToString() +
                    if (names.size > 2) " and ${names.size - 2} more" else "",
            color = Muted,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { change { setProfile(usual.profile); startSession(usual.minutes) } }) { Text("Start now") }
            OutlinedButton(onClick = {
                change {
                    setSchedules(
                        state.schedules + Schedule(
                            (1..7).toSet(), usual.start, (usual.start + usual.minutes) % (24 * 60),
                            profile = usual.profile,
                        )
                    )
                }
            }) { Text("Every day") }
        }
    }
}

@Composable
private fun Warning(title: String, why: String, grant: () -> Unit) {
    Group {
        ListRow(
            title,
            why,
            leading = { IconSquare(R.drawable.ic_lock, Color(0xFFFF3B30)) },
            last = true,
            onClick = grant,
        )
    }
}
