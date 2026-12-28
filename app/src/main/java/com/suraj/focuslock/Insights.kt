package com.suraj.focuslock

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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

    Group {
        ListRow(
            "Best focus time",
            if (best == null) "Finish a session to see it" else "You focus most when you start then",
            leading = { IconSquare(R.drawable.ic_today, Color(0xFF30D158)) },
        ) { Text(best?.let { clock(it * 60) } ?: "–", color = Muted) }
        ListRow(
            "Unlock pattern",
            reason?.let { "Usually: ${it.key.lowercase()}" } ?: "No unlocks in 30 days",
            leading = { IconSquare(R.drawable.ic_lock, Color(0xFFFF9500)) },
            last = true,
        ) { Text(weak?.let { clock(it * 60) } ?: "None", color = Muted) }
    }
}

/** A thin bar showing one app's share of the largest. */
@Composable
private fun Meter(share: Float, color: Color) {
    Box(
        Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).fillMaxHeight().background(color))
    }
}

private val appColors = listOf(0xFFFF3B30, 0xFFAF52DE, 0xFF0A84FF, 0xFFFF9500, 0xFF30D158)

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
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.padding(top = 12.dp)) { Heading("Insights") }

        if (watched.isEmpty() || choosing) {
            Text("Which apps should we watch? Time, opens and hours are saved only on this phone.", color = Muted)
            // Stays open while ticking several apps, until Done is pressed.
            LaunchedEffect(Unit) { choosing = true }
            PrimaryButton("Done", enabled = watched.isNotEmpty()) { choosing = false }
            Group {
                apps.forEachIndexed { i, app ->
                    ListRow(app.name, app.category, leading = { AppIcon(app, 32) }, last = i == apps.lastIndex) {
                        Toggle(app.pkg in watched, description = "Watch ${app.name}") {
                            change { setWatched(app.pkg, it) }
                        }
                    }
                }
            }
            FocusPatterns(state)
        } else {
            Segmented(ranges, days) { days = it }

            // Averages use finished days only, so a half-done today does not look like progress.
            val average = Analytics.average(history, watched, today - days, today - 1)
            val before = Analytics.average(history, watched, today - 2 * days, today - days - 1)
            val series = Analytics.series(history, watched, today - days + 1, today)

            Tile {
                Text("Daily average", color = Muted, style = MaterialTheme.typography.bodySmall)
                Text(
                    average?.let { Analytics.duration(it) } ?: "Collecting",
                    style = MaterialTheme.typography.displaySmall,
                )
                Text(
                    difference(average, before) ?: "Trends appear as more days are saved.",
                    color = if (average != null && before != null && average <= before) Good else Muted,
                    style = MaterialTheme.typography.labelMedium,
                )
                Chart(series, Color(0xFF0A84FF), { dayLabel(today - days + 1 + it, series[it]) }, average = average)
            }

            val ranked = watched
                .map { it to (Analytics.average(history, setOf(it), today - days, today - 1) ?: 0) }
                .sortedByDescending { it.second }
            val top = ranked.firstOrNull()?.second?.coerceAtLeast(1) ?: 1
            Group {
                ranked.forEachIndexed { i, (pkg, minutes) ->
                    val app = apps.firstOrNull { it.pkg == pkg }
                    Row(
                        Modifier.fillMaxWidth().clickable { open(pkg) }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AppIcon(app, 34)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(app?.name ?: pkg)
                            Meter(minutes.toFloat() / top, Color(appColors[i % appColors.size]))
                        }
                        Text(Analytics.duration(minutes), color = Muted)
                        Text("›", color = Muted)
                    }
                }
            }

            Analytics.weakSpot(history, watched, today - days, today)?.let {
                Surface(shape = MaterialTheme.shapes.large, color = Color.Transparent, contentColor = Color.White) {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Brush.linearGradient(listOf(Color(0xFF4B47D6), Color(0xFFA0369B))))
                            .padding(18.dp),
                    ) {
                        Text("Weak spot: ${hours(it)}", style = MaterialTheme.typography.titleMedium)
                        Text("You use your watched apps most then.")
                    }
                }
            }

            FocusPatterns(state)
            TextButton(onClick = { choosing = true }) { Text("Change watched apps") }
        }
        Spacer(Modifier.height(TabBarSpace))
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
    val purple = Color(0xFFAF52DE)

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = back) { Text("‹ Insights") }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            AppIcon(app, 76)
            Text(name, style = MaterialTheme.typography.headlineSmall)
        }

        Tile {
            Label("Minutes a day")
            // Starts at the first saved day, so missing history is not drawn as zero.
            val first = (today - 27..today).firstOrNull { history[it]?.containsKey(pkg) == true } ?: today
            val series = Analytics.series(history, one, first, today)
            if (series.size < 2) Text("The line appears after a second day is saved.", color = Muted)
            else {
                LineChart(
                    series, purple, since?.let { (it - first).toInt() },
                    "Minutes a day, from ${series.first()} to ${series.last()}",
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${series.size - 1} days ago", color = Muted, style = MaterialTheme.typography.bodySmall)
                    Text("Today", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Tile(Modifier.weight(1f)) {
                Text("Per day", color = Muted, style = MaterialTheme.typography.bodySmall)
                Big(average?.let { "$it m" } ?: "–")
            }
            Tile(Modifier.weight(1f)) {
                Text("Opens a day", color = Muted, style = MaterialTheme.typography.bodySmall)
                Big(opens?.toString() ?: "–")
            }
        }

        if (since != null && before != null && after != null) Tile {
            Label("Before and after your lock")
            Big("$before m → $after m")
            val saved = (before - after) * (today - since).toInt()
            Text(
                if (saved > 0) "About ${Analytics.duration(saved)} back since you added it."
                else "No time saved yet.",
                color = if (saved > 0) Good else Muted,
            )
        }

        val limit = state.limits[pkg]
        val suggestion = average?.let { Analytics.suggestedLimit(it) }
        Group {
            if (weak != null) {
                val added = state.schedules.any { it.apps == one && it.start == weak * 60 }
                ListRow(
                    "Lock ${hours(weak)}",
                    "Your weak spot, every day",
                    leading = { IconSquare(R.drawable.ic_lock, Color(0xFFFF9500)) },
                ) {
                    // Turning a lock off again is done under You, Schedules.
                    Toggle(added, !added, "Lock these hours") {
                        change { addAppLock(pkg, "$name lock", weak * 60, (weak + 2) % 24 * 60) }
                    }
                }
            }
            ListRow(
                "Daily limit",
                when {
                    limit != null -> "$limit minutes a day"
                    suggestion != null -> "Try $suggestion minutes"
                    else -> "Set it in the Apps tab"
                },
                leading = { IconSquare(R.drawable.ic_today, Color(0xFF30D158)) },
                last = true,
            ) {
                Toggle(limit != null, !(limit != null && state.locked) && (limit != null || suggestion != null), "Daily limit") {
                    change { setLimit(pkg, if (it) suggestion ?: 30 else 0) }
                }
            }
        }
        Spacer(Modifier.height(TabBarSpace))
    }
}
