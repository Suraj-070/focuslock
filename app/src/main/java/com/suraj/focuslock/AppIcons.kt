package com.suraj.focuslock

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/** Each icon is a launcher alias in the manifest. Exactly one is enabled. */
object AppIcons {
    val all = listOf("Classic" to "Classic", "Lime" to "Lime", "Night" to "Night", "Sunset" to "Sunset")

    private fun component(context: Context, key: String) =
        ComponentName(context.packageName, "${context.packageName}.Icon$key")

    fun current(context: Context): String = all.map { it.first }.firstOrNull {
        context.packageManager.getComponentEnabledSetting(component(context, it)) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    } ?: "Classic"

    fun set(context: Context, key: String) {
        // The new icon is enabled first, so there is never a moment with none.
        val order = listOf(key) + all.map { it.first }.filter { it != key }
        order.forEach {
            context.packageManager.setComponentEnabledSetting(
                component(context, it),
                if (it == key) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
