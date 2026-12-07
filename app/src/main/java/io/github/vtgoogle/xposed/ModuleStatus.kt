package io.github.vtgoogle.xposed

import androidx.annotation.Keep

/**
 * Self-hooked status probe read by the settings UI to confirm that Xposed/Vector/LSPosed
 * has injected this module into its own process.
 */
@Keep
object ModuleStatus {
    private const val SENTINEL_PROP = "io.github.vtgoogle.sentinel"

    @JvmStatic
    fun isModuleActive(): Boolean {
        return System.getProperty(SENTINEL_PROP) == "1"
    }

    @JvmStatic
    fun getActiveVersion(): String {
        return System.getProperty("io.github.vtgoogle.active_version").orEmpty()
    }
}
