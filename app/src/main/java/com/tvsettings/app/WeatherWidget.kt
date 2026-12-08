package com.tvsettings.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import java.text.DateFormat
import java.util.Date

class WeatherWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { render(context, manager, it) }
    }

    override fun onEnabled(context: Context) {
        if (!Weather.enabled(context)) return
        Weather.schedule(context)
        Thread { Weather.refresh(context) }.start()
    }

    override fun onDisabled(context: Context) {
        if (!hasWidgets(context)) Weather.cancel(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_REFRESH) {
            Thread { Weather.refresh(context) }.start()
            return
        }
        super.onReceive(context, intent)
    }

    companion object {
        const val ACTION_REFRESH = "com.tvsettings.app.WEATHER_REFRESH"

        private fun ids(context: Context): IntArray =
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, WeatherWidget::class.java))

        fun hasWidgets(context: Context): Boolean = ids(context).isNotEmpty()

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            ids(context).forEach { render(context, manager, it) }
        }

        private fun render(context: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_weather)
            views.setTextViewText(R.id.wx_place, Weather.place(context) ?: "")
            val now = Weather.cached(context)
            if (now == null) {
                views.setTextViewText(R.id.wx_temp, "--")
                views.setTextViewText(R.id.wx_cond, context.getString(R.string.wx_loading))
                views.setTextViewText(R.id.wx_time, "")
            } else {
                views.setTextViewText(R.id.wx_temp, Weather.displayTemp(context, now.tempC))
                views.setTextViewText(R.id.wx_cond, context.getString(Weather.condition(now.code)))
                views.setTextViewText(R.id.wx_time, DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(now.at)))
            }
            // a tap refreshes it
            val intent = Intent(ACTION_REFRESH).setClass(context, WeatherWidget::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
            views.setOnClickPendingIntent(R.id.wx_root, PendingIntent.getBroadcast(context, 1, intent, flags))
            manager.updateAppWidget(id, views)
        }
    }
}
