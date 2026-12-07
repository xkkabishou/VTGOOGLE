package io.github.vtgoogle.ui

import android.content.pm.PackageManager
import io.github.vtgoogle.config.VtConfig
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Audits and repairs existing installed apps whose `POST_PROMOTED_NOTIFICATIONS` AppOps mode
 * was forced to `ignore` by OriginOS CN ROM prior to module activation (Scheme A).
 */
object LiveUpdatesPermissionHelper {

    data class AppStatus(
        val packageName: String,
        val label: String,
        val mode: String
    )

    data class AuditResult(
        val rootAvailable: Boolean,
        val totalChecked: Int,
        val allowedCount: Int,
        val ignoredApps: List<AppStatus>
    )

    fun findDeclaredPackages(pm: PackageManager): List<Pair<String, String>> {
        val packages = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        val result = ArrayList<Pair<String, String>>()
        for (pkgInfo in packages) {
            val requested = pkgInfo.requestedPermissions ?: continue
            if (VtConfig.PERM_POST_PROMOTED_NOTIFICATIONS in requested) {
                val label = pkgInfo.applicationInfo?.loadLabel(pm)?.toString() ?: pkgInfo.packageName
                result.add(pkgInfo.packageName to label)
            }
        }
        return result.sortedBy { it.second.lowercase() }
    }

    fun auditWithRoot(pm: PackageManager): AuditResult {
        val candidates = findDeclaredPackages(pm)
        if (candidates.isEmpty()) {
            return AuditResult(rootAvailable = true, totalChecked = 0, allowedCount = 0, ignoredApps = emptyList())
        }

        val script = buildString {
            for ((pkg, _) in candidates) {
                val safePkg = pkg.replace("'", "")
                append("echo \"PKG:$safePkg:$(appops get '$safePkg' POST_PROMOTED_NOTIFICATIONS 2>/dev/null | tr '\\n' ' ')\"\n")
            }
        }

        val output = runSuCommand(script) ?: return AuditResult(
            rootAvailable = false,
            totalChecked = candidates.size,
            allowedCount = 0,
            ignoredApps = emptyList()
        )

        return parseAuditOutput(output, candidates.toMap(), candidates.size)
    }

    internal fun parseAuditOutput(
        output: String,
        labelMap: Map<String, String>,
        totalChecked: Int
    ): AuditResult {
        val ignored = ArrayList<AppStatus>()
        var allowedCount = 0

        for (line in output.lineSequence()) {
            if (!line.startsWith("PKG:")) continue
            val rest = line.removePrefix("PKG:")
            val firstColon = rest.indexOf(':')
            if (firstColon <= 0) continue
            val pkg = rest.substring(0, firstColon)
            val modeText = rest.substring(firstColon + 1).lowercase()
            if (modeText.contains("ignore") || modeText.contains("deny")) {
                ignored.add(AppStatus(pkg, labelMap[pkg] ?: pkg, "ignore"))
            } else {
                allowedCount++
            }
        }

        return AuditResult(
            rootAvailable = true,
            totalChecked = totalChecked,
            allowedCount = allowedCount,
            ignoredApps = ignored
        )
    }

    internal fun buildAllowScript(packages: List<String>): String {
        return buildString {
            for (pkg in packages) {
                val safePkg = pkg.replace("'", "")
                append("appops set --uid '$safePkg' POST_PROMOTED_NOTIFICATIONS allow\n")
                append("appops set '$safePkg' POST_PROMOTED_NOTIFICATIONS default\n")
            }
        }
    }

    fun allowPackagesWithRoot(packages: List<String>): Boolean {
        if (packages.isEmpty()) return true
        return runSuCommand(buildAllowScript(packages)) != null
    }

    private fun runSuCommand(script: String): String? {
        return runCatching {
            val process = ProcessBuilder("su", "-c", script)
                .redirectErrorStream(true)
                .start()
            val output = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            val exitCode = process.waitFor()
            if (exitCode == 0) output else null
        }.getOrNull()
    }
}
