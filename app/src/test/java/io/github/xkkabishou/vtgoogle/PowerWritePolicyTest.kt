package io.github.xkkabishou.vtgoogle

import io.github.xkkabishou.vtgoogle.config.GmsPowerPolicy
import io.github.xkkabishou.vtgoogle.config.PowerWritePolicy
import io.github.xkkabishou.vtgoogle.config.VtConfig
import org.junit.Assert.*
import org.junit.Test

class PowerWritePolicyTest {
    private val gms = VtConfig.GMS_PACKAGE
    private val name = "$gms.nearby.sharing.ReceiveSurfaceService"

    @Test fun protectsOnlyManagedComponentsForOwner() {
        for (group in GmsPowerPolicy.GROUPS) for (suffix in group.components) {
            for (state in 0..1) {
                assertEquals(group.id, PowerWritePolicy.componentGroup(gms, 0, gms, gms + suffix, state))
            }
        }
        assertNull(PowerWritePolicy.componentGroup(gms, 0, gms, "$gms.gcm.GcmService", 1))
        assertNull(PowerWritePolicy.componentGroup(gms, 0, gms, null, 1))
        assertNull(PowerWritePolicy.componentGroup("root", 0, gms, name, 1))
        assertNull(PowerWritePolicy.componentGroup(gms, 10, gms, name, 1))
        assertNull(PowerWritePolicy.componentGroup(gms, 0, "other", name, 1))
        assertNull(PowerWritePolicy.componentGroup(gms, 0, gms, name, 2))
    }

    @Test fun leavesUnrelatedSettingsAndManualChangesAlone() {
        val key = "send_action_app_error"
        assertTrue(PowerWritePolicy.isErrorReportingWrite(gms, 0, key, "1"))
        assertFalse(PowerWritePolicy.isErrorReportingWrite("root", 0, key, "1"))
        assertFalse(PowerWritePolicy.isErrorReportingWrite(gms, 10, key, "1"))
        assertFalse(PowerWritePolicy.isErrorReportingWrite(gms, 0, "multi_cb", "1"))
        assertFalse(PowerWritePolicy.isErrorReportingWrite(gms, 0, key, "0"))
    }

    @Test fun onlyPemRestoringQqIsTargeted() {
        val batch = listOf("com.tencent.mm", PowerWritePolicy.QQ)
        assertTrue(PowerWritePolicy.isQqRestore("com.vivo.pem", batch))
        assertTrue(PowerWritePolicy.isQqRestore("com.pemPieProcess", batch))
        assertFalse(PowerWritePolicy.isQqRestore("com.android.settings", batch))
        assertFalse(PowerWritePolicy.isQqRestore("android", batch))
        assertFalse(PowerWritePolicy.isQqRestore("com.vivo.pem", batch.take(1)))
    }
}
