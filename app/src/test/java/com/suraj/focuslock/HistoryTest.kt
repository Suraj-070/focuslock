package com.suraj.focuslock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class HistoryTest {
    private val zone = ZoneId.of("UTC")

    private fun at(day: Int, hour: Int, minute: Int, second: Int = 0) =
        LocalDateTime.of(2026, 6, day, hour, minute, second).atZone(zone).toInstant().toEpochMilli()

    private fun day(d: Int) = LocalDateTime.of(2026, 6, d, 0, 0).toLocalDate().toEpochDay()

    private fun on(time: Long, screen: String = "a") = UseEvent("yt", screen, true, time)
    private fun off(time: Long, screen: String = "a") = UseEvent("yt", screen, false, time)

    private fun tally(vararg events: UseEvent, now: Long = at(2, 23, 0)) =
        Analytics.tally(events.toList(), setOf("yt"), day(1), now, zone)

    @Test fun splitsUseAcrossHoursAndMidnight() {
        val result = tally(on(at(1, 23, 50)), off(at(2, 0, 20)))
        assertEquals(10, result.getValue(day(1)).getValue("yt").minutes)
        assertEquals(20, result.getValue(day(2)).getValue("yt").minutes)
        assertEquals(10, result.getValue(day(1)).getValue("yt").hours[23])
        assertEquals(1, result.getValue(day(1)).getValue("yt").opens)
        assertEquals(0, result.getValue(day(2)).getValue("yt").opens)
    }

    @Test fun switchingScreensInsideAnAppIsOneOpen() {
        val result = tally(
            on(at(1, 9, 0)), off(at(1, 9, 5)), on(at(1, 9, 5, 1), "b"), off(at(1, 9, 10, 1), "b"),
            on(at(1, 12, 0)), off(at(1, 12, 1)),
        )
        val yt = result.getValue(day(1)).getValue("yt")
        assertEquals(2, yt.opens)
        assertEquals(11, yt.minutes)
    }

    @Test fun appStillOpenCountsUpToNow() {
        val result = tally(on(at(2, 22, 30)))
        assertEquals(30, result.getValue(day(2)).getValue("yt").minutes)
    }

    @Test fun mergeNeverShrinksADayAndDropsOldOnes() {
        val zeros = List(24) { 0 }
        val old = mapOf(day(1) to mapOf("yt" to AppDay(50, 3, zeros)), day(0 + 2) to mapOf("yt" to AppDay(5, 1, zeros)))
        val new = mapOf(day(1) to mapOf("yt" to AppDay(10, 1, zeros)), day(2) to mapOf("yt" to AppDay(9, 2, zeros)))
        val merged = Analytics.merge(old, new, day(1))
        assertEquals(50, merged.getValue(day(1)).getValue("yt").minutes)
        assertEquals(9, merged.getValue(day(2)).getValue("yt").minutes)
        assertEquals(setOf(day(2)), Analytics.merge(old, new, day(2)).keys)
    }

    @Test fun averageSkipsUntrackedDays() {
        val zeros = List(24) { 0 }
        val history = mapOf(day(1) to mapOf("yt" to AppDay(60, 1, zeros)), day(3) to mapOf("yt" to AppDay(20, 1, zeros)))
        assertEquals(40, Analytics.average(history, setOf("yt"), day(1), day(3)))
        assertNull(Analytics.average(history, setOf("yt"), day(4), day(9)))
    }

    @Test fun weakSpotIsTheBusiestTwoHours() {
        val hours = List(24) { if (it == 21) 30 else if (it == 22) 40 else if (it == 8) 50 else 0 }
        val history = mapOf(day(1) to mapOf("yt" to AppDay(120, 4, hours)))
        assertEquals(21, Analytics.weakSpot(history, setOf("yt"), day(1), day(1)))
    }

    @Test fun roundsAlternateFocusAndBreak() {
        val minute = 60_000L
        val end = 55 * minute // two rounds of 25 with a 5 minute break
        fun phase(m: Long) = Rules.phase(m * minute, 0, end, 25, 5, 2)
        assertEquals(Phase(false, 1, 25 * minute), phase(10))
        assertEquals(Phase(true, 1, 30 * minute), phase(27))
        assertEquals(Phase(false, 2, end), phase(31))
        assertEquals(25 * minute, Rules.focused(28 * minute, 25, 5, 2))
        assertEquals(50 * minute, Rules.focused(end, 25, 5, 2))
    }

    @Test fun focusEarnsBonusMinutesUpToACap() {
        assertEquals(0, Rules.earned(29))
        assertEquals(10, Rules.earned(65))
        assertEquals(30, Rules.earned(600))
    }
}
