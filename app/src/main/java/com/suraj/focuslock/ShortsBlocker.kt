package com.suraj.focuslock

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

/** Leaves the Shorts or Reels player. The view ids belong to those apps and may change. */
class ShortsBlocker : AccessibilityService() {
    private val players = mapOf(
        "com.google.android.youtube" to listOf("reel_recycler", "reel_player_page_container"),
        "com.instagram.android" to listOf("clips_viewer_view_pager"),
    )
    private var lastCheck = 0L
    private var lastBack = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        val ids = players[pkg] ?: return
        val now = SystemClock.elapsedRealtime()
        if (now - lastCheck < 300 || now - lastBack < 1500) return
        lastCheck = now

        val store = Store(this)
        if (!store.shortsOn()) return
        val root = rootInActiveWindow ?: return
        val playing = ids.any { id ->
            root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").any { it.isVisibleToUser }
        }
        if (playing) {
            lastBack = now
            performGlobalAction(GLOBAL_ACTION_BACK)
            store.addAttempt(pkg)
            Toast.makeText(this, "Shorts and Reels are blocked", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onInterrupt() {}
}
