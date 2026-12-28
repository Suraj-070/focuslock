package com.suraj.focuslock

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private fun List<Map<String, Int>>.total(): List<Pair<String, Int>> =
    flatMap { it.entries }
        .groupBy({ it.key }, { it.value })
        .map { it.key to it.value.sum() }
        .sortedByDescending { it.second }

@Composable
fun StatsTab(modifier: Modifier, state: State, apps: List<AppInfo>) {
    val week = state.week
    val max = week.maxOfOrNull { it.minutes }?.coerceAtLeast(1) ?: 1
    val weekMinutes = week.sumOf { it.minutes }
    val topApps = week.map { it.apps }.total().take(3)
    val worstHour = week.map { it.hours }.total().firstOrNull()?.first?.toIntOrNull()
    val reasons = week.map { it.reasons }.total()
    val level = Rules.level(state.focusMinutes)

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Section("Level $level") {
            LinearProgressIndicator(
                progress = { (state.focusMinutes % 300) / 300f },
                modifier = Modifier.fillMaxWidth(),
            )
            Text("${300 - state.focusMinutes % 300} focus minutes to level ${level + 1}")
            Text("Streak: ${state.streak} days · Freezes: ${state.freezes} of 2")
            Text("A freeze covers one missed day. You earn one every 7 streak days.",
                style = MaterialTheme.typography.bodySmall)
        }

        Section("This week: ${weekMinutes / 60} h ${weekMinutes % 60} min") {
            week.forEach { day ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        LocalDate.ofEpochDay(day.day).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                        Modifier.width(44.dp),
                    )
                    LinearProgressIndicator(
                        progress = { day.minutes.toFloat() / max },
                        modifier = Modifier.weight(1f),
                    )
                    Text("${day.minutes}m", Modifier.padding(start = 8.dp).width(48.dp))
                }
            }
            Text("Distractions blocked: ${week.sumOf { it.attempts }}")
            worstHour?.let { Text("Hardest hour: %02d:00 to %02d:00".format(it, (it + 1) % 24)) }
        }

        if (topApps.isNotEmpty()) Section("Biggest distractions") {
            topApps.forEach { (pkg, times) ->
                Text("${apps.firstOrNull { it.pkg == pkg }?.name ?: pkg}: $times")
            }
        }

        if (reasons.isNotEmpty()) Section("Why you unlocked") {
            reasons.forEach { (why, times) -> Text("$why: $times") }
        }

        Section("All time") {
            Text("Focus time: ${state.focusMinutes / 60} h ${state.focusMinutes % 60} min")
            Text("Sessions: ${state.sessions}")
            Text("Best streak: ${state.best} days")
            Text("Distractions blocked: ${state.attempts}")
            Text("Emergency unlocks: ${state.unlocks}")
        }

        Section("Badges") {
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
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}
