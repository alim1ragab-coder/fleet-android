package com.tagaddod.fleet.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * One row of «حركات المناديب», the sheet behind تفاصيل خروج المناديب.
 *
 * The id is the row's identity: saving the same row again updates it instead of adding a second
 * one, and a row that has not reached the sheet yet stays in the queue until it does.
 */
data class RepMovementRow(
    val id: String,
    val day: String,
    val repName: String,
    val vehicle: String,
    val client: String,
    val destination: String,
    val departTime: String,
    val returnTime: String,
    val orderedQty: String,
    val receivedQty: String,
    val done: Boolean,
    val createdAt: String,
    val synced: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("day", day)
        .put("repName", repName)
        .put("vehicle", vehicle)
        .put("client", client)
        .put("destination", destination)
        .put("departTime", departTime)
        .put("returnTime", returnTime)
        .put("orderedQty", orderedQty)
        .put("receivedQty", receivedQty)
        .put("done", done)
        .put("createdAt", createdAt)

    companion object {
        fun from(o: JSONObject): RepMovementRow = RepMovementRow(
            id = o.optString("id", ""),
            day = o.optString("day", ""),
            repName = o.optString("repName", ""),
            vehicle = o.optString("vehicle", ""),
            client = o.optString("client", ""),
            destination = o.optString("destination", ""),
            departTime = o.optString("departTime", ""),
            returnTime = o.optString("returnTime", ""),
            orderedQty = o.optString("orderedQty", ""),
            receivedQty = o.optString("receivedQty", ""),
            done = o.optBoolean("done", false),
            createdAt = o.optString("createdAt", ""),
            synced = o.optBoolean("synced", false)
        )
    }
}

/**
 * The queue behind «حركات المناديب» on the key `tagaddod_rep_movements_v1`.
 *
 * Local first, always: the row is written to the phone before the server is asked, and it keeps
 * saying unsynced until the server confirms it, so a lost connection never loses what he typed.
 */
object RepMovementQueue {

    private const val KEY = "tagaddod_rep_movements_v1"

    fun load(context: Context): MutableList<RepMovementRow> {
        val raw = prefs(context).getString(KEY, null) ?: return mutableListOf()
        return runCatching {
            val array = JSONArray(raw)
            val list = mutableListOf<RepMovementRow>()
            for (i in 0 until array.length()) array.optJSONObject(i)?.let { list.add(RepMovementRow.from(it)) }
            list
        }.getOrDefault(mutableListOf())
    }

    fun save(context: Context, rows: List<RepMovementRow>) {
        val array = JSONArray()
        rows.take(1000).forEach { array.put(it.toJson()) }
        prefs(context).edit().putString(KEY, array.toString()).apply()
    }

    /** Upsert by id: a row saved twice is one row, and it goes back to unsynced so it is re-sent. */
    fun upsert(context: Context, row: RepMovementRow) {
        val rows = load(context)
        val at = rows.indexOfFirst { it.id == row.id }
        val fresh = row.copy(synced = false)
        if (at >= 0) rows[at] = fresh else rows.add(0, fresh)
        save(context, rows)
    }

    fun markSynced(context: Context, ids: Set<String>) {
        save(context, load(context).map { if (it.id in ids) it.copy(synced = true) else it })
    }

    fun pending(context: Context): List<RepMovementRow> = load(context).filter { !it.synced }

    fun pendingCount(context: Context): Int = pending(context).size

    fun rowsForDay(context: Context, day: String): List<RepMovementRow> =
        load(context).filter { it.day == day }

    /** Sends what is waiting, one row at a time, and stops at the first refusal so nothing is lost. */
    fun flush(context: Context, token: String): Pair<Int, String> {
        val waiting = pending(context)
        if (waiting.isEmpty()) return 0 to ""
        var sent = 0
        val done = mutableSetOf<String>()
        for (row in waiting) {
            try {
                Api.saveRepMovement(token, row)
                done.add(row.id)
                sent++
            } catch (err: Exception) {
                markSynced(context, done)
                return sent to (err.message ?: "تعذر رفع الحركات.")
            }
        }
        markSynced(context, done)
        return sent to ""
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("tagaddod_store", Context.MODE_PRIVATE)
}
