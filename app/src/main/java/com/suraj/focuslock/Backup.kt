package com.suraj.focuslock

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/** Copies both preference files to and from a JSON file the user picks. */
object Backup {
    private val files = listOf("focus", "history")

    // A running session and temporary unlocks are not carried over.
    private val skip = setOf("start", "end", "unlocked", "passes", "broken")

    fun write(context: Context, uri: Uri): Boolean = runCatching {
        val root = JSONObject().put("app", "focuslock")
        files.forEach { file ->
            val o = JSONObject()
            context.getSharedPreferences(file, Context.MODE_PRIVATE).all.forEach { (key, value) ->
                if (key in skip) return@forEach
                // The type is stored too, so a Long does not come back as an Int.
                val entry = when (value) {
                    is Int -> JSONArray().put("i").put(value)
                    is Long -> JSONArray().put("l").put(value)
                    is Boolean -> JSONArray().put("b").put(value)
                    is String -> JSONArray().put("s").put(value)
                    is Set<*> -> JSONArray().put("set").put(JSONArray(value.toList()))
                    else -> null
                }
                if (entry != null) o.put(key, entry)
            }
            root.put(file, o)
        }
        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(root.toString().toByteArray()) }
    }.isSuccess

    /** Changes nothing unless the whole file reads correctly. */
    fun read(context: Context, uri: Uri): Boolean = runCatching {
        val text = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
        val root = JSONObject(text)
        require(root.getString("app") == "focuslock")
        val editors = files.map { file ->
            val o = root.getJSONObject(file)
            val edit = context.getSharedPreferences(file, Context.MODE_PRIVATE).edit().clear()
            o.keys().forEach { key ->
                if (key !in skip) {
                    val entry = o.getJSONArray(key)
                    when (entry.getString(0)) {
                        "i" -> edit.putInt(key, entry.getInt(1))
                        "l" -> edit.putLong(key, entry.getLong(1))
                        "b" -> edit.putBoolean(key, entry.getBoolean(1))
                        "s" -> edit.putString(key, entry.getString(1))
                        "set" -> {
                            val a = entry.getJSONArray(1)
                            edit.putStringSet(key, (0 until a.length()).map { a.getString(it) }.toSet())
                        }
                    }
                }
            }
            edit
        }
        editors.forEach { it.apply() }
    }.isSuccess
}
