package io.github.xkkabishou.vtgoogle

import io.github.xkkabishou.vtgoogle.ui.LiveUpdatesPermissionHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveUpdatesPermissionHelperTest {

    @Test
    fun buildAllowScript_targetsUidAndClearsPackageOverride() {
        val script = LiveUpdatesPermissionHelper.buildAllowScript(
            listOf("com.grabtaxi.passenger", "bad'pkg")
        )
        val lines = script.trimEnd().lines()
        assertEquals(
            listOf(
                "appops set --uid 'com.grabtaxi.passenger' POST_PROMOTED_NOTIFICATIONS allow",
                "appops set 'com.grabtaxi.passenger' POST_PROMOTED_NOTIFICATIONS default",
                "appops set --uid 'badpkg' POST_PROMOTED_NOTIFICATIONS allow",
                "appops set 'badpkg' POST_PROMOTED_NOTIFICATIONS default"
            ),
            lines
        )
    }

    @Test
    fun parseAuditOutput_detectsUidIgnoreEvenWhenPackageModeIsAllow() {
        val output = """
            PKG:com.grabtaxi.passenger:Uid mode: POST_PROMOTED_NOTIFICATIONS: ignore  POST_PROMOTED_NOTIFICATIONS: allow
            PKG:com.google.android.apps.maps:Uid mode: POST_PROMOTED_NOTIFICATIONS: allow
            PKG:com.openai.chatgpt:No operations. Default mode: default
        """.trimIndent()

        val labels = mapOf(
            "com.grabtaxi.passenger" to "Grab",
            "com.google.android.apps.maps" to "Maps",
            "com.openai.chatgpt" to "ChatGPT"
        )

        val result = LiveUpdatesPermissionHelper.parseAuditOutput(output, labels, totalChecked = 3)
        assertTrue(result.rootAvailable)
        assertEquals(3, result.totalChecked)
        assertEquals(2, result.allowedCount)
        assertEquals(1, result.ignoredApps.size)
        assertEquals("com.grabtaxi.passenger", result.ignoredApps[0].packageName)
        assertEquals("Grab", result.ignoredApps[0].label)
        assertEquals("ignore", result.ignoredApps[0].mode)
    }
}
