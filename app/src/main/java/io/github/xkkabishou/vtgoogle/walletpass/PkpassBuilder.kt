package io.github.xkkabishou.vtgoogle.walletpass

import io.github.xkkabishou.vtgoogle.config.VtConfig
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 在 JVM 中生成未签名的 .pkpass 文件，交给 Google 钱包的原生导入界面处理。
 */
object PkpassBuilder {

    fun build(pass: TripPass): ByteArray {
        val jsonBytes = buildPassJson(pass).toByteArray(StandardCharsets.UTF_8)
        val iconBytes = makeSolidPng(64, 64, pass.brandRgb)

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("pass.json"))
            zos.write(jsonBytes)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("icon.png"))
            zos.write(iconBytes)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("icon@2x.png"))
            zos.write(iconBytes)
            zos.closeEntry()
        }
        return baos.toByteArray()
    }

    fun buildPassJson(pass: TripPass): String {
        val (r, g, b) = pass.brandRgb
        val transitType = if (pass.kind == PassKind.TRAIN) "PKTransitTypeTrain" else "PKTransitTypeAir"

        val headerFields = mutableListOf<Field>()
        if (pass.gate.isNotEmpty()) {
            val label = if (pass.kind == PassKind.TRAIN) "检票口" else "登机口"
            headerFields += Field("gate", label, pass.gate)
        }
        val topTime = pass.boardingTime.ifEmpty { pass.departureTime }
        if (topTime.isNotEmpty()) {
            val label = if (pass.boardingTime.isNotEmpty() && pass.kind == PassKind.FLIGHT) "登机时间" else "发车时间"
            headerFields += Field("topTime", if (pass.kind == PassKind.FLIGHT && pass.boardingTime.isEmpty()) "起飞" else label, topTime)
        }

        val primaryFields = listOf(
            Field("origin", pass.originLabel, pass.originCode),
            Field("destination", pass.destinationLabel, pass.destinationCode)
        )

        val secondaryFields = mutableListOf<Field>()
        val tripLabel = if (pass.kind == PassKind.TRAIN) "车次" else "航班"
        secondaryFields += Field("tripNumber", tripLabel, pass.tripNumber)
        if (pass.seat.isNotEmpty()) secondaryFields += Field("seat", "座位", pass.seat)
        if (pass.checkInCounter.isNotEmpty()) secondaryFields += Field("counter", "值机柜台", pass.checkInCounter)

        val auxiliaryFields = mutableListOf<Field>()
        if (pass.terminal.isNotEmpty()) auxiliaryFields += Field("terminal", "航站楼", pass.terminal)
        if (pass.departureDate.isNotEmpty()) auxiliaryFields += Field("depDate", "日期", pass.departureDate)
        if (pass.departureTime.isNotEmpty() && pass.departureTime != topTime) {
            auxiliaryFields += Field("depTime", if (pass.kind == PassKind.TRAIN) "发车" else "起飞", pass.departureTime)
        }
        if (pass.passengerName.isNotEmpty()) auxiliaryFields += Field("passenger", "旅客", pass.passengerName)
        if (pass.bookingRef.isNotEmpty()) auxiliaryFields += Field("bookingRef", "订单/PNR", pass.bookingRef)

        return buildString {
            append("{\n")
            append("  \"formatVersion\": 1,\n")
            append("  \"passTypeIdentifier\": \"pass.${VtConfig.MODULE_PACKAGE}.trip\",\n")
            append("  \"serialNumber\": \"").append(esc(pass.serialNumber)).append("\",\n")
            append("  \"teamIdentifier\": \"VTGOOGLE01\",\n")
            append("  \"organizationName\": \"").append(esc(pass.organizationName)).append("\",\n")
            append("  \"description\": \"").append(esc(pass.description)).append("\",\n")
            append("  \"logoText\": \"").append(esc(pass.organizationName)).append("\",\n")
            append("  \"foregroundColor\": \"rgb(255, 255, 255)\",\n")
            append("  \"backgroundColor\": \"rgb(").append(r).append(", ").append(g).append(", ").append(b).append(")\",\n")
            append("  \"labelColor\": \"rgb(210, 228, 255)\",\n")
            if (pass.relevantDateIso.isNotEmpty()) {
                append("  \"relevantDate\": \"").append(esc(pass.relevantDateIso)).append("\",\n")
            }
            append("  \"boardingPass\": {\n")
            append("    \"transitType\": \"").append(transitType).append("\",\n")
            append("    \"headerFields\": ").append(formatFields(headerFields)).append(",\n")
            append("    \"primaryFields\": ").append(formatFields(primaryFields)).append(",\n")
            append("    \"secondaryFields\": ").append(formatFields(secondaryFields)).append(",\n")
            append("    \"auxiliaryFields\": ").append(formatFields(auxiliaryFields)).append("\n")
            append("  }")
            if (pass.barcode != null) {
                append(",\n")
                val bcObj = formatBarcode(pass.barcode)
                append("  \"barcode\": ").append(bcObj).append(",\n")
                append("  \"barcodes\": [").append(bcObj).append("]\n")
            } else {
                append("\n")
            }
            append("}")
        }
    }

    private data class Field(val key: String, val label: String, val value: String)

    private fun formatFields(fields: List<Field>): String {
        if (fields.isEmpty()) return "[]"
        return fields.joinToString(prefix = "[", postfix = "]") { f ->
            "{\"key\":\"${esc(f.key)}\",\"label\":\"${esc(f.label)}\",\"value\":\"${esc(f.value)}\"}"
        }
    }

    private fun formatBarcode(bc: PassBarcode): String = buildString {
        append("{\"format\":\"").append(bc.format.pkFormat).append("\"")
        append(",\"message\":\"").append(esc(bc.message)).append("\"")
        append(",\"messageEncoding\":\"iso-8859-1\"")
        if (!bc.altText.isNullOrEmpty()) {
            append(",\"altText\":\"").append(esc(bc.altText)).append("\"")
        }
        append("}")
    }

    private fun esc(s: String): String = buildString(s.length) {
        for (ch in s) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    private fun makeSolidPng(width: Int, height: Int, rgb: Triple<Int, Int, Int>): ByteArray {
        val raw = ByteArray(height * (1 + width * 4))
        var pos = 0
        for (y in 0 until height) {
            raw[pos++] = 0
            for (x in 0 until width) {
                raw[pos++] = rgb.first.toByte()
                raw[pos++] = rgb.second.toByte()
                raw[pos++] = rgb.third.toByte()
                raw[pos++] = 0xFF.toByte()
            }
        }
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        deflater.setInput(raw)
        deflater.finish()
        val idatOut = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            idatOut.write(buf, 0, n)
        }
        deflater.end()

        val ihdr = ByteBuffer.allocate(13)
            .putInt(width)
            .putInt(height)
            .put(8.toByte()) // 每个颜色通道的位深。
            .put(6.toByte()) // 包含透明度的四色通道。
            .put(0.toByte())
            .put(0.toByte())
            .put(0.toByte())
            .array()

        val png = ByteArrayOutputStream()
        png.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        writeChunk(png, "IHDR", ihdr)
        writeChunk(png, "IDAT", idatOut.toByteArray())
        writeChunk(png, "IEND", ByteArray(0))
        return png.toByteArray()
    }

    private fun writeChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(StandardCharsets.US_ASCII)
        val crc = CRC32()
        crc.update(typeBytes)
        crc.update(data)
        out.write(ByteBuffer.allocate(4).putInt(data.size).array())
        out.write(typeBytes)
        out.write(data)
        out.write(ByteBuffer.allocate(4).putInt(crc.value.toInt()).array())
    }
}
