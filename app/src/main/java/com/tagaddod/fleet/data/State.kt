package com.tagaddod.fleet.data

import org.json.JSONObject

/** The slice of get_state the native home screen and the widget show. */
data class HomeState(
    val name: String,
    val role: String,
    val tripCount: Int,
    val allowanceTotal: Double,
    val pendingExtra: Int,
    val monthTrips: Int,
    val monthAllowance: Double,
    val activeReps: Int,
    val locations: Int
) {
    val isAdmin: Boolean get() = role == "admin"

    /** The one line the widget shows. */
    fun widgetLine(): String =
        if (isAdmin) "$monthTrips رحلة الشهر · $activeReps مندوب"
        else "$tripCount رحلة · ${fmt(allowanceTotal)} ج.م بدل"

    fun widgetSub(): String =
        if (isAdmin) "بدل الشهر ${fmt(monthAllowance)} ج.م · $locations مكان"
        else "الشهر ده ${monthTrips} رحلة · ${fmt(monthAllowance)} ج.م"

    companion object {
        fun fmt(value: Double): String {
            val rounded = Math.round(value * 100.0) / 100.0
            return if (rounded == Math.floor(rounded)) rounded.toLong().toString() else rounded.toString()
        }

        fun from(data: JSONObject): HomeState {
            val user = data.optJSONObject("user") ?: JSONObject()
            val kpis = data.optJSONObject("adminKpis") ?: JSONObject()
            var monthTrips = kpis.optInt("monthTripsCount", -1)
            var monthAllowance = kpis.optDouble("monthAllowanceTotal", -1.0)
            if (monthTrips < 0) {
                val summary = data.optJSONArray("monthlySummary")
                var trips = 0
                var allowance = 0.0
                if (summary != null) {
                    for (i in 0 until summary.length()) {
                        val row = summary.optJSONObject(i) ?: continue
                        trips += row.optInt("days", 0)
                        allowance += row.optDouble("allowance", 0.0)
                    }
                }
                monthTrips = trips
                monthAllowance = allowance
            }
            return HomeState(
                name = user.optString("name", ""),
                role = user.optString("role", "rep"),
                tripCount = data.optInt("tripCount", 0),
                allowanceTotal = data.optDouble("tripAllowanceTotal", 0.0),
                pendingExtra = data.optInt("pendingExtraCount", 0),
                monthTrips = monthTrips,
                monthAllowance = monthAllowance,
                activeReps = kpis.optInt("activeRepsCount", 0),
                locations = kpis.optInt("locationsCount", 0)
            )
        }
    }
}
