package com.mikebcbc.oneplusswipe.hook

import android.content.Context
import android.content.SharedPreferences

/**
 * Storage for search history.
 * Credits: zhangbaoshengrio
 */
object SearchHistoryManager {

    private const val PREFS_NAME = "rio_search_history"
    private const val KEY_RECENT = "recent_packages"
    private const val MAX_RECENT = 12
    private const val SEARCH_WINDOW_MS = 30_000L

    @Volatile
    private var lastSearchActiveTime = 0L

    fun markSearchActive() {
        lastSearchActiveTime = System.currentTimeMillis()
    }

    fun isWithinSearchWindow(): Boolean =
        System.currentTimeMillis() - lastSearchActiveTime <= SEARCH_WINDOW_MS

    fun record(context: Context, packageName: String) {
        if (packageName.isEmpty()) return
        val sp = prefs(context)
        val updated = (listOf(packageName) + read(sp).filter { it != packageName })
            .take(MAX_RECENT)
        sp.edit().putString(KEY_RECENT, updated.joinToString(",")).apply()
    }

    fun getRecent(context: Context): List<String> = read(prefs(context))

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun read(sp: SharedPreferences): List<String> {
        val raw = sp.getString(KEY_RECENT, "").orEmpty()
        return if (raw.isEmpty()) emptyList() else raw.split(",").filter { it.isNotEmpty() }
    }
}
