package io.github.vtgoogle.xposed.hooks

import android.content.pm.FeatureInfo
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import io.github.vtgoogle.config.HookConfig
import io.github.vtgoogle.config.VtConfig
import io.github.vtgoogle.xposed.HookRegistry
import io.github.vtgoogle.xposed.ReflectUtils

/**
 * Restores Google system features at runtime without modifying /product overlays,
 * and exposes `system_server` hook health via `PackageManager.hasSystemFeature`.
 */
object SystemFeatureHook {

    fun install(classLoader: ClassLoader, config: HookConfig) {
        var sysConfigHooked = false
        var pmsHooked = false

        runCatching {
            val sysConfigClass = XposedHelpers.findClass("com.android.server.SystemConfig", classLoader)

            XposedHelpers.findAndHookMethod(sysConfigClass, "readAllPermissions", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (config.isFeatureRestoreEnabled()) {
                        patchSystemFeatureMap(
                            ReflectUtils.getObjectFieldQuietly(param.thisObject, "mAvailableFeatures")
                        )
                    }
                }
            })

            XposedHelpers.findAndHookMethod(sysConfigClass, "getAvailableFeatures", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (config.isFeatureRestoreEnabled()) {
                        patchSystemFeatureMap(param.result)
                    }
                }
            })

            sysConfigHooked = true
            ReflectUtils.log("Hooked SystemConfig feature map")
        }.onFailure {
            ReflectUtils.logError("Failed to hook SystemConfig", it)
        }

        runCatching {
            val pmsClass = XposedHelpers.findClass(
                "com.android.server.pm.PackageManagerService",
                classLoader
            )

            XposedHelpers.findAndHookMethod(
                pmsClass,
                "hasSystemFeature",
                String::class.java,
                Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val name = param.args[0] as? String ?: return
                        if (name.startsWith(VtConfig.HOOK_STATUS_FEATURE_PREFIX)) {
                            val hookId = name.removePrefix(VtConfig.HOOK_STATUS_FEATURE_PREFIX)
                            param.result = HookRegistry.isHooked(hookId)
                            return
                        }
                        if (!config.isFeatureRestoreEnabled()) return

                        when (name) {
                            VtConfig.FEATURE_CN_GOOGLE -> param.result = false
                            VtConfig.FEATURE_GOOGLE_EXPERIENCE,
                            VtConfig.FEATURE_CONTEXTUAL_SEARCH -> param.result = true
                        }
                    }
                }
            )

            pmsHooked = true
            ReflectUtils.log("Hooked PackageManagerService.hasSystemFeature")
        }.onFailure {
            ReflectUtils.logError("Failed to hook PackageManagerService.hasSystemFeature", it)
        }

        HookRegistry.mark(VtConfig.HookIds.SYSTEM_FEATURES, sysConfigHooked && pmsHooked)
    }

    @Suppress("UNCHECKED_CAST")
    private fun patchSystemFeatureMap(mapObj: Any?) {
        val rawMap = mapObj as? MutableMap<String, FeatureInfo> ?: return
        runCatching {
            synchronized(rawMap) {
                var changed = false
                if (rawMap.remove(VtConfig.FEATURE_CN_GOOGLE) != null) {
                    changed = true
                }
                if (!rawMap.containsKey(VtConfig.FEATURE_GOOGLE_EXPERIENCE)) {
                    rawMap[VtConfig.FEATURE_GOOGLE_EXPERIENCE] = FeatureInfo().apply {
                        name = VtConfig.FEATURE_GOOGLE_EXPERIENCE
                        version = 0
                    }
                    changed = true
                }
                if (!rawMap.containsKey(VtConfig.FEATURE_CONTEXTUAL_SEARCH)) {
                    rawMap[VtConfig.FEATURE_CONTEXTUAL_SEARCH] = FeatureInfo().apply {
                        name = VtConfig.FEATURE_CONTEXTUAL_SEARCH
                        version = 0
                    }
                    changed = true
                }
                if (changed) {
                    ReflectUtils.log("Patched SystemConfig features (removed cn.google.services, added GOOGLE_EXPERIENCE + CONTEXTUAL_SEARCH)")
                }
            }
        }.onFailure {
            ReflectUtils.logError("Failed to patch SystemConfig feature map", it)
        }
    }
}
