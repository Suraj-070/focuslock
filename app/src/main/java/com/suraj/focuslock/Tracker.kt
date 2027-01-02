package com.suraj.focuslock

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

/** Saves daily totals for watched apps, since Android keeps the detailed events only for days. */
object Tracker {
    private const val KEEP_DAYS = 100
    private const val JOB_ID = 7

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("history", Context.MODE_PRIVATE)

    fun load(context: Context): History {
        val all = JSONObject(prefs(context).getString("days", "{}")!!)
        return all.keys().asSequence().associate { day ->
            val apps = all.getJSONObject(day)
            day.toLong() to apps.keys().asSequence().associateWith { pkg ->
                val a = apps.getJSONArray(pkg)
                val h = a.getJSONArray(2)
                AppDay(a.getInt(0), a.getInt(1), (0 until h.length()).map { h.getInt(it) })
            }
        }
    }

    private fun save(context: Context, history: History) {
        val all = JSONObject()
        history.forEach { (day, apps) ->
            val o = JSONObject()
            apps.forEach { (pkg, d) ->
                o.put(pkg, JSONArray().put(d.minutes).put(d.opens).put(JSONArray(d.hours)))
            }
            all.put(day.toString(), o)
        }
        prefs(context).edit().putString("days", all.toString()).apply()
    }

    /** Reads the last week of events and adds them to the saved history. Call off the main thread. */
    @Synchronized
    fun capture(context: Context): History {
        val watched = Store(context).state().watched
        if (watched.isEmpty() || !Usage.hasUsageAccess(context)) return load(context)

        val zone = ZoneId.systemDefault()
        val today = LocalDate.now().toEpochDay()
        val now = System.currentTimeMillis()
        val from = LocalDate.ofEpochDay(today - 7).atStartOfDay(zone).toInstant().toEpochMilli()

        val events = mutableListOf<UseEvent>()
        var earliest = now
        val query = context.getSystemService(UsageStatsManager::class.java).queryEvents(from, now)
        val e = UsageEvents.Event()
        while (query.hasNextEvent()) {
            query.getNextEvent(e)
            earliest = minOf(earliest, e.timeStamp)
            val resumed = e.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            val left = e.eventType == UsageEvents.Event.ACTIVITY_PAUSED ||
                e.eventType == UsageEvents.Event.ACTIVITY_STOPPED
            if ((resumed || left) && e.packageName in watched) {
                events.add(UseEvent(e.packageName, e.className ?: "", resumed, e.timeStamp))
            }
        }
        // Days before the oldest event Android still has are unknown, not zero.
        val first = java.time.Instant.ofEpochMilli(earliest).atZone(zone).toLocalDate().toEpochDay()
        val fresh = Analytics.tally(events, watched, first, now, zone)
        val history = Analytics.merge(load(context), fresh, today - KEEP_DAYS)
        save(context, history)
        return history
    }

    /** Captures twice a day even if the app is never opened. */
    fun schedule(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(JOB_ID) != null) return
        jobs.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, TrackerJob::class.java))
                .setPeriodic(12 * 60 * 60_000L)
                .setPersisted(true)
                .build()
        )
    }
}

class TrackerJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            runCatching { Tracker.capture(this) }
            runCatching { Backup.auto(this) }
            FocusWidget.update(this)
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters) = false
}
