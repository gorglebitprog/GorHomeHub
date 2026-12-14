package com.gorhomehub.app

object NoticePoller {
    fun poll(app: GorHomeHubApp) {
        if (!app.session.isLoggedIn) return
        val page = app.api.notices(app.session.lastNoticeId)
        val firstSync = app.session.lastNoticeId == 0
        if (!firstSync) {
            for (item in page.items) {
                ArrivalNotifier.taskFinished(app, item.title, item.from_name, item.kind, item.id)
            }
        }
        if (page.last_id > app.session.lastNoticeId) {
            app.session.lastNoticeId = page.last_id
        }
    }
}
