package io.github.xkkabishou.vtgoogle.xposed.hooks

import android.net.Network
import android.net.NetworkCapabilities
import android.net.TransportInfo
import android.os.Build
import android.util.Log
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import io.github.xkkabishou.vtgoogle.config.FcmRoutePolicy
import io.github.xkkabishou.vtgoogle.config.HookConfig
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

/** 仅在 GCM 读取 VPN 信息时传入独立副本，保留系统和其他网络使用者看到的原始能力。 */
object FcmRouteHook {
    private const val TAG = "VTGoogleFcmRoute"
    private const val PREFIX = "com.google.android.gms.gcm.connection.ConnectivityManagerVariantImplAsync\$"

    fun install(loader: ClassLoader, config: HookConfig) {
        if (Build.VERSION.SDK_INT < 33) return
        runCatching {
            val methods = listOf("ActiveNetworkMonitor", "AvailableNetworksMonitor").map { name ->
                Class.forName(PREFIX + name, false, loader).declaredMethods.single {
                    !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
                        it.parameterTypes.contentEquals(arrayOf(Network::class.java, NetworkCapabilities::class.java))
                }
            }
            val vpnInfo = Class.forName("android.net.VpnTransportInfo")
            val canBypass = vpnInfo.getMethod("isBypassable")
            // 该接口属于系统内部 API，只在 Xposed 模块上下文解析，版本不匹配时不安装。
            val setInfo = XposedHelpers.findMethodExact(NetworkCapabilities::class.java,
                "setTransportInfo", TransportInfo::class.java
            )
            val reported = AtomicBoolean()
            val hook = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val caps = param.args[1] as? NetworkCapabilities ?: return
                    val vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    if (!vpn || !vpnInfo.isInstance(caps.transportInfo)) return
                    runCatching {
                        val enabled = config.isUnlockFcmEnabled()
                        val bypassable = canBypass.invoke(caps.transportInfo) == true
                        if (FcmRoutePolicy.shouldRoute(enabled, vpn, bypassable)) {
                            // GCM 仅用传输详情判断是否绕过；复制时保留网络、底层传输、计费和限流状态。
                            val copy = NetworkCapabilities(caps)
                            setInfo.invoke(copy, null as Any?)
                            check(copy.transportInfo == null && copy.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
                            param.args[1] = copy
                            if (reported.compareAndSet(false, true)) Log.i(TAG, "已为 FCM 保留当前 VPN 隧道")
                        }
                    }.onFailure { Log.e(TAG, "FCM 网络判断失败", it) }
                }
            }
            val first = XposedBridge.hookMethod(methods.first(), hook)
            try {
                XposedBridge.hookMethod(methods.last(), hook)
            } catch (failure: Throwable) {
                first.unhook()
                throw failure
            }
            Log.i(TAG, "已接入 FCM 当前网络和可用网络回调")
        }.onFailure { Log.e(TAG, "当前 Google 服务的网络回调不兼容", it) }
    }
}
