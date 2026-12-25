package com.tagaddod.fleet

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class FleetApp : Application() {

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val tracking = NotificationChannel(
                CHANNEL_TRACKING,
                getString(R.string.channel_tracking),
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "بيبان طول ما التتبع شغال" }
            val reminder = NotificationChannel(
                CHANNEL_REMINDER,
                getString(R.string.channel_reminder),
                NotificationManager.IMPORTANCE_HIGH
            ).apply { description = getString(R.string.channel_reminder_desc) }
            manager.createNotificationChannel(tracking)
            manager.createNotificationChannel(reminder)
        }
    }

    companion object {
        const val CHANNEL_TRACKING = "tracking"
        const val CHANNEL_REMINDER = "reminder"
    }
}
