package io.github.xkkabishou.vtgoogle.config

import io.github.xkkabishou.vtgoogle.BuildConfig

/** 设置页与框架钩子共享的配置键、默认值和功能标识。 */
object VtConfig {
    const val MODULE_PACKAGE = BuildConfig.APPLICATION_ID
    const val PREFS_NAME = "vtgoogle_prefs"
    const val HOOK_STATUS_FEATURE_PREFIX = "$MODULE_PACKAGE.hook."

    // 目标应用和活动。
    const val ANDROID_PACKAGE = "android"
    const val UPSLIDE_PACKAGE = "com.vivo.upslide"
    const val SYSTEMUI_PACKAGE = "com.android.systemui"
    const val SYSTEMUI_PLUGIN_PACKAGE = "com.vivo.systemuiplugin"
    const val ABE_PACKAGE = "com.vivo.abe"
    const val GMS_PACKAGE = "com.google.android.gms"
    const val WALLET_PACKAGE = "com.google.android.apps.walletnfcrel"
    const val WALLET_ACTIVITY = "com.google.commerce.tapandpay.android.wallet.WalletActivity"
    const val CONTEXTUAL_SEARCH_PACKAGE = "com.google.android.googlequicksearchbox"
    const val CONTEXTUAL_SEARCH_ACTION = "android.app.contextualsearch.action.LAUNCH_CONTEXTUAL_SEARCH"
    const val BARD_PACKAGE = "com.google.android.apps.bard"
    const val CLASH_PACKAGE = "com.follow.clash"

    // 系统特性。
    const val FEATURE_CN_GOOGLE = "cn.google.services"
    const val FEATURE_GOOGLE_EXPERIENCE = "com.google.android.feature.GOOGLE_EXPERIENCE"
    const val FEATURE_CONTEXTUAL_SEARCH = "com.google.android.feature.CONTEXTUAL_SEARCH"

    // 实时更新相关的操作码与权限。
    const val OP_POST_PROMOTED_NOTIFICATIONS = 163
    const val PERM_POST_PROMOTED_NOTIFICATIONS = "android.permission.POST_PROMOTED_NOTIFICATIONS"

    // 配置键。
    const val KEY_FEATURE_RESTORE = "feature_restore"
    const val KEY_POWER_DOUBLE_TAP_MODE = "power_double_tap_mode"
    const val KEY_POWER_DOUBLE_TAP_CUSTOM_PKG = "power_double_tap_custom_pkg"
    const val KEY_POWER_LONG_PRESS_GEMINI = "power_long_press_gemini"
    const val KEY_NAV_BAR_CIRCLE_SEARCH = "nav_bar_circle_search"
    const val KEY_NAV_BAR_SETTLE_DELAY_MS = "nav_bar_settle_delay_ms"
    const val KEY_DISABLE_SEC_IME = "disable_sec_ime"
    const val KEY_UNLOCK_FCM = "unlock_fcm"
    const val KEY_FCM_EXCLUDE_VIVO_PUSH = "fcm_exclude_vivo_push"
    const val KEY_FCM_EXCLUDED_PACKAGES = "fcm_excluded_packages"
    const val KEY_UNLOCK_LIVE_UPDATES = "unlock_live_updates"
    const val KEY_ANDROID_AUTO_HANDSHAKE = "android_auto_handshake"
    const val KEY_HIDE_ABE_NOTIFICATIONS = "hide_abe_notifications"
    const val KEY_WALLET_PASS_NOTIF_AUTO = "wallet_pass_notif_auto"
    const val KEY_WALLET_PASS_SCREENSHOT_AUTO = "wallet_pass_screenshot_auto"
    const val KEY_BLOCK_QQ_DOZE_RESTORE = "block_qq_doze_restore"
    const val KEY_GMS_POWER_SAVER_ENABLED = "gms_power_saver_enabled"
    const val KEY_GMS_POWER_GROUPS = "gms_power_groups"
    const val KEY_GMS_POWER_BOOT_GUARD = "gms_power_boot_guard"

    // 电源键双击模式。
    const val MODE_WALLET = "wallet"
    const val MODE_CUSTOM = "custom"
    const val MODE_OFF = "off"

    // 初始默认值。
    const val DEFAULT_FEATURE_RESTORE = true
    const val DEFAULT_POWER_DOUBLE_TAP_MODE = MODE_WALLET
    const val DEFAULT_POWER_DOUBLE_TAP_CUSTOM_PKG = ""
    const val DEFAULT_POWER_LONG_PRESS_GEMINI = true
    const val DEFAULT_NAV_BAR_CIRCLE_SEARCH = true
    const val DEFAULT_NAV_BAR_SETTLE_DELAY_MS = 60
    const val MIN_SETTLE_DELAY_MS = 0
    const val MAX_SETTLE_DELAY_MS = 150
    const val DEFAULT_DISABLE_SEC_IME = true
    const val DEFAULT_UNLOCK_FCM = true
    const val DEFAULT_FCM_EXCLUDE_VIVO_PUSH = false
    const val DEFAULT_UNLOCK_LIVE_UPDATES = true
    const val DEFAULT_ANDROID_AUTO_HANDSHAKE = false
    const val DEFAULT_HIDE_ABE_NOTIFICATIONS = false
    const val DEFAULT_WALLET_PASS_NOTIF_AUTO = false
    const val DEFAULT_WALLET_PASS_SCREENSHOT_AUTO = false
    const val DEFAULT_GMS_POWER_SAVER_ENABLED = false

    object HookIds {
        const val SYSTEM_FEATURES = "system_features"
        const val POWER_INPUT_POLICY = "power_input_policy"
        const val POWER_PWM = "power_pwm"
        const val POWER_GESTURE_LAUNCHER = "power_gesture_launcher"
        const val SEC_IME = "sec_ime"
        const val CONTEXTUAL_SEARCH = "contextual_search"
        const val FCM_PUSH = "fcm_push"
        const val FCM_DISPATCH = "fcm_dispatch"
        const val FCM_RECLAIM = "fcm_reclaim"
        const val GMAIL_FCM_SYNC = "gmail_fcm_sync"
        const val LIVE_UPDATES = "live_updates"
        const val LIVE_UPDATES_INSTALL_GUARD = "live_updates_install_guard"
        const val ANDROID_AUTO = "android_auto"

        const val GMS_COMPONENTS = "gms_components"
        const val GMS_REPORTING = "gms_reporting"
        const val QQ_DOZE = "qq_doze"

        val ALL = listOf(
            SYSTEM_FEATURES,
            POWER_INPUT_POLICY,
            POWER_PWM,
            POWER_GESTURE_LAUNCHER,
            SEC_IME,
            CONTEXTUAL_SEARCH,
            FCM_PUSH,
            GMAIL_FCM_SYNC,
            FCM_DISPATCH,
            FCM_RECLAIM,
            LIVE_UPDATES,
            LIVE_UPDATES_INSTALL_GUARD,
            GMS_COMPONENTS,
            GMS_REPORTING,
            QQ_DOZE,
            ANDROID_AUTO
        )
    }
}
