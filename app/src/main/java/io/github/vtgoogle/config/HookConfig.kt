package io.github.vtgoogle.config

import android.os.SystemClock
import de.robv.android.xposed.XSharedPreferences

/**
 * Xposed-side configuration reader backed by [XSharedPreferences].
 * Safely handles Direct Boot / missing files and throttles disk reload checks.
 */
class HookConfig {
    private val prefs: XSharedPreferences? = runCatching {
        XSharedPreferences(VtConfig.MODULE_PACKAGE, VtConfig.PREFS_NAME).apply {
            makeWorldReadable()
        }
    }.getOrNull()

    @Volatile
    private var lastCheckUptimeMs: Long = 0L

    private fun refreshIfNeeded(): XSharedPreferences? {
        val current = prefs ?: return null
        val now = SystemClock.uptimeMillis()
        if (now - lastCheckUptimeMs >= RELOAD_THROTTLE_MS) {
            synchronized(this) {
                if (now - lastCheckUptimeMs >= RELOAD_THROTTLE_MS) {
                    lastCheckUptimeMs = now
                    runCatching {
                        if (current.hasFileChanged()) {
                            current.reload()
                        }
                    }
                }
            }
        }
        return current
    }

    fun isFeatureRestoreEnabled(): Boolean =
        refreshIfNeeded()?.getBoolean(VtConfig.KEY_FEATURE_RESTORE, VtConfig.DEFAULT_FEATURE_RESTORE)
            ?: VtConfig.DEFAULT_FEATURE_RESTORE

    fun getPowerDoubleTapMode(): String =
        refreshIfNeeded()?.getString(
            VtConfig.KEY_POWER_DOUBLE_TAP_MODE,
            VtConfig.DEFAULT_POWER_DOUBLE_TAP_MODE
        ) ?: VtConfig.DEFAULT_POWER_DOUBLE_TAP_MODE

    fun getPowerDoubleTapCustomPkg(): String =
        refreshIfNeeded()?.getString(
            VtConfig.KEY_POWER_DOUBLE_TAP_CUSTOM_PKG,
            VtConfig.DEFAULT_POWER_DOUBLE_TAP_CUSTOM_PKG
        )?.trim().orEmpty()

    fun isPowerLongPressGeminiEnabled(): Boolean =
        refreshIfNeeded()?.getBoolean(
            VtConfig.KEY_POWER_LONG_PRESS_GEMINI,
            VtConfig.DEFAULT_POWER_LONG_PRESS_GEMINI
        ) ?: VtConfig.DEFAULT_POWER_LONG_PRESS_GEMINI

    fun isNavBarCircleSearchEnabled(): Boolean =
        refreshIfNeeded()?.getBoolean(
            VtConfig.KEY_NAV_BAR_CIRCLE_SEARCH,
            VtConfig.DEFAULT_NAV_BAR_CIRCLE_SEARCH
        ) ?: VtConfig.DEFAULT_NAV_BAR_CIRCLE_SEARCH

    fun getNavBarSettleDelayMs(): Long {
        val raw = refreshIfNeeded()?.getInt(
            VtConfig.KEY_NAV_BAR_SETTLE_DELAY_MS,
            VtConfig.DEFAULT_NAV_BAR_SETTLE_DELAY_MS
        ) ?: VtConfig.DEFAULT_NAV_BAR_SETTLE_DELAY_MS
        return raw.coerceIn(VtConfig.MIN_SETTLE_DELAY_MS, VtConfig.MAX_SETTLE_DELAY_MS).toLong()
    }

    fun isDisableSecImeEnabled(): Boolean =
        refreshIfNeeded()?.getBoolean(VtConfig.KEY_DISABLE_SEC_IME, VtConfig.DEFAULT_DISABLE_SEC_IME)
            ?: VtConfig.DEFAULT_DISABLE_SEC_IME

    fun isUnlockFcmEnabled(): Boolean =
        refreshIfNeeded()?.getBoolean(VtConfig.KEY_UNLOCK_FCM, VtConfig.DEFAULT_UNLOCK_FCM)
            ?: VtConfig.DEFAULT_UNLOCK_FCM

    fun isUnlockLiveUpdatesEnabled(): Boolean =
        refreshIfNeeded()?.getBoolean(
            VtConfig.KEY_UNLOCK_LIVE_UPDATES,
            VtConfig.DEFAULT_UNLOCK_LIVE_UPDATES
        ) ?: VtConfig.DEFAULT_UNLOCK_LIVE_UPDATES

    fun isAndroidAutoHandshakeEnabled(): Boolean =
        refreshIfNeeded()?.getBoolean(
            VtConfig.KEY_ANDROID_AUTO_HANDSHAKE,
            VtConfig.DEFAULT_ANDROID_AUTO_HANDSHAKE
        ) ?: VtConfig.DEFAULT_ANDROID_AUTO_HANDSHAKE

    private companion object {
        private const val RELOAD_THROTTLE_MS = 500L
    }
}
