package com.midknightltd.chalkticket.logic

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class WireLine(
    val part: String,
    val op: String,
    val side: String,
    val amount: Double? = null,
    val unit: String,
    val basis: String,
    val quote: String,
)

data class Dropped(val reason: String, val quote: String)
data class CheckChunk(val text: String, val start: Int)
data class CheckInput(
    val answer: List<WireLine>,
    val chunk: CheckChunk,
    val note: String,
    val clauses: List<Clause>,
    val garment: Garment,
    val origin: LineOrigin,
    val newId: () -> String,
)
data class CheckResult(val lines: List<Line>, val dropped: List<Dropped>, val places: Map<String, Int>)
data class NormResult(val text: String, val map: List<Int>)

/** Checking one model answer against the note (spec 6d, 16.A1 steps 3 to 7). The model proposes; code grounds. */
object Check {
    private val parts get() = Shared.json("rules/parts.json")
    private val words get() = Shared.json("rules/words.json")

    private val damageReport = Regex("""\b(?:jammed|stuck|broken|torn|ripped|cracked|frayed)\b""", RegexOption.IGNORE_CASE)
    private val repairAction = Regex("""\b(?:repair|fix|mend|patch|stitch|sew|darn|reattach)\b""", RegexOption.IGNORE_CASE)
    private val contactRequest = Regex("""\b(?:text|call|email|phone|collect|pick[\s-]*up)\b""", RegexOption.IGNORE_CASE)
    private val partPrefix = Regex("""^(?:(?:the|left|right|both)\s+)+""")
    // "up", "new" and "drop" are everyday words, so beside a contact request they show no work by themselves.
    private val weakWorkWords = setOf("up", "new", "drop")
    private val countBreak = Regex("""[,;]\s*$""")
    private val betweenAmounts = Regex(
        """^\s*(?:cms?|centimet(?:er|re)s?|in(?:s|ch(?:es)?)?|["\u2033]|'')?\s*(?:total|in all)?\s*(?:[/,;]|or|vs\.?|instead of|to|[-\u2013\u2014])\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val negatedWork = Regex(
        """^(?:please\s+)?(?:do\s+not|don['\u2019]?t|never|no\s+longer|skip|cancel|hold\s+off)\b(?!\s+(?:only|just)\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val cancelledWork = Regex("""\b(?:is|was)\s+cancell?ed\b""", RegexOption.IGNORE_CASE)
    private val workPieces = Regex("""[,;!?]|\.(?=\s|$)|\bbut\b""")
    private val keptSide = Regex("""\b(?:keep|leave)\s+(?:the\s+)?(left|right)\b""", RegexOption.IGNORE_CASE)
    private val amountDoubt = Regex(
        """\b(?:smudged|illegible|unreadable|unclear|unsure|uncertain|not\s+sure|hard\s+to\s+read)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val amountDoubtNext = Regex(
        """^\s*[?!.;,]\s*(?:(?:the\s+)?(?:digits?|number|amount|measurement)\s+(?:(?:is|are|was|were)\s+)?)?${amountDoubt.pattern}""",
        RegexOption.IGNORE_CASE,
    )
    private val damagedNumberTail = Regex("""^[.,/][\p{L}\d?]""")

    private val curly = mapOf('‘' to "'", '’' to "'", '“' to "\"", '”' to "\"")

    fun normWithMap(s: String): NormResult {
        val text = StringBuilder()
        val map = mutableListOf<Int>()
        var inSpace = false
        for (i in 0 until s.length) {
            val c = s[i]
            if (c.isWhitespace()) {
                if (!inSpace) {
                    text.append(' ')
                    map.add(i)
                    inSpace = true
                }
                continue
            }
            inSpace = false
            val replaced = curly[c] ?: c.toString()
            val lower = replaced.lowercase()
            for (ch in lower) {
                text.append(ch)
                map.add(i)
            }
        }
        return NormResult(text.toString(), map)
    }

    fun normQuote(q: String): String {
        // The note is NFC (normalizeNote); a model may answer with combining accents (NFD), so the quote is NFC too (R-26).
        var res = normWithMap(java.text.Normalizer.normalize(q, java.text.Normalizer.Form.NFC)).text
        res = res.replace(Regex("""^[\s.,;:!?]+"""), "")
        res = res.replace(Regex("""[\s.,;:!?]+$"""), "")
        return res
    }

    private fun isSymbol(codePoint: Int): Boolean {
        val type = Character.getType(codePoint)
        return codePoint != ' '.code && !Character.isLetterOrDigit(codePoint) &&
            type != Character.LETTER_NUMBER.toInt() && type != Character.OTHER_NUMBER.toInt()
    }

    /** Ignore spaces next to symbols while keeping each remaining offset in the original note. */
    private fun foldSymbolSpaces(text: String, positions: List<Int>? = null): NormResult {
        val folded = StringBuilder()
        val map = mutableListOf<Int>()
        for (i in text.indices) {
            val c = text[i]
            val nextToSymbol = c == ' ' && (
                (i > 0 && isSymbol(text.codePointBefore(i))) ||
                    (i + 1 < text.length && isSymbol(text.codePointAt(i + 1)))
                )
            if (nextToSymbol) continue
            folded.append(c)
            if (positions != null) map.add(positions[i])
        }
        return NormResult(folded.toString(), map)
    }

    private fun allPlaces(hay: String, needle: String): List<Int> {
        val out = mutableListOf<Int>()
        var i = hay.indexOf(needle)
        while (i >= 0) {
            out.add(i)
            i = hay.indexOf(needle, i + 1)
        }
        return out
    }

    /** Match a saved quote by the same rules used to ground a model answer. */
    fun quotePlaces(note: String, quote: String): List<Span> {
        val needle = foldSymbolSpaces(normQuote(quote)).text
        if (needle.isEmpty()) return emptyList()
        val normalized = normWithMap(note)
        val hay = foldSymbolSpaces(normalized.text, normalized.map)
        return allPlaces(hay.text, needle).map { at ->
            val start = hay.map[at]
            val end = hay.map[at + needle.length - 1] + 1
            Span(note.substring(start, end), start, end)
        }
    }

    /**
     * A left or right line's own part of a quote, in normalized words, or null to leave the quote as it is. As web
     * sidePart: the on device model quotes a pair of sides in two ways that lose one (real answers of 25 Nov 2026). A
     * part is taken only when it names this side and holds one number, the model's own. The part's words, not the
     * model, then say what is done there; where they say nothing, the line is asked about (pin R21).
     */
    private fun sidePart(quote: String, side: String, amount: Double?, inNote: Boolean): String? {
        if (side != "left" && side != "right") return null
        fun holds(part: String): Boolean {
            val nums = Units.parseNumbers(part)
            return Units.sideIn(part) == side && nums.map { it.value }.toSet().size == 1 && !nums.any { it.ambiguous } &&
                (amount == null || kotlin.math.abs(nums[0].value - amount) < 1e-9)
        }
        if (inNote) {
            if (Units.sideIn(quote) != "both") return null
            val split = quote.split(Regex("""[,;]|\.(?!\d)|\band\b""")).map { normQuote(it) }
            // Each side needs a part with a number of its own: "shorten left and right leg 2 cm" stays whole.
            fun numbered(s: String) = split.filter { Units.sideIn(it) == s && Units.parseNumbers(it).isNotEmpty() }
            if (numbered("left").size != 1 || numbered("right").size != 1) return null
            return numbered(side)[0].takeIf { holds(it) }
        }
        // Only a leading action may be taken off, and what stays must start at the side word.
        val sideWords = strs(words.getValue("sideWords").jsonObject[side])
        for (verb in ops.getValue("ops").jsonObject.keys.flatMap { opWords(it) }) {
            if (!quote.startsWith("$verb ")) continue
            val rest = quote.substring(verb.length + 1)
            if (sideWords.any { rest.startsWith("$it ") } && holds(rest)) return rest
        }
        return null
    }

    fun basisIn(text: String): Basis {
        val lower = text.lowercase()
        val basisWords = words.getValue("basisWords").jsonObject
        val found = basisWords.entries.mapNotNull { (k, v) ->
            val wordsList = v.jsonArray.map { it.jsonPrimitive.content }
            if (wordsList.any { Units.hasWord(lower, it) }) Basis.fromString(k) else null
        }
        return if (found.size == 1) found[0] else Basis.unstated
    }

    private val ops get() = Shared.json("rules/ops.json")
    private fun strs(o: kotlinx.serialization.json.JsonElement?): List<String> = o?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
    private fun opWords(op: String): List<String> = strs(ops.getValue("ops").jsonObject[op]?.jsonObject?.get("words"))
    private fun opFamily(op: String): String? = ops.getValue("ops").jsonObject[op]?.jsonObject?.get("family")?.jsonPrimitive?.content
    private fun opNamed(lower: String, op: String): Boolean {
        val shorthand = strs(ops["shorthandWords"])
        return opWords(op).any { it !in shorthand && Units.hasWord(lower, it) }
    }

    private fun isNegatedWork(op: String, clause: String): Boolean {
        val pieces = clause.lowercase().split(workPieces).map { it.trim() }.filter { it.isNotEmpty() }
        val relevant = pieces.filter { opNamed(it, op) }.ifEmpty { pieces }
        return relevant.isNotEmpty() && relevant.all { negatedWork.containsMatchIn(it) || cancelledWork.containsMatchIn(it) }
    }

    private fun checkedSide(quote: String, clause: String): Side {
        val side = Units.sideIn(quote)
        if (side != "both") return Side.fromString(side)
        val kept = keptSide.findAll(clause).map { it.groupValues[1].lowercase() }.toSet()
        if (kept.isEmpty()) return Side.both
        val other = if ("left" in kept) "right" else "left"
        val sideWords = strs(words.getValue("sideWords").jsonObject[other])
        return if (other !in kept && sideWords.any { Units.hasWord(quote.lowercase(), it) }) Side.fromString(other) else Side.none
    }

    private fun namesNoWork(quote: String, op: String): Boolean {
        val lower = normQuote(quote)
        val partName = partPrefix.replaceFirst(lower, "")
        val partWords = parts.getValue("parts").jsonObject.values.flatMap { strs(it.jsonObject["words"]) }
        if (partName in partWords && !opNamed(lower, op)) return true
        val request = contactRequest.replace(lower, " ")
        if (request == lower) return false
        val shorthand = strs(ops["shorthandWords"])
        val workWords = ops.getValue("ops").jsonObject.keys.flatMap(::opWords)
            .filter { it !in shorthand && it !in weakWorkWords }
        // A part or a work word beside the request keeps the line for review.
        return !repairAction.containsMatchIn(request) && (partWords + workWords).none { Units.hasWord(request, it) }
    }

    private fun differentAmount(note: String, a: FoundNumber, aEnd: Int, b: FoundNumber, bEnd: Int): Boolean {
        val aUnit = Units.unitAfter(note, aEnd)
        val bUnit = Units.unitAfter(note, bEnd)
        if (aUnit == "none" || bUnit == "none" || aUnit == bUnit) return a.value != b.value
        fun nm(number: FoundNumber, unit: String): Long {
            val lengthUnit = if (unit == "cm") LengthUnit.CM else LengthUnit.IN
            return Units.nmOf(Rational(number.num, number.den), lengthUnit).nm
        }
        return nm(a, aUnit) != nm(b, bUnit)
    }

    private fun conflictingAmount(note: String, amounts: List<FoundNumber>, start: Int, end: Int): Boolean {
        val here = amounts.indexOfFirst { it.start == start && it.end == end }
        if (here < 0) return false
        // The separator can carry units and "total", but no new work or side.
        return listOfNotNull(amounts.getOrNull(here - 1), amounts.getOrNull(here + 1)).any { other ->
            val gap = note.substring(minOf(end, other.end), maxOf(start, other.start))
            // After a comma, a bare number counts something else ("2 cm, 3 buttons").
            val bareCount = countBreak.containsMatchIn(gap) &&
                listOf(end, other.end).any { Units.unitAfter(note, it) == "none" }
            !bareCount && betweenAmounts.matches(gap) && !damagedNumberTail.containsMatchIn(note.substring(other.end)) &&
                differentAmount(note, amounts[here], end, other, other.end)
        }
    }

    /** Decision D9: the quote's words settle a wrong op. Never for cancel or other, never through a negation word. */
    fun settleOp(op: String, quote: String): String {
        val lower = quote.lowercase()
        val keep = listOf("cancel") + strs(ops["groundExempt"])
        if (op in keep || opNamed(lower, op)) return op
        if (strs(words["negationWords"]).any { Units.hasWord(lower, it) }) return op
        val named = ops.getValue("ops").jsonObject.keys.filter { opNamed(lower, it) }
        return if (named.size == 1) named[0] else op
    }

    /** Decision D9: for a named length, width or taper op, the part follows the op's family (parts.json lengthParts). */
    fun settlePart(part: String, op: String, quote: String): String {
        val fam = opFamily(op)
        if (fam != "LENGTH" && fam != "WIDTH" && fam != "TAPER") return part
        val lower = quote.lowercase()
        if (!opNamed(lower, op)) return part
        val all = parts.getValue("parts").jsonObject
        val said = strs(all[part]?.jsonObject?.get("words")).filter { Units.hasWord(lower, it) }
        if (said.isEmpty()) return part
        val lengthParts = strs(parts["lengthParts"])
        val group = all.keys.filter { k -> k == part || strs(all[k]?.jsonObject?.get("words")).any { it in said } }
        val want = group.filter { (it in lengthParts) == (fam == "LENGTH") }
        return if (want.size == 1) want[0] else part
    }

    /**
     * The tailor's word "hem" on trousers or jeans means the leg hem: those garments have leg_hem and no plain hem (parts of
     * the garment, spec 6k), and the words of leg_hem include "hem". Any other part, and any other garment, is left as it is
     * (a leg hem on a skirt still gets pin R18).
     */
    fun fitToGarment(part: String, garment: Garment): String {
        if (part != "hem" || garment == Garment.other) return part
        val own = strs(Shared.json("rules/garments.json").getValue("garments").jsonObject[garment.name]?.jsonObject?.get("parts"))
        return if ("hem" !in own && "leg_hem" in own) "leg_hem" else part
    }

    fun checkRead(input: CheckInput): CheckResult {
        val chunk = input.chunk
        val note = input.note
        val normalized = normWithMap(chunk.text)
        val hay = foldSymbolSpaces(normalized.text, normalized.map)
        val taken = mutableMapOf<String, MutableSet<Int>>()
        val lines = mutableListOf<Line>()
        val dropped = mutableListOf<Dropped>()
        val places = mutableMapOf<String, Int>()
        val amounts = Units.parseNumbers(note)

        for (w in input.answer) {
            val nq = normQuote(w.quote)
            if (nq.isEmpty()) {
                dropped.add(Dropped(reason = "bad_shape", quote = w.quote))
                continue
            }
            var needle = foldSymbolSpaces(nq).text
            var found = allPlaces(hay.text, needle)
            val own = sidePart(nq, w.side, w.amount, found.isNotEmpty())
            if (own != null) {
                val ownNeedle = foldSymbolSpaces(own).text
                val ownPlaces = allPlaces(hay.text, ownNeedle)
                if (ownPlaces.isNotEmpty()) {
                    needle = ownNeedle
                    found = ownPlaces
                }
            }
            if (found.isEmpty()) {
                dropped.add(Dropped(reason = "quote_not_in_note", quote = w.quote))
                continue
            }
            val used = taken.getOrPut(needle) { mutableSetOf() }
            val at = found.firstOrNull { it !in used } ?: found[0]
            used.add(at)

            val quoteStart = chunk.start + hay.map[at]
            val quoteEnd = chunk.start + hay.map[at + needle.length - 1] + 1
            val quote = note.substring(quoteStart, quoteEnd)
            val sourceClauseIds = if (found.size == 1) {
                input.clauses.filter { c -> c.start < quoteEnd && quoteStart < c.end }.map { it.id }
            } else {
                emptyList()
            }
            val clauseText = if (sourceClauseIds.isNotEmpty()) {
                input.clauses.filter { it.id in sourceClauseIds }.joinToString(" ") { note.substring(it.start, it.end) }
            } else {
                quote
            }

            val opName = settleOp(w.op, quote)
            if (namesNoWork(quote, opName)) continue
            // The editor's explicit cancel operation can drop an earlier plan.
            if (w.op != "cancel" && isNegatedWork(opName, clauseText)) continue
            if (opName == "repair" && damageReport.containsMatchIn(quote) && !repairAction.containsMatchIn(clauseText)) continue
            val partName = fitToGarment(settlePart(w.part, opName, quote), input.garment)
            val part = Part.fromString(partName)
            val partsObj = parts.getValue("parts").jsonObject
            val sided = partsObj[partName]?.jsonObject?.get("sided")?.jsonPrimitive?.content ?: "may"
            val side = if (sided == "never") Side.none else checkedSide(quote, clauseText)

            val basis = basisIn(clauseText)
            var amount: Double? = null
            var inputText: String? = null
            var unit = LineUnit.none
            var nm: Long? = null
            var valueConfirmed: Boolean? = null

            if (basis != Basis.same_as_before && !amountDoubt.containsMatchIn(clauseText) &&
                !amountDoubtNext.containsMatchIn(note.substring(quoteEnd))
            ) {
                val nums = Units.parseNumbers(quote)
                val distinct = nums.map { it.value }.toSet()
                val n = nums.firstOrNull()
                // The number reader can find a valid prefix in a damaged token such as "2.O".
                if (n != null && distinct.size == 1 && !nums.any { it.ambiguous } &&
                    !damagedNumberTail.containsMatchIn(note.substring(quoteStart + n.end)) &&
                    !conflictingAmount(note, amounts, quoteStart + n.start, quoteStart + n.end)
                ) {
                    val unitStr = Units.unitAfter(note, quoteStart + n.end)
                    val lineUnit = LineUnit.fromString(unitStr)
                    amount = n.value
                    inputText = n.text
                    unit = lineUnit
                    if (lineUnit != LineUnit.none) {
                        val parsed = Units.parseAmountField(n.text)
                        if (parsed is FieldResult.Ok) {
                            val lengthUnit = if (lineUnit == LineUnit.cm) LengthUnit.CM else LengthUnit.IN
                            val conv = Units.nmOf(parsed.value, lengthUnit)
                            nm = conv.nm
                            if (!conv.exact) valueConfirmed = false
                        }
                    }
                }
            }

            // A part with no side (a waist) drops the side word from the line: the tailor's own words go into the remark.
            val saidSide = if (sided == "never") Units.sideWordsAsWritten(quote) else null

            val line = Line(
                id = input.newId(),
                part = part,
                op = Op.fromString(opName),
                side = side,
                remark = saidSide,
                amount = amount,
                inputText = inputText,
                valueConfirmed = valueConfirmed,
                nm = nm,
                unit = unit,
                basis = basis,
                quote = quote,
                quoteStart = quoteStart,
                quoteEnd = quoteEnd,
                sourceClauseIds = sourceClauseIds,
                status = LineStatus.proposed,
                origin = input.origin,
            )

            val dup = lines.find { l ->
                l.quoteStart == line.quoteStart &&
                    l.quoteEnd == line.quoteEnd &&
                    l.part == line.part &&
                    l.op == line.op &&
                    l.side == line.side &&
                    l.nm == line.nm &&
                    l.unit == line.unit &&
                    l.basis == line.basis
            }
            if (dup != null) {
                dropped.add(Dropped(reason = "duplicate", quote = quote))
                continue
            }
            places[line.id] = found.size
            lines.add(line)
        }
        return CheckResult(lines = lines, dropped = dropped, places = places)
    }
}
