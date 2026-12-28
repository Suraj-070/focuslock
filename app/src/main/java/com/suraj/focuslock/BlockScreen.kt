package com.suraj.focuslock

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Full-screen overlay built from plain views, so it appears quickly and uses little memory. */
class BlockScreen(private val context: Context) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private var root: LinearLayout? = null
    private var message: TextView? = null

    fun show(text: String): Boolean {
        message?.let { it.text = text; return false }

        val title = TextView(context).apply {
            this.text = "Stay focused"
            textSize = 32f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        val body = TextView(context).apply {
            this.text = text
            textSize = 18f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 64)
        }
        val home = Button(context).apply {
            this.text = "Go to home screen"
            setOnClickListener {
                context.startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.rgb(17, 17, 34))
            setPadding(64, 64, 64, 64)
            addView(title)
            addView(body)
            addView(home)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        )
        return runCatching {
            windows.addView(layout, params)
            root = layout
            message = body
        }.isSuccess
    }

    fun hide() {
        root?.let { runCatching { windows.removeView(it) } }
        root = null
        message = null
    }
}
