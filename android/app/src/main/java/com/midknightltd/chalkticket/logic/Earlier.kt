package com.midknightltd.chalkticket.logic

import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Spec C line 1315: the {EARLIER} block of read.txt. "none", or up to 4 (small shape) or 12 (whole shape) lines of the
 * state before this fitting, one per row as `part op side amount unit`. First the lines whose part words (parts.json)
 * appear in the chunk, the newest of them when more match than the cap; then the newest others. Rows keep state order.
 * Web: shared/logic/earlier.ts. Both run shared/fixtures/earlier.json.
 */
object Earlier {
    data class Row(val part: String, val op: String, val side: String, val nm: Long?)

    private val limits get() = Shared.json("rules/limits.json")
    val SMALL: Int get() = limits.getValue("earlierSmall").jsonPrimitive.int
    val WHOLE: Int get() = limits.getValue("earlierWhole").jsonPrimitive.int

    private val partWords: Map<String, List<Regex>> by lazy {
        Shared.json("rules/parts.json").getValue("parts").jsonObject.mapValues { (_, v) ->
            v.jsonObject["words"]?.jsonArray.orEmpty().map { w ->
                Regex("""\b${Regex.escape(w.jsonPrimitive.content)}\b""", RegexOption.IGNORE_CASE)
            }
        }
    }

    private fun mentioned(part: String, chunk: String) = partWords[part].orEmpty().any { it.containsMatchIn(chunk) }

    fun text(lines: List<Row>, chunk: String, cap: Int, unit: LengthUnit): String {
        if (lines.isEmpty()) return "none"
        val picked = linkedSetOf<Int>()
        lines.indices.filter { mentioned(lines[it].part, chunk) }.takeLast(cap).forEach { picked += it }
        for (i in lines.indices.reversed()) { if (picked.size >= cap) break; picked += i }
        return lines.indices.filter { it in picked }.joinToString("\n") { i ->
            val l = lines[i]
            val amount = l.nm?.let { "${Units.showNm(it, unit).text} ${unit.word}" }
            listOfNotNull(l.part, l.op, l.side, amount).joinToString(" ")
        }
    }
}
