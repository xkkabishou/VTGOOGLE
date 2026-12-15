package io.github.xkkabishou.vtgoogle.walletpass

import java.time.LocalDate

enum class PassKind {
    FLIGHT,
    TRAIN
}

enum class BarcodeType(val pkFormat: String) {
    QR("PKBarcodeFormatQR"),
    AZTEC("PKBarcodeFormatAztec"),
    PDF417("PKBarcodeFormatPDF417"),
    CODE128("PKBarcodeFormatCode128")
}

data class DetectedBarcode(
    val format: BarcodeType,
    val rawValue: String
)

data class PassBarcode(
    val format: BarcodeType,
    val message: String,
    val altText: String? = null
)

data class BcbpData(
    val passengerName: String,
    val bookingRef: String,
    val originCode: String,
    val destinationCode: String,
    val carrierCode: String,
    val flightNumber: String,
    val departureDate: LocalDate?,
    val seat: String
)

data class TripPass(
    val kind: PassKind,
    val serialNumber: String,
    val organizationName: String,
    val description: String,
    val originCode: String,
    val originLabel: String,
    val destinationCode: String,
    val destinationLabel: String,
    val tripNumber: String,
    val departureDate: String = "",
    val departureTime: String = "",
    val boardingTime: String = "",
    val gate: String = "",
    val terminal: String = "",
    val checkInCounter: String = "",
    val seat: String = "",
    val passengerName: String = "",
    val bookingRef: String = "",
    val barcode: PassBarcode? = null,
    val sourceSummary: String = "",
    val relevantDateIso: String = "",
    val brandRgb: Triple<Int, Int, Int> = Triple(18, 72, 148)
)
