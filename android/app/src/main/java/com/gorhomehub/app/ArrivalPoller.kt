package com.gorhomehub.app

object ArrivalPoller {
    fun poll(app: GorHomeHubApp) {
        if (!app.session.isLoggedIn) return
        if (!app.session.presenceEnabled) return
        val seed = app.session.lastArrivalId == 0
        while (true) {
            val previous = app.session.lastArrivalId
            val page = app.api.arrivals(previous)
            if (!seed) {
                for (item in page.items) {
                    if (item.user_id != app.session.userId) {
                        ArrivalNotifier.arrived(app, item.display_name, item.id)
                    }
                }
            }
            if (page.last_id > previous) {
                app.session.lastArrivalId = page.last_id
            }
            if (page.items.size < FEED_PAGE || app.session.lastArrivalId <= previous) break
        }
    }
}
