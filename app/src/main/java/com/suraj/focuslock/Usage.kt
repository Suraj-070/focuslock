package com.suraj.focuslock

import android.content.Intent
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process
import android.provider.Settings
import java.time.LocalDate
import java.time.ZoneId

class Usage(private val context: Context) {
    private val manager = context.getSystemService(UsageStatsManager::class.java)
    private var lastQuery = System.currentTimeMillis() - 3_600_000L
    private val visible = Visible(
        context.packageManager
            .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .map { it.activityInfo.packageName }
            .toSet()
    )

    /** The apps on screen, the most recently opened first. */
    fun visibleApps(): List<String> {
        val now = System.currentTimeMillis()
        val events = manager.queryEvents(lastQuery - 2_000L, now)
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> visible.resume(e.packageName, e.className ?: "")
                UsageEvents.Event.ACTIVITY_PAUSED -> visible.pause(e.packageName, e.className ?: "")
            }
        }
        lastQuery = now
        return visible.apps()
    }

    fun millisToday(pkg: String): Long {
        val now = System.currentTimeMillis()
        val midnight = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val events = manager.queryEvents(midnight, now)
        val e = UsageEvents.Event()
        val open = mutableSetOf<String>()
        var since = 0L
        var total = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.packageName != pkg) continue
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (open.isEmpty()) since = e.timeStamp
                    open.add(e.className ?: "")
                }
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    if (open.remove(e.className ?: "") && open.isEmpty()) total += e.timeStamp - since
                }
            }
        }
        if (open.isNotEmpty()) total += now - since
        return total
    }

    companion object {
        fun hasUsageAccess(context: Context): Boolean {
            val ops = context.getSystemService(AppOpsManager::class.java)
            @Suppress("DEPRECATION")
            val mode = ops.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
            )
            return mode == AppOpsManager.MODE_ALLOWED
        }

        fun ready(context: Context) =
            hasUsageAccess(context) && Settings.canDrawOverlays(context)
    }
}
