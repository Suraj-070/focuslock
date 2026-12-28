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
) {
    val sessionActive get() = sessionEnd > System.currentTimeMillis()
    val scheduleActive get() = schedules.any { it.isActive() }
    val blocked: Set<String> get() = profiles[profile].orEmpty()

    /** True if this profile is being enforced right now. */
    fun inUse(name: String) =
        (sessionActive && sessionProfile == name) || schedules.any { it.profile == name && it.isActive() }
    /** Strict mode: while focusing, rules can be tightened but not loosened. */
    val locked get() = strict && (sessionActive || scheduleActive)
    val needsService get() = sessionActive || schedules.any { it.on } || limits.isNotEmpty()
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
    fun emergencyUnlock(pkg: String?) {
        stopSession()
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
            val last = p.getLong("lastDay", 0)
            val streak = when (last) {
                today -> p.getInt("streak", 1)
                today - 1 -> p.getInt("streak", 0) + 1
                else -> 1
            }
            edit.putInt("minutes", p.getInt("minutes", 0) + minutes)
                .putInt("sessions", p.getInt("sessions", 0) + 1)
                .putInt("streak", streak)
                .putLong("lastDay", today)
        }
        edit.apply()
    }

    private fun currentStreak(): Int {
        val gap = LocalDate.now().toEpochDay() - p.getLong("lastDay", 0)
        return if (gap <= 1) p.getInt("streak", 0) else 0
    }

    fun addAttempt() = p.edit().putInt("attempts", p.getInt("attempts", 0) + 1).apply()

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
    }
}
