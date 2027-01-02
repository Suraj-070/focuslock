package com.suraj.focuslock

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

/** Room at the bottom of each tab, so the floating bar never hides anything. */
val TabBarSpace = 96.dp

@Composable
fun FocusApp(resumes: Int, wasStopped: Boolean) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var revision by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    var tab by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var minimised by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { delay(1000); tick++ } }

    val state = remember(revision, tick, resumes) { store.state() }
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
    val change: Change = { action ->
        store.action()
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
            val modifier = Modifier.fillMaxSize().statusBarsPadding()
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
                    0 -> TodayScreen(
                        modifier, state, history, apps, update, resumes, wasStopped, change, open,
                        insights = { tab = 1 },
                        start = { if (state.sessionActive) minimised = false else creating = true },
                    )
                    1 -> InsightsScreen(modifier, state, history, apps, change, open)
                    2 -> AppsScreen(modifier, state, apps, change)
                    else -> YouScreen(modifier, state, change)
                }
            }
            NavBar(tab, Modifier.align(Alignment.BottomCenter)) { tab = it; detail = null }

            AnimatedVisibility(
                creating && !state.sessionActive,
                enter = slideInVertically { it },
                exit = slideOutVertically { it },
            ) {
                NewSession(state, Usage.ready(context), change) { creating = false }
            }
            AnimatedVisibility(running, enter = fadeIn(), exit = fadeOut()) {
                RunningScreen(state, apps, tick, change) { minimised = true }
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

/** Three rings, one inside the other. */
@Composable
private fun Rings(values: List<Pair<Float, Color>>, description: String) {
    val shown = values.map { (value, color) ->
        animateFloatAsState(value.coerceIn(0f, 1f), tween(900), label = "ring").value to color
    }
    Canvas(Modifier.size(146.dp).semantics { contentDescription = description }) {
        val width = 16.dp.toPx()
        shown.forEachIndexed { i, (value, color) ->
            val inset = width / 2 + i * (width + 3.dp.toPx())
            val area = Size(size.width - inset * 2, size.height - inset * 2)
            val stroke = Stroke(width, cap = StrokeCap.Round)
            drawArc(color.copy(alpha = 0.18f), 0f, 360f, false, Offset(inset, inset), area, style = stroke)
            drawArc(color, -90f, 360f * value, false, Offset(inset, inset), area, style = stroke)
        }
    }
}

@Composable
private fun Legend(name: String, value: String, unit: String, color: Color) {
    Column {
        Text(name, color = Muted, style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = color, style = MaterialTheme.typography.headlineSmall)
            Text(" $unit", color = color, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun TodayScreen(
    modifier: Modifier,
    state: State,
    history: History,
    apps: List<AppInfo>,
    update: Update?,
    resumes: Int,
    wasStopped: Boolean,
    change: Change,
    open: (String) -> Unit,
    insights: () -> Unit,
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
    val day = today.toEpochDay()
    val tries = state.week.lastOrNull()?.attempts ?: 0
    val watched = state.watched.mapNotNull { history[day]?.get(it)?.minutes }
        .takeIf { it.isNotEmpty() }?.sum()
    val usual = Analytics.average(history, state.watched, day - 14, day - 1)
    val score = Extras.score(
        state.goal, state.todayMinutes, state.week.lastOrNull()?.reasons?.values?.sum() ?: 0,
        state.streak, watched, usual,
    )
    val pink = Color(0xFFFF2D70)
    val green = Color(0xFF30D158)
    val blue = Color(0xFF0A84FF)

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
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Heading(if (state.userName.isBlank()) "Summary" else "Hi, ${state.userName.trim()}")
                }
                Box(Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF7A8294)), Alignment.Center) {
                    Text(
                        state.userName.trim().take(1).uppercase().ifEmpty { "F" },
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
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
            Label("Focus rings")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Rings(
                    listOf(
                        state.todayMinutes.toFloat() / state.goal to pink,
                        state.streak / 7f to green,
                        (5 - tries) / 5f to blue,
                    ),
                    "Focus ${state.todayMinutes} of ${state.goal} minutes, streak ${state.streak} days, $tries blocked tries",
                )
                Spacer(Modifier.weight(1f))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Legend("Focus", "${state.todayMinutes}", "/${state.goal} min", pink)
                    Legend("Streak", "${state.streak}", "days", green)
                    Legend("Calm", "$tries", if (tries == 1) "try" else "tries", blue)
                }
            }
            if (state.bonus > 0) Text("+${state.bonus} min earned on your limits", color = Muted)
        }

        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(Modifier.weight(1f).fillMaxHeight()) {
                Text("Screen time", color = Muted, style = MaterialTheme.typography.bodySmall)
                Big(watched?.let { Analytics.duration(it) } ?: "–")
                Text(
                    when {
                        watched == null -> "Watched apps"
                        usual == null || usual == 0 -> "Watched apps today"
                        watched <= usual -> "${100 - watched * 100 / usual}% under usual"
                        else -> "${watched * 100 / usual - 100}% over usual"
                    },
                    color = if (watched != null && usual != null && watched <= usual) Good else Muted,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Tile(Modifier.weight(1f).fillMaxHeight()) {
                Text("Focus score", color = Muted, style = MaterialTheme.typography.bodySmall)
                Big("$score")
                Text(
                    if (score >= 80) "Excellent" else if (score >= 55) "Solid" else "Start a session",
                    color = if (score >= 55) Good else Muted,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }

        UpNext(state, history, apps, open, insights)

        PrimaryButton(if (state.sessionActive) "Show running session" else "Start focusing", onClick = start)
        Spacer(Modifier.height(TabBarSpace))
    }
}

/** The next lock, an exam countdown and the watched app that is rising the most. */
@Composable
private fun UpNext(
    state: State,
    history: History,
    apps: List<AppInfo>,
    open: (String) -> Unit,
    insights: () -> Unit,
) {
    val day = LocalDate.now().toEpochDay()
    val now = LocalDateTime.now()
    val next = state.schedules.mapNotNull { s -> Extras.nextStart(s, now)?.let { s to it } }.minByOrNull { it.second }
    val rising = state.watched.mapNotNull { pkg ->
        val recent = Analytics.average(history, setOf(pkg), day - 7, day - 1)
        val before = Analytics.average(history, setOf(pkg), day - 14, day - 8)
        if (recent != null && before != null && recent - before >= 5) pkg to recent - before else null
    }.maxByOrNull { it.second }
    val exam = state.exam?.takeIf { it.day >= day }

    Group {
        if (next != null) ListRow(
            next.first.label.ifBlank { "${next.first.profile} schedule" },
            "Starts in ${Analytics.duration(next.second.toInt())}",
            leading = { IconSquare(R.drawable.ic_moon, Color(0xFF5E5CE6)) },
            last = rising == null && exam == null && state.watched.isNotEmpty(),
        ) {}
        if (exam != null) ListRow(
            exam.name,
            if (exam.day == day) "Today" else "${exam.day - day} days to go",
            leading = { IconSquare(R.drawable.ic_flame, Color(0xFFFF9500)) },
            last = rising == null && state.watched.isNotEmpty(),
        ) {}
        if (rising != null) {
            val app = apps.firstOrNull { it.pkg == rising.first }
            ListRow(
                "${app?.name ?: rising.first} is climbing",
                "${rising.second} min a day more than the week before",
                leading = { AppIcon(app, 32) },
                last = true,
                onClick = { open(rising.first) },
            )
        }
        if (state.watched.isEmpty()) ListRow(
            "See where your time goes",
            "Choose apps to watch",
            leading = { IconSquare(R.drawable.ic_insights, Color(0xFF0A84FF)) },
            last = true,
            onClick = insights,
        )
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
