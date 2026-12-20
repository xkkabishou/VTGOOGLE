package io.github.xkkabishou.vtgoogle.xposed.hooks

import android.app.ActivityManager
import android.app.job.JobInfo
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
import io.github.xkkabishou.vtgoogle.config.FcmDeliveryPolicy
import io.github.xkkabishou.vtgoogle.config.FcmExclusionPolicy
import io.github.xkkabishou.vtgoogle.config.GmailSyncPolicy
import io.github.xkkabishou.vtgoogle.config.FcmRoutePolicy
import io.github.xkkabishou.vtgoogle.config.HookConfig
import io.github.xkkabishou.vtgoogle.config.VtConfig
import io.github.xkkabishou.vtgoogle.xposed.HookRegistry
import io.github.xkkabishou.vtgoogle.xposed.ReflectUtils
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** 按真实推送放行接收、调度与原生连接维护，保留应用排除和温控。 */
object FcmPushHook {

    private const val ACTION_C2DM_RECEIVE = FcmDeliveryPolicy.RECEIVE
    private val deliveries = FcmDeliveryPolicy()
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

    private fun installFcmAlarms(classLoader: ClassLoader, config: HookConfig) {
        runCatching {
            val alarmClass = XposedHelpers.findClass("com.android.server.alarm.Alarm", classLoader)
            val align = XposedHelpers.findClass(
                "com.android.server.alarm.VivoAlarmMgrServiceImpl\$AlarmAlign", classLoader
            )
            val uid = XposedHelpers.findField(alarmClass, "creatorUid")
            val type = XposedHelpers.findField(alarmClass, "type")
            val interval = XposedHelpers.findField(alarmClass, "repeatInterval")
            val tag = XposedHelpers.findField(alarmClass, "listenerTag")
            val reported = ConcurrentHashMap.newKeySet<String>()
            // 复用原厂豁免分支，由系统自行恢复对齐前的时间，保留其余调度约束。
            XposedHelpers.findAndHookMethod(
                align, "isExemptionAlarm", alarmClass, String::class.java, String::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (param.hasThrowable() || param.result == true || param.args[1] != VtConfig.GMS_PACKAGE) return
                        val action = param.args[2] as? String ?: return
                        val alarm = param.args[0] ?: return
                        if (!FcmRoutePolicy.shouldExemptAlarm(
                                param.args[1] as? String, action, tag.get(alarm) as? String,
                                uid.getInt(alarm), type.getInt(alarm), interval.getLong(alarm)
                            ) || !config.isUnlockFcmEnabled()
                        ) return
                        param.result = true
                        if (reported.add(action)) {
                            android.util.Log.i("VTGoogleFcmRoute", "已放行 Google 单次推送闹钟 $action")
                        }
                    }
                }
            )
            android.util.Log.i("VTGoogleFcmRoute", "已接入原厂推送闹钟判断")
        }.onFailure { ReflectUtils.logError("无法接入原厂推送闹钟判断", it) }
    }

    fun install(classLoader: ClassLoader, config: HookConfig) {
        installFcmAlarms(classLoader, config)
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
                            // 系统启动服务时依赖强制解冻产生的副作用，保留原方法执行。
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
        // 不同版本的原厂调度器可能不同，独立报告安装状态，避免掩盖原有广播链路的结果。
        val dispatch = runCatching { installDeliveryHook(classLoader, config) }
            .onFailure { ReflectUtils.logError("安装 FCM 分发监听失败", it) }
        val syncHook = runCatching { installJobHook(classLoader, config) }
            .onFailure { ReflectUtils.logError("安装推送作业钩子失败", it) }
        val reclaim = runCatching { installReclaimHook(classLoader, config) }
            .onFailure { ReflectUtils.logError("安装低内存回收钩子失败", it) }
        HookRegistry.mark(VtConfig.HookIds.FCM_DISPATCH, dispatch.isSuccess && syncHook.isSuccess)
        HookRegistry.mark(VtConfig.HookIds.FCM_RECLAIM, reclaim.isSuccess)
        HookRegistry.mark(VtConfig.HookIds.GMAIL_FCM_SYNC, syncHook.isSuccess)
    }

    private fun installDeliveryHook(loader: ClassLoader, config: HookConfig) {
        val process = XposedHelpers.findClass("com.android.server.am.ProcessRecord", loader)
        val broadcast = XposedHelpers.findClass("com.android.server.am.BroadcastRecord", loader)
        val first = AtomicBoolean()
        // 冷启动完成、系统即将交给清单接收器时才计时。目标身份取自系统解析结果。
        XposedHelpers.findAndHookMethod(
            "com.android.server.am.BroadcastQueueImpl", loader, "notifyScheduleReceiver",
            process, broadcast, ResolveInfo::class.java, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val record = param.args[1]
                    val intent = XposedHelpers.getObjectField(record, "intent") as Intent
                    if (intent.action != ACTION_C2DM_RECEIVE) return
                    val caller = XposedHelpers.getObjectField(record, "callerApp") ?: return
                    val sender = XposedHelpers.getObjectField(caller, "info") as ApplicationInfo
                    if (!FcmDeliveryPolicy.isDelivery(intent.action,
                            XposedHelpers.getObjectField(record, "callerPackage") as? String,
                            XposedHelpers.getIntField(record, "callingUid"), sender.packageName, sender.uid)) return
                    val target = (param.args[2] as ResolveInfo).activityInfo.applicationInfo
                    if (!config.isUnlockFcmEnabled() || isPackageExcluded(
                            resolveSystemContext(loader, null), target.packageName, config)) return
                    deliveries.record(target.uid, target.packageName, SystemClock.elapsedRealtime())
                    if (first.compareAndSet(false, true)) ReflectUtils.log("已识别真实 FCM 广播分发")
                }
            }
        )
    }

    private fun installReclaimHook(loader: ClassLoader, config: HookConfig) {
        // 仅处理原厂资源管理器发起的普通低内存清理，仍允许回收缓存进程。
        XposedHelpers.findAndHookMethod(
            "com.android.server.am.VivoAmsImpl", loader, "forceStopPackageByRms",
            String::class.java, Int::class.javaPrimitiveType, String::class.java,
            Boolean::class.javaPrimitiveType, object : XC_MethodHook() {
                // Lint 按模块清单判断权限，此回调在 system_server 内执行，下面检查实际宿主的权限。
                @android.annotation.SuppressLint("MissingPermission")
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!FcmDeliveryPolicy.isMemoryReclaim(
                            param.args[1] as Int, param.args[2] as? String, param.args[3] as Boolean)) return
                    val pkg = param.args[0] as? String ?: return
                    val context = XposedHelpers.getObjectField(param.thisObject, "mContext") as Context
                    if (!config.isUnlockFcmEnabled() || isPackageExcluded(context, pkg, config)) return
                    val receivers = context.packageManager.queryBroadcastReceivers(
                        Intent(ACTION_C2DM_RECEIVE).setPackage(pkg), 0
                    )
                    if (receivers.none {
                            val info = it.activityInfo
                            info.packageName == pkg && info.permission == FcmDeliveryPolicy.SEND_PERMISSION &&
                                info.applicationInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_STOPPED) == 0
                        }) return
                    // 权限来自系统宿主。宿主缺少权限时保留原厂回收流程，模块自身不申请该权限。
                    if (context.checkSelfPermission(android.Manifest.permission.KILL_BACKGROUND_PROCESSES)
                        != PackageManager.PERMISSION_GRANTED) return
                    context.getSystemService(ActivityManager::class.java).killBackgroundProcesses(pkg)
                    param.result = null
                }
            }
        )
    }

    private fun installJobHook(classLoader: ClassLoader, config: HookConfig) {
        val status = XposedHelpers.findClass("com.android.server.job.controllers.JobStatus", classLoader)
        val getUid = status.getMethod("getUid")
        val getSourceUid = status.getMethod("getSourceUid")
        val getSourcePackage = status.getMethod("getSourcePackageName")
        val getJob = status.getMethod("getJob")
        val enqueueTime = status.getField("enqueueTime")
        val reported = AtomicBoolean()
        val reportedAppJob = AtomicBoolean()

        // 原厂按应用累计息屏作业配额，连已经收到 FCM 的加急同步也会被拦到亮屏。
        // 只改这一条限制的肯定结果，让系统自行检查网络、温控、剩余配额并按需解冻。
        XposedHelpers.findAndHookMethod(
            "com.android.server.job.restrictions.VivoBackgroundRestriction", classLoader,
            "isJobRestricted", status, Int::class.javaPrimitiveType,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (param.hasThrowable() || param.result != true) return
                    val record = param.args[0]
                    val source = getSourcePackage.invoke(record) as? String ?: return
                    val sourceUid = getSourceUid.invoke(record) as Int
                    val uid = getUid.invoke(record) as Int
                    val job = getJob.invoke(record) as JobInfo
                    if (deliveries.allows(sourceUid, source, enqueueTime.getLong(record), SystemClock.elapsedRealtime()) &&
                        isImmediateFollowUp(job, uid, sourceUid, source)) {
                        if (!config.isUnlockFcmEnabled() || source in config.getFcmExcludedPackages()) return
                        param.result = false
                        if (reportedAppJob.compareAndSet(false, true)) ReflectUtils.log("已放行推送后新提交的即时作业")
                        return
                    }
                    if (!GmailSyncPolicy.isSystemSync(
                            uid, source, job.service.packageName, job.service.className
                        )) return
                    val extras = job.extras
                    if (!extras.getBoolean("SyncManagerJob") || extras.getString("owningPackage") != source) return
                    val sync = extras.getPersistableBundle("syncExtras") ?: return
                    if (!GmailSyncPolicy.isPushSync(
                            sourceUid = sourceUid,
                            owningUid = extras.getInt("owningUid", -1),
                            requestingUid = extras.getInt("reason", -1),
                            provider = extras.getString("provider"),
                            accountType = extras.getString("accountType"),
                            periodic = job.isPeriodic || extras.getBoolean("isPeriodic", true),
                            syncReason = sync.getInt("sync_reason", -1),
                            deliveredPriority = sync.getInt("delivered_fcm_priority", -1)
                        )) return
                    if (!config.isUnlockFcmEnabled() || source in config.getFcmExcludedPackages()) return
                    param.result = false
                    if (reported.compareAndSet(false, true)) {
                        ReflectUtils.log("已首次放行 Gmail 的 FCM 息屏同步，作业编号 ${job.id}")
                    }
                }
            }
        )
    }

    private fun isImmediateFollowUp(job: JobInfo, uid: Int, sourceUid: Int, source: String): Boolean {
        val service = job.service
        if (FcmDeliveryPolicy.isImmediateJob(uid, sourceUid, source, service.packageName,
                job.isPeriodic, job.minLatencyMillis)) return true
        // Gmail 的系统同步有明确的推送标记，始终交给下面的专用规则核对。
        if (source == GmailSyncPolicy.PACKAGE || job.isPeriodic || job.minLatencyMillis != 0L ||
            !FcmDeliveryPolicy.isSyncService(uid, service.packageName, service.className)) return false
        val extras = job.extras
        return extras.getBoolean("SyncManagerJob") && extras.getString("owningPackage") == source &&
            FcmDeliveryPolicy.isSelfSync(sourceUid, extras.getInt("owningUid", -1),
                extras.getInt("reason", -1), extras.getBoolean("isPeriodic", true))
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
