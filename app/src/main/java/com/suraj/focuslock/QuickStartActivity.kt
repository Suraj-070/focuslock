package com.suraj.focuslock

import android.app.Activity
import android.content.Intent
import android.widget.Toast

/** Invisible screen used by the tile, so the service is started while the app is in front. */
class QuickStartActivity : Activity() {
    override fun onResume() {
        super.onResume()
        val store = Store(this)
        val state = store.state()
        when {
            !Usage.ready(this) || (!state.sessionActive && state.blocked.isEmpty()) ->
                startActivity(Intent(this, MainActivity::class.java))
            !state.sessionActive -> {
                store.startSession(state.minutes)
                say("${state.profile} focus: ${state.minutes} minutes")
            }
            state.strict -> say("Strict mode is on. Open FocusLock for emergency unlock.")
            else -> {
                store.stopSession()
                say("Focus session stopped")
            }
        }
        BlockerService.sync(this)
        FocusWidget.update(this)
        finish()
    }

    private fun say(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
