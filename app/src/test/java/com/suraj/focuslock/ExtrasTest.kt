package com.suraj.focuslock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtrasTest {
    @Test fun scoreRunsFromZeroToOneHundred() {
        assertEquals(100, Extras.score(60, 90, 0, 9, 10, 20))
        assertEquals(30, Extras.score(60, 0, 0, 0, null, null))
        assertEquals(0, Extras.score(60, 0, 3, 0, 40, 20))
    }

    @Test fun dialFollowsTheFinger() {
        assertEquals(45, Extras.dialMinutes(10f, 0f, 30))
        assertEquals(90, Extras.dialMinutes(0f, 10f, 60))
        assertEquals(180, Extras.dialMinutes(1f, -10f, 175))
        assertEquals(5, Extras.dialMinutes(-1f, -10f, 10))
    }

    @Test fun nextStartSkipsDaysNotChosen() {
        // 28 December 2026 is a Monday.
        val monday = java.time.LocalDateTime.of(2026, 12, 28, 10, 0)
        assertEquals(60L, Extras.nextStart(Schedule(setOf(1), 11 * 60, 12 * 60), monday))
        assertEquals(24L * 60 - 60, Extras.nextStart(Schedule(setOf(1, 2), 9 * 60, 12 * 60), monday))
        assertNull(Extras.nextStart(Schedule(setOf(1), 11 * 60, 12 * 60, on = false), monday))
    }

    @Test fun releaseTagsGiveTheBuildNumber() {
        assertEquals(12, Extras.buildOf("build-12"))
        assertNull(Extras.buildOf("v3.2"))
        assertNull(Extras.buildOf("12"))
    }

    @Test fun usualNeedsThreeDifferentDays() {
        val two = listOf(Started(10, 1260, "Study", 25), Started(10, 1270, "Study", 25), Started(11, 1250, "Study", 50))
        assertNull(Extras.usual(two, 12))
        val usual = Extras.usual(two + Started(12, 1285, "Study", 25), 12)
        assertEquals(Usual("Study", 1260, 25), usual)
    }

    @Test fun usualIgnoresOldAndOtherProfiles() {
        val history = listOf(
            Started(1, 600, "Work", 30), Started(2, 600, "Work", 30), Started(3, 600, "Work", 30),
        )
        assertNull(Extras.usual(history, 30))
        assertNull(Extras.usual(history.mapIndexed { i, s -> if (i == 0) s.copy(profile = "Study") else s }, 4))
    }

    @Test fun reportComparesTwoWeeks() {
        val logs = listOf(
            DayLog(20, minutes = 30),
            DayLog(27, minutes = 60, apps = mapOf("a" to 2), hours = mapOf("21" to 2)),
            DayLog(28, minutes = 20, apps = mapOf("a" to 1, "b" to 2), hours = mapOf("9" to 1)),
        )
        assertEquals(Report(80, 30, 1, "a", 3, 21), Extras.report(logs, 28, 60))
    }

    @Test fun splitScreenKeepsBothApps() {
        val visible = Visible(setOf("home"))
        visible.resume("blocked", "A")
        visible.resume("notes", "B")
        assertEquals(listOf("notes", "blocked"), visible.apps())
        visible.pause("blocked", "A")
        assertEquals(listOf("notes"), visible.apps())
        visible.resume("blocked", "A")
        visible.resume("home", "H")
        assertEquals(listOf("home"), visible.apps())
    }

    @Test fun topHourAddsAcrossDays() {
        assertEquals(9, Extras.topHour(listOf(mapOf("9" to 20, "14" to 30), mapOf("9" to 25))))
        assertNull(Extras.topHour(listOf(emptyMap())))
    }

    @Test fun phraseIgnoresCaseAndPunctuation() {
        assertTrue(Extras.matches("  i am choosing to BREAK my focus. ", Extras.DEFAULT_PHRASE))
        assertFalse(Extras.matches("i am choosing", Extras.DEFAULT_PHRASE))
        assertFalse(Extras.matches("", ""))
    }

    @Test fun categoriesPreferKnownApps() {
        assertEquals("Social", Extras.category("com.instagram.android", -1))
        assertEquals("Music", Extras.category("com.google.android.apps.youtube.music", 2))
        assertEquals("Video", Extras.category("com.google.android.youtube", -1))
        assertEquals("Games", Extras.category("com.example.puzzle", 0))
        assertEquals("Other", Extras.category("com.example.notes", -1))
    }
}
