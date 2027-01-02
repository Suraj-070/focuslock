package com.suraj.focuslock

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Everything blocking depends on, each with a way to fix it. */
@Composable
fun HealthScreen(state: State) {
    val context = LocalContext.current
    var checks by remember { mutableIntStateOf(0) }
    // Look again after coming back from Android's settings.
    LifecycleResumeEffect(Unit) {
        checks++
        onPauseOrDispose { }
    }

    val usage = remember(checks) { Usage.hasUsageAccess(context) }
    val overlay = remember(checks) { Settings.canDrawOverlays(context) }
    val battery = remember(checks) {
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    }
    val notices = remember(checks) {
        context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }
    val own = Uri.parse("package:${context.packageName}")

    Group {
        Check("Usage access", "Sees which app is open", usage) {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        }
        Check("Display over other apps", "Shows the block screen", overlay) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, own))
        }
        Check("Unrestricted battery", "Stops the phone closing the blocker", battery) {
            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        Check("Notifications", "Tells you if blocking stops", notices) {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            )
        }
        val running = BlockerService.running
        ListRow(
            "Blocker",
            when {
                running -> "Running"
                state.needsService -> "Not running"
                else -> "Starts when you have a session, schedule or limit"
            },
            last = true,
        ) {
            if (running) Text("✓", color = Good)
            else if (state.needsService) TextButton(onClick = { BlockerService.sync(context); checks++ }) {
                Text("Start")
            }
        }
    }

    // A small floating video can't be closed by another app, so it has to be switched off.
    Group {
        ListRow(
            "Picture-in-picture",
            "Turn it off for apps you block, such as YouTube",
            last = true,
            onClick = {
                runCatching { context.startActivity(Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS")) }
            },
        )
    }

    var crash by remember { mutableStateOf(Crash.read(context)) }
    val report = crash
    Group {
        if (report == null) ListRow("No crashes recorded", last = true)
        else {
            ListRow("Last crash", report.lineSequence().drop(1).first().take(19).replace('T', ' ')) {
                TextButton(onClick = {
                    context.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report),
                            "Share crash report",
                        )
                    )
                }) { Text("Share") }
            }
            ListRow("Clear the report", last = true, onClick = { Crash.clear(context); crash = null })
        }
    }
}

@Composable
private fun Check(title: String, why: String, ok: Boolean, fix: () -> Unit) {
    ListRow(title, why) {
        if (ok) Text("✓", color = Good)
        else TextButton(onClick = fix) { Text("Fix", color = Color(0xFFFF3B30)) }
    }
}
