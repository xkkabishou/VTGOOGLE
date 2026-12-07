package io.github.vtgoogle.xposed.hooks

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import io.github.vtgoogle.config.HookConfig
import io.github.vtgoogle.config.VtConfig
import io.github.vtgoogle.dex.UpSlideSignatures
import io.github.vtgoogle.xposed.ReflectUtils

/**
 * Hooks `com.vivo.upslide` using dynamically resolved obfuscated symbols from
 * [UpSlideSignatures], redirecting bottom nav-bar long-press to Google Circle to Search / Gemini.
 */
object UpSlideHook {

    private const val CONTEXTUAL_SEARCH_ENTRYPOINT_NAV_HANDLE = 1
    private const val ASSIST_INVOCATION_TYPE_NAV_BAR_LONG_PRESS = 5
    private const val DEBOUNCE_MS = 500L

    @Volatile
    private var lastAssistLaunchUptimeMs = 0L

    fun install(classLoader: ClassLoader, config: HookConfig, sigs: UpSlideSignatures) {
        if (!sigs.isCoreReady) {
            ReflectUtils.log("UpSlide core signatures incomplete; skipping UpSlide hooks")
            return
        }

        val copilotProcessClass = XposedHelpers.findClass(sigs.copilotEventProcessClass!!, classLoader)
        val sideSlideProcessClass = sigs.sideSlideProcessClass?.let {
            XposedHelpers.findClassIfExists(it, classLoader)
        }

        runCatching {
            val longClickRunnableClass = XposedHelpers.findClass(sigs.longClickRunnableClass!!, classLoader)
            XposedHelpers.findAndHookMethod(longClickRunnableClass, "run", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!config.isNavBarCircleSearchEnabled()) return

                    param.result = null

                    val copilotProcess = ReflectUtils.findFieldByType(param.thisObject, copilotProcessClass)
                        ?: ReflectUtils.findStaticFieldByType(copilotProcessClass, copilotProcessClass)
                    if (copilotProcess == null) {
                        ReflectUtils.log("Unable to locate CopilotEventProcess instance")
                        return
                    }

                    if (sideSlideProcessClass != null) {
                        val sideSlide = ReflectUtils.findFieldByType(copilotProcess, sideSlideProcessClass)
                        if (sideSlide != null) {
                            sigs.sideSlideTrueMethod?.let {
                                ReflectUtils.callMethodQuietly(sideSlide, it, true)
                            }
                            sigs.sideSlideFalseMethod?.let {
                                ReflectUtils.callMethodQuietly(sideSlide, it, false)
                            }
                        }
                    }

                    val context = ReflectUtils.findFieldByType(copilotProcess, Context::class.java) as? Context
                    if (context == null) {
                        ReflectUtils.log("Unable to locate Context on CopilotEventProcess")
                        return
                    }

                    cancelLauncherRecentAnimation(context, classLoader, sigs)
                    sigs.setInCopilotProcessMethod?.let {
                        ReflectUtils.callMethodQuietly(copilotProcess, it, false, "VTGOOGLE")
                    }
                    performClickVibration(context)

                    val delayMs = config.getNavBarSettleDelayMs()
                    Handler(Looper.getMainLooper()).postDelayed(
                        { launchCircleToSearchOrGemini(context, classLoader) },
                        delayMs
                    )
                }
            })
        }.onFailure {
            ReflectUtils.logError("Failed to hook UpSlide long-click runnable", it)
        }

        sigs.fallbackRunnableClass?.let { fallbackName ->
            runCatching {
                val fallbackClass = XposedHelpers.findClassIfExists(fallbackName, classLoader) ?: return@runCatching
                XposedHelpers.findAndHookMethod(fallbackClass, "run", object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (config.isNavBarCircleSearchEnabled()) {
                            param.result = null
                        }
                    }
                })
            }.onFailure {
                ReflectUtils.logError("Failed to hook UpSlide fallback runnable", it)
            }
        }

        if (sigs.statusManagerClass != null && sigs.isTriggerCopilotSwitchOnMethod != null) {
            runCatching {
                val statusMgrClass = XposedHelpers.findClassIfExists(sigs.statusManagerClass, classLoader)
                    ?: return@runCatching
                XposedHelpers.findAndHookMethod(
                    statusMgrClass,
                    sigs.isTriggerCopilotSwitchOnMethod,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            if (config.isNavBarCircleSearchEnabled()) {
                                param.result = true
                            }
                        }
                    }
                )
            }.onFailure {
                ReflectUtils.logError("Failed to hook UpSlide CopilotTriggerStatusManager", it)
            }
        }

        if (sigs.circleSearchUtilsClass != null && sigs.isCircleSearchEnabledMethod != null) {
            runCatching {
                val circleUtilsClass = XposedHelpers.findClassIfExists(sigs.circleSearchUtilsClass, classLoader)
                    ?: return@runCatching
                XposedHelpers.findAndHookMethod(
                    circleUtilsClass,
                    sigs.isCircleSearchEnabledMethod,
                    Context::class.java,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            if (!config.isNavBarCircleSearchEnabled()) return
                            val ctx = param.args[0] as? Context ?: return
                            if (canResolveContextualSearch(ctx)) {
                                param.result = true
                            }
                        }
                    }
                )
            }.onFailure {
                ReflectUtils.logError("Failed to hook UpSlide CircleSearchUtils", it)
            }
        }

        ReflectUtils.log("Installed dynamic UpSlide hooks")
    }

    private fun cancelLauncherRecentAnimation(
        context: Context,
        classLoader: ClassLoader,
        sigs: UpSlideSignatures
    ) {
        val helperName = sigs.launcherHelperClass ?: return
        val getInstance = sigs.launcherGetInstanceMethod ?: return
        runCatching {
            val helperClass = XposedHelpers.findClass(helperName, classLoader)
            val helper = XposedHelpers.callStaticMethod(helperClass, getInstance, context) ?: return
            sigs.cancelRecentAnimationMethod?.let {
                ReflectUtils.callMethodQuietly(helper, it)
            }
            sigs.onSideSlipStatusChangedMethod?.let {
                ReflectUtils.callMethodQuietly(helper, it, false)
            }
        }.onFailure {
            ReflectUtils.logError("Failed to cancel Launcher recents animation", it)
        }
    }

    private fun canResolveContextualSearch(context: Context): Boolean {
        return runCatching {
            val intent = Intent(VtConfig.CONTEXTUAL_SEARCH_ACTION)
                .setPackage(VtConfig.CONTEXTUAL_SEARCH_PACKAGE)
            context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL).isNotEmpty()
        }.getOrDefault(false)
    }

    private fun launchCircleToSearchOrGemini(context: Context, classLoader: ClassLoader) {
        runCatching {
            val now = SystemClock.uptimeMillis()
            if (now - lastAssistLaunchUptimeMs < DEBOUNCE_MS) {
                return
            }
            lastAssistLaunchUptimeMs = now

            val launchedContextual = runCatching {
                val smClass = XposedHelpers.findClass("android.os.ServiceManager", classLoader)
                val binder = XposedHelpers.callStaticMethod(
                    smClass,
                    "getService",
                    "contextual_search"
                ) as? IBinder ?: return@runCatching false
                val stubClass = XposedHelpers.findClass(
                    "android.app.contextualsearch.IContextualSearchManager\$Stub",
                    classLoader
                )
                val manager = XposedHelpers.callStaticMethod(stubClass, "asInterface", binder)
                    ?: return@runCatching false
                XposedHelpers.callMethod(
                    manager,
                    "startContextualSearch",
                    CONTEXTUAL_SEARCH_ENTRYPOINT_NAV_HANDLE,
                    null
                )
                true
            }.getOrDefault(false)

            if (launchedContextual) {
                ReflectUtils.log("Launched native Circle to Search via IContextualSearchManager")
                return
            }

            val searchManager = context.getSystemService(SearchManager::class.java) ?: return
            val args = Bundle().apply {
                putLong("invocation_time_ms", SystemClock.elapsedRealtime())
                putInt("omni.entry_point", CONTEXTUAL_SEARCH_ENTRYPOINT_NAV_HANDLE)
                putInt("invocation_type", ASSIST_INVOCATION_TYPE_NAV_BAR_LONG_PRESS)
            }
            XposedHelpers.callMethod(searchManager, "launchAssist", args)
            ReflectUtils.log("Launched Google Assistant/Omnient via SearchManager.launchAssist")
        }.onFailure {
            ReflectUtils.logError("Unexpected error launching Circle to Search / Gemini", it)
        }
    }

    private fun performClickVibration(context: Context) {
        runCatching {
            val vibrator = context.getSystemService(Vibrator::class.java)
            if (vibrator != null && vibrator.hasVibrator()) {
                vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
            }
        }
    }
}
