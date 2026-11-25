package com.midknightltd.chalkticket.logic

import com.midknightltd.hybridkit.text.plainAnswer
import com.midknightltd.chalkticket.ai.PriceLine
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Price list rows the model proposed, checked against the pasted text (spec 5f, T-35), the same rule as web
 * shared/logic/priceList.ts checkPrices. A row is kept only when its quote is in the text (normalized as a read quote)
 * and its price is a number written in that quote. The check pin is [PriceImport.needsPricePick]; two prices pins a
 * row when the same job has another row at a different price.
 */
object PriceCheck {
    data class Kept(val line: PriceLine, val label: String, val priceMinor: Long, val quote: String, val check: Boolean, var twoPrices: Boolean = false)
    data class Result(val rows: List<Kept>, val dropped: Int)

    /** Every number in a line, with money signs and thousands marks removed (web numbersIn). */
    fun numbersIn(s: String): List<Double> =
        Regex("""\d[\d,]*(?:\.\d+)?""").findAll(s).map { m ->
            m.value.replace(Regex(""",(?=\d{3}(\D|$))"""), "").replace(',', '.').toDouble()
        }.toList()

    /** A label of at most 60 characters, cut at a word end; an empty label takes the quote (web shortLabel). */
    fun shortLabel(label: String, quote: String): String {
        val l = label.trim().replace(Regex("""\s+"""), " ").ifEmpty { quote.trim().replace(Regex("""\s+"""), " ") }
        if (l.length <= 60) return l
        val cut = l.take(61)
        val end = cut.lastIndexOf(' ')
        return (if (end > 0) cut.take(end) else l.take(60)).trim()
    }

    fun check(rows: List<PriceLine>, text: String, digits: Int): Result {
        val hay = Check.normQuote(text)
        val kept = mutableListOf<Kept>()
        var dropped = 0
        for (w in rows) {
            val q = Check.normQuote(w.quote)
            if (q.isEmpty() || !hay.contains(q)) { dropped++; continue }
            if (numbersIn(w.quote).none { abs(it - w.price) < 1e-9 }) { dropped++; continue }
            val minor = (w.price * 10.0.pow(digits)).roundToLong()
            if (minor <= 0) { dropped++; continue }
            kept += Kept(w, shortLabel(plainAnswer(w.label), w.quote), minor, w.quote.trim().take(280), PriceImport.needsPricePick(w.quote))
        }
        fun job(k: Kept) = Triple(k.line.garment, k.line.part, k.line.op)
        for (k in kept) k.twoPrices = kept.any { it !== k && job(it) == job(k) && it.priceMinor != k.priceMinor }
        return Result(kept, dropped)
    }
}
