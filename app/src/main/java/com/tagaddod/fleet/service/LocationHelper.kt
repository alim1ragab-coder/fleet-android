package com.tagaddod.fleet.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat

/** One quiet position read. No prompt, no dialog: nothing if the permission is not there. */
object LocationHelper {

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun lastKnown(context: Context): Location? {
        if (!hasPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        var best: Location? = null
        for (provider in listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )) {
            val fix = try {
                manager.getLastKnownLocation(provider)
            } catch (err: Exception) {
                null
            }
            if (fix != null && (best == null || fix.time > best.time)) best = fix
        }
        // A fix older than a quarter of an hour is not where he is now.
        if (best != null && System.currentTimeMillis() - best.time > 15 * 60 * 1000L) return null
        return best
    }
}
