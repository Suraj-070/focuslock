package com.suraj.focuslock

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

data class Block(val reason: String, val until: Long, val pause: Boolean = false)

/** Full-screen overlay built from plain views, so it appears quickly and uses little memory. */
class BlockScreen(
    private val context: Context,
    private val onUnlock: (pkg: String, reason: String) -> Unit,
    private val onPass: (pkg: String) -> Unit,
) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    // Taking audio focus also pauses a video still playing behind the block screen.
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes)
        .build()

    private var root: View? = null
    private var countdown: TextView? = null
    private var shownFor: String? = null
    private var passButton: Button? = null
    private var openAt = 0L
    private var player: MediaPlayer? = null

    /** Returns true when the screen newly appears, false when it only updates. */
    fun show(pkg: String, block: Block, state: State): Boolean {
        val key = "$pkg:${block.pause}"
        if (key == shownFor) {
            if (block.pause) updatePause() else countdown?.text = remaining(block.until)
            return false
        }
        hide()

        val pm = context.packageManager
        val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
        val appName = info?.loadLabel(pm)?.toString() ?: "This app"

        val icon = ImageView(context).apply {
            info?.let { setImageDrawable(it.loadIcon(pm)) }
        }
        val size = dp(72)
        val name = state.userName.trim()
        val title = label(if (name.isEmpty()) "Stay focused" else "Stay focused, $name", 28f)
        val app = label(if (block.pause) appName else "$appName is blocked", 18f, Color.LTGRAY)
        val time = label(remaining(block.until), 56f).apply { typeface = Typeface.DEFAULT_BOLD }
        val reason = label(block.reason, 14f, Color.LTGRAY)
        val message = label(state.message.ifBlank { "Your future self will thank you." }, 20f)

        val home = Button(context).apply {
            text = "Go to home screen"
            setOnClickListener {
                context.startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        val pass = Button(context).apply {
            isEnabled = false
            setOnClickListener { onPass(pkg) }
        }
        val reasons = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(label("Why? Choosing one unlocks and resets your streak.", 14f))
            listOf("Urgent message", "Work or study", "Something important", "Just bored").forEach { why ->
                addView(Button(context).apply {
                    text = why
                    setOnClickListener { onUnlock(pkg, why) }
                })
            }
        }
        val unlock = Button(context).apply {
            text = "Emergency unlock"
            setTextColor(Color.rgb(252, 165, 165))
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener {
                visibility = View.GONE
                reasons.visibility = View.VISIBLE
            }
        }

        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.rgb(49, 46, 129), Color.rgb(10, 10, 25)),
            )
            setPadding(dp(32), dp(32), dp(32), dp(32))
            addView(icon, LinearLayout.LayoutParams(size, size))
            addView(title)
            addView(app)
            addView(time)
            addView(reason)
            addView(message)
            addView(home)
            if (block.pause) {
                addView(pass)
            } else {
                addView(unlock)
                addView(reasons)
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        )
        // Scrolls on small phones when the reason list is open.
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(layout)
        }
        if (runCatching { windows.addView(scroll, params) }.isFailure) return false
        root = scroll
        countdown = time
        shownFor = key
        audio.requestAudioFocus(focus)
        if (block.pause) {
            passButton = pass
            openAt = System.currentTimeMillis() + 10_000
            updatePause()
        } else {
            play(state.sound)
        }
        return true
    }

    fun hide() {
        val view = root ?: return
        stopSound()
        audio.abandonAudioFocusRequest(focus)
        runCatching { windows.removeView(view) }
        root = null
        countdown = null
        shownFor = null
        passButton = null
    }

    /** Ten seconds to breathe before "Open anyway" becomes available. */
    private fun updatePause() {
        val left = ((openAt - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0)
        countdown?.text = if (left > 0) "$left" else "Ready"
        passButton?.isEnabled = left == 0L
        passButton?.text = if (left > 0) "Breathe..." else "Open anyway for 5 minutes"
    }

    /** Plays at most 5 seconds. A sound that cannot be opened is skipped. */
    private fun play(sound: String) {
        val uri = when (sound) {
            "none" -> return
            "womp" -> raw(R.raw.womp)
            "boing" -> raw(R.raw.boing)
            "alarm" -> raw(R.raw.alarm)
            else -> Uri.parse(sound)
        }
        val next = MediaPlayer()
        runCatching {
            next.setAudioAttributes(attributes)
            next.setDataSource(context, uri)
            next.setOnPreparedListener { it.start() }
            next.prepareAsync()
        }.onSuccess {
            player = next
            handler.postDelayed({ stopSound() }, 5_000)
        }.onFailure { next.release() }
    }

    private fun stopSound() {
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
    }

    private fun raw(id: Int) = Uri.parse("android.resource://${context.packageName}/$id")

    private fun remaining(until: Long): String {
        val s = ((until - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60)
        else "%d:%02d".format(s / 60, s % 60)
    }

    private fun label(value: String, size: Float, color: Int = Color.WHITE) =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
        }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()
}
