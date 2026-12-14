package com.gorhomehub.app

import android.app.Application
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

class GorHomeHubApp : Application() {
    lateinit var session: SessionStore
        private set
    lateinit var api: HubApi
        private set

    override fun onCreate() {
        super.onCreate()
        session = SessionStore(this)
        api = HubApi(session)
        HubPingWorker.schedule(this)
        WorkManager.getInstance(this).enqueueUniqueWork(
            "hub-ping-now",
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<HubPingWorker>().build(),
        )
        if (session.isLoggedIn) {
            PresenceWatchService.start(this)
        }
    }
}
