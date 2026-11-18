package com.midknightltd.chalkticket.logic

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The field score of spec 9g. A reading's lines are set against a golden note's labelled lines, place by place. Six
 * fields a line: part, op, side, amount, unit, basis. A field is right when it equals a labelled value (`part` and
 * `basis` list every value that counts). A missing line or an extra line counts all six wrong.
 */
object GoldenScore {
    const val FIELDS = 6

    /** One read line in the label's words. */
    data class Got(val part: String, val op: String, val side: String, val amount: Double?, val unit: String, val basis: String)

    data class Score(val right: Int, val total: Int) {
        /** Percent right, one decimal, rounded down (never above the truth). */
        val pct: Double get() = if (total == 0) 100.0 else Math.floor(right * 1000.0 / total) / 10.0
        operator fun plus(o: Score) = Score(right + o.right, total + o.total)
    }

    fun of(l: Line) = Got(l.part.name, l.op.name, l.side.name, l.amount, if (l.unit == LineUnit.`in`) "in" else l.unit.name, l.basis.name)

    fun score(got: List<Got>, want: JsonArray): Score {
        val n = maxOf(got.size, want.size)
        var right = 0
        for (i in 0 until n) {
            val g = got.getOrNull(i) ?: continue
            val w = want.getOrNull(i)?.jsonObject ?: continue
            if (g.part in list(w, "part")) right++
            if (g.op == text(w, "op")) right++
            if (g.side == text(w, "side")) right++
            if (g.amount == num(w["amount"])) right++
            if (g.unit == text(w, "unit")) right++
            if (g.basis in list(w, "basis")) right++
        }
        return Score(right, n * FIELDS)
    }

    private fun text(o: JsonObject, k: String) = (o[k] as? JsonPrimitive)?.contentOrNull
    private fun list(o: JsonObject, k: String): List<String> = when (val v = o[k]) {
        is JsonArray -> v.map { it.jsonPrimitive.content }
        is JsonPrimitive -> listOfNotNull(v.contentOrNull)
        else -> emptyList()
    }
    private fun num(e: JsonElement?): Double? = (e as? JsonPrimitive)?.takeIf { it.contentOrNull != null && !it.isString }?.doubleOrNull
}
