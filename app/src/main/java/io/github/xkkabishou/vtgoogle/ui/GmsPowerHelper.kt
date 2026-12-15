package io.github.xkkabishou.vtgoogle.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import io.github.xkkabishou.vtgoogle.config.GmsPowerPolicy
import io.github.xkkabishou.vtgoogle.config.VtConfig
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

/**
 * 普通权限读取组件与系统设置的实际状态，用户确认后才通过 Root 应用或恢复，并管理对应的开机脚本。
 */
object GmsPowerHelper {

    const val SERVICE_D_DIR = "/data/adb/service.d"
    // 旧版与公开版可以同时安装，恢复时只能移除本版创建的脚本。
    const val SERVICE_D_SCRIPT_PATH = "$SERVICE_D_DIR/98_xkkabishou_vtgoogle_gms_power.sh"
    const val SUCCESS_MARKER = "VTGOOGLE_GMS_OK"

    data class GroupLiveStatus(
        val groupId: String,
        val disabledComponents: Int,
        val totalComponents: Int,
        val optimizedSettings: Int,
        val totalSettings: Int
    ) {
        val isFullyOptimized: Boolean
            get() = (totalComponents > 0 || totalSettings > 0) &&
                disabledComponents == totalComponents &&
                optimizedSettings == totalSettings
    }

    data class LiveState(
        val gmsInstalled: Boolean,
        val groupStatuses: Map<String, GroupLiveStatus>,
        val disabledComponents: Int,
        val totalComponents: Int,
        val optimizedSettings: Int,
        val totalSettings: Int
    ) {
        val fullyOptimizedGroupIds: Set<String>
            get() = groupStatuses.values
                .asSequence()
                .filter { it.isFullyOptimized }
                .mapTo(LinkedHashSet()) { it.groupId }

        fun driftCountFor(selectedGroupIds: Set<String>): Int {
            var drift = 0
            for (groupId in selectedGroupIds) {
                val status = groupStatuses[groupId] ?: continue
                drift += (status.totalComponents - status.disabledComponents).coerceAtLeast(0)
                drift += (status.totalSettings - status.optimizedSettings).coerceAtLeast(0)
            }
            return drift
        }
    }

    data class ApplyResult(
        val rootAvailable: Boolean,
        val success: Boolean,
        val bootGuardInstalled: Boolean
    )

    fun inspectLiveState(context: Context): LiveState {
        val pm = context.packageManager
        val gmsInstalled = runCatching {
            pm.getPackageInfo(VtConfig.GMS_PACKAGE, 0)
            true
        }.getOrDefault(false)

        val cr = context.contentResolver
        val statuses = LinkedHashMap<String, GroupLiveStatus>()
        var totalDisabled = 0
        var totalComponents = 0
        var totalOptimizedSettings = 0
        var totalSettings = 0

        for (group in GmsPowerPolicy.GROUPS) {
            var groupPresent = 0
            var groupDisabled = 0
            if (gmsInstalled) {
                for (suffix in group.components) {
                    val cn = ComponentName(VtConfig.GMS_PACKAGE, GmsPowerPolicy.fullClassName(suffix))
                    val state = runCatching {
                        pm.getComponentEnabledSetting(cn)
                    }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                    when (state) {
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER -> {
                            groupPresent++
                            groupDisabled++
                        }
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> {
                            groupPresent++
                        }
                        else -> {
                            if (isComponentPresent(pm, cn)) {
                                groupPresent++
                            }
                        }
                    }
                }
            }

            var groupOptSettings = 0
            for (rule in group.settings) {
                val current = when (rule.namespace) {
                    GmsPowerPolicy.SettingNamespace.GLOBAL ->
                        Settings.Global.getInt(cr, rule.key, -1)
                    GmsPowerPolicy.SettingNamespace.SECURE ->
                        Settings.Secure.getInt(cr, rule.key, -1)
                }
                if (current == rule.optimizedValue) {
                    groupOptSettings++
                }
            }

            statuses[group.id] = GroupLiveStatus(
                groupId = group.id,
                disabledComponents = groupDisabled,
                totalComponents = groupPresent,
                optimizedSettings = groupOptSettings,
                totalSettings = group.settings.size
            )
            totalDisabled += groupDisabled
            totalComponents += groupPresent
            totalOptimizedSettings += groupOptSettings
            totalSettings += group.settings.size
        }

        return LiveState(
            gmsInstalled = gmsInstalled,
            groupStatuses = statuses,
            disabledComponents = totalDisabled,
            totalComponents = totalComponents,
            optimizedSettings = totalOptimizedSettings,
            totalSettings = totalSettings
        )
    }

    internal fun buildServiceDScript(selectedGroupIds: Set<String>): String {
        val activeIds = selectedGroupIds.intersect(GmsPowerPolicy.ALL_GROUP_IDS)
        return buildString {
            appendLine("#!/system/bin/sh")
            appendLine("# 由 VTGOOGLE 管理，在开机或重新取得 Root 后应用用户所选的设置。")
            appendLine("(")
            appendLine("  i=0")
            appendLine("  while [ \"\$(getprop sys.boot_completed)\" != \"1\" ] && [ \$i -lt 30 ]; do")
            appendLine("    i=\$((i + 1))")
            appendLine("    sleep 2")
            appendLine("  done")
            appendLine("  sleep 5")
            for (group in GmsPowerPolicy.GROUPS) {
                if (group.id !in activeIds) continue
                for (suffix in group.components) {
                    appendLine("  pm disable '${GmsPowerPolicy.pmComponentArg(suffix)}' 2>/dev/null || true")
                }
                for (rule in group.settings) {
                    appendLine("  settings put ${rule.namespace.cliName} ${rule.key} ${rule.optimizedValue} 2>/dev/null || true")
                }
            }
            appendLine(") </dev/null >/dev/null 2>&1 &")
        }
    }

    internal fun buildApplyScript(enabled: Boolean, selectedGroupIds: Set<String>): String {
        val activeIds = if (enabled) {
            selectedGroupIds.intersect(GmsPowerPolicy.ALL_GROUP_IDS)
        } else {
            emptySet()
        }

        return buildString {
            for (group in GmsPowerPolicy.GROUPS) {
                val disableGroup = group.id in activeIds
                for (suffix in group.components) {
                    val arg = GmsPowerPolicy.pmComponentArg(suffix)
                    if (disableGroup) {
                        appendLine("pm disable '$arg' 2>/dev/null || true")
                    } else {
                        appendLine("pm default-state '$arg' 2>/dev/null || true")
                    }
                }
                for (rule in group.settings) {
                    val value = if (disableGroup) rule.optimizedValue else rule.restoreValue
                    appendLine("settings put ${rule.namespace.cliName} ${rule.key} $value 2>/dev/null || true")
                }
            }

            if (activeIds.isNotEmpty()) {
                appendLine("if [ -d '$SERVICE_D_DIR' ]; then")
                appendLine("  cat <<'VTGOOGLE_GMS_EOF' > '$SERVICE_D_SCRIPT_PATH'")
                append(buildServiceDScript(activeIds))
                appendLine("VTGOOGLE_GMS_EOF")
                appendLine("  chmod 0755 '$SERVICE_D_SCRIPT_PATH' 2>/dev/null || true")
                appendLine("  chown root:root '$SERVICE_D_SCRIPT_PATH' 2>/dev/null || true")
                appendLine("  echo 'BOOT_GUARD:1'")
                appendLine("else")
                appendLine("  echo 'BOOT_GUARD:0'")
                appendLine("fi")
            } else {
                appendLine("rm -f '$SERVICE_D_SCRIPT_PATH' 2>/dev/null || true")
                appendLine("echo 'BOOT_GUARD:0'")
            }

            appendLine("echo '$SUCCESS_MARKER'")
        }
    }

    fun applyWithRoot(enabled: Boolean, selectedGroupIds: Set<String>): ApplyResult {
        val script = buildApplyScript(enabled, selectedGroupIds)
        val output = runSuStdinScript(script)
            ?: return ApplyResult(rootAvailable = false, success = false, bootGuardInstalled = false)
        return ApplyResult(
            rootAvailable = true,
            success = output.contains(SUCCESS_MARKER),
            bootGuardInstalled = output.contains("BOOT_GUARD:1")
        )
    }

    private fun runSuStdinScript(script: String): String? {
        return runCatching {
            val process = ProcessBuilder("su", "-c", "sh")
                .redirectErrorStream(true)
                .start()
            process.outputStream.use { os ->
                os.write(script.toByteArray(StandardCharsets.UTF_8))
                os.flush()
            }
            val output = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            val exitCode = process.waitFor()
            if (exitCode == 0 && output.contains(SUCCESS_MARKER)) output else null
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun isComponentPresent(pm: PackageManager, cn: ComponentName): Boolean {
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or
            PackageManager.MATCH_DIRECT_BOOT_AWARE or
            PackageManager.MATCH_DIRECT_BOOT_UNAWARE
        val isReceiver = cn.className.endsWith("Receiver")
        val primaryFound = runCatching {
            if (isReceiver) pm.getReceiverInfo(cn, flags) else pm.getServiceInfo(cn, flags)
            true
        }.getOrDefault(false)
        if (primaryFound) return true
        return runCatching {
            if (isReceiver) pm.getServiceInfo(cn, flags) else pm.getReceiverInfo(cn, flags)
            true
        }.getOrDefault(false)
    }
}
