package com.suraj.focuslock

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime

class Store(context: Context) {
    private val app = context.applicationContext
    private val p = context.applicationContext.getSharedPreferences("focus", Context.MODE_PRIVATE)

    fun state(): State {
        settle()
        val month = readDays(30)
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
            theme = p.getString("theme", "system")!!,
            onboarded = p.getBoolean("onboarded", false),
            freezes = p.getInt("freezes", 0),
            best = maxOf(p.getInt("best", 0), p.getInt("streak", 0)),
            week = month.takeLast(7),
            month = month,
            presets = readPresets(),
            accent = p.getString("accent", "blue")!!,
            typeUnlock = p.getBoolean("typeUnlock", true),
            phrase = p.getString("phrase", "")!!.ifBlank { Extras.DEFAULT_PHRASE },
            celebrate = p.getInt("celebrate", 0),
            sessionStart = p.getLong("start", 0),
            focusLength = p.getInt("focusLength", 0),
            breakLength = p.getInt("breakLength", 0),
            rounds = p.getInt("rounds", 1),
            task = p.getString("task", "")!!,
            goal = p.getInt("goal", 60),
            earnOn = p.getBoolean("earn", false),
            watched = p.getStringSet("watched", emptySet())!!.toSet(),
            lockedSince = readMap("lockedSince"),
            exam = p.getString("examName", null)?.let { Exam(it, p.getLong("examDay", 0)) },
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

    /**
     * With [pkg], opens just that app until its block ends or it is locked again by hand,
     * and leaves the session running for the others.
     * Without it, ends the session. Either way the streak is reset.
     */
    fun emergencyUnlock(pkg: String?, reason: String) {
        if (pkg == null) stopSession(broken = true)
        // A running session can still finish, but it no longer counts towards the streak.
        else if (p.getLong("end", 0) > System.currentTimeMillis()) p.edit().putBoolean("broken", true).apply()
        log {
            count(it, "reasons", reason)
            count(it, "unlockHours", LocalDateTime.now().hour.toString())
        }
        if (pkg != null) {
            val map = JSONObject(p.getString("unlocked", "{}")!!)
            val now = System.currentTimeMillis()
            map.put(pkg, Rules.openUntil(pkg, state(), now) { Usage(app).millisToday(pkg) })
            p.edit().putString("unlocked", map.toString()).apply()
        }
        p.edit().putInt("streak", 0).remove("lastDay")
            .putInt("unlocks", p.getInt("unlocks", 0) + 1).apply()
    }

    /** Ends an emergency unlock early, so the app is blocked again. */
    fun relock(pkg: String) {
        val map = JSONObject(p.getString("unlocked", "{}")!!)
        map.remove(pkg)
        p.edit().putString("unlocked", map.toString()).apply()
    }

    fun setStrict(value: Boolean) = p.edit().putBoolean("strict", value).apply()

    /** [minutes] is one round of focus. Breaks only happen with more than one round. */
    fun startSession(minutes: Int, rounds: Int = 1, breakMinutes: Int = 5, task: String = "") {
        val now = System.currentTimeMillis()
        val total = minutes * rounds + breakMinutes * (rounds - 1)
        p.edit().putLong("start", now).putLong("end", now + total * 60_000L)
            .putInt("lastMinutes", minutes)
            .putInt("focusLength", minutes)
            .putInt("breakLength", breakMinutes)
            .putInt("rounds", rounds)
            .putString("task", task)
            .putString("sessionProfile", p.getString("profile", "Study")!!)
            .remove("unlocked").remove("broken")
            .putString("started", remember(minutes).toString())
            .apply()
    }

    /** The list of started sessions with this one added. Two weeks are enough. */
    private fun remember(minutes: Int): JSONArray {
        val today = LocalDate.now().toEpochDay()
        val time = LocalDateTime.now()
        val kept = JSONArray()
        started().filter { today - it.day in 0..13 }.takeLast(59).forEach {
            kept.put(JSONArray().put(it.day).put(it.minute).put(it.profile).put(it.minutes))
        }
        return kept.put(
            JSONArray().put(today).put(time.hour * 60 + time.minute)
                .put(p.getString("profile", "Study")!!).put(minutes)
        )
    }

    private fun started(): List<Started> {
        val all = JSONArray(p.getString("started", "[]")!!)
        return (0 until all.length()).map {
            val a = all.getJSONArray(it)
            Started(a.getLong(0), a.getInt(1), a.getString(2), a.getInt(3))
        }
    }

    /** A habit worth suggesting: not dismissed, not already a schedule, and with apps to block. */
    fun suggestion(): Usual? {
        val usual = Extras.usual(started(), LocalDate.now().toEpochDay()) ?: return null
        val covered = readSchedules().any {
            it.on && it.profile == usual.profile && Math.abs(it.start - usual.start) <= 60
        }
        return usual.takeIf {
            !covered && it.key !in p.getStringSet("dismissed", emptySet())!! && readProfile(it.profile).isNotEmpty()
        }
    }

    fun dismiss(key: String) =
        p.edit().putStringSet("dismissed", p.getStringSet("dismissed", emptySet())!! + key).apply()

    fun stopSession(broken: Boolean = false) = finish(System.currentTimeMillis(), broken)

    /** Records a session that has run out. */
    private fun settle() {
        val end = p.getLong("end", 0)
        if (end != 0L && end <= System.currentTimeMillis()) finish(end, false, natural = true)
    }

    private fun finish(at: Long, stopped: Boolean, natural: Boolean = false) {
        val broken = stopped || p.getBoolean("broken", false)
        val start = p.getLong("start", 0)
        if (start == 0L) return
        val focused = Rules.focused(
            at - start, p.getInt("focusLength", 0), p.getInt("breakLength", 0), p.getInt("rounds", 1),
        )
        val minutes = (focused / 60_000L).toInt()
        val edit = p.edit().remove("start").remove("end").remove("task").remove("broken")
        if (minutes > 0) {
            val today = LocalDate.now().toEpochDay()
            val old = p.getInt("streak", 0)
            val last = p.getLong("lastDay", 0)
            val freezes = p.getInt("freezes", 0)
            val streak = Rules.streakAfterSession(old, last, today, freezes)
            edit.putInt("minutes", p.getInt("minutes", 0) + minutes)
                .putInt("sessions", p.getInt("sessions", 0) + 1)
            if (!broken) edit.putInt("streak", streak)
                .putInt("freezes", Rules.freezesAfterSession(freezes, old, last, today))
                .putInt("best", maxOf(p.getInt("best", 0), streak))
                .putLong("lastDay", today)
        }
        if (natural && !broken && minutes >= 10) edit.putInt("celebrate", minutes)
        edit.apply()
        val hour = java.time.Instant.ofEpochMilli(start).atZone(java.time.ZoneId.systemDefault()).hour
        if (minutes > 0 || broken) log {
            it.put("min", it.optInt("min") + minutes)
            val hours = it.optJSONObject("focusHours") ?: JSONObject()
            hours.put(hour.toString(), hours.optInt(hour.toString()) + minutes)
            it.put("focusHours", hours)
            // A plant for each real session, a wilted one (0) for each broken session.
            if (broken || minutes >= 10) {
                val garden = it.optJSONArray("garden") ?: JSONArray()
                garden.put(if (broken) 0 else minutes)
                it.put("garden", garden)
            }
        }
    }

    fun setGoal(minutes: Int) = p.edit().putInt("goal", minutes).apply()
    fun setEarn(on: Boolean) = p.edit().putBoolean("earn", on).apply()

    fun setWatched(pkg: String, on: Boolean) {
        val set = p.getStringSet("watched", emptySet())!!.toMutableSet()
        if (on) set.add(pkg) else set.remove(pkg)
        p.edit().putStringSet("watched", set).apply()
    }

    /** Remembers when an app was first restricted, to compare before and after. */
    private fun markLocked(pkg: String) {
        val map = JSONObject(p.getString("lockedSince", "{}")!!)
        if (map.has(pkg)) return
        map.put(pkg, LocalDate.now().toEpochDay())
        p.edit().putString("lockedSince", map.toString()).apply()
    }

    fun addAppLock(pkg: String, label: String, start: Int, end: Int) {
        setSchedules(readSchedules() + Schedule((1..7).toSet(), start, end, apps = setOf(pkg), label = label))
        markLocked(pkg)
    }

    fun setExam(exam: Exam?) {
        val edit = p.edit()
        if (exam == null) edit.remove("examName").remove("examDay")
        else edit.putString("examName", exam.name).putLong("examDay", exam.day)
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

    private fun readDays(count: Int): List<DayLog> {
        val all = JSONObject(p.getString("log", "{}")!!)
        val today = LocalDate.now().toEpochDay()
        return (today - count + 1..today).map { day ->
            val o = all.optJSONObject(day.toString()) ?: JSONObject()
            fun counts(group: String): Map<String, Int> {
                val g = o.optJSONObject(group) ?: return emptyMap()
                return g.keys().asSequence().associateWith { g.getInt(it) }
            }
            val g = o.optJSONArray("garden")
            val garden = if (g == null) emptyList() else (0 until g.length()).map { g.getInt(it) }
            DayLog(day, o.optInt("min"), o.optInt("att"), counts("apps"), counts("hours"), counts("reasons"), garden,
                counts("focusHours"), counts("unlockHours"))
        }
    }

    /** Adds time to a single-round session that is running. */
    fun addTime(minutes: Int) {
        val end = p.getLong("end", 0)
        if (end <= System.currentTimeMillis() || p.getInt("rounds", 1) > 1) return
        p.edit().putLong("end", end + minutes * 60_000L)
            .putInt("focusLength", p.getInt("focusLength", 0) + minutes)
            .apply()
    }

    fun dismissCelebration() = p.edit().remove("celebrate").apply()
    fun setAccent(key: String) = p.edit().putString("accent", key).apply()
    fun setTypeUnlock(on: Boolean) = p.edit().putBoolean("typeUnlock", on).apply()
    fun setPhrase(text: String) = p.edit().putString("phrase", text).apply()

    fun blockAll(pkgs: List<String>) {
        val name = p.getString("profile", "Study")!!
        p.edit().putStringSet("apps_$name", readProfile(name) + pkgs).apply()
    }

    /** Turns the answers from setup into starting rules. [social] is the installed social apps. */
    fun applyGoals(study: Boolean, scroll: Boolean, sleep: Boolean, social: List<String>) {
        if (study) {
            setGoal(120)
            p.edit().putStringSet("apps_Study", readProfile("Study") + social).apply()
        }
        if (scroll) social.forEach { setWatched(it, true); setPause(it, true) }
        if (sleep) {
            p.edit().putStringSet("apps_Sleep", readProfile("Sleep") + social).apply()
            if (readSchedules().none { it.label == "Bedtime" }) setSchedules(
                readSchedules() +
                    Schedule((1..7).toSet(), 22 * 60 + 30, 6 * 60 + 30, profile = "Sleep", label = "Bedtime")
            )
        }
    }

    fun setPresets(list: List<Preset>) {
        val array = JSONArray()
        list.forEach { array.put(JSONArray().put(it.name).put(it.focus).put(it.rest).put(it.rounds)) }
        p.edit().putString("presets", array.toString()).apply()
    }

    private fun readPresets(): List<Preset> {
        val text = p.getString("presets", null)
            ?: return listOf(Preset("Deep study", 50, 10, 3), Preset("Pomodoro", 25, 5, 4))
        val array = JSONArray(text)
        return (0 until array.length()).map {
            val a = array.getJSONArray(it)
            Preset(a.getString(0), a.getInt(1), a.getInt(2), a.getInt(3))
        }
    }

    fun setSchedules(list: List<Schedule>) {
        val array = JSONArray()
        list.forEach {
            array.put(
                JSONObject().put("days", JSONArray(it.days.toList()))
                    .put("start", it.start).put("end", it.end).put("on", it.on)
                    .put("profile", it.profile)
                    .put("apps", JSONArray(it.apps.toList())).put("label", it.label)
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
                apps = o.optJSONArray("apps")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
                    .orEmpty(),
                label = o.optString("label", ""),
            )
        }
    }

    /** minutes = 0 removes the limit. */
    fun setLimit(pkg: String, minutes: Int) {
        val o = JSONObject(p.getString("limits", "{}")!!)
        if (minutes <= 0) o.remove(pkg) else o.put(pkg, minutes)
        p.edit().putString("limits", o.toString()).apply()
        if (minutes > 0) markLocked(pkg)
    }

    private fun readLimits(): Map<String, Int> = readMap("limits").mapValues { it.value.toInt() }

    private fun readMap(key: String): Map<String, Long> {
        val o = JSONObject(p.getString(key, "{}")!!)
        return o.keys().asSequence().associateWith { o.getLong(it) }
    }

    companion object {
        const val PASS_MINUTES = 5
    }
}
