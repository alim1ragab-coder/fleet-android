package com.tagaddod.fleet.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * One closing row from تقفيل اليوم, the second half of the rep-exit table's data.
 * Kept here so the table builder does not reach into the UI package.
 */
data class Closing(
    val date: String,
    val repName: String,
    val client: String,
    val vehicle: String,
    val ordered: Double,
    val received: Double
)

/**
 * A row of تفاصيل خروج المناديب. Eight columns, in the order he asked for:
 * اسم المندوب، العربية، العميل، الوجهة، اتحرك الساعة كام، رجع الساعة كام، الكمية المستلمة، وتم.
 *
 * The row is a working line on screen only: nothing here is ever written back to Google Sheets.
 */
data class ExitRow(
    val key: String,
    val repName: String,
    val vehicle: String,
    val destination: String,
    val departTime: String,
    val returnTime: String,
    val client: String,
    val orderedQty: String,
    val receivedQty: String,
    val done: Boolean,
    val warning: String
)

/** What he typed or said for one row: the return time, the tick, and any manual fix of the match. */
data class ExitNote(
    val returnTime: String = "",
    val done: Boolean = false,
    val client: String = "",
    val orderedQty: String = "",
    val qty: String = ""
) {
    val isEmpty: Boolean
        get() = returnTime.isBlank() && !done && client.isBlank() && qty.isBlank() && orderedQty.isBlank()

    fun toJson(): JSONObject = JSONObject()
        .put("returnTime", returnTime)
        .put("done", done)
        .put("client", client)
        .put("orderedQty", orderedQty)
        .put("qty", qty)

    companion object {
        fun from(o: JSONObject): ExitNote = ExitNote(
            returnTime = o.optString("returnTime", ""),
            done = o.optBoolean("done", false),
            client = o.optString("client", ""),
            orderedQty = o.optString("orderedQty", ""),
            qty = o.optString("qty", "")
        )
    }
}

/** The only thing this screen stores, on the key `tagaddod_rep_exit_notes_v1`. */
object ExitNoteStore {

    private const val KEY = "tagaddod_rep_exit_notes_v1"

    fun load(context: Context): MutableMap<String, ExitNote> {
        val out = mutableMapOf<String, ExitNote>()
        val raw = prefs(context).getString(KEY, null) ?: return out
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                obj.optJSONObject(key)?.let { out[key] = ExitNote.from(it) }
            }
        }
        return out
    }

    fun save(context: Context, notes: Map<String, ExitNote>) {
        val obj = JSONObject()
        notes.forEach { (key, note) -> if (!note.isEmpty) obj.put(key, note.toJson()) }
        prefs(context).edit().putString(KEY, obj.toString()).apply()
    }

    fun put(context: Context, key: String, note: ExitNote) {
        val notes = load(context)
        notes[key] = note
        save(context, notes)
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("tagaddod_store", Context.MODE_PRIVATE)
}

/**
 * Builds the table for one day from its two sources.
 *
 * تحرك السيارات gives the rep, the vehicle, the destination and the departure time; تقفيل اليوم
 * gives the client and the received quantity. One row per vehicle, so a dispatch that moved two
 * vehicles is two rows. Every dispatch is its own row even when the rep and the client repeat.
 *
 * The match is left empty with a warning when it is not certain: a wrong quantity next to a rep's
 * name is worse than an empty cell he fills himself.
 */
object ExitTable {

    fun build(
        day: String,
        dispatches: List<DispatchRecord>,
        movements: List<Movement>,
        closings: List<Closing>,
        notes: Map<String, ExitNote>
    ): List<ExitRow> {
        // The day is the closing's own date, so a movement belongs to the day تقفيل اليوم recorded.
        val dayClosings = closings.filter { it.date == day }

        // «مطاعم» never appears here: any movement whose destination mentions it is dropped whole,
        // after Arabic normalisation, so a different spelling of the word still matches.
        val restaurantDispatches = dispatches.filter { isRestaurant(it.routeTo) }
        val usableDispatches = dispatches.filterNot { isRestaurant(it.routeTo) }
        val restaurantReps = restaurantDispatches.map { normalizeArabic(it.repName) }.toSet()
        val rows = mutableListOf<ExitRow>()
        val matchedDispatches = mutableSetOf<String>()
        val usedMovements = mutableSetOf<String>()

        dayClosings.forEachIndexed { index, closing ->
            val dispatch = usableDispatches.firstOrNull {
                sameRep(it.repName, closing.repName) && vehicleMatches(it.plate, closing.vehicle)
            }
            // A closing that only ever matched a مطاعم movement is that movement: it is not shown.
            if (dispatch == null && normalizeArabic(closing.repName) in restaurantReps) return@forEachIndexed
            dispatch?.let { matchedDispatches.add(it.id) }
            val movement = movements.firstOrNull {
                it.day == day && it.returnTime.isNotBlank() && !isRestaurant(it.rawText) && !isRestaurant(it.client) &&
                    sameRep(it.repName, closing.repName) && vehicleMatches(it.vehicles.joinToString(" "), closing.vehicle)
            }
            movement?.let { usedMovements.add(it.id) }

            val key = "$day|cl|$index|${closing.client}"
            val note = notes[key] ?: ExitNote()
            rows.add(
                ExitRow(
                    key = key,
                    repName = closing.repName,
                    vehicle = listOf(dispatch?.vehicleType ?: "", closing.vehicle.ifBlank { dispatch?.plate ?: "" })
                        .filter { it.isNotBlank() }.joinToString(" "),
                    destination = dispatch?.routeTo ?: "",
                    departTime = dispatch?.let { clockOf(it.createdAt) } ?: "",
                    returnTime = note.returnTime.ifBlank { movement?.returnTime ?: "" },
                    client = note.client.ifBlank { closing.client },
                    orderedQty = note.orderedQty.ifBlank { if (closing.ordered > 0) fmt(closing.ordered) else "" },
                    receivedQty = note.qty.ifBlank { if (closing.received > 0) fmt(closing.received) else "" },
                    done = note.done,
                    warning = if (dispatch == null) "مفيش تحرك مطابق" else ""
                )
            )
        }

        // A dispatch with no closing that day still belongs in the table: the vehicle did move.
        usableDispatches.filter { it.id !in matchedDispatches }.forEach { dispatch ->
            val key = "$day|dp|${dispatch.id}|${dispatch.plate}"
            val note = notes[key] ?: ExitNote()
            val movement = movements.firstOrNull {
                it.day == day && it.returnTime.isNotBlank() && !isRestaurant(it.rawText) && !isRestaurant(it.client) &&
                    sameRep(it.repName, dispatch.repName) && vehicleMatches(it.vehicles.joinToString(" "), dispatch.plate)
            }
            movement?.let { usedMovements.add(it.id) }
            rows.add(
                ExitRow(
                    key = key,
                    repName = dispatch.repName,
                    vehicle = listOf(dispatch.vehicleType, dispatch.plate).filter { it.isNotBlank() }.joinToString(" "),
                    destination = dispatch.routeTo,
                    departTime = clockOf(dispatch.createdAt),
                    returnTime = note.returnTime.ifBlank { movement?.returnTime ?: "" },
                    client = note.client,
                    orderedQty = note.orderedQty,
                    receivedQty = note.qty,
                    done = note.done,
                    warning = "مفيش تقفيل مطابق"
                )
            )
        }

        // A line he entered himself, from dictation or from scratch, for this day.
        movements.filter {
            it.day == day && it.id !in usedMovements && !isRestaurant(it.rawText) && !isRestaurant(it.client)
        }.forEach { movement ->
            val key = "$day|mv|${movement.id}"
            val note = notes[key] ?: ExitNote()
            rows.add(
                ExitRow(
                    key = key,
                    repName = movement.repName,
                    vehicle = movement.vehicles.joinToString(" + "),
                    destination = "",
                    departTime = movement.departTime,
                    returnTime = note.returnTime.ifBlank { movement.returnTime },
                    client = note.client.ifBlank { movement.client },
                    orderedQty = note.orderedQty,
                    receivedQty = note.qty.ifBlank { if (movement.qty > 0) fmt(movement.qty) else "" },
                    done = note.done,
                    warning = if (movement.client.isBlank()) "مفيش تقفيل مطابق" else ""
                )
            )
        }

        return rows
    }

    /** A destination that mentions مطاعم, whatever the spelling, never enters this table. */
    fun isRestaurant(destination: String): Boolean {
        if (destination.isBlank()) return false
        return normalizeArabic(destination).contains(normalizeArabic("مطاعم"))
    }

    private fun vehicleMatches(a: String, b: String): Boolean {
        if (b.isBlank()) return true
        if (a.isBlank()) return false
        return normalizeArabic(a).contains(normalizeArabic(b)) || normalizeArabic(b).contains(normalizeArabic(a))
    }

    private fun sameRep(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        return normalizeArabic(a) == normalizeArabic(b) ||
            normalizeArabic(a).contains(normalizeArabic(b)) ||
            normalizeArabic(b).contains(normalizeArabic(a))
    }

    /** `createdAt` reaches us as an ISO stamp or as the sheet's own text; only the clock is shown. */
    fun clockOf(stamp: String): String {
        if (stamp.isBlank()) return ""
        val time = Regex("(\\d{1,2}):(\\d{2})").find(stamp) ?: return ""
        return String.format(java.util.Locale.US, "%02d:%s", time.groupValues[1].toInt(), time.groupValues[2])
    }

    fun fmt(value: Double): String {
        val rounded = Math.round(value * 100.0) / 100.0
        return if (rounded == Math.floor(rounded)) rounded.toLong().toString() else rounded.toString()
    }

    fun closingRows(array: JSONArray?): List<Closing> {
        if (array == null) return emptyList()
        val out = mutableListOf<Closing>()
        for (i in 0 until array.length()) {
            val row = array.optJSONObject(i) ?: continue
            out.add(
                Closing(
                    date = row.optString("date", ""),
                    repName = row.optString("repName", ""),
                    client = row.optString("client", ""),
                    vehicle = row.optString("vehicle", ""),
                    ordered = row.optString("orderQty", "0").toDoubleOrNull() ?: 0.0,
                    received = row.optString("receivedQty", "0").toDoubleOrNull() ?: 0.0
                )
            )
        }
        return out
    }
}
