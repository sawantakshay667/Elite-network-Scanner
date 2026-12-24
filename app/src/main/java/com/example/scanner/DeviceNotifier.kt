package com.example.scanner

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.EliteScannerApp
import com.example.MainActivity
import com.example.R
import com.example.data.local.DeviceEntity

object DeviceNotifier {
    private const val NOTIFICATION_ID_NEW_DEVICE = 1001

    fun notifyNewDevices(context: Context, newDevices: List<DeviceEntity>) {
        if (newDevices.isEmpty()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (newDevices.size == 1) {
            "New Device Detected"
        } else {
            "${newDevices.size} New Devices Detected"
        }
        val text = newDevices.take(3).joinToString(", ") {
            "${it.ipAddress}${if (it.vendor.isNotBlank()) " (${it.vendor})" else ""}"
        } + if (newDevices.size > 3) " +${newDevices.size - 3} more" else ""

        val notification = NotificationCompat.Builder(context, EliteScannerApp.CHANNEL_ALERTS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_NEW_DEVICE, notification)
        } catch (_: SecurityException) {
        }
    }
}
