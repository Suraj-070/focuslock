package com.suraj.focuslock

import android.app.Application
import android.content.Context
import android.os.Build
import java.io.File
import java.time.LocalDateTime

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { Crash.save(this, error) }
            previous?.uncaughtException(thread, error)
        }
    }
}

/** The last crash, kept on the phone until the user shares or clears it. */
object Crash {
    private fun file(context: Context) = File(context.filesDir, "crash.txt")

    fun save(context: Context, error: Throwable) {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        file(context).writeText(
            "FocusLock $version, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                "${LocalDateTime.now()}\n\n" + error.stackTraceToString().take(8000)
        )
    }

    fun read(context: Context): String? = file(context).takeIf { it.exists() }?.readText()

    fun clear(context: Context) {
        file(context).delete()
    }
}
