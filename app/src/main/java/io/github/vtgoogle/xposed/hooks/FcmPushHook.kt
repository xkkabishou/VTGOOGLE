package io.github.vtgoogle.xposed.hooks

import android.content.Intent
import android.content.pm.ComponentInfo
import android.content.pm.ResolveInfo
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import io.github.vtgoogle.config.HookConfig
import io.github.vtgoogle.config.VtConfig
import io.github.vtgoogle.xposed.HookRegistry
import io.github.vtgoogle.xposed.ReflectUtils

/**
 * Unlocks native FCM push delivery on OriginOS by exempting C2DM/FCM broadcasts,
 * preventing GMS freezing, allowing frozen app wakeup on FCM receipt, and permitting
 * cold process bringup for GMS push intents.
 */
object FcmPushHook {

    private const val ACTION_C2DM_RECEIVE = "com.google.android.c2dm.intent.RECEIVE"
    private const val ACTION_FCM_MESSAGING_EVENT = "com.google.firebase.MESSAGING_EVENT"

    fun install(classLoader: ClassLoader, config: HookConfig) {
        var bqmOk = false
        var freezeGmsOk = false
        var unfrozenListOk = false
        var bringupOk = false

        runCatching {
            val bqmClass = XposedHelpers.findClass(
                "com.android.server.am.VivoBroadcastQueueModernImpl",
                classLoader
            )
            val brClass = XposedHelpers.findClass("com.android.server.am.BroadcastRecord", classLoader)

            XposedHelpers.findAndHookMethod(
                bqmClass,
                "filterBroadcastIfNeed",
                brClass,
                ResolveInfo::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (!config.isUnlockFcmEnabled()) return
                        val intent = ReflectUtils.getObjectFieldQuietly(param.args[0], "intent") as? Intent
                        val action = intent?.action ?: return
                        if (ACTION_C2DM_RECEIVE == action) {
                            val callerPkg = ReflectUtils.getObjectFieldQuietly(
                                param.args[0],
                                "callerPackage"
                            ) as? String
                            if (VtConfig.GMS_PACKAGE == callerPkg || callerPkg == null) {
                                val phonelock = ReflectUtils.getSystemProperty(
                                    classLoader,
                                    "persist.vivo.custom.phonelock",
                                    ""
                                )
                                if (phonelock != "1") {
                                    param.result = false
                                }
                            }
                        } else if (ACTION_FCM_MESSAGING_EVENT == action) {
                            param.result = false
                        }
                    }
                }
            )
            bqmOk = true
            ReflectUtils.log("Hooked VivoBroadcastQueueModernImpl.filterBroadcastIfNeed")
        }.onFailure {
            ReflectUtils.logError("Failed to hook VivoBroadcastQueueModernImpl.filterBroadcastIfNeed", it)
        }

        runCatching {
            val frozenConfigClass = XposedHelpers.findClass(
                "com.android.server.am.frozen.FrozenConfig",
                classLoader
            )

            XposedHelpers.findAndHookMethod(
                frozenConfigClass,
                "isFreezeGmsEnabled",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (config.isUnlockFcmEnabled()) {
                            param.result = false
                        }
                    }
                }
            )
            freezeGmsOk = true
            ReflectUtils.log("Hooked FrozenConfig.isFreezeGmsEnabled")
        }.onFailure {
            ReflectUtils.logError("Failed to hook FrozenConfig.isFreezeGmsEnabled", it)
        }

        runCatching {
            val frozenConfigClass = XposedHelpers.findClass(
                "com.android.server.am.frozen.FrozenConfig",
                classLoader
            )
            val prClass = XposedHelpers.findClass("com.android.server.am.ProcessRecord", classLoader)

            XposedHelpers.findAndHookMethod(
                frozenConfigClass,
                "isInUnfrozenInitiativeBroadcastList",
                String::class.java,
                String::class.java,
                String::class.java,
                prClass,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (!config.isUnlockFcmEnabled()) return
                        if (param.result == false && ACTION_C2DM_RECEIVE == param.args[2]) {
                            val targetPkg = param.args[1] as? String
                            val isVirus = ReflectUtils.callMethodQuietly(
                                param.thisObject,
                                "isVirusApp",
                                targetPkg
                            ) == true
                            if (!isVirus) {
                                param.result = true
                            }
                        }
                    }
                }
            )
            unfrozenListOk = true
            ReflectUtils.log("Hooked FrozenConfig.isInUnfrozenInitiativeBroadcastList")
        }.onFailure {
            ReflectUtils.logError("Failed to hook FrozenConfig.isInUnfrozenInitiativeBroadcastList", it)
        }

        runCatching {
            val bringupClass = XposedHelpers.findClass(
                "com.android.server.am.firewall.VivoBringupController",
                classLoader
            )

            XposedHelpers.findAndHookMethod(
                bringupClass,
                "shouldPreventStartProcess",
                String::class.java,
                ComponentInfo::class.java,
                String::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Intent::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (!config.isUnlockFcmEnabled()) return
                        val callerPkg = param.args[0] as? String
                        val intent = param.args[6] as? Intent
                        val action = intent?.action
                        if (VtConfig.GMS_PACKAGE == callerPkg &&
                            (ACTION_C2DM_RECEIVE == action || ACTION_FCM_MESSAGING_EVENT == action)
                        ) {
                            param.result = false
                        }
                    }
                }
            )
            bringupOk = true
            ReflectUtils.log("Hooked VivoBringupController.shouldPreventStartProcess")
        }.onFailure {
            ReflectUtils.logError("Failed to hook VivoBringupController.shouldPreventStartProcess", it)
        }

        HookRegistry.mark(
            VtConfig.HookIds.FCM_PUSH,
            bqmOk && freezeGmsOk && unfrozenListOk && bringupOk
        )
    }
}
