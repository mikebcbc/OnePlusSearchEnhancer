package com.rio.opluslauncher.hook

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
 * Feature 1: Home screen pull-down gesture -> Direct access to app drawer search or custom app.
 */
object SwipeDownToSearchHook {

    private const val PULL_DOWN_CONTROLLER =
        "com.android.launcher.touch.WorkspacePullDownDetectController"

    /** Delay and retry parameters for entering search mode (ms) */
    private const val FIRST_DELAY = 32L
    private const val RETRY_DELAY = 90L
    private const val MAX_ATTEMPTS = 3

    /** Blur intensity for transition effect */
    private const val BLUR_RADIUS = 900f

    /** Brightness scale for transition effect (0~1) */
    private const val DIM_SCALE = 0.22f

    /** Reference to the hidden grid view during transition */
    @Volatile
    private var hiddenGridView: View? = null

    /** Delay before clearing blur after entering search mode (ms) */
    private const val BLUR_CLEAR_DELAY = 64L

    private val mainHandler = Handler(Looper.getMainLooper())

    fun hook(param: PackageParam) = with(param) {
        runCatching {
            PULL_DOWN_CONTROLLER.toClass()
                .method {
                    name = "startTargetApp"
                    paramCount = 1 // Argument is com.android.launcher.Launcher
                }
                .hook {
                    replaceAny {
                        val controller = instance
                        val launcher = args.getOrNull(0)
                        if (controller == null || launcher == null) {
                            YLog.warn("startTargetApp missing instance/params, skipping redirection")
                            return@replaceAny false
                        }

                        val context = launcher as Context
                        val (redirectType, targetPackage) = getConfig(context)
                        
                        YLog.info("Pull-down gesture: type=$redirectType, package=$targetPackage")

                        if (redirectType == "custom") {
                            if (targetPackage.isNotEmpty()) {
                                YLog.info("Redirecting to custom app: $targetPackage")
                                runCatching { invokeNoArg(controller, "pullCancel") }
                                val intent = context.packageManager.getLaunchIntentForPackage(targetPackage)
                                if (intent != null) {
                                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    context.startActivity(intent)
                                } else {
                                    YLog.error("Cannot get launch Intent for package: $targetPackage")
                                }
                            } else {
                                YLog.warn("Custom package name not set")
                            }
                            // Always consume event if set to custom to prevent drawer opening
                            return@replaceAny true
                        }

                        YLog.info("Redirecting to drawer search")
                        // 1) Cancel the pull-down animation and overlay
                        runCatching { invokeNoArg(controller, "pullCancel") }
                            .onFailure { YLog.error("pullCancel failed: ${it.message}") }
                        // 2) Open drawer and apply transition effect
                        if (goToAllApps(launcher)) {
                            // 3) Enter search mode with retry logic
                            enterSearchMode(launcher, attempt = 1)
                        }
                        true // Gesture consumed
                    }
                }
            YLog.info("SwipeDownToSearchHook mounted: WorkspacePullDownDetectController.startTargetApp")
        }.onFailure {
            YLog.error("SwipeDownToSearchHook mount failed: ${it.message}")
        }
    }

    /**
     * Read configuration from the module's ConfigProvider.
     * returns Pair(redirectType, customPackage)
     */
    private fun getConfig(context: Context): Pair<String, String> {
        return runCatching {
            val uri = Uri.parse("content://com.rio.opluslauncher.config")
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
        }.onFailure {
            YLog.error("Failed to query ConfigProvider: ${it.message}")
        }.getOrDefault("drawer" to "")
    }

    /**
     * Switch to ALL_APPS state instantly and apply transition effect.
     */
    private fun goToAllApps(launcher: Any): Boolean = runCatching {
        val stateManager = invokeNoArg(launcher, "getStateManager")
            ?: error("getStateManager returned null")
        val allAppsState = Class
            .forName("com.android.launcher3.LauncherState", true, launcher.javaClass.classLoader)
            .getField("ALL_APPS")
            .get(null)
        
        val goToState = stateManager.javaClass.methods.first {
            it.name == "goToState" && it.parameterTypes.size == 2 &&
                it.parameterTypes[1] == java.lang.Boolean.TYPE
        }
        goToState.isAccessible = true
        goToState.invoke(stateManager, allAppsState, false)

        // Synchronous attempt to enter search mode
        runCatching {
            val appsViewForSync = invokeNoArg(launcher, "getAppsView")
            val searchUi = appsViewForSync?.let { invokeNoArg(it, "getSearchUiManager") }
            if (searchUi != null) invokeNoArg(searchUi, "onSearchBarClick")
        }
        
        setTransitionEffect(launcher, on = true)
        true
    }.onFailure { YLog.error("Failed to open drawer: ${it.message}") }.getOrDefault(false)

    /**
     * Enter search mode with verification and retry logic.
     */
    private fun enterSearchMode(launcher: Any, attempt: Int) {
        val delay = if (attempt == 1) FIRST_DELAY else RETRY_DELAY
        mainHandler.postDelayed({
            runCatching {
                val appsView = invokeNoArg(launcher, "getAppsView")
                    ?: error("getAppsView returned null")
                
                if (isInSearchMode(appsView)) {
                    invokeNoArg(appsView, "getSearchUiManager")?.let { injectHistoryNow(it) }
                    YLog.info("Entered drawer search mode (effective at round ${attempt - 1})")
                    mainHandler.postDelayed(
                        { setTransitionEffect(launcher, on = false) },
                        BLUR_CLEAR_DELAY
                    )
                    return@runCatching
                }
                
                if (attempt > MAX_ATTEMPTS) {
                    setTransitionEffect(launcher, on = false)
                    YLog.warn("Failed to enter search mode after $MAX_ATTEMPTS attempts, giving up")
                    return@runCatching
                }
                
                val searchUi = invokeNoArg(appsView, "getSearchUiManager")
                    ?: error("getSearchUiManager returned null")
                
                invokeNoArg(searchUi, "onSearchBarClick")
                enterSearchMode(launcher, attempt + 1)
            }.onFailure {
                YLog.error("Failed to enter search mode (attempt $attempt): ${it.message}")
                if (attempt <= MAX_ATTEMPTS) {
                    enterSearchMode(launcher, attempt + 1)
                } else {
                    setTransitionEffect(launcher, on = false)
                }
            }
        }, delay)
    }

    /**
     * Apply/Remove transition effect (blur and alpha).
     */
    private fun setTransitionEffect(launcher: Any, on: Boolean) {
        runCatching {
            val appsView = invokeNoArg(launcher, "getAppsView") as? View ?: return
            if (on) {
                val resId = appsView.context.resources.getIdentifier(
                    "b_level_apps_view_translate", "id", "com.android.launcher"
                )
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
            
            appsView.setRenderEffect(
                if (on) {
                    val blur = RenderEffect.createBlurEffect(
                        BLUR_RADIUS, BLUR_RADIUS, Shader.TileMode.CLAMP
                    )
                    val dim = RenderEffect.createColorFilterEffect(
                        ColorMatrixColorFilter(
                            ColorMatrix(
                                floatArrayOf(
                                    DIM_SCALE, 0f, 0f, 0f, 0f,
                                    0f, DIM_SCALE, 0f, 0f, 0f,
                                    0f, 0f, DIM_SCALE, 0f, 0f,
                                    0f, 0f, 0f, 1f, 0f
                                )
                            )
                        )
                    )
                    RenderEffect.createChainEffect(dim, blur)
                } else {
                    null
                }
            )
        }.onFailure { YLog.error("Failed to set transition effect (on=$on): ${it.message}") }
    }

    private fun isInSearchMode(appsView: Any): Boolean = runCatching {
        invokeNoArg(appsView, "hasEnterSearchMode") as? Boolean ?: false
    }.getOrDefault(false)

    private fun injectHistoryNow(searchUi: Any) {
        runCatching {
            val m = searchUi.javaClass.methods.firstOrNull {
                it.name == "onSearchResult" && it.parameterTypes.size == 2
            } ?: return
            m.isAccessible = true
            m.invoke(searchUi, "", ArrayList<Any>())
        }.onFailure { YLog.error("Failed to inject search history synchronously: ${it.message}") }
    }

    private fun invokeNoArg(target: Any, name: String): Any? {
        val m = target.javaClass.methods.first {
            it.name == name && it.parameterTypes.isEmpty()
        }
        m.isAccessible = true
        return m.invoke(target)
    }
}
