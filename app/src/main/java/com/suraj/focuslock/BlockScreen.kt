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
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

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
        val title = heading(if (name.isEmpty()) "Not now." else "Not now,\n$name.", 40f)
        val app = label(if (block.pause) appName else "$appName is locked", 17f)
        val time = heading(remaining(block.until), 64f)
        val exam = state.exam?.let {
            val days = Analytics.daysUntil(it.day)
            if (days < 0) "" else " · $days days to ${it.name}"
        }.orEmpty()
        val task = if (state.sessionActive && state.task.isNotBlank()) " · ${state.task}" else ""
        val reason = label(block.reason + task + exam, 14f)
        val message = label(state.message.ifBlank { "Your future self will thank you." }, 20f)

        val accent = accentOf(state.accent).argb.toInt()
        val home = pill("Back to home", INK, accent).apply {
            setOnClickListener {
                context.startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        val pass = pill("", CORAL, INK).apply {
            isEnabled = false
            setOnClickListener { onPass(pkg) }
        }
        val reasons = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(label("Why? Choosing one unlocks and resets your streak.", 14f))
            val list = this
            listOf("Urgent message", "Work or study", "Something important", "Just bored").forEach { why ->
                addView(pill(why, Color.WHITE, INK).apply {
                    setOnClickListener {
                        if (state.typeUnlock) askPhrase(list, pkg, why, state.phrase)
                        else onUnlock(pkg, why)
                    }
                }, spaced())
            }
        }
        val unlock = pill("Emergency unlock", CORAL, INK).apply {
            setOnClickListener {
                visibility = View.GONE
                reasons.visibility = View.VISIBLE
            }
        }

        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(CORAL)
            setPadding(dp(32), dp(32), dp(32), dp(32))
            addView(icon, LinearLayout.LayoutParams(size, size))
            addView(title)
            addView(app)
            addView(time)
            addView(reason)
            addView(message)
            addView(home, spaced())
            if (block.pause) {
                addView(pass, spaced())
            } else {
                addView(unlock, spaced())
                addView(reasons)
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        ).apply {
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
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

    /** Replaces the reasons with a sentence that has to be typed out. */
    private fun askPhrase(list: LinearLayout, pkg: String, why: String, phrase: String) {
        list.removeAllViews()
        list.addView(label("Type this to unlock:", 14f))
        list.addView(heading(phrase, 20f))
        val confirm = pill("Unlock", Color.WHITE, INK).apply {
            isEnabled = false
            alpha = 0.4f
            setOnClickListener { onUnlock(pkg, why) }
        }
        val input = EditText(context).apply {
            setTextColor(INK)
            gravity = Gravity.CENTER
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    val ok = Extras.matches(s.toString(), phrase)
                    confirm.isEnabled = ok
                    confirm.alpha = if (ok) 1f else 0.4f
                }
            })
        }
        list.addView(input, spaced())
        list.addView(confirm, spaced())
        input.requestFocus()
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

    private fun heading(value: String, size: Float) = label(value, size).apply {
        typeface = runCatching { context.resources.getFont(R.font.display) }.getOrDefault(Typeface.DEFAULT_BOLD)
    }

    private fun pill(value: String, fill: Int, ink: Int) = Button(context).apply {
        text = value
        isAllCaps = false
        textSize = 16f
        setTextColor(ink)
        stateListAnimator = null
        background = GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(32).toFloat()
        }
    }

    private fun spaced() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, dp(56),
    ).apply { topMargin = dp(10) }

    private fun label(value: String, size: Float, color: Int = INK) =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
        }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    private companion object {
        val INK = Color.rgb(14, 15, 19)
        val CORAL = Color.rgb(255, 122, 102)
    }
}
