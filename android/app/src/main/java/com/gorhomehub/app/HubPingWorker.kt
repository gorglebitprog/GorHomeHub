package com.gorhomehub.app

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class HubPingWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as GorHomeHubApp
        val status = runCatching { app.api.ping() }.getOrNull()
        val online = status != null
        if (status != null) {
            app.session.presenceEnabled = status.presence_enabled
        }
        LauncherIcon.setOnline(applicationContext, online)
        if (online) {
            runCatching { Outbox(applicationContext).flush(app.api) }
        }
        if (online && app.session.isLoggedIn) {
            runCatching { ArrivalPoller.poll(app) }
            runCatching { HomeWidget.sync(app) }
            runCatching { ReminderPoller.poll(app) }
            runCatching { NoticePoller.poll(app) }
            runCatching { UpdatePoller.poll(app) }
        }
        if (!isStopped) scheduleNext(applicationContext)
        return Result.success()
    }

    companion object {
        private const val WATCH = "hub-ping-watch"
        private const val LEGACY = "hub-ping"
        private const val LEGACY_NOW = "hub-ping-now"
        private const val GAP_SECONDS = 30L

        fun schedule(context: Context) {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(LEGACY)
            wm.cancelUniqueWork(LEGACY_NOW)
            wm.enqueueUniqueWork(
                WATCH,
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<HubPingWorker>().build(),
            )
        }

        private fun scheduleNext(context: Context) {
            val next = OneTimeWorkRequestBuilder<HubPingWorker>()
                .setInitialDelay(GAP_SECONDS, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                WATCH,
                ExistingWorkPolicy.APPEND,
                next,
            )
        }
    }
}
