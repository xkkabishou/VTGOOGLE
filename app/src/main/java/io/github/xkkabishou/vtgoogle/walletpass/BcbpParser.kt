package io.github.xkkabishou.vtgoogle.walletpass

import java.time.LocalDate
import java.time.Year

/** 解析 IATA 标准条码登机牌的单航段 M1 数据。 */
object BcbpParser {

    fun parse(raw: String, referenceDate: LocalDate = LocalDate.now()): BcbpData? {
        val text = raw.trimEnd('\r', '\n')
        if (text.length < 60 || !text.startsWith("M1")) return null

        val rawName = text.substring(2, 22).trim()
        val pnr = text.substring(23, 30).trim()
        val origin = text.substring(30, 33).trim().uppercase()
        val dest = text.substring(33, 36).trim().uppercase()
        val carrier = text.substring(36, 39).trim().uppercase()
        val rawFlight = text.substring(39, 44).trim()
        val julianStr = text.substring(44, 47).trim()
        val rawSeat = text.substring(48, 52).trim()

        if (!origin.matches(Regex("[A-Z]{3}")) || !dest.matches(Regex("[A-Z]{3}"))) return null
        if (!carrier.matches(Regex("[A-Z0-9]{2,3}"))) return null

        val flightDigits = rawFlight.trimStart('0').ifEmpty { rawFlight }
        if (flightDigits.isEmpty() || !flightDigits.all { it.isDigit() }) return null

        val julianDay = julianStr.toIntOrNull()
        val depDate = if (julianDay != null && julianDay in 1..366) {
            resolveJulianDate(julianDay, referenceDate)
        } else {
            null
        }

        val seat = cleanSeat(rawSeat)
        val passenger = rawName.replace('/', ' ').replace(Regex("\\s+"), " ").trim()

        return BcbpData(
            passengerName = passenger,
            bookingRef = pnr,
            originCode = origin,
            destinationCode = dest,
            carrierCode = carrier,
            flightNumber = "$carrier$flightDigits",
            departureDate = depDate,
            seat = seat
        )
    }

    private fun cleanSeat(rawSeat: String): String {
        val trimmed = rawSeat.trim()
        if (trimmed.isEmpty() || trimmed == "INF") return ""
        val noZeros = trimmed.trimStart('0')
        return if (noZeros.isEmpty()) "" else noZeros
    }

    private fun resolveJulianDate(julianDay: Int, ref: LocalDate): LocalDate {
        val candidates = listOf(ref.year - 1, ref.year, ref.year + 1).mapNotNull { yr ->
            val maxDay = if (Year.isLeap(yr.toLong())) 366 else 365
            if (julianDay <= maxDay) LocalDate.ofYearDay(yr, julianDay) else null
        }
        return candidates.minByOrNull { kotlin.math.abs(it.toEpochDay() - ref.toEpochDay()) }
            ?: ref
    }
}
