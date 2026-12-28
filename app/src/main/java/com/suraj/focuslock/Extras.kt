package com.suraj.focuslock

/** A saved session setup. Lengths are minutes. */
data class Preset(val name: String, val focus: Int, val rest: Int, val rounds: Int)

/** A colour theme and the level that unlocks it. */
data class Accent(val key: String, val name: String, val argb: Long, val level: Int)

val accents = listOf(
    Accent("lime", "Lime", 0xFFC8F54A, 1),
    Accent("sky", "Sky", 0xFF7FD8FF, 2),
    Accent("tangerine", "Tangerine", 0xFFFFB347, 3),
    Accent("pink", "Bubblegum", 0xFFFF9AD5, 5),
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
