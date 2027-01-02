package com.suraj.focuslock

import android.os.SystemClock
import android.content.SharedPreferences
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
            if (check()) handler.postDelayed(this, 300)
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
        running = true
        store = Store(this)
        usage = Usage(this)
        screen = BlockScreen(
            this,
            onUnlock = { pkg, reason ->
                store.emergencyUnlock(pkg, reason)
                screen.hide()
                FocusWidget.update(this)
            },
            onPass = { pkg ->
                store.pass(pkg)
                screen.hide()
            },
        )
        essential = Apps.essential(this)
        getSharedPreferences("focus", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(changed)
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
        val state = currentState()
        if (!state.needsService || !Usage.ready(this)) {
            if (state.needsService) warnPermissionLost()
            screen.hide()
            stopSelf()
            return false
        }
        val found = usage.visibleApps().asSequence()
            .filter { it !in essential }
            .mapNotNull { pkg -> Rules.block(pkg, state) { usedToday(pkg) }?.let { pkg to it } }
            .firstOrNull()
        if (found == null) screen.hide()
        else if (screen.show(found.first, found.second, state)) store.addAttempt(found.first)
        return true
    }

    // Reading every setting three times a second wastes battery, so keep it for a second.
    private var cached: State? = null
    private var cachedAt = 0L
    private val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> cached = null }

    private fun currentState(): State {
        val now = SystemClock.elapsedRealtime()
        cached?.let { if (now - cachedAt < 1_000) return it }
        return store.state().also {
            cached = it
            cachedAt = now
        }
    }

    private fun usedToday(pkg: String): Long {
        val now = System.currentTimeMillis()
        if (pkg != limitPkg || now - limitChecked > 10_000) {
            limitPkg = pkg
            limitChecked = now
            limitUsed = usage.millisToday(pkg)
        }
        return limitUsed
    }

    private fun warnPermissionLost() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("health", "Blocking problems", NotificationManager.IMPORTANCE_HIGH)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        manager.notify(
            2,
            Notification.Builder(this, "health")
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle("Blocking has stopped")
                .setContentText("A permission was removed. Tap to fix it.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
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
            .setSmallIcon(R.drawable.ic_tile)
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
        running = false
        handler.removeCallbacks(loop)
        unregisterReceiver(screenReceiver)
        getSharedPreferences("focus", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(changed)
        screen.hide()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        var running = false
            private set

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
