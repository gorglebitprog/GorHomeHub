package com.gorhomehub.app

import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService

class HomeWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        return HomeWidgetFactory(applicationContext)
    }
}

private class HomeWidgetFactory(
    private val context: Context,
) : RemoteViewsService.RemoteViewsFactory {
    private var lines: List<String> = emptyList()

    override fun onCreate() {
        lines = HomeWidget.taskLines(context)
    }

    override fun onDataSetChanged() {
        lines = HomeWidget.taskLines(context)
    }

    override fun onDestroy() {
        lines = emptyList()
    }

    override fun getCount(): Int = lines.size

    override fun getViewAt(position: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_task_row)
        views.setTextViewText(R.id.widget_task, lines.getOrElse(position) { "" })
        val fillIn = Intent()
        views.setOnClickFillInIntent(R.id.widget_row, fillIn)
        return views
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long = position.toLong()

    override fun hasStableIds(): Boolean = false
}
