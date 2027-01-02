package com.suraj.focuslock

import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import android.os.Build
import android.app.NotificationManager
import android.Manifest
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
    val icon: Int,
    val color: Long,
    val done: Boolean,
    val required: Boolean = false,
    val grant: (() -> Unit)? = null,
)

@Composable
fun Onboarding(resumes: Int, apps: List<AppInfo>, change: Change) {
    val context = LocalContext.current
    var askGoals by rememberSaveable { mutableStateOf(false) }
    if (askGoals) {
        Goals(apps, change)
        return
    }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var asked by remember { mutableIntStateOf(0) }
    val notices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { asked++ }
    val own = Uri.parse("package:${context.packageName}")
    fun settings(intent: Intent): () -> Unit = { context.startActivity(intent) }

    val steps = remember(resumes, asked) {
        listOfNotNull(
            Step(
                "Welcome to FocusLock", "Block distracting apps and build a focus streak. Your data stays on your phone.",
                R.drawable.ic_today, 0xFF0A72E8, true,
            ),
            Step(
                "Usage access", "Lets FocusLock see which app is open, so it knows when to block.",
                R.drawable.ic_insights, 0xFF5E5CE6, Usage.hasUsageAccess(context), true,
                settings(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)),
            ),
            Step(
                "Display over other apps", "Lets FocusLock show the block screen.",
                R.drawable.ic_apps, 0xFF30B0C7, Settings.canDrawOverlays(context), true,
                settings(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, own)),
            ),
            Step(
                "Keep it running", "Set battery use to Unrestricted so your phone does not stop the blocker.",
                R.drawable.ic_flame, 0xFFFF9500,
                context.getSystemService(PowerManager::class.java)
                    .isIgnoringBatteryOptimizations(context.packageName),
                false, settings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)),
            ),
            if (Build.VERSION.SDK_INT >= 33) Step(
                "Notifications", "So FocusLock can tell you if blocking stops.",
                R.drawable.ic_moon, 0xFFFF2D55,
                context.getSystemService(NotificationManager::class.java).areNotificationsEnabled(),
                false, { notices.launch(Manifest.permission.POST_NOTIFICATIONS) },
            ) else null,
        )
    }
    val step = steps[index.coerceAtMost(steps.lastIndex)]
    val next: () -> Unit = { if (index >= steps.lastIndex) askGoals = true else index++ }
    BackHandler(index > 0) { index-- }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            steps.indices.forEach {
                Box(
                    Modifier.padding(3.dp).size(if (it == index) 22.dp else 7.dp, 7.dp).clip(CircleShape)
                        .background(if (it == index) Accented else MaterialTheme.colorScheme.outlineVariant),
                )
            }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(96.dp).clip(RoundedCornerShape(26.dp)).background(Color(step.color)),
                Alignment.Center,
            ) {
                Icon(painterResource(step.icon), null, Modifier.size(52.dp), tint = Color.White)
            }
            Text(step.title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Text(step.text, color = Muted, textAlign = TextAlign.Center)
            if (step.grant != null && step.done) Text("Allowed ✓", color = Good)
        }
        // One main button: allow first, then continue.
        if (step.grant != null && !step.done) {
            PrimaryButton("Allow", onClick = step.grant)
            if (!step.required) TextButton(onClick = next, modifier = Modifier.fillMaxWidth()) { Text("Not now") }
        } else {
            PrimaryButton("Continue", onClick = next)
        }
        TextButton(onClick = { change { setOnboarded(true) } }, modifier = Modifier.fillMaxWidth()) {
            Text("Skip setup", color = Muted)
        }
    }
}

@Composable
private fun Goals(apps: List<AppInfo>, change: Change) {
    var study by rememberSaveable { mutableStateOf(false) }
    var scroll by rememberSaveable { mutableStateOf(false) }
    var sleep by rememberSaveable { mutableStateOf(false) }
    val social = apps.filter { it.category == "Social" || it.category == "Video" }.map { it.pkg }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Heading("What do you want?")
            Text("Pick any. You can change these later.", color = Muted)
            Group {
                ListRow("Study more", "2 hour goal, social and video blocked while studying", onClick = { study = !study }) {
                    Toggle(study, description = "Study more") { study = it }
                }
                ListRow("Scroll less", "10 second pause before social and video apps", onClick = { scroll = !scroll }) {
                    Toggle(scroll, description = "Scroll less") { scroll = it }
                }
                ListRow("Sleep better", "Lock them from 22:30 to 06:30", last = true, onClick = { sleep = !sleep }) {
                    Toggle(sleep, description = "Sleep better") { sleep = it }
                }
            }
            if (apps.isEmpty()) Text("Finding your apps…", color = Muted)
        }
        PrimaryButton("Start using FocusLock", enabled = apps.isNotEmpty()) {
            change {
                applyGoals(study, scroll, sleep, social)
                setOnboarded(true)
            }
        }
    }
}
