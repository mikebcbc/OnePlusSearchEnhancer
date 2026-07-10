package com.mikebcbc.oneplusswipe.hook

import android.content.Context
import android.content.Intent
import com.highcapable.yukihookapi.hook.factory.method
import com.highcapable.yukihookapi.hook.factory.toClass
import com.highcapable.yukihookapi.hook.param.PackageParam

/**
 * Record apps launched from search for history.
 * Credits: zhangbaoshengrio
 */
object LaunchRecorderHook {

    private const val LAUNCHER_CLASS = "com.android.launcher.Launcher"

    fun hook(param: PackageParam) = with(param) {
        runCatching {
            LAUNCHER_CLASS.toClass()
                .method {
                    name = "startActivitySafely"
                    paramCount = 3
                }
                .hook {
                    before {
                        if (!SearchHistoryManager.isWithinSearchWindow()) return@before
                        val intent = args.getOrNull(1) as? Intent ?: return@before
                        val pkg = intent.component?.packageName ?: intent.`package` ?: return@before
                        val ctx = instance as? Context ?: return@before
                        SearchHistoryManager.record(ctx, pkg)
                    }
                }
        }
    }
}
