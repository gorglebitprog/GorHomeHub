package com.gorhomehub.app

object UpdatePoller {
    private val lock = Any()

    fun poll(app: GorHomeHubApp): AppVersionDto? {
        if (!app.session.isLoggedIn) return null
        val remote = runCatching { app.api.appVersion() }.getOrNull() ?: return null
        synchronized(lock) {
            val code = remote.version_code
            if (code > BuildConfig.VERSION_CODE) {
                if (code > app.session.lastNotifiedVersionCode) {
                    ArrivalNotifier.appUpdate(app, remote.version_name)
                    app.session.lastNotifiedVersionCode = code
                }
            } else {
                ArrivalNotifier.clearAppUpdate(app)
            }
        }
        return remote
    }
}
