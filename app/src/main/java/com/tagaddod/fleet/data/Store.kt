package com.tagaddod.fleet.data

import android.content.Context
import android.content.SharedPreferences

/** Everything the app keeps on the phone: the session and the user's choices. */
class Store(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("fleet_prefs", Context.MODE_PRIVATE)

    var token: String?
        get() = sp.getString(KEY_TOKEN, null)
        set(value) = sp.edit().putString(KEY_TOKEN, value).apply()

    var phone: String
        get() = sp.getString(KEY_PHONE, "") ?: ""
        set(value) = sp.edit().putString(KEY_PHONE, value).apply()

    var name: String
        get() = sp.getString(KEY_NAME, "") ?: ""
        set(value) = sp.edit().putString(KEY_NAME, value).apply()

    var role: String
        get() = sp.getString(KEY_ROLE, "rep") ?: "rep"
        set(value) = sp.edit().putString(KEY_ROLE, value).apply()

    var reminderEnabled: Boolean
        get() = sp.getBoolean(KEY_REMINDER_ON, true)
        set(value) = sp.edit().putBoolean(KEY_REMINDER_ON, value).apply()

    var reminderHour: Int
        get() = sp.getInt(KEY_REMINDER_HOUR, 18)
        set(value) = sp.edit().putInt(KEY_REMINDER_HOUR, value).apply()

    var reminderMinute: Int
        get() = sp.getInt(KEY_REMINDER_MIN, 0)
        set(value) = sp.edit().putInt(KEY_REMINDER_MIN, value).apply()

    var intervalMinutes: Int
        get() = sp.getInt(KEY_INTERVAL, 15)
        set(value) = sp.edit().putInt(KEY_INTERVAL, value.coerceIn(5, 60)).apply()

    var trackingOn: Boolean
        get() = sp.getBoolean(KEY_TRACKING_ON, false)
        set(value) = sp.edit().putBoolean(KEY_TRACKING_ON, value).apply()

    /** One line for the widget: what the last successful pull said. */
    var lastSummary: String
        get() = sp.getString(KEY_SUMMARY, "") ?: ""
        set(value) = sp.edit().putString(KEY_SUMMARY, value).apply()

    var lastSubLine: String
        get() = sp.getString(KEY_SUB, "") ?: ""
        set(value) = sp.edit().putString(KEY_SUB, value).apply()

    var lastSyncAt: Long
        get() = sp.getLong(KEY_SYNC_AT, 0L)
        set(value) = sp.edit().putLong(KEY_SYNC_AT, value).apply()

    /** Client names cached from the last pull, so the picker works with no network. */
    var clientsJson: String
        get() = sp.getString(KEY_CLIENTS, "[]") ?: "[]"
        set(value) = sp.edit().putString(KEY_CLIENTS, value).apply()

    fun clearSession() {
        sp.edit().remove(KEY_TOKEN).remove(KEY_NAME).remove(KEY_ROLE).apply()
    }

    companion object {
        private const val KEY_TOKEN = "token"
        private const val KEY_PHONE = "phone"
        private const val KEY_NAME = "name"
        private const val KEY_ROLE = "role"
        private const val KEY_REMINDER_ON = "reminder_on"
        private const val KEY_REMINDER_HOUR = "reminder_hour"
        private const val KEY_REMINDER_MIN = "reminder_min"
        private const val KEY_INTERVAL = "interval_min"
        private const val KEY_TRACKING_ON = "tracking_on"
        private const val KEY_SUMMARY = "summary"
        private const val KEY_SUB = "sub"
        private const val KEY_SYNC_AT = "sync_at"
        private const val KEY_CLIENTS = "clients"

        fun get(context: Context): Store = Store(context)
    }
}
