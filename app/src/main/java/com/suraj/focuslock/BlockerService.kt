package com.suraj.focuslock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import java.time.LocalDate
import java.time.ZoneId

class BlockerService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private lateinit var usage: Usage
    private lateinit var screen: BlockScreen
    private var essential: Set<String> = emptySet()

    private var limitPkg: String? = null
    private var limitUsed = 0L
    private var limitChecked = 0L

    private val loop = object : Runnable {
        override fun run() {
            if (check()) handler.postDelayed(this, 700)
        }
    }

    /** No polling while the screen is off. */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            handler.removeCallbacks(loop)
            if (intent.action == Intent.ACTION_SCREEN_ON) handler.post(loop)
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        usage = Usage(this)
        screen = BlockScreen(this) { pkg ->
            store.emergencyUnlock(pkg)
            screen.hide()
        }
        essential = Apps.essential(this)
        goForeground()
        registerReceiver(screenReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        handler.removeCallbacks(loop)
        if (getSystemService(PowerManager::class.java).isInteractive) handler.post(loop)
        return START_STICKY
    }

    private fun check(): Boolean {
        val state = store.state()
        if (!state.needsService || !Usage.ready(this)) {
            screen.hide()
            stopSelf()
            return false
        }
        val pkg = usage.foregroundApp()
        val block = if (pkg == null || pkg in essential) null else blockFor(pkg, state)
        if (pkg == null || block == null) screen.hide()
        else if (screen.show(pkg, block, state)) store.addAttempt()
        return true
    }

    private fun blockFor(pkg: String, state: State): Block? {
        val now = System.currentTimeMillis()
        if ((state.unlocked[pkg] ?: 0L) > now) return null

        if (state.sessionActive && pkg in state.profiles[state.sessionProfile].orEmpty()) {
            return Block("${state.sessionProfile} focus session", state.sessionEnd)
        }
        val schedule = state.schedules.firstOrNull {
            it.isActive() && pkg in state.profiles[it.profile].orEmpty()
        }
        if (schedule != null) return Block("${schedule.profile} schedule", schedule.endsAt())

        val limit = state.limits[pkg] ?: return null
        if (pkg != limitPkg || now - limitChecked > 10_000) {
            limitPkg = pkg
            limitChecked = now
            limitUsed = usage.millisToday(pkg)
        }
        if (limitUsed < limit * 60_000L) return null
        val midnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault())
        return Block("Daily limit of $limit minutes reached", midnight.toInstant().toEpochMilli())
    }

    private fun goForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("focus", "Focus protection", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, "focus")
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("FocusLock is on")
            .setContentText("Watching your focus rules")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(loop)
        unregisterReceiver(screenReceiver)
        screen.hide()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        /** Starts or stops the service to match the saved rules. */
        fun sync(context: Context) {
            val intent = Intent(context, BlockerService::class.java)
            if (Store(context).state().needsService && Usage.ready(context)) {
                context.startForegroundService(intent)
            } else {
                context.stopService(intent)
            }
        }
    }
}
