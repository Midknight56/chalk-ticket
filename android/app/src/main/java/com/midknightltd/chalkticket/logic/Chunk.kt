package com.midknightltd.chalkticket.logic

import java.text.Normalizer
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** [manualReview]: cut at the 280 character limit with no comma or space to cut at; the reader shows it for manual
 *  review (R-40). */
data class Span(val text: String, val start: Int, val end: Int, val manualReview: Boolean = false)

/** Cutting the note into sentences, clauses and chunks (spec 6c, 16.A1 steps 1 and 2). */
object Chunk {
    private val limits get() = Shared.json("rules/limits.json")
    private val ops get() = Shared.json("rules/ops.json")
    private val parts get() = Shared.json("rules/parts.json")
    private val words get() = Shared.json("rules/words.json")

    private val opWords by lazy {
        ops.getValue("ops").jsonObject.values.flatMap {
            it.jsonObject.getValue("words").jsonArray.map { w -> w.jsonPrimitive.content }
        }
    }

    private val sideWords by lazy {
        val sw = words.getValue("sideWords").jsonObject
        listOf("left", "right", "both").flatMap { k ->
            sw.getValue(k).jsonArray.map { w -> w.jsonPrimitive.content }
        }
    }

    private val partWords by lazy {
        parts.getValue("parts").jsonObject.values.flatMap {
            it.jsonObject.getValue("words").jsonArray.map { w -> w.jsonPrimitive.content }
        }
    }

    fun normalizeNote(raw: String): String {
        val replaced = raw.replace(Regex("""\r\n?"""), "\n")
        val nfc = Normalizer.normalize(replaced, Normalizer.Form.NFC)
        return nfc.trim()
    }

    private fun isDigit(c: Char?): Boolean = c != null && c in '0'..'9'
    private fun isUpper(c: Char?): Boolean = c != null && c.lowercaseChar() != c && c.uppercaseChar() == c

    private fun isWhitespace(c: Char): Boolean = c.isWhitespace()

    private fun trimSpan(note: String, start0: Int, end0: Int): Span? {
        var start = start0
        var end = end0
        while (start < end && isWhitespace(note[start])) start++
        while (end > start && isWhitespace(note[end - 1])) end--
        return if (end > start) Span(note.substring(start, end), start, end) else null
    }

    private fun cutLong(note: String, s: Span): List<Span> {
        val max = limits.getValue("clauseMaxChars").jsonPrimitive.content.toInt()
        val out = mutableListOf<Span>()
        var start = s.start
        var forced = false
        while (s.end - start > max) {
            var cut = -1
            for (i in (start + max - 1) downTo (start + 1)) {
                if (note[i] == ',' || note[i] == ' ') {
                    cut = i
                    break
                }
            }
            var at = if (cut > start) cut + 1 else start + max
            // Never between the two UTF-16 units of one character (an emoji): step back one unit (R-40).
            if (cut <= start && note[at - 1].isHighSurrogate() && note[at].isLowSurrogate()) at--
            val piece = trimSpan(note, start, at)
            if (piece != null) out.add(if (cut > start) piece else piece.copy(manualReview = true))
            if (cut <= start) forced = true
            start = at
        }
        val rest = trimSpan(note, start, s.end)
        if (rest != null) out.add(if (forced) rest.copy(manualReview = true) else rest)
        return out
    }

    fun splitSentences(note: String): List<Span> {
        val out = mutableListOf<Span>()
        var start = 0
        fun push(end: Int) {
            val s = trimSpan(note, start, end)
            if (s != null) out.addAll(cutLong(note, s))
            start = end
        }

        var i = 0
        while (i < note.length) {
            val c = note[i]
            if (c == '\n') {
                push(i)
                start = i + 1
                i++
                continue
            }
            if (c == ';' || c == '!' || c == '?') {
                push(i + 1)
                i++
                continue
            }
            if (c == '.') {
                val prev = note.getOrNull(i - 1)
                val next = note.getOrNull(i + 1)
                if (isDigit(prev) && isDigit(next)) {
                    i++
                    continue
                }
                var j = i + 1
                while (j < note.length && (note[j] == ' ' || note[j] == '\t')) j++
                if (j >= note.length || (j > i + 1 && isUpper(note.getOrNull(j)))) {
                    push(i + 1)
                }
            }
            i++
        }
        push(note.length)
        return out
    }

    private fun startsNewClause(segment: String): Boolean {
        val lower = segment.lowercase()
        if (opWords.any { Units.hasWord(lower, it) }) return true
        if (sideWords.any { Units.hasWord(lower, it) }) return true
        return partWords.any { Units.hasWord(lower, it) } && Units.parseNumbers(segment).isNotEmpty()
    }

    private data class Cand(val at: Int, val after: Int)

    private fun clausesOf(note: String, s: Span): List<Span> {
        val text = s.text
        val cands = mutableListOf<Cand>()
        for (i in 0 until text.length) {
            if (text[i] == ',' && !(isDigit(text.getOrNull(i - 1)) && isDigit(text.getOrNull(i + 1)))) {
                cands.add(Cand(i + 1, i + 1))
            }
        }
        val rxAnd = Regex("""(?<![\p{L}\d])and(?![\p{L}\d])""", RegexOption.IGNORE_CASE)
        for (m in rxAnd.findAll(text)) {
            val matchIndex = m.range.first
            val before = text.substring(0, matchIndex).trimEnd().split(Regex("""\s+""")).lastOrNull()?.lowercase() ?: ""
            val after = text.substring(matchIndex + 3).trimStart().split(Regex("""[\s,.;]+""")).firstOrNull()?.lowercase() ?: ""
            val sideL = listOf("left", "l", "lt")
            val sideR = listOf("right", "r", "rt")
            if ((before in sideL && after in sideR) || (before in sideR && after in sideL)) continue
            if (before.matches(Regex("""^\d+$""")) && after.matches(Regex("""^\d+/\d+$"""))) continue
            cands.add(Cand(matchIndex + 3, matchIndex + 3))
        }
        cands.sortBy { it.at }
        val cuts = mutableListOf<Int>()
        for (k in cands.indices) {
            val c = cands[k]
            val next = if (k + 1 < cands.size) cands[k + 1].at else text.length
            val segment = text.substring(c.after, next)
            if (segment.isNotBlank() && startsNewClause(segment)) {
                cuts.add(c.at)
            }
        }
        val out = mutableListOf<Span>()
        var from = 0
        for (cut in cuts + listOf(text.length)) {
            val sp = trimSpan(note, s.start + from, s.start + cut)
            if (sp != null) out.add(sp)
            from = cut
        }
        return out
    }

    fun splitClauses(note: String): List<Span> {
        return splitSentences(note).flatMap { clausesOf(note, it) }
    }

    fun smallChunks(note: String): List<Span> {
        val s = splitSentences(note)
        val max = limits.getValue("clauseMaxChars").jsonPrimitive.content.toInt()
        val out = mutableListOf<Span>()
        var i = 0
        while (i < s.size) {
            val a = s[i]
            val b = s.getOrNull(i + 1)
            if (b != null && b.end - a.start <= max) {
                out.add(Span(note.substring(a.start, b.end), a.start, b.end))
                i += 2
            } else {
                out.add(a)
                i++
            }
        }
        return out
    }

    fun wholeChunk(note: String): List<Span> {
        return if (note.isNotEmpty()) listOf(Span(note, 0, note.length)) else emptyList()
    }
}
