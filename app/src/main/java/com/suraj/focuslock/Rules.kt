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

        val limit = state.limits[pkg] ?: return null
        if (usedToday() < limit * 60_000L) return null
        val midnight = time.toLocalDate().plusDays(1).atStartOfDay(zone)
        return Block("Daily limit of $limit minutes reached", midnight.toInstant().toEpochMilli())
    }

    /** Streak after completing a session today. Days are epoch days. */
    fun streakAfterSession(streak: Int, lastDay: Long, today: Long) = when (lastDay) {
        today -> streak.coerceAtLeast(1)
        today - 1 -> streak + 1
        else -> 1
    }

    /** Streak to display: it lapses once a whole day is missed. */
    fun visibleStreak(streak: Int, lastDay: Long, today: Long) =
        if (today - lastDay <= 1) streak else 0
}
