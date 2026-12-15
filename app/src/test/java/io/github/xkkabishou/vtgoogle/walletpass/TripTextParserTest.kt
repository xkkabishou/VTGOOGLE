package io.github.xkkabishou.vtgoogle.walletpass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class TripTextParserTest {

    private val refDate = LocalDate.of(2026, 12, 8)

    @Test
    fun parses12306TicketSms() {
        val sms = "【铁路12306】订单EA12345678，您已购12月10日G1234次上海虹桥-北京南14:00开，05车12F号二等座，检票口4A。"
        val pass = TripTextParser.parse(sms, referenceDate = refDate)
        assertNotNull(pass)
        assertEquals(PassKind.TRAIN, pass!!.kind)
        assertEquals("G1234", pass.tripNumber)
        assertEquals("上海虹桥", pass.originLabel)
        assertEquals("北京南", pass.destinationLabel)
        assertEquals("14:00", pass.departureTime)
        assertEquals("4A", pass.gate)
        assertEquals("05车12F", pass.seat)
        assertEquals("EA12345678", pass.bookingRef)
        assertNull(pass.barcode)
    }

    @Test
    fun parsesDomesticFlightNotification() {
        val notif = "航旅纵横：您乘坐的MU5101航班（上海虹桥-北京首都）预计12月10日14:30起飞，值机柜台D岛，T2航站楼，登机口C42，登机时间13:50。"
        val pass = TripTextParser.parse(notif, referenceDate = refDate)
        assertNotNull(pass)
        assertEquals(PassKind.FLIGHT, pass!!.kind)
        assertEquals("中国东方航空", pass.organizationName)
        assertEquals("MU5101", pass.tripNumber)
        assertEquals("SHA", pass.originCode)
        assertEquals("PEK", pass.destinationCode)
        assertEquals("C42", pass.gate)
        assertEquals("T2", pass.terminal)
        assertEquals("D岛", pass.checkInCounter)
        assertEquals("13:50", pass.boardingTime)
    }

    @Test
    fun enrichesBcbpWithOcrFields() {
        val bc = DetectedBarcode(
            BarcodeType.QR,
            "M1ZHANG/SAN           EABC123 SHAPEKMU 5101 344Y036A0042 100"
        )
        val ocr = "中国东方航空\nT2航站楼 登机口 C42\n值机柜台 D08\n登机时间 13:50"
        val pass = TripTextParser.parse(ocr, listOf(bc), refDate)
        assertNotNull(pass)
        assertEquals("MU5101", pass!!.tripNumber)
        assertEquals("C42", pass.gate)
        assertEquals("T2", pass.terminal)
        assertEquals("D08", pass.checkInCounter)
        assertEquals("13:50", pass.boardingTime)
        assertEquals("36A", pass.seat)
        assertNotNull(pass.barcode)
        assertEquals(bc.rawValue, pass.barcode!!.message)
    }

    @Test
    fun rejectsOtpMessages() {
        val otp = "【中国铁路12306】验证码：123456，您正在登录12306，请勿泄露。"
        assertNull(TripTextParser.parse(otp, referenceDate = refDate))
    }
}
