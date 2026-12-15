package io.github.xkkabishou.vtgoogle.config

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences

/** 设置页优先使用框架提供的跨进程偏好接口，接口不可用时使用应用私有存储并提示用户。 */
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

    var isFcmExcludeVivoPushEnabled: Boolean
        get() = prefs.getBoolean(
            VtConfig.KEY_FCM_EXCLUDE_VIVO_PUSH,
            VtConfig.DEFAULT_FCM_EXCLUDE_VIVO_PUSH
        )
        set(value) = prefs.edit().putBoolean(VtConfig.KEY_FCM_EXCLUDE_VIVO_PUSH, value).apply()

    var fcmExcludedPackages: Set<String>
        get() {
            val raw = prefs.getString(
                VtConfig.KEY_FCM_EXCLUDED_PACKAGES,
                FcmExclusionPolicy.DEFAULT_EXCLUDED_PACKAGES_SERIALIZED
            )
            return FcmExclusionPolicy.parsePackageSet(raw)
        }
        set(value) {
            prefs.edit().putString(
                VtConfig.KEY_FCM_EXCLUDED_PACKAGES,
                FcmExclusionPolicy.serializePackageSet(value)
            ).apply()
        }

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

    var isHideAbeNotificationsEnabled: Boolean
        get() = prefs.getBoolean(
            VtConfig.KEY_HIDE_ABE_NOTIFICATIONS,
            VtConfig.DEFAULT_HIDE_ABE_NOTIFICATIONS
        )
        set(value) = prefs.edit().putBoolean(VtConfig.KEY_HIDE_ABE_NOTIFICATIONS, value).apply()

    var isWalletPassNotifAutoEnabled: Boolean
        get() = prefs.getBoolean(
            VtConfig.KEY_WALLET_PASS_NOTIF_AUTO,
            VtConfig.DEFAULT_WALLET_PASS_NOTIF_AUTO
        )
        set(value) = prefs.edit().putBoolean(VtConfig.KEY_WALLET_PASS_NOTIF_AUTO, value).apply()

    var isWalletPassScreenshotAutoEnabled: Boolean
        get() = prefs.getBoolean(
            VtConfig.KEY_WALLET_PASS_SCREENSHOT_AUTO,
            VtConfig.DEFAULT_WALLET_PASS_SCREENSHOT_AUTO
        )
        set(value) = prefs.edit().putBoolean(VtConfig.KEY_WALLET_PASS_SCREENSHOT_AUTO, value).apply()

    var blockQqDozeRestore: Boolean
        get() = prefs.getBoolean(VtConfig.KEY_BLOCK_QQ_DOZE_RESTORE, false)
        set(value) = prefs.edit().putBoolean(VtConfig.KEY_BLOCK_QQ_DOZE_RESTORE, value).apply()

    val hasGmsPowerSaverConfigured: Boolean
        get() = prefs.contains(VtConfig.KEY_GMS_POWER_SAVER_ENABLED)

    var isGmsPowerSaverEnabled: Boolean
        get() = prefs.getBoolean(
            VtConfig.KEY_GMS_POWER_SAVER_ENABLED,
            VtConfig.DEFAULT_GMS_POWER_SAVER_ENABLED
        )
        set(value) = prefs.edit().putBoolean(VtConfig.KEY_GMS_POWER_SAVER_ENABLED, value).apply()

    var gmsPowerEnabledGroups: Set<String>
        get() {
            val raw = prefs.getString(
                VtConfig.KEY_GMS_POWER_GROUPS,
                GmsPowerPolicy.DEFAULT_GROUPS_SERIALIZED
            )
            return GmsPowerPolicy.parseGroupIds(raw)
        }
        set(value) {
            prefs.edit().putString(
                VtConfig.KEY_GMS_POWER_GROUPS,
                GmsPowerPolicy.serializeGroupIds(value)
            ).apply()
        }

    var isGmsPowerBootGuardInstalled: Boolean
        get() = prefs.getBoolean(VtConfig.KEY_GMS_POWER_BOOT_GUARD, false)
        set(value) = prefs.edit().putBoolean(VtConfig.KEY_GMS_POWER_BOOT_GUARD, value).apply()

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
