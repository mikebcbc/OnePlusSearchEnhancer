package com.rio.opluslauncher.hook

import android.content.ComponentName
import android.content.Intent
import android.view.View
import com.highcapable.yukihookapi.hook.factory.method
import com.highcapable.yukihookapi.hook.factory.toClass
import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.param.PackageParam

/**
 * Combined Hook for Search Results (Features 4 + 5).
 *
 * Handles:
 *  - Empty query -> Inject search history (Feature 5)
 *  - Non-empty query -> Fuzzy matching and re-ranking (Feature 4)
 */
object SearchResultHook {

    private const val SEARCH_CONTAINER_BASE =
        "com.android.launcher3.allapps.search.AppsSearchContainerLayout"
    private const val SEARCH_CONTAINER_TASKBAR =
        "com.android.launcher3.allapps.search.LauncherTaskbarAppsSearchContainerLayout"
    private const val APP_INFO_CLASS = "com.android.launcher3.model.data.AppInfo"
    private const val ADAPTER_ITEM_CLASS =
        "com.android.launcher3.allapps.BaseAllAppsAdapter\$AdapterItem"

    /** Result limit for queries = 1 row x 4 columns */
    private const val MAX_RESULTS = 4

    /** Result limit for history = 1 row x 4 columns */
    private const val HISTORY_MAX = 4

    fun hook(param: PackageParam) = with(param) {
        listOf(SEARCH_CONTAINER_BASE, SEARCH_CONTAINER_TASKBAR).forEach { className ->
            runCatching { hookOne(className) }
                .onFailure { YLog.error("SearchResultHook mount failed for $className: ${it.message}") }
        }
    }

    private fun PackageParam.hookOne(className: String) {
        className.toClass()
            .method {
                name = "onSearchResult"
                paramCount = 2 // (String, ArrayList)
            }
            .hook {
                before {
                    val container = instance ?: return@before
                    val rawQuery = (args.getOrNull(0) as? String).orEmpty()

                    if (rawQuery.trim().isEmpty()) {
                        // Feature 5: Empty query -> Inject recently launched apps
                        val items = buildHistoryItems(container)
                        if (items.isNotEmpty()) {
                            args[0] = " " // Make query non-empty so launcher renders results
                            args[1] = items
                            SearchHistoryManager.markSearchActive()
                        }
                    } else {
                        // Feature 4: Non-empty query -> Fuzzy match + Re-rank + Capping
                        SearchHistoryManager.markSearchActive()
                        val sorted = computeFuzzyResults(container, rawQuery.trim().lowercase())
                        if (sorted.isNotEmpty()) {
                            args[1] = sorted
                        }
                    }
                }
            }
        YLog.info("SearchResultHook mounted: $className.onSearchResult")
    }

    // ============================ Feature 4: Fuzzy Search ============================

    private fun computeFuzzyResults(container: Any, query: String): ArrayList<Any> = runCatching {
        val appsView = readField(container, "mAppsView") ?: error("mAppsView is null")
        val appsList = invokeNoArg(appsView, "getAlphabeticalAppsList")
            ?: error("getAlphabeticalAppsList is null")
        val allApps = invokeNoArg(appsList, "getApps") as? List<*>
            ?: error("getApps is null")

        val scored = allApps.filterNotNull().mapNotNull { appInfo ->
            val title = (readField(appInfo, "title") as? CharSequence)
                ?.toString()?.lowercase() ?: return@mapNotNull null
            val score = scoreMatch(title, query) ?: return@mapNotNull null
            appInfo to score
        }.sortedByDescending { it.second }
            .take(MAX_RESULTS)

        if (scored.isEmpty()) return@runCatching ArrayList<Any>()
        scored.map { it.first }.toAdapterItems(container)
    }.onFailure { YLog.error("computeFuzzyResults failed: ${it.message}") }
        .getOrDefault(ArrayList())

    /**
     * Match scoring. Returns null if no match.
     * Equality > Prefix > Substring > Subsequence.
     */
    private fun scoreMatch(title: String, query: String): Int? {
        if (title.isEmpty()) return null
        return when {
            title == query -> 100_000 - title.length
            title.startsWith(query) -> 80_000 - title.length
            title.contains(query) -> 60_000 - title.length
            isSubsequence(title, query) -> 40_000 - title.length
            else -> null
        }
    }

    private fun isSubsequence(title: String, query: String): Boolean {
        var ti = 0
        var qi = 0
        while (ti < title.length && qi < query.length) {
            if (title[ti] == query[qi]) qi++
            ti++
        }
        return qi == query.length
    }

    // ============================ Feature 5: Search History ============================

    private fun buildHistoryItems(container: Any): ArrayList<Any> = runCatching {
        val ctx = (container as? View)?.context ?: return@runCatching ArrayList<Any>()
        val recentPkgs = SearchHistoryManager.getRecent(ctx)
        if (recentPkgs.isEmpty()) return@runCatching ArrayList<Any>()

        val appsView = readField(container, "mAppsView") ?: error("mAppsView is null")
        val appsList = invokeNoArg(appsView, "getAlphabeticalAppsList")
            ?: error("getAlphabeticalAppsList is null")
        val allApps = invokeNoArg(appsList, "getApps") as? List<*>
            ?: error("getApps is null")

        val byPackage = HashMap<String, Any>()
        allApps.filterNotNull().forEach { appInfo ->
            val pkg = packageOf(appInfo)
            if (pkg.isNotEmpty()) byPackage[pkg] = appInfo
        }
        
        val ordered = recentPkgs.mapNotNull { byPackage[it] }.take(HISTORY_MAX)
        ordered.toAdapterItems(container)
    }.onFailure { YLog.error("buildHistoryItems failed: ${it.message}") }
        .getOrDefault(ArrayList())

    private fun packageOf(appInfo: Any): String {
        runCatching {
            val intent = invokeNoArg(appInfo, "getIntent") as? Intent
            val pkg = intent?.component?.packageName ?: intent?.`package`
            if (!pkg.isNullOrEmpty()) return pkg
        }
        runCatching {
            val cn = readField(appInfo, "componentName") as? ComponentName
            if (cn != null) return cn.packageName
        }
        return ""
    }

    private fun List<Any>.toAdapterItems(container: Any): ArrayList<Any> {
        val cl = container.javaClass.classLoader
        val appInfoClass = Class.forName(APP_INFO_CLASS, true, cl)
        val adapterItemClass = Class.forName(ADAPTER_ITEM_CLASS, true, cl)
        val asApp = adapterItemClass.getMethod("asApp", appInfoClass)
        val result = ArrayList<Any>(size)
        forEach { appInfo ->
            runCatching { asApp.invoke(null, appInfo) }.getOrNull()?.let { result.add(it) }
        }
        return result
    }

    // ============================ Public Reflection Helpers ============================

    private fun readField(target: Any, name: String): Any? {
        var cls: Class<*>? = target.javaClass
        while (cls != null) {
            runCatching {
                val f = cls!!.getDeclaredField(name)
                f.isAccessible = true
                return f.get(target)
            }
            cls = cls.superclass
        }
        return null
    }

    private fun invokeNoArg(target: Any, name: String): Any? {
        val m = target.javaClass.methods.first {
            it.name == name && it.parameterTypes.isEmpty()
        }
        m.isAccessible = true
        return m.invoke(target)
    }
}
