package com.gorhomehub.app

object ReminderPoller {
    fun poll(app: GorHomeHubApp) {
        if (!app.session.isLoggedIn) return
        val seed = app.session.lastReminderId == 0
        while (true) {
            val previous = app.session.lastReminderId
            val page = app.api.reminders(previous)
            if (!seed) {
                for (item in page.items) {
                    ArrivalNotifier.taskReminder(app, item.title, item.from_name, item.id)
                }
            }
            if (page.last_id > previous) {
                app.session.lastReminderId = page.last_id
            }
            if (page.items.size < FEED_PAGE || app.session.lastReminderId <= previous) break
        }
    }
}
