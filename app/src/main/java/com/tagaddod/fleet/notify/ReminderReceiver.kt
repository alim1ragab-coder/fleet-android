package com.tagaddod.fleet.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.tagaddod.fleet.FleetApp
import com.tagaddod.fleet.MainActivity
import com.tagaddod.fleet.R
import com.tagaddod.fleet.data.Store

/** The daily «لسه مسجلتش النهاردة؟» notification, and the alarm for tomorrow. */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val store = Store.get(context)
        if (store.reminderEnabled && store.token != null) {
            show(context)
        }
        ReminderScheduler.schedule(context)
    }

    private fun show(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    FleetApp.CHANNEL_REMINDER,
                    context.getString(R.string.channel_reminder),
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, FleetApp.CHANNEL_REMINDER)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText("لسه مسجلتش النهاردة؟ افتح البرنامج وسجّل رحلات اليوم قبل ما يقفل.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("افتح البرنامج وسجّل رحلات اليوم قبل ما يقفل."))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            manager.notify(REMINDER_ID, notification)
        } catch (err: SecurityException) {
            // Notifications blocked by the phone; nothing else to do here.
        }
    }

    companion object {
        const val REMINDER_ID = 2002
    }
}
