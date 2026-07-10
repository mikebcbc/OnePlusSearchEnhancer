package com.rio.opluslauncher.hook

import android.content.Context
import android.content.SharedPreferences

/**
 * Storage for search history and "search active" window tracking.
 *
 * Records package names of apps launched from search, sorted by recency.
 * Storage: Launcher's SharedPreferences (rio_search_history).
 */
object SearchHistoryManager {

    private const val PREFS_NAME = "rio_search_history"
    private const val KEY_RECENT = "recent_packages"
    private const val MAX_RECENT = 12

    /** Window in which a launch is considered "from search" (ms) */
    private const val SEARCH_WINDOW_MS = 30_000L

    /** Timestamp of last "search activity" (input or history display) */
    @Volatile
    private var lastSearchActiveTime = 0L

    /** Mark that search is currently active (input being used or history shown). */
    fun markSearchActive() {
        lastSearchActiveTime = System.currentTimeMillis()
    }

    /** Check if current time is within the search active window. */
    fun isWithinSearchWindow(): Boolean =
        System.currentTimeMillis() - lastSearchActiveTime <= SEARCH_WINDOW_MS

    /** Record a launch: move to front, de-duplicate, and trim. */
    fun record(context: Context, packageName: String) {
        if (packageName.isEmpty()) return
        val sp = prefs(context)
        val updated = (listOf(packageName) + read(sp).filter { it != packageName })
            .take(MAX_RECENT)
        sp.edit().putString(KEY_RECENT, updated.joinToString(",")).apply()
    }

    /** Get recently launched package names, most recent first. */
    fun getRecent(context: Context): List<String> = read(prefs(context))

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun read(sp: SharedPreferences): List<String> {
        val raw = sp.getString(KEY_RECENT, "").orEmpty()
        return if (raw.isEmpty()) emptyList() else raw.split(",").filter { it.isNotEmpty() }
    }
}
