package com.suraj.focuslock

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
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
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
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
    private var breathing: ObjectAnimator? = null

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
        val title = heading(if (name.isEmpty()) "Take a breath." else "Take a breath,\n$name.", 34f)
        val app = label(if (block.pause) appName else "$appName is locked", 17f)
        val time = label(remaining(block.until), 40f).apply {
            typeface = context.resources.getFont(R.font.inter_light)
            gravity = Gravity.CENTER
            background = circle(Color.argb(30, 255, 255, 255))
        }
        // A slow breathing circle around the countdown.
        val halo = FrameLayout(context).apply {
            background = circle(Color.argb(20, 255, 255, 255))
            addView(time, FrameLayout.LayoutParams(dp(150), dp(150), Gravity.CENTER))
        }
        breathing = ObjectAnimator.ofPropertyValuesHolder(
            halo,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.1f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.1f),
        ).apply {
            duration = 3000
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
        }
        val exam = state.exam?.let {
            val days = Analytics.daysUntil(it.day)
            if (days < 0) "" else " · $days days to ${it.name}"
        }.orEmpty()
        val task = if (state.sessionActive && state.task.isNotBlank()) " · ${state.task}" else ""
        val reason = label(block.reason + task + exam, 14f)
        val message = label("“${state.message.ifBlank { "Your future self will thank you." }}”", 17f).apply {
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = rounded(Color.argb(30, 255, 255, 255), 20)
        }

        val home = pill("Back to Home", Color.WHITE, NAVY).apply {
            setOnClickListener {
                context.startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        val pass = pill("", Color.argb(40, 255, 255, 255), Color.WHITE).apply {
            isEnabled = false
            setOnClickListener { onPass(pkg) }
        }
        val reasons = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addView(label("Why? This opens only this app for ${Store.UNLOCK_MINUTES} minutes and resets your streak.", 14f))
            val list = this
            listOf("Urgent message", "Work or study", "Something important", "Just bored").forEach { why ->
                addView(pill(why, Color.argb(40, 255, 255, 255), Color.WHITE).apply {
                    setOnClickListener {
                        if (state.typeUnlock) askPhrase(list, pkg, why, state.phrase)
                        else onUnlock(pkg, why)
                    }
                }, spaced())
            }
        }
        val unlock = pill("Emergency unlock", Color.TRANSPARENT, Color.WHITE).apply {
            setOnClickListener {
                visibility = View.GONE
                reasons.visibility = View.VISIBLE
            }
        }

        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(29, 21, 80), Color.rgb(74, 36, 132), Color.rgb(154, 58, 114)),
            )
            setPadding(dp(32), dp(32), dp(32), dp(32))
            addView(icon, LinearLayout.LayoutParams(size, size))
            addView(title)
            addView(app)
            addView(halo, LinearLayout.LayoutParams(dp(190), dp(190)).apply { topMargin = dp(20); bottomMargin = dp(20) })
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
        // From Android 11, cover the status bar, navigation bar and camera cutout too,
        // and keep the content clear of them and of the keyboard.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.fitInsetsTypes = 0
            params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            scroll.background = layout.background
            scroll.setOnApplyWindowInsetsListener { view, insets ->
                val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
                insets
            }
        }
        if (runCatching { windows.addView(scroll, params) }.isFailure) return false
        breathing?.start()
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
        val confirm = pill("Unlock", Color.WHITE, NAVY).apply {
            isEnabled = false
            alpha = 0.4f
            setOnClickListener { onUnlock(pkg, why) }
        }
        val input = EditText(context).apply {
            setTextColor(Color.WHITE)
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
        breathing?.cancel()
        breathing = null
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
        typeface = runCatching { context.resources.getFont(R.font.inter_heavy) }.getOrDefault(Typeface.DEFAULT_BOLD)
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

    private fun label(value: String, size: Float, color: Int = Color.WHITE) =
        TextView(context).apply {
            text = value
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(8))
        }

    private fun circle(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    private companion object {
        val NAVY = Color.rgb(28, 22, 80)
    }
}
