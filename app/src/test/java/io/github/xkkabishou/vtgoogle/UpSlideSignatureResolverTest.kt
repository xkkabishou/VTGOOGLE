package io.github.xkkabishou.vtgoogle

import io.github.xkkabishou.vtgoogle.config.VtConfig
import io.github.xkkabishou.vtgoogle.dex.DexParser
import io.github.xkkabishou.vtgoogle.dex.UpSlideSignatureResolver
import io.github.xkkabishou.vtgoogle.dex.UpSlideSignatures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class UpSlideSignatureResolverTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun resolveRealUpSlideApk_matchesAll15SymbolsAndCaches() {
        val candidates = listOf(
            File("../../work/framework/UpSlide.apk"),
            File("../work/framework/UpSlide.apk")
        )
        val apkFile = candidates.firstOrNull { it.isFile }
        assumeTrue("Local UpSlide.apk not present (expected in CI); skipping", apkFile != null)

        val resolved = UpSlideSignatureResolver.resolve(apkFile!!.absolutePath)
        println(
            "Resolved UpSlide.apk in ${resolved.resolveTimeMs}ms: " +
                "${resolved.matchedCount}/${resolved.totalCount}"
        )

        assertTrue(resolved.isCoreReady)
        assertTrue(resolved.isFullyResolved)
        assertEquals(15, resolved.matchedCount)

        assertEquals(
            "com.vivo.upslide.navigation.sideslide.CopilotEventProcess\$1",
            resolved.longClickRunnableClass
        )
        assertEquals(
            "com.vivo.upslide.navigation.sideslide.CopilotEventProcess\$2",
            resolved.fallbackRunnableClass
        )
        assertEquals(
            "com.vivo.upslide.navigation.sideslide.CopilotEventProcess",
            resolved.copilotEventProcessClass
        )
        assertEquals("F", resolved.setInCopilotProcessMethod)
        assertEquals(
            "com.vivo.upslide.navigation.sideslide.SideSlideEventProcess",
            resolved.sideSlideProcessClass
        )
        assertEquals("V", resolved.sideSlideTrueMethod)
        assertEquals("R", resolved.sideSlideFalseMethod)
        assertEquals(
            "com.vivo.upslide.dependency.VivoLauncherHelper",
            resolved.launcherHelperClass
        )
        assertEquals("k", resolved.launcherGetInstanceMethod)
        assertEquals("j", resolved.cancelRecentAnimationMethod)
        assertEquals("v", resolved.onSideSlipStatusChangedMethod)
        assertEquals(
            "com.vivo.upslide.utils.CopilotTriggerStatusManager",
            resolved.statusManagerClass
        )
        assertEquals("j", resolved.isTriggerCopilotSwitchOnMethod)
        assertEquals(
            "com.vivo.upslide.navigation.utils.CircleSearchUtils",
            resolved.circleSearchUtilsClass
        )
        assertEquals("a", resolved.isCircleSearchEnabledMethod)

        val cacheFile = tempFolder.newFile("upslide_cache.properties").apply { delete() }
        val first = UpSlideSignatureResolver.resolveWithCache(apkFile.absolutePath, cacheFile)
        assertFalse(first.fromCache)
        assertTrue(cacheFile.isFile)

        val second = UpSlideSignatureResolver.resolveWithCache(apkFile.absolutePath, cacheFile)
        assertTrue(second.fromCache)
        assertEquals(first.matchedCount, second.matchedCount)
        assertEquals(first.longClickRunnableClass, second.longClickRunnableClass)
        assertEquals(first.sideSlideTrueMethod, second.sideSlideTrueMethod)
    }

    @Test
    fun signaturesPropertiesRoundTrip_preservesAllFields() {
        val original = UpSlideSignatures(
            apkFingerprint = "/system/priv-app/UpSlide/UpSlide.apk|12345|67890|v1",
            longClickRunnableClass = "a.b\$1",
            fallbackRunnableClass = "a.b\$2",
            copilotEventProcessClass = "a.b",
            setInCopilotProcessMethod = "F",
            sideSlideProcessClass = "a.c",
            sideSlideTrueMethod = "V",
            sideSlideFalseMethod = "R",
            launcherHelperClass = "a.d",
            launcherGetInstanceMethod = "k",
            cancelRecentAnimationMethod = "j",
            onSideSlipStatusChangedMethod = "v",
            statusManagerClass = "a.e",
            isTriggerCopilotSwitchOnMethod = "j",
            circleSearchUtilsClass = "a.f",
            isCircleSearchEnabledMethod = "a",
            resolveTimeMs = 42L,
            fromCache = false
        )

        val serialized = original.toPropertiesString()
        val restored = UpSlideSignatures.fromPropertiesString(serialized, markFromCache = true)

        assertTrue(restored.fromCache)
        assertEquals(original.apkFingerprint, restored.apkFingerprint)
        assertEquals(original.longClickRunnableClass, restored.longClickRunnableClass)
        assertEquals(original.fallbackRunnableClass, restored.fallbackRunnableClass)
        assertEquals(original.copilotEventProcessClass, restored.copilotEventProcessClass)
        assertEquals(original.setInCopilotProcessMethod, restored.setInCopilotProcessMethod)
        assertEquals(original.sideSlideProcessClass, restored.sideSlideProcessClass)
        assertEquals(original.sideSlideTrueMethod, restored.sideSlideTrueMethod)
        assertEquals(original.sideSlideFalseMethod, restored.sideSlideFalseMethod)
        assertEquals(original.launcherHelperClass, restored.launcherHelperClass)
        assertEquals(original.launcherGetInstanceMethod, restored.launcherGetInstanceMethod)
        assertEquals(original.cancelRecentAnimationMethod, restored.cancelRecentAnimationMethod)
        assertEquals(original.onSideSlipStatusChangedMethod, restored.onSideSlipStatusChangedMethod)
        assertEquals(original.statusManagerClass, restored.statusManagerClass)
        assertEquals(original.isTriggerCopilotSwitchOnMethod, restored.isTriggerCopilotSwitchOnMethod)
        assertEquals(original.circleSearchUtilsClass, restored.circleSearchUtilsClass)
        assertEquals(original.isCircleSearchEnabledMethod, restored.isCircleSearchEnabledMethod)
        assertEquals(42L, restored.resolveTimeMs)
        assertEquals(15, restored.matchedCount)
        assertTrue(restored.isFullyResolved)
    }

    @Test
    fun dexParserHelpersAndDefaults_areValid() {
        assertEquals(256, DexParser.OPCODE_LENGTHS.size)
        assertEquals(
            "com.vivo.upslide.navigation.sideslide.CopilotEventProcess\$1",
            DexParser.descriptorToClassName(
                "Lcom/vivo/upslide/navigation/sideslide/CopilotEventProcess\$1;"
            )
        )

        val (v1, next1) = DexParser.readUleb128(byteArrayOf(0x05, 0x00), 0)
        assertEquals(5, v1)
        assertEquals(1, next1)

        val (v2, next2) = DexParser.readUleb128(byteArrayOf(0x80.toByte(), 0x01), 0)
        assertEquals(128, v2)
        assertEquals(2, next2)

        assertFalse(VtConfig.DEFAULT_ANDROID_AUTO_HANDSHAKE)
        assertEquals(60, VtConfig.DEFAULT_NAV_BAR_SETTLE_DELAY_MS)
        assertEquals(VtConfig.MODE_WALLET, VtConfig.DEFAULT_POWER_DOUBLE_TAP_MODE)
        assertTrue(VtConfig.DEFAULT_UNLOCK_LIVE_UPDATES)
    }
}
