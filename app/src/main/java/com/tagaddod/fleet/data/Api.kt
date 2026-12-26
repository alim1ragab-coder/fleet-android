package com.tagaddod.fleet.data

import android.location.Location
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A business error the server itself sent back, safe to show to the user. */
class ApiException(message: String) : Exception(message)

/**
 * Talks to the same Apps Script deployment the web app uses.
 *
 * Apps Script answers a POST with "OK" and no body, then keeps the real result for a
 * while under the request id. So every call sends, then polls action=result until the
 * answer is ready. No new endpoint and no schema change: the native app is just another
 * client of the version-11 script.
 */
object Api {

    const val BASE =
        "https://script.google.com/macros/s/AKfycbzJ7556QIAnGH_kGbXF_aTyaQQZjvxXKlfcjDEas_qXdvFOhj8OoVGVvXO4H9-_4enE2w/exec"

    fun locationJson(location: Location?): JSONObject? {
        if (location == null) return null
        return JSONObject()
            .put("lat", location.latitude)
            .put("lng", location.longitude)
            .put("acc", if (location.hasAccuracy()) location.accuracy.toDouble() else 0.0)
    }

    fun login(phone: String, pin: String): String {
        val payload = JSONObject().put("phone", phone).put("password", pin)
        val res = call("login", payload, null)
        if (!res.optBoolean("ok", false)) {
            if (res.optString("code") == "FIRST_LOGIN") {
                throw ApiException("هذا أول دخول للحساب. سجّل من البرنامج على الويب مرة واحدة.")
            }
            throw ApiException(res.optString("error", "تعذر تسجيل الدخول."))
        }
        return res.optString("sessionToken", "")
    }

    fun getState(token: String, location: Location?, summaryMonth: String? = null): HomeState {
        val payload = JSONObject()
        locationJson(location)?.let { payload.put("location", it) }
        if (!summaryMonth.isNullOrEmpty()) payload.put("summaryMonth", summaryMonth)
        val res = call("get_state", payload, token)
        if (!res.optBoolean("ok", false)) {
            throw ApiException(res.optString("error", "تعذر تحميل البيانات."))
        }
        return HomeState.from(res.getJSONObject("data"))
    }

    /** One closing row for one client on one day, exactly as the web app writes it. */
    fun addCloseDay(token: String, payload: JSONObject): Boolean {
        val res = call("add_close_day", payload, token, 30000)
        if (!res.optBoolean("ok", false)) {
            throw ApiException(res.optString("error", "تعذر حفظ تقفيل اليوم."))
        }
        return true
    }

    /** The day's closings, so the screen can show what is already saved. */
    fun closeDays(token: String): List<com.tagaddod.fleet.ui.ClosingRow> {
        val res = call("get_state", JSONObject(), token, 30000)
        if (!res.optBoolean("ok", false)) {
            throw ApiException(res.optString("error", "تعذر تحميل التقفيلات."))
        }
        val rows = mutableListOf<com.tagaddod.fleet.ui.ClosingRow>()
        val array = res.getJSONObject("data").optJSONArray("closeDays") ?: return rows
        for (i in 0 until array.length()) {
            val row = array.optJSONObject(i) ?: continue
            rows.add(
                com.tagaddod.fleet.ui.ClosingRow(
                    client = row.optString("client", ""),
                    received = row.optString("receivedQty", "0").toDoubleOrNull() ?: 0.0,
                    order = row.optString("orderQty", "0").toDoubleOrNull() ?: 0.0,
                    vehicle = row.optString("vehicle", ""),
                    date = row.optString("date", "")
                )
            )
        }
        return rows
    }

    /** Client names for the analysis picker, from the same pull the home screen does. */
    fun clients(token: String): List<String> {
        val res = call("get_state", JSONObject(), token, 30000)
        if (!res.optBoolean("ok", false)) {
            throw ApiException(res.optString("error", "تعذر تحميل قائمة العملاء."))
        }
        val data = res.getJSONObject("data")
        val locationClients = mutableListOf<String>()
        val locationPlaces = mutableListOf<String>()
        val locations = data.optJSONArray("clientLocations")
        if (locations != null) {
            for (i in 0 until locations.length()) {
                val row = locations.optJSONObject(i) ?: continue
                locationClients.add(row.optString("clientName", ""))
                locationPlaces.add(row.optString("place", ""))
            }
        }
        val savedPlaces = strings(data.optJSONArray("savedPlaces"))
        val savedClients = strings(data.optJSONArray("savedClients"))
        val tripPlaces = mutableListOf<String>()
        val trips = data.optJSONArray("trips")
        if (trips != null) {
            for (i in 0 until trips.length()) {
                val row = trips.optJSONObject(i) ?: continue
                tripPlaces.add(row.optString("place", ""))
            }
        }
        return analysisClients(
            locationClients = locationClients + savedClients,
            savedPlaces = savedPlaces,
            locationPlaces = locationPlaces,
            tripPlaces = tripPlaces
        )
    }

    private fun strings(array: org.json.JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until array.length()) out.add(array.optString(i, ""))
        return out
    }

    /** The supervisor sees this row; the phone keeps the draft until this succeeds. */
    fun saveAnalysis(token: String, payload: JSONObject): Boolean {
        val res = call("save_analysis", payload, token, 30000)
        if (!res.optBoolean("ok", false)) {
            throw ApiException(res.optString("error", "تعذر حفظ التحليل."))
        }
        return true
    }

    /** One row per open, exactly like the web app, so the supervisor's log stays true. */
    fun logOpen(token: String, location: Location?) {
        val payload = JSONObject().put("openId", "and_" + System.currentTimeMillis())
        locationJson(location)?.let { payload.put("location", it) }
        call("log_open", payload, token)
    }

    private fun call(action: String, payload: JSONObject, token: String?, timeoutMs: Int = 22000): JSONObject {
        val requestId = "req_" + System.currentTimeMillis() + "_" + (1000..9999).random()
        val body = JSONObject()
            .put("requestId", requestId)
            .put("action", action)
            .put("payload", payload)
        if (token != null) body.put("sessionToken", token)
        post(body.toString(), timeoutMs)

        var lastError: Exception? = null
        for (attempt in 0 until 26) {
            Thread.sleep(if (attempt < 8) 450L else if (attempt < 18) 850L else 1200L)
            try {
                val text = get(mapOf("action" to "result", "requestId" to requestId), 10000)
                val obj = JSONObject(text)
                if (obj.optBoolean("pending", false)) continue
                return obj
            } catch (err: Exception) {
                lastError = err
            }
        }
        throw lastError ?: ApiException("السيرفر ما أكدش الطلب. جرّب تاني.")
    }

    private fun post(body: String, timeoutMs: Int) {
        val conn = URL(BASE).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 15000
            conn.readTimeout = timeoutMs
            // Apps Script answers with a redirect; the work is already done by then.
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Content-Type", "text/plain;charset=utf-8")
            conn.outputStream.use { out -> out.write(body.toByteArray(Charsets.UTF_8)) }
            conn.responseCode
        } finally {
            conn.disconnect()
        }
    }

    private fun get(params: Map<String, String>, timeoutMs: Int): String {
        val query = params.entries.joinToString("&") { (key, value) ->
            URLEncoder.encode(key, "UTF-8") + "=" + URLEncoder.encode(value, "UTF-8")
        }
        val conn = URL("$BASE?$query").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 15000
            conn.readTimeout = timeoutMs
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("Accept", "application/json")
            val reader: BufferedReader = conn.inputStream.bufferedReader(Charsets.UTF_8)
            return reader.use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
