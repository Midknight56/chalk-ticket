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
        var res = normWithMap(q).text
        res = res.replace(Regex("""^[\s.,;:!?]+"""), "")
        res = res.replace(Regex("""[\s.,;:!?]+$"""), "")
        return res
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

    fun basisIn(text: String): Basis {
        val lower = text.lowercase()
        val basisWords = words.getValue("basisWords").jsonObject
        val found = basisWords.entries.mapNotNull { (k, v) ->
            val wordsList = v.jsonArray.map { it.jsonPrimitive.content }
            if (wordsList.any { Units.hasWord(lower, it) }) Basis.fromString(k) else null
        }
        return if (found.size == 1) found[0] else Basis.unstated
    }

    fun checkRead(input: CheckInput): CheckResult {
        val chunk = input.chunk
        val note = input.note
        val hay = normWithMap(chunk.text)
        val taken = mutableMapOf<String, MutableSet<Int>>()
        val lines = mutableListOf<Line>()
        val dropped = mutableListOf<Dropped>()
        val places = mutableMapOf<String, Int>()

        for (w in input.answer) {
            val nq = normQuote(w.quote)
            if (nq.isEmpty()) {
                dropped.add(Dropped(reason = "bad_shape", quote = w.quote))
                continue
            }
            val found = allPlaces(hay.text, nq)
            if (found.isEmpty()) {
                dropped.add(Dropped(reason = "quote_not_in_note", quote = w.quote))
                continue
            }
            val used = taken.getOrPut(nq) { mutableSetOf() }
            val at = found.firstOrNull { it !in used } ?: found[0]
            used.add(at)

            val quoteStart = chunk.start + hay.map[at]
            val quoteEnd = chunk.start + hay.map[at + nq.length - 1] + 1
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

            val part = Part.fromString(w.part)
            val partsObj = parts.getValue("parts").jsonObject
            val sided = partsObj[w.part]?.jsonObject?.get("sided")?.jsonPrimitive?.content ?: "may"
            var side = Side.none
            if (sided != "never") {
                val e = Units.sideIn(quote)
                if (w.side != "none" && w.side == e) {
                    side = Side.fromString(e)
                } else if (e != "none") {
                    side = Side.fromString(e)
                }
            }

            val basis = basisIn(clauseText)
            var amount: Double? = null
            var inputText: String? = null
            var unit = LineUnit.none
            var nm: Long? = null
            var valueConfirmed: Boolean? = null

            if (basis != Basis.same_as_before) {
                val nums = Units.parseNumbers(quote)
                val distinct = nums.map { it.value }.toSet()
                if (nums.isNotEmpty() && distinct.size == 1 && !nums.any { it.ambiguous }) {
                    val n = nums[0]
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

            val line = Line(
                id = input.newId(),
                part = part,
                op = Op.fromString(w.op),
                side = side,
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
