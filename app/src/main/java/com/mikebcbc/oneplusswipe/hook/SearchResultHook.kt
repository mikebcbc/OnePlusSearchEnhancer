package com.mikebcbc.oneplusswipe.hook

import android.content.ComponentName
import android.content.Intent
import android.view.View
import com.highcapable.yukihookapi.hook.factory.method
import com.highcapable.yukihookapi.hook.factory.toClass
import com.highcapable.yukihookapi.hook.param.PackageParam

/**
 * Enhanced Search Results layout and logic.
 * Credits: zhangbaoshengrio
 */
object SearchResultHook {

    private const val SEARCH_CONTAINER_BASE = "com.android.launcher3.allapps.search.AppsSearchContainerLayout"
    private const val SEARCH_CONTAINER_TASKBAR = "com.android.launcher3.allapps.search.LauncherTaskbarAppsSearchContainerLayout"
    
    // Fixed: Using the correct AppInfo class path for model data
    private const val APP_INFO_CLASS = "com.android.launcher3.model.data.AppInfo"
    private const val ADAPTER_ITEM_CLASS = "com.android.launcher3.allapps.BaseAllAppsAdapter\$AdapterItem"

    private const val MAX_RESULTS = 4
    private const val HISTORY_MAX = 4

    fun hook(param: PackageParam) = with(param) {
        listOf(SEARCH_CONTAINER_BASE, SEARCH_CONTAINER_TASKBAR).forEach { className ->
            runCatching { hookOne(className) }
        }
    }

    private fun PackageParam.hookOne(className: String) {
        className.toClass()
            .method {
                name = "onSearchResult"
                paramCount = 2
            }
            .hook {
                before {
                    val container = instance ?: return@before
                    val query = (args.getOrNull(0) as? String).orEmpty()

                    if (query.trim().isEmpty()) {
                        val items = buildHistoryItems(container)
                        if (items.isNotEmpty()) {
                            args[0] = " "
                            args[1] = items
                            SearchHistoryManager.markSearchActive()
                        }
                    } else {
                        SearchHistoryManager.markSearchActive()
                        val sorted = computeFuzzyResults(container, query.trim().lowercase())
                        if (sorted.isNotEmpty()) {
                            args[1] = sorted
                        }
                    }
                }
            }
    }

    private fun computeFuzzyResults(container: Any, query: String): ArrayList<Any> = runCatching {
        val appsView = readField(container, "mAppsView") ?: return ArrayList()
        val appsList = invokeNoArg(appsView, "getAlphabeticalAppsList") ?: return ArrayList()
        val allApps = invokeNoArg(appsList, "getApps") as? List<*> ?: return ArrayList()

        val scored = allApps.filterNotNull().mapNotNull { appInfo ->
            val title = (readField(appInfo, "title") as? CharSequence)?.toString()?.lowercase() ?: return@mapNotNull null
            val score = scoreMatch(title, query) ?: return@mapNotNull null
            appInfo to score
        }.sortedByDescending { it.second }.take(MAX_RESULTS)

        if (scored.isEmpty()) return ArrayList()
        scored.map { it.first }.toAdapterItems(container)
    }.getOrDefault(ArrayList())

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
        var ti = 0; var qi = 0
        while (ti < title.length && qi < query.length) {
            if (title[ti] == query[qi]) qi++
            ti++
        }
        return qi == query.length
    }

    private fun buildHistoryItems(container: Any): ArrayList<Any> = runCatching {
        val ctx = (container as? View)?.context ?: return ArrayList()
        val recentPkgs = SearchHistoryManager.getRecent(ctx)
        if (recentPkgs.isEmpty()) return ArrayList()

        val appsView = readField(container, "mAppsView") ?: return ArrayList()
        val appsList = invokeNoArg(appsView, "getAlphabeticalAppsList") ?: return ArrayList()
        val allApps = invokeNoArg(appsList, "getApps") as? List<*> ?: return ArrayList()

        val byPackage = HashMap<String, Any>()
        allApps.filterNotNull().forEach { appInfo ->
            val pkg = packageOf(appInfo)
            if (pkg.isNotEmpty()) byPackage[pkg] = appInfo
        }
        
        val ordered = recentPkgs.mapNotNull { byPackage[it] }.take(HISTORY_MAX)
        ordered.toAdapterItems(container)
    }.getOrDefault(ArrayList())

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
        val m = target.javaClass.methods.first { it.name == name && it.parameterTypes.isEmpty() }
        m.isAccessible = true
        return m.invoke(target)
    }
}
