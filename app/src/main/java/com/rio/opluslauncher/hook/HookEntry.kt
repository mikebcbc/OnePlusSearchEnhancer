package com.rio.opluslauncher.hook

import com.highcapable.yukihookapi.YukiHookAPI
import com.highcapable.yukihookapi.annotation.xposed.InjectYukiHookWithXposed
import com.highcapable.yukihookapi.hook.factory.configs
import com.highcapable.yukihookapi.hook.factory.encase
import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.xposed.proxy.IYukiHookXposedInit
import com.rio.opluslauncher.BuildConfig

/**
 * Xposed Entry point for the module.
 */
@InjectYukiHookWithXposed
object HookEntry : IYukiHookXposedInit {

    /** Target launcher package name */
    private const val LAUNCHER_PACKAGE = "com.android.launcher"

    override fun onInit() = YukiHookAPI.configs {
        debugLog {
            tag = "OPlusLauncherMod"
            isEnable = BuildConfig.DEBUG
        }
        isDebug = BuildConfig.DEBUG
    }

    override fun onHook() = YukiHookAPI.encase {
        loadApp(name = LAUNCHER_PACKAGE) {
            onAppLifecycle {
                onCreate {
                    YLog.info("Module injected into launcher process: $packageName")
                }
            }

            // Feature 1: Home screen pull-down -> Redirect
            SwipeDownToSearchHook.hook(this)

            // Feature 2: Search bar Enter key -> Launch top result
            EnterKeyLaunchHook.hook(this)

            // Features 3 + 4 + 5: Search results (Layout / Fuzzy / History)
            SearchResultHook.hook(this)

            // Feature 5 (Recording part): Hook startActivitySafely
            LaunchRecorderHook.hook(this)
        }
    }
}
