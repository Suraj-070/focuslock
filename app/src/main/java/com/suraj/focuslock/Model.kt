package com.suraj.focuslock

import java.time.LocalDateTime
import java.time.ZoneId

val profileNames = listOf("Study", "Work", "Sleep")

data class Block(val reason: String, val until: Long, val pause: Boolean = false)

/**
 * days: 1 = Monday ... 7 = Sunday. start and end are minutes after midnight.
 * A schedule blocks its own [apps] if it has any, otherwise the apps of its [profile].
 */
data class Schedule(
    val days: Set<Int>,
    val start: Int,
    val end: Int,
    val on: Boolean = true,
    val profile: String = "Study",
    val apps: Set<String> = emptySet(),
    val label: String = "",
) {
    /** When the current run of this schedule finishes. Call only while active. */
    fun endsAt(now: LocalDateTime = LocalDateTime.now()): Long {
        var at = now.toLocalDate().atStartOfDay().plusMinutes(end.toLong())
        if (!at.isAfter(now)) at = at.plusDays(1)
        return at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    fun isActive(now: LocalDateTime = LocalDateTime.now()): Boolean {
        if (!on) return false
        val minute = now.hour * 60 + now.minute
        val today = now.dayOfWeek.value
        val yesterday = if (today == 1) 7 else today - 1
        return if (start < end) {
            today in days && minute >= start && minute < end
        } else { // runs past midnight; the day chosen is the day it starts
            (today in days && minute >= start) || (yesterday in days && minute < end)
        }
    }
}

data class DayLog(
    val day: Long,
    val minutes: Int = 0,
    val attempts: Int = 0,
    val apps: Map<String, Int> = emptyMap(),
    val hours: Map<String, Int> = emptyMap(),
    val reasons: Map<String, Int> = emptyMap(),
    /** One entry per finished session: its minutes, or 0 for one that was broken. */
    val garden: List<Int> = emptyList(),
    /** Focus minutes by the hour a session started, and emergency unlocks by hour. */
    val focusHours: Map<String, Int> = emptyMap(),
    val unlockHours: Map<String, Int> = emptyMap(),
)

data class Exam(val name: String, val day: Long)

data class State(
    val profiles: Map<String, Set<String>>,
    val profile: String,
    val sessionProfile: String,
    val minutes: Int,
    val unlocked: Map<String, Long>,
    val unlocks: Int,
    val userName: String,
    val message: String,
    val sound: String,
    val sessionEnd: Long,
    val strict: Boolean,
    val schedules: List<Schedule>,
    val limits: Map<String, Int>,
    val attempts: Int,
    val sessions: Int,
    val focusMinutes: Int,
    val streak: Int,
    val pause: Set<String> = emptySet(),
    val passes: Map<String, Long> = emptyMap(),
    val theme: String = "system",
    val onboarded: Boolean = false,
    val freezes: Int = 0,
    val best: Int = 0,
    val week: List<DayLog> = emptyList(),
    val sessionStart: Long = 0,
    val focusLength: Int = 0,
    val breakLength: Int = 0,
    val rounds: Int = 1,
    val task: String = "",
    val goal: Int = 60,
    val earnOn: Boolean = false,
    val watched: Set<String> = emptySet(),
    val lockedSince: Map<String, Long> = emptyMap(),
    val exam: Exam? = null,
    val month: List<DayLog> = emptyList(),
    val presets: List<Preset> = emptyList(),
    val accent: String = "blue",
    val typeUnlock: Boolean = true,
    val phrase: String = Extras.DEFAULT_PHRASE,
    /** Minutes of the session that just finished, until the celebration is dismissed. */
    val celebrate: Int = 0,
) {
    val sessionActive get() = sessionEnd > System.currentTimeMillis()
    val scheduleActive get() = schedules.any { it.isActive() }
    val blocked: Set<String> get() = profiles[profile].orEmpty()
    val todayMinutes get() = week.lastOrNull()?.minutes ?: 0

    /** Extra minutes on every daily limit, earned by focusing today. */
    val bonus get() = if (earnOn) Rules.earned(todayMinutes) else 0

    fun appsOf(schedule: Schedule): Set<String> =
        schedule.apps.ifEmpty { profiles[schedule.profile].orEmpty() }

    fun phase(now: Long = System.currentTimeMillis()): Phase =
        Rules.phase(now, sessionStart, sessionEnd, focusLength, breakLength, rounds)

    /** True if this profile is being enforced right now. */
    fun inUse(name: String) =
        (sessionActive && sessionProfile == name) ||
            schedules.any { it.apps.isEmpty() && it.profile == name && it.isActive() }

    /** Strict mode: while focusing, rules can be tightened but not loosened. */
    val locked get() = strict && (sessionActive || scheduleActive)
    val needsService get() = sessionActive || schedules.any { it.on } || limits.isNotEmpty() || pause.isNotEmpty()
}
