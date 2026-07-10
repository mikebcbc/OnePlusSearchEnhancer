package com.mikebcbc.oneplusswipe.hook

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.view.View
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.highcapable.yukihookapi.hook.factory.method
import com.highcapable.yukihookapi.hook.factory.toClass
import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.param.PackageParam

/**
 * Handles pull-down redirection.
 * Credits: zhangbaoshengrio (app drawer logic)
 * Author: mikebcbc (custom redirection)
 */
object SwipeDownToSearchHook {

    private const val PULL_DOWN_CONTROLLER =
        "com.android.launcher.touch.WorkspacePullDownDetectController"

    private const val FIRST_DELAY = 32L
    private const val RETRY_DELAY = 90L
    private const val MAX_ATTEMPTS = 3
    private const val BLUR_RADIUS = 900f
    private const val DIM_SCALE = 0.22f
    private const val BLUR_CLEAR_DELAY = 64L

    @Volatile
    private var hiddenGridView: View? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    fun hook(param: PackageParam) = with(param) {
        runCatching {
            PULL_DOWN_CONTROLLER.toClass()
                .method {
                    name = "startTargetApp"
                    paramCount = 1
                }
                .hook {
                    replaceAny {
                        val controller = instance
                        val launcher = args.getOrNull(0)
                        if (controller == null || launcher == null) return@replaceAny false

                        // Safe cast to Context to avoid crash if signature changes
                        val context = launcher as? Context ?: run {
                            YLog.error("Launcher object is not a Context, cannot proceed")
                            return@replaceAny false
                        }

                        val (redirectType, targetPackage) = getConfig(context)
                        
                        YLog.info("Pull-down gesture: type=$redirectType, package=$targetPackage")

                        if (redirectType == "custom" && targetPackage.isNotEmpty()) {
                            runCatching { invokeNoArg(controller, "pullCancel") }
                            val intent = context.packageManager.getLaunchIntentForPackage(targetPackage)
                            if (intent != null) {
                                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                                return@replaceAny true
                            }
                        }

                        // Default to drawer search
                        runCatching { invokeNoArg(controller, "pullCancel") }
                        if (goToAllApps(launcher)) {
                            enterSearchMode(launcher, attempt = 1)
                        }
                        true
                    }
                }
        }
    }

    private fun getConfig(context: Context): Pair<String, String> {
        return runCatching {
            val uri = Uri.parse("content://com.mikebcbc.oneplusswipe.config")
            val cursor = context.contentResolver.query(uri, null, null, null, null)
            var type = "drawer"
            var pkg = ""
            cursor?.use {
                while (it.moveToNext()) {
                    val key = it.getString(it.getColumnIndexOrThrow("key"))
                    val value = it.getString(it.getColumnIndexOrThrow("value"))
                    if (key == "redirect_type") type = value
                    if (key == "custom_package") pkg = value
                }
            }
            type to pkg
        }.getOrDefault("drawer" to "")
    }

    private fun goToAllApps(launcher: Any): Boolean = runCatching {
        val stateManager = invokeNoArg(launcher, "getStateManager") ?: error("null")
        val allAppsState = Class.forName("com.android.launcher3.LauncherState", true, launcher.javaClass.classLoader)
            .getField("ALL_APPS").get(null)
        
        val goToState = stateManager.javaClass.methods.first {
            it.name == "goToState" && it.parameterTypes.size == 2 && it.parameterTypes[1] == java.lang.Boolean.TYPE
        }
        goToState.isAccessible = true
        goToState.invoke(stateManager, allAppsState, false)

        runCatching {
            val appsView = invokeNoArg(launcher, "getAppsView")
            val searchUi = appsView?.let { invokeNoArg(it, "getSearchUiManager") }
            if (searchUi != null) invokeNoArg(searchUi, "onSearchBarClick")
        }
        
        setTransitionEffect(launcher, on = true)
        true
    }.getOrDefault(false)

    private fun enterSearchMode(launcher: Any, attempt: Int) {
        mainHandler.postDelayed({
            runCatching {
                val appsView = invokeNoArg(launcher, "getAppsView") ?: return@runCatching
                if (isInSearchMode(appsView)) {
                    invokeNoArg(appsView, "getSearchUiManager")?.let { injectHistoryNow(it) }
                    mainHandler.postDelayed({ setTransitionEffect(launcher, on = false) }, BLUR_CLEAR_DELAY)
                    return@runCatching
                }
                if (attempt > MAX_ATTEMPTS) {
                    setTransitionEffect(launcher, on = false)
                    return@runCatching
                }
                invokeNoArg(appsView, "getSearchUiManager")?.let { invokeNoArg(it, "onSearchBarClick") }
                enterSearchMode(launcher, attempt + 1)
            }
        }, if (attempt == 1) FIRST_DELAY else RETRY_DELAY)
    }

    private fun setTransitionEffect(launcher: Any, on: Boolean) {
        runCatching {
            val appsView = invokeNoArg(launcher, "getAppsView") as? View ?: return
            if (on) {
                val resId = appsView.context.resources.getIdentifier("b_level_apps_view_translate", "id", "com.android.launcher")
                if (resId != 0) {
                    val container = appsView.findViewById<View>(resId)
                    if (container != null) {
                        container.alpha = 0f
                        hiddenGridView = container
                    }
                }
            } else {
                hiddenGridView?.alpha = 1f
                hiddenGridView = null
            }
            
            appsView.setRenderEffect(if (on) {
                val blur = RenderEffect.createBlurEffect(BLUR_RADIUS, BLUR_RADIUS, Shader.TileMode.CLAMP)
                val dim = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
                    DIM_SCALE, 0f, 0f, 0f, 0f,
                    0f, DIM_SCALE, 0f, 0f, 0f,
                    0f, 0f, DIM_SCALE, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                ))))
                RenderEffect.createChainEffect(dim, blur)
            } else null)
        }
    }

    private fun isInSearchMode(appsView: Any): Boolean = runCatching {
        invokeNoArg(appsView, "hasEnterSearchMode") as? Boolean ?: false
    }.getOrDefault(false)

    private fun injectHistoryNow(searchUi: Any) {
        runCatching {
            val m = searchUi.javaClass.methods.firstOrNull { it.name == "onSearchResult" && it.parameterTypes.size == 2 } ?: return
            m.isAccessible = true
            m.invoke(searchUi, "", ArrayList<Any>())
        }
    }

    private fun invokeNoArg(target: Any, name: String): Any? {
        val m = target.javaClass.methods.first { it.name == name && it.parameterTypes.isEmpty() }
        m.isAccessible = true
        return m.invoke(target)
    }
}
