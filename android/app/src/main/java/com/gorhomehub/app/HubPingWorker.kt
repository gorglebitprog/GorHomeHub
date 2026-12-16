package com.gorhomehub.app

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class HubPingWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as GorHomeHubApp
        val online = runCatching { app.api.ping() }.isSuccess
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
        return Result.success()
    }

    companion object {
        private const val UNIQUE = "hub-ping"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<HubPingWorker>(15, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
