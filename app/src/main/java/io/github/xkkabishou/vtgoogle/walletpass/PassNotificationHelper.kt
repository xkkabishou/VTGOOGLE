package io.github.xkkabishou.vtgoogle.walletpass

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.xkkabishou.vtgoogle.R
import java.io.File

object PassNotificationHelper {

    private const val CHANNEL_ID = "vtgoogle_wallet_passes"

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.wallet_pass_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.wallet_pass_channel_desc)
        }
        nm.createNotificationChannel(channel)
    }

    fun postImportNotification(context: Context, pass: TripPass, pkpassFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)

        val intent = Intent(context, PassImportActivity::class.java).apply {
            putExtra(PassImportActivity.EXTRA_PKPASS_PATH, pkpassFile.absolutePath)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val notifId = pass.serialNumber.hashCode() and 0x7fffffff
        val pi = PendingIntent.getActivity(
            context,
            notifId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = context.getString(
            R.string.wallet_pass_notif_title,
            pass.tripNumber,
            pass.originLabel,
            pass.destinationLabel
        )
        val body = buildString {
            if (pass.gate.isNotEmpty()) append("口 ${pass.gate} · ")
            if (pass.seat.isNotEmpty()) append("${pass.seat} · ")
            val t = pass.boardingTime.ifEmpty { pass.departureTime }
            if (t.isNotEmpty()) append("$t · ")
            if (pass.barcode != null) append("含原二维码 · ")
            append(context.getString(R.string.wallet_pass_notif_tap))
        }

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_my_calendar)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, notif)
        }
    }
}
