package com.tagaddod.fleet.data

/** Same normalisation the web app does: Arabic-Indic digits, spaces and a missing zero. */
fun normalizePhone(raw: String): String {
    val arabic = "٠١٢٣٤٥٦٧٨٩"
    val persian = "۰۱۲۳۴۵۶۷۸۹"
    val sb = StringBuilder()
    for (ch in raw) {
        val ai = arabic.indexOf(ch)
        val pi = persian.indexOf(ch)
        when {
            ai >= 0 -> sb.append(ai)
            pi >= 0 -> sb.append(pi)
            ch.isDigit() -> sb.append(ch)
        }
    }
    var digits = sb.toString()
    if (digits.length == 10 && (digits.startsWith("10") || digits.startsWith("11") ||
                digits.startsWith("12") || digits.startsWith("15"))
    ) {
        digits = "0$digits"
    }
    return digits
}
