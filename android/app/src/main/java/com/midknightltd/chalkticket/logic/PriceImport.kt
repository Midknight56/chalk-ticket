package com.midknightltd.chalkticket.logic

/**
 * 16.A6 price import, as web (shared/logic/priceList.ts needsPricePick and importLines): every nonempty input line shows
 * in the review, and a quote whose price is not plain needs the tailor's pick.
 */
object PriceImport {
    /** One nonempty line of the pasted list in the review. */
    sealed interface Line {
        val line: String
        data class Kept(override val line: String, val rowIds: List<String>) : Line
        data class Heading(override val line: String) : Line
        data class NotImported(override val line: String) : Line
    }

    private val sign = Regex("[$€£¥₹]")
    private val code = Regex("\\b(?:USD|EUR|GBP|CAD|AUD|NZD|JMD|MXN|JPY|INR|CHF)\\b", RegexOption.IGNORE_CASE)
    private val number = Regex("\\d[\\d,]*(?:\\.\\d+)?")
    private val range = Regex("\\d\\s*(?:-|–|to)\\s*\\d", RegexOption.IGNORE_CASE)
    private val from = Regex("\\bfrom\\b", RegexOption.IGNORE_CASE)

    /**
     * Several numbers, a range, "from", two currencies, or no price sign: the Keep switch starts off. A quote holding the
     * number 1 is no proof that 1 is a service price.
     */
    fun needsPricePick(quote: String): Boolean {
        val signs = sign.findAll(quote).map { it.value }.toSet()
        val codes = code.findAll(quote).map { it.value.uppercase() }.toSet()
        if (signs.size > 1 || codes.size > 1) return true
        if (signs.isEmpty() && codes.isEmpty()) return true
        return number.findAll(quote).count() > 1 || range.containsMatchIn(quote) || from.containsMatchIn(quote)
    }

    /** Every nonempty input line, in order: a kept row (a found row's quote is on it), a heading (no number), or not imported. */
    fun lines(text: String, rows: List<Pair<String, String>>): List<Line> {
        val qs = rows.map { it.first to Check.normQuote(it.second) }.filter { it.second.isNotEmpty() }
        return text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
            val n = Check.normQuote(line)
            val digit = line.any { it.isDigit() }
            val ids = qs.filter { (_, q) -> n.contains(q) || (digit && q.contains(n)) }.map { it.first }
            when {
                ids.isNotEmpty() -> Line.Kept(line, ids)
                digit -> Line.NotImported(line)
                else -> Line.Heading(line)
            }
        }
    }
}
