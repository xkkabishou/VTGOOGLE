package io.github.xkkabishou.vtgoogle

import io.github.xkkabishou.vtgoogle.config.GmsPowerPolicy
import io.github.xkkabishou.vtgoogle.ui.GmsPowerHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GmsPowerPolicyTest {

    @Test
    fun catalogCountsAndSafetyInvariants() {
        assertEquals(6, GmsPowerPolicy.GROUPS.size)
        val components = GmsPowerPolicy.allComponents()
        val settings = GmsPowerPolicy.allSettings()
        assertEquals(19, components.size)
        assertEquals(5, settings.size)

        val forbiddenTokens = listOf(
            "GcmService",
            "GoogleLocationService",
            "NetworkLocationService",
            "Wallet",
            "Chimera",
            "AuthService",
            "Integrity",
            "Autofill"
        )
        for (component in components) {
            for (token in forbiddenTokens) {
                assertFalse(
                    "Component $component must never contain $token",
                    component.contains(token, ignoreCase = true)
                )
            }
        }
    }

    @Test
    fun parseAndSerializeRoundTripFiltersUnknownTokens() {
        val serialized = GmsPowerPolicy.serializeGroupIds(
            listOf("background_scanning", "unknown_group", "personal_safety", "personal_safety")
        )
        assertEquals("personal_safety\nbackground_scanning", serialized)

        val parsed = GmsPowerPolicy.parseGroupIds("unknown_x, background_scanning\npersonal_safety")
        assertEquals(setOf("personal_safety", "background_scanning"), parsed)
    }

    @Test
    fun buildApplyScriptEnabledSubsetGeneratesSelectiveDisableAndServiceD() {
        val script = GmsPowerHelper.buildApplyScript(
            enabled = true,
            selectedGroupIds = setOf(
                GmsPowerPolicy.GROUP_PERSONAL_SAFETY,
                GmsPowerPolicy.GROUP_BACKGROUND_SCANNING
            )
        )

        assertTrue(script.contains("pm disable 'com.google.android.gms/.personalsafety.service.SndDetectionService'"))
        assertTrue(script.contains("pm default-state 'com.google.android.gms/.nearby.sharing.ReceiveSurfaceService'"))
        assertTrue(script.contains("settings put global wifi_scan_always_enabled 0"))
        assertTrue(script.contains("settings put global ble_scan_always_enabled 0"))
        assertTrue(script.contains("settings put global multi_cb 1"))
        assertTrue(script.contains(GmsPowerHelper.SERVICE_D_SCRIPT_PATH))
        assertTrue(script.contains("BOOT_GUARD:1"))
        assertTrue(script.contains(GmsPowerHelper.SUCCESS_MARKER))
    }

    @Test
    fun buildApplyScriptDisabledRestoresAllAndRemovesServiceD() {
        val script = GmsPowerHelper.buildApplyScript(
            enabled = false,
            selectedGroupIds = GmsPowerPolicy.ALL_GROUP_IDS
        )

        assertFalse(script.contains("pm disable "))
        assertTrue(script.contains("pm default-state 'com.google.android.gms/.personalsafety.service.SndDetectionService'"))
        assertTrue(script.contains("pm default-state 'com.google.android.gms/.clearcut.debug.ClearcutDebugDumpService'"))
        assertTrue(script.contains("settings put global wifi_scan_always_enabled 1"))
        assertTrue(script.contains("settings put global ble_scan_always_enabled 1"))
        assertTrue(script.contains("settings put global multi_cb 1"))
        assertTrue(script.contains("rm -f '${GmsPowerHelper.SERVICE_D_SCRIPT_PATH}'"))
        assertTrue(script.contains("BOOT_GUARD:0"))
        assertTrue(script.contains(GmsPowerHelper.SUCCESS_MARKER))
    }
}
