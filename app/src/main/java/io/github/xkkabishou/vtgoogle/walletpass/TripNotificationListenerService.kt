package io.github.xkkabishou.vtgoogle.walletpass

import android.Manifest
import android.app.Notification
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.content.ContextCompat
import io.github.xkkabishou.vtgoogle.config.PrefsStore
import java.util.Collections
import java.util.concurrent.Executors

/**
 * 用户启用后，从相关通知或新截屏中识别行程，生成未签名卡片，供用户确认是否导入 Google 钱包。
 */
class TripNotificationListenerService : NotificationListenerService() {

    private val worker = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var screenshotObserver: ContentObserver? = null

    private val recentFingerprints: MutableSet<String> = Collections.synchronizedSet(
        object : LinkedHashMap<String, Boolean>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean {
                return size > 30
            }
        }.let { Collections.newSetFromMap(it) }
    )
    private val handledMediaIds: MutableSet<Long> = Collections.synchronizedSet(HashSet())
    private var pendingScanRunnable: Runnable? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        registerScreenshotObserver()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        unregisterScreenshotObserver()
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterScreenshotObserver()
        worker.shutdownNow()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        if (sbn.packageName == packageName) return
        val prefs = PrefsStore(this)
        if (!prefs.isWalletPassNotifAutoEnabled) return
        if (!isInterestingPackage(sbn.packageName)) return

        val extras = sbn.notification?.extras ?: return
        val parts = listOfNotNull(
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        ).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (parts.isEmpty()) return

        val merged = parts.joinToString("\n")
        worker.execute {
            val pass = TripTextParser.parse(merged) ?: return@execute
            publishIfNew(pass)
        }
    }

    private fun registerScreenshotObserver() {
        if (screenshotObserver != null) return
        val observer = object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                val prefs = PrefsStore(this@TripNotificationListenerService)
                if (!prefs.isWalletPassScreenshotAutoEnabled) return
                if (!hasPhotoReadPermission(this@TripNotificationListenerService)) return

                pendingScanRunnable?.let { mainHandler.removeCallbacks(it) }
                val runnable = Runnable {
                    worker.execute { scanLatestScreenshot() }
                }
                pendingScanRunnable = runnable
                mainHandler.postDelayed(runnable, 850L)
            }
        }
        screenshotObserver = observer
        runCatching {
            contentResolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                observer
            )
        }
    }

    private fun unregisterScreenshotObserver() {
        pendingScanRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingScanRunnable = null
        screenshotObserver?.let { obs ->
            runCatching { contentResolver.unregisterContentObserver(obs) }
        }
        screenshotObserver = null
    }

    private fun scanLatestScreenshot() {
        val nowSec = System.currentTimeMillis() / 1000L
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.DATE_ADDED
        )
        val selection = "${MediaStore.Images.Media.DATE_ADDED} >= ?"
        val args = arrayOf((nowSec - 20).toString())
        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"

        val candidateUri: Uri = contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            args,
            sortOrder
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameCol = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
            val pathCol = cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
            var matched: Uri? = null
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                if (!handledMediaIds.add(id)) continue
                val name = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                val rel = if (pathCol >= 0) cursor.getString(pathCol).orEmpty() else ""
                val isScreenshot = name.contains("screenshot", ignoreCase = true) ||
                    rel.contains("screenshot", ignoreCase = true)
                if (isScreenshot) {
                    matched = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    break
                }
            }
            matched
        } ?: return

        val analysis = PassImageAnalyzer.analyze(this, candidateUri, requireBarcodeForOcr = true)
        val pass = analysis.pass ?: return
        publishIfNew(pass)
    }

    private fun publishIfNew(pass: TripPass) {
        val fingerprint = "${pass.serialNumber}|${pass.gate}|${pass.seat}|${pass.boardingTime}|${pass.barcode?.message.orEmpty()}"
        if (!recentFingerprints.add(fingerprint)) return
        val file = WalletPassImporter.savePassFile(this, pass)
        PassHistoryStore.record(this, pass, file)
        PassNotificationHelper.postImportNotification(this, pass, file)
    }

    private fun isInterestingPackage(pkg: String): Boolean {
        if (pkg in INTERESTING_PACKAGES) return true
        return pkg.contains("mms") || pkg.contains("messaging") || pkg.contains("sms")
    }

    companion object {
        private val INTERESTING_PACKAGES = setOf(
            "com.vivo.assistant",
            "com.umetrip.android.msky.app",
            "com.MobileTicket",
            "com.android.mms",
            "com.vivo.message",
            "com.google.android.apps.messaging",
            "ctrip.android.view",
            "com.taobao.trip",
            "com.Qunar",
            "com.veryzhun.vj",
            "com.rytong.airchina",
            "com.easternairlines.android",
            "com.csair.mbp",
            "com.hnair.client"
        )

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ).orEmpty()
            val expected = ComponentName(context, TripNotificationListenerService::class.java).flattenToString()
            return flat.split(':').any { it.equals(expected, ignoreCase = true) }
        }

        fun hasPhotoReadPermission(context: Context): Boolean {
            val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.READ_MEDIA_IMAGES
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }
            return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }
}
