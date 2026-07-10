package com.rio.opluslauncher.hook

import android.content.Context
import android.content.Intent
import com.highcapable.yukihookapi.hook.factory.method
import com.highcapable.yukihookapi.hook.factory.toClass
import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.param.PackageParam

/**
 * Recorder for Feature 5: Hook Launcher.startActivitySafely
 * to record apps launched within the "search active" window.
 */
object LaunchRecorderHook {

    private const val LAUNCHER_CLASS = "com.android.launcher.Launcher"

    fun hook(param: PackageParam) = with(param) {
        runCatching {
            LAUNCHER_CLASS.toClass()
                .method {
                    name = "startActivitySafely"
                    paramCount = 3 // (View, Intent, ItemInfo)
                }
                .hook {
                    before {
                        // Only record if user was recently interacting with search/history
                        if (!SearchHistoryManager.isWithinSearchWindow()) return@before
                        val intent = args.getOrNull(1) as? Intent ?: return@before
                        val pkg = intent.component?.packageName ?: intent.`package`
                        ?: return@before
                        val ctx = instance as? Context ?: return@before
                        SearchHistoryManager.record(ctx, pkg)
                        YLog.info("Recorded launch from search: $pkg")
                    }
                }
            YLog.info("LaunchRecorderHook mounted: Launcher.startActivitySafely")
        }.onFailure {
            YLog.error("LaunchRecorderHook mount failed: ${it.message}")
        }
    }
}
