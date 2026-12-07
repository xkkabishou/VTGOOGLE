package io.github.vtgoogle.xposed.hooks

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import io.github.vtgoogle.config.HookConfig
import io.github.vtgoogle.xposed.ReflectUtils
import java.util.WeakHashMap

/**
 * Unlocks OriginOS CN ROM's SystemUI / Origin Island Live Updates whitelist.
 *
 * `com.vivo.systemuiplugin` is dynamically loaded into `com.android.systemui` and connected
 * via `NotifCollection.onPluginConnected`. All three CN ROM Island/SuperX gates
 * (`VivoNotificationUtils.considerGoogleNotiAsSuperX`,
 * `SuperXUtils.shouldLiveUpdateConvertToIsland`, and
 * `SuperXTemplateUtils.isLiveNotification`) converge on
 * `LiveUpdateWhitelistHelper.isInWhitelist(String)`.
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

            // Defensive check if plugin was already connected before hook registration.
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
