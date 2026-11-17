package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.logic.ClauseDecision
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.ui.S
import kotlinx.serialization.json.JsonPrimitive

/** The pins of one fitting, worked out again on every change. Red pins block "Confirm lines". */
fun Core.pinsOf(ticketId: String, fittingId: String): List<PinView> {
    val f = workspace.value.fittings[ticketId]?.firstOrNull { it.id == fittingId } ?: return emptyList()
    if (f.readBy == "none") return emptyList()
    val live = f.lines.filter { it.status != LineStatus.rejected }
    // R6: a clause no live line covers, and not marked as a remark (16.A1 step 10).
    return f.review?.clauses.orEmpty()
        .filter { c -> c.decision == ClauseDecision.pending && live.none { l -> c.id in l.sourceClauseIds.orEmpty() || (l.quoteStart < c.end && c.start < l.quoteEnd) } }
        .filter { c -> f.noteText.substring(c.start, c.end).any { it.isLetterOrDigit() } }
        .map { c -> PinView("R6:${c.id}", "R6", c.id, true, S("pin.R6"), emptyList()) }
}

/** Stores one pin answer. */
fun Core.answerPin(ticketId: String, fittingId: String, pin: PinView, answer: String): Boolean = false

/** The second reader's state for the approval sheet and the version record. */
data class SecondReader(val word: String, val line: String)

fun Core.secondReaderState(ticketId: String): SecondReader {
    val s = shop
    if (s?.secondReader != true || !config.models("model_second_reader").isNotEmpty()) return SecondReader("off", S("s9.sr.off"))
    val f = workspace.value.fittingsOf(ticketId).lastOrNull { it.confirmed } ?: return SecondReader("off", S("s9.sr.off"))
    val status = (f.secondReader?.get("status") as? JsonPrimitive)?.content
    return when (status) {
        "agreed" -> SecondReader("agreed", S("s9.sr.agrees"))
        "differs" -> SecondReader("differs", S("s9.sr.differs", "n" to ((f.secondReader?.get("diffs") as? kotlinx.serialization.json.JsonArray)?.size ?: 1)))
        "failed" -> SecondReader("failed", S("s9.sr.failed"))
        "waiting" -> SecondReader("waiting", S("s9.sr.waiting"))
        else -> SecondReader("off", S("s9.sr.notChecked"))
    }
}
