package io.github.vtgoogle.config

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences

/**
 * UI-side SharedPreferences wrapper that prefers MODE_WORLD_READABLE (provided by
 * LSPosed/Vector's New XSharedPreferences) and gracefully falls back to MODE_PRIVATE.
 */
class PrefsStore(context: Context) {

    val isWorldReadableActive: Boolean
    private val prefs: SharedPreferences

    init {
        val (resolvedPrefs, worldReadable) = openPreferences(context.applicationContext)
        prefs = resolvedPrefs
        isWorldReadableActive = worldReadable
    }

    var isFeatureRestoreEnabled: Boolean
        get() = prefs.getBoolean(VtConfig.KEY_FEATURE_RESTORE, VtConfig.DEFAULT_FEATURE_RESTORE)
        set(value) = prefs.edit().putBoolean(VtConfig.KEY_FEATURE_RESTORE, value).apply()

    var powerDoubleTapMode: String
        get() = prefs.getString(
            VtConfig.KEY_POWER_DOUBLE_TAP_MODE,
            VtConfig.DEFAULT_POWER_DOUBLE_TAP_MODE
        ) ?: VtConfig.DEFAULT_POWER_DOUBLE_TAP_MODE
        set(value) = prefs.edit().putString(VtConfig.KEY_POWER_DOUBLE_TAP_MODE, value).apply()

    var powerDoubleTapCustomPkg: String
        get() = prefs.getString(
            VtConfig.KEY_POWER_DOUBLE_TAP_CUSTOM_PKG,
            VtConfig.DEFAULT_POWER_DOUBLE_TAP_CUSTOM_PKG
        ).orEmpty()
        set(value) = prefs.edit().putString(VtConfig.KEY_POWER_DOUBLE_TAP_CUSTOM_PKG, value).apply()

    var isPowerLongPressGeminiEnabled: Boolean
        get() = prefs.getBoolean(
            VtConfig.KEY_POWER_LONG_PRESS_GEMINI,
            VtConfig.DEFAULT_POWER_LONG_PRESS_GEMINI
        )
        set(value) = prefs.edit().putBoolean(VtConfig.KEY_POWER_LONG_PRESS_GEMINI, value).apply()

    var isNavBarCircleSearchEnabled: Boolean
        get() = prefs.getBoolean(
            VtConfig.KEY_NAV_BAR_CIRCLE_SEARCH,
            VtConfig.DEFAULT_NAV_BAR_CIRCLE_SEARCH
        )
        set(value) = prefs.edit().putBoolean(VtConfig.KEY_NAV_BAR_CIRCLE_SEARCH, value).apply()

    var navBarSettleDelayMs: Int
        get() = prefs.getInt(
            VtConfig.KEY_NAV_BAR_SETTLE_DELAY_MS,
            VtConfig.DEFAULT_NAV_BAR_SETTLE_DELAY_MS
        ).coerceIn(VtConfig.MIN_SETTLE_DELAY_MS, VtConfig.MAX_SETTLE_DELAY_MS)
        set(value) = prefs.edit().putInt(
            VtConfig.KEY_NAV_BAR_SETTLE_DELAY_MS,
            value.coerceIn(VtConfig.MIN_SETTLE_DELAY_MS, VtConfig.MAX_SETTLE_DELAY_MS)
        ).apply()

    var isDisableSecImeEnabled: Boolean
        get() = prefs.getBoolean(VtConfig.KEY_DISABLE_SEC_IME, VtConfig.DEFAULT_DISABLE_SEC_IME)
        set(value) = prefs.edit().putBoolean(VtConfig.KEY_DISABLE_SEC_IME, value).apply()

    var isUnlockFcmEnabled: Boolean
        get() = prefs.getBoolean(VtConfig.KEY_UNLOCK_FCM, VtConfig.DEFAULT_UNLOCK_FCM)
        set(value) = prefs.edit().putBoolean(VtConfig.KEY_UNLOCK_FCM, value).apply()

    var isUnlockLiveUpdatesEnabled: Boolean
        get() = prefs.getBoolean(
            VtConfig.KEY_UNLOCK_LIVE_UPDATES,
            VtConfig.DEFAULT_UNLOCK_LIVE_UPDATES
        )
        set(value) = prefs.edit().putBoolean(VtConfig.KEY_UNLOCK_LIVE_UPDATES, value).apply()

    var isAndroidAutoHandshakeEnabled: Boolean
        get() = prefs.getBoolean(
            VtConfig.KEY_ANDROID_AUTO_HANDSHAKE,
            VtConfig.DEFAULT_ANDROID_AUTO_HANDSHAKE
        )
        set(value) = prefs.edit().putBoolean(VtConfig.KEY_ANDROID_AUTO_HANDSHAKE, value).apply()

    private companion object {
        @Suppress("DEPRECATION")
        @SuppressLint("WorldReadableFiles")
        private fun openPreferences(context: Context): Pair<SharedPreferences, Boolean> {
            return try {
                val p = context.getSharedPreferences(VtConfig.PREFS_NAME, Context.MODE_WORLD_READABLE)
                p to true
            } catch (_: SecurityException) {
                context.getSharedPreferences(VtConfig.PREFS_NAME, Context.MODE_PRIVATE) to false
            }
        }
    }
}
