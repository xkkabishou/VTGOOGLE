package io.github.xkkabishou.vtgoogle.config

/** 仅允许主用户的推送进程处理当前 VPN 网络。 */
object FcmRoutePolicy {
    const val GMS = VtConfig.GMS_PACKAGE

    fun isTargetProcess(process: String, uid: Int) = process == GMS && uid in 10000..19999

    fun shouldRoute(enabled: Boolean, vpn: Boolean, bypassable: Boolean) =
        enabled && vpn && bypassable

    const val RECONNECT = "GCM_CONN_ALARM"
    const val HEARTBEAT = "GCM_HB_ALARM"

    // 只放行 GMS 自行提交的单次唤醒，绝不设置心跳间隔或追加闹钟。
    fun shouldExemptAlarm(pkg: String?, action: String?, listenerTag: String?, uid: Int, type: Int, interval: Long) =
        pkg == GMS && (action == RECONNECT || action == HEARTBEAT) && listenerTag == action &&
            uid in 10000..19999 && type == 2 && interval == 0L
}
