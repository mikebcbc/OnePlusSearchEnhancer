package com.mikebcbc.oneplusswipe.hook

import android.view.KeyEvent
import android.widget.TextView
import com.highcapable.yukihookapi.hook.factory.method
import com.highcapable.yukihookapi.hook.factory.toClass
import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.param.PackageParam

/**
 * Restore launch logic for Enter key in search bar.
 * Credits: zhangbaoshengrio
 */
object EnterKeyLaunchHook {

    private const val EDITOR_ACTION_LISTENER =
        "com.android.launcher3.allapps.search.OplusAllAppsSearchBarController\$2"

    fun hook(param: PackageParam) = with(param) {
        runCatching {
            EDITOR_ACTION_LISTENER.toClass()
                .method {
                    name = "onEditorAction"
                    paramCount = 3
                }
                .hook {
                    before {
                        val textView = args.getOrNull(0) as? TextView ?: return@before
                        val actionId = args.getOrNull(1) as? Int ?: return@before
                        val keyEvent = args.getOrNull(2) as? KeyEvent

                        val isImeAction = actionId == 2 || actionId == 3
                        val isHardwareEnter = keyEvent != null &&
                            keyEvent.keyCode == KeyEvent.KEYCODE_ENTER &&
                            keyEvent.action == KeyEvent.ACTION_DOWN
                        
                        if (!isImeAction && !isHardwareEnter) return@before
                        if (textView.text.isNullOrEmpty()) return@before

                        if (launchFirstResult(instance ?: return@before)) {
                            result = true
                        }
                    }
                }
        }
    }

    private fun launchFirstResult(listener: Any): Boolean = runCatching {
        val controller = readField(listener, "this\$0") ?: return false
        val launcher = readField(controller, "mLauncher") ?: return false
        val appsView = invokeNoArg(launcher, "getAppsView") ?: return false

        val provider = invokeNoArg(appsView, "getMainAdapterProvider")
        if (provider != null && invokeNoArg(provider, "launchHighlightedItem") == true) return true

        val searchHolder = invokeNoArg(appsView, "getSearchAdapterHolder") ?: return false
        val appsList = invokeNoArg(searchHolder, "getAppsListInHolder") ?: return false
        val adapterItems = invokeNoArg(appsList, "getAdapterItems") as? List<*> ?: return false

        val firstAppItem = adapterItems.firstOrNull { it != null && runCatching { readField(it, "itemInfo") }.getOrNull() != null } ?: return false
        val itemInfo = readField(firstAppItem, "itemInfo") ?: return false
        val intent = invokeNoArg(itemInfo, "getIntent") ?: return false

        val m = launcher.javaClass.methods.first { it.name == "startActivitySafely" && it.parameterTypes.size == 3 }
        m.isAccessible = true
        m.invoke(launcher, null, intent, itemInfo) as? Boolean ?: false
    }.getOrDefault(false)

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
