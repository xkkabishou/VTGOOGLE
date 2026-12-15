package io.github.xkkabishou.vtgoogle.xposed.hooks

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import io.github.xkkabishou.vtgoogle.config.HookConfig
import io.github.xkkabishou.vtgoogle.xposed.ReflectUtils
import java.util.WeakHashMap

/**
 * 系统界面动态加载原子岛插件，实时更新的多条显示路径共用插件的名单检查。
 * 独立的原子岛进程会再次判断资格，必须同步处理，避免通知被标为无法展开和划除的常驻事件。
 */
object SystemUiLiveUpdatesHook {

    private const val NOTIF_COLLECTION_CLASS =
        "com.android.systemui.statusbar.notification.collection.NotifCollection"
    private const val WHITELIST_HELPER_CLASS =
        "com.vivo.systemuiplugin.common.whitelist.LiveUpdateWhitelistHelper"
    private const val EGG_PACKAGE = "com.android.egg"

    private val hookedLoaders = WeakHashMap<ClassLoader, Boolean>()

    fun install(classLoader: ClassLoader, config: HookConfig) {
        runCatching {
            val notifCollectionClass = XposedHelpers.findClass(NOTIF_COLLECTION_CLASS, classLoader)

            // 注册钩子时插件可能已经连接，需要同时处理现有实例。
            runCatching {
                val existing = XposedHelpers.getStaticObjectField(
                    notifCollectionClass,
                    "mVivoNotificationPolicy"
                )
                existing?.javaClass?.classLoader?.let { hookPluginWhitelist(it, config) }
            }

            XposedBridge.hookAllMethods(
                notifCollectionClass,
                "onPluginConnected",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val plugin = param.args.firstOrNull() ?: return
                        val pluginCl = plugin.javaClass.classLoader ?: return
                        hookPluginWhitelist(pluginCl, config)
                    }
                }
            )
            ReflectUtils.log("Hooked NotifCollection.onPluginConnected for SystemUI Live Updates")
        }.onFailure {
            ReflectUtils.logError("Failed to hook NotifCollection in SystemUI", it)
        }
    }

    /** 在插件自己的进程中处理名单检查，包括独立的原子岛进程。 */
    fun installInPluginProcess(classLoader: ClassLoader, config: HookConfig) {
        hookPluginWhitelist(classLoader, config)
    }

    private fun hookPluginWhitelist(pluginClassLoader: ClassLoader, config: HookConfig) {
        synchronized(hookedLoaders) {
            if (hookedLoaders[pluginClassLoader] == true) return
            runCatching {
                val helperClass = XposedHelpers.findClass(WHITELIST_HELPER_CLASS, pluginClassLoader)
                XposedHelpers.findAndHookMethod(
                    helperClass,
                    "isInWhitelist",
                    String::class.java,
                    object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            if (!config.isUnlockLiveUpdatesEnabled()) return
                            val pkg = param.args.firstOrNull() as? String
                            if (!pkg.isNullOrEmpty() && pkg != EGG_PACKAGE) {
                                param.result = true
                            }
                        }
                    }
                )
                hookedLoaders[pluginClassLoader] = true
                ReflectUtils.log("Hooked LiveUpdateWhitelistHelper.isInWhitelist in SystemUI plugin")
            }.onFailure {
                ReflectUtils.logError("Failed to hook LiveUpdateWhitelistHelper in SystemUI plugin", it)
            }
        }
    }
}
