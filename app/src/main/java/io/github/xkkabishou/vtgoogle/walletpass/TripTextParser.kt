package io.github.xkkabishou.vtgoogle.walletpass

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** 从条码、截图识别文字、短信内容或出行通知中提取航班和铁路行程。 */
object TripTextParser {

    private val FLIGHT_NO_REGEX = Regex("(?<![A-Za-z0-9])([A-Z]{2}|3U|8L|9C|G5)\\s?(\\d{3,4})(?![A-Za-z0-9])")
    private val TRAIN_NO_REGEX = Regex("(?<![A-Za-z0-9])([GDCZTKLY]\\d{1,4})(?![A-Za-z0-9])")
    private val TIME_REGEX = Regex("(?<![A-Za-z0-9])([01]?\\d|2[0-3]):([0-5]\\d)(?![A-Za-z0-9])")
    private val DATE_CN_REGEX = Regex("(?:(\\d{4})年)?(\\d{1,2})月(\\d{1,2})日")
    private val DATE_ISO_REGEX = Regex("(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})")

    private val GATE_CN_REGEX = Regex("(?:登机口|检票口)[：:是为\\s]*([A-Z0-9]{1,5}(?:[、,/-][A-Z0-9]{1,5})?)")
    private val GATE_EN_REGEX = Regex("\\bGATE[：:\\s]*([A-Z0-9]{1,5})\\b", RegexOption.IGNORE_CASE)
    private val TERMINAL_REGEX = Regex("(?:航站楼[：:\\s]*([A-Z0-9]{1,3})|(?<![A-Za-z0-9])(T[1-4])(?![A-Za-z0-9]))")
    private val COUNTER_REGEX = Regex("(?:值机柜台|办票柜台|值机岛|柜台)[：:\\s]*([A-Z0-9\\u4e00-\\u9fa5\\-]{1,10})")
    private val BOARDING_TIME_REGEX = Regex("(?:登机时间|开始登机|Boarding)[：:\\s]*([01]?\\d:[0-5]\\d)", RegexOption.IGNORE_CASE)
    private val DEP_TIME_REGEX = Regex("(?:起飞时间|计划起飞|预计起飞|出发时间|开点)[：:\\s]*([01]?\\d:[0-5]\\d)")

    private val FLIGHT_SEAT_REGEX = Regex("(?:座位号?|Seat)[：:\\s]*(\\d{1,2}[A-JK])\\b", RegexOption.IGNORE_CASE)
    private val TRAIN_SEAT_REGEX = Regex("(\\d{1,2})车(?:厢)?\\s*(\\d{1,3}[A-F号铺上下中]*)")
    private val ORDER_REGEX = Regex("(?:订单号?|取票号)[：:\\s]*([A-Z]{1,2}\\d{8,12})")

    private val TRAIN_ROUTE_1 = Regex("(?:次|由|从)?([\\u4e00-\\u9fa5]{2,8}?)(?:站)?\\s*(?:[-—–→>至到]|开往)\\s*([\\u4e00-\\u9fa5]{2,8}?)(?:站)?(?=\\s|[,，。]|\\d|[GDCZTKLY]|$)")
    private val TRAIN_ROUTE_2 = Regex("([\\u4e00-\\u9fa5]{2,8}?)站(?:[01]?\\d:[0-5]\\d)?开")
    private val FLIGHT_ROUTE_IATA = Regex("\\b([A-Z]{3})\\s*(?:[-—–→>至到])\\s*([A-Z]{3})\\b")
    private val FLIGHT_ROUTE_CN = Regex("([\\u4e00-\\u9fa5]{2,8}(?:机场|首都|大兴|浦东|虹桥|天府|双流)?)\\s*(?:[-—–→>至到]|飞往)\\s*([\\u4e00-\\u9fa5]{2,8}(?:机场|首都|大兴|浦东|虹桥|天府|双流)?)")

    fun parse(
        rawText: String,
        barcodes: List<DetectedBarcode> = emptyList(),
        referenceDate: LocalDate = LocalDate.now()
    ): TripPass? {
        val text = rawText.trim()

        // 优先识别包含原始条码数据的 IATA 标准登机牌。
        for (bc in barcodes) {
            val bcbp = BcbpParser.parse(bc.rawValue, referenceDate)
            if (bcbp != null) {
                return buildFlightFromBcbp(bcbp, bc, text, referenceDate)
            }
        }

        // 排除验证码以及没有行程结构的营销信息。
        if (isOtpOrSpam(text)) return null

        // 再识别铁路消息和 12306 通知。
        val trainPass = parseTrain(text, barcodes.firstOrNull(), referenceDate)
        if (trainPass != null) return trainPass

        // 最后尝试匹配航班短信、通知及无标准登机牌条码的截图文本。
        return parseFlightFromText(text, barcodes.firstOrNull(), referenceDate)
    }

    private fun buildFlightFromBcbp(
        bcbp: BcbpData,
        barcode: DetectedBarcode,
        ocrText: String,
        refDate: LocalDate
    ): TripPass {
        val airline = TripDictionaries.airlineInfo(bcbp.carrierCode)
        val orgName = airline?.name ?: bcbp.carrierCode
        val rgb = airline?.rgb ?: Triple(18, 72, 148)

        val dateObj = bcbp.departureDate ?: parseDate(ocrText, refDate)
        val dateStr = dateObj?.let { formatCnDate(it) } ?: ""

        val gate = extractGate(ocrText)
        val terminal = extractTerminal(ocrText)
        val counter = extractCounter(ocrText)
        val boardingTime = extractBoardingTime(ocrText)
        val depTime = extractDepartureTime(ocrText).ifEmpty {
            findTimes(ocrText).firstOrNull { it != boardingTime }.orEmpty()
        }

        val originLabel = TripDictionaries.airportLabel(bcbp.originCode)
        val destLabel = TripDictionaries.airportLabel(bcbp.destinationCode)
        val dateKey = dateObj?.format(DateTimeFormatter.BASIC_ISO_DATE) ?: refDate.format(DateTimeFormatter.BASIC_ISO_DATE)
        val serial = "FLIGHT-${bcbp.flightNumber}-$dateKey-${bcbp.originCode}${bcbp.destinationCode}"

        val altText = buildString {
            append(bcbp.flightNumber)
            if (bcbp.seat.isNotEmpty()) append(" · ").append(bcbp.seat)
        }

        return TripPass(
            kind = PassKind.FLIGHT,
            serialNumber = serial,
            organizationName = orgName,
            description = "航班 ${bcbp.flightNumber} $originLabel → $destLabel",
            originCode = bcbp.originCode,
            originLabel = originLabel,
            destinationCode = bcbp.destinationCode,
            destinationLabel = destLabel,
            tripNumber = bcbp.flightNumber,
            departureDate = dateStr,
            departureTime = depTime,
            boardingTime = boardingTime,
            gate = gate,
            terminal = terminal,
            checkInCounter = counter,
            seat = bcbp.seat,
            passengerName = bcbp.passengerName,
            bookingRef = bcbp.bookingRef,
            barcode = PassBarcode(barcode.format, barcode.rawValue, altText),
            sourceSummary = "BCBP 条码" + if (ocrText.isNotEmpty()) " + OCR" else "",
            relevantDateIso = buildIsoDateTime(dateObj, boardingTime.ifEmpty { depTime }),
            brandRgb = rgb
        )
    }

    private fun parseTrain(
        text: String,
        fallbackBarcode: DetectedBarcode?,
        refDate: LocalDate
    ): TripPass? {
        if (text.isEmpty()) return null
        val trainMatch = TRAIN_NO_REGEX.find(text) ?: return null
        val trainNo = trainMatch.groupValues[1].uppercase()

        val hasTrainCue = text.contains("12306") ||
            text.contains("铁路") ||
            text.contains("检票口") ||
            text.contains("车厢") ||
            text.contains("二等座") ||
            text.contains("一等座") ||
            text.contains("商务座") ||
            text.contains("硬卧") ||
            text.contains("软卧") ||
            text.contains("无座") ||
            TRAIN_SEAT_REGEX.containsMatchIn(text) ||
            Regex("\\d{1,2}:\\d{2}开").containsMatchIn(text)
        if (!hasTrainCue) return null

        val dateObj = parseDate(text, refDate)
        val dateStr = dateObj?.let { formatCnDate(it) } ?: ""

        val depTime = Regex("([01]?\\d:[0-5]\\d)\\s*开").find(text)?.groupValues?.get(1)
            ?: extractDepartureTime(text).ifEmpty { findTimes(text).firstOrNull().orEmpty() }

        val gate = Regex("检票口[：:是为\\s]*([A-Z0-9]{1,5}(?:[、,/-][A-Z0-9]{1,5})?)")
            .find(text)?.groupValues?.get(1).orEmpty()

        val seat = TRAIN_SEAT_REGEX.find(text)?.let { m ->
            val car = m.groupValues[1].padStart(2, '0')
            val pos = m.groupValues[2].trimEnd('号')
            "${car}车$pos"
        }.orEmpty()

        val order = ORDER_REGEX.find(text)?.groupValues?.get(1).orEmpty()

        var origin = ""
        var dest = ""
        val route1 = TRAIN_ROUTE_1.find(text)
        if (route1 != null) {
            origin = cleanStation(route1.groupValues[1])
            dest = cleanStation(route1.groupValues[2])
        } else {
            val route2 = TRAIN_ROUTE_2.find(text)
            if (route2 != null) {
                origin = cleanStation(route2.groupValues[1])
            }
        }
        if (origin.isEmpty()) origin = "出发站"
        if (dest.isEmpty()) dest = "终点站"

        val dateKey = dateObj?.format(DateTimeFormatter.BASIC_ISO_DATE) ?: refDate.format(DateTimeFormatter.BASIC_ISO_DATE)
        val serial = "TRAIN-$trainNo-$dateKey"
        val passBarcode = fallbackBarcode?.let { PassBarcode(it.format, it.rawValue, "$trainNo $seat".trim()) }

        return TripPass(
            kind = PassKind.TRAIN,
            serialNumber = serial,
            organizationName = "中国铁路 12306",
            description = "高铁/列车 $trainNo $origin → $dest",
            originCode = origin,
            originLabel = origin,
            destinationCode = dest,
            destinationLabel = dest,
            tripNumber = trainNo,
            departureDate = dateStr,
            departureTime = depTime,
            boardingTime = depTime,
            gate = gate,
            seat = seat,
            bookingRef = order,
            barcode = passBarcode,
            sourceSummary = "12306 行程识别",
            relevantDateIso = buildIsoDateTime(dateObj, depTime),
            brandRgb = Triple(13, 71, 161)
        )
    }

    private fun parseFlightFromText(
        text: String,
        fallbackBarcode: DetectedBarcode?,
        refDate: LocalDate
    ): TripPass? {
        if (text.isEmpty()) return null
        val flightMatch = FLIGHT_NO_REGEX.find(text) ?: return null
        val carrier = flightMatch.groupValues[1].uppercase()
        val num = flightMatch.groupValues[2]
        val flightNo = "$carrier$num"

        val hasFlightCue = TripDictionaries.isKnownAirline(carrier) && (
            text.contains("航班") ||
                text.contains("登机") ||
                text.contains("航站楼") ||
                text.contains("值机") ||
                text.contains("起飞") ||
                text.contains("航旅") ||
                text.contains("舱") ||
                FLIGHT_ROUTE_IATA.containsMatchIn(text) ||
                fallbackBarcode != null
            )
        if (!hasFlightCue) return null

        val airline = TripDictionaries.airlineInfo(carrier)
        val orgName = airline?.name ?: carrier
        val rgb = airline?.rgb ?: Triple(18, 72, 148)

        val dateObj = parseDate(text, refDate)
        val dateStr = dateObj?.let { formatCnDate(it) } ?: ""

        val gate = extractGate(text)
        val terminal = extractTerminal(text)
        val counter = extractCounter(text)
        val boardingTime = extractBoardingTime(text)
        val depTime = extractDepartureTime(text).ifEmpty {
            findTimes(text).firstOrNull { it != boardingTime }.orEmpty()
        }
        val seat = FLIGHT_SEAT_REGEX.find(text)?.groupValues?.get(1)?.uppercase().orEmpty()

        var originCode = ""
        var originLabel = ""
        var destCode = ""
        var destLabel = ""

        val iataMatch = FLIGHT_ROUTE_IATA.find(text)
        if (iataMatch != null) {
            originCode = iataMatch.groupValues[1]
            destCode = iataMatch.groupValues[2]
            originLabel = TripDictionaries.airportLabel(originCode)
            destLabel = TripDictionaries.airportLabel(destCode)
        } else {
            val cnMatch = FLIGHT_ROUTE_CN.find(text)
            if (cnMatch != null) {
                originLabel = cnMatch.groupValues[1].removeSuffix("机场").trim()
                destLabel = cnMatch.groupValues[2].removeSuffix("机场").trim()
                originCode = TripDictionaries.airportCodeFromName(originLabel).ifEmpty { originLabel }
                destCode = TripDictionaries.airportCodeFromName(destLabel).ifEmpty { destLabel }
            }
        }
        if (originCode.isEmpty()) {
            originCode = "DEP"
            originLabel = "出发地"
        }
        if (destCode.isEmpty()) {
            destCode = "ARR"
            destLabel = "目的地"
        }

        val dateKey = dateObj?.format(DateTimeFormatter.BASIC_ISO_DATE) ?: refDate.format(DateTimeFormatter.BASIC_ISO_DATE)
        val serial = "FLIGHT-$flightNo-$dateKey-$originCode$destCode"
        val passBarcode = fallbackBarcode?.let { PassBarcode(it.format, it.rawValue, "$flightNo $seat".trim()) }

        return TripPass(
            kind = PassKind.FLIGHT,
            serialNumber = serial,
            organizationName = orgName,
            description = "航班 $flightNo $originLabel → $destLabel",
            originCode = originCode,
            originLabel = originLabel,
            destinationCode = destCode,
            destinationLabel = destLabel,
            tripNumber = flightNo,
            departureDate = dateStr,
            departureTime = depTime,
            boardingTime = boardingTime,
            gate = gate,
            terminal = terminal,
            checkInCounter = counter,
            seat = seat,
            barcode = passBarcode,
            sourceSummary = if (fallbackBarcode != null) "截图二维码 + OCR" else "航班文本识别",
            relevantDateIso = buildIsoDateTime(dateObj, boardingTime.ifEmpty { depTime }),
            brandRgb = rgb
        )
    }

    private fun isOtpOrSpam(text: String): Boolean {
        if (text.contains("验证码") || text.contains("动态码") || text.contains("校验码")) return true
        val hasPromo = text.contains("退订") || text.contains("立减") || text.contains("优惠券")
        val hasConcreteTrip = TRAIN_SEAT_REGEX.containsMatchIn(text) || GATE_CN_REGEX.containsMatchIn(text)
        return hasPromo && !hasConcreteTrip
    }

    private fun parseDate(text: String, ref: LocalDate): LocalDate? {
        DATE_ISO_REGEX.find(text)?.let { m ->
            return runCatching {
                LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
            }.getOrNull()
        }
        DATE_CN_REGEX.find(text)?.let { m ->
            val year = m.groupValues[1].toIntOrNull() ?: ref.year
            val month = m.groupValues[2].toInt()
            val day = m.groupValues[3].toInt()
            return runCatching {
                val d = LocalDate.of(year, month, day)
                if (m.groupValues[1].isEmpty() && d.isBefore(ref.minusMonths(2))) d.plusYears(1) else d
            }.getOrNull()
        }
        return null
    }

    private fun formatCnDate(date: LocalDate): String = "${date.monthValue}月${date.dayOfMonth}日"

    private fun buildIsoDateTime(date: LocalDate?, time: String): String {
        if (date == null) return ""
        val normalized = if (time.matches(Regex("\\d{1,2}:\\d{2}"))) {
            val parts = time.split(":")
            "${parts[0].padStart(2, '0')}:${parts[1]}:00"
        } else {
            "09:00:00"
        }
        return "${date}T$normalized+08:00"
    }

    private fun findTimes(text: String): List<String> =
        TIME_REGEX.findAll(text).map {
            "${it.groupValues[1].padStart(2, '0')}:${it.groupValues[2]}"
        }.toList()

    private fun extractGate(text: String): String {
        GATE_CN_REGEX.find(text)?.groupValues?.get(1)?.let { return it }
        GATE_EN_REGEX.find(text)?.groupValues?.get(1)?.let { return it }
        return ""
    }

    private fun extractTerminal(text: String): String {
        val m = TERMINAL_REGEX.find(text) ?: return ""
        return m.groupValues[1].ifEmpty { m.groupValues[2] }.uppercase()
    }

    private fun extractCounter(text: String): String =
        COUNTER_REGEX.find(text)?.groupValues?.get(1)?.trim().orEmpty()

    private fun extractBoardingTime(text: String): String =
        BOARDING_TIME_REGEX.find(text)?.groupValues?.get(1)?.let { padTime(it) }.orEmpty()

    private fun extractDepartureTime(text: String): String =
        DEP_TIME_REGEX.find(text)?.groupValues?.get(1)?.let { padTime(it) }.orEmpty()

    private fun padTime(t: String): String {
        val parts = t.split(":")
        return if (parts.size == 2) "${parts[0].padStart(2, '0')}:${parts[1]}" else t
    }

    private fun cleanStation(s: String): String =
        s.trim()
            .removePrefix("次")
            .removePrefix("由")
            .removePrefix("从")
            .removeSuffix("站")
            .trim()
}
