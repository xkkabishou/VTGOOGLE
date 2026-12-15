package io.github.xkkabishou.vtgoogle.xposed.hooks

import android.content.ContentProvider
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.PackageManager.ComponentEnabledSetting
import android.content.pm.ProviderInfo
import android.os.Build
import androidx.annotation.RequiresApi
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import io.github.xkkabishou.vtgoogle.config.GmsPowerPolicy
import io.github.xkkabishou.vtgoogle.config.HookConfig
import io.github.xkkabishou.vtgoogle.config.PowerWritePolicy
import io.github.xkkabishou.vtgoogle.config.VtConfig
import io.github.xkkabishou.vtgoogle.xposed.HookRegistry
import io.github.xkkabishou.vtgoogle.xposed.ReflectUtils

/** 在写入发生时维护已选择的省电项，避免常驻轮询和反复停止 Google 进程。 */
object PowerWriteHook {
    private const val PROVIDER = "com.android.providers.settings.SettingsProvider"

    private fun register(id: String, install: () -> Unit) {
        val result = runCatching(install).onFailure { ReflectUtils.logError("省电钩子安装失败 $id", it) }
        HookRegistry.mark(id, result.isSuccess)
    }

    fun install(loader: ClassLoader, config: HookConfig) {
        register(VtConfig.HookIds.QQ_DOZE) {
            XposedHelpers.findAndHookMethod(
                "com.android.server.DeviceIdleController", loader, "addPowerSaveWhitelistAppsInternal",
                List::class.java, String::class.java, String::class.java, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val packages = param.args[0] as? List<*> ?: return
                        if (!PowerWritePolicy.isQqRestore(param.args[1] as? String, packages)) return
                        if (!config.blockQqDozeRestore()) return
                        param.args[0] = packages.filterNot { it == PowerWritePolicy.QQ }
                        ReflectUtils.log("已阻止电源管理服务自动恢复 QQ 白名单")
                    }
                }
            )
        }
        // 批量组件设置接口始于 Android 13，旧版系统仍可使用独立的行程功能。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            installComponentGuard(loader, config)
        } else {
            HookRegistry.mark(VtConfig.HookIds.GMS_COMPONENTS, false)
            ReflectUtils.log("系统缺少批量组件设置接口，无法阻止 GMS 恢复组件")
        }
        // SettingsProvider 由系统进程另行加载，须等到真实类加载器可用。
        runCatching {
            XposedHelpers.findAndHookMethod(
                ContentProvider::class.java, "attachInfo", Context::class.java, ProviderInfo::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val provider = param.thisObject.javaClass
                        if (provider.name != PROVIDER || HookRegistry.isHooked(VtConfig.HookIds.GMS_REPORTING)) return
                        register(VtConfig.HookIds.GMS_REPORTING) { hookReporting(provider, config) }
                    }
                }
            )
        }.onFailure { ReflectUtils.logError("无法监听设置服务加载", it) }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun installComponentGuard(loader: ClassLoader, config: HookConfig) {
        register(VtConfig.HookIds.GMS_COMPONENTS) {
            XposedHelpers.findAndHookMethod(
                "com.android.server.pm.PackageManagerService", loader, "setEnabledSettings",
                List::class.java, Int::class.javaPrimitiveType, String::class.java, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val caller = param.args[2] as? String ?: return
                        if (caller != VtConfig.GMS_PACKAGE || param.args[1] != 0) return
                        val batch = param.args[0] as? List<*> ?: return
                        // 系统也会传入不可变列表。只在命中时复制，保留其他组件与原来的标志位。
                        var changed: MutableList<Any?>? = null
                        for ((index, item) in batch.withIndex()) {
                            val setting = item as? ComponentEnabledSetting ?: continue
                            val name = setting.componentName ?: continue
                            val group = PowerWritePolicy.componentGroup(
                                caller, 0, name.packageName, name.className, setting.enabledState
                            ) ?: continue
                            if (!config.managesGmsGroup(group)) continue
                            if (changed == null) changed = batch.toMutableList()
                            changed[index] = ComponentEnabledSetting(
                                name, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, setting.enabledFlags
                            )
                            ReflectUtils.log("保持 Google 组件禁用 ${name.shortClassName}")
                        }
                        if (changed != null) param.args[0] = changed
                    }
                }
            )
        }
    }

    private fun hookReporting(provider: Class<*>, config: HookConfig) {
        // 只匹配本机最终执行写入的重载，保留原来的权限检查、数据库事务和返回值。
        val methods = mapOf("mutateGlobalSetting" to 10, "mutateSecureSetting" to 9).map { (name, count) ->
            provider.declaredMethods.single { method ->
                method.name == name && method.parameterCount == count &&
                    method.parameterTypes[0] == String::class.java && method.parameterTypes[4] == Integer.TYPE
            }
        }
        val callback = object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                if (param.args[0] != "send_action_app_error" || param.args[1] != "1") return
                val caller = (param.thisObject as ContentProvider).callingPackage
                if (!PowerWritePolicy.isErrorReportingWrite(
                        caller, param.args[4] as Int, param.args[0] as String, param.args[1] as String
                    )) return
                if (!config.managesGmsGroup(GmsPowerPolicy.GROUP_TELEMETRY_DIAGNOSTICS)) return
                param.args[1] = "0"
                ReflectUtils.log("已保持 Google 错误报告关闭 ${param.method.name}")
            }
        }
        methods.forEach { XposedBridge.hookMethod(it, callback) }
    }
}
