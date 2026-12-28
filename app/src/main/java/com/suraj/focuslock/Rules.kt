package com.suraj.focuslock

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** The blocking and streak decisions, kept free of Android code so they can be tested. */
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
            return Block("${state.sessionProfile} focus session", state.sessionEnd)
        }
        val schedule = state.schedules.firstOrNull {
            it.isActive(time) && pkg in state.profiles[it.profile].orEmpty()
        }
        if (schedule != null) return Block("${schedule.profile} schedule", schedule.endsAt(time))

        val limit = state.limits[pkg]
        if (limit != null && usedToday() >= limit * 60_000L) {
            val midnight = time.toLocalDate().plusDays(1).atStartOfDay(zone)
            return Block("Daily limit of $limit minutes reached", midnight.toInstant().toEpochMilli())
        }
        if (pkg in state.pause && (state.passes[pkg] ?: 0L) <= now) {
            return Block("Do you really want to open this?", 0, pause = true)
        }
        return null
    }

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
