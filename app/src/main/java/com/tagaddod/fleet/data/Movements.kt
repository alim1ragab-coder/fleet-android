package com.tagaddod.fleet.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * One rep movement as the voice flow produces it: a departure, a return, or both, with the
 * vehicles he moved and the quantity he came back with. The same shape is used by
 * «تفاصيل خروج المناديب» inside the app and by the floating bubble, so both land in one table.
 */
data class Movement(
    val id: String,
    val day: String,
    val repName: String,
    val repPhone: String,
    val open: Boolean,
    val vehicles: List<String>,
    val client: String,
    val departTime: String,
    val returnTime: String,
    val qty: Double,
    val unit: String,
    val createdAt: String,
    val rawText: String,
    val localOnly: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("day", day)
        .put("repName", repName)
        .put("repPhone", repPhone)
        .put("open", open)
        .put("vehicles", JSONArray().apply { vehicles.forEach { put(it) } })
        .put("client", client)
        .put("departTime", departTime)
        .put("returnTime", returnTime)
        .put("qty", qty)
        .put("unit", unit)
        .put("createdAt", createdAt)
        .put("rawText", rawText)
        .put("localOnly", localOnly)

    companion object {
        fun from(o: JSONObject): Movement {
            val vehicles = mutableListOf<String>()
            o.optJSONArray("vehicles")?.let { a ->
                for (i in 0 until a.length()) {
                    val v = a.optString(i)
                    if (v.isNotBlank()) vehicles.add(v)
                }
            }
            return Movement(
                id = o.optString("id"),
                day = o.optString("day"),
                repName = o.optString("repName"),
                repPhone = o.optString("repPhone"),
                open = o.optBoolean("open", true),
                vehicles = vehicles,
                client = o.optString("client"),
                departTime = o.optString("departTime"),
                returnTime = o.optString("returnTime"),
                qty = o.optDouble("qty", 0.0),
                unit = o.optString("unit", "طن"),
                createdAt = o.optString("createdAt"),
                rawText = o.optString("rawText"),
                localOnly = o.optBoolean("localOnly", false)
            )
        }
    }
}

/** The movements store, on the published key `tagaddod_dispatch_voice_movements_v1`. */
object MovementStore {

    private const val KEY = "tagaddod_dispatch_voice_movements_v1"

    fun load(context: Context): MutableList<Movement> {
        val raw = prefs(context).getString(KEY, null) ?: return mutableListOf()
        return try {
            val array = JSONArray(raw)
            val list = mutableListOf<Movement>()
            for (i in 0 until array.length()) array.optJSONObject(i)?.let { list.add(Movement.from(it)) }
            list
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    fun save(context: Context, list: List<Movement>) {
        val array = JSONArray()
        list.forEach { array.put(it.toJson()) }
        prefs(context).edit().putString(KEY, array.toString()).apply()
    }

    fun add(context: Context, movement: Movement) {
        val list = load(context)
        list.add(0, movement)
        save(context, list.take(500))
    }

    fun clearDay(context: Context, day: String) {
        save(context, load(context).filter { it.day != day })
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("tagaddod_store", Context.MODE_PRIVATE)
}
