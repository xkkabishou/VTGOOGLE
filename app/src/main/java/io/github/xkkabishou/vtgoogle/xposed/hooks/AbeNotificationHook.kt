package io.github.xkkabishou.vtgoogle.xposed.hooks

import android.service.notification.StatusBarNotification
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import io.github.xkkabishou.vtgoogle.config.HookConfig
import io.github.xkkabishou.vtgoogle.config.VtConfig
import io.github.xkkabishou.vtgoogle.xposed.ReflectUtils

/**
 * 按用户开关在系统界面隐藏智慧引擎的全部通知，默认关闭。
 * 该组件与其他系统服务共用 UID，且多个推送渠道会重复设置通知属性，因此只在展示前匹配确切包名，保留系统通知记录。
 */
object AbeNotificationHook {

    private const val NOTIF_COLLECTION_CLASS =
        "com.android.systemui.statusbar.notification.collection.NotifCollection"

    fun install(classLoader: ClassLoader, config: HookConfig) {
        runCatching {
            val notifCollectionClass = XposedHelpers.findClass(NOTIF_COLLECTION_CLASS, classLoader)
            val hooks = XposedBridge.hookAllMethods(
                notifCollectionClass,
                "postNotification",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (!config.isHideAbeNotificationsEnabled()) return
                        val sbn = param.args.firstOrNull { it is StatusBarNotification }
                            as? StatusBarNotification ?: return
                        if (sbn.packageName == VtConfig.ABE_PACKAGE) {
                            param.result = null
                        }
                    }
                }
            )
            ReflectUtils.log("Hooked NotifCollection.postNotification (${hooks.size}) for ABE notifications")
        }.onFailure {
            ReflectUtils.logError("Failed to hook NotifCollection.postNotification", it)
        }
    }
}
