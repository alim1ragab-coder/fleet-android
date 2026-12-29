package com.tagaddod.fleet.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.tagaddod.fleet.FleetApp
import com.tagaddod.fleet.MainActivity
import com.tagaddod.fleet.R
import com.tagaddod.fleet.data.Api
import com.tagaddod.fleet.data.Store
import com.tagaddod.fleet.widget.StatusWidgetProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The reason this app exists: it keeps reporting the rep's position while the screen is
 * locked, with a notification that stays up so Android does not quietly kill it.
 *
 * Each tick pulls the state with the current fix attached, which is the same path the web
 * app uses to stamp the rep's last place on the Accounts sheet. No new server action.
 */
class LocationService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private var manager: LocationManager? = null
    private var latest: Location? = null

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            latest = location
        }

        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    private val tick = object : Runnable {
        override fun run() {
            pushOnce()
            handler.postDelayed(this, store.intervalMinutes * 60_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = Store.get(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            store.trackingOn = false
            stopSelf()
            return START_NOT_STICKY
        }
        store.trackingOn = true
        startForegroundSafely()
        listen()
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        try {
            manager?.removeUpdates(listener)
        } catch (err: Exception) {
            // nothing to remove
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun listen() {
        if (!LocationHelper.hasPermission(this)) return
        manager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        try {
            manager?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 60_000L, 25f, listener, Looper.getMainLooper())
            manager?.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 60_000L, 50f, listener, Looper.getMainLooper())
        } catch (err: Exception) {
            // A phone without a provider still gets the last known fix on each tick.
        }
    }

    private fun pushOnce() {
        val token = store.token ?: return
        val fix = latest ?: LocationHelper.lastKnown(this)
        Thread {
            try {
                val state = Api.getState(token, fix)
                store.lastSummary = state.widgetLine()
                store.lastSubLine = state.widgetSub()
                store.lastSyncAt = System.currentTimeMillis()
                handler.post {
                    notify("آخر إرسال " + clock())
                    StatusWidgetProvider.updateAll(this)
                }
            } catch (err: Exception) {
                handler.post { notify("آخر محاولة فشلت " + clock()) }
            }
        }.start()
    }

    private fun clock(): String =
        SimpleDateFormat("h:mm a", Locale("ar", "EG")).format(Date())

    private fun startForegroundSafely() {
        val type = if (android.os.Build.VERSION.SDK_INT >= 29)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification("بيبدأ…"), type)
        } catch (err: Exception) {
            stopSelf()
        }
    }

    private fun notify(text: String) {
        val notification = buildNotification(text)
        val manager = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, LocationService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, FleetApp.CHANNEL_TRACKING)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setSubText(getString(R.string.tracking_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "إيقاف", stop)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.tagaddod.fleet.STOP_TRACKING"

        fun start(context: Context) {
            val intent = Intent(context, LocationService::class.java)
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LocationService::class.java))
            Store.get(context).trackingOn = false
        }
    }
}
