package io.github.xkkabishou.vtgoogle.xposed.hooks

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ComponentInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Binder
import android.os.SystemClock
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import io.github.xkkabishou.vtgoogle.config.FcmExclusionPolicy
import io.github.xkkabishou.vtgoogle.config.HookConfig
import io.github.xkkabishou.vtgoogle.config.VtConfig
import io.github.xkkabishou.vtgoogle.xposed.HookRegistry
import io.github.xkkabishou.vtgoogle.xposed.ReflectUtils
import java.util.concurrent.ConcurrentHashMap

/**
 * 为 FCM 推送处理广播、服务启动和应用冻结。
 * 收到推送时按排除名单决定是否唤醒接收方，并允许 Google Play 服务在睡眠优化期间接收相关消息。
 */
object FcmPushHook {

    private const val ACTION_C2DM_RECEIVE = "com.google.android.c2dm.intent.RECEIVE"
    private const val ACTION_FCM_MESSAGING_EVENT = "com.google.firebase.MESSAGING_EVENT"
    private const val REASON_BRING_UP_SERVICE = "bring up service"
    private const val VIVO_PUSH_CACHE_TTL_MS = 300_000L

    private data class VivoPushCacheEntry(
        val hasVivoPush: Boolean,
        val checkedAtUptimeMs: Long
    )

    @Volatile
    private var cachedSystemContext: Context? = null

    private val vivoPushCache = ConcurrentHashMap<String, VivoPushCacheEntry>()

    fun install(classLoader: ClassLoader, config: HookConfig) {
        var bqmOk = false
        var freezeGmsOk = false
        var unfrozenListOk = false
        var bringupOk = false
        var serviceUnfreezeOk = false
        var broadcastStartOk = false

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
                        if (ACTION_C2DM_RECEIVE != action && ACTION_FCM_MESSAGING_EVENT != action) {
                            return
                        }

                        val resolveInfo = param.args[1] as? ResolveInfo
                        val targetPkg = resolveInfo?.activityInfo?.packageName
                            ?: resolveInfo?.activityInfo?.applicationInfo?.packageName
                            ?: intent.getPackage()
                            ?: intent.component?.packageName
                        val ctx = resolveSystemContext(classLoader, param.thisObject)

                        if (ACTION_C2DM_RECEIVE == action) {
                            val callerPkg = ReflectUtils.getObjectFieldQuietly(
                                param.args[0],
                                "callerPackage"
                            ) as? String
                            if (VtConfig.GMS_PACKAGE == callerPkg || callerPkg == null) {
                                if (isPackageExcluded(ctx, targetPkg, config)) {
                                    param.result = true
                                    return
                                }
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
                            if (isPackageExcluded(ctx, targetPkg, config)) {
                                param.result = true
                                return
                            }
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
                        if (ACTION_C2DM_RECEIVE != param.args[2]) return

                        val targetPkg = param.args[1] as? String
                        val ctx = resolveSystemContext(classLoader, null)
                        if (isPackageExcluded(ctx, targetPkg, config)) {
                            param.result = false
                            return
                        }

                        if (param.result == false) {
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
                            val bringupSide = param.args[1] as? ComponentInfo
                            val targetPkg = bringupSide?.packageName
                                ?: intent.getPackage()
                                ?: intent.component?.packageName
                            val ctx = resolveSystemContext(classLoader, param.thisObject)
                            param.result = isPackageExcluded(ctx, targetPkg, config)
                        }
                    }
                }
            )
            bringupOk = true
            ReflectUtils.log("Hooked VivoBringupController.shouldPreventStartProcess")
        }.onFailure {
            ReflectUtils.logError("Failed to hook VivoBringupController.shouldPreventStartProcess", it)
        }

        runCatching {
            val freezeHelperClass = XposedHelpers.findClass(
                "com.android.server.am.FreezeStateHelperImpl",
                classLoader
            )
            val serviceRecordClass = XposedHelpers.findClass(
                "com.android.server.am.ServiceRecord",
                classLoader
            )

            XposedHelpers.findAndHookMethod(
                freezeHelperClass,
                "isKeepFrozenService",
                serviceRecordClass,
                Boolean::class.javaPrimitiveType,
                String::class.java,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (!config.isUnlockFcmEnabled()) return
                        val alreadyForceUnfreeze = param.args[1] as? Boolean ?: false
                        val reason = param.args[2] as? String
                        val serviceRecord = param.args[0] ?: return

                        val recentCaller = ReflectUtils.getObjectFieldQuietly(
                            serviceRecord,
                            "mRecentCallingPackage"
                        ) as? String
                        val intentComparison = ReflectUtils.getObjectFieldQuietly(
                            serviceRecord,
                            "intent"
                        )
                        val serviceIntent = intentComparison?.let {
                            ReflectUtils.callMethodQuietly(it, "getIntent") as? Intent
                        }
                        val action = serviceIntent?.action

                        if (!shouldForceUnfreezeService(
                                alreadyForceUnfreeze = alreadyForceUnfreeze,
                                reason = reason,
                                recentCallerPkg = recentCaller,
                                intentAction = action
                            )
                        ) {
                            return
                        }

                        val appInfo = ReflectUtils.getObjectFieldQuietly(
                            serviceRecord,
                            "appInfo"
                        ) as? ApplicationInfo
                        val targetPkg = appInfo?.packageName
                            ?: ReflectUtils.getObjectFieldQuietly(
                                serviceRecord,
                                "packageName"
                            ) as? String
                            ?: serviceIntent?.getPackage()
                            ?: serviceIntent?.component?.packageName
                        val ctx = resolveSystemContext(classLoader, param.thisObject)
                        if (!isPackageExcluded(ctx, targetPkg, config)) {
                            // 启动服务的代码依赖强制解冻时产生的实际状态变化，仅更改返回值不足以恢复服务。
                            param.args[1] = true
                        }
                    }
                }
            )
            serviceUnfreezeOk = true
            ReflectUtils.log("Hooked FreezeStateHelperImpl.isKeepFrozenService")
        }.onFailure {
            ReflectUtils.logError("Failed to hook FreezeStateHelperImpl.isKeepFrozenService", it)
        }

        runCatching {
            val bringupClass = XposedHelpers.findClass(
                "com.android.server.am.firewall.VivoBringupController",
                classLoader
            )

            XposedHelpers.findAndHookMethod(
                bringupClass,
                "shouldPreventBroadcastStart",
                String::class.java,
                ComponentInfo::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (!config.isUnlockFcmEnabled()) return
                        val prevented = param.result as? Boolean ?: false
                        val callerPkg = param.args[0] as? String
                        if (!shouldOverrideBroadcastStartBlock(prevented, callerPkg)) return

                        val bringupSide = param.args[1] as? ComponentInfo
                        val targetPkg = bringupSide?.packageName
                            ?: bringupSide?.applicationInfo?.packageName
                        val ctx = resolveSystemContext(classLoader, param.thisObject)
                        if (!isPackageExcluded(ctx, targetPkg, config)) {
                            param.result = false
                        }
                    }
                }
            )
            broadcastStartOk = true
            ReflectUtils.log("Hooked VivoBringupController.shouldPreventBroadcastStart")
        }.onFailure {
            ReflectUtils.logError(
                "Failed to hook VivoBringupController.shouldPreventBroadcastStart",
                it
            )
        }

        HookRegistry.mark(
            VtConfig.HookIds.FCM_PUSH,
            bqmOk && freezeGmsOk && unfrozenListOk && bringupOk && serviceUnfreezeOk && broadcastStartOk
        )
    }

    internal fun shouldForceUnfreezeService(
        alreadyForceUnfreeze: Boolean,
        reason: String?,
        recentCallerPkg: String?,
        intentAction: String?
    ): Boolean {
        return !alreadyForceUnfreeze &&
            REASON_BRING_UP_SERVICE.equals(reason, ignoreCase = true) &&
            (VtConfig.GMS_PACKAGE == recentCallerPkg || ACTION_FCM_MESSAGING_EVENT == intentAction)
    }

    internal fun shouldOverrideBroadcastStartBlock(
        prevented: Boolean,
        callerPkg: String?
    ): Boolean {
        return prevented && VtConfig.GMS_PACKAGE == callerPkg
    }

    private fun isPackageExcluded(
        context: Context?,
        targetPkg: String?,
        config: HookConfig
    ): Boolean {
        return FcmExclusionPolicy.shouldExclude(
            targetPkg = targetPkg,
            autoExcludeVivoPush = config.isFcmExcludeVivoPushEnabled(),
            hasVivoPushReceiver = { pkg -> hasVivoPushReceiver(context, pkg) },
            excludedPackages = config.getFcmExcludedPackages()
        )
    }

    private fun hasVivoPushReceiver(context: Context?, pkg: String): Boolean {
        val now = SystemClock.uptimeMillis()
        val cached = vivoPushCache[pkg]
        if (cached != null && now - cached.checkedAtUptimeMs < VIVO_PUSH_CACHE_TTL_MS) {
            return cached.hasVivoPush
        }

        val pm = context?.packageManager ?: return false
        val hasVivoPush = runCatching {
            val token = Binder.clearCallingIdentity()
            try {
                val queryIntent = Intent(FcmExclusionPolicy.ACTION_VIVO_PUSH_RECEIVE).setPackage(pkg)
                val receivers = pm.queryBroadcastReceivers(
                    queryIntent,
                    PackageManager.MATCH_DISABLED_COMPONENTS
                )
                receivers.isNotEmpty()
            } finally {
                Binder.restoreCallingIdentity(token)
            }
        }.getOrDefault(false)

        vivoPushCache[pkg] = VivoPushCacheEntry(hasVivoPush, now)
        return hasVivoPush
    }

    private fun resolveSystemContext(classLoader: ClassLoader, candidateObj: Any?): Context? {
        cachedSystemContext?.let { return it }

        if (candidateObj != null) {
            (ReflectUtils.getObjectFieldQuietly(candidateObj, "mContext") as? Context)?.let {
                cachedSystemContext = it
                return it
            }
            val bqm = ReflectUtils.getObjectFieldQuietly(candidateObj, "mBroadcastQueueModern")
            val ams = bqm?.let { ReflectUtils.getObjectFieldQuietly(it, "mService") }
            (ams?.let { ReflectUtils.getObjectFieldQuietly(it, "mContext") } as? Context)?.let {
                cachedSystemContext = it
                return it
            }
        }

        val fallback = runCatching {
            val atClass = XposedHelpers.findClass("android.app.ActivityThread", classLoader)
            val at = XposedHelpers.callStaticMethod(atClass, "currentActivityThread")
            at?.let { XposedHelpers.callMethod(it, "getSystemContext") as? Context }
        }.getOrNull()

        if (fallback != null) {
            cachedSystemContext = fallback
        }
        return fallback
    }
}
