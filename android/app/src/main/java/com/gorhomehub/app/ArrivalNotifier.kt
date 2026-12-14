package com.gorhomehub.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object ArrivalNotifier {
    const val WATCH_CHANNEL = "watch"
    const val ARRIVAL_CHANNEL = "arrivals"
    const val WATCH_ID = 11

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(WATCH_CHANNEL, "Слежение за домом", NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(ARRIVAL_CHANNEL, "Кто пришёл", NotificationManager.IMPORTANCE_HIGH),
        )
    }

    fun watchNotification(context: Context) =
        NotificationCompat.Builder(context, WATCH_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_online)
            .setContentTitle("GorHomeHub")
            .setContentText("Сообщим, когда кто-то придёт домой")
            .setOngoing(true)
            .setContentIntent(openApp(context))
            .build()

    fun arrived(context: Context, name: String, eventId: Int) {
        val notification = NotificationCompat.Builder(context, ARRIVAL_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_online)
            .setContentTitle("$name дома")
            .setContentText("Появился в домашнем Wi‑Fi")
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        val allowed = android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (allowed) {
            NotificationManagerCompat.from(context).notify(1000 + eventId, notification)
        }
    }

    private fun openApp(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
