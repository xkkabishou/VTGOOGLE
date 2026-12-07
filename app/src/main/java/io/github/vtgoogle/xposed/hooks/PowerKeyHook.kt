package io.github.vtgoogle.xposed.hooks

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserHandle
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import io.github.vtgoogle.config.HookConfig
import io.github.vtgoogle.config.VtConfig
import io.github.vtgoogle.xposed.HookRegistry
import io.github.vtgoogle.xposed.ReflectUtils

/**
 * Remaps power button double-tap (Google Wallet / custom app / off) and 0.5s long-press
 * (native Gemini/Assistant) while keeping Power + VolDown screenshot and 3s power menu intact.
 */
object PowerKeyHook {

    private const val CAMERA_LAUNCH_SOURCE_POWER_DOUBLE_TAP = 1
    private const val DOUBLE_PRESS_BEHAVIOR_VIVO_PAY = 4
    private const val ASSIST_INVOCATION_TYPE_POWER_LONG_PRESS = 6
    private const val HAPTIC_VIRTUAL_KEY_LONG_PRESS = 10003
    private const val DEBOUNCE_MS = 500L

    @Volatile
    private var lastLaunchUptimeMs = 0L

    @Volatile
    private var vivoInputPolicyHooked = false

    fun install(classLoader: ClassLoader, config: HookConfig) {
        hookVivoInputPolicy(classLoader, config)
        hookPhoneWindowManager(classLoader, config)
        hookGestureLauncherService(classLoader, config)
    }

    private fun hookVivoInputPolicy(classLoader: ClassLoader, config: HookConfig) {
        runCatching {
            val vivoInputPolicyClass = XposedHelpers.findClass(
                "com.android.server.policy.VivoInputPolicy",
                classLoader
            )

            XposedHelpers.findAndHookMethod(vivoInputPolicyClass, "startVivoPay", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val mode = config.getPowerDoubleTapMode()
                    if (mode == VtConfig.MODE_OFF) return

                    val pwm = ReflectUtils.getObjectFieldQuietly(param.thisObject, "mPhoneWindowManager")
                    if (pwm != null) {
                        val setupComplete = ReflectUtils.callMethodQuietly(pwm, "isUserSetupComplete")
                        if (setupComplete == false) {
                            ReflectUtils.log("Skipped power double-tap launch: user setup is not complete")
                            return
                        }
                    }

                    param.result = null
                    val context = ReflectUtils.getObjectFieldQuietly(param.thisObject, "mContext") as? Context
                    launchDoubleTapTarget(context, pwm, config, "VivoInputPolicy.startVivoPay")
                }
            })

            XposedHelpers.findAndHookMethod(
                vivoInputPolicyClass,
                "updateVivoPaySettings",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (config.getPowerDoubleTapMode() == VtConfig.MODE_OFF) return
                        val pwm = ReflectUtils.getObjectFieldQuietly(
                            param.thisObject,
                            "mPhoneWindowManager"
                        ) ?: return
                        runCatching {
                            val behavior = XposedHelpers.getIntField(pwm, "mDoublePressOnPowerBehavior")
                            if (behavior != DOUBLE_PRESS_BEHAVIOR_VIVO_PAY) {
                                XposedHelpers.setIntField(
                                    pwm,
                                    "mDoublePressOnPowerBehavior",
                                    DOUBLE_PRESS_BEHAVIOR_VIVO_PAY
                                )
                            }
                        }.onFailure {
                            ReflectUtils.logError("Failed to enforce mDoublePressOnPowerBehavior", it)
                        }
                    }
                }
            )

            XposedHelpers.findAndHookMethod(
                vivoInputPolicyClass,
                "startJoviVoiceByPowerKey",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (!config.isPowerLongPressGeminiEnabled()) return

                        val pwm = ReflectUtils.getObjectFieldQuietly(param.thisObject, "mPhoneWindowManager")
                        if (pwm != null) {
                            val setupComplete = ReflectUtils.callMethodQuietly(pwm, "isUserSetupComplete")
                            if (setupComplete == false) {
                                ReflectUtils.log("Skipped Gemini launch: user setup is not complete")
                                param.result = false
                                return
                            }

                            ReflectUtils.callMethodQuietly(
                                pwm,
                                "performHapticFeedback",
                                HAPTIC_VIRTUAL_KEY_LONG_PRESS,
                                "Power - Long Press - Assist"
                            )
                            runCatching {
                                XposedHelpers.callMethod(
                                    pwm,
                                    "launchAssistAction",
                                    null as String?,
                                    -2,
                                    SystemClock.uptimeMillis(),
                                    ASSIST_INVOCATION_TYPE_POWER_LONG_PRESS
                                )
                            }.onFailure {
                                ReflectUtils.logError("launchAssistAction failed", it)
                            }
                        }

                        runCatching {
                            XposedHelpers.setBooleanField(param.thisObject, "mPowerKeyHandledByJovi", true)
                        }
                        param.result = true
                    }
                }
            )

            val silenceIntentHook = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (config.isPowerLongPressGeminiEnabled()) {
                        param.result = null
                    }
                }
            }
            XposedHelpers.findAndHookMethod(
                vivoInputPolicyClass,
                "sendPowerChargeStartIntent",
                silenceIntentHook
            )
            XposedHelpers.findAndHookMethod(
                vivoInputPolicyClass,
                "sendPowerChargeCancelIntent",
                silenceIntentHook
            )

            val skipGuideHook = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (config.isPowerLongPressGeminiEnabled()) {
                        param.result = false
                    }
                }
            }
            XposedHelpers.findAndHookMethod(vivoInputPolicyClass, "isShowGoogleAssistGuide", skipGuideHook)
            XposedHelpers.findAndHookMethod(vivoInputPolicyClass, "isShowGeminiAssistGuide", skipGuideHook)

            vivoInputPolicyHooked = true
            HookRegistry.mark(VtConfig.HookIds.POWER_INPUT_POLICY, true)
            ReflectUtils.log("Hooked VivoInputPolicy (Double-Tap + Gemini)")
        }.onFailure {
            HookRegistry.mark(VtConfig.HookIds.POWER_INPUT_POLICY, false)
            ReflectUtils.logError("Failed to hook VivoInputPolicy", it)
        }
    }

    private fun hookPhoneWindowManager(classLoader: ClassLoader, config: HookConfig) {
        runCatching {
            val pwmClass = XposedHelpers.findClass(
                "com.android.server.policy.PhoneWindowManager",
                classLoader
            )

            XposedHelpers.findAndHookMethod(
                pwmClass,
                "powerMultiPressAction",
                Int::class.javaPrimitiveType,
                Long::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val mode = config.getPowerDoubleTapMode()
                        if (mode == VtConfig.MODE_OFF) return

                        val displayId = param.args[0] as Int
                        val eventTime = param.args[1] as Long
                        val interactive = param.args[2] as Boolean
                        val behavior = param.args[3] as Int

                        if (!vivoInputPolicyHooked && behavior == DOUBLE_PRESS_BEHAVIOR_VIVO_PAY) {
                            if (!interactive) {
                                runCatching {
                                    XposedHelpers.callMethod(
                                        param.thisObject,
                                        "wakeUpFromWakeKey",
                                        displayId,
                                        eventTime,
                                        26,
                                        false,
                                        0
                                    )
                                }
                            }
                            param.result = null
                            val context = ReflectUtils.getObjectFieldQuietly(
                                param.thisObject,
                                "mContext"
                            ) as? Context
                            launchDoubleTapTarget(
                                context,
                                param.thisObject,
                                config,
                                "PhoneWindowManager.powerMultiPressAction"
                            )
                        }
                    }
                }
            )

            HookRegistry.mark(VtConfig.HookIds.POWER_PWM, true)
            ReflectUtils.log("Hooked PhoneWindowManager.powerMultiPressAction")
        }.onFailure {
            HookRegistry.mark(VtConfig.HookIds.POWER_PWM, false)
            ReflectUtils.logError("Failed to hook PhoneWindowManager", it)
        }
    }

    private fun hookGestureLauncherService(classLoader: ClassLoader, config: HookConfig) {
        runCatching {
            val glsClass = XposedHelpers.findClass(
                "com.android.server.GestureLauncherService",
                classLoader
            )

            XposedHelpers.findAndHookMethod(
                glsClass,
                "handleCameraGesture",
                Boolean::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (config.getPowerDoubleTapMode() == VtConfig.MODE_OFF) return
                        val source = param.args[1] as Int
                        if (source != CAMERA_LAUNCH_SOURCE_POWER_DOUBLE_TAP) return

                        param.result = true
                        val context = ReflectUtils.getObjectFieldQuietly(
                            param.thisObject,
                            "mContext"
                        ) as? Context
                        launchDoubleTapTarget(
                            context,
                            null,
                            config,
                            "GestureLauncherService.handleCameraGesture"
                        )
                    }
                }
            )

            XposedHelpers.findAndHookMethod(glsClass, "handleWalletGesture", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (config.getPowerDoubleTapMode() == VtConfig.MODE_OFF) return
                    ReflectUtils.log("Observed GestureLauncherService.handleWalletGesture")
                }
            })

            HookRegistry.mark(VtConfig.HookIds.POWER_GESTURE_LAUNCHER, true)
            ReflectUtils.log("Hooked GestureLauncherService")
        }.onFailure {
            HookRegistry.mark(VtConfig.HookIds.POWER_GESTURE_LAUNCHER, false)
            ReflectUtils.logError("Failed to hook GestureLauncherService", it)
        }
    }

    private fun launchDoubleTapTarget(
        context: Context?,
        phoneWindowManager: Any?,
        config: HookConfig,
        triggerSource: String
    ) {
        runCatching {
            if (context == null) {
                ReflectUtils.log("Cannot launch target ($triggerSource): context is null")
                return
            }

            val now = SystemClock.uptimeMillis()
            if (now - lastLaunchUptimeMs < DEBOUNCE_MS) {
                return
            }
            lastLaunchUptimeMs = now

            val intent = buildTargetIntent(context, config)
            if (intent == null) {
                ReflectUtils.log("Target app not found for power double-tap ($triggerSource)")
                return
            }

            val pm = context.getSystemService(PowerManager::class.java)
            if (pm != null && !pm.isInteractive) {
                ReflectUtils.callMethodQuietly(pm, "wakeUp", now, "VTGOOGLE")
            }

            val launchedAsCurrentUser = runCatching {
                val currentUser = XposedHelpers.getStaticObjectField(UserHandle::class.java, "CURRENT")
                XposedHelpers.callMethod(context, "startActivityAsUser", intent, currentUser)
                true
            }.getOrDefault(false)

            if (!launchedAsCurrentUser) {
                context.startActivity(intent)
            }

            val keyguardDelegate = ReflectUtils.getObjectFieldQuietly(phoneWindowManager, "mKeyguardDelegate")
            var locked = keyguardDelegate != null &&
                ReflectUtils.callMethodQuietly(keyguardDelegate, "isShowing") == true
            if (!locked) {
                val km = context.getSystemService(KeyguardManager::class.java)
                locked = km != null && km.isKeyguardLocked
            }

            if (locked) {
                var dismissed = false
                if (keyguardDelegate != null) {
                    dismissed = runCatching {
                        XposedHelpers.callMethod(keyguardDelegate, "dismiss", null, null)
                        true
                    }.getOrDefault(false)
                }
                if (!dismissed) {
                    runCatching {
                        val wmgClass = XposedHelpers.findClass(
                            "android.view.WindowManagerGlobal",
                            context.classLoader
                        )
                        val wm = XposedHelpers.callStaticMethod(wmgClass, "getWindowManagerService")
                        if (wm != null) {
                            XposedHelpers.callMethod(wm, "dismissKeyguard", null, null)
                        }
                    }
                }
            }
        }.onFailure {
            ReflectUtils.logError("Unexpected error launching power double-tap target ($triggerSource)", it)
        }
    }

    private fun buildTargetIntent(context: Context, config: HookConfig): Intent? {
        val mode = config.getPowerDoubleTapMode()
        if (mode == VtConfig.MODE_CUSTOM) {
            val customPkg = config.getPowerDoubleTapCustomPkg()
            if (customPkg.isNotEmpty()) {
                val launch = context.packageManager.getLaunchIntentForPackage(customPkg)
                if (launch != null) {
                    return launch.addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                    )
                }
            }
        }

        val direct = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = ComponentName(VtConfig.WALLET_PACKAGE, VtConfig.WALLET_ACTIVITY)
        }
        if (context.packageManager.resolveActivity(direct, 0) != null) {
            direct.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            )
            return direct
        }

        return context.packageManager.getLaunchIntentForPackage(VtConfig.WALLET_PACKAGE)?.apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            )
        }
    }
}
