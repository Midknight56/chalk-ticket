package com.midknightltd.chalkticket.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import com.midknightltd.chalkticket.data.SheetLine
import com.midknightltd.chalkticket.logic.EntryKind
import com.midknightltd.chalkticket.logic.LengthUnit
import com.midknightltd.chalkticket.logic.LineUnit
import com.midknightltd.chalkticket.logic.Shared
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.chalkticket.logic.Units
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// Design batch (build/DESIGN-BRIEF-MOBBIN-2026-11-18.md): layout patterns only. Colours come from Tokens (the
// spec's palette); nothing is grey. Web has the same parts in web/src/ui/parts.tsx and theme.css.

/**
 * The ticket state as a pill with an icon and a word (redesign of 24 Nov 2026): Ready is leaf green with a check, To approve
 * is tape yellow with an arrow, Approved has a 2 dp ink edge and a double check, Draft has a dashed edge and a pencil.
 */
@Composable
fun StatusPill(state: String) {
    val pill = RoundedCornerShape(percent = 50)
    val (bg, fg, icon) = when (state) {
        "ready", "picked_up" -> Triple(Tokens.leafSoft, Tokens.leaf, "check")
        "fitted" -> Triple(Tokens.tape, Tokens.onTape, "arrow_forward")
        "read" -> Triple(Tokens.tape, Tokens.onTape, null)
        "approved" -> Triple(Tokens.card, Tokens.ink, "done_all")
        "in_work" -> Triple(Tokens.threadSoft, Tokens.thread, null)
        "cancelled" -> Triple(Tokens.card, Tokens.pinRed, null)
        else -> Triple(Color.Transparent, Tokens.ink, "edit")
    }
    val edge: Color? = when (state) {
        "approved" -> Tokens.ink
        "cancelled" -> Tokens.pinRed
        else -> null
    }
    val dashed = state != "ready" && state != "picked_up" && state != "fitted" && state != "read" && state != "approved" && state != "in_work" && state != "cancelled"
    Row(
        Modifier
            .testTag("pill:$state")
            .defaultMinSize(minHeight = Tokens.pill)
            .background(bg, pill)
            .then(if (edge != null) Modifier.border(Tokens.outline, edge, pill) else Modifier)
            .then(if (dashed) Modifier.drawBehind {
                val w = Tokens.rule.toPx()
                drawRoundRect(
                    color = Tokens.inkSoft,
                    topLeft = Offset(w / 2, w / 2),
                    size = Size(size.width - w, size.height - w),
                    cornerRadius = CornerRadius(size.height / 2),
                    style = Stroke(width = w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(Tokens.dashOn.toPx(), Tokens.dashOff.toPx()))),
                )
            } else Modifier)
            .padding(start = if (icon != null) Tokens.inner else Tokens.gap, end = Tokens.gap, top = Tokens.small, bottom = Tokens.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Tokens.small),
    ) {
        if (icon != null) AppIcon(icon, tint = fg, size = Type.iconSizeChip)
        Text(S("state.$state"), style = Type.chip.copy(color = fg), maxLines = 2)
    }
}

/**
 * The customer copy's fixed words in one language (spec 16.A6): the table head, part, work and side names and the
 * fixed lines. English from the shared English files, Spanish and French from strings.es.json and strings.fr.json,
 * the same as web's data/copy.ts DICT.
 */
class CopyDict(val fields: Map<String, String>, val parts: Map<String, String>, val ops: Map<String, String>, val sides: Map<String, String>, val fixed: Map<String, String>, val reviewed: Boolean = true,
    private val datePattern: String? = null, private val weekdays: List<String> = emptyList(), private val months: List<String> = emptyList()) {
    /**
     * The due date in this language: the short weekday, the day and the short month from the language's own lists
     * ("jue, 19 nov", "jeu. 19 nov."), as web's copyDate and the iPhone. English keeps the app's date.
     */
    fun date(iso: String): String {
        val day = runCatching { java.time.LocalDate.parse(iso.take(10)) }.getOrNull()
        if (datePattern == null || months.size != 12 || weekdays.size != 7 || day == null) return dayText(iso)
        return datePattern.replace("{weekday}", weekdays[day.dayOfWeek.value - 1]).replace("{d}", day.dayOfMonth.toString()).replace("{month}", months[day.monthValue - 1])
    }

    data class Row(val part: String, val op: String, val side: String, val amount: String, val warning: String?)

    /** One table row per line; the warning is the tailor's cut choice for a shortened line ("cut" or "turn_up"). */
    fun rows(lines: List<SheetLine>, cutChoice: (String) -> String?): List<Row> = lines.map { s ->
        val l = s.line
        val unit = when (l.unit) { LineUnit.cm -> LengthUnit.CM; LineUnit.`in` -> LengthUnit.IN; LineUnit.none -> null }
        Row(
            part = parts[l.part.name] ?: l.part.name,
            op = if (l.kind == EntryKind.finished) fields["finished"] ?: "" else ops[l.op.name] ?: l.op.name,
            side = if (l.side == Side.none) "" else sides[l.side.name] ?: l.side.name,
            amount = if (l.nm != null && unit != null) Units.amountText(l.nm, unit) else "",
            warning = when (cutChoice(s.key)) { "cut" -> fixed["cut"]; "turn_up" -> fixed["turn_up"]; else -> null },
        )
    }

    companion object {
        private fun words(o: JsonObject?, inner: String? = null): Map<String, String> = o?.mapValues { (_, v) ->
            if (inner == null) v.jsonPrimitive.content else v.jsonObject.getValue(inner).jsonPrimitive.content
        } ?: emptyMap()

        fun of(lang: String): CopyDict = if (lang == "en") en else {
            val j = Shared.json("rules/strings.$lang.json")
            CopyDict(words(j["fields"]?.jsonObject), words(j["parts"]?.jsonObject), words(j["ops"]?.jsonObject), words(j["sides"]?.jsonObject), words(j["fixed"]?.jsonObject),
                reviewed = j["reviewed"]?.jsonPrimitive?.content == "true",
                datePattern = j["date"]?.jsonPrimitive?.content, weekdays = j["weekdays"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty(),
                months = j["months"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty())
        }

        private val en by lazy {
            CopyDict(
                // The same English heads as web's data/copy.ts.
                mapOf("part" to "Part", "action" to "Work", "side" to "Side", "amount" to "Amount", "change" to "Change", "finished" to "Finished"),
                words(Shared.json("rules/parts.json")["parts"]?.jsonObject, "shown"),
                words(Shared.json("rules/ops.json")["ops"]?.jsonObject, "shown"),
                mapOf("left" to S("side.left"), "right" to S("side.right"), "both" to S("side.both"), "none" to ""),
                listOf("cut", "turn_up", "title", "number", "ready", "notApproved", "deviceTimeout", "typeExplanation").associateWith { S("fixed.$it") },
            )
        }
    }
}
