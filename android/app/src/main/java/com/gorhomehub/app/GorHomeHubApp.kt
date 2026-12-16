package com.gorhomehub.app

import android.app.Application

class GorHomeHubApp : Application() {
    lateinit var session: SessionStore
        private set
    lateinit var api: HubApi
        private set

    override fun onCreate() {
        super.onCreate()
        LauncherIcon.install(this)
        session = SessionStore(this)
        api = HubApi(session)
        ArrivalNotifier.ensureChannels(this)
        ArrivalNotifier.clearWatchNotification(this)
        HubPingWorker.schedule(this)
    }
}
