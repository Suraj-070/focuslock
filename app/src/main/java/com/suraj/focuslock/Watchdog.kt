package com.suraj.focuslock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/** Some phones kill background services. This brings the blocker back, or says that it can't. */
object Watchdog {
    private const val JOB_ID = 8

    fun schedule(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(JOB_ID) != null) return
        jobs.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, WatchdogJob::class.java))
                .setPeriodic(15 * 60_000L) // the shortest Android allows
                .setPersisted(true)
                .build()
        )
    }

    fun check(context: Context) {
        if (BlockerService.running || !Store(context).state().needsService) return
        // Android may refuse to start a service from the background.
        if (runCatching { BlockerService.sync(context) }.isSuccess && Usage.ready(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("health", "Blocking problems", NotificationManager.IMPORTANCE_HIGH)
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        manager.notify(
            3,
            Notification.Builder(context, "health")
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle("Blocking has stopped")
                .setContentText("Tap to start it again.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}

class WatchdogJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        runCatching { Watchdog.check(this) }
        return false
    }

    override fun onStopJob(params: JobParameters) = false
}
