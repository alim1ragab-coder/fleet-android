package com.tagaddod.fleet.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The on-device Arabic fallback parser for a spoken movement, e.g.
 * «عاطف أحمد خرج الساعة ١٢ بفنطاس محمود للعميل أشرف أبو العزم ورجع ٧:٤٧ بـ ٥ طن».
 * It is deliberately forgiving: whatever it cannot place stays empty and the rep can fix it.
 */
object VoiceParser {

    private val ARABIC_DIGITS = "٠١٢٣٤٥٦٧٨٩"
    private val PERSIAN_DIGITS = "۰۱۲۳۴۵۶۷۸۹"

    private val DEPART_WORDS = listOf("اتحرك", "تحرك", "خرج", "راح", "مشي", "انطلق", "طلعت", "طلع")
    private val RETURN_WORDS = listOf("رجع", "رجوع", "عاد", "وصل", "رجعوا", "رجعت")
    private val CLIENT_WORDS = listOf("للعميل", "العميل", "عميل", "عند", "لـ")
    private val VEHICLE_WORDS = listOf("فنطاس", "فناطيس", "جامبو", "دبابة", "دبابه", "نقل", "عربية", "عربيه")
    private val UNITS = listOf("طن", "كيلو", "كجم", "كيلوجرام")

    fun latin(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val a = ARABIC_DIGITS.indexOf(ch)
            val p = PERSIAN_DIGITS.indexOf(ch)
            when {
                a >= 0 -> sb.append(a)
                p >= 0 -> sb.append(p)
                ch == '٫' -> sb.append('.')
                ch == '،' -> sb.append(',')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun parse(text: String, day: String, fallbackRepName: String, fallbackRepPhone: String): Movement? {
        val clean = latin(text).trim()
        if (clean.isBlank()) return null
        val tokens = clean.split(Regex("[\\s،,]+")).filter { it.isNotBlank() }

        val depart = DEPART_WORDS.any { clean.contains(it) }
        val returned = RETURN_WORDS.any { clean.contains(it) }
        if (!depart && !returned) {
            // No movement verb: still keep it as an open departure so nothing is lost.
        }

        val times = findAllTimes(clean)
        val departTime = times.getOrNull(0) ?: ""
        val returnTime = if (returned) times.getOrNull(1) ?: "" else ""

        val client = extractAfter(clean, CLIENT_WORDS)
        val vehicles = extractVehicles(tokens)
        val repName = extractRep(clean, tokens, fallbackRepName)
        val qty = extractQty(clean)

        return Movement(
            id = "mv_" + System.currentTimeMillis().toString(36),
            day = day,
            repName = repName,
            repPhone = fallbackRepPhone,
            open = !returned,
            vehicles = vehicles,
            client = client,
            departTime = departTime,
            returnTime = returnTime,
            qty = qty,
            unit = "طن",
            createdAt = nowIso(),
            rawText = text.trim()
        )
    }

    private fun extractAfter(text: String, markers: List<String>): String {
        for (marker in markers) {
            val idx = text.indexOf(marker)
            if (idx < 0) continue
            var rest = text.substring(idx + marker.length).trim()
            rest = rest.substringBefore("—").substringBefore(" - ").substringBefore(" ورجع")
                .substringBefore(" رجع").substringBefore(" وخرج").substringBefore(" اتحرك")
            rest = rest.trim(' ', '،', ',', '.', ':', '-')
            if (rest.isNotBlank() && rest.length <= 60) return rest
        }
        return ""
    }

    private fun extractVehicles(tokens: List<String>): List<String> {
        val out = mutableListOf<String>()
        tokens.forEachIndexed { index, token ->
            val isVehicle = VEHICLE_WORDS.any { token.contains(it) }
            if (!isVehicle) return@forEachIndexed
            val next = tokens.getOrNull(index + 1)
            val name = if (next != null && !VEHICLE_WORDS.any { next.contains(it) } &&
                next.length > 1 && !next.any { it.isDigit() } &&
                CLIENT_WORDS.none { next.contains(it) } &&
                DEPART_WORDS.none { next.contains(it) } && RETURN_WORDS.none { next.contains(it) }
            ) {
                "$token $next"
            } else {
                token
            }
            if (out.none { it == name }) out.add(name)
            if (out.size == 4) return out
        }
        return out
    }

    private fun extractRep(text: String, tokens: List<String>, fallback: String): String {
        val marker = text.indexOf("المندوب")
        if (marker >= 0) {
            val after = text.substring(marker + "المندوب".length).trim(' ', ':', '،')
            val name = after.substringBefore(" ").ifBlank { after }
            if (name.isNotBlank()) return name
        }
        // Otherwise the first one or two tokens before the first movement verb.
        val firstVerb = tokens.indexOfFirst { token ->
            DEPART_WORDS.any { token.contains(it) } || RETURN_WORDS.any { token.contains(it) }
        }
        if (firstVerb > 0) {
            return tokens.take(minOf(firstVerb, 2)).joinToString(" ")
        }
        if (firstVerb == 0) return fallback
        return tokens.take(2).joinToString(" ").ifBlank { fallback }
    }

    private fun extractQty(text: String): Double {
        val regex = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:طن|كيلو|كجم|كيلوجرام)")
        val match = regex.find(text) ?: return 0.0
        return match.groupValues[1].toDoubleOrNull() ?: 0.0
    }

    /** Times as `HH:mm`, with ص/م handled the way an Egyptian speaker means them. */
    private fun findAllTimes(text: String): List<String> {
        val out = mutableListOf<String>()
        val colon = Regex("(\\d{1,2})[:.](\\d{2})")
        var rest = text
        colon.findAll(text).forEach { match ->
            val hour = match.groupValues[1].toIntOrNull() ?: return@forEach
            val minute = match.groupValues[2].toIntOrNull() ?: return@forEach
            out.add(format(hour, minute))
            rest = rest.replace(match.value, " ")
        }
        val bare = Regex("(?:الساعة|ساعة)\\s*(\\d{1,2})(?!\\d)")
        bare.findAll(rest).forEach { match ->
            val hour = match.groupValues[1].toIntOrNull() ?: return@forEach
            val after = rest.substring(match.range.last + 1).take(3)
            out.add(format(hour, 0, after.contains("م")))
        }
        return out.distinct()
    }

    private fun format(hour24: Int, minute: Int, pmHint: Boolean = false): String {
        var h = hour24
        if (pmHint && h in 1..11) h += 12
        if (h == 24) h = 0
        return String.format(Locale.US, "%02d:%02d", h.coerceIn(0, 23), minute.coerceIn(0, 59))
    }

    fun nowIso(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(Date())
}
