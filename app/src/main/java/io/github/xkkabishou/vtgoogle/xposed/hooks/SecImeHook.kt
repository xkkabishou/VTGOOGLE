package io.github.xkkabishou.vtgoogle.xposed.hooks

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import io.github.xkkabishou.vtgoogle.config.HookConfig
import io.github.xkkabishou.vtgoogle.config.VtConfig
import io.github.xkkabishou.vtgoogle.xposed.HookRegistry
import io.github.xkkabishou.vtgoogle.xposed.ReflectUtils

/** 关闭系统安全键盘对密码输入框的自动接管，使自动填充与密码管理器可以继续提供行内建议。 */
object SecImeHook {

    fun install(classLoader: ClassLoader, config: HookConfig) {
        runCatching {
            val vivoImmClass = XposedHelpers.findClass(
                "com.android.server.inputmethod.VivoInputMethodManagerServiceImpl",
                classLoader
            )
            XposedHelpers.findAndHookMethod(vivoImmClass, "isSecImsOn", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (config.isDisableSecImeEnabled()) {
                        param.result = false
                    }
                }
            })
            HookRegistry.mark(VtConfig.HookIds.SEC_IME, true)
            ReflectUtils.log("Hooked VivoInputMethodManagerServiceImpl.isSecImsOn")
        }.onFailure {
            HookRegistry.mark(VtConfig.HookIds.SEC_IME, false)
            ReflectUtils.logError("Failed to hook VivoInputMethodManagerServiceImpl.isSecImsOn", it)
        }
    }
}
