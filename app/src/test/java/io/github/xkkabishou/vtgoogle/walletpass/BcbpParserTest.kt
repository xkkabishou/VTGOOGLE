package io.github.xkkabishou.vtgoogle.walletpass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class BcbpParserTest {

    @Test
    fun parsesDomesticFlightBcbp() {
        val raw = "M1ZHANG/SAN           EABC123 SHAPEKMU 5101 344Y036A0042 100"
        val parsed = BcbpParser.parse(raw, LocalDate.of(2026, 12, 8))
        assertNotNull(parsed)
        assertEquals("ZHANG SAN", parsed!!.passengerName)
        assertEquals("ABC123", parsed.bookingRef)
        assertEquals("SHA", parsed.originCode)
        assertEquals("PEK", parsed.destinationCode)
        assertEquals("MU", parsed.carrierCode)
        assertEquals("MU5101", parsed.flightNumber)
        assertEquals("36A", parsed.seat)
        assertEquals(LocalDate.of(2026, 12, 10), parsed.departureDate)
    }

    @Test
    fun parsesInternationalFlightBcbp() {
        val raw = "M1DOE/JOHN            EXYZ987 DMKHKTSL 0755 341Y014F0012 100"
        val parsed = BcbpParser.parse(raw, LocalDate.of(2026, 12, 8))
        assertNotNull(parsed)
        assertEquals("DMK", parsed!!.originCode)
        assertEquals("HKT", parsed.destinationCode)
        assertEquals("SL755", parsed.flightNumber)
        assertEquals("14F", parsed.seat)
    }

    @Test
    fun rejectsInvalidOrShortPayloads() {
        assertNull(BcbpParser.parse("https://12306.cn/ticket"))
        assertNull(BcbpParser.parse("M1TOO_SHORT"))
    }
}
