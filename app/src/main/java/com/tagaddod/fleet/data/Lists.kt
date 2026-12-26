package com.tagaddod.fleet.data

/** The Arabic folding the web app uses before comparing two names. */
fun normalizeArabic(value: String?): String {
    if (value == null) return ""
    val sb = StringBuilder()
    for (ch in value) {
        when (ch) {
            in '\u064B'..'\u065F', '\u0670', '\u0640' -> Unit
            'أ', 'إ', 'آ' -> sb.append('ا')
            'ى' -> sb.append('ي')
            'ة' -> sb.append('ه')
            else -> sb.append(ch)
        }
    }
    return sb.toString().replace(Regex("\\s+"), " ").trim().lowercase()
}

/**
 * The client list on the analysis screen, built the way the web builds it: registered
 * customer names only, with any known place name kept out, so travel destinations never
 * show up as customers.
 */
fun analysisClients(
    locationClients: List<String>,
    savedPlaces: List<String>,
    locationPlaces: List<String>,
    tripPlaces: List<String>
): List<String> {
    val places = HashSet<String>()
    (savedPlaces + locationPlaces + tripPlaces).forEach { places.add(normalizeArabic(it)) }
    val seen = LinkedHashMap<String, String>()
    for (raw in locationClients) {
        val clean = raw.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) continue
        val key = normalizeArabic(clean)
        if (key.isEmpty() || seen.containsKey(key) || places.contains(key)) continue
        seen[key] = clean
    }
    return seen.values.toList()
}

object Vehicles {
    val ALL = listOf(
        "فنطاس 7 طن",
        "فنطاس 20 طن",
        "فنطاس 35 طن",
        "فنطاس 50 طن",
        "جامبو 6 مكعبات",
        "جامبو",
        "دبابه"
    )
}
