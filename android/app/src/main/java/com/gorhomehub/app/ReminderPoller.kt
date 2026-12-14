package com.gorhomehub.app

object ReminderPoller {
    fun poll(app: GorHomeHubApp) {
        if (!app.session.isLoggedIn) return
        val page = app.api.reminders(app.session.lastReminderId)
        val firstSync = app.session.lastReminderId == 0
        if (!firstSync) {
            for (item in page.items) {
                ArrivalNotifier.taskReminder(app, item.title, item.from_name, item.id)
            }
        }
        if (page.last_id > app.session.lastReminderId) {
            app.session.lastReminderId = page.last_id
        }
    }
}
