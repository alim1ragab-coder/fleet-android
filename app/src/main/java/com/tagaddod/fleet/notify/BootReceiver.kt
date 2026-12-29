package com.tagaddod.fleet.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.tagaddod.fleet.data.Store
import com.tagaddod.fleet.service.BubbleService
import com.tagaddod.fleet.service.LocationService

/** After a restart or an update, put the reminder and the tracking back. */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        ReminderScheduler.schedule(context)
        val store = Store.get(context)
        if (BubbleService.isEnabled(context) && android.provider.Settings.canDrawOverlays(context)) {
            try {
                BubbleService.start(context)
            } catch (_: Exception) {
                // Refused from the background; he can switch it back on from the app.
            }
        }
        if (store.trackingOn && store.token != null) {
            try {
                LocationService.start(context)
            } catch (err: Exception) {
                // Android refused a background start; the rep can start it from the app.
            }
        }
    }
}
