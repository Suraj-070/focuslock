package com.suraj.focuslock

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class Update(val build: Int, val name: String, val notes: String, val url: String)

/**
 * Looks for a newer build on the project's GitHub releases. This is the only thing FocusLock
 * uses the internet for, and nothing about the phone or its user is sent.
 */
object Updates {
    private const val REPO = "Suraj-070/focuslock"

    private fun installed(context: Context) =
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode

    private fun open(address: String) = (URL(address).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 20_000
        setRequestProperty("User-Agent", "FocusLock")
    }

    /** The newer version, or null if this one is the newest. Throws if GitHub can't be reached. */
    fun latest(context: Context): Update? {
        val connection = open("https://api.github.com/repos/$REPO/releases/latest")
        try {
            // GitHub answers 404 while there is no release yet.
            if (connection.responseCode == 404) return null
            val json = JSONObject(connection.inputStream.bufferedReader().readText())
            val build = Extras.buildOf(json.getString("tag_name")) ?: return null
            if (build <= installed(context)) return null
            val assets = json.getJSONArray("assets")
            val url = (0 until assets.length())
                .map { assets.getJSONObject(it).getString("browser_download_url") }
                .firstOrNull { it.startsWith("https://github.com/$REPO/") && it.endsWith(".apk") }
                ?: return null
            return Update(build, json.optString("name"), json.optString("body"), url)
        } finally {
            connection.disconnect()
        }
    }

    private fun file(context: Context, update: Update) =
        File(File(context.cacheDir, "updates"), "FocusLock-${update.build}.apk")

    /** Downloads the APK unless it is already here. [progress] goes from 0 to 1. */
    fun download(context: Context, update: Update, progress: (Float) -> Unit): File {
        val target = file(context, update)
        if (target.exists()) return target
        val folder = target.parentFile!!
        folder.mkdirs()
        folder.listFiles()?.forEach { it.delete() } // old downloads
        val partial = File(folder, "partial")
        val connection = open(update.url)
        try {
            val total = connection.contentLengthLong
            var done = 0L
            connection.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) progress(done.toFloat() / total)
                    }
                }
            }
            check(total <= 0 || done == total) { "Download was cut off" }
        } finally {
            connection.disconnect()
        }
        check(partial.renameTo(target)) { "Could not save the download" }
        return target
    }

    /**
     * Hands the APK to Android's installer, which asks the user to confirm. The first time, Android
     * also needs "install unknown apps" allowed, so this opens that screen instead.
     */
    fun install(context: Context, apk: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}"),
                )
            )
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
