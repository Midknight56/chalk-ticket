package com.midknightltd.chalkticket.logic

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The ticket's words in English, built by code (spec 6m). Never from a model. */
object Sentences {
    private val parts get() = Shared.json("rules/parts.json")
    private val strings get() = Shared.json("rules/strings.en.json")

    fun fill(template: String, vars: Map<String, Any>): String {
        return template.replace(Regex("""\{(\w+)\}""")) { m ->
            val key = m.groupValues[1]
            vars[key]?.toString() ?: m.value
        }
    }

    fun whereOf(part: String, side: String): String {
        val p = parts.getValue("parts").jsonObject[part]?.jsonObject
        val shown = p?.getValue("shown")?.jsonPrimitive?.content ?: part
        val plural = p?.get("plural")?.let { if (it is JsonNull) null else it.jsonPrimitive.content }
        if (side == "left" || side == "right") return "$side $shown"
        if (side == "both" && plural != null) {
            val template = strings.getValue("sentence.both").jsonPrimitive.content
            return fill(template, mapOf("plural" to plural))
        }
        return shown
    }

    fun amountOf(nm: Long, unit: LengthUnit): String {
        val s = Units.showNm(nm, unit)
        val aboutStr = strings.getValue("sentence.about").jsonPrimitive.content
        val about = if (s.approx && !s.text.startsWith("less")) aboutStr else ""
        return "${about}${s.text} ${unit.word}"
    }

    fun sentenceFor(l: StateLine): String {
        val where = whereOf(l.part.name, l.side.name)
        val lengthUnit = when (l.unit) {
            LineUnit.cm -> LengthUnit.CM
            LineUnit.`in` -> LengthUnit.IN
            LineUnit.none -> null
        }
        val amount = if (l.nm != null && lengthUnit != null) amountOf(l.nm, lengthUnit) else ""
        val key = when {
            l.kind == EntryKind.finished -> "sentence.finished"
            l.op == Op.move && amount.isNotEmpty() -> "sentence.moveBy"
            else -> "sentence.${l.op.name}"
        }
        val p = parts.getValue("parts").jsonObject[l.part.name]?.jsonObject
        val shown = p?.getValue("shown")?.jsonPrimitive?.content ?: l.part.name
        val rawTemplate = strings.getValue(key).jsonPrimitive.content
        val template = if (l.side == Side.both && where != shown) {
            rawTemplate.replace("the {where}", "{where}")
        } else {
            rawTemplate
        }
        val text = fill(template, mapOf("where" to where, "amount" to amount))
        return if (!l.remark.isNullOrBlank()) "$text (${l.remark})" else text
    }
}
