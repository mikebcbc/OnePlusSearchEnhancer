package com.rio.opluslauncher.hook

import android.view.KeyEvent
import android.widget.TextView
import com.highcapable.yukihookapi.hook.factory.method
import com.highcapable.yukihookapi.hook.factory.toClass
import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.param.PackageParam

/**
 * Feature 2: Enter key on drawer search bar -> Launch the first (top) result.
 *
 * Background: AllAppsSearchBarController.onEditorAction normally handles this,
 * but OnePlus replaces the listener with their own (anonymous class $2) which 
 * only hides the keyboard. This hook restores the launch logic.
 */
object EnterKeyLaunchHook {

    /** ⚠️ Version sensitive: Anonymous class index $2 needs verification after launcher updates */
    private const val EDITOR_ACTION_LISTENER =
        "com.android.launcher3.allapps.search.OplusAllAppsSearchBarController\$2"

    fun hook(param: PackageParam) = with(param) {
        runCatching {
            EDITOR_ACTION_LISTENER.toClass()
                .method {
                    name = "onEditorAction"
                    paramCount = 3 // (TextView, int, KeyEvent)
                }
                .hook {
                    before {
                        val textView = args.getOrNull(0) as? TextView ?: return@before
                        val actionId = args.getOrNull(1) as? Int ?: return@before
                        val keyEvent = args.getOrNull(2) as? KeyEvent

                        // Trigger conditions:
                        // 1. IME Search/Go action
                        // 2. Hardware/Third-party keyboard ENTER key (ACTION_DOWN)
                        val isImeAction = actionId == 2 || actionId == 3
                        val isHardwareEnter = keyEvent != null &&
                            keyEvent.keyCode == KeyEvent.KEYCODE_ENTER &&
                            keyEvent.action == KeyEvent.ACTION_DOWN
                        
                        if (!isImeAction && !isHardwareEnter) return@before
                        if (textView.text.isNullOrEmpty()) return@before

                        if (launchFirstResult(instance ?: return@before)) {
                            YLog.info("Launched first search result (actionId=$actionId, hwEnter=$isHardwareEnter)")
                            result = true // Consume event
                        } else {
                            YLog.warn("No launchable top result found, falling back to default behavior")
                        }
                    }
                }
            YLog.info("EnterKeyLaunchHook mounted: OplusAllAppsSearchBarController\$2.onEditorAction")
        }.onFailure {
            YLog.error("EnterKeyLaunchHook mount failed: ${it.message}")
        }
    }

    /**
     * Launch the first result from the drawer search.
     */
    private fun launchFirstResult(listener: Any): Boolean = runCatching {
        val controller = readField(listener, "this\$0")
            ?: error("Could not get outer controller (this\$0)")
        val launcher = readField(controller, "mLauncher")
            ?: error("Could not get mLauncher")
        val appsView = invokeNoArg(launcher, "getAppsView")
            ?: error("getAppsView returned null")

        // ---- Strategy A: Native launchHighlightedItem ----
        val methodA = runCatching {
            val provider = invokeNoArg(appsView, "getMainAdapterProvider")
                ?: return@runCatching false
            invokeNoArg(provider, "launchHighlightedItem") as? Boolean ?: false
        }.onFailure { YLog.warn("Strategy A failed: ${it.message}") }.getOrDefault(false)
        if (methodA) return@runCatching true

        // ---- Strategy B: Direct startActivitySafely from data ----
        val searchHolder = invokeNoArg(appsView, "getSearchAdapterHolder")
            ?: error("getSearchAdapterHolder returned null")
        val appsList = invokeNoArg(searchHolder, "getAppsListInHolder")
            ?: error("getAppsListInHolder returned null")
        val adapterItems = invokeNoArg(appsList, "getAdapterItems") as? List<*>
            ?: error("getAdapterItems returned null")

        val firstAppItem = adapterItems.firstOrNull { item ->
            item != null && runCatching { readField(item, "itemInfo") }.getOrNull() != null
        } ?: error("No launchable App item in search results")

        val itemInfo = readField(firstAppItem!!, "itemInfo")!!
        val intent = invokeNoArg(itemInfo, "getIntent")
            ?: error("itemInfo.getIntent() returned null")

        val m = launcher.javaClass.methods.first {
            it.name == "startActivitySafely" && it.parameterTypes.size == 3
        }
        m.isAccessible = true
        val ok = m.invoke(launcher, null, intent, itemInfo) as? Boolean ?: false
        if (!ok) error("startActivitySafely returned false")
        true
    }.onFailure { YLog.error("Failed to launch first result: ${it.message}") }.getOrDefault(false)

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
