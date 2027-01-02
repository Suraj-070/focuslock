package com.suraj.focuslock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import android.text.format.DateFormat
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import java.util.Date

/** A round dial: drag around it to set the minutes. */
@Composable
private fun Dial(minutes: Int, set: (Int) -> Unit) {
    val current by rememberUpdatedState(minutes)
    val update by rememberUpdatedState(set)
    val tap = rememberTap()
    val accent = Accented
    val rest = MaterialTheme.colorScheme.outlineVariant
    val knob = MaterialTheme.colorScheme.surfaceContainer

    fun move(at: Offset, width: Int, height: Int) {
        val next = Extras.dialMinutes(at.x - width / 2f, at.y - height / 2f, current)
        if (next != current) {
            tap()
            update(next)
        }
    }

    Box(Modifier.size(280.dp), Alignment.Center) {
        Canvas(
            Modifier.matchParentSize()
                // Screen readers treat the dial as a slider.
                .semantics {
                    contentDescription = "Session length, $minutes minutes"
                    setProgress { value -> update((value.roundToInt() / 5 * 5).coerceIn(5, 180)); true }
                }
                .pointerInput(Unit) { detectTapGestures { move(it, size.width, size.height) } }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        move(change.position, size.width, size.height)
                    }
                }
        ) {
            val radius = size.width / 2
            fun point(turn: Float, r: Float): Offset {
                val angle = turn * 2 * PI.toFloat()
                return Offset(radius + r * sin(angle), radius - r * cos(angle))
            }
            for (i in 0 until 60) {
                drawLine(
                    if (i <= minutes / 3) accent else rest,
                    point(i / 60f, radius - 4.dp.toPx()),
                    point(i / 60f, radius - 16.dp.toPx()),
                    3.dp.toPx(),
                    StrokeCap.Round,
                )
            }
            val at = point(minutes / 180f, radius - 40.dp.toPx())
            drawCircle(accent, 16.dp.toPx(), at)
            drawCircle(knob, 10.dp.toPx(), at)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$minutes", style = MaterialTheme.typography.displayLarge.copy(fontSize = MaterialTheme.typography.displayLarge.fontSize * 1.5f))
            Text("minutes, drag to change", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** The sheet that slides up to set up a session. */
@Composable
fun NewSession(state: State, allowed: Boolean, change: Change, close: () -> Unit) {
    var minutes by remember { mutableIntStateOf(state.minutes) }
    var rounds by remember { mutableIntStateOf(1) }
    var rest by remember { mutableIntStateOf(5) }
    var task by remember { mutableStateOf("") }
    var naming by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Preset?>(null) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = close) { Text("Cancel") }
                Text(
                    "New session",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                TextButton(onClick = { naming = true }) { Text("Save") }
            }

            Dial(minutes) { minutes = it }

            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
            }

            Label("Blocks")
            Segmented(profileNames.map { it to "$it (${state.profiles[it].orEmpty().size})" }, state.profile) {
                change { setProfile(it) }
            }
            Label("Rounds")
            Segmented(listOf(1, 2, 3, 4).map { it to "$it" }, rounds) { rounds = it }
            if (rounds > 1) Segmented(listOf(5, 10, 15).map { it to "$it min break" }, rest) { rest = it }

            Group {
                ListRow(
                    "Strict mode",
                    "No stopping until the time is up",
                    leading = { IconSquare(R.drawable.ic_lock, Color(0xFFFF2D55)) },
                    last = true,
                ) {
                    Toggle(state.strict, !state.locked, "Strict mode") { change { setStrict(it) } }
                }
            }

            OutlinedTextField(
                value = task,
                onValueChange = { task = it.take(60) },
                placeholder = { Text("What are you working on?") },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            )
            HoldButton("Hold to start", allowed && state.blocked.isNotEmpty(), Accented) {
                change { startSession(minutes, rounds, rest, task.trim()) }
                close()
            }
            if (!allowed) Text("Grant the permissions on the Today screen first.", color = Muted)
            else if (state.blocked.isEmpty()) Text("Pick apps for ${state.profile} in the Apps tab first.", color = Muted)
            Spacer(Modifier.height(12.dp))
        }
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

/** The dark screen with the glowing ring while a session runs. */
@Composable
fun RunningScreen(state: State, apps: List<AppInfo>, change: Change, minimise: () -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(1000)
            tick++
        }
    }
    var confirmUnlock by remember { mutableStateOf(false) }
    val phase = remember(tick, state.sessionEnd) { state.phase() }
    val now = System.currentTimeMillis()
    val left = ((phase.endsAt - now) / 1000).coerceAtLeast(0)
    val total = (state.sessionEnd - state.sessionStart).coerceAtLeast(1)
    val done = ((now - state.sessionStart).toFloat() / total).coerceIn(0f, 1f)
    val ends = Instant.ofEpochMilli(phase.endsAt).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("h:mm a"))
    val gradient = listOf(Color(0xFF64D2FF), Color(0xFF5E5CE6), Color(0xFFFF2D92), Color(0xFF64D2FF))

    Box(
        Modifier.fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xFF1B1B3A), Color.Black)))
            // Stops touches reaching the screen behind.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Pill(
                    (if (phase.rest) "Break" else "${state.sessionProfile} focus") +
                        if (state.rounds > 1) ", round ${phase.round} of ${state.rounds}" else "",
                    selected = false,
                    onClick = minimise,
                )
                Box(Modifier.padding(top = 20.dp).size(290.dp), Alignment.Center) {
                    LiquidOrb(done, Color(0xFF5E5CE6), Modifier.size(236.dp)) {}
                    Canvas(Modifier.matchParentSize()) {
                        val width = 20.dp.toPx()
                        val inset = width / 2
                        val area = Size(size.width - width, size.height - width)
                        drawArc(
                            Color.White.copy(alpha = 0.08f), 0f, 360f, false,
                            Offset(inset, inset), area, style = Stroke(width),
                        )
                        drawArc(
                            Brush.sweepGradient(gradient), -90f, 360f * (1f - done), false,
                            Offset(inset, inset), area, style = Stroke(width, cap = StrokeCap.Round),
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("%d:%02d".format(left / 60, left % 60), style = MaterialTheme.typography.displayLarge)
                        Text("ends at $ends", color = Color(0xFFB8B8C4))
                    }
                }
                if (state.task.isNotBlank()) Text(state.task, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (phase.rest) "Apps are open until the break ends." else "Your plant is growing.",
                    color = Color(0xFFB8B8C4),
                )
                UnlockedApps(state, apps, change)
                Spacer(Modifier.height(16.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.rounds <= 1) RoundButton(R.drawable.ic_plus, "Add 5 minutes", 64, false) {
                        change { addTime(5) }
                    }
                    if (!state.strict) RoundButton(R.drawable.ic_stop, "Stop session", 84, true) {
                        change { stopSession() }
                    }
                }
                if (state.strict) Text("Strict mode is on", color = Color(0xFFB8B8C4))
                TextButton(onClick = { confirmUnlock = true }) { Text("Emergency unlock", color = Color(0xFFFF8A80)) }
                TextButton(onClick = minimise) { Text("Use FocusLock", color = Color(0xFFB8B8C4)) }
            }
        }
    }

    if (confirmUnlock) UnlockDialog(state, apps, { confirmUnlock = false }) { pkg, why ->
        change { emergencyUnlock(pkg, why) }
    }
}

/** Apps opened with an emergency unlock, each with a button to block it again. */
@Composable
fun UnlockedApps(state: State, apps: List<AppInfo>, change: Change) {
    val now = System.currentTimeMillis()
    val open = state.unlocked.filterValues { it > now }.toList()
    if (open.isEmpty()) return
    val clock = DateFormat.getTimeFormat(LocalContext.current)
    val midnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    Group {
        open.forEachIndexed { i, (pkg, until) ->
            val app = apps.firstOrNull { it.pkg == pkg }
            ListRow(
                "${app?.name ?: pkg} is unlocked",
                if (until == midnight) "Open for the rest of today" else "Open until ${clock.format(Date(until))}",
                leading = { AppIcon(app, 32) },
                last = i == open.lastIndex,
            ) {
                TextButton(onClick = { change { relock(pkg) } }) { Text("Lock now") }
            }
        }
    }
}

@Composable
private fun RoundButton(icon: Int, label: String, size: Int, solid: Boolean, onClick: () -> Unit) {
    val tap = rememberTap()
    Box(
        Modifier.size(size.dp).clip(CircleShape)
            .background(if (solid) Color.White else Color.White.copy(alpha = 0.13f))
            .clickable { tap(); onClick() },
        Alignment.Center,
    ) {
        Icon(painterResource(icon), label, Modifier.size(30.dp), tint = if (solid) Color.Black else Color.White)
    }
}

/** Asks which app to open, then why. An empty choice means the whole session. */
@Composable
private fun UnlockDialog(
    state: State,
    apps: List<AppInfo>,
    close: () -> Unit,
    unlock: (String?, String) -> Unit,
) {
    var target by remember { mutableStateOf<String?>(null) }
    var reason by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableStateOf("") }
    val picked = target
    val chosen = reason
    val blocked = apps.filter { it.pkg in state.profiles[state.sessionProfile].orEmpty() }

    fun finish(why: String) {
        close()
        unlock(picked?.ifEmpty { null }, why)
    }

    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (picked == null) "Open which app?" else if (chosen == null) "Why?" else "Type to unlock") },
        text = {
            Column(
                Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (picked == null) {
                    blocked.forEach { app ->
                        ListRow(app.name, leading = { AppIcon(app, 32) }, onClick = { target = app.pkg })
                    }
                    TextButton(onClick = { target = "" }) { Text("End the whole session") }
                } else if (chosen == null) {
                    Text(
                        if (picked.isEmpty()) "This ends your session and resets your streak."
                        else "Only this app opens, until the block ends or you lock it again. Your streak resets."
                    )
                    listOf("Urgent message", "Work or study", "Something important", "Just bored").forEach { why ->
                        Pill(why, Modifier.fillMaxWidth(), selected = false) {
                            if (state.typeUnlock) reason = why else finish(why)
                        }
                    }
                } else {
                    Text(state.phrase, style = MaterialTheme.typography.titleLarge)
                    OutlinedTextField(value = typed, onValueChange = { typed = it }, modifier = Modifier.fillMaxWidth())
                    Pill("Unlock", Modifier.fillMaxWidth(), enabled = Extras.matches(typed, state.phrase)) {
                        finish(chosen)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Keep focusing") } },
    )
}
