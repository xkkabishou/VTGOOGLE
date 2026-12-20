package io.github.xkkabishou.vtgoogle.xposed

import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import io.github.xkkabishou.vtgoogle.BuildConfig
import io.github.xkkabishou.vtgoogle.config.FcmRoutePolicy
import io.github.xkkabishou.vtgoogle.config.HookConfig
import io.github.xkkabishou.vtgoogle.config.VtConfig
import io.github.xkkabishou.vtgoogle.dex.UpSlideSignatureResolver
import io.github.xkkabishou.vtgoogle.xposed.hooks.AbeNotificationHook
import io.github.xkkabishou.vtgoogle.xposed.hooks.AndroidAutoHook
import io.github.xkkabishou.vtgoogle.xposed.hooks.ContextualSearchHook
import io.github.xkkabishou.vtgoogle.xposed.hooks.FcmPushHook
import io.github.xkkabishou.vtgoogle.xposed.hooks.FcmRouteHook
import io.github.xkkabishou.vtgoogle.xposed.hooks.LiveUpdatesHook
import io.github.xkkabishou.vtgoogle.xposed.hooks.PowerWriteHook
import io.github.xkkabishou.vtgoogle.xposed.hooks.PowerKeyHook
import io.github.xkkabishou.vtgoogle.xposed.hooks.SecImeHook
import io.github.xkkabishou.vtgoogle.xposed.hooks.SystemFeatureHook
import io.github.xkkabishou.vtgoogle.xposed.hooks.SystemUiLiveUpdatesHook
import io.github.xkkabishou.vtgoogle.xposed.hooks.UpSlideHook
import java.io.File

/** 由 assets/xposed_init 声明的模块加载入口。 */
class VtGoogleEntry : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        when (lpparam.packageName) {
            FcmRoutePolicy.GMS -> {
                if (FcmRoutePolicy.isTargetProcess(lpparam.processName, android.os.Process.myUid())) {
                    FcmRouteHook.install(lpparam.classLoader, HookConfig())
                }
            }
            VtConfig.MODULE_PACKAGE -> hookSelf(lpparam.classLoader)
            VtConfig.ANDROID_PACKAGE -> {
                ReflectUtils.log("Loaded into system_server (android)")
                val config = HookConfig()
                val cl = lpparam.classLoader
                SystemFeatureHook.install(cl, config)
                PowerWriteHook.install(cl, config)
                PowerKeyHook.install(cl, config)
                SecImeHook.install(cl, config)
                ContextualSearchHook.install(cl, config)
                FcmPushHook.install(cl, config)
                LiveUpdatesHook.install(cl, config)
                AndroidAutoHook.install(cl, config)
            }
            VtConfig.UPSLIDE_PACKAGE -> {
                ReflectUtils.log("Loaded into ${VtConfig.UPSLIDE_PACKAGE}")
                val config = HookConfig()
                val apkPath = lpparam.appInfo?.sourceDir
                if (apkPath.isNullOrEmpty()) {
                    ReflectUtils.log("UpSlide sourceDir is empty; skipping UpSlide hooks")
                    return
                }
                val cacheFile = lpparam.appInfo?.dataDir?.let { dir ->
                    File(dir, "cache/vtgoogle_upslide_sigs.properties")
                }
                val signatures = runCatching {
                    UpSlideSignatureResolver.resolveWithCache(apkPath, cacheFile)
                }.onFailure {
                    ReflectUtils.logError("Failed to resolve UpSlide signatures", it)
                }.getOrNull() ?: return

                ReflectUtils.log(
                    "UpSlide resolved ${signatures.matchedCount}/${signatures.totalCount} symbols " +
                        "(cached=${signatures.fromCache}, ${signatures.resolveTimeMs}ms)"
                )
                UpSlideHook.install(lpparam.classLoader, config, signatures)
            }
            VtConfig.SYSTEMUI_PACKAGE -> {
                ReflectUtils.log("Loaded into ${VtConfig.SYSTEMUI_PACKAGE}")
                val config = HookConfig()
                SystemUiLiveUpdatesHook.install(lpparam.classLoader, config)
                AbeNotificationHook.install(lpparam.classLoader, config)
            }
            VtConfig.SYSTEMUI_PLUGIN_PACKAGE -> {
                ReflectUtils.log("Loaded into ${lpparam.processName}")
                SystemUiLiveUpdatesHook.installInPluginProcess(lpparam.classLoader, HookConfig())
            }
        }
    }

    private fun hookSelf(classLoader: ClassLoader) {
        runCatching {
            val statusClass = XposedHelpers.findClass(ModuleStatus::class.java.name, classLoader)
            XposedHelpers.findAndHookMethod(statusClass, "isModuleActive", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    param.result = true
                }
            })
            XposedHelpers.findAndHookMethod(statusClass, "getActiveVersion", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    param.result = BuildConfig.VERSION_NAME
                }
            })
        }.onFailure {
            ReflectUtils.logError("Failed self-hook", it)
        }
    }
}
