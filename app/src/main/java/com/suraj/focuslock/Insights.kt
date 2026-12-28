package com.suraj.focuslock

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private val ranges = listOf(7 to "Week", 30 to "Month", 90 to "3 months")

/** "32 min less than the period before", or null without enough data. */
private fun difference(now: Int?, before: Int?): String? {
    if (now == null || before == null) return null
    val diff = now - before
    return if (diff == 0) "Same as before" else "${Analytics.duration(abs(diff))} ${if (diff < 0) "less" else "more"} than before"
}

private fun hours(start: Int) = "${clock(start * 60)} to ${clock((start + 2) * 60)}"

private fun dayLabel(day: Long, minutes: Int) =
    "${LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("EEE d MMM"))}: ${Analytics.duration(minutes)}"

/** When focus goes well, and when it gets broken. Uses the last 30 days. */
@Composable
private fun FocusPatterns(state: State) {
    val best = Extras.topHour(state.month.map { it.focusHours })
    val weak = Extras.topHour(state.month.map { it.unlockHours })
    val reason = state.month.flatMap { it.reasons.entries }
        .groupBy({ it.key }, { it.value })
        .maxByOrNull { it.value.sum() }

    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Tile(Modifier.weight(1f).fillMaxHeight(), Accented) {
            Label("Best focus time")
            Big(best?.let { clock(it * 60) } ?: "–")
            Text(if (best == null) "Finish a session to see it." else "You focus most when you start around then.")
        }
        Tile(Modifier.weight(1f).fillMaxHeight(), Lilac) {
            Label("Unlock pattern")
            Big(weak?.let { clock(it * 60) } ?: "None")
            Text(reason?.let { "Usually: ${it.key.lowercase()}" } ?: "No unlocks in 30 days.")
        }
    }
}

@Composable
fun InsightsScreen(
    modifier: Modifier,
    state: State,
    history: History,
    apps: List<AppInfo>,
    change: Change,
    open: (String) -> Unit,
) {
    var days by remember { mutableIntStateOf(7) }
    var choosing by remember { mutableStateOf(false) }
    val today = LocalDate.now().toEpochDay()
    val watched = state.watched

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Heading("Insights")
        FocusPatterns(state)

        if (watched.isEmpty() || choosing) {
            Text("Which apps should we watch? Time, opens and hours are saved only on this phone.")
            Tile {
                apps.forEach { app ->
                    val on = app.pkg in watched
                    Row(
                        Modifier.fillMaxWidth().clickable { change { setWatched(app.pkg, !on) } },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(app, 36)
                        Text(app.name, Modifier.weight(1f).padding(start = 12.dp))
                        Switch(checked = on, onCheckedChange = { change { setWatched(app.pkg, it) } })
                    }
                }
            }
            // Stays open while ticking several apps, until Done is pressed.
            LaunchedEffect(Unit) { choosing = true }
            Button(onClick = { choosing = false }, enabled = watched.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                Text("Done")
            }
        } else {
            Choices(ranges, days) { days = it }

            // Averages use finished days only, so a half-done today does not look like progress.
            val average = Analytics.average(history, watched, today - days, today - 1)
            val before = Analytics.average(history, watched, today - 2 * days, today - days - 1)

            Tile(color = Cobalt, ink = Color.White) {
                Label("Daily average")
                Big(average?.let { Analytics.duration(it) } ?: "Collecting")
                Text(difference(average, before) ?: "Trends appear as more days are saved.")
                val series = Analytics.series(history, watched, today - days + 1, today)
            Chart(series, Accented, { dayLabel(today - days + 1 + it, series[it]) })
            }

            Analytics.weakSpot(history, watched, today - days, today)?.let {
                Tile(color = Coral) {
                    Label("Your weak spot")
                    Big(hours(it))
                    Text("You use your watched apps most in these hours.")
                }
            }

            watched.sortedByDescending { Analytics.average(history, setOf(it), today - days, today - 1) ?: 0 }
                .forEach { pkg ->
                    val app = apps.firstOrNull { it.pkg == pkg }
                    val now = Analytics.average(history, setOf(pkg), today - days, today - 1)
                    val was = Analytics.average(history, setOf(pkg), today - 2 * days, today - days - 1)
                    Tile(Modifier.clickable { open(pkg) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(app)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(app?.name ?: pkg, style = MaterialTheme.typography.titleMedium)
                                Text(difference(now, was) ?: "Tap for details", style = MaterialTheme.typography.bodySmall)
                            }
                            Text(now?.let { Analytics.duration(it) } ?: "New", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                }

            TextButton(onClick = { choosing = true }) { Text("Change watched apps") }
        }
    }
}

@Composable
fun AppDetail(
    modifier: Modifier,
    state: State,
    history: History,
    pkg: String,
    app: AppInfo?,
    change: Change,
    back: () -> Unit,
) {
    val today = LocalDate.now().toEpochDay()
    val one = setOf(pkg)
    val name = app?.name ?: pkg
    val average = Analytics.average(history, one, today - 14, today - 1)
    val opens = Analytics.average(history, one, today - 14, today - 1) { it.opens }
    val weak = Analytics.weakSpot(history, one, today - 14, today)
    val since = state.lockedSince[pkg]
    val before = since?.let { Analytics.average(history, one, it - 30, it - 1) }
    val after = since?.let { Analytics.average(history, one, it, today - 1) }

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = back) { Text("‹ Back") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(app, 56)
            Column(Modifier.padding(start = 12.dp)) { Heading(name) }
        }

        Tile(color = Cobalt, ink = Color.White) {
            Label("Last 14 days")
            val series = Analytics.series(history, one, today - 13, today)
            Chart(series, Accented, { dayLabel(today - 13 + it, series[it]) })
            Text("Today: ${Analytics.duration(history[today]?.get(pkg)?.minutes ?: 0)}")
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(Modifier.weight(1f), Lilac) {
                Label("Per day")
                Big(average?.let { "$it m" } ?: "–")
            }
            Tile(Modifier.weight(1f), Accented) {
                Label("Opens a day")
                Big(opens?.toString() ?: "–")
            }
        }

        if (since != null && before != null && after != null) Tile {
            Label("Before and after your lock")
            Big("$before m → $after m")
            val saved = (before - after) * (today - since).toInt()
            Text(
                if (saved > 0) "About ${Analytics.duration(saved)} back since you added it."
                else "No time saved yet."
            )
        }

        if (weak != null) {
            val label = "$name lock"
            val added = state.schedules.any { it.apps == one && it.start == weak * 60 }
            Tile(color = Coral) {
                Label("Weak spot")
                Big(hours(weak))
                Button(
                    onClick = { change { addAppLock(pkg, label, weak * 60, (weak + 2) % 24 * 60) } },
                    enabled = !added,
                    colors = ButtonDefaults.buttonColors(Ink, Color.White),
                ) { Text(if (added) "Lock added" else "Lock it every day then") }
            }
        }

        val limit = state.limits[pkg]
        if (average != null) {
            val suggestion = Analytics.suggestedLimit(average)
            Tile {
                Label("Daily limit")
                Text(limit?.let { "Set to $it minutes a day." } ?: "Try $suggestion minutes a day.")
                if (limit == null) Button(onClick = { change { setLimit(pkg, suggestion) } }) {
                    Text("Set $suggestion minute limit")
                }
            }
        }
    }
}
