package io.github.xkkabishou.vtgoogle.walletpass

import io.github.xkkabishou.vtgoogle.config.VtConfig
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

class PkpassBuilderTest {

    @Test
    fun buildsValidZipWithPassJsonAndPngIcons() {
        val pass = TripPass(
            kind = PassKind.FLIGHT,
            serialNumber = "FLIGHT-MU5101-20261210-SHAPEK",
            organizationName = "中国东方航空",
            description = "航班 MU5101 上海虹桥 → 北京首都",
            originCode = "SHA",
            originLabel = "上海虹桥",
            destinationCode = "PEK",
            destinationLabel = "北京首都",
            tripNumber = "MU5101",
            departureDate = "12月10日",
            departureTime = "14:30",
            boardingTime = "13:50",
            gate = "C42",
            terminal = "T2",
            seat = "36A",
            barcode = PassBarcode(BarcodeType.QR, "M1TEST", "MU5101 · 36A")
        )

        val bytes = PkpassBuilder.build(pass)
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                entries[e.name] = zis.readBytes()
                e = zis.nextEntry
            }
        }

        assertTrue(entries.containsKey("pass.json"))
        assertTrue(entries.containsKey("icon.png"))
        assertTrue(entries.containsKey("icon@2x.png"))

        val json = String(entries["pass.json"]!!, StandardCharsets.UTF_8)
        assertTrue(json.contains("pass.${VtConfig.MODULE_PACKAGE}.trip"))
        assertTrue(json.contains("\"transitType\": \"PKTransitTypeAir\""))
        assertTrue(json.contains("\"PKBarcodeFormatQR\""))
        assertTrue(json.contains("\"C42\""))

        val pngMagic = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertArrayEquals(pngMagic, entries["icon.png"]!!.copyOfRange(0, 8))
    }

    @Test
    fun omitsBarcodeForTrainInfoPassWhenNull() {
        val pass = TripPass(
            kind = PassKind.TRAIN,
            serialNumber = "TRAIN-G1234-20261210",
            organizationName = "中国铁路 12306",
            description = "高铁 G1234 上海虹桥 → 北京南",
            originCode = "上海虹桥",
            originLabel = "上海虹桥",
            destinationCode = "北京南",
            destinationLabel = "北京南",
            tripNumber = "G1234",
            gate = "4A",
            seat = "05车12F"
        )
        val json = PkpassBuilder.buildPassJson(pass)
        assertTrue(json.contains("\"transitType\": \"PKTransitTypeTrain\""))
        assertFalse(json.contains("\"barcodes\""))
    }
}
