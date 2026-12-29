package com.tagaddod.fleet.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** One prepared vehicle movement, exactly the fields the WhatsApp message is built from. */
data class DispatchRecord(
    val id: String = UUID.randomUUID().toString(),
    val vehicleType: String = "فنطاس",
    val plate: String = "",
    val routeFrom: String = "",
    val routeTo: String = "",
    val driverName: String = "",
    val driverPhone: String = "",
    val repName: String = "",
    val repPhone: String = "",
    val message: String = "",
    val createdAt: String = ""
) {
    val hasData: Boolean
        get() = plate.isNotBlank() || driverName.isNotBlank() || routeFrom.isNotBlank() || routeTo.isNotBlank()

    /** `type|plate|from|to|driver|driverPhone|hasRep|repName|repPhone`, text normalised
     *  the way the web app does it before comparing, so a stray double space or a
     *  different case does not make the same movement look new. */
    fun fingerprint(): String = listOf(
        norm(vehicleType), norm(plate), norm(routeFrom), norm(routeTo), norm(driverName),
        normalizePhone(driverPhone), norm(repName).isNotBlank().toString(), norm(repName),
        normalizePhone(repPhone)
    ).joinToString("|")

    private fun norm(value: String): String = value.trim().replace(Regex("\\s+"), " ").lowercase()

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("vehicleType", vehicleType)
        .put("plate", plate)
        .put("routeFrom", routeFrom)
        .put("routeTo", routeTo)
        .put("driverName", driverName)
        .put("driverPhone", driverPhone)
        .put("repName", repName)
        .put("repPhone", repPhone)
        .put("message", message)
        .put("createdAt", createdAt)

    companion object {
        fun from(o: JSONObject): DispatchRecord = DispatchRecord(
            id = o.optString("id", UUID.randomUUID().toString()),
            vehicleType = o.optString("vehicleType", "فنطاس"),
            plate = o.optString("plate", ""),
            routeFrom = o.optString("routeFrom", ""),
            routeTo = o.optString("routeTo", ""),
            driverName = o.optString("driverName", ""),
            driverPhone = o.optString("driverPhone", ""),
            repName = o.optString("repName", ""),
            repPhone = o.optString("repPhone", ""),
            message = o.optString("message", ""),
            createdAt = o.optString("createdAt", "")
        )
    }
}

/**
 * The dispatch screen's local books: the two blocks on screen, the history, the saved vehicles,
 * the drivers and the reps. Keys are the published ones.
 */
class DispatchBook(context: Context) {

    data class Vehicle(val plate: String, val driver: String, val phone: String)

    private val prefs = context.applicationContext.getSharedPreferences("tagaddod_store", Context.MODE_PRIVATE)

    fun blocks(): MutableList<DispatchRecord> {
        val raw = prefs.getString(KEY_BLOCKS, null)
        val list = mutableListOf<DispatchRecord>()
        if (raw != null) {
            runCatching {
                val array = JSONArray(raw)
                for (i in 0 until array.length()) array.optJSONObject(i)?.let { list.add(DispatchRecord.from(it)) }
            }
        }
        while (list.size < 2) list.add(DispatchRecord())
        return list
    }

    fun saveBlocks(list: List<DispatchRecord>) {
        prefs.edit().putString(KEY_BLOCKS, JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()).apply()
    }

    fun resetBlocks(): MutableList<DispatchRecord> {
        val fresh = mutableListOf(DispatchRecord(), DispatchRecord())
        saveBlocks(fresh)
        return fresh
    }

    fun history(): MutableList<DispatchRecord> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return mutableListOf()
        val list = mutableListOf<DispatchRecord>()
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) array.optJSONObject(i)?.let { list.add(DispatchRecord.from(it)) }
        }
        return list
    }

    fun saveHistory(list: List<DispatchRecord>) {
        prefs.edit().putString(KEY_HISTORY, JSONArray().apply { list.take(500).forEach { put(it.toJson()) } }.toString()).apply()
    }

    fun vehicles(): MutableList<Vehicle> {
        val raw = prefs.getString(KEY_VEHICLES, null) ?: return mutableListOf()
        val list = mutableListOf<Vehicle>()
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val row = array.optJSONObject(i) ?: continue
                list.add(Vehicle(row.optString("plate"), row.optString("driver"), row.optString("phone")))
            }
        }
        return list
    }

    fun saveVehicles(list: List<Vehicle>) {
        prefs.edit().putString(
            KEY_VEHICLES,
            JSONArray().apply {
                list.forEach { v ->
                    put(JSONObject().put("plate", v.plate).put("driver", v.driver).put("phone", v.phone))
                }
            }.toString()
        ).apply()
    }

    fun vehicleFor(plate: String): Vehicle? =
        vehicles().firstOrNull { normalizePhone(it.plate) == normalizePhone(plate) || it.plate == plate }

    fun repFor(name: String): Vehicle? {
        val raw = prefs.getString(KEY_REPS, null) ?: return null
        return runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val row = array.optJSONObject(i) ?: continue
                if (row.optString("name").contains(name) && name.isNotBlank()) {
                    return Vehicle("", row.optString("name"), row.optString("phone"))
                }
            }
            null
        }.getOrNull()
    }

    /** Remember the plate with its driver so the next movement fills itself. */
    fun rememberVehicle(record: DispatchRecord) {
        if (record.plate.isBlank() || record.driverName.isBlank()) return
        val list = vehicles().filter { it.plate != record.plate }.toMutableList()
        list.add(Vehicle(record.plate.trim(), record.driverName.trim(), record.driverPhone.trim()))
        saveVehicles(list)
        if (record.repName.isNotBlank() && record.repPhone.isNotBlank()) {
            val reps = mutableListOf<Pair<String, String>>()
            val raw = prefs.getString(KEY_REPS, null)
            if (raw != null) {
                runCatching {
                    val array = JSONArray(raw)
                    for (i in 0 until array.length()) {
                        val row = array.optJSONObject(i) ?: continue
                        reps.add(row.optString("name") to row.optString("phone"))
                    }
                }
            }
            if (reps.none { it.first == record.repName }) reps.add(record.repName.trim() to record.repPhone.trim())
            prefs.edit().putString(
                KEY_REPS,
                JSONArray().apply {
                    reps.forEach { put(JSONObject().put("name", it.first).put("phone", it.second)) }
                }.toString()
            ).apply()
        }
    }

    fun vehicleTypes(): MutableList<String> {
        val raw = prefs.getString(KEY_TYPES, null) ?: return mutableListOf("فنطاس", "دبابة", "جامبو", "نقل")
        val list = mutableListOf<String>()
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val value = array.optString(i)
                if (value.isNotBlank()) list.add(value)
            }
        }
        listOf("فنطاس", "دبابة", "جامبو", "نقل").forEach { base -> if (list.none { it == base }) list.add(base) }
        return list
    }

    companion object {
        private const val KEY_BLOCKS = "tagaddod_dispatch_blocks_v1"
        private const val KEY_HISTORY = "tagaddod_dispatch_history_v1"
        private const val KEY_VEHICLES = "tagaddod_dispatch_vehicles_v1"
        private const val KEY_REPS = "tagaddod_dispatch_reps_v1"
        private const val KEY_TYPES = "tagaddod_dispatch_vehicle_types_v1"
    }
}
