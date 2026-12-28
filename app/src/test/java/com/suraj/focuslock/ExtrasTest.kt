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
