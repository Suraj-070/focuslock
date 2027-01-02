package com.suraj.focuslock

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    // 28 December 2026 is a Monday.
    private fun monday(hour: Int, minute: Int = 0) = LocalDateTime.of(2026, 12, 28, hour, minute)
    private fun millis(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val now = millis(monday(10))

    private fun state(
        sessionEnd: Long = 0,
        schedules: List<Schedule> = emptyList(),
        limits: Map<String, Int> = emptyMap(),
        unlocked: Map<String, Long> = emptyMap(),
    ) = State(
        profiles = mapOf("Study" to setOf("video"), "Work" to setOf("chat")),
        profile = "Study", sessionProfile = "Study", minutes = 30,
        unlocked = unlocked, unlocks = 0, userName = "", message = "", sound = "none",
        sessionEnd = sessionEnd, strict = false, schedules = schedules, limits = limits,
        attempts = 0, sessions = 0, focusMinutes = 0, streak = 0,
    )

    @Test fun daytimeScheduleIncludesStartAndExcludesEnd() {
        val s = Schedule(setOf(1), 9 * 60, 12 * 60)
        assertTrue(s.isActive(monday(9)))
        assertFalse(s.isActive(monday(12)))
        assertFalse(s.isActive(monday(10).plusDays(1)))
    }

    @Test fun overnightScheduleContinuesIntoNextMorning() {
        val s = Schedule(setOf(1), 22 * 60, 6 * 60)
        assertTrue(s.isActive(monday(23)))
        assertTrue(s.isActive(monday(5).plusDays(1)))
        assertFalse(s.isActive(monday(5)))
        assertEquals(millis(monday(6).plusDays(1)), s.endsAt(monday(23)))
    }

    @Test fun sessionBlocksOnlyItsProfile() {
        val s = state(sessionEnd = now + 60_000)
        assertNotNull(Rules.block("video", s, now) { 0 })
        assertNull(Rules.block("chat", s, now) { 0 })
    }

    @Test fun scheduleUsesItsOwnProfile() {
        val s = state(schedules = listOf(Schedule(setOf(1), 9 * 60, 12 * 60, profile = "Work")))
        assertNotNull(Rules.block("chat", s, now) { 0 })
        assertNull(Rules.block("video", s, now) { 0 })
    }

    @Test fun emergencyUnlockOverridesUntilItExpires() {
        val s = state(sessionEnd = now + 3_600_000, unlocked = mapOf("video" to now + 60_000))
        assertNull(Rules.block("video", s, now) { 0 })
        assertNotNull(Rules.block("video", s, now + 60_000) { 0 })
    }

    @Test fun unlockLastsUntilEveryCurrentBlockEnds() {
        val session = state(sessionEnd = now + 3_600_000)
        assertEquals(now + 3_600_000, Rules.openUntil("video", session, now) { 0 })
        val both = state(sessionEnd = now + 60_000, schedules = listOf(Schedule(setOf(1), 9 * 60, 12 * 60)))
        assertEquals(millis(monday(12)), Rules.openUntil("video", both, now) { 0 })
        val limit = state(limits = mapOf("game" to 15))
        assertEquals(millis(monday(0).plusDays(1)), Rules.openUntil("game", limit, now) { 15 * 60_000L })
    }

    @Test fun dailyLimitBlocksOnceUsedUp() {
        val s = state(limits = mapOf("game" to 15))
        assertNull(Rules.block("game", s, now) { 14 * 60_000L })
        assertNotNull(Rules.block("game", s, now) { 15 * 60_000L })
    }

    @Test fun pauseAsksAgainAfterThePassExpires() {
        val s = state().copy(pause = setOf("social"), passes = mapOf("social" to now + 60_000))
        assertNull(Rules.block("social", s, now) { 0 })
        assertTrue(Rules.block("social", s, now + 60_000) { 0 }!!.pause)
    }

    @Test fun freezeCoversOneMissedDay() {
        assertEquals(4, Rules.streakAfterSession(3, 98, 100, freezes = 1))
        assertEquals(0, Rules.freezesAfterSession(1, 3, 98, 100))
        assertEquals(1, Rules.streakAfterSession(3, 97, 100, freezes = 1))
        assertEquals(1, Rules.freezesAfterSession(0, 6, 99, 100))
    }

    @Test fun streakGrowsOncePerDayAndLapses() {
        assertEquals(4, Rules.streakAfterSession(3, 99, 100))
        assertEquals(3, Rules.streakAfterSession(3, 100, 100))
        assertEquals(1, Rules.streakAfterSession(3, 98, 100))
        assertEquals(3, Rules.visibleStreak(3, 99, 100))
        assertEquals(0, Rules.visibleStreak(3, 98, 100))
    }
}
