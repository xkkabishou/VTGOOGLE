package io.github.xkkabishou.vtgoogle.walletpass

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.xkkabishou.vtgoogle.R
import java.io.File
import java.util.concurrent.Executors

/** 处理通知中的卡券入口、其他应用分享的图片或文字，以及设置页发起的手动导入。 */
class PassImportActivity : AppCompatActivity() {

    private val worker = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var progressDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        progressDialog?.dismiss()
        worker.shutdownNow()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) {
            finish()
            return
        }

        val pkpassPath = intent.getStringExtra(EXTRA_PKPASS_PATH)
        if (!pkpassPath.isNullOrEmpty()) {
            val file = File(pkpassPath)
            if (file.isFile && WalletPassImporter.openInGoogleWallet(this, file)) {
                finish()
            } else {
                showErrorAndFinish(getString(R.string.wallet_pass_open_failed))
            }
            return
        }

        val imageUri: Uri? = getParcelableUri(intent, EXTRA_IMAGE_URI)
            ?: if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
                getParcelableUri(intent, Intent.EXTRA_STREAM)
            } else {
                null
            }
        if (imageUri != null) {
            analyzeImageAndConfirm(imageUri)
            return
        }

        val rawText = intent.getStringExtra(EXTRA_RAW_TEXT)
            ?: if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
                intent.getStringExtra(Intent.EXTRA_TEXT)
            } else {
                null
            }
        if (!rawText.isNullOrBlank()) {
            val pass = TripTextParser.parse(rawText)
            if (pass != null) {
                showPassConfirmationDialog(pass)
            } else {
                showErrorAndFinish(getString(R.string.wallet_pass_parse_none))
            }
            return
        }

        finish()
    }

    private fun analyzeImageAndConfirm(uri: Uri) {
        progressDialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.wallet_pass_analyzing_title)
            .setMessage(R.string.wallet_pass_analyzing_msg)
            .setCancelable(false)
            .show()

        worker.execute {
            val result = PassImageAnalyzer.analyze(this, uri)
            mainHandler.post {
                if (isDestroyed || isFinishing) return@post
                progressDialog?.dismiss()
                if (result.pass != null) {
                    showPassConfirmationDialog(result.pass)
                } else {
                    val detail = if (!result.errorMessage.isNullOrBlank()) {
                        getString(R.string.wallet_pass_analyze_error, result.errorMessage)
                    } else {
                        getString(R.string.wallet_pass_parse_none)
                    }
                    showErrorAndFinish(detail)
                }
            }
        }
    }

    private fun showPassConfirmationDialog(pass: TripPass) {
        val summary = buildString {
            appendLine(pass.description)
            appendLine("${getString(R.string.wallet_pass_field_org)}：${pass.organizationName}")
            if (pass.departureDate.isNotEmpty()) appendLine("${getString(R.string.wallet_pass_field_date)}：${pass.departureDate}")
            if (pass.boardingTime.isNotEmpty()) appendLine("${getString(R.string.wallet_pass_field_boarding)}：${pass.boardingTime}")
            if (pass.departureTime.isNotEmpty()) appendLine("${getString(R.string.wallet_pass_field_departure)}：${pass.departureTime}")
            if (pass.gate.isNotEmpty()) appendLine("${getString(R.string.wallet_pass_field_gate)}：${pass.gate}")
            if (pass.terminal.isNotEmpty()) appendLine("${getString(R.string.wallet_pass_field_terminal)}：${pass.terminal}")
            if (pass.checkInCounter.isNotEmpty()) appendLine("${getString(R.string.wallet_pass_field_counter)}：${pass.checkInCounter}")
            if (pass.seat.isNotEmpty()) appendLine("${getString(R.string.wallet_pass_field_seat)}：${pass.seat}")
            if (pass.passengerName.isNotEmpty()) appendLine("${getString(R.string.wallet_pass_field_passenger)}：${pass.passengerName}")
            if (pass.bookingRef.isNotEmpty()) appendLine("${getString(R.string.wallet_pass_field_ref)}：${pass.bookingRef}")
            val bcStatus = if (pass.barcode != null) {
                getString(R.string.wallet_pass_barcode_yes, pass.barcode.format.name)
            } else {
                getString(R.string.wallet_pass_barcode_no)
            }
            append("${getString(R.string.wallet_pass_field_barcode)}：$bcStatus")
        }

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.wallet_pass_confirm_title)
            .setMessage(summary)
            .setPositiveButton(R.string.wallet_pass_add_btn) { _, _ ->
                val file = WalletPassImporter.savePassFile(this, pass)
                PassHistoryStore.record(this, pass, file)
                val ok = WalletPassImporter.openInGoogleWallet(this, file)
                if (!ok) {
                    Toast.makeText(this, R.string.wallet_pass_open_failed, Toast.LENGTH_LONG).show()
                }
                finish()
            }
            .setNegativeButton(R.string.dialog_cancel) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun showErrorAndFinish(message: String) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.wallet_pass_confirm_title)
            .setMessage(message)
            .setPositiveButton(R.string.dialog_close) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    @Suppress("DEPRECATION")
    private fun getParcelableUri(intent: Intent, key: String): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, Uri::class.java)
        } else {
            intent.getParcelableExtra(key)
        }
    }

    companion object {
        const val EXTRA_PKPASS_PATH = "extra_pkpass_path"
        const val EXTRA_IMAGE_URI = "extra_image_uri"
        const val EXTRA_RAW_TEXT = "extra_raw_text"
    }
}
