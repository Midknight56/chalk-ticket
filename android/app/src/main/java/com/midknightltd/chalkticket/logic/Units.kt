package com.midknightltd.chalkticket.logic

import java.math.BigInteger
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

enum class LengthUnit {
    CM, IN;

    val word: String get() = name.lowercase()

    companion object {
        fun parse(s: String): LengthUnit = if (s.trim().lowercase() == "in") IN else CM
    }
}

data class Rational(val num: Long, val den: Long) {
    val value: Double get() = num.toDouble() / den
}

data class NmResult(val nm: Long, val exact: Boolean)
data class Shown(val text: String, val approx: Boolean)
data class FoundNumber(
    val value: Double, val num: Long, val den: Long, val start: Int, val end: Int, val text: String, var ambiguous: Boolean,
)

sealed interface FieldResult {
    data class Ok(val value: Rational) : FieldResult
    data class Bad(val reason: String) : FieldResult
}

sealed interface PriceResult {
    data class Ok(val minor: Long) : PriceResult
    data class Bad(val reason: String) : PriceResult
}

/** Numbers and units (spec 6b, 16.A5), the same steps as shared/logic/units.ts. Exact integer arithmetic only. */
object Units {
    private const val NM_PER_SIXTEENTH = 1_587_500L
    private const val NM_PER_HUNDREDTH_CM = 100_000L

    fun nmPer(unit: LengthUnit): Long = if (unit == LengthUnit.CM) 10_000_000L else 25_400_000L

    private val words: JsonObject get() = Shared.json("rules/words.json")
    private val limits: JsonObject get() = Shared.json("rules/limits.json")

    private val signs: Map<String, Double> by lazy {
        words.getValue("fractionSigns").jsonObject.mapValues { it.value.jsonPrimitive.double }
    }
    private val signChars: String by lazy { signs.keys.joinToString("") }

    private fun list(obj: JsonObject, key: String): List<String> = obj.getValue(key).jsonArray.map { it.jsonPrimitive.content }

    private val cmWords by lazy { list(words.getValue("unitWords").jsonObject, "cm") }
    private val inWords by lazy { list(words.getValue("unitWords").jsonObject, "in") }
    private val allUnitWords by lazy { (cmWords + inWords).sortedByDescending { it.length } }

    private fun gcd(a: Long, b: Long): Long {
        var x = kotlin.math.abs(a)
        var y = kotlin.math.abs(b)
        while (y != 0L) { val t = x % y; x = y; y = t }
        return x
    }

    private fun reduce(num: Long, den: Long): Rational {
        val g = gcd(num, den).let { if (it == 0L) 1L else it }
        return Rational(num / g, den / g)
    }

    private fun signRational(ch: String): Rational = reduce(Math.round(signs.getValue(ch) * 1000), 1000)

    private fun isLetter(c: Char?): Boolean = c != null && c.isLetter()
    private fun isDigit(c: Char?): Boolean = c != null && c in '0'..'9'
    private fun at(text: String, i: Int): Char? = text.getOrNull(i)

    /** Whole nm for an exact amount. `exact` is false when the fraction is not a whole number of nm (it is rounded). */
    fun nmOf(value: Rational, unit: LengthUnit): NmResult {
        val total = BigInteger.valueOf(nmPer(unit)) * BigInteger.valueOf(value.num)
        val den = BigInteger.valueOf(value.den)
        if (total.mod(den) == BigInteger.ZERO) return NmResult((total / den).toLong(), true)
        val two = BigInteger.valueOf(2)
        return NmResult(((total * two + den) / (two * den)).toLong(), false)
    }

    /** Shows a length. Never shows a positive value as zero (16.A5). */
    fun showNm(nm: Long, unit: LengthUnit): Shown {
        if (nm <= 0) return Shown("0", false)
        if (unit == LengthUnit.CM) {
            val h = Math.floorDiv(nm + NM_PER_HUNDREDTH_CM / 2, NM_PER_HUNDREDTH_CM)
            if (h == 0L) return Shown("less than 0.01", true)
            val whole = h / 100
            val frac = h % 100
            val text = if (frac == 0L) whole.toString() else "$whole.${frac.toString().padStart(2, '0').removeSuffix("0")}"
            return Shown(text, h * NM_PER_HUNDREDTH_CM != nm)
        }
        val s = Math.floorDiv(nm + NM_PER_SIXTEENTH / 2, NM_PER_SIXTEENTH)
        if (s == 0L) return Shown("less than 1/16", true)
        val whole = s / 16
        val rem = s % 16
        var text = whole.toString()
        if (rem != 0L) {
            val r = reduce(rem, 16)
            text = if (whole != 0L) "$whole ${r.num}/${r.den}" else "${r.num}/${r.den}"
        }
        return Shown(text, s * NM_PER_SIXTEENTH != nm)
    }

    /** "2 cm", "1 1/2 in", "about 1/8 in". */
    fun amountText(nm: Long, unit: LengthUnit): String {
        val s = showNm(nm, unit)
        return "${if (s.approx && !s.text.startsWith("less")) "about " else ""}${s.text} ${unit.word}"
    }

    private val rxMixed = Regex("""(\d+)[ -](\d+)/(\d+)""")
    private val rxWholeSign by lazy { Regex("""(\d+)([$signChars])""") }
    private val rxSign by lazy { Regex("""([$signChars])""") }
    private val rxFraction = Regex("""(\d+)/(\d+)""")
    private val rxDecimal = Regex("""(\d+)(?:[.,](\d+))?""")

    private fun decimalRational(intPart: String, frac: String?): Rational? {
        val whole = intPart.toLongOrNull() ?: return null
        if (frac.isNullOrEmpty()) return Rational(whole, 1)
        if (frac.length > 15) return null
        var den = 1L
        repeat(frac.length) { den *= 10 }
        val f = frac.toLongOrNull() ?: return null
        val num = runCatching { Math.addExact(Math.multiplyExact(whole, den), f) }.getOrNull() ?: return null
        return reduce(num, den)
    }

    private fun unitWordAt(text: String, i: Int): String? {
        val lower = text.lowercase()
        for (w in allUnitWords) {
            if (lower.startsWith(w, i)) {
                val after = at(text, i + w.length)
                if (w.first().lowercaseChar() in 'a'..'z' && isLetter(after)) continue
                return w
            }
        }
        return null
    }

    private fun skipWord(text: String, from: Int): Int {
        var j = from
        while (j < text.length && (text[j].isLetter() || isDigit(text[j]) || text[j] == '.' || text[j] == ',' || text[j] == '/')) j++
        return j
    }

    /** Every number in a text, left to right, no overlaps (6b), with ranges and minus signs marked ambiguous (16.A5). */
    fun parseNumbers(text: String): List<FoundNumber> {
        val out = mutableListOf<FoundNumber>()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val startsNumber = isDigit(c) || signChars.contains(c)
            if (!startsNumber) { i++; continue }
            val prev = at(text, i - 1)
            if (isLetter(prev) || isDigit(prev) || prev == '.' || prev == ',' || prev == '/') {
                i = skipWord(text, i)
                continue
            }
            var m: MatchResult? = null
            var value: Rational? = null
            var bad = false
            for (kind in 0..4) {
                val rx = when (kind) { 0 -> rxMixed; 1 -> rxWholeSign; 2 -> rxSign; 3 -> rxFraction; else -> rxDecimal }
                m = rx.matchAt(text, i) ?: continue
                val g = m.groupValues
                when (kind) {
                    0 -> { val d = g[3].toLongOrNull() ?: 0; if (d == 0L) bad = true else value = reduce((g[1].toLongOrNull() ?: 0) * d + (g[2].toLongOrNull() ?: 0), d) }
                    1 -> { val s = signRational(g[2]); value = reduce((g[1].toLongOrNull() ?: 0) * s.den + s.num, s.den) }
                    2 -> value = signRational(g[1])
                    3 -> { val d = g[2].toLongOrNull() ?: 0; if (d == 0L) bad = true else value = reduce(g[1].toLongOrNull() ?: 0, d) }
                    else -> value = decimalRational(g[1], m.groups[2]?.value).also { if (it == null) bad = true }
                }
                break
            }
            if (m == null) { i++; continue }
            val end = i + m.value.length
            val next = at(text, end)
            if (bad || (isLetter(next) && unitWordAt(text, end) == null) || isDigit(next) ||
                ((next == '.' || next == ',' || next == '/') && isDigit(at(text, end + 1)))
            ) {
                i = skipWord(text, end)
                continue
            }
            val v = value!!
            out += FoundNumber(v.value, v.num, v.den, i, end, m.value, false)
            i = end
        }
        val minusBefore = Regex("""(^|[^\d\s])\s*[-−]$""")
        val minusOnly = Regex("""^[-−]$""")
        val range = Regex("""^\s*(cm|in)?\s*([-–—]|to|or)\s*$""", RegexOption.IGNORE_CASE)
        for (k in out.indices) {
            val n = out[k]
            val before = text.substring(0, n.start)
            if (minusBefore.containsMatchIn(before) || minusOnly.matches(before)) n.ambiguous = true
            if (k > 0) {
                val between = text.substring(out[k - 1].end, n.start)
                if (range.matches(between)) { n.ambiguous = true; out[k - 1].ambiguous = true }
            }
        }
        return out
    }

    private val unitGap = Regex("""[ \t]*(?:\r?\n[ \t]*)?""")

    /** A unit directly after the number, allowing spaces, tabs and a wrapped line. */
    fun unitAfter(text: String, numberEnd: Int): String {
        val gap = unitGap.matchAt(text, numberEnd)?.value.orEmpty()
        val w = unitWordAt(text, numberEnd + gap.length) ?: return "none"
        return if (w in cmWords) "cm" else "in"
    }

    fun hasWord(lower: String, w: String): Boolean =
        Regex("""(?<![\p{L}\d])${Regex.escape(w)}(?![\p{L}\d])""").containsMatchIn(lower)

    /** Side words in a text (6b): "left", "right", "both" or "none". */
    fun sideIn(text: String): String {
        val lower = text.lowercase()
        val sw = words.getValue("sideWords").jsonObject
        val both = list(sw, "both").any { hasWord(lower, it) } || list(sw, "bothPlurals").any { hasWord(lower, it) }
        val left = list(sw, "left").any { hasWord(lower, it) }
        val right = list(sw, "right").any { hasWord(lower, it) }
        return when {
            both || (left && right) -> "both"
            left -> "left"
            right -> "right"
            else -> "none"
        }
    }

    /**
     * The tailor's side words as written: from the first side word to the last one ("both sides", "Left and Right"), with a
     * following "side" or "sides"; null when the text names none. At most 120 characters, the length of a remark.
     */
    fun sideWordsAsWritten(text: String): String? {
        val lower = text.lowercase()
        val sw = words.getValue("sideWords").jsonObject
        val all = listOf("both", "bothPlurals", "left", "right").flatMap { list(sw, it) }
        var from = -1
        var to = -1
        for (w in all) {
            for (m in Regex("(?<![\\p{L}\\d])" + Regex.escape(w) + "(?![\\p{L}\\d])").findAll(lower)) {
                if (from < 0 || m.range.first < from) from = m.range.first
                to = maxOf(to, m.range.last + 1)
            }
        }
        if (from < 0) return null
        to += Regex("^\\s+sides?(?![\\p{L}\\d])").find(lower.substring(to))?.value?.length ?: 0
        return text.substring(from, to).take(120)
    }

    /** A full amount field: exactly one positive token, at most 4 decimals, at most 500 (16.A5). */
    fun parseAmountField(raw: String): FieldResult {
        val t = raw.trim()
        if (t.isEmpty()) return FieldResult.Bad("empty")
        val v: Rational = Regex("""^(\d+)[ -](\d+)/(\d+)$""").matchEntire(t)?.let { m ->
            val d = m.groupValues[3].toLongOrNull() ?: return FieldResult.Bad("too_big")
            if (d == 0L) return FieldResult.Bad("zero_den")
            val w = m.groupValues[1].toLongOrNull() ?: return FieldResult.Bad("too_big")
            val n = m.groupValues[2].toLongOrNull() ?: return FieldResult.Bad("too_big")
            reduce(w * d + n, d)
        } ?: Regex("""^(\d+)?([$signChars])$""").matchEntire(t)?.let { m ->
            val s = signRational(m.groupValues[2])
            val w = if (m.groupValues[1].isEmpty()) 0L else m.groupValues[1].toLongOrNull() ?: return FieldResult.Bad("too_big")
            reduce(w * s.den + s.num, s.den)
        } ?: Regex("""^(\d+)/(\d+)$""").matchEntire(t)?.let { m ->
            val d = m.groupValues[2].toLongOrNull() ?: return FieldResult.Bad("too_big")
            if (d == 0L) return FieldResult.Bad("zero_den")
            reduce(m.groupValues[1].toLongOrNull() ?: return FieldResult.Bad("too_big"), d)
        } ?: Regex("""^(\d+)(?:[.,](\d{1,4}))?$""").matchEntire(t)?.let { m ->
            decimalRational(m.groupValues[1], m.groups[2]?.value) ?: return FieldResult.Bad("too_big")
        } ?: return FieldResult.Bad("not_one_number")
        if (v.num <= 0) return FieldResult.Bad("not_positive")
        val max = limits.getValue("maxInputAmount").jsonPrimitive.long
        if (v.num > max * v.den) return FieldResult.Bad("too_big")
        return FieldResult.Ok(v)
    }

    /** A price typed by the tailor, to whole minor units with decimal digits, never binary floats (16.A5). */
    fun parsePriceField(raw: String, digits: Int): PriceResult {
        val t = raw.trim()
        val intPart: String
        var frac = ""
        val a = Regex("""^(\d+)$""").matchEntire(t)
        val b = Regex("""^(\d+)[.,](\d+)$""").matchEntire(t)
        val c = Regex("""^(\d{1,3}(?:,\d{3})+)(?:\.(\d+))?$""").matchEntire(t)
        when {
            a != null -> intPart = a.groupValues[1]
            b != null -> { intPart = b.groupValues[1]; frac = b.groupValues[2] }
            c != null -> { intPart = c.groupValues[1].replace(",", ""); frac = c.groups[2]?.value ?: "" }
            else -> return PriceResult.Bad("format")
        }
        if (frac.length > digits) return PriceResult.Bad("too_many_decimals")
        var scale = 1L
        repeat(digits) { scale *= 10 }
        val whole = intPart.toLongOrNull() ?: return PriceResult.Bad("too_big")
        val fracDigits = (frac + "0".repeat(digits)).take(digits).ifEmpty { "0" }.toLong()
        val minor = runCatching { Math.addExact(Math.multiplyExact(whole, scale), fracDigits) }.getOrNull()
            ?: return PriceResult.Bad("too_big")
        if (minor > 9_007_199_254_740_991L) return PriceResult.Bad("too_big")
        return PriceResult.Ok(minor)
    }
}
