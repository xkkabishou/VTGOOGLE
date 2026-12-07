package io.github.vtgoogle.xposed.hooks

import android.os.Binder
import android.os.Process
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import io.github.vtgoogle.config.HookConfig
import io.github.vtgoogle.config.VtConfig
import io.github.vtgoogle.xposed.HookRegistry
import io.github.vtgoogle.xposed.ReflectUtils

/**
 * Restores the Circle to Search target package and permits UID 1000 (`com.vivo.upslide`)
 * to invoke `ContextualSearchManagerService`.
 */
object ContextualSearchHook {

    fun install(classLoader: ClassLoader, config: HookConfig) {
        runCatching {
            val csClass = XposedHelpers.findClass(
                "com.android.server.contextualsearch.ContextualSearchManagerService",
                classLoader
            )
            XposedHelpers.findAndHookMethod(
                csClass,
                "getContextualSearchPackageName",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (!config.isNavBarCircleSearchEnabled()) return
                        val result = param.result as? String
                        if (result.isNullOrEmpty()) {
                            param.result = VtConfig.CONTEXTUAL_SEARCH_PACKAGE
                        }
                    }
                }
            )
            XposedHelpers.findAndHookMethod(
                csClass,
                "enforcePermission",
                String::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (config.isNavBarCircleSearchEnabled() &&
                            Binder.getCallingUid() == Process.SYSTEM_UID
                        ) {
                            param.result = null
                        }
                    }
                }
            )
            HookRegistry.mark(VtConfig.HookIds.CONTEXTUAL_SEARCH, true)
            ReflectUtils.log("Hooked ContextualSearchManagerService")
        }.onFailure {
            HookRegistry.mark(VtConfig.HookIds.CONTEXTUAL_SEARCH, false)
            ReflectUtils.logError("Failed to hook ContextualSearchManagerService", it)
        }
    }
}
