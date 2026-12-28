package com.suraj.focuslock

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.telecom.TelecomManager
import androidx.core.graphics.drawable.toBitmap

data class AppInfo(val pkg: String, val name: String, val icon: Bitmap, val category: String = "Other")

object Apps {
    /** Never blocked, so the user cannot be locked out of the phone. */
    fun essential(context: Context): Set<String> {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val launchers = context.packageManager.queryIntentActivities(home, 0)
            .map { it.activityInfo.packageName }
        val dialer = context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        return buildSet {
            addAll(launchers)
            dialer?.let { add(it) }
            add(context.packageName)
            add("com.android.settings")
            add("com.android.systemui")
            add("com.android.phone")
            add("com.android.emergency")
            add("com.google.android.dialer")
        }
    }

    /** All apps with a launcher icon, including preinstalled ones. Call off the main thread. */
    fun load(context: Context): List<AppInfo> {
        val pm = context.packageManager
        val skip = essential(context)
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcher, 0)
            .distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName !in skip }
            .map {
                AppInfo(
                    it.activityInfo.packageName,
                    it.loadLabel(pm).toString(),
                    it.loadIcon(pm).toBitmap(96, 96),
                    Extras.category(it.activityInfo.packageName, it.activityInfo.applicationInfo.category),
                )
            }
            .sortedBy { it.name.lowercase() }
    }
}
