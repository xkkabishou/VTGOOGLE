package io.github.xkkabishou.vtgoogle

import io.github.xkkabishou.vtgoogle.config.VtConfig
import io.github.xkkabishou.vtgoogle.ui.GmsPowerHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** 公开版与旧版可同时安装，入口、运行状态及脚本的归属必须清晰。 */
class PublicPackageTest {
    private val packageName = "io.github.xkkabishou.vtgoogle"

    @Test fun configurationAndEntryUseThePublishedId() {
        assertEquals(packageName, BuildConfig.APPLICATION_ID)
        assertEquals(packageName, VtConfig.MODULE_PACKAGE)
        assertEquals("$packageName.hook.", VtConfig.HOOK_STATUS_FEATURE_PREFIX)
        val entry = File("src/main/assets/xposed_init").readText().trim()
        assertEquals("$packageName.xposed.VtGoogleEntry", entry)
        val rules = File("proguard-rules.pro").readText()
        for (name in listOf(
            "xposed.VtGoogleEntry", "xposed.ModuleStatus",
            "walletpass.TripNotificationListenerService", "walletpass.PassImportActivity",
            "ui.GmsPowerReapplyReceiver"
        )) {
            assertTrue(name, rules.contains("-keep class $packageName.$name {"))
        }
    }

    @Test fun scopeContainsOnlyTheFiveHosts() {
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/values/arrays.xml"))
        val items = xml.getElementsByTagName("item")
        val scopes = (0 until items.length).map { items.item(it).textContent.trim() }
        assertEquals(5, scopes.size)
        assertEquals(setOf("android", "com.google.android.gms", "com.vivo.upslide", "com.android.systemui", "com.vivo.systemuiplugin"), scopes.toSet())
    }

    @Test fun passProviderUsesPrivateAuthorityAndOnlyExposesThePassCache() {
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val manifest = parser.parse(File("src/main/AndroidManifest.xml"))
        val provider = manifest.getElementsByTagName("provider").item(0).attributes
        val authority = provider.getNamedItem("android:authorities").nodeValue
        assertEquals("$packageName.passprovider", authority.replace("\${applicationId}", BuildConfig.APPLICATION_ID))
        assertEquals("false", provider.getNamedItem("android:exported").nodeValue)
        val paths = parser.parse(File("src/main/res/xml/pass_file_paths.xml"))
        val children = paths.documentElement.getElementsByTagName("*")
        assertEquals(1, children.length)
        assertEquals("cache-path", children.item(0).nodeName)
        assertEquals("passes/", children.item(0).attributes.getNamedItem("path").nodeValue)
    }

    @Test fun restoreTargetsOnlyThePublicPersistenceScript() {
        assertEquals("/data/adb/service.d/98_xkkabishou_vtgoogle_gms_power.sh", GmsPowerHelper.SERVICE_D_SCRIPT_PATH)
    }
}
