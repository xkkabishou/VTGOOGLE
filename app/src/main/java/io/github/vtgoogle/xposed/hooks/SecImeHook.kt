package io.github.vtgoogle.xposed.hooks

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import io.github.vtgoogle.config.HookConfig
import io.github.vtgoogle.config.VtConfig
import io.github.vtgoogle.xposed.HookRegistry
import io.github.vtgoogle.xposed.ReflectUtils

/**
 * Disables Vivo SecIME password-field hijacking so Autofill / Google Password Manager
 * inline suggestions continue to appear on password inputs.
 */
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
