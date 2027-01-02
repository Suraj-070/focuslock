package com.suraj.focuslock

/** A saved session setup. Lengths are minutes. */
data class Preset(val name: String, val focus: Int, val rest: Int, val rounds: Int)

/** A colour theme and the level that unlocks it. */
/** A session that was started: when, with which profile and for how long. */
data class Started(val day: Long, val minute: Int, val profile: String, val minutes: Int)

/** "You usually focus around [start]". Times are minutes after midnight. */
data class Usual(val profile: String, val start: Int, val minutes: Int) {
    val key get() = "$profile@${start / 60}"
}

/** The last seven days beside the seven before. */
data class Report(
    val minutes: Int,
    val before: Int,
    val daysAtGoal: Int,
    val topApp: String?,
    val tries: Int,
    val weakHour: Int?,
)

data class Accent(val key: String, val name: String, val argb: Long, val level: Int)

val accents = listOf(
    Accent("blue", "Blue", 0xFF0A72E8, 1),
    Accent("green", "Green", 0xFF1E8E3E, 2),
    Accent("orange", "Orange", 0xFFC75300, 3),
    Accent("pink", "Pink", 0xFFC9307A, 5),
)

fun accentOf(key: String) = accents.firstOrNull { it.key == key } ?: accents.first()

/** Small pure helpers, kept free of Android code so they can be tested. */
object Extras {
    const val DEFAULT_PHRASE = "I am choosing to break my focus"

    /**
     * 0 to 100 for today: 50 for reaching the focus goal, 20 for no emergency unlocks,
     * 15 for the streak and 15 for keeping watched apps at or under their usual time.
     */
    fun score(goal: Int, focused: Int, unlocks: Int, streak: Int, watched: Int?, usual: Int?): Int {
        val focus = 50 * focused.coerceAtMost(goal) / goal.coerceAtLeast(1)
        val calm = (20 - 10 * unlocks).coerceAtLeast(0)
        val steady = 3 * streak.coerceIn(0, 5)
        val apps = when {
            watched == null || usual == null || usual <= 0 -> 10
            watched <= usual -> 15
            else -> (15 - 15 * (watched - usual) / usual).coerceAtLeast(0)
        }
        return focus + calm + steady + apps
    }

    /**
     * Minutes for a touch at ([dx], [dy]) from the middle of the dial. A full turn is 180 minutes,
     * starting at the top. Crossing the top does not jump between the two ends.
     */
    fun dialMinutes(dx: Float, dy: Float, previous: Int): Int {
        val degrees = (Math.toDegrees(kotlin.math.atan2(dx.toDouble(), -dy.toDouble())) + 360) % 360
        val minutes = (Math.round(degrees / 2 / 5).toInt() * 5).coerceIn(5, 180)
        return when {
            previous - minutes > 90 -> 180
            minutes - previous > 90 -> 5
            else -> minutes
        }
    }

    /** Minutes from now until the next start of a schedule that is on, or null. */
    fun nextStart(schedule: Schedule, now: java.time.LocalDateTime): Long? {
        if (!schedule.on) return null
        val start = now.toLocalDate().atStartOfDay().plusMinutes(schedule.start.toLong())
        return (0L..7L).map { start.plusDays(it) }
            .firstOrNull { it.isAfter(now) && it.dayOfWeek.value in schedule.days }
            ?.let { java.time.Duration.between(now, it).toMinutes() }
    }

    /** The build number in a release tag like "build-12", or null. */
    fun buildOf(tag: String): Int? = tag.removePrefix("build-").takeIf { tag.startsWith("build-") }?.toIntOrNull()

    /**
     * The habit with the most days behind it: the same profile started within an hour of the
     * same time on at least three different days of the last fourteen. Null if there is none.
     */
    fun usual(history: List<Started>, today: Long): Usual? {
        val recent = history.filter { today - it.day in 0..13 }
        var best: List<Started> = emptyList()
        var days = 2
        for (centre in recent) {
            val near = recent.filter { it.profile == centre.profile && Math.abs(it.minute - centre.minute) <= 60 }
            val count = near.map { it.day }.distinct().size
            if (count > days) {
                days = count
                best = near
            }
        }
        if (best.isEmpty()) return null
        fun middle(values: List<Int>) = values.sorted()[values.size / 2]
        return Usual(best.first().profile, middle(best.map { it.minute }) / 15 * 15, middle(best.map { it.minutes }))
    }

    fun report(logs: List<DayLog>, today: Long, goal: Int): Report {
        val week = logs.filter { today - it.day in 0..6 }
        val top = week.flatMap { it.apps.entries }
            .groupBy({ it.key }, { it.value })
            .mapValues { it.value.sum() }
            .maxByOrNull { it.value }
        return Report(
            week.sumOf { it.minutes },
            logs.filter { today - it.day in 7..13 }.sumOf { it.minutes },
            week.count { it.minutes >= goal },
            top?.key,
            top?.value ?: 0,
            topHour(week.map { it.hours }),
        )
    }

    /** The hour with the largest total, or null if there is nothing yet. */
    fun topHour(maps: List<Map<String, Int>>): Int? {
        val totals = IntArray(24)
        maps.forEach { map ->
            map.forEach { (hour, amount) -> hour.toIntOrNull()?.let { if (it in 0..23) totals[it] += amount } }
        }
        val best = (0..23).maxByOrNull { totals[it] } ?: return null
        return if (totals[best] > 0) best else null
    }

    /** Ignores capitals, punctuation and extra spaces. */
    fun matches(typed: String, phrase: String): Boolean {
        fun clean(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        return clean(phrase).isNotEmpty() && clean(typed) == clean(phrase)
    }

    /** [system] is ApplicationInfo.category, which many apps leave unset. */
    fun category(pkg: String, system: Int): String {
        fun has(vararg words: String) = words.any { it in pkg }
        return when {
            has("instagram", "facebook", "whatsapp", "snapchat", "musically", "tiktok", "twitter",
                "reddit", "discord", "telegram", "messenger", "pinterest", "linkedin", "threads") -> "Social"
            has("youtube.music", "spotify", "soundcloud") -> "Music"
            has("youtube", "netflix", "primevideo", "avod", "disney", "twitch", "hulu") -> "Video"
            system == 0 -> "Games"
            system == 1 -> "Music"
            system == 2 -> "Video"
            system == 4 -> "Social"
            system == 5 -> "News"
            system == 7 -> "Work"
            else -> "Other"
        }
    }
}
