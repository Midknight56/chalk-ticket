package com.midknightltd.chalkticket.ui

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.answerPin
import com.midknightltd.chalkticket.data.PinOutcome
import com.midknightltd.chalkticket.data.pinsOf
import com.midknightltd.chalkticket.logic.Basis
import com.midknightltd.chalkticket.logic.LengthUnit
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.LineUnit
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Scope
import com.midknightltd.chalkticket.logic.Shared
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.chalkticket.logic.StateLogic
import com.midknightltd.chalkticket.logic.Units
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// ---- S6. Review lines ----

@Composable
fun ReviewScreen(core: Core, nav: Nav, id: String, fittingId: String) {
    val w by core.workspace.collectAsState()
    val reads by core.reads.collectAsState()
    val proposals by core.proposals.collectAsState()
    val view = LocalView.current
    val f = w.fittings[id]?.firstOrNull { it.id == fittingId } ?: run { nav.back(); return }
    val progress = reads[id]?.takeIf { it.fittingId == fittingId }
    var showDropped by remember { mutableStateOf(false) }
    val pins = core.pinsOf(id, fittingId)
    val seenPins = remember(fittingId) { mutableSetOf<String>() }
    val readOn = progress?.running == true
    androidx.compose.runtime.LaunchedEffect(pins.map { it.id }, readOn) {
        // An unread part (R6) is not shown while a read runs, so it is not counted then.
        for (p in pins) if (!(readOn && p.rule == "R6") && seenPins.add("${p.lineId}|${p.rule}|${p.id}")) core.usage.count("pin_shown")
    }
    val live = f.lines.filter { it.status != LineStatus.rejected }
    val full = f.lines.size >= com.midknightltd.chalkticket.data.LINES_PER_FITTING
    val redLeft = pins.count { it.red }
    // While a read runs no part of the note is unread yet: no boxed parts and no count. They show the moment it ends,
    // stops or fails.
    val boxed = if (readOn) emptyList() else pins.filter { it.rule == "R6" }
    val canConfirm = !f.confirmed && !readOn && redLeft == 0 && (live.isNotEmpty() || f.remarks.isNotEmpty())
    // One tap on a pin answer: stored by the shared answer rules, or the screen the answer needs.
    val answer: (com.midknightltd.chalkticket.data.PinView, String) -> Unit = { pin, a ->
        val lineId = pin.lineId.takeIf { pin.rule != "R6" }
        when (val r = if (a == "type_amount" || a == "edit") PinOutcome.Open("edit_line") else core.answerPin(id, fittingId, pin, a)) {
            PinOutcome.Stored -> view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            PinOutcome.Failed -> Unit
            is PinOutcome.Open -> when (r.ui) {
                "edit_line", "edit_cloth" -> nav.go(Route.LineEdit(id, fittingId, lineId))
                "add_line" -> nav.go(Route.LineEdit(id, fittingId, clauseId = pin.lineId.takeIf { pin.rule == "R6" }))
                "approve" -> nav.go(Route.Approve(id))
                "new_fitting" -> nav.go(Route.Note(id))
                else -> nav.go(Route.Ticket(id))
            }
        }
    }
    // The model chip on this screen names where these lines came from, not what the phone could use.
    val bar = barState(core, nav).let { b -> readSourceWords(live.map { it.origin.name }.toSet())?.let { b.copy(model = it) } ?: b }
    Screen(S("s6.title"), bar, onBack = { nav.back() }, tag = "S6",
        footer = if (f.confirmed) null else ({
            if (!readOn) Text(S("s6.footer", "lines" to live.size, "pins" to redLeft, "dropped" to f.dropped.size), style = Type.small, modifier = Modifier.testTag("s6:footer"))
            if (f.dropped.isNotEmpty()) LinkButton(S("s6.droppedTitle") + " (${f.dropped.size})", { showDropped = !showDropped })
            // 16.A15 S6: the 40 line cap. "Add line" is off and the screen says why.
            if (full) Text(S("s6.cap"), style = Type.label.copy(color = Tokens.pinRed), modifier = Modifier.testTag("s6:cap"))
            // "Read again" (spec S6): reads the same note again; the new lines wait for "Use new lines" (16.A1 step 12).
            // Its own row, so no word wraps at font 2.0.
            if (f.noteText.isNotBlank() && !readOn) PaperButton(S("s6.readAgain"), { core.readAgain(id, fittingId) }, Modifier.fillMaxWidth())
            ButtonRow {
                PaperButton(S("s6.addLine"), { nav.go(Route.LineEdit(id, fittingId)) }, Modifier.weight(1f), enabled = !full, icon = "add")
                TapeButton(S("s6.confirm"), { if (core.confirmLines(id, fittingId)) nav.back() }, Modifier.weight(1f), enabled = canConfirm)
            }
        })) {
        // R-40: part of this note was cut by force at a long word, so the person checks it by hand.
        if (needsManualReview(f.noteText)) Band(S("s6.manualReview"), Modifier.testTag("manual-review"), red = false)
        if (readOn) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                Text(S("s6.reading", "i" to progress!!.part, "n" to progress.of), style = Type.bodyStrong, modifier = Modifier.weight(1f).testTag("s6:reading"))
                PaperButton(S("s6.stop"), { core.stopReading(id) })
            }
        }
        if (progress?.waitingCloud == true) Band(S("s6.waitingCloud"), red = false)
        if (!f.confirmed && !readOn && core.restOf(fittingId) != null) {
            TapeButton(S("s6.readRest"), { core.readRest(id, fittingId) }, Modifier.fillMaxWidth(), tag = "s6:readRest")
        }
        if (!f.confirmed && !readOn && proposals.containsKey(fittingId)) {
            TapeButton(S("s6.useNew"), { core.useNewLines(id, fittingId) }, Modifier.fillMaxWidth())
        }
        if (progress != null && !readOn && progress.signalLostParts > 0) {
            Band(S("s6.signalLost", "n" to progress.signalLostParts)) { PaperButton(S("common.tryAgain"), { core.readNote(id, f.noteText) }) }
        }
        if (progress?.lastFailure != null && !readOn && progress.signalLostParts == 0 &&
            (live.isEmpty() || progress.lastFailure == com.midknightltd.hybridkit.core.FailureKind.DEVICE_MISSING)) {
            when (progress.lastFailure) {
                // Spec 5c: the phone has read all it can for now. The cloud for this note (not in Device model only),
                // or lines by hand.
                com.midknightltd.hybridkit.core.FailureKind.DEVICE_QUOTA -> {
                    Band(failureText(progress.lastFailure))
                    ButtonRow {
                        if (core.cloudState() == com.midknightltd.hybridkit.base.CloudState.ON) {
                            PaperButton(S("s6.useCloud"), { core.readInCloud(id, fittingId) }, Modifier.weight(1f))
                        }
                        PaperButton(S("s5.byHand"), { nav.go(Route.LineEdit(id, fittingId)) }, Modifier.weight(1f))
                    }
                }
                // Spec 5c: the model is gone. "Open" goes to S0; lines by hand stay possible.
                com.midknightltd.hybridkit.core.FailureKind.DEVICE_MISSING -> {
                    val gate by core.gate.state.collectAsState()
                    if (gate is com.midknightltd.hybridkit.gate.GateState.Ready || gate == com.midknightltd.hybridkit.gate.GateState.Missing) {
                        Band(failureText(progress.lastFailure)) { PaperButton(S("s15.open"), { nav.go(Route.Gate) }) }
                    } else ReadModelNotice(core, gate)
                }
                else -> Band(failureText(progress.lastFailure)) { PaperButton(S("common.tryAgain"), { core.readNote(id, f.noteText) }) }
            }
        }
        if (f.confirmed) Text(S("s6.locked"), style = Type.label.copy(color = Tokens.leaf))
        NoteWithQuotes(f.noteText, live.map { it.quoteStart until it.quoteEnd }, boxed.mapNotNull { p -> f.review?.clauses?.firstOrNull { it.id == p.lineId }?.let { it.start until it.end } })
        if (!readOn && live.isEmpty() && f.readBy != "manual" && f.readBy != "none" && progress?.lastFailure == null) Text(S("s6.empty"), style = Type.body)
        for (p in boxed) {
            val c = f.review?.clauses?.firstOrNull { it.id == p.lineId } ?: continue
            PaperCard(tag = "box:${c.id}") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    PinMark(true)
                    Text(S("pin.R6"), style = Type.label.copy(color = Tokens.pinRed))
                }
                Text("“${f.noteText.substring(c.start, c.end).trim()}”", style = Type.small)
                if (!f.confirmed) ButtonRow {
                    PaperButton(S("s6.addLine"), { answer(p, "add_line") }, Modifier.weight(1f), enabled = !full, icon = "add")
                    PaperButton(S("s6.remark"), { answer(p, "remark") }, Modifier.weight(1f))
                }
            }
        }
        if (showDropped) PaperCard(tag = "dropped") {
            Text(S("s6.droppedTitle"), style = Type.label)
            for (d in f.dropped) Text("“${d.quote}” · ${S("s6.dropped.${d.reason}")}", style = Type.small)
        }
        for (l in f.lines) {
            LineCard(core, l, pins.filter { it.lineId == l.id && it.rule != "R6" }, locked = f.confirmed,
                onEdit = { nav.go(Route.LineEdit(id, fittingId, l.id)) },
                onRemove = { core.rejectLine(id, fittingId, l.id) },
                onAnswer = { pin, answer -> answer(pin, answer) })
        }
        for (p in pins.filter { it.lineId == null && it.rule != "R6" }) PinBox(p, f.confirmed) { a -> answer(p, a) }
    }
}

fun failureText(kind: com.midknightltd.hybridkit.core.FailureKind?): String = when (kind) {
    com.midknightltd.hybridkit.core.FailureKind.RATE_LIMITED -> S("err.quota")
    com.midknightltd.hybridkit.core.FailureKind.SERVER_BUSY -> S("err.quota")
    com.midknightltd.hybridkit.core.FailureKind.OFFLINE -> S("s6.waitingCloud")
    com.midknightltd.hybridkit.core.FailureKind.APP_CHECK -> S("err.appCheck") // spec C 5c
    // Spec 5c "Other failures": each says its own sentence.
    com.midknightltd.hybridkit.core.FailureKind.TIMEOUT -> S("err.timeout")
    com.midknightltd.hybridkit.core.FailureKind.DEVICE_BUSY -> S("err.deviceBusy")
    com.midknightltd.hybridkit.core.FailureKind.DEVICE_QUOTA -> S("err.deviceQuota")
    com.midknightltd.hybridkit.core.FailureKind.DEVICE_MISSING -> S("err.deviceMissing")
    // An error is never shown as "nothing was read": s6.empty is only for a read that worked and found no lines.
    else -> S("s6.readFailed")
}

@Composable
private fun LineCard(
    core: Core,
    l: Line,
    pins: List<com.midknightltd.chalkticket.data.PinView>,
    locked: Boolean,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onAnswer: (com.midknightltd.chalkticket.data.PinView, String) -> Unit,
) {
    val rejected = l.status == LineStatus.rejected
    val ink = if (rejected) Tokens.ink.copy(alpha = 0.5f) else Tokens.ink
    val strike = if (rejected) TextDecoration.LineThrough else TextDecoration.None
    PaperCard(tag = "line:${l.id}") {
        // The words and the tag are two items of one row: at a large size the tag drops under the words as a whole.
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Tokens.inner),
            horizontalArrangement = Arrangement.spacedBy(Tokens.inner),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(listOf(partWord(l.part.name), opWord(l.op.name), if (l.side != Side.none) S("side.${l.side.name}") else null).filterNotNull().joinToString(" · "),
                    style = Type.heading.copy(color = ink, textDecoration = strike))
                val amount = l.amount?.let { a -> l.inputText ?: trimNumber(a) }
                if (amount != null) Text(listOfNotNull(amount, if (l.unit != LineUnit.none) S("ans.unit_${l.unit.name}") else null).joinToString(" "), style = Type.amount.copy(color = ink, textDecoration = strike))
                if (l.basis != Basis.unstated && l.basis != Basis.total) Text(S("s6.basis.${l.basis.name}"), style = Type.small)
            }
            when (l.origin) {
                LineOrigin.device -> SourceChip(AnswerSide.DEVICE)
                LineOrigin.cloud -> SourceChip(AnswerSide.CLOUD)
                LineOrigin.manual -> SourceChip(AnswerSide.MANUAL)
                LineOrigin.unknown -> SourceChip(AnswerSide.UNKNOWN)
            }
        }
        if (l.quote.isNotBlank()) Text("“${l.quote}”", style = Type.small.copy(textDecoration = strike))
        for (p in pins) PinBox(p, locked) { onAnswer(p, it) }
        if (!locked && !rejected) {
            // At a large text size the two buttons stack, so neither word breaks inside itself.
            val big = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
            @Composable fun Edit(m: Modifier) = PaperButton(S("common.edit"), onEdit, m, tag = "edit:${l.id}", icon = "edit")
            @Composable fun Remove(m: Modifier) = PaperButton(S("common.remove"), onRemove, m, danger = true, tag = "remove:${l.id}", icon = "delete")
            if (big) Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) { Edit(Modifier.fillMaxWidth()); Remove(Modifier.fillMaxWidth()) }
            else Row(horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) { Edit(Modifier.weight(1f)); Remove(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun PinBox(p: com.midknightltd.chalkticket.data.PinView, locked: Boolean, onAnswer: (String) -> Unit) {
    // The bottom pad keeps the answer chips 12 or more from the buttons under the box.
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.inner), modifier = Modifier.testTag("pin:${p.rule}").padding(bottom = if (locked) Tokens.none else Tokens.inner)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Tokens.inner)) {
            PinMark(p.red)
            Text(p.text, style = Type.label.copy(color = if (p.red) Tokens.pinRed else Tokens.thread), modifier = Modifier.weight(1f))
        }
        if (!locked) FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            for (a in p.answers) ChoiceChip(a.label, false, { onAnswer(a.id) }, tag = "${p.rule}:${a.id}")
        }
    }
}

fun partWord(p: String): String = runCatching { Shared.json("rules/parts.json").getValue("parts").jsonObject.getValue(p).jsonObject.getValue("shown").jsonPrimitive.content }.getOrDefault(p)
    .replaceFirstChar { it.uppercase() }
fun opWord(o: String): String = S("sentence.$o").substringBefore(" the").substringBefore(":").trim().ifEmpty { o }
fun scopeWord(s: String): String =
    Shared.json("rules/pins.json")["scopeWords"]?.jsonObject?.get(s)?.jsonPrimitive?.content ?: s
fun trimNumber(d: Double): String = if (d == Math.floor(d)) d.toLong().toString() else d.toString()

// ---- S7. Line editor ----

@Composable
fun LineEditScreen(core: Core, nav: Nav, id: String, fittingId: String, lineId: String?, clauseId: String?) {
    val w = core.workspace.value
    val t = w.tickets[id] ?: run { nav.back(); return }
    val f = w.fittings[id]?.firstOrNull { it.id == fittingId } ?: run { nav.back(); return }
    val old = lineId?.let { lid -> f.lines.firstOrNull { it.id == lid } }
    val clause = clauseId?.let { c -> f.review?.clauses?.firstOrNull { it.id == c } }
    val garmentParts = remember(t.garment) {
        runCatching { Shared.json("rules/garments.json").getValue("garments").jsonObject.getValue(t.garment).jsonObject.getValue("parts").jsonArray.map { it.jsonPrimitive.content } }
            .getOrDefault(Part.entries.map { it.name })
            .let { if ("other" in it) it else it + "other" }
    }
    var part by rememberSaveable { mutableStateOf(old?.part?.name) }
    var op by rememberSaveable { mutableStateOf(old?.op?.name) }
    var side by rememberSaveable { mutableStateOf(old?.side?.name ?: "none") }
    var amount by rememberSaveable { mutableStateOf(old?.inputText ?: old?.amount?.let { trimNumber(it) } ?: "") }
    var unit by rememberSaveable { mutableStateOf(old?.unit?.takeIf { it != LineUnit.none }?.name) }
    var basis by rememberSaveable { mutableStateOf(old?.basis?.takeIf { it != Basis.unstated }?.name ?: "total") }
    var cloth by rememberSaveable { mutableStateOf("") }
    var clothUnit by rememberSaveable { mutableStateOf(core.unit.word) }
    var remark by rememberSaveable { mutableStateOf(old?.remark ?: "") }
    // 16.A2 Taper: "Taper from" (whole part, from knee, or other text) and "Measured as".
    var extent by rememberSaveable { mutableStateOf(old?.extent ?: "") }
    var extentOther by rememberSaveable { mutableStateOf(!old?.extent.isNullOrEmpty() && old?.extent != "whole" && old?.extent != "knee") }
    var scope by rememberSaveable { mutableStateOf(old?.measurementScope?.name) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val sided = part?.let { StateLogic.sidedOf(Part.fromString(it)) } ?: "may"
    val quote = old?.quote ?: clause?.let { f.noteText.substring(it.start, it.end).trim() } ?: ""
    // Spec amounts: a value that is not a whole number of nm shows its rounded value and needs "Use this value" (as web
    // S07LineEditor). The tap is kept for this exact amount and unit; a model line that was not confirmed starts without it.
    var ackFor by rememberSaveable {
        mutableStateOf(if (old != null && old.valueConfirmed != false && old.unit != LineUnit.none) "${old.inputText ?: old.amount?.let { trimNumber(it) }}|${old.unit.name}" else "")
    }
    val typed = if (amount.isBlank()) null else (Units.parseAmountField(amount) as? com.midknightltd.chalkticket.logic.FieldResult.Ok)?.value
    val unitNow = unit
    val conv = if (typed != null && unitNow != null) Units.nmOf(typed, LengthUnit.parse(unitNow)) else null
    val rounded = conv?.takeIf { !it.exact }?.nm
    val acked = rounded == null || ackFor == "${amount.trim()}|$unitNow"
    fun save(addToNote: Boolean = false) {
        val e = mutableMapOf<String, String>()
        val parsed = if (amount.isBlank()) null else (Units.parseAmountField(amount) as? com.midknightltd.chalkticket.logic.FieldResult.Ok)?.value
        if (part == null) e["part"] = S("s7.part")
        if (op == null) e["op"] = S("s7.do")
        val needsAmount = op != null && StateLogic.isMeasured(StateLogic.familyOf(Op.fromString(op!!))) && basis != "same_as_before"
        if (needsAmount && amount.isBlank()) e["amount"] = S("s7.err.amount")
        if (amount.isNotBlank() && parsed == null) e["amount"] = S("s7.err.number")
        if (amount.isNotBlank() && unit == null) e["unit"] = S("s7.err.unit")
        if (sided == "must" && side == "none") e["side"] = S("s7.err.side")
        errors = e
        if (e.isNotEmpty() || !acked) return
        val value = parsed
        val u = unit?.let { LengthUnit.parse(it) }
        val nm = if (value != null && u != null) Units.nmOf(value, u).nm else null
        val line = Line(
            id = old?.id ?: core.newId(), part = Part.fromString(part!!), op = Op.fromString(op!!), side = Side.fromString(side),
            amount = value?.let { it.num.toDouble() / it.den }, inputText = amount.ifBlank { null }, valueConfirmed = true, nm = nm,
            unit = unit?.let { LineUnit.fromString(it) } ?: LineUnit.none, basis = Basis.fromString(basis),
            quote = quote, quoteStart = old?.quoteStart ?: clause?.start ?: 0, quoteEnd = old?.quoteEnd ?: clause?.end ?: 0,
            remark = remark.ifBlank { null }?.take(120), sourceClauseIds = old?.sourceClauseIds ?: clause?.let { listOf(it.id) },
            unitConfirmed = true, status = if (old == null) LineStatus.confirmed else LineStatus.edited,
            origin = old?.origin ?: LineOrigin.manual,
            // 16.A2: only a taper has an extent and scope; an edit keeps them.
            extent = if (op == "taper") extent.trim().ifEmpty { null }?.take(120) else null,
            measurementScope = if (op == "taper") scope?.let { Scope.valueOf(it) } else null,
        )
        if (cloth.isNotBlank()) (Units.parseAmountField(cloth) as? com.midknightltd.chalkticket.logic.FieldResult.Ok)?.value?.let { v ->
            core.updateTicket(id) { tk -> tk.copy(allowances = (tk.allowances.filter { a -> !(a.part == part && a.side == side) } +
                com.midknightltd.chalkticket.data.TicketAllowance(part!!, if (side == "both") "none" else side, v.num.toDouble() / v.den, clothUnit)).take(20)) }
        }
        if (core.upsertLine(id, fittingId, line) && (!addToNote || core.addToNote(id, fittingId, line.id))) nav.back()
    }
    Screen(S("s7.title"), barState(core, nav), onBack = { nav.back() }, tag = "S7",
        // With the keyboard up on a short phone, Save stays in sight.
        keyboardAction = { TapeButton(S("common.save"), { save() }, Modifier.fillMaxWidth(), enabled = acked) },
        footer = {
            val pinned = LocalActionPinned.current
            ButtonRow {
                PaperButton(S("common.cancel"), { nav.back() }, Modifier.weight(1f))
                if (!pinned) TapeButton(S("common.save"), { save() }, Modifier.weight(1f), enabled = acked)
            }
            // 16.A15 S7: a line with no note source can put its instruction in the note, linked.
            if (quote.isBlank()) PaperButton(S("s7.addToNote"), { save(addToNote = true) }, Modifier.fillMaxWidth(), enabled = acked)
        }) {
        if (quote.isNotBlank()) PaperCard { Text(S("s7.quote"), style = Type.small); Text("“$quote”", style = Type.body) }
        SectionTitle(S("s7.part"))
        ChipGroup(garmentParts, part, { partWord(it) }, "part") { part = it }
        errors["part"]?.let { ErrorLine(S("s7.part")) }
        SectionTitle(S("s7.do"))
        ChipGroup(Op.entries.map { it.name }.filter { it != "cancel" }, op, { opWord(it) }, "op") { op = it }
        errors["op"]?.let { ErrorLine(S("s7.do")) }
        if (sided != "never") {
            SectionTitle(S("s7.side"))
            ChipGroup(listOf("left", "right", "both", "none"), side, { S("side.$it") }, "side") { side = it }
            errors["side"]?.let { ErrorLine(it) }
        }
        InkField(amount, { amount = it.take(12) }, S("s7.amount"), error = errors["amount"], keyboard = KeyboardOptions(keyboardType = KeyboardType.Text), style = Type.amount, tag = "amount")
        if (op == "taper") {
            SectionTitle(S("s7.extent"))
            ChipGroup(listOf("whole", "knee", "other"), if (extentOther) "other" else extent.ifEmpty { null }, { S("extent.$it") }, "extent") {
                if (it == "other") { extentOther = true; if (extent == "whole" || extent == "knee") extent = "" } else { extentOther = false; extent = it }
            }
            if (extentOther) InkField(extent, { extent = it.take(120) }, S("s7.extent"), tag = "extent")
            SectionTitle(S("s7.scope"))
            ChipGroup(Scope.entries.map { it.name }, scope, { scopeWord(it) }, "scope") { scope = it }
        }
        SectionTitle(S("s7.unit"))
        val units = if (core.unit == LengthUnit.IN) listOf("in", "cm") else listOf("cm", "in")
        ChipGroup(units, unit, { it }, "unit") { unit = it }
        errors["unit"]?.let { ErrorLine(it) }
        if (rounded != null && unitNow != null) PaperCard {
            Text(S("sentence.about") + Units.showNm(rounded, LengthUnit.parse(unitNow)).text + " " + unitNow, style = Type.body)
            PaperButton(S("s7.useValue"), { ackFor = "${amount.trim()}|$unitNow" }, Modifier.fillMaxWidth(), enabled = !acked)
        }
        SectionTitle(S("s7.basis"))
        ChipGroup(listOf("total", "additional", "finished", "same_as_before"), basis, { S("s7.basis.$it") }, "basis") { basis = it }
        if (op == "let_out" || op == "lengthen") {
            InkField(cloth, { cloth = it.take(12) }, S("s7.cloth"), style = Type.amount, tag = "cloth")
            ChipGroup(listOf("cm", "in"), clothUnit, { it }, "clothUnit") { clothUnit = it }
        }
        InkField(remark, { remark = it.take(120) }, S("s7.remark"), helper = "${remark.length} / 120")
    }
}

@Composable
private fun ChipGroup(items: List<String>, selected: String?, label: (String) -> String, tag: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.gap), modifier = Modifier.fillMaxWidth()) {
        for (i in items) ChoiceChip(label(i), selected == i, { onPick(i) }, tag = "$tag:$i")
    }
}

@Composable
private fun ErrorLine(text: String) = Text(text, style = Type.small.copy(color = Tokens.pinRed))

/** R-40: the note holds a word the reader had to cut by force (no space or comma within 280 characters). */
fun needsManualReview(note: String): Boolean =
    note.isNotBlank() && com.midknightltd.chalkticket.logic.Chunk.splitSentences(com.midknightltd.chalkticket.logic.Chunk.normalizeNote(note)).any { it.manualReview }
