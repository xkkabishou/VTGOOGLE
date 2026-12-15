package io.github.xkkabishou.vtgoogle.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.xkkabishou.vtgoogle.config.PrefsStore
import io.github.xkkabishou.vtgoogle.config.VtConfig

/** 系统启动完成或 Google Play 服务更新后，重新应用用户已启用的省电设置。 */
class GmsPowerReapplyReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        val ctx = context ?: return
        val action = intent?.action ?: return

        val shouldHandle = when (action) {
            Intent.ACTION_BOOT_COMPLETED -> true
            Intent.ACTION_PACKAGE_REPLACED ->
                intent.data?.schemeSpecificPart == VtConfig.GMS_PACKAGE
            else -> false
        }
        if (!shouldHandle) return

        val appCtx = ctx.applicationContext
        val prefs = runCatching { PrefsStore(appCtx) }.getOrNull() ?: return
        if (!prefs.isGmsPowerSaverEnabled) return
        val selected = prefs.gmsPowerEnabledGroups
        if (selected.isEmpty()) return

        val pendingResult = goAsync()
        Thread({
            try {
                val live = GmsPowerHelper.inspectLiveState(appCtx)
                if (live.gmsInstalled && live.driftCountFor(selected) > 0) {
                    val result = GmsPowerHelper.applyWithRoot(enabled = true, selectedGroupIds = selected)
                    if (result.rootAvailable && result.success) {
                        prefs.isGmsPowerBootGuardInstalled = result.bootGuardInstalled
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }, "vtgoogle-gms-power-reapply").apply {
            isDaemon = true
            start()
        }
    }
}
