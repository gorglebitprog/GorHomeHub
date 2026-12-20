package com.gorhomehub.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews

class HomeWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = render(context)
        ids.forEach { manager.updateAppWidget(it, views) }
        manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_tasks)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle,
    ) {
        manager.updateAppWidget(appWidgetId, render(context))
        manager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.widget_tasks)
    }

    companion object {
        private const val PREFS = "ghh-widget"
        private const val LOGGED = "logged"
        private const val TASKS = "tasks"
        private const val COUNT = "count"

        fun sync(app: GorHomeHubApp) {
            if (!app.session.isLoggedIn) {
                show(app, loggedIn = false, userId = 0, tasks = emptyList())
                return
            }
            val cache = TaskCache(app)
            val remote = runCatching { app.api.tasks() }.getOrNull()
            val tasks = if (remote != null) {
                cache.saveTasks(app.session.userId, remote)
                remote
            } else {
                val cached = cache.tasks(app.session.userId)
                if (cached.isEmpty()) return
                val outbox = Outbox(app)
                val dropped = outbox.pendingServerTaskDeletes()
                val done = outbox.pendingServerTaskDones()
                val review = outbox.pendingServerTaskReviews()
                cached.filter { it.id !in dropped }.map {
                    when {
                        it.id in done -> it.copy(status = "done", archived = true)
                        it.id in review -> it.copy(status = "review", archived = false)
                        else -> it
                    }
                }
            }
            if (remote != null) TaskPoller.consider(app, tasks)
            show(app, loggedIn = true, userId = app.session.userId, tasks = tasks)
        }

        fun show(
            context: Context,
            loggedIn: Boolean,
            userId: Int,
            tasks: List<TaskDto>,
        ) {
            val open = if (loggedIn) openTasks(tasks) else emptyList()
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            prefs.putBoolean(LOGGED, loggedIn)
            prefs.putInt(COUNT, open.size)
            prefs.putString(TASKS, if (loggedIn) taskLines(open, userId).joinToString("\n") else "")
            prefs.apply()
            LauncherIcon.setTaskCount(context, open.size)
            publish(context)
        }

        fun taskLines(context: Context): List<String> {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!prefs.getBoolean(LOGGED, false)) return emptyList()
            return prefs.getString(TASKS, "").orEmpty().split("\n").filter { it.isNotBlank() }
        }

        private fun openTasks(tasks: List<TaskDto>): List<TaskDto> {
            return tasks.filter { it.id > 0 && !it.archived && it.status != "done" && it.status != "confirmed" }
        }

        private fun taskLines(open: List<TaskDto>, userId: Int): List<String> {
            val mine = open.filter { it.assignee_id == userId }
            val rest = open.filter { it.assignee_id != userId }
            return (mine + rest).map { it.title.replace('\n', ' ').trim() }.filter { it.isNotBlank() }
        }

        private fun publish(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, HomeWidget::class.java))
            if (ids.isEmpty()) return
            val views = render(context)
            ids.forEach { manager.updateAppWidget(it, views) }
            manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_tasks)
        }

        private fun render(context: Context): RemoteViews {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val views = RemoteViews(context.packageName, R.layout.widget_home)
            val logged = prefs.getBoolean(LOGGED, false)
            val lines = taskLines(context)
            if (!logged) {
                views.setTextViewText(R.id.widget_title, "Войдите")
                views.setViewVisibility(R.id.widget_count, View.GONE)
                views.setViewVisibility(R.id.widget_tasks, View.GONE)
                views.setViewVisibility(R.id.widget_empty, View.VISIBLE)
                views.setTextViewText(R.id.widget_empty, "Войдите")
            } else {
                views.setTextViewText(R.id.widget_title, "Задачи")
                views.setViewVisibility(R.id.widget_count, View.VISIBLE)
                views.setTextViewText(R.id.widget_count, prefs.getInt(COUNT, 0).toString())
                views.setViewVisibility(R.id.widget_tasks, View.VISIBLE)
                views.setViewVisibility(R.id.widget_empty, if (lines.isEmpty()) View.VISIBLE else View.GONE)
                views.setTextViewText(R.id.widget_empty, "Нет открытых задач")
            }
            val adapter = Intent(context, HomeWidgetService::class.java).apply {
                data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME))
            }
            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widget_tasks, adapter)
            views.setEmptyView(R.id.widget_tasks, R.id.widget_empty)
            val intent = Intent(context, MainActivity::class.java)
            val openApp = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val openFromRow = PendingIntent.getActivity(
                context,
                1,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, openApp)
            views.setPendingIntentTemplate(R.id.widget_tasks, openFromRow)
            return views
        }
    }
}
