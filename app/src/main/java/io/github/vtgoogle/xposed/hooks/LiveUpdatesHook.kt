package io.github.vtgoogle.xposed.hooks

import android.app.AppOpsManager
import android.content.Intent
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import io.github.vtgoogle.config.HookConfig
import io.github.vtgoogle.config.VtConfig
import io.github.vtgoogle.xposed.HookRegistry
import io.github.vtgoogle.xposed.ReflectUtils

/**
 * Unlocks Android Live Updates (Promoted Ongoing Notifications) for all packages:
 * 1. Bypasses `VivoNotificationManagerServiceImpl.isInLiveupdateWhiteList`.
 * 2. Prevents `checkWhenPackageChanged` from forcing `OP_POST_PROMOTED_NOTIFICATIONS` (163)
 *    to `MODE_IGNORED` (1) whenever a new app is installed.
 */
object LiveUpdatesHook {

    private const val MODE_IGNORED = 1
    private val blockInstallDisable = ThreadLocal<Boolean>()

    fun install(classLoader: ClassLoader, config: HookConfig) {
        var whitelistOk = false
        var installGuardOk = false

        runCatching {
            val vivoNmsClass = XposedHelpers.findClass(
                "com.android.server.notification.VivoNotificationManagerServiceImpl",
                classLoader
            )

            XposedHelpers.findAndHookMethod(
                vivoNmsClass,
                "isInLiveupdateWhiteList",
                String::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (config.isUnlockLiveUpdatesEnabled()) {
                            param.result = true
                        }
                    }
                }
            )
            whitelistOk = true
            ReflectUtils.log("Hooked VivoNotificationManagerServiceImpl.isInLiveupdateWhiteList")

            runCatching {
                XposedHelpers.findAndHookMethod(
                    vivoNmsClass,
                    "checkWhenPackageChanged",
                    Intent::class.java,
                    Int::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            if (!config.isUnlockLiveUpdatesEnabled()) return
                            val intent = param.args[0] as? Intent ?: return
                            if (Intent.ACTION_PACKAGE_ADDED == intent.action) {
                                blockInstallDisable.set(true)
                            }
                        }

                        override fun afterHookedMethod(param: MethodHookParam) {
                            blockInstallDisable.remove()
                        }
                    }
                )

                XposedHelpers.findAndHookMethod(
                    AppOpsManager::class.java,
                    "setUidMode",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            if (blockInstallDisable.get() == true &&
                                param.args[0] == VtConfig.OP_POST_PROMOTED_NOTIFICATIONS &&
                                param.args[2] == MODE_IGNORED
                            ) {
                                param.result = null
                                ReflectUtils.log(
                                    "Bypassed install-time OP_POST_PROMOTED_NOTIFICATIONS disable for uid=${param.args[1]}"
                                )
                            }
                        }
                    }
                )

                installGuardOk = true
                ReflectUtils.log("Hooked install-time Live Updates AppOps guard")
            }.onFailure {
                ReflectUtils.logError("Failed to hook install-time Live Updates guard", it)
            }
        }.onFailure {
            ReflectUtils.logError("Failed to hook VivoNotificationManagerServiceImpl", it)
        }

        HookRegistry.mark(VtConfig.HookIds.LIVE_UPDATES, whitelistOk)
        HookRegistry.mark(VtConfig.HookIds.LIVE_UPDATES_INSTALL_GUARD, installGuardOk)
    }
}
