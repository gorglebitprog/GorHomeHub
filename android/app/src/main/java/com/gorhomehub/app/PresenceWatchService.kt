package com.gorhomehub.app

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class PresenceWatchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ArrivalNotifier.ensureChannels(this)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                ArrivalNotifier.WATCH_ID,
                ArrivalNotifier.watchNotification(this),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(ArrivalNotifier.WATCH_ID, ArrivalNotifier.watchNotification(this))
        }
        loop = scope.launch {
            while (isActive) {
                val app = applicationContext as GorHomeHubApp
                if (!app.session.isLoggedIn) {
                    stopSelf()
                    break
                }
                runCatching { ArrivalPoller.poll(app) }
                runCatching { HomeWidget.sync(app) }
                runCatching { ReminderPoller.poll(app) }
                runCatching { NoticePoller.poll(app) }
                runCatching { UpdatePoller.poll(app) }
                delay(20_000)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        loop?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) {
            val app = context.applicationContext
            if (app is GorHomeHubApp && !app.session.isLoggedIn) return
            ContextCompat.startForegroundService(context, Intent(context, PresenceWatchService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PresenceWatchService::class.java))
        }
    }
}
