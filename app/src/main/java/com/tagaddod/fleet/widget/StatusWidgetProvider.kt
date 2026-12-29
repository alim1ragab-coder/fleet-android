package com.tagaddod.fleet.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.tagaddod.fleet.MainActivity
import com.tagaddod.fleet.R
import com.tagaddod.fleet.data.Store
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The home-screen widget: one line of real state, and a tap that opens the app. */
class StatusWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) render(context, manager, id)
    }

    companion object {

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, StatusWidgetProvider::class.java))
            for (id in ids) render(context, manager, id)
        }

        private fun render(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val store = Store.get(context)
            val views = RemoteViews(context.packageName, R.layout.widget_status)
            val summary = store.lastSummary
            views.setTextViewText(
                R.id.widget_status,
                if (summary.isBlank()) "سجّل دخولك الأول" else summary
            )
            views.setTextViewText(
                R.id.widget_sub,
                if (store.lastSyncAt <= 0L) "افتح البرنامج للتحديث"
                else store.lastSubLine + " · " + clock(store.lastSyncAt)
            )
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, open)
            val dictate = PendingIntent.getActivity(
                context,
                1,
                Intent(context, com.tagaddod.fleet.VoiceCaptureActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_mic, dictate)
            manager.updateAppWidget(widgetId, views)
        }

        private fun clock(at: Long): String =
            SimpleDateFormat("h:mm a", Locale("ar", "EG")).format(Date(at))
    }
}
