package com.gorhomehub.app

object TaskPoller {
    private val lock = Any()

    fun poll(app: GorHomeHubApp) {
        if (!app.session.isLoggedIn) return
        val tasks = app.api.tasks()
        consider(app, tasks)
    }

    fun consider(app: GorHomeHubApp, tasks: List<TaskDto>) {
        val session = app.session
        if (!session.isLoggedIn || session.userId == 0) return
        synchronized(lock) {
            val mine = session.userId
            val assigned = tasks.filter { it.id > 0 && it.assignee_id == mine }
            if (!session.tasksSeeded()) {
                session.rememberTasks(assigned.map { it.id })
                return
            }
            val fresh = mutableListOf<Int>()
            for (task in assigned) {
                if (task.id in session.seenTaskIds()) continue
                fresh.add(task.id)
                val own = task.created_by_id == mine
                if (!own && task.status == "open" && !task.archived) {
                    ArrivalNotifier.taskForYou(app, task.title, task.created_by_name, task.id)
                }
            }
            if (fresh.isNotEmpty()) session.rememberTasks(fresh)
        }
    }
}
