package io.github.xkkabishou.vtgoogle.config

/** 只约束已确认的后台回写，保留用户手动修改、其他用户和同批次其他应用。 */
object PowerWritePolicy {
    const val QQ = "com.tencent.mobileqq"
    private val componentGroups = GmsPowerPolicy.GROUPS.flatMap { group ->
        group.components.map { GmsPowerPolicy.fullClassName(it) to group.id }
    }.toMap()

    fun componentGroup(caller: String?, user: Int, pkg: String?, name: String?, state: Int): String? {
        if (caller != VtConfig.GMS_PACKAGE || user != 0 || pkg != VtConfig.GMS_PACKAGE) return null
        // 默认态也会使清单中默认启用的组件恢复运行。
        if (state != 0 && state != 1) return null
        return componentGroups[name]
    }

    fun isErrorReportingWrite(caller: String?, user: Int, key: String?, value: String?): Boolean =
        caller == VtConfig.GMS_PACKAGE && user == 0 && key == "send_action_app_error" && value == "1"

    fun isQqRestore(caller: String?, packages: List<*>): Boolean =
        (caller == "com.vivo.pem" || caller == "com.pemPieProcess") && QQ in packages
}
