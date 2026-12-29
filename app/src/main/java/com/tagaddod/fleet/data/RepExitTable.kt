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
    val client: String,
    val destination: String,
    val departTime: String,
    val returnTime: String,
    val receivedQty: String,
    val done: Boolean,
    val warning: String
)

/** What he typed or said for one row: the return time, the tick, and any manual fix of the match. */
data class ExitNote(
    val returnTime: String = "",
    val done: Boolean = false,
    val client: String = "",
    val qty: String = ""
) {
    val isEmpty: Boolean
        get() = returnTime.isBlank() && !done && client.isBlank() && qty.isBlank()

    fun toJson(): JSONObject = JSONObject()
        .put("returnTime", returnTime)
        .put("done", done)
        .put("client", client)
        .put("qty", qty)

    companion object {
        fun from(o: JSONObject): ExitNote = ExitNote(
            returnTime = o.optString("returnTime", ""),
            done = o.optBoolean("done", false),
            client = o.optString("client", ""),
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
        val dayClosings = closings.filter { it.date == day }
        val rows = mutableListOf<ExitRow>()
        val usedMovementIds = mutableSetOf<String>()

        dispatches.forEach { dispatch ->
            val vehicles = if (dispatch.plate.isNotBlank()) listOf(dispatch.plate) else listOf("")
            vehicles.forEach { plate ->
                val key = "$day|${dispatch.id}|$plate"
                val note = notes[key] ?: ExitNote()
                val vehicleLabel = listOf(dispatch.vehicleType, plate)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                val match = matchClosing(dayClosings, dispatch.repName, plate, dispatch.routeTo)
                rows.add(
                    ExitRow(
                        key = key,
                        repName = dispatch.repName,
                        vehicle = vehicleLabel,
                        client = note.client.ifBlank { match.client },
                        destination = dispatch.routeTo,
                        departTime = clockOf(dispatch.createdAt),
                        returnTime = note.returnTime.ifBlank { returnFrom(movements, dispatch.repName, plate, usedMovementIds) },
                        receivedQty = note.qty.ifBlank { match.qty },
                        done = note.done,
                        warning = if (note.client.isNotBlank() || note.qty.isNotBlank()) match.warning else match.warning
                    )
                )
            }
        }

        // A dictation that never had a dispatch row still belongs in the table: his words are kept.
        movements.filter { it.day == day && it.id !in usedMovementIds }.forEach { movement ->
            val key = "$day|mv|${movement.id}"
            val note = notes[key] ?: ExitNote()
            val match = matchClosing(dayClosings, movement.repName, movement.vehicles.firstOrNull() ?: "", "")
            rows.add(
                ExitRow(
                    key = key,
                    repName = movement.repName,
                    vehicle = movement.vehicles.joinToString(" + "),
                    client = note.client.ifBlank { movement.client.ifBlank { match.client } },
                    destination = "",
                    departTime = movement.departTime,
                    returnTime = note.returnTime.ifBlank { movement.returnTime },
                    receivedQty = note.qty.ifBlank {
                        if (movement.qty > 0) movement.qty.toString() else match.qty
                    },
                    done = note.done,
                    warning = if (movement.client.isNotBlank()) "" else match.warning
                )
            )
        }

        return rows
    }

    private data class Match(val client: String, val qty: String, val warning: String)

    private fun matchClosing(closings: List<Closing>, repName: String, plate: String, destination: String): Match {
        if (repName.isBlank()) return Match("", "", "محتاج اسم المندوب")
        val forRep = closings.filter { sameRep(it.repName, repName) }
        if (forRep.isEmpty()) return Match("", "", "مفيش تقفيل مطابق")
        val narrowed = if (plate.isNotBlank()) {
            val byVehicle = forRep.filter { it.vehicle.isNotBlank() && it.vehicle.contains(plate) }
            if (byVehicle.isNotEmpty()) byVehicle else forRep
        } else {
            forRep
        }
        val byPlace = if (destination.isNotBlank()) {
            narrowed.filter { it.client.contains(destination) || destination.contains(it.client) }
        } else {
            emptyList()
        }
        val candidates = if (byPlace.size == 1) byPlace else narrowed
        return when {
            candidates.size == 1 -> Match(candidates.first().client, fmt(candidates.first().received), "")
            candidates.isEmpty() -> Match("", "", "مفيش تقفيل مطابق")
            else -> Match("", "", "أكتر من تقفيل مطابق")
        }
    }

    /** The return time he already said for this rep and vehicle, so nothing he said is lost. */
    private fun returnFrom(
        movements: List<Movement>,
        repName: String,
        plate: String,
        used: MutableSet<String>
    ): String {
        if (repName.isBlank()) return ""
        val found = movements.firstOrNull { movement ->
            movement.returnTime.isNotBlank() &&
                sameRep(movement.repName, repName) &&
                (plate.isBlank() || movement.vehicles.any { it.contains(plate) })
        } ?: return ""
        used.add(found.id)
        return found.returnTime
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
                    received = row.optString("receivedQty", "0").toDoubleOrNull() ?: 0.0
                )
            )
        }
        return out
    }
}
