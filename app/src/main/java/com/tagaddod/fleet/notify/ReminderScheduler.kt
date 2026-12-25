package com.tagaddod.fleet.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.tagaddod.fleet.data.Store
import java.util.Calendar

/** One alarm a day at the time the rep picked; it re-arms itself when it fires. */
object ReminderScheduler {

    private const val REQUEST_CODE = 4242

    fun schedule(context: Context) {
        val store = Store.get(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = pendingIntent(context)
        alarmManager.cancel(pending)
        if (!store.reminderEnabled) return

        val whenAt = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, store.reminderHour)
            set(Calendar.MINUTE, store.reminderMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }

        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        try {
            if (exactAllowed) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenAt.timeInMillis, pending)
            } else {
                alarmManager.setWindow(AlarmManager.RTC_WAKEUP, whenAt.timeInMillis, 15 * 60 * 1000L, pending)
            }
        } catch (err: SecurityException) {
            alarmManager.setWindow(AlarmManager.RTC_WAKEUP, whenAt.timeInMillis, 30 * 60 * 1000L, pending)
        }
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
