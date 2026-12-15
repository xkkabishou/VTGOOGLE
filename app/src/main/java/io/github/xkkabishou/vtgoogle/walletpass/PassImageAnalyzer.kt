package io.github.xkkabishou.vtgoogle.walletpass

import android.content.Context
import android.net.Uri
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import java.util.concurrent.TimeUnit

/** 使用 Google Play 服务提供的端侧模型解析登机牌条码和中英文图像文字。 */
object PassImageAnalyzer {

    data class AnalysisResult(
        val pass: TripPass?,
        val rawText: String,
        val barcodeCount: Int,
        val errorMessage: String? = null
    )

    private val barcodeOptions = BarcodeScannerOptions.Builder()
        .setBarcodeFormats(
            Barcode.FORMAT_QR_CODE,
            Barcode.FORMAT_AZTEC,
            Barcode.FORMAT_PDF417,
            Barcode.FORMAT_CODE_128
        )
        .build()

    fun ensureModulesInstalled(context: Context) {
        val scanner = BarcodeScanning.getClient(barcodeOptions)
        val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        try {
            val request = ModuleInstallRequest.newBuilder()
                .addApi(scanner)
                .addApi(recognizer)
                .build()
            ModuleInstall.getClient(context)
                .installModules(request)
                .addOnCompleteListener {
                    runCatching { scanner.close() }
                    runCatching { recognizer.close() }
                }
        } catch (_: Exception) {
            runCatching { scanner.close() }
            runCatching { recognizer.close() }
        }
    }

    fun analyze(
        context: Context,
        imageUri: Uri,
        requireBarcodeForOcr: Boolean = false
    ): AnalysisResult {
        val image = try {
            InputImage.fromFilePath(context, imageUri)
        } catch (e: Exception) {
            return AnalysisResult(null, "", 0, e.message ?: "Failed to read image")
        }

        val detectedBarcodes = mutableListOf<DetectedBarcode>()
        var ocrText = ""
        var lastError: String? = null

        val scanner = BarcodeScanning.getClient(barcodeOptions)
        try {
            val barcodes = Tasks.await(scanner.process(image), 10, TimeUnit.SECONDS)
            for (b in barcodes) {
                val raw = b.rawValue?.trim().orEmpty()
                if (raw.isEmpty()) continue
                val type = when (b.format) {
                    Barcode.FORMAT_AZTEC -> BarcodeType.AZTEC
                    Barcode.FORMAT_PDF417 -> BarcodeType.PDF417
                    Barcode.FORMAT_CODE_128 -> BarcodeType.CODE128
                    else -> BarcodeType.QR
                }
                detectedBarcodes += DetectedBarcode(type, raw)
            }
        } catch (e: Exception) {
            lastError = e.cause?.message ?: e.message
        } finally {
            runCatching { scanner.close() }
        }

        // 后台截屏扫描未发现条码时，跳过耗时的中文文字识别。
        if (requireBarcodeForOcr && detectedBarcodes.isEmpty()) {
            return AnalysisResult(
                pass = null,
                rawText = "",
                barcodeCount = 0,
                errorMessage = lastError
            )
        }

        val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        try {
            val result = Tasks.await(recognizer.process(image), 12, TimeUnit.SECONDS)
            ocrText = result.text.orEmpty()
        } catch (e: Exception) {
            if (lastError == null) lastError = e.cause?.message ?: e.message
        } finally {
            runCatching { recognizer.close() }
        }

        val pass = TripTextParser.parse(ocrText, detectedBarcodes)
        return AnalysisResult(
            pass = pass,
            rawText = ocrText,
            barcodeCount = detectedBarcodes.size,
            errorMessage = if (pass == null) lastError else null
        )
    }
}
