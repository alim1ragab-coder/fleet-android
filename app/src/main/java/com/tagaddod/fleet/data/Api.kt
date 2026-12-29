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
                    date = row.optString("date", ""),
                    repName = row.optString("repName", "")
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

    internal fun call(action: String, payload: JSONObject, token: String?, timeoutMs: Int = 22000): JSONObject {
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
    // ---- trips (بدل السفر) ----

    data class TripLookups(
        val reps: List<Pair<String, String>>,
        val clients: List<String>,
        val places: List<String>,
        val allowance: Double
    )

    /** One pull for the form: reps for the admin picker, client and place suggestions, allowance. */
    fun tripLookups(token: String): TripLookups {
        val res = call("get_state", JSONObject(), token, 30000)
        if (!res.optBoolean("ok", false)) throw ApiException(res.optString("error", "تعذر تحميل البيانات."))
        val data = res.optJSONObject("data") ?: JSONObject()
        val reps = mutableListOf<Pair<String, String>>()
        data.optJSONArray("accounts")?.let { a ->
            for (i in 0 until a.length()) {
                val row = a.optJSONObject(i) ?: continue
                if (row.optString("role") != "admin") {
                    reps.add(row.optString("name", "") to normalizePhone(row.optString("phone", "")))
                }
            }
        }
        val clients = mutableListOf<String>()
        data.optJSONArray("clientLocations")?.let { a ->
            for (i in 0 until a.length()) {
                val name = a.optJSONObject(i)?.optString("clientName", "") ?: ""
                if (name.isNotBlank()) clients.add(name)
            }
        }
        data.optJSONArray("savedClients")?.let { a ->
            for (i in 0 until a.length()) {
                val name = a.optString(i, "")
                if (name.isNotBlank() && clients.none { it == name }) clients.add(name)
            }
        }
        val places = mutableListOf<String>()
        data.optJSONArray("clientLocations")?.let { a ->
            for (i in 0 until a.length()) {
                val place = a.optJSONObject(i)?.optString("place", "") ?: ""
                if (place.isNotBlank() && places.none { it == place }) places.add(place)
            }
        }
        data.optJSONArray("savedPlaces")?.let { a ->
            for (i in 0 until a.length()) {
                val place = a.optString(i, "")
                if (place.isNotBlank() && places.none { it == place }) places.add(place)
            }
        }
        val allowance = data.optJSONObject("settings")?.optDouble("defaultAllowance", 0.0) ?: 0.0
        return TripLookups(reps, clients.distinct(), places.distinct(), allowance)
    }

    /** One trip per rep per day, checked before the write. */
    fun tripExists(token: String, repPhone: String, date: String): Boolean {
        val res = call("get_state", JSONObject(), token, 30000)
        if (!res.optBoolean("ok", false)) return false
        val trips = res.optJSONObject("data")?.optJSONArray("trips") ?: return false
        val phone = normalizePhone(repPhone)
        for (i in 0 until trips.length()) {
            val row = trips.optJSONObject(i) ?: continue
            if (row.optString("date") == date && normalizePhone(row.optString("ownerPhone", row.optString("repPhone", ""))) == phone) {
                return true
            }
        }
        return false
    }

    fun addTrip(token: String, date: String, place: String, client: String, repPhone: String) {
        val payload = JSONObject()
            .put("date", date)
            .put("place", place)
            .put("client", client)
            .put("repPhone", normalizePhone(repPhone))
        val res = call("add_trip", payload, token, 30000)
        if (!res.optBoolean("ok", false)) {
            throw ApiException(res.optString("error", "تعذر تسجيل الرحلة."))
        }
    }

    // ---- extra days (يوم عمل إضافي) ----

    fun extraDayExists(token: String, repPhone: String, date: String): Boolean {
        val res = call("get_state", JSONObject(), token, 30000)
        if (!res.optBoolean("ok", false)) return false
        val rows = res.optJSONObject("data")?.optJSONArray("extraDays") ?: return false
        val phone = normalizePhone(repPhone)
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            if (row.optString("date") == date && normalizePhone(row.optString("ownerPhone", "")) == phone) return true
        }
        return false
    }

    fun addExtraDay(token: String, date: String, reason: String, repPhone: String, proofDataUrl: String?) {
        val payload = JSONObject()
            .put("date", date)
            .put("reason", reason)
            .put("repPhone", normalizePhone(repPhone))
        // The deployed script reads proofData / proofName / proofType (saveProofImage_),
        // the same three keys the web app sends. Anything else is silently ignored and the
        // extra day lands with no proof at all.
        if (!proofDataUrl.isNullOrBlank()) {
            payload.put("proofData", proofDataUrl)
            payload.put("proofName", "extra-proof.jpg")
            payload.put("proofType", "image/jpeg")
        }
        val res = call("add_extra_day", payload, token, 40000)
        if (!res.optBoolean("ok", false)) {
            throw ApiException(res.optString("error", "تعذر تسجيل اليوم الإضافي."))
        }
    }

    // ---- client locations ----

    data class PlaceRow(
        val id: String,
        val clientName: String,
        val place: String,
        val mapsUrl: String,
        val notes: String,
        val lat: Double?,
        val lng: Double?
    )

    fun places(token: String): List<PlaceRow> {
        val res = call("get_state", JSONObject(), token, 30000)
        if (!res.optBoolean("ok", false)) throw ApiException(res.optString("error", "تعذر تحميل المواقع."))
        val out = mutableListOf<PlaceRow>()
        val rows = res.optJSONObject("data")?.optJSONArray("clientLocations") ?: return out
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            out.add(
                PlaceRow(
                    id = row.optString("id"),
                    clientName = row.optString("clientName"),
                    place = row.optString("place"),
                    mapsUrl = row.optString("mapsUrl"),
                    notes = row.optString("notes"),
                    lat = if (row.has("lat") && !row.isNull("lat")) row.optDouble("lat") else null,
                    lng = if (row.has("lng") && !row.isNull("lng")) row.optDouble("lng") else null
                )
            )
        }
        return out
    }

    fun addLocation(
        token: String,
        clientName: String,
        place: String,
        mapsUrl: String,
        lat: Double?,
        lng: Double?,
        notes: String,
        createdByPhone: String,
        createdByName: String
    ) {
        val payload = JSONObject()
            .put("clientName", clientName)
            .put("place", place)
            .put("mapsUrl", mapsUrl)
            .put("notes", notes)
            .put("createdByPhone", normalizePhone(createdByPhone))
            .put("createdByName", createdByName)
        if (lat != null && lng != null) payload.put("lat", lat).put("lng", lng)
        val res = call("add_location", payload, token, 30000)
        if (!res.optBoolean("ok", false)) throw ApiException(res.optString("error", "تعذر حفظ الموقع."))
    }

    fun deleteLocation(token: String, id: String) {
        val res = call("delete_location", JSONObject().put("id", id), token, 30000)
        if (!res.optBoolean("ok", false)) throw ApiException(res.optString("error", "تعذر حذف الموقع."))
    }

    fun addDispatch(token: String, record: DispatchRecord) {
        val payload = JSONObject()
            .put("vehicleType", record.vehicleType)
            .put("vehicleNumber", record.plate)
            .put("routeFrom", record.routeFrom)
            .put("routeTo", record.routeTo)
            .put("driverName", record.driverName)
            .put("driverPhone", normalizePhone(record.driverPhone))
            .put("hasRep", record.repName.isNotBlank())
            .put("repName", record.repName)
            .put("repPhone", normalizePhone(record.repPhone))
            .put("message", record.message)
        runCatching { call("add_dispatch", payload, token, 30000) }
    }

    // ---- records (السجلات) ----

    data class TripRow(
        val id: String,
        val repName: String,
        val date: String,
        val place: String,
        val client: String,
        val allowance: Double
    )

    data class ExtraRow(
        val id: String,
        val repName: String,
        val date: String,
        val reason: String,
        val status: String,
        val proofUrl: String
    )

    data class CloseRow(
        val date: String,
        val client: String,
        val vehicle: String,
        val order: Double,
        val received: Double,
        val repName: String
    )

    data class RecordsSnapshot(
        val trips: List<TripRow> = emptyList(),
        val extras: List<ExtraRow> = emptyList(),
        val closings: List<CloseRow> = emptyList()
    )

    fun records(token: String): RecordsSnapshot {
        val res = call("get_state", JSONObject(), token, 30000)
        if (!res.optBoolean("ok", false)) throw ApiException(res.optString("error", "تعذر تحميل السجلات."))
        val data = res.optJSONObject("data") ?: JSONObject()
        val trips = mutableListOf<TripRow>()
        data.optJSONArray("trips")?.let { a ->
            for (i in 0 until a.length()) {
                val row = a.optJSONObject(i) ?: continue
                trips.add(
                    TripRow(
                        id = row.optString("id"),
                        repName = row.optString("repName"),
                        date = row.optString("date"),
                        place = row.optString("place"),
                        client = row.optString("client"),
                        allowance = row.optDouble("allowance", 0.0)
                    )
                )
            }
        }
        val extras = mutableListOf<ExtraRow>()
        data.optJSONArray("extraDays")?.let { a ->
            for (i in 0 until a.length()) {
                val row = a.optJSONObject(i) ?: continue
                extras.add(
                    ExtraRow(
                        id = row.optString("id"),
                        repName = row.optString("repName"),
                        date = row.optString("date"),
                        reason = row.optString("reason"),
                        status = row.optString("status", "pending"),
                        proofUrl = row.optString("proofUrl")
                    )
                )
            }
        }
        val closings = mutableListOf<CloseRow>()
        data.optJSONArray("closeDays")?.let { a ->
            for (i in 0 until a.length()) {
                val row = a.optJSONObject(i) ?: continue
                closings.add(
                    CloseRow(
                        date = row.optString("date"),
                        client = row.optString("client"),
                        vehicle = row.optString("vehicle"),
                        order = row.optString("orderQty", "0").toDoubleOrNull() ?: 0.0,
                        received = row.optString("receivedQty", "0").toDoubleOrNull() ?: 0.0,
                        repName = row.optString("repName")
                    )
                )
            }
        }
        return RecordsSnapshot(trips, extras, closings)
    }

    fun deleteTrip(token: String, id: String) {
        val res = call("delete_trip", JSONObject().put("id", id), token, 30000)
        if (!res.optBoolean("ok", false)) throw ApiException(res.optString("error", "تعذر حذف الرحلة."))
    }

    fun reviewExtra(token: String, id: String, status: String) {
        val payload = JSONObject()
            .put("type", "extra")
            .put("status", status)
            .put("ids", org.json.JSONArray().put(id))
        val res = call("review_records", payload, token, 30000)
        if (!res.optBoolean("ok", false)) throw ApiException(res.optString("error", "تعذر تنفيذ المراجعة."))
    }

    fun addSettlement(
        token: String,
        date: String,
        receivedToday: Double,
        priorBalance: Double,
        totalCash: Double,
        expenses: org.json.JSONArray,
        spent: Double,
        remaining: Double
    ) {
        val payload = JSONObject()
            .put("date", date)
            .put("receivedToday", receivedToday)
            .put("priorBalance", priorBalance)
            .put("totalCash", totalCash)
            .put("expenses", expenses)
            .put("spent", spent)
            .put("remaining", remaining)
            .put("isCustody", true)
        val res = call("add_settlement", payload, token, 30000)
        if (!res.optBoolean("ok", false)) throw ApiException(res.optString("error", "تعذر حفظ التسوية."))
    }

    /** One row of the Analyses sheet, the shape the supervisor's analytics screen reads. */
    data class AnalysisRow(
        val id: String,
        val repName: String,
        val ownerPhone: String,
        val date: String,
        val clientName: String,
        val vehicleType: String,
        val waterPct: Double,
        val sedimentPct: Double,
        val acidPct: Double,
        val deductionPerTon: Double,
        val sharedAt: String
    ) {
        val shared: Boolean get() = sharedAt.isNotBlank() && sharedAt != "null"
    }

    /**
     * Every analysis in a period, shared or not, from `list_analyses`. The rows come under
     * `data.analyses`; older server builds answer with `analyses`, `rows` or a bare array, so all
     * of those are read rather than failing the screen.
     */
    fun listAnalyses(token: String, from: String, to: String): List<AnalysisRow> {
        val payload = JSONObject().put("from", from).put("to", to)
        val res = call("list_analyses", payload, token, 30000)
        if (!res.optBoolean("ok", false)) {
            throw ApiException(res.optString("error", "تعذر تحميل التحليلات."))
        }
        val data = res.optJSONObject("data")
        val array = data?.optJSONArray("analyses")
            ?: res.optJSONArray("analyses")
            ?: data?.optJSONArray("rows")
            ?: res.optJSONArray("rows")
            ?: res.optJSONArray("data")
            ?: org.json.JSONArray()
        val out = ArrayList<AnalysisRow>(array.length())
        for (i in 0 until array.length()) {
            val row = array.optJSONObject(i) ?: continue
            out.add(
                AnalysisRow(
                    id = text(row, "id"),
                    repName = text(row, "repName").ifBlank { text(row, "rep") },
                    ownerPhone = text(row, "ownerPhone"),
                    date = text(row, "date"),
                    clientName = text(row, "clientName").ifBlank { text(row, "client") },
                    vehicleType = text(row, "vehicleType").ifBlank { text(row, "vehicle") },
                    waterPct = number(row, "waterPct"),
                    sedimentPct = number(row, "sedimentPct"),
                    acidPct = number(row, "acidPct"),
                    deductionPerTon = number(row, "deductionPerTon"),
                    sharedAt = text(row, "sharedAt")
                )
            )
        }
        return out
    }

    private fun text(row: JSONObject, key: String): String {
        val raw = row.optString(key, "")
        return if (raw == "null") "" else raw.trim()
    }

    private fun number(row: JSONObject, key: String): Double {
        val raw = text(row, key)
        return raw.toDoubleOrNull() ?: row.optDouble(key, 0.0)
    }

    /** The two sources of تفاصيل خروج المناديب: تحرك السيارات and تقفيل اليوم, in one pull. */
    data class ExitSources(
        val dispatches: List<DispatchRecord>,
        val closings: List<Closing>
    )

    fun exitSources(token: String): ExitSources {
        val res = call("get_state", JSONObject(), token, 30000)
        if (!res.optBoolean("ok", false)) {
            throw ApiException(res.optString("error", "تعذر تحميل حركات المناديب."))
        }
        val data = res.optJSONObject("data") ?: JSONObject()
        val dispatches = mutableListOf<DispatchRecord>()
        val array = data.optJSONArray("dispatches")
        if (array != null) {
            for (i in 0 until array.length()) {
                val row = array.optJSONObject(i) ?: continue
                dispatches.add(
                    DispatchRecord(
                        id = row.optString("id", "d_" + i),
                        vehicleType = row.optString("vehicleType", ""),
                        plate = row.optString("vehicleNumber", row.optString("plate", "")),
                        routeFrom = row.optString("routeFrom", ""),
                        routeTo = row.optString("routeTo", ""),
                        driverName = row.optString("driverName", ""),
                        driverPhone = row.optString("driverPhone", ""),
                        repName = row.optString("repName", ""),
                        repPhone = row.optString("repPhone", ""),
                        message = row.optString("message", ""),
                        createdAt = row.optString("createdAt", "")
                    )
                )
            }
        }
        return ExitSources(dispatches, ExitTable.closingRows(data.optJSONArray("closeDays")))
    }

    /**
     * Writes one row of «حركات المناديب» through `save_rep_movement`. The id is the dedupe key:
     * saving the same row again updates it in place instead of adding a second one.
     */
    fun saveRepMovement(token: String, row: RepMovementRow): Boolean {
        val payload = JSONObject().put("row", row.toJson())
        val res = call("save_rep_movement", payload, token, 30000)
        if (!res.optBoolean("ok", false)) {
            throw ApiException(res.optString("error", "تعذر رفع حركة المندوب."))
        }
        return true
    }

    /** One account as إدارة النظام lists it. */
    data class AccountRow(
        val name: String,
        val phone: String,
        val role: String,
        val lastSeenAt: String,
        val hasPin: Boolean
    )

    /** One row of the opens log: who, when, and how accurate the fix was. */
    data class OpenRow(
        val name: String,
        val phone: String,
        val at: String,
        val accuracy: Double
    )

    data class AdminData(
        val accounts: List<AccountRow>,
        val defaultAllowance: Double,
        val opens: List<OpenRow>,
        val syncLine: String
    )

    /** Everything إدارة النظام shows, in one pull plus the opens log. */
    fun adminData(token: String): AdminData {
        val res = call("get_state", JSONObject(), token, 30000)
        if (!res.optBoolean("ok", false)) {
            throw ApiException(res.optString("error", "تعذر تحميل إدارة النظام."))
        }
        val data = res.optJSONObject("data") ?: JSONObject()
        val accounts = mutableListOf<AccountRow>()
        data.optJSONArray("accounts")?.let { array ->
            for (i in 0 until array.length()) {
                val row = array.optJSONObject(i) ?: continue
                val pin = row.optString("pinHash", row.optString("pin", ""))
                accounts.add(
                    AccountRow(
                        name = row.optString("name", ""),
                        phone = row.optString("phone", ""),
                        role = row.optString("role", ""),
                        lastSeenAt = row.optString("lastSeenAt", ""),
                        hasPin = pin.isNotBlank() && pin != "null"
                    )
                )
            }
        }
        val settings = data.optJSONObject("settings") ?: JSONObject()
        val allowance = settings.optString("defaultAllowance", "0").toDoubleOrNull()
            ?: settings.optDouble("defaultAllowance", 0.0)

        val opens = mutableListOf<OpenRow>()
        try {
            val res2 = call("list_app_opens", JSONObject().put("hours", 48), token, 30000)
            val payload = res2.optJSONObject("data") ?: res2
            val array = res2.optJSONArray("opens") ?: payload.optJSONArray("opens") ?: payload.optJSONArray("rows")
            if (array != null) {
                for (i in 0 until array.length()) {
                    val row = array.optJSONObject(i) ?: continue
                    opens.add(
                        OpenRow(
                            name = row.optString("name", ""),
                            phone = row.optString("phone", ""),
                            at = row.optString("at", row.optString("openedAt", "")),
                            accuracy = row.optString("accuracy", "0").toDoubleOrNull()
                                ?: row.optDouble("accuracy", 0.0)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // The log is the one section that can be missing without stopping the screen.
        }
        val count = data.optInt("tripCount", 0)
        return AdminData(accounts, allowance, opens, "$count رحلة على السيرفر")
    }

    /** بدل السفر الافتراضي, written to Settings.defaultAllowance. */
    fun setAllowance(token: String, value: Double): Boolean {
        val res = call("set_allowance", JSONObject().put("allowance", value), token, 30000)
        if (!res.optBoolean("ok", false)) {
            throw ApiException(res.optString("error", "تعذر حفظ البدل."))
        }
        return true
    }

    fun addAccount(token: String, name: String, phone: String, role: String): Boolean {
        // The script only knows two roles, and anything else quietly becomes a rep.
        val scriptRole = if (role == "مشرف" || role == "admin") "admin" else "rep"
        val payload = JSONObject().put("name", name).put("phone", phone).put("role", scriptRole)
        val res = call("add_account", payload, token, 30000)
        if (!res.optBoolean("ok", false)) {
            throw ApiException(res.optString("error", "تعذر إضافة الحساب."))
        }
        return true
    }

    /** Wipes the password and revokes the sessions; the person registers again from the web. */
    fun resetPassword(token: String, phone: String): Boolean {
        val payload = JSONObject().put("phone", phone)
        val res = call("reset_password", payload, token, 30000)
        if (!res.optBoolean("ok", false)) {
            throw ApiException(res.optString("error", "تعذر تصفير الرقم السري."))
        }
        return true
    }

    fun deleteAccount(token: String, phone: String): Boolean {
        val payload = JSONObject().put("phone", phone)
        val res = call("delete_account", payload, token, 30000)
        if (!res.optBoolean("ok", false)) {
            throw ApiException(res.optString("error", "تعذر حذف الحساب."))
        }
        return true
    }

}
