package com.gorhomehub.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews

class HomeWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = render(context)
        ids.forEach { manager.updateAppWidget(it, views) }
    }

    companion object {
        private const val PREFS = "ghh-widget"
        private const val LOGGED = "logged"
        private const val TASKS = "tasks"

        fun sync(app: GorHomeHubApp) {
            if (!app.session.isLoggedIn) {
                show(app, loggedIn = false, userId = 0, tasks = emptyList())
                return
            }
            val tasks = runCatching { app.api.tasks() }.getOrNull() ?: return
            TaskPoller.consider(app, tasks)
            show(app, loggedIn = true, userId = app.session.userId, tasks = tasks)
        }

        fun show(
            context: Context,
            loggedIn: Boolean,
            userId: Int,
            tasks: List<TaskDto>,
        ) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            prefs.putBoolean(LOGGED, loggedIn)
            prefs.putString(TASKS, if (loggedIn) taskLines(tasks, userId).joinToString("\n") else "")
            prefs.apply()
            publish(context)
        }

        private fun taskLines(tasks: List<TaskDto>, userId: Int): List<String> {
            val open = tasks.filter { it.id > 0 && !it.archived && it.status != "done" && it.status != "confirmed" }
            val mine = open.filter { it.assignee_id == userId }
            val rest = open.filter { it.assignee_id != userId }
            return (mine + rest).take(3).map { it.title }
        }

        private fun publish(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, HomeWidget::class.java))
            if (ids.isEmpty()) return
            val views = render(context)
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        private fun render(context: Context): RemoteViews {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val views = RemoteViews(context.packageName, R.layout.widget_home)
            val logged = prefs.getBoolean(LOGGED, false)
            val rows = listOf(R.id.widget_row_1, R.id.widget_row_2, R.id.widget_row_3)
            val slots = listOf(R.id.widget_task_1, R.id.widget_task_2, R.id.widget_task_3)
            if (!logged) {
                views.setTextViewText(R.id.widget_title, "Войдите")
                rows.forEach { views.setViewVisibility(it, View.GONE) }
            } else {
                views.setTextViewText(R.id.widget_title, "Задачи")
                val lines = prefs.getString(TASKS, "").orEmpty().split("\n").filter { it.isNotBlank() }
                rows.forEachIndexed { index, row ->
                    val line = lines.getOrNull(index)
                    if (line == null) {
                        views.setViewVisibility(row, View.GONE)
                    } else {
                        views.setViewVisibility(row, View.VISIBLE)
                        views.setTextViewText(slots[index], line)
                    }
                }
                if (lines.isEmpty()) {
                    views.setViewVisibility(R.id.widget_row_1, View.VISIBLE)
                    views.setTextViewText(R.id.widget_task_1, "Нет открытых задач")
                }
            }
            val intent = Intent(context, MainActivity::class.java)
            val pending = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            return views
        }
    }
}
