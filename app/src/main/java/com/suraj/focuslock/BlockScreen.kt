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
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

data class Block(val reason: String, val until: Long)

/** Full-screen overlay built from plain views, so it appears quickly and uses little memory. */
class BlockScreen(private val context: Context, private val onUnlock: (String) -> Unit) {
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

    private var root: LinearLayout? = null
    private var countdown: TextView? = null
    private var shownFor: String? = null
    private var player: MediaPlayer? = null

    /** Returns true when the screen newly appears, false when it only updates. */
    fun show(pkg: String, block: Block, state: State): Boolean {
        if (pkg == shownFor) {
            countdown?.text = remaining(block.until)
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
        val app = label("$appName is blocked", 18f, Color.LTGRAY)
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
        var armed = false
        val unlock = Button(context).apply {
            text = "Emergency unlock"
            setTextColor(Color.rgb(252, 165, 165))
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener {
                if (armed) {
                    onUnlock(pkg)
                } else {
                    armed = true
                    text = "Tap again: your streak resets to 0"
                }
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
            addView(unlock)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        )
        if (runCatching { windows.addView(layout, params) }.isFailure) return false
        root = layout
        countdown = time
        shownFor = pkg
        audio.requestAudioFocus(focus)
        play(state.sound)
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
