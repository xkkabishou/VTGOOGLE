package io.github.xkkabishou.vtgoogle.config

/** 仅按用户选择排除应用，避免多条推送通道产生重复通知。 */
object FcmExclusionPolicy {

    const val ACTION_VIVO_PUSH_RECEIVE = "com.vivo.pushclient.action.RECEIVE"

    val NEVER_EXCLUDE_PACKAGES: Set<String> = setOf(
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.android.vending",
        "android"
    )

    // 默认接收所有应用的 FCM。已有的用户排除设置仍优先。
    val DEFAULT_EXCLUDED_PACKAGES: Set<String> = emptySet()

    val DEFAULT_EXCLUDED_PACKAGES_SERIALIZED: String = serializePackageSet(DEFAULT_EXCLUDED_PACKAGES)

    fun parsePackageSet(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        val result = LinkedHashSet<String>()
        raw.split('\n', '\r', ',', ';').forEach { token ->
            val pkg = token.trim()
            if (pkg.isNotEmpty() && !pkg.startsWith("#") && pkg !in NEVER_EXCLUDE_PACKAGES) {
                result.add(pkg)
            }
        }
        return result
    }

    fun serializePackageSet(packages: Collection<String>): String {
        return packages
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && it !in NEVER_EXCLUDE_PACKAGES }
            .distinct()
            .sorted()
            .joinToString("\n")
    }

    fun shouldExclude(
        targetPkg: String?,
        autoExcludeVivoPush: Boolean,
        hasVivoPushReceiver: (String) -> Boolean,
        excludedPackages: Set<String>
    ): Boolean {
        if (targetPkg.isNullOrBlank()) return false
        if (targetPkg in NEVER_EXCLUDE_PACKAGES) return false
        if (targetPkg in excludedPackages) return true
        if (autoExcludeVivoPush && hasVivoPushReceiver(targetPkg)) return true
        return false
    }
}
