package com.mikebcbc.oneplusswipe.hook

import com.highcapable.yukihookapi.YukiHookAPI
import com.highcapable.yukihookapi.annotation.xposed.InjectYukiHookWithXposed
import com.highcapable.yukihookapi.hook.factory.configs
import com.highcapable.yukihookapi.hook.factory.encase
import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.xposed.proxy.IYukiHookXposedInit
import com.mikebcbc.oneplusswipe.BuildConfig

@InjectYukiHookWithXposed
object HookEntry : IYukiHookXposedInit {

    private const val LAUNCHER_PACKAGE = "com.android.launcher"

    override fun onInit() = YukiHookAPI.configs {
        debugLog {
            tag = "OnePlusSwipe"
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

            SwipeDownToSearchHook.hook(this)
            EnterKeyLaunchHook.hook(this)
            SearchResultHook.hook(this)
            LaunchRecorderHook.hook(this)
        }
    }
}
