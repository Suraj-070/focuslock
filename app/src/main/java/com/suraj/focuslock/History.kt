package com.suraj.focuslock

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One app on one day. [hours] holds the minutes used in each of the 24 hours. */
data class AppDay(val minutes: Int, val opens: Int, val hours: List<Int>)

/** An app coming to the front (resumed) or leaving it. */
data class UseEvent(val pkg: String, val screen: String, val resumed: Boolean, val time: Long)

/** epoch day -> package -> usage. A missing package means that day was not tracked. */
typealias History = Map<Long, Map<String, AppDay>>

/** Turning usage events into daily numbers and trends. No Android code, so it can be tested. */
object Analytics {
    /** Coming back within this time counts as the same visit. */
    private const val SAME_VISIT_MS = 10_000L

    private class Tally {
        var millis = 0L
        var opens = 0
        val hours = LongArray(24)
    }

    /** [events] must be in time order. Every day from [first] to the day of [now] gets an entry. */
    fun tally(
        events: List<UseEvent>,
        watched: Set<String>,
        first: Long,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): History {
        fun dayOf(t: Long) = Instant.ofEpochMilli(t).atZone(zone).toLocalDate().toEpochDay()
        val days = (first..dayOf(now)).associateWith { watched.associateWith { Tally() } }
        val open = watched.associateWith { mutableSetOf<String>() }
        val since = mutableMapOf<String, Long>()
        val closed = mutableMapOf<String, Long>()

        // Splits a stretch of use at every hour and midnight.
        fun add(pkg: String, from: Long, to: Long) {
            var at = from
            while (at < to) {
                val time = Instant.ofEpochMilli(at).atZone(zone)
                val nextHour = time.truncatedTo(java.time.temporal.ChronoUnit.HOURS)
                    .plusHours(1).toInstant().toEpochMilli()
                val end = minOf(to, nextHour)
                days[time.toLocalDate().toEpochDay()]?.get(pkg)?.let {
                    it.millis += end - at
                    it.hours[time.hour] += end - at
                }
                at = end
            }
        }

        for (e in events) {
            val screens = open[e.pkg] ?: continue
            if (e.resumed) {
                if (screens.isEmpty()) {
                    since[e.pkg] = e.time
                    val last = closed[e.pkg]
                    if (last == null || e.time - last > SAME_VISIT_MS) {
                        days[dayOf(e.time)]?.get(e.pkg)?.let { it.opens++ }
                    }
                }
                screens.add(e.screen)
            } else if (screens.remove(e.screen) && screens.isEmpty()) {
                add(e.pkg, since.getValue(e.pkg), e.time)
                closed[e.pkg] = e.time
            }
        }
        open.forEach { (pkg, screens) -> if (screens.isNotEmpty()) add(pkg, since.getValue(pkg), now) }

        return days.mapValues { (_, apps) ->
            apps.mapValues { (_, t) ->
                AppDay(
                    (t.millis / 60_000).toInt(),
                    t.opens,
                    t.hours.map { (it / 60_000).toInt() },
                )
            }
        }
    }

    /** Keeps the larger reading, because Android drops old events and a later count can be lower. */
    fun merge(old: History, new: History, keepFrom: Long): History {
        val result = old.toMutableMap()
        new.forEach { (day, apps) ->
            val merged = result[day].orEmpty().toMutableMap()
            apps.forEach { (pkg, value) ->
                val before = merged[pkg]
                if (before == null || value.minutes >= before.minutes) merged[pkg] = value
            }
            result[day] = merged
        }
        return result.filterKeys { it >= keepFrom }
    }

    /** Daily average of [value] over the tracked days in [from]..[to], or null if there are none. */
    fun average(
        history: History,
        pkgs: Set<String>,
        from: Long,
        to: Long,
        value: (AppDay) -> Int = { it.minutes },
    ): Int? {
        val totals = (from..to).mapNotNull { day ->
            val tracked = pkgs.mapNotNull { history[day]?.get(it) }
            if (tracked.isEmpty()) null else tracked.sumOf(value)
        }
        return if (totals.isEmpty()) null else totals.sum() / totals.size
    }

    /** Minutes per day, oldest first. Untracked days are 0. */
    fun series(history: History, pkgs: Set<String>, from: Long, to: Long): List<Int> =
        (from..to).map { day -> pkgs.sumOf { history[day]?.get(it)?.minutes ?: 0 } }

    /** Start hour of the busiest two hours, or null if nothing was used. */
    fun weakSpot(history: History, pkgs: Set<String>, from: Long, to: Long): Int? {
        val hours = IntArray(24)
        for (day in from..to) for (pkg in pkgs) {
            history[day]?.get(pkg)?.hours?.forEachIndexed { h, m -> hours[h] += m }
        }
        val best = (0..23).maxByOrNull { hours[it] + hours[(it + 1) % 24] } ?: return null
        return if (hours[best] + hours[(best + 1) % 24] == 0) null else best
    }

    /** A daily limit about 30% under the current average, in steps of 5 minutes. */
    fun suggestedLimit(average: Int) = (average * 7 / 10 / 5 * 5).coerceAtLeast(10)

    fun daysUntil(day: Long, today: Long = LocalDate.now().toEpochDay()) = day - today

    fun duration(minutes: Int) =
        if (minutes >= 60) "%d h %02d m".format(minutes / 60, minutes % 60) else "$minutes min"
}
