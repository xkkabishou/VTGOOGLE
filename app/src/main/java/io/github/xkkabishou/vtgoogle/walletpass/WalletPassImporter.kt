package io.github.xkkabishou.vtgoogle.walletpass

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import io.github.xkkabishou.vtgoogle.BuildConfig
import java.io.File

/** 把卡券文件写入专用缓存目录，再打开 Google 钱包的原生导入界面。 */
object WalletPassImporter {

    private const val GMS_PKG = "com.google.android.gms"
    private const val GMS_PKPASS_ACTIVITY = "com.google.android.gms.pay.deeplink.AliasSavePkPassActivity"
    private const val PKPASS_MIME = "application/vnd.apple.pkpass"
    private const val MAX_CACHED_PASSES = 20

    fun savePassFile(context: Context, pass: TripPass): File {
        val dir = File(context.cacheDir, "passes").apply { mkdirs() }
        pruneOldFiles(dir)
        val safeName = pass.serialNumber.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val file = File(dir, "$safeName.pkpass")
        file.writeBytes(PkpassBuilder.build(pass))
        return file
    }

    fun openInGoogleWallet(context: Context, file: File): Boolean {
        val uri = FileProvider.getUriForFile(
            context,
            "${BuildConfig.APPLICATION_ID}.passprovider",
            file
        )
        val explicit = Intent(Intent.ACTION_VIEW).apply {
            component = ComponentName(GMS_PKG, GMS_PKPASS_ACTIVITY)
            setDataAndType(uri, PKPASS_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is android.app.Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            context.startActivity(explicit)
            true
        } catch (_: ActivityNotFoundException) {
            val fallback = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, PKPASS_MIME)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            try {
                context.startActivity(fallback)
                true
            } catch (_: Exception) {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun pruneOldFiles(dir: File) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        if (files.size <= MAX_CACHED_PASSES) return
        files.drop(MAX_CACHED_PASSES).forEach { runCatching { it.delete() } }
    }
}
