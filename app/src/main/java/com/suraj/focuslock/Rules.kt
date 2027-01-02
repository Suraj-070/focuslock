package com.suraj.focuslock

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Where a session is: which round, whether it is a break, and when this part ends. */
data class Phase(val rest: Boolean, val round: Int, val endsAt: Long)

/** The blocking and streak decisions, kept free of Android code so they can be tested. */
/**
 * Which apps are on screen. With split screen or floating windows there can be more than one.
 * Going to the home screen forgets the rest, so a missed event cannot leave a block stuck.
 */
class Visible(private val home: Set<String>) {
    private val resumed = mutableSetOf<Pair<String, String>>()
    private var last: String? = null

    fun resume(pkg: String, activity: String) {
        if (pkg in home) resumed.clear() else resumed.add(pkg to activity)
        last = pkg
    }

    fun pause(pkg: String, activity: String) {
        resumed.remove(pkg to activity)
    }

    /** The newest app first, then any others still showing. */
    fun apps(): List<String> = (listOfNotNull(last) + resumed.map { it.first }).distinct()
}

object Rules {
    fun block(
        pkg: String,
        state: State,
        now: Long = System.currentTimeMillis(),
        usedToday: () -> Long,
    ): Block? {
        if ((state.unlocked[pkg] ?: 0L) > now) return null
        val zone = ZoneId.systemDefault()
        val time = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)

        if (state.sessionEnd > now && pkg in state.profiles[state.sessionProfile].orEmpty()) {
            val phase = state.phase(now)
            if (!phase.rest) return Block("${state.sessionProfile} focus session", phase.endsAt)
        }
        val schedule = state.schedules.firstOrNull { it.isActive(time) && pkg in state.appsOf(it) }
        if (schedule != null) {
            val name = schedule.label.ifBlank { "${schedule.profile} schedule" }
            return Block(name, schedule.endsAt(time))
        }

        val limit = state.limits[pkg]?.plus(state.bonus)
        if (limit != null && usedToday() >= limit * 60_000L) {
            val midnight = time.toLocalDate().plusDays(1).atStartOfDay(zone)
            return Block("Daily limit of $limit minutes reached", midnight.toInstant().toEpochMilli())
        }
        if (pkg in state.pause && (state.passes[pkg] ?: 0L) <= now) {
            return Block("Do you really want to open this?", 0, pause = true)
        }
        return null
    }

    /**
     * How long an emergency unlock lasts: until everything blocking [pkg] right now would have ended.
     * The next session, schedule or day blocks it again.
     */
    fun openUntil(pkg: String, state: State, now: Long, usedToday: () -> Long): Long {
        val zone = ZoneId.systemDefault()
        val time = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
        val midnight = time.toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val ends = mutableListOf<Long>()
        // The whole session, not just this round, so the next round does not lock the app again.
        if (state.sessionEnd > now && pkg in state.profiles[state.sessionProfile].orEmpty()) {
            ends.add(state.sessionEnd)
        }
        state.schedules.filter { it.isActive(time) && pkg in state.appsOf(it) }
            .forEach { ends.add(it.endsAt(time)) }
        val limit = state.limits[pkg]?.plus(state.bonus)
        if (limit != null && usedToday() >= limit * 60_000L) ends.add(midnight)
        return ends.maxOrNull() ?: midnight
    }

    /** Sessions alternate focus and break, starting and ending with focus. Lengths are minutes. */
    fun phase(now: Long, start: Long, end: Long, focus: Int, rest: Int, rounds: Int): Phase {
        if (rounds <= 1 || focus <= 0 || rest <= 0) return Phase(false, 1, end)
        val focusMs = focus * 60_000L
        val cycle = focusMs + rest * 60_000L
        val passed = (now - start).coerceAtLeast(0)
        val index = (passed / cycle).toInt().coerceAtMost(rounds - 1)
        val into = passed - index * cycle
        val cycleStart = start + index * cycle
        return if (into < focusMs || index == rounds - 1) {
            Phase(false, index + 1, cycleStart + focusMs)
        } else {
            Phase(true, index + 1, cycleStart + cycle)
        }
    }

    /** Milliseconds of actual focus in the first [passed] milliseconds; breaks do not count. */
    fun focused(passed: Long, focus: Int, rest: Int, rounds: Int): Long {
        if (rounds <= 1 || focus <= 0 || rest <= 0) return passed.coerceAtLeast(0)
        val focusMs = focus * 60_000L
        val cycle = focusMs + rest * 60_000L
        return (0 until rounds).sumOf { (passed - it * cycle).coerceIn(0, focusMs) }
    }

    /** 5 bonus minutes for every 30 focused today, up to 30. */
    fun earned(todayFocusMinutes: Int) = (todayFocusMinutes / 30 * 5).coerceAtMost(30)

    /** A freeze covers exactly one missed day. */
    private fun freezeCovers(lastDay: Long, today: Long, freezes: Int) =
        today - lastDay == 2L && freezes > 0

    /** Streak after completing a session today. Days are epoch days. */
    fun streakAfterSession(streak: Int, lastDay: Long, today: Long, freezes: Int = 0) = when {
        lastDay == today -> streak.coerceAtLeast(1)
        lastDay == today - 1 || freezeCovers(lastDay, today, freezes) -> streak + 1
        else -> 1
    }

    /** One freeze is earned every 7 streak days, holding at most 2. */
    fun freezesAfterSession(freezes: Int, streak: Int, lastDay: Long, today: Long): Int {
        if (lastDay == today) return freezes
        val left = if (freezeCovers(lastDay, today, freezes)) freezes - 1 else freezes
        val next = streakAfterSession(streak, lastDay, today, freezes)
        return if (next % 7 == 0) (left + 1).coerceAtMost(2) else left
    }

    /** Streak to display: it lapses once a day is missed with no freeze. */
    fun visibleStreak(streak: Int, lastDay: Long, today: Long, freezes: Int = 0) =
        if (today - lastDay <= 1 || freezeCovers(lastDay, today, freezes)) streak else 0

    fun level(focusMinutes: Int) = 1 + focusMinutes / 300
}
