package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.logic.Allowance
import com.midknightltd.chalkticket.logic.AnswerInput
import com.midknightltd.chalkticket.logic.AnswerPin
import com.midknightltd.chalkticket.logic.Clause
import com.midknightltd.chalkticket.logic.ClauseDecision
import com.midknightltd.chalkticket.logic.Garment
import com.midknightltd.chalkticket.logic.KeySide
import com.midknightltd.chalkticket.logic.LengthUnit
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Pin
import com.midknightltd.chalkticket.logic.PinInput
import com.midknightltd.chalkticket.logic.PinResult
import com.midknightltd.chalkticket.logic.PinTicket
import com.midknightltd.chalkticket.logic.Pins
import com.midknightltd.chalkticket.logic.Answer
import com.midknightltd.chalkticket.logic.Shared
import com.midknightltd.chalkticket.logic.Units
import com.midknightltd.chalkticket.ui.S
import com.midknightltd.chalkticket.ui.partWord
import com.midknightltd.chalkticket.ui.opWord
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The shared pin rules run on one fitting (spec 6f): every pin of every line, the clause boxes, and the red count. */
fun Core.pinResult(ticketId: String, f: StoredFitting, w: Workspace = workspace.value): PinResult? {
    val t = w.tickets[ticketId] ?: return null
    if (f.readBy == "none") return null
    val earlier = w.fittingsOf(ticketId).filter { it.confirmed && it.seq < f.seq }.map { it.logic() }
    val allowances = t.allowances.mapNotNull { a ->
        runCatching { Allowance(Part.fromString(a.part), KeySide.fromString(a.side), a.amount, LengthUnit.parse(a.unit)) }.getOrNull()
    }
    return runCatching {
        Pins.pinsFor(
            PinInput(
                fitting = f.logic(),
                earlier = earlier,
                clauses = f.review?.clauses.orEmpty(),
                ticket = PinTicket(Garment.fromString(t.garment), allowances),
                shopUnit = unit,
            ),
        )
    }.getOrNull()
}

/** The pins as the review screen shows them. A clause box carries its clause id in [PinView.lineId]. */
fun Core.pinsOf(ticketId: String, fittingId: String): List<PinView> {
    val f = workspace.value.fittings[ticketId]?.firstOrNull { it.id == fittingId } ?: return emptyList()
    val r = pinResult(ticketId, f) ?: return emptyList()
    val out = mutableListOf<PinView>()
    for ((lineId, pins) in r.lines) for (p in pins) out += view(p, lineId, f)
    for ((clauseId, p) in r.clauses) out += view(p, clauseId, f).copy(rule = "R6")
    for (p in r.fitting) out += view(p, null, f)
    return out
}

/** Red pins left on the newest fitting while it is open. The out of date band is its own check. */
fun Core.openPinsIn(w: Workspace, ticketId: String): Int {
    val open = w.fittingsOf(ticketId).lastOrNull()?.takeIf { !it.confirmed } ?: return 0
    return pinResult(ticketId, open, w)?.red ?: 0
}

/**
 * Keeps each touched ticket's red pin count in step with its fittings. Called by every save, so no write path
 * can leave a stale count. Returns the workspace and the extra records to sync.
 */
internal fun Core.withPinCounts(w: Workspace, dirty: Array<out String>): Pair<Workspace, List<String>> {
    val touched = dirty.mapNotNull { d -> d.split('/').takeIf { it.size >= 2 && (it[0] == "fitting" || it[0] == "ticket") }?.get(1) }.toSet()
    var out = w
    val more = mutableListOf<String>()
    for (tid in touched) {
        val t = out.tickets[tid] ?: continue
        val n = openPinsIn(out, tid)
        if (n != t.openPins) {
            out = out.copy(tickets = out.tickets + (tid to t.copy(openPins = n)))
            more += "ticket/$tid"
        }
    }
    return out to more
}

private fun Core.view(p: Pin, lineId: String?, f: StoredFitting): PinView {
    val rule = p.rule.toString()
    val text = fill(S.takeIf { it.has("pin.$rule") }?.let { S("pin.$rule") } ?: pinWords(rule), p.vars)
    val answers = p.answers.map { id -> PinAnswer(id, answerLabel(id, p, lineId, f)) }
    return PinView("$rule:${lineId ?: "fitting"}", rule, lineId, p.colour == "red" || p.colour == "box", text, answers)
}

private fun pinWords(rule: String): String =
    Shared.json("rules/pins.json")["pins"]?.jsonObject?.get(rule)?.jsonObject?.get("text")?.jsonPrimitive?.content ?: rule

private fun fill(template: String, vars: Map<String, String>): String =
    vars.entries.fold(template) { s, (k, v) -> s.replace("{$k}", v) }

/** The words on one answer chip. Plain ids come from strings "ans.<id>"; ids with a value are built here. */
private fun Core.answerLabel(id: String, p: Pin, lineId: String?, f: StoredFitting): String {
    val head = id.substringBefore(':')
    val arg = id.substringAfter(':', "")
    val line = f.lines.firstOrNull { it.id == lineId }
    return when (head) {
        "op" -> opWord(arg)
        "target" -> arg.split('|').let { k -> listOfNotNull(partWord(k.getOrElse(0) { arg }), k.getOrNull(1)?.takeIf { it != "none" }?.let { S("side.$it") }).joinToString(" ") }
        "num" -> line?.let { Units.parseNumbers(it.quote).getOrNull(arg.toIntOrNull() ?: 0)?.text } ?: arg
        "place" -> p.vars[id] ?: line?.quote.orEmpty()
        // R27 chips (spec line 3274): "Whole part", "From knee", "Other".
        "extent" -> S(if (arg == "whole") "extent.whole" else if (arg == "knee") "extent.knee" else "extent.other")
        "scope" -> Shared.json("rules/pins.json")["scopeWords"]?.jsonObject?.get(if (arg == "total") "total_reduction" else arg)?.jsonPrimitive?.content ?: arg
        "use_finished" -> S("ans.finished", "amount" to (p.vars["finished"] ?: ""))
        "use_change" -> S("ans.change", "amount" to (p.vars["change"] ?: ""))
        else -> if (S.has("ans.$id")) fill(S("ans.$id"), p.vars) else id
    }
}


/**
 * Stores one pin answer with the shared answer logic. Answers that need a screen (edit a line, add a line) are
 * opened by the screen itself and never reach here.
 */
fun Core.answerPin(ticketId: String, fittingId: String, pin: PinView, answer: String): PinOutcome {
    usage.count("pin_answered")
    return answerPinRaw(ticketId, fittingId, pin, answer)
}

private fun Core.answerPinRaw(ticketId: String, fittingId: String, pin: PinView, answer: String): PinOutcome {
    val f = workspace.value.fittings[ticketId]?.firstOrNull { it.id == fittingId } ?: return PinOutcome.Failed
    val r = pinResult(ticketId, f) ?: return PinOutcome.Failed
    val raw: Pin = when {
        pin.rule == "R6" -> r.clauses[pin.lineId]
        pin.lineId == null -> r.fitting.firstOrNull { it.rule.toString() == pin.rule }
        else -> r.lines[pin.lineId]?.firstOrNull { it.rule.toString() == pin.rule }
    } ?: return PinOutcome.Failed
    val result = runCatching {
        Answer.applyAnswer(
            AnswerInput(
                fitting = f.logic(),
                pin = AnswerPin(raw.rule, raw.vars, raw.lineId ?: pin.lineId.takeIf { pin.rule != "R6" }, raw.clauseId ?: pin.lineId.takeIf { pin.rule == "R6" }),
                answer = answer,
                clauses = f.review?.clauses.orEmpty().map { Clause(it.id, it.start, it.end) },
                newId = { newId() },
            ),
        )
    }.getOrElse { return PinOutcome.Failed }
    result.ui?.let { return PinOutcome.Open(it) }
    val g = result.fitting
    val ok = updateFitting(ticketId, fittingId) { s ->
        val review = result.clauseDecision?.let { d ->
            s.review?.copy(clauses = s.review.clauses.map { c -> if (c.id == d.clauseId) c.copy(decision = ClauseDecision.remark) else c })
        } ?: s.review
        s.copy(lines = g.lines, remarks = g.remarks, removedKeys = g.removedKeys, asymOk = g.asymOk, review = review)
    }
    return if (ok) PinOutcome.Stored else PinOutcome.Failed
}

/** What one pin answer did: stored on the fitting, needs a screen opened (edit_line, add_line, approve, ...), or failed. */
sealed interface PinOutcome {
    data object Stored : PinOutcome
    data class Open(val ui: String) : PinOutcome
    data object Failed : PinOutcome
}

/** The second reader's state for the approval sheet and the version record. */
data class SecondReader(val word: String, val line: String)

/** [signal]: with it a waiting reading waits for the cloud (a busy model, a spent limit), as the ticket says. */
fun Core.secondReaderState(ticketId: String, signal: Boolean = online): SecondReader {
    val s = shop
    // T-37: with Device model only on, the second reader is off, as web S09 says.
    if (s?.secondReader != true || s.deviceOnly || config.models("model_second_reader").isEmpty()) return SecondReader("off", S("s9.sr.off"))
    val f = workspace.value.fittingsOf(ticketId).lastOrNull { it.confirmed } ?: return SecondReader("off", S("s9.sr.off"))
    val status = (f.secondReader?.get("status") as? JsonPrimitive)?.content
    val same = (f.secondReader?.get("sameModel") as? JsonPrimitive)?.content == "true"
    return when (status) {
        "agreed" -> SecondReader("agreed", if (same) S("s9.sr.sameModel") else S("s9.sr.matches"))
        "differs" -> SecondReader("differs", S("s9.sr.differs", "n" to ((f.secondReader?.get("diffs") as? JsonArray)?.size ?: 1)))
        "failed" -> SecondReader("failed", S("s9.sr.failed"))
        "waiting" -> SecondReader("waiting", when {
            f.secondReader["at"] == null -> S("s9.sr.notChecked")
            signal -> S("s10.sr", "state" to S("s6.waitingCloud"))
            else -> S("s9.sr.waiting")
        })
        "off" -> SecondReader("off", S("s9.sr.notAsked"))
        else -> SecondReader("off", S("s9.sr.notChecked"))
    }
}
