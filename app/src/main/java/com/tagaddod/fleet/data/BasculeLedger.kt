package com.tagaddod.fleet.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * The rep's bascule/card custody ledger. Local to the rep, on the published key
 * `tagaddod_bascule_tolls_v1_{phone}`, shaped `{fixedCustody, currentBalance, entries[]}`.
 */
data class BasculeRow(
    val name: String,
    val amount: Double,
    val photos: List<String> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject()
        .put("name", name)
        .put("amount", amount)
        .put("photos", JSONArray().apply { photos.forEach { put(it) } })

    companion object {
        fun from(o: JSONObject): BasculeRow {
            val photos = mutableListOf<String>()
            o.optJSONArray("photos")?.let { a ->
                for (i in 0 until a.length()) photos.add(a.optString(i))
            }
            return BasculeRow(o.optString("name"), o.optDouble("amount", 0.0), photos)
        }
    }
}

data class BasculeEntry(
    val id: String,
    val date: String,
    val bascules: List<BasculeRow>,
    val cards: List<BasculeRow>,
    val notes: String,
    val totalDeducted: Double,
    val balanceBefore: Double,
    val balanceAfter: Double,
    val createdAt: String
) {
    val hasProofs: Boolean
        get() = bascules.any { it.photos.isNotEmpty() } || cards.any { it.photos.isNotEmpty() }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("date", date)
        .put("bascules", JSONArray().apply { bascules.forEach { put(it.toJson()) } })
        .put("cards", JSONArray().apply { cards.forEach { put(it.toJson()) } })
        .put("notes", notes)
        .put("totalDeducted", totalDeducted)
        .put("balanceBefore", balanceBefore)
        .put("balanceAfter", balanceAfter)
        .put("createdAt", createdAt)
        .put("hasProofs", hasProofs)

    companion object {
        fun from(o: JSONObject): BasculeEntry {
            val bascules = mutableListOf<BasculeRow>()
            o.optJSONArray("bascules")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let { bascules.add(BasculeRow.from(it)) }
            }
            val cards = mutableListOf<BasculeRow>()
            o.optJSONArray("cards")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let { cards.add(BasculeRow.from(it)) }
            }
            return BasculeEntry(
                id = o.optString("id"),
                date = o.optString("date"),
                bascules = bascules,
                cards = cards,
                notes = o.optString("notes"),
                totalDeducted = o.optDouble("totalDeducted", 0.0),
                balanceBefore = o.optDouble("balanceBefore", 0.0),
                balanceAfter = o.optDouble("balanceAfter", 0.0),
                createdAt = o.optString("createdAt")
            )
        }
    }
}

data class BasculeLedger(
    val fixedCustody: Double = 0.0,
    val currentBalance: Double = 0.0,
    val entries: List<BasculeEntry> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject()
        .put("fixedCustody", fixedCustody)
        .put("currentBalance", currentBalance)
        .put("entries", JSONArray().apply { entries.forEach { put(it.toJson()) } })

    companion object {
        fun from(o: JSONObject?): BasculeLedger {
            if (o == null) return BasculeLedger()
            val entries = mutableListOf<BasculeEntry>()
            o.optJSONArray("entries")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let { entries.add(BasculeEntry.from(it)) }
            }
            return BasculeLedger(
                fixedCustody = o.optDouble("fixedCustody", 0.0),
                currentBalance = o.optDouble("currentBalance", 0.0),
                entries = entries
            )
        }
    }
}

object BasculeStore {

    private fun key(phone: String) = "tagaddod_bascule_tolls_v1_" + normalizePhone(phone)

    fun load(context: Context, phone: String): BasculeLedger {
        val raw = prefs(context).getString(key(phone), null) ?: return BasculeLedger()
        return try {
            BasculeLedger.from(JSONObject(raw))
        } catch (_: Exception) {
            BasculeLedger()
        }
    }

    fun save(context: Context, phone: String, ledger: BasculeLedger) {
        prefs(context).edit().putString(key(phone), ledger.toJson().toString()).apply()
    }

    fun addEntry(context: Context, phone: String, entry: BasculeEntry): BasculeLedger {
        val ledger = load(context, phone)
        val updated = ledger.copy(
            currentBalance = entry.balanceAfter,
            entries = (listOf(entry) + ledger.entries)
        )
        save(context, phone, updated)
        return updated
    }

    /** Deleting an entry puts its deduction back into the balance. */
    fun deleteEntry(context: Context, phone: String, id: String): BasculeLedger {
        val ledger = load(context, phone)
        val entry = ledger.entries.firstOrNull { it.id == id } ?: return ledger
        val updated = ledger.copy(
            currentBalance = ledger.currentBalance + entry.totalDeducted,
            entries = ledger.entries.filter { it.id != id }
        )
        save(context, phone, updated)
        return updated
    }

    fun setFixedCustody(context: Context, phone: String, value: Double): BasculeLedger {
        val ledger = load(context, phone)
        val updated = ledger.copy(fixedCustody = value, currentBalance = value)
        save(context, phone, updated)
        return updated
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("tagaddod_store", Context.MODE_PRIVATE)
}
