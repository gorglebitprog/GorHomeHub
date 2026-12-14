package com.gorhomehub.app

object ArrivalPoller {
    fun poll(app: GorHomeHubApp) {
        if (!app.session.isLoggedIn) return
        val page = app.api.arrivals(app.session.lastArrivalId)
        val mine = app.session.userId
        val firstSync = app.session.lastArrivalId == 0
        if (!firstSync) {
            for (item in page.items) {
                if (item.user_id != mine) {
                    ArrivalNotifier.arrived(app, item.display_name, item.id)
                }
            }
        }
        if (page.last_id > app.session.lastArrivalId) {
            app.session.lastArrivalId = page.last_id
        }
    }
}
