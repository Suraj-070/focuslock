package com.suraj.focuslock

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Home screen widget: streak, today's focus and a start or stop button. */
class FocusWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = update(context)

    companion object {
        fun update(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, FocusWidget::class.java))
            if (ids.isEmpty()) return
            val state = Store(context).state()
            val views = RemoteViews(context.packageName, R.layout.widget)
            views.setTextViewText(R.id.streak, "${state.streak} day streak")
            views.setTextViewText(R.id.today, Analytics.duration(state.todayMinutes))
            views.setTextViewText(R.id.button, if (state.sessionActive) "Stop focus" else "Start focus")
            views.setOnClickPendingIntent(
                R.id.button,
                PendingIntent.getActivity(
                    context, 1,
                    Intent(context, QuickStartActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            views.setOnClickPendingIntent(
                R.id.root,
                PendingIntent.getActivity(
                    context, 2, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            manager.updateAppWidget(ids, views)
        }
    }
}
