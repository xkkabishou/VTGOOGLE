package io.github.xkkabishou.vtgoogle.xposed.hooks

import android.content.Intent
import android.os.IBinder
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import io.github.xkkabishou.vtgoogle.config.HookConfig
import io.github.xkkabishou.vtgoogle.config.VtConfig
import io.github.xkkabishou.vtgoogle.xposed.HookRegistry
import io.github.xkkabishou.vtgoogle.xposed.ReflectUtils

/**
 * 恢复国行系统在 USB 投屏时向 Android Auto 转交的连接握手。
 * 仅在用户开启此选项时生效。
 */
object AndroidAutoHook {

    private const val ACTION_PROJECTION_STARTED = "com.google.android.gms.car.PROJECTION_STARTED"
    private const val PKG_ANDROID_AUTO = "com.google.android.projection.gearhead"

    fun install(classLoader: ClassLoader, config: HookConfig) {
        runCatching {
            val vivoAmsClass = XposedHelpers.findClass(
                "com.android.server.am.VivoAmsImpl",
                classLoader
            )

            XposedHelpers.findAndHookMethod(
                vivoAmsClass,
                "reportGmsAutoConnectSuccess",
                Intent::class.java,
                String::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (!config.isAndroidAutoHandshakeEnabled()) return
                        val intent = param.args[0] as? Intent ?: return
                        val pkg = param.args[1] as? String ?: return
                        if (ACTION_PROJECTION_STARTED != intent.action || PKG_ANDROID_AUTO != pkg) {
                            return
                        }

                        runCatching {
                            val smClass = XposedHelpers.findClass("android.os.ServiceManager", classLoader)
                            val usbBinder = XposedHelpers.callStaticMethod(smClass, "getService", "usb") as? IBinder
                                ?: return
                            val stubClass = XposedHelpers.findClass(
                                "android.hardware.usb.IUsbManager\$Stub",
                                classLoader
                            )
                            val usbMgr = XposedHelpers.callStaticMethod(stubClass, "asInterface", usbBinder)
                                ?: return
                            XposedHelpers.callMethod(usbMgr, "reportGmsAutoConnectSuccess")
                            param.result = null
                            ReflectUtils.log("Forwarded Android Auto USB handshake to IUsbManager")
                        }.onFailure {
                            ReflectUtils.logError("Failed to forward Android Auto USB handshake", it)
                        }
                    }
                }
            )

            HookRegistry.mark(VtConfig.HookIds.ANDROID_AUTO, true)
            ReflectUtils.log("Hooked VivoAmsImpl.reportGmsAutoConnectSuccess")
        }.onFailure {
            HookRegistry.mark(VtConfig.HookIds.ANDROID_AUTO, false)
            ReflectUtils.logError("Failed to hook VivoAmsImpl.reportGmsAutoConnectSuccess", it)
        }
    }
}
