package io.github.xkkabishou.vtgoogle.xposed

import androidx.annotation.Keep
import io.github.xkkabishou.vtgoogle.config.VtConfig

/** 设置页读取由框架在模块进程内提供的激活状态与版本。 */
@Keep
object ModuleStatus {
    private const val SENTINEL_PROP = "${VtConfig.MODULE_PACKAGE}.sentinel"

    @JvmStatic
    fun isModuleActive(): Boolean {
        return System.getProperty(SENTINEL_PROP) == "1"
    }

    @JvmStatic
    fun getActiveVersion(): String {
        return System.getProperty("${VtConfig.MODULE_PACKAGE}.active_version").orEmpty()
    }
}
