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
    const val TASK_CHANNEL = "tasks"
    const val UPDATE_CHANNEL = "updates"
    const val WATCH_ID = 11
    const val UPDATE_ID = 12

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(WATCH_CHANNEL, "Слежение за домом", NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(ARRIVAL_CHANNEL, "Кто пришёл", NotificationManager.IMPORTANCE_HIGH),
        )
        manager.createNotificationChannel(
            NotificationChannel(TASK_CHANNEL, "Задачи", NotificationManager.IMPORTANCE_HIGH),
        )
        manager.createNotificationChannel(
            NotificationChannel(UPDATE_CHANNEL, "Обновления", NotificationManager.IMPORTANCE_HIGH),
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

    fun taskForYou(context: Context, title: String, from: String?, taskId: Int) {
        val who = from?.takeIf { it.isNotBlank() }
        val notification = NotificationCompat.Builder(context, TASK_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_online)
            .setContentTitle(if (who == null) "Тебе задача" else "$who дал задачу")
            .setContentText(title)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        if (canNotify(context)) {
            NotificationManagerCompat.from(context).notify(2000 + taskId, notification)
        }
    }

    fun taskReminder(context: Context, title: String, from: String?, reminderId: Int) {
        val who = from?.takeIf { it.isNotBlank() }
        val notification = NotificationCompat.Builder(context, TASK_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_online)
            .setContentTitle(if (who == null) "Напоминание" else "$who напоминает")
            .setContentText(title)
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        if (canNotify(context)) {
            NotificationManagerCompat.from(context).notify(3000 + reminderId, notification)
        }
    }

    fun appUpdate(context: Context, versionName: String) {
        ensureChannels(context)
        val label = versionName.ifBlank { "новее" }
        val notification = NotificationCompat.Builder(context, UPDATE_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_online)
            .setContentTitle("Новая версия")
            .setContentText("Вышла $label. Можно обновить приложение.")
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        if (canNotify(context)) {
            NotificationManagerCompat.from(context).notify(UPDATE_ID, notification)
        }
    }

    fun clearAppUpdate(context: Context) {
        NotificationManagerCompat.from(context).cancel(UPDATE_ID)
    }

    fun taskFinished(context: Context, title: String, from: String?, kind: String, noticeId: Int) {
        val who = from?.takeIf { it.isNotBlank() }
        val headline = if (kind == "review") "К проверке" else "Задача сделана"
        val notification = NotificationCompat.Builder(context, TASK_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_online)
            .setContentTitle(headline)
            .setContentText(if (who == null) title else "$who · $title")
            .setAutoCancel(true)
            .setContentIntent(openApp(context))
            .build()
        if (canNotify(context)) {
            NotificationManagerCompat.from(context).notify(4000 + noticeId, notification)
        }
    }

    private fun canNotify(context: Context): Boolean {
        return android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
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
