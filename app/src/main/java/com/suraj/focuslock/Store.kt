package com.suraj.focuslock

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** days: 1 = Monday ... 7 = Sunday. start and end are minutes after midnight. */
val profileNames = listOf("Study", "Work", "Sleep")

data class Schedule(
    val days: Set<Int>,
    val start: Int,
    val end: Int,
    val on: Boolean = true,
    val profile: String = "Study",
) {
    /** When the current run of this schedule finishes. Call only while active. */
    fun endsAt(now: LocalDateTime = LocalDateTime.now()): Long {
        var at = now.toLocalDate().atStartOfDay().plusMinutes(end.toLong())
        if (!at.isAfter(now)) at = at.plusDays(1)
        return at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    fun isActive(now: LocalDateTime = LocalDateTime.now()): Boolean {
        if (!on) return false
        val minute = now.hour * 60 + now.minute
        val today = now.dayOfWeek.value
        val yesterday = if (today == 1) 7 else today - 1
        return if (start < end) {
            today in days && minute >= start && minute < end
        } else { // runs past midnight; the day chosen is the day it starts
            (today in days && minute >= start) || (yesterday in days && minute < end)
        }
    }
}

data class DayLog(
    val day: Long,
    val minutes: Int = 0,
    val attempts: Int = 0,
    val apps: Map<String, Int> = emptyMap(),
    val hours: Map<String, Int> = emptyMap(),
    val reasons: Map<String, Int> = emptyMap(),
)

data class State(
    val profiles: Map<String, Set<String>>,
    val profile: String,
    val sessionProfile: String,
    val minutes: Int,
    val unlocked: Map<String, Long>,
    val unlocks: Int,
    val userName: String,
    val message: String,
    val sound: String,
    val sessionEnd: Long,
    val strict: Boolean,
    val schedules: List<Schedule>,
    val limits: Map<String, Int>,
    val attempts: Int,
    val sessions: Int,
    val focusMinutes: Int,
    val streak: Int,
    val pause: Set<String> = emptySet(),
    val passes: Map<String, Long> = emptyMap(),
    val shorts: Boolean = false,
    val theme: String = "system",
    val onboarded: Boolean = false,
    val freezes: Int = 0,
    val best: Int = 0,
    val week: List<DayLog> = emptyList(),
) {
    val sessionActive get() = sessionEnd > System.currentTimeMillis()
    val scheduleActive get() = schedules.any { it.isActive() }
    val blocked: Set<String> get() = profiles[profile].orEmpty()

    /** True if this profile is being enforced right now. */
    fun inUse(name: String) =
        (sessionActive && sessionProfile == name) || schedules.any { it.profile == name && it.isActive() }
    /** Strict mode: while focusing, rules can be tightened but not loosened. */
    val locked get() = strict && (sessionActive || scheduleActive)
    val needsService get() = sessionActive || schedules.any { it.on } || limits.isNotEmpty() || pause.isNotEmpty()
}

class Store(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("focus", Context.MODE_PRIVATE)

    fun state(): State {
        settle()
        return State(
            profiles = profileNames.associateWith { readProfile(it) },
            profile = p.getString("profile", "Study")!!,
            sessionProfile = p.getString("sessionProfile", "Study")!!,
            minutes = p.getInt("lastMinutes", 30),
            unlocked = readMap("unlocked"),
            unlocks = p.getInt("unlocks", 0),
            userName = p.getString("userName", "")!!,
            message = p.getString("message", "")!!,
            sound = p.getString("sound", "womp")!!,
            sessionEnd = p.getLong("end", 0),
            strict = p.getBoolean("strict", false),
            schedules = readSchedules(),
            limits = readLimits(),
            attempts = p.getInt("attempts", 0),
            sessions = p.getInt("sessions", 0),
            focusMinutes = p.getInt("minutes", 0),
            streak = currentStreak(),
            pause = p.getStringSet("pause", emptySet())!!.toSet(),
            passes = readMap("passes"),
            shorts = shortsOn(),
            theme = p.getString("theme", "system")!!,
            onboarded = p.getBoolean("onboarded", false),
            freezes = p.getInt("freezes", 0),
            best = maxOf(p.getInt("best", 0), p.getInt("streak", 0)),
            week = readWeek(),
        )
    }

    // The first version kept one list under "blocked"; it becomes the Study profile.
    private fun readProfile(name: String): Set<String> {
        val old = if (name == "Study") p.getStringSet("blocked", emptySet())!! else emptySet<String>()
        return p.getStringSet("apps_$name", old)!!.toSet()
    }

    fun setProfile(name: String) = p.edit().putString("profile", name).apply()

    fun setBlocked(pkg: String, blocked: Boolean) {
        val name = p.getString("profile", "Study")!!
        val set = readProfile(name).toMutableSet()
        if (blocked) set.add(pkg) else set.remove(pkg)
        p.edit().putStringSet("apps_$name", set).apply()
    }

    fun setPersonal(userName: String, message: String) =
        p.edit().putString("userName", userName).putString("message", message).apply()

    fun setSound(sound: String) = p.edit().putString("sound", sound).apply()

    /** Ends any timer, opens this app for a while and resets the streak. */
    fun emergencyUnlock(pkg: String?, reason: String) {
        stopSession()
        log { count(it, "reasons", reason) }
        if (pkg != null) {
            val map = JSONObject(p.getString("unlocked", "{}")!!)
            map.put(pkg, System.currentTimeMillis() + UNLOCK_MINUTES * 60_000L)
            p.edit().putString("unlocked", map.toString()).apply()
        }
        p.edit().putInt("streak", 0).remove("lastDay")
            .putInt("unlocks", p.getInt("unlocks", 0) + 1).apply()
    }

    fun setStrict(value: Boolean) = p.edit().putBoolean("strict", value).apply()

    fun startSession(minutes: Int) {
        val now = System.currentTimeMillis()
        p.edit().putLong("start", now).putLong("end", now + minutes * 60_000L)
            .putInt("lastMinutes", minutes)
            .putString("sessionProfile", p.getString("profile", "Study")!!)
            .apply()
    }

    fun stopSession() = finish(System.currentTimeMillis())

    /** Records a session that has run out. */
    private fun settle() {
        val end = p.getLong("end", 0)
        if (end != 0L && end <= System.currentTimeMillis()) finish(end)
    }

    private fun finish(at: Long) {
        val start = p.getLong("start", 0)
        if (start == 0L) return
        val minutes = ((at - start) / 60_000L).toInt().coerceAtLeast(0)
        val edit = p.edit().remove("start").remove("end")
        if (minutes > 0) {
            val today = LocalDate.now().toEpochDay()
            val old = p.getInt("streak", 0)
            val last = p.getLong("lastDay", 0)
            val freezes = p.getInt("freezes", 0)
            val streak = Rules.streakAfterSession(old, last, today, freezes)
            edit.putInt("minutes", p.getInt("minutes", 0) + minutes)
                .putInt("sessions", p.getInt("sessions", 0) + 1)
                .putInt("streak", streak)
                .putInt("freezes", Rules.freezesAfterSession(freezes, old, last, today))
                .putInt("best", maxOf(p.getInt("best", 0), streak))
                .putLong("lastDay", today)
            log { it.put("min", it.optInt("min") + minutes) }
        }
        edit.apply()
    }

    private fun currentStreak() = Rules.visibleStreak(
        p.getInt("streak", 0), p.getLong("lastDay", 0), LocalDate.now().toEpochDay(),
        p.getInt("freezes", 0),
    )

    fun addAttempt(pkg: String) {
        p.edit().putInt("attempts", p.getInt("attempts", 0) + 1).apply()
        log {
            it.put("att", it.optInt("att") + 1)
            count(it, "apps", pkg)
            count(it, "hours", LocalDateTime.now().hour.toString())
        }
    }

    fun setPause(pkg: String, on: Boolean) {
        val set = p.getStringSet("pause", emptySet())!!.toMutableSet()
        if (on) set.add(pkg) else set.remove(pkg)
        p.edit().putStringSet("pause", set).apply()
    }

    /** "Open anyway" after the breathing pause. */
    fun pass(pkg: String) {
        val map = JSONObject(p.getString("passes", "{}")!!)
        map.put(pkg, System.currentTimeMillis() + PASS_MINUTES * 60_000L)
        p.edit().putString("passes", map.toString()).apply()
    }

    fun shortsOn() = p.getBoolean("shorts", false)
    fun setShorts(on: Boolean) = p.edit().putBoolean("shorts", on).apply()
    fun setTheme(theme: String) = p.edit().putString("theme", theme).apply()
    fun setOnboarded(done: Boolean) = p.edit().putBoolean("onboarded", done).apply()

    /** Changes today's entry in the log and drops entries older than 30 days. */
    private fun log(change: (JSONObject) -> Unit) {
        val all = JSONObject(p.getString("log", "{}")!!)
        val today = LocalDate.now().toEpochDay()
        val entry = all.optJSONObject(today.toString()) ?: JSONObject()
        change(entry)
        all.put(today.toString(), entry)
        all.keys().asSequence().toList().filter { it.toLong() < today - 30 }.forEach { all.remove(it) }
        p.edit().putString("log", all.toString()).apply()
    }

    private fun count(entry: JSONObject, group: String, key: String) {
        val o = entry.optJSONObject(group) ?: JSONObject()
        o.put(key, o.optInt(key) + 1)
        entry.put(group, o)
    }

    private fun readWeek(): List<DayLog> {
        val all = JSONObject(p.getString("log", "{}")!!)
        val today = LocalDate.now().toEpochDay()
        return (today - 6..today).map { day ->
            val o = all.optJSONObject(day.toString()) ?: JSONObject()
            fun counts(group: String): Map<String, Int> {
                val g = o.optJSONObject(group) ?: return emptyMap()
                return g.keys().asSequence().associateWith { g.getInt(it) }
            }
            DayLog(day, o.optInt("min"), o.optInt("att"), counts("apps"), counts("hours"), counts("reasons"))
        }
    }

    fun setSchedules(list: List<Schedule>) {
        val array = JSONArray()
        list.forEach {
            array.put(
                JSONObject().put("days", JSONArray(it.days.toList()))
                    .put("start", it.start).put("end", it.end).put("on", it.on)
                    .put("profile", it.profile)
            )
        }
        p.edit().putString("schedules", array.toString()).apply()
    }

    private fun readSchedules(): List<Schedule> {
        val array = JSONArray(p.getString("schedules", "[]")!!)
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            val d = o.getJSONArray("days")
            Schedule(
                days = (0 until d.length()).map { d.getInt(it) }.toSet(),
                start = o.getInt("start"),
                end = o.getInt("end"),
                on = o.getBoolean("on"),
                profile = o.optString("profile", "Study"),
            )
        }
    }

    /** minutes = 0 removes the limit. */
    fun setLimit(pkg: String, minutes: Int) {
        val o = JSONObject(p.getString("limits", "{}")!!)
        if (minutes <= 0) o.remove(pkg) else o.put(pkg, minutes)
        p.edit().putString("limits", o.toString()).apply()
    }

    private fun readLimits(): Map<String, Int> = readMap("limits").mapValues { it.value.toInt() }

    private fun readMap(key: String): Map<String, Long> {
        val o = JSONObject(p.getString(key, "{}")!!)
        return o.keys().asSequence().associateWith { o.getLong(it) }
    }

    companion object {
        const val UNLOCK_MINUTES = 15
        const val PASS_MINUTES = 5
    }
}
