package com.livingroom.launcher

import android.content.Context
import androidx.core.content.edit

/** What the user has arranged on Home. */
class HomePrefs(
    context: Context,
) {
    private val prefs = context.getSharedPreferences("home", Context.MODE_PRIVATE)

    /** Tile order as package names. */
    var order: List<String>
        get() = list("order").orEmpty()
        set(value) = put("order", value)

    /** Dock tiles; null until the user changes the dock, which then falls back to [DOCK]. */
    var dock: List<String>?
        get() = list("dock")
        set(value) = put("dock", value.orEmpty())

    var hidden: Set<String>
        get() = list("hidden")?.toSet() ?: HIDDEN_BY_DEFAULT
        set(value) = put("hidden", value.toList())

    /** Base address of the media server, learned from artwork links so it can be checked when the shelf is empty. */
    var server: String?
        get() = prefs.getString("server", null)
        set(value) = prefs.edit { putString("server", value) }

    /** When the sleep timer fires (wall clock ms); 0 when off. */
    var sleepAt: Long
        get() = prefs.getLong("sleep_at", 0L)
        set(value) = prefs.edit { putLong("sleep_at", value) }

    private fun list(key: String) = prefs.getString(key, null)?.split('\n')?.filter { it.isNotEmpty() }

    private fun put(
        key: String,
        value: List<String>,
    ) = prefs.edit { putString(key, value.joinToString("\n")) }
}
