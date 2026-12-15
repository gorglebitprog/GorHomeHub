package com.gorhomehub.app

object NoticePoller {
    fun poll(app: GorHomeHubApp) {
        if (!app.session.isLoggedIn) return
        val seed = app.session.lastNoticeId == 0
        while (true) {
            val previous = app.session.lastNoticeId
            val page = app.api.notices(previous)
            if (!seed) {
                for (item in page.items) {
                    ArrivalNotifier.taskFinished(app, item.title, item.from_name, item.kind, item.id)
                }
            }
            if (page.last_id > previous) {
                app.session.lastNoticeId = page.last_id
            }
            if (page.items.size < FEED_PAGE || app.session.lastNoticeId <= previous) break
        }
    }
}
