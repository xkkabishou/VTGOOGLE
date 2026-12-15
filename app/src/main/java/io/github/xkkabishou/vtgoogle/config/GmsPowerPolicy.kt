package io.github.xkkabishou.vtgoogle.config

/**
 * 维护可选的 Google Play 服务后台组件、扫描和诊断设置。
 * 按功能分组，便于分别启用和恢复。
 */
object GmsPowerPolicy {

    enum class SettingNamespace(val cliName: String) {
        GLOBAL("global"),
        SECURE("secure")
    }

    data class SystemSettingRule(
        val namespace: SettingNamespace,
        val key: String,
        val optimizedValue: Int,
        val restoreValue: Int
    )

    data class RuleGroup(
        val id: String,
        val components: List<String>,
        val settings: List<SystemSettingRule>
    )

    const val GROUP_PERSONAL_SAFETY = "personal_safety"
    const val GROUP_FIND_HUB_OFFLINE = "find_hub_offline"
    const val GROUP_NEARBY_SHARING = "nearby_sharing"
    const val GROUP_EXTRA_SENSORS_TETHER = "extra_sensors_tether"
    const val GROUP_TELEMETRY_DIAGNOSTICS = "telemetry_diagnostics"
    const val GROUP_BACKGROUND_SCANNING = "background_scanning"

    val GROUPS: List<RuleGroup> = listOf(
        RuleGroup(
            id = GROUP_PERSONAL_SAFETY,
            components = listOf(
                ".personalsafety.service.SndDetectionService",
                ".personalsafety.service.PersonalSafetyService",
                ".personalsafety.service.PSAService"
            ),
            settings = emptyList()
        ),
        RuleGroup(
            id = GROUP_FIND_HUB_OFFLINE,
            components = listOf(
                ".findmydevice.spot.bleadvertising.OfflineBeaconService_Persistent"
            ),
            settings = emptyList()
        ),
        RuleGroup(
            id = GROUP_NEARBY_SHARING,
            components = listOf(
                ".nearby.discovery.service.DiscoveryService",
                ".nearby.presence.service.LifeCycleService",
                ".nearby.sharing.ReceiveSurfaceService",
                ".nearby.sharing.SendSurfaceService"
            ),
            settings = emptyList()
        ),
        RuleGroup(
            id = GROUP_EXTRA_SENSORS_TETHER,
            components = listOf(
                ".motionsicknessassist.persistent.MotionSicknessAssistPersistentService",
                ".home.wifipresence.WifiPresencePersistentService",
                ".magictether.service.TetherService",
                ".magictether.wifisync.WifiSyncService"
            ),
            settings = emptyList()
        ),
        RuleGroup(
            id = GROUP_TELEMETRY_DIAGNOSTICS,
            components = listOf(
                ".usagereporting.service.UsageReportingIntentService",
                ".common.stats.StatsUploadService",
                ".common.stats.GmsCoreStatsService",
                ".stats.PlatformStatsCollectorService",
                ".stats.service.DropBoxEntryAddedReceiver",
                ".stats.service.DropBoxEntryAddedService",
                ".clearcut.debug.ClearcutDebugDumpService"
            ),
            settings = listOf(
                SystemSettingRule(SettingNamespace.GLOBAL, "multi_cb", optimizedValue = 0, restoreValue = 1),
                SystemSettingRule(SettingNamespace.SECURE, "send_action_app_error", optimizedValue = 0, restoreValue = 1),
                SystemSettingRule(SettingNamespace.GLOBAL, "send_action_app_error", optimizedValue = 0, restoreValue = 1)
            )
        ),
        RuleGroup(
            id = GROUP_BACKGROUND_SCANNING,
            components = emptyList(),
            settings = listOf(
                SystemSettingRule(SettingNamespace.GLOBAL, "wifi_scan_always_enabled", optimizedValue = 0, restoreValue = 1),
                SystemSettingRule(SettingNamespace.GLOBAL, "ble_scan_always_enabled", optimizedValue = 0, restoreValue = 1)
            )
        )
    )

    val ALL_GROUP_IDS: Set<String> = GROUPS.mapTo(LinkedHashSet()) { it.id }

    val DEFAULT_GROUPS_SERIALIZED: String = serializeGroupIds(ALL_GROUP_IDS)

    fun allComponents(): List<String> = GROUPS.flatMap { it.components }

    fun allSettings(): List<SystemSettingRule> = GROUPS.flatMap { it.settings }

    fun fullClassName(componentSuffix: String): String = VtConfig.GMS_PACKAGE + componentSuffix

    fun pmComponentArg(componentSuffix: String): String = "${VtConfig.GMS_PACKAGE}/$componentSuffix"

    fun parseGroupIds(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        val tokens = raw.split('\n', '\r', ',', ';')
            .mapTo(HashSet()) { it.trim() }
        val result = LinkedHashSet<String>()
        for (group in GROUPS) {
            if (group.id in tokens) {
                result.add(group.id)
            }
        }
        return result
    }

    fun serializeGroupIds(ids: Collection<String>): String {
        val selected = ids.mapTo(HashSet()) { it.trim() }
        return GROUPS
            .asSequence()
            .map { it.id }
            .filter { it in selected }
            .joinToString("\n")
    }
}
