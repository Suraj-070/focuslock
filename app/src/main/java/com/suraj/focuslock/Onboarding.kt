package com.suraj.focuslock

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

private class Step(
    val title: String,
    val text: String,
    val done: Boolean,
    val required: Boolean = false,
    val grant: Intent? = null,
)

@Composable
fun Onboarding(resumes: Int, finish: () -> Unit) {
    val context = LocalContext.current
    var index by remember { mutableIntStateOf(0) }
    val own = Uri.parse("package:${context.packageName}")
    val steps = remember(resumes) {
        listOf(
            Step("Welcome to FocusLock", "Block distracting apps and build a focus streak. Everything stays on your phone.", true),
            Step(
                "Usage access", "Lets FocusLock see which app is open, so it knows when to block.",
                Usage.hasUsageAccess(context), true, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS),
            ),
            Step(
                "Display over other apps", "Lets FocusLock show the block screen.",
                Settings.canDrawOverlays(context), true,
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, own),
            ),
            Step(
                "Keep it running", "Set battery use to Unrestricted so your phone does not stop the blocker.",
                context.getSystemService(PowerManager::class.java)
                    .isIgnoringBatteryOptimizations(context.packageName),
                false, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            ),
        )
    }
    val step = steps[index]

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("${index + 1} of ${steps.size}")
        Text(step.title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(step.text, textAlign = TextAlign.Center)
        step.grant?.let { intent ->
            OutlinedButton(onClick = { context.startActivity(intent) }, enabled = !step.done) {
                Text(if (step.done) "Done ✓" else "Open settings")
            }
        }
        Button(
            onClick = { if (index == steps.lastIndex) finish() else index++ },
            enabled = step.done || !step.required,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (index == steps.lastIndex) "Start using FocusLock" else "Next") }
        TextButton(onClick = finish) { Text("Skip setup") }
    }
}
