package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.data.secondReaderAllowed
import com.midknightltd.chalkticket.data.ticketOpened
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.PathParser
import com.midknightltd.chalkticket.data.pinResult
import com.midknightltd.chalkticket.logic.GarmentMarkers
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.Reader
import com.midknightltd.chalkticket.data.StoredFitting
import com.midknightltd.chalkticket.data.cancelTicket
import com.midknightltd.chalkticket.data.fittingsFull
import com.midknightltd.chalkticket.data.needsRenumber
import com.midknightltd.chalkticket.data.forkOf
import com.midknightltd.chalkticket.data.notCached
import com.midknightltd.chalkticket.data.renumber
import com.midknightltd.chalkticket.data.reviseAfterWork
import com.midknightltd.chalkticket.data.outOfDate
import com.midknightltd.chalkticket.data.sheetLines
import com.midknightltd.chalkticket.data.startAnother
import com.midknightltd.chalkticket.data.totalsFor
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.Price
import com.midknightltd.chalkticket.logic.Sentences
import com.midknightltd.hybridkit.gate.GateState
import com.midknightltd.hybridkit.preview.Payload
import kotlinx.coroutines.delay

fun money(core: Core, minor: Long): String = Price.formatMoney(minor, core.shop?.currency ?: "USD")

/** The sign the money rows show ("$" for USD), so a money field reads the same as the totals. */
fun currencySign(core: Core): String = money(core, 0).filter { !it.isDigit() && it != '.' && it != ',' && !it.isWhitespace() }

// ---- S4. Ticket ----

@Composable
fun TicketScreen(core: Core, nav: Nav, id: String) {
    val w by core.workspace.collectAsState()
    val t = w.tickets[id]
    if (t == null) {
        Screen(S("s10.title"), barState(core, nav), onBack = { nav.back() }, tag = "S4") {
            EmptyState(S("s4.error")) { TapeButton(S("s4.backToQueue"), { nav.reset(Route.Queue) }) }
        }
        return
    }
    var menu by remember { mutableStateOf(false) }
    var askCancel by remember { mutableStateOf(false) }
    var askWork by remember { mutableStateOf(false) }
    val closed = t.state == "picked_up" || t.state == "cancelled"
    val fittings = w.fittingsOf(id)
    val versions = w.versionsOf(id)
    // A second reading still waiting is asked again when the ticket opens, and when the signal, the cloud setting or the
    // waiting reading itself arrives while it is open.
    val waitingReads = fittings.count { it.confirmed && (it.secondReader?.get("status") as? kotlinx.serialization.json.JsonPrimitive)?.content == "waiting" }
    val signalOn by core.env.signal.online.collectAsState()
    val secondOn = core.secondReaderAllowed()
    LaunchedEffect(id, waitingReads, signalOn, secondOn) { if (waitingReads > 0) core.ticketOpened(id) }
    val state = core.state(id)
    val lines = core.sheetLines(id)
    val totals = core.totalsFor(id, lines)
    val stale = core.outOfDate(id)
    val newest = fittings.lastOrNull()
    val notCached = core.notCached(id)
    val forked = core.forkOf(id).forked
    val draftOpen = newest != null && !newest.confirmed
    val full = !draftOpen && core.fittingsFull(id)
    // As web S04Ticket: only a ticket waiting for approval is approved here (an out of date one has its own band), and
    // one line under the buttons says why Approve is off. The bands above explain "not saved" and "two devices".
    val canApprove = newest != null && newest.confirmed && t.state == "fitted" && t.openPins == 0 && state.lines.isNotEmpty() && !notCached && !forked
    val approveWhy = if (canApprove || notCached || forked || closed) null else when {
        t.state in listOf("approved", "in_work", "ready") -> "s4.why.approved"
        draftOpen -> "s4.why.draft"
        newest == null -> "s4.why.noFitting"
        else -> null
    }
    fun linked() { core.startAnother(id)?.let { nav.replace(Route.Ticket(it)) } }
    Screen(t.number, barState(core, nav), onBack = { nav.back() }, tag = "S4",
        menu = {
            Box {
                Box(Modifier.testTag("btn:menu").sizeIn(minWidth = Tokens.touch, minHeight = Tokens.touch).clickable(role = Role.Button) { menu = true }, contentAlignment = Alignment.Center) { Text("⋯", style = Type.title) }
                ThemedMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(S("s4.menu.editGarment")) }, onClick = { menu = false; nav.go(Route.NewTicket(id)) })
                    DropdownMenuItem(text = { Text(S("s4.menu.customer")) }, onClick = { menu = false; nav.go(Route.NewTicket(id)) })
                    if (!closed) DropdownMenuItem(text = { Text(S("s4.menu.cancel"), color = Tokens.pinRed) }, onClick = { menu = false; askCancel = true })
                    if (core.needsRenumber(id)) DropdownMenuItem(text = { Text(S("s4.menu.renumber")) }, onClick = { menu = false; core.renumber(id) })
                }
            }
        },
        footer = {
            when {
                closed && t.state == "cancelled" && fittings.isEmpty() -> TapeButton(S("s4.openAgain"), { core.updateTicket(id) { it.copy(state = "draft") } }, Modifier.fillMaxWidth())
                closed -> TapeButton(S("s4.startAnother"), { core.startAnother(id)?.let { nav.replace(Route.Ticket(it)) } }, Modifier.fillMaxWidth())
                else -> ButtonRow {
                    PaperButton(if (draftOpen) S("s4.resume") else if (full) S("s4.linkedFull") else S("s4.newFitting"), {
                        when {
                            draftOpen && newest!!.readBy != "none" -> nav.go(Route.Review(id, newest.id))
                            draftOpen -> nav.go(Route.Note(id))
                            t.state == "in_work" || t.state == "ready" -> askWork = true
                            full -> linked()
                            else -> nav.go(Route.Note(id))
                        }
                    }, Modifier.weight(1f))
                    TapeButton(S("s4.approve"), { nav.go(Route.Approve(id)) }, Modifier.weight(1f), enabled = canApprove)
                }
            }
            if (approveWhy != null) Text(S(approveWhy), style = Type.small)
        }) {
        // Design batch: the state as a pill before the number, then garment, due date and customer, on the paper card.
        PaperCard(tag = "s4:head") {
            // The number goes under the pill when both do not fit on one row; it never breaks.
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), itemVerticalAlignment = Alignment.CenterVertically) {
                StatusPill(t.state)
                Text(t.number, style = Type.number)
            }
            Text("${S("garment.${t.garment}")}${if (t.label.isNotBlank()) " · ${t.label}" else ""}", style = Type.body)
            Text("${S("s3.due")} ${dayText(t.dueDate)}${if (t.rush) " · ${S("s3.rush")}" else ""}", style = Type.body.copy(color = Tokens.inkSoft))
            core.customerOf(t)?.let { NameText(it.name, Type.body.copy(color = Tokens.inkSoft)) }
        }
        if (notCached) Band(S("s4.notCached"), red = false)
        if (forked) Band(S("s4.fork")) { TapeButton(S("s20.title"), { nav.go(Route.Choose(id)) }, tag = "s4:choose") }
        if (stale || t.stale) Band(if (core.detailsChanged(t)) S("s4.detailsChanged") else S("pin.R13")) { TapeButton(S("s4.approve"), { nav.go(Route.Approve(id)) }, tag = "band:approve") }
        // As web S04Ticket mapLines: the current state in ink, then each open draft line with a red pin in red (6k).
        val redLines = newest?.takeIf { !it.confirmed }?.let { f ->
            val r = core.pinResult(id, f)
            f.lines.filter { it.status != LineStatus.rejected && (r?.lines?.get(it.id) ?: emptyList()).any { p -> p.colour == "red" } }
                .map { GarmentMarkers.MapLine(it.id, it.part.name, it.side.name, red = true) }
        } ?: emptyList()
        GarmentMap(t.garment, state.lines.mapIndexed { i, l -> GarmentMarkers.MapLine("s$i", l.part.name, l.side.name, red = false) } + redLines)
        if (fittings.isEmpty()) {
            Text(S("s4.empty"), style = Type.body)
        }
        SectionTitle(S("s4.now"))
        if (state.lines.isEmpty()) Text("—", style = Type.small)
        for (l in state.lines) {
            PaperCard(onClick = { fittings.lastOrNull { f -> f.lines.any { it.id in l.sourceLineIds } }?.let { nav.go(Route.Review(id, it.id)) } }) {
                Text(Sentences.sentenceFor(l), style = Type.body)
            }
        }
        SectionTitle(S("s4.fittings"))
        for (f in fittings.reversed()) FittingRow(f) { nav.go(if (f.readBy == "none" && !f.confirmed) Route.Note(id) else Route.Review(id, f.id)) }
        if (fittings.count { it.confirmed } >= 2) PaperButton(S("s4.compare"), { nav.go(Route.Compare(id)) }, Modifier.fillMaxWidth())
        SectionTitle(S("s4.ticket"))
        for (v in versions) {
            NavRow(if (v.id == versions.first().id && !stale) S("s4.versionCurrent", "n" to v.n) else S("s4.versionOld", "n" to v.n), { nav.go(Route.JobTicket(id, v.id)) }, value = v.code)
        }
        SectionTitle(S("s4.price"))
        if (totals != null && lines.isNotEmpty()) {
            PriceRows(core, totals.subtotalMinor, totals.rushMinor, totals.taxMinor, totals.totalMinor, t.rush)
        } else {
            Text(S("s4.noPrice"), style = Type.small)
        }
    }
    if (askCancel) AskDialog(S("s4.cancelAsk", "number" to t.number), { askCancel = false; core.cancelTicket(id); nav.back() }, { askCancel = false })
    // New fitting after work starts (16.A2). A tap outside only closes: neither answer is taken by accident.
    if (askWork) ThemedDialog(
        onDismissRequest = { askWork = false },
        containerColor = Tokens.paper,
        text = { Text(S("s4.workChanged.ask"), style = Type.body) },
        confirmButton = { TapeButton(S("s4.workChanged.yes"), { askWork = false; linked() }, tag = "work:yes") },
        dismissButton = { PaperButton(S("s4.workChanged.no"), { askWork = false; if (core.reviseAfterWork(id)) nav.go(Route.Note(id)) }, tag = "work:no") },
    )
}

@Composable
fun PriceRows(core: Core, sub: Long, rush: Long, tax: Long, total: Long, showRush: Boolean) {
    PaperCard(tag = "price") {
        MoneyRow(S("s4.subtotal"), money(core, sub))
        if (showRush) MoneyRow(S("s4.rush"), money(core, rush))
        MoneyRow(S("s4.tax"), money(core, tax))
        // Design batch: a rule, then the bold total (web .price-rows tr.total).
        Box(Modifier.fillMaxWidth().height(Tokens.outline).background(Tokens.line).testTag("price:rule"))
        Box(Modifier.testTag("price:total")) { MoneyRow(S("s4.total"), money(core, total), strong = true) }
    }
}

@Composable
fun MoneyRow(label: String, value: String, strong: Boolean = false) {
    // Label at the left, value at the right; a value that does not fit beside the label goes under it, whole.
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = if (strong) Type.bodyStrong else Type.body, modifier = Modifier.padding(end = Tokens.gap))
        Text(value, style = if (strong) Type.amount else Type.monoBody, textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

@Composable
private fun FittingRow(f: StoredFitting, onClick: () -> Unit) {
    PaperCard(onClick = onClick, tag = "fitting:${f.seq}") {
        // The source chips go under the name when the font is large, so "Fitting 1" never breaks in the middle.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.tight), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(S("s4.fittingRow", "n" to f.seq), style = Type.label, modifier = Modifier.weight(1f))
            when (f.readBy) {
                "device" -> SourceChip(AnswerSide.DEVICE)
                "cloud" -> SourceChip(AnswerSide.CLOUD)
                "mixed" -> { SourceChip(AnswerSide.DEVICE); SourceChip(AnswerSide.CLOUD) }
                "manual" -> SourceChip(AnswerSide.MANUAL)
                "unknown" -> SourceChip(AnswerSide.UNKNOWN)
            }
        }
        Text("${dayText(f.createdAt)} · ${S("s4.lineCount", "n" to f.lines.count { it.status != LineStatus.rejected })}${if (f.confirmed) " · ${S("s6.locked")}" else ""}", style = Type.small)
    }
}

/**
 * The garment map (spec 6k): the shared drawing (shared/garments/<drawing>.svg, viewBox 200 x 320) with a marker at each
 * part's anchor (shared/garments/anchors.json), "L" and "R" for the wearer's sides, and a row under the drawing for
 * each part with no anchor on it.
 */
@Composable
fun GarmentMap(garment: String, lines: List<GarmentMarkers.MapLine>) {
    var big by remember { mutableStateOf(false) }
    val m = remember(garment, lines) { GarmentMarkers.markersFor(garment, lines) }
    val drawing = remember(m.drawing) { GarmentMarkers.drawing(m.drawing) }
    val paths = remember(drawing) { drawing.paths.map { PathParser().parsePathString(it).toPath() } }
    fun colour(k: GarmentMarkers.Kind) = when (k) { GarmentMarkers.Kind.red -> Tokens.pinRed; GarmentMarkers.Kind.yellow -> Tokens.thread; GarmentMarkers.Kind.ink -> Tokens.ink }
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
        Box(
            Modifier.fillMaxWidth().height(if (big) Tokens.mapBig else Tokens.mapSmall).background(Tokens.card, RoundedCornerShape(Tokens.corner))
                .border(Tokens.hair, Tokens.ink.copy(alpha = 0.35f), RoundedCornerShape(Tokens.corner)).clickable(role = Role.Button) { big = !big }.testTag("map"),
        ) {
            Canvas(Modifier.fillMaxWidth().height(if (big) Tokens.mapBig else Tokens.mapSmall).padding(Tokens.gap)) {
                val k = minOf(size.width / 200f, size.height / 320f)
                translate((size.width - 200f * k) / 2, (size.height - 320f * k) / 2) {
                    scale(k, k, pivot = Offset.Zero) {
                        val stroke = Stroke(width = Tokens.artStroke.toPx() / k, join = StrokeJoin.Round, cap = StrokeCap.Round)
                        for (p in paths) drawPath(p, Tokens.ink, style = stroke)
                        for ((cx, cy, r) in drawing.circles) drawCircle(Tokens.ink, r, Offset(cx, cy), style = stroke)
                        for (p in m.points) drawCircle(colour(p.kind), 6f, Offset(p.x.toFloat(), p.y.toFloat()))
                    }
                }
            }
            Text("R", style = Type.label, modifier = Modifier.align(Alignment.TopStart).padding(Tokens.gap))
            Text("L", style = Type.label, modifier = Modifier.align(Alignment.TopEnd).padding(Tokens.gap))
        }
        if (m.rows.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            for (r in m.rows) Text(
                GarmentMarkers.shown(r.part), style = Type.small, color = if (r.kind == GarmentMarkers.Kind.red) Tokens.pinRed else Tokens.ink,
                modifier = Modifier.testTag("map:row:${r.part}"),
            )
        }
    }
}

// ---- S5. Fitting note ----

private const val NOTE_MAX = 2000

@Composable
fun NoteScreen(core: Core, nav: Nav, id: String) {
    val w by core.workspace.collectAsState()
    val gate by core.gate.state.collectAsState()
    val online by core.env.signal.online.collectAsState()
    val t = w.tickets[id] ?: run { nav.back(); return }
    val seq = (w.fittingsOf(id).filter { it.confirmed }.maxOfOrNull { it.seq } ?: 0) + 1
    var field by remember(id) {
        val note = w.drafts[id] ?: core.openFitting(id)?.noteText.orEmpty()
        mutableStateOf(TextFieldValue(note, TextRange(note.length)))
    }
    val focus = LocalFocusManager.current
    var preview by remember(id) { mutableStateOf<Payload?>(null) }
    var saved by remember { mutableStateOf<Boolean?>(null) }
    var tooLong by remember { mutableStateOf(false) }
    var askKeep by remember { mutableStateOf(false) }
    LaunchedEffect(field.text) {
        if (field.text.isEmpty()) return@LaunchedEffect
        saved = null
        delay(700)
        saved = core.saveDraft(id, field.text)
    }
    val reader = core.reader()
    fun leave() = if (field.text.isNotBlank()) askKeep = true else nav.back()
    val readLabel = if (reader == Reader.QUEUE) S("s5.readLater") else S("s5.read")
    @Composable fun Read(m: Modifier) = TapeButton(readLabel, { core.readNote(id, field.text)?.let { nav.replace(Route.Review(id, it.id)) } }, m,
        enabled = field.text.isNotBlank() && reader != Reader.NONE && reader != Reader.DEVICE_ONLY_WAIT)
    Screen(S("s5.title", "n" to seq), barState(core, nav), onBack = { leave() }, tag = "S5",
        // With the keyboard up on a short phone, Read note stays in sight (the note saves by itself).
        keyboardAction = { Read(Modifier.fillMaxWidth()) },
        footer = {
            // At a large text size the chips wrap (the footer scrolls with the page there), so none is cut off the side. At
            // normal text they stay one row above the keyboard: wrapped, the pinned footer pushed Read note off a short phone.
            val wrapChips = largeText()
            FlowRow(
                if (wrapChips) Modifier else Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.gap),
                maxLines = if (wrapChips) Int.MAX_VALUE else 1,
            ) {
                for (c in S.list("s5.chips")) {
                    ChoiceChip(c, false, {
                        val start = field.selection.min
                        val prefix = field.text.substring(0, start)
                        val space = if (prefix.lastOrNull()?.isWhitespace() == false) " " else ""
                        val insertion = "$space$c "
                        val next = prefix + insertion + field.text.substring(field.selection.max)
                        tooLong = next.length > NOTE_MAX
                        field = TextFieldValue(next.take(NOTE_MAX), TextRange((start + insertion.length).coerceAtMost(NOTE_MAX)))
                    }, tag = "short:$c")
                }
            }
            val pinned = LocalActionPinned.current
            // Side by side, each with half the row; at a large text size they stack, so neither breaks a word.
            val big = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
            @Composable fun ByHand(m: Modifier) = PaperButton(S("s5.byHand"), { core.addByHand(id, field.text)?.let { nav.replace(Route.Review(id, it.id)) } }, m)
            if (big) Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) { ByHand(Modifier.fillMaxWidth()); if (!pinned) Read(Modifier.fillMaxWidth()) }
            else Row(horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) { ByHand(Modifier.weight(1f)); if (!pinned) Read(Modifier.weight(1f)) }
        }) {
        NoteInkField(field, { next ->
            if (next.text != field.text) tooLong = next.text.length > NOTE_MAX
            field = if (next.text.length <= NOTE_MAX) next else next.copy(
                text = next.text.take(NOTE_MAX),
                selection = TextRange(next.selection.start.coerceAtMost(NOTE_MAX), next.selection.end.coerceAtMost(NOTE_MAX)),
                composition = null,
            )
        }, S("s5.title", "n" to seq), hint = S("s5.hint"),
            error = if (tooLong) S("s5.tooLong") else null)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(S("s5.count", "n" to field.text.length), style = Type.monoSmall, modifier = Modifier.weight(1f).testTag("s5:count"))
            Text(when (saved) { null -> if (field.text.isEmpty()) "" else S("s5.saving"); true -> S("s5.saved"); false -> S("s5.notSaved") },
                style = Type.small.copy(color = if (saved == false) Tokens.pinRed else Tokens.inkSoft), modifier = Modifier.testTag("s5:saved"))
        }
        // R-40: a word over 280 characters is cut by force to read it; the person checks that part by hand.
        if (needsManualReview(field.text)) Band(S("s6.manualReview"), Modifier.testTag("manual-review"), red = false)
        Text(S("s5.privacy"), style = Type.small)
        when (reader) {
            Reader.DEVICE -> Text(S("s5.who.device"), style = Type.body.copy(color = Tokens.leaf), modifier = Modifier.testTag("s5:who"))
            Reader.CLOUD, Reader.QUEUE -> FlowRow(verticalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) {
                Text(S("s5.who.cloud"), style = Type.body.copy(color = Tokens.thread), modifier = Modifier.testTag("s5:who"))
                if (field.text.isNotBlank()) LinkButton(S("s5.who.cloudLink"), {
                    focus.clearFocus()
                    preview = core.notePreview(id, field.text)
                })
            }
            Reader.NONE, Reader.DEVICE_ONLY_WAIT -> ReadModelNotice(core, gate, if (online) "err.deviceMissing" else "s5.who.none")
        }
        if (!online && reader == Reader.QUEUE) Text(S("s0.noSignalMissing"), style = Type.small)
    }
    preview?.let { NotePreviewSheet(core, it) { preview = null } }
    if (askKeep) AskDialog(S("s5.keepAsk"), { askKeep = false; nav.back() }, { askKeep = false; core.discardDraft(id); nav.back() }, yes = S("s5.keep"), no = S("s5.discard"))
}

/** A note with each quote underlined and each open clause boxed in red. */
@Composable
fun NoteWithQuotes(note: String, quotes: List<IntRange>, boxed: List<IntRange>, modifier: Modifier = Modifier) {
    val text = buildAnnotatedString {
        append(note)
        for (q in quotes) if (q.first >= 0 && q.last < note.length) addStyle(SpanStyle(textDecoration = TextDecoration.Underline, background = Tokens.tape.copy(alpha = 0.35f)), q.first, q.last + 1)
        for (b in boxed) if (b.first >= 0 && b.last < note.length) addStyle(SpanStyle(color = Tokens.pinRed, background = Tokens.pinRedSoft), b.first, b.last + 1)
    }
    Text(text, style = Type.body, modifier = modifier.fillMaxWidth().background(Tokens.card, RoundedCornerShape(Tokens.corner))
        .border(Tokens.hair, Tokens.ink.copy(alpha = 0.35f), RoundedCornerShape(Tokens.corner)).padding(Tokens.gap).testTag("note"))
}

