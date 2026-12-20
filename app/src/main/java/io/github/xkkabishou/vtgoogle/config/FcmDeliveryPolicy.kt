package io.github.xkkabishou.vtgoogle.config

/** 系统作业和广播共用 elapsedRealtime，锁屏休眠期间也计时。 */
internal class FcmDeliveryPolicy {
    private data class Delivery(val pkg: String, val first: Long, val last: Long)
    private val deliveries = mutableMapOf<Int, Delivery>()

    // 只给接收器处理消息时新提交的作业机会，不续命进程，也不唤醒先前积压的作业。
    @Synchronized
    fun record(uid: Int, pkg: String, now: Long) {
        deliveries.entries.removeAll { now - it.value.last >= WINDOW_MS }
        val previous = deliveries[uid]?.takeIf { it.pkg == pkg }
        deliveries[uid] = Delivery(pkg, previous?.first ?: now, now)
    }

    @Synchronized
    fun allows(uid: Int, pkg: String, enqueued: Long, now: Long): Boolean {
        val delivery = deliveries[uid] ?: return false
        return delivery.pkg == pkg && now - delivery.last in 0 until WINDOW_MS &&
            enqueued >= delivery.first && enqueued <= now && now - enqueued < WINDOW_MS
    }

    companion object {
        private const val WINDOW_MS = 10_000L
        const val RECEIVE = "com.google.android.c2dm.intent.RECEIVE"
        const val SEND_PERMISSION = "com.google.android.c2dm.permission.SEND"

        fun isDelivery(action: String?, caller: String?, callerUid: Int, sender: String?, senderUid: Int): Boolean =
            action == RECEIVE && caller == VtConfig.GMS_PACKAGE && sender == caller &&
                callerUid > 0 && callerUid == senderUid

        fun isImmediateJob(uid: Int, sourceUid: Int, source: String, service: String,
                           periodic: Boolean, delay: Long): Boolean =
            uid == sourceUid && service == source && !periodic && delay == 0L

        // 系统同步服务代应用提交时，校验来源、实际拥有者和请求者三者一致。
        fun isSelfSync(sourceUid: Int, owner: Int, requester: Int, periodic: Boolean): Boolean =
            sourceUid > 0 && owner == sourceUid && requester == sourceUid && !periodic

        fun isSyncService(uid: Int, pkg: String?, name: String?): Boolean =
            uid == android.os.Process.SYSTEM_UID && pkg == VtConfig.ANDROID_PACKAGE &&
                name == "com.android.server.content.SyncJobService"

        fun isMemoryReclaim(user: Int, reason: String?, secure: Boolean): Boolean =
            user == 0 && reason == "low memory" && !secure
    }
}
