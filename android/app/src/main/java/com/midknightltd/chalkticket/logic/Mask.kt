package com.midknightltd.chalkticket.logic

/** Masking before any model call and before any save (spec 6h). The masked text replaces the field text. */
object Mask {
    private val rxEmail = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val rxPhone = Regex("""[+(]?\d[\d ().-]*\d""")
    private val rxThreeDigits = Regex("""\d{3}""")
    private val rxNonDigits = Regex("""\D""")
    private val rxSpaces = Regex("""\s+""")

    fun mask(text: String, customerName: String? = null): String {
        var out = rxEmail.replace(text, "[email]")
        out = rxPhone.replace(out) { m ->
            val digits = m.value.replace(rxNonDigits, "")
            if (digits.length >= 7 && rxThreeDigits.containsMatchIn(m.value)) "[phone]" else m.value
        }
        if (!customerName.isNullOrBlank()) {
            for (word in customerName.split(rxSpaces)) {
                if (word.count { it.isLetter() } < 2) continue
                val rxCustomer = Regex("(?<![\\p{L}\\d])${Regex.escape(word)}(?![\\p{L}\\d])", RegexOption.IGNORE_CASE)
                out = rxCustomer.replace(out, "[customer]")
            }
        }
        return out
    }
}
