package com.suraj.focuslock

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf

class MainActivity : ComponentActivity() {
    private val resumes = mutableIntStateOf(0)

    private val wasStopped = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        setContent { FocusApp(resumes.intValue, wasStopped.value) }
    }

    override fun onResume() {
        super.onResume()
        resumes.intValue++ // re-check permissions after returning from Settings
        // Check before restarting: rules exist but nothing was enforcing them.
        if (Usage.ready(this) && Store(this).state().needsService && !BlockerService.running) {
            wasStopped.value = true
        }
        BlockerService.sync(this)
        Tracker.schedule(this)
        Watchdog.schedule(this)
        FocusWidget.update(this)
    }
}
