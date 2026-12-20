package io.github.xkkabishou.vtgoogle.config

/** 只识别系统代 Gmail 调度的推送同步，不读取邮箱名称或邮件内容。 */
internal object GmailSyncPolicy {
    const val PACKAGE = "com.google.android.gm"
    private const val PUSH_SYNC_REASON = 7

    fun isSystemSync(
        schedulerUid: Int,
        sourcePackage: String?,
        servicePackage: String?,
        serviceClass: String?
    ): Boolean = sourcePackage == PACKAGE &&
        FcmDeliveryPolicy.isSyncService(schedulerUid, servicePackage, serviceClass)

    // SyncManager 把发起同步的 UID 存在外层 reason，Gmail 的同步原因在内层 syncExtras。
    fun isPushSync(
        sourceUid: Int,
        owningUid: Int,
        requestingUid: Int,
        provider: String?,
        accountType: String?,
        periodic: Boolean,
        syncReason: Int,
        deliveredPriority: Int
    ): Boolean = FcmDeliveryPolicy.isSelfSync(sourceUid, owningUid, requestingUid, periodic) &&
        provider == "gmail-ls" && accountType == "com.google" &&
        syncReason == PUSH_SYNC_REASON && deliveredPriority in 1..2
}
