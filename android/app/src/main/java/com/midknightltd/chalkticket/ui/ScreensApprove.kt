package com.midknightltd.chalkticket.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.approvedOffline
import com.midknightltd.chalkticket.data.forkOf
import com.midknightltd.chalkticket.data.approve
import com.midknightltd.chalkticket.data.approveBlocker
import com.midknightltd.chalkticket.data.outOfDate
import com.midknightltd.chalkticket.data.startAnother
import com.midknightltd.chalkticket.data.pickUp
import com.midknightltd.chalkticket.data.secondReaderState
import com.midknightltd.chalkticket.data.openSecondReaderDiffs
import com.midknightltd.chalkticket.data.keepSecondReaderDiff
import com.midknightltd.chalkticket.data.setState
import com.midknightltd.chalkticket.data.sheetLines
import com.midknightltd.chalkticket.data.totalsFor
import com.midknightltd.chalkticket.logic.Price
import com.midknightltd.chalkticket.logic.StateLine
import com.midknightltd.chalkticket.logic.Units
import com.midknightltd.chalkticket.logic.LengthUnit
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

// ---- S8. Compare fittings ----

@Composable
fun CompareScreen(core: Core, nav: Nav, id: String) {
    val w by core.workspace.collectAsState()
    val seqs = w.fittingsOf(id).filter { it.confirmed }.map { it.seq }
    var a by rememberSaveable { mutableStateOf(seqs.getOrNull(seqs.size - 2)) }
    var b by rememberSaveable { mutableStateOf(seqs.lastOrNull()) }
    Screen(S("s8.title"), barState(core, nav), onBack = { nav.back() }, tag = "S8") {
        if (seqs.size < 2 || a == null || b == null) {
            EmptyState(S("s8.empty"))
            return@Screen
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            for (s in seqs) ChoiceChip("${S("s4.fittingRow", "n" to s)}", s == a, { if (s < (b ?: 0)) a = s }, tag = "a:$s")
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            for (s in seqs) ChoiceChip("${S("s4.fittingRow", "n" to s)}", s == b, { if (s > (a ?: 0)) b = s }, tag = "b:$s")
        }
        val before = core.state(id, a).lines
        val now = core.state(id, b).lines
        fun keyOf(l: StateLine) = l.keys.sorted().joinToString("|")
        val old = before.associateBy { keyOf(it) }
        val new = now.associateBy { keyOf(it) }
        val changed = now.filter { old[keyOf(it)]?.let { o -> o.nm != it.nm || o.op != it.op } == true }
        val added = now.filter { keyOf(it) !in old }
        val carried = now.filter { old[keyOf(it)]?.let { o -> o.nm == it.nm && o.op == it.op } == true }
        val dropped = before.filter { keyOf(it) !in new }
        CompareGroup(S("s8.changed"), changed.map { n ->
            val o = old.getValue(keyOf(n))
            "${partWord(n.part.name)} ${if (n.side.name != "none") S("side.${n.side.name}") else ""}: " +
                S("s8.changedRow", "old" to shown(core, o), "new" to shown(core, n))
        })
        CompareGroup(S("s8.new"), added.map { com.midknightltd.chalkticket.logic.Sentences.sentenceFor(it) })
        CompareGroup(S("s8.carried"), carried.map { com.midknightltd.chalkticket.logic.Sentences.sentenceFor(it) })
        CompareGroup(S("s8.dropped"), dropped.map { com.midknightltd.chalkticket.logic.Sentences.sentenceFor(it) })
    }
}

/** An amount in the shop's unit, with the typed unit beside it when they differ ("1 in (2.54 cm)"). */
private fun shown(core: Core, l: StateLine): String {
    val nm = l.nm ?: return "—"
    val shop = core.unit
    val typed = if (l.unit.name == "in") LengthUnit.IN else if (l.unit.name == "cm") LengthUnit.CM else shop
    val a = "${Units.amountText(nm, typed)} ${typed.word}"
    return if (typed == shop) a else "$a (${Units.amountText(nm, shop)} ${shop.word})"
}

@Composable
private fun CompareGroup(title: String, rows: List<String>) {
    if (rows.isEmpty()) return
    SectionTitle(title)
    for (r in rows) PaperCard(tag = "cmp:$title") { Text(r, style = Type.body) }
}

// ---- S9. Approve ----

@Composable
fun ApproveScreen(core: Core, nav: Nav, id: String) {
    val w by core.workspace.collectAsState()
    val t = w.tickets[id] ?: run { nav.back(); return }
    val cuts = remember { mutableStateMapOf<String, String>().apply { t.cutChoices.forEach { put(it.key, it.choice) } } }
    val prices = remember { mutableStateMapOf<String, Long>() }
    var editPrice by remember { mutableStateOf<String?>(null) }
    var priceText by remember { mutableStateOf("") }
    var agreed by rememberSaveable { mutableStateOf(false) }
    var ask by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val versionId = rememberSaveable { core.newId() }
    val lines = core.sheetLines(id, prices)
    val totals = core.totalsFor(id, lines)
    val blocker = core.approveBlocker(id, cuts, prices)
    // Collected here so the line follows the signal while Approve is open.
    val signalOn by core.env.signal.online.collectAsState()
    val sr = core.secondReaderState(id, signalOn)
    fun doApprove() {
        val v = core.approve(id, versionId, cuts, prices, agreed, sr.word)
        if (v == null) error = S("s9.error") else nav.replace(Route.JobTicket(id, v.id))
    }
    Screen(S("s9.title"), barState(core, nav), onBack = { nav.back() }, tag = "S9",
        footerRoom = Tokens.roomAboveKeyboardTallFooter,
        footer = {
            if (blocker != null) Text(blocker, style = Type.label.copy(color = Tokens.pinRed), modifier = Modifier.testTag("s9:blocked"))
            if (blocker == S("s4.linkedFull")) TapeButton(S("s4.linkedFull"), { core.startAnother(id)?.let { nav.replace(Route.Ticket(it)) } }, Modifier.fillMaxWidth(), tag = "s9:linked")
            if (error != null) Text(error!!, style = Type.label.copy(color = Tokens.pinRed))
            HoldToApprove(enabled = blocker == null && totals?.capOk != false) { doApprove() }
            PaperButton(S("s9.confirmApprove"), { ask = true }, Modifier.fillMaxWidth(), enabled = blocker == null && totals?.capOk != false)
        }) {
        for (l in lines) {
            PaperCard(tag = "sheet:${l.key}") {
                Text(l.sentence, style = Type.body)
                if (l.isShorten) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                        ChoiceChip(S("s9.cut"), cuts[l.key] == "cut", { cuts[l.key] = "cut" }, tag = "cut:${l.key}")
                        ChoiceChip(S("s9.turnUp"), cuts[l.key] == "turn_up", { cuts[l.key] = "turn_up" }, tag = "turn:${l.key}")
                    }
                    if (cuts[l.key] == "cut") Text(S("fixed.cut"), style = Type.small.copy(color = Tokens.pinRed, fontWeight = FontWeight.SemiBold))
                }
                // 16.A5: two rows match as well as each other: one chip per row, and the tailor picks.
                if (l.choices.isNotEmpty()) {
                    Text(S("s9.chooseRow"), style = Type.small)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                        for (r in l.choices) {
                            val p = Price.linePrice(l.line.side, r.priceMinor, r.chargeScope)
                            ChoiceChip("${money(core, p)} · ${r.label}", false, { prices[l.key] = p }, tag = "choice:${l.key}:${r.id}")
                        }
                    }
                }
                // The 4 on top keeps Edit 12 from a chip above it (8 between the card's parts).
                Row(Modifier.padding(top = Tokens.tight), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (l.priced) money(core, l.priceMinor) else S("s4.noPrice"), style = Type.monoSmall, modifier = Modifier.weight(1f))
                    LinkButton(S("common.edit"), { editPrice = l.key; priceText = if (l.priceMinor > 0) Price.formatMoney(l.priceMinor, core.shop?.currency ?: "USD").filter { it.isDigit() || it == '.' } else "" }, tag = "price:${l.key}")
                }
                if (editPrice == l.key) {
                    InkField(priceText, { priceText = it.take(12) }, S("s4.price"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal), tag = "priceField")
                    TapeButton(S("common.save"), {
                        val r = Units.parsePriceField(priceText, Price.currencyDigits(core.shop?.currency ?: "USD"))
                        if (r is com.midknightltd.chalkticket.logic.PriceResult.Ok) { prices[l.key] = r.minor; editPrice = null }
                    }, Modifier.fillMaxWidth())
                }
            }
        }
        if (totals != null) PriceRows(core, totals.subtotalMinor, totals.rushMinor, totals.taxMinor, totals.totalMinor, t.rush)
        if (totals?.capOk == false) Text(S("s9.capTotal"), style = Type.label.copy(color = Tokens.pinRed))
        Text(sr.line, style = Type.body, modifier = Modifier.testTag("s9:sr"))
        // Second reader differences still open (16.A3): each one is kept or fixed in a new fitting.
        for ((fit, d) in core.openSecondReaderDiffs(id)) {
            val diffId = (d["id"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: continue
            val text = (d["text"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
            val quote = (d["quote"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
            PaperCard(tag = "srdiff:$diffId") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    PinMark(false)
                    val missing = (d["kind"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "missing"
                    Text(if (missing) S("s9.sr.missing") else S("pin.R16", "diff" to text), style = Type.label.copy(color = Tokens.thread), modifier = Modifier.weight(1f))
                }
                if (quote.isNotBlank() && !text.contains(quote)) Text("“$quote”", style = Type.small)
                ButtonRow {
                    PaperButton(S("ans.keep_mine"), { core.keepSecondReaderDiff(id, fit.id, diffId) }, Modifier.weight(1f), tag = "keep:$diffId")
                    PaperButton(S("ans.fix_new_fitting"), { nav.go(Route.Note(id)) }, Modifier.weight(1f), tag = "fix:$diffId")
                }
            }
        }
        SwitchRow(S("s9.agreed"), agreed, { agreed = it })
        PaperButton(S("s9.copy"), { nav.go(Route.Copy(id)) }, Modifier.fillMaxWidth())
    }
    if (ask) AskDialog(S("s9.confirmAsk"), { ask = false; doApprove() }, { ask = false })
}

/** A press held for 1.2 seconds. A chalk stroke draws across while it is held; letting go early cancels. */
@Composable
fun HoldToApprove(enabled: Boolean, onDone: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(
        Modifier
            .fillMaxWidth()
            // At least the bar's height; at a large text size it grows so all its words show.
            .heightIn(min = Tokens.holdBar)
            .background(if (enabled) Tokens.ink else Tokens.paper, RoundedCornerShape(Tokens.corner))
            .border(Tokens.outline, if (enabled) Tokens.ink else Tokens.inkFaint, RoundedCornerShape(Tokens.corner))
            // Off, it says so, as every other button does.
            .semantics { role = Role.Button; contentDescription = S("s9.hold"); if (!enabled) disabled() }
            .testTag("btn:hold")
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(onPress = {
                    val job = scope.launch {
                        progress.snapTo(0f)
                        progress.animateTo(1f, tween(1200, easing = LinearEasing))
                    }
                    val released = tryAwaitRelease()
                    if (progress.value >= 1f) onDone()
                    job.cancel()
                    if (released || progress.value < 1f) scope.launch { progress.snapTo(0f) }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize().padding(horizontal = Tokens.gap)) {
            val p = progress.value
            if (p > 0f) {
                val y = size.height * 0.62f
                drawLine(Tokens.chalk, Offset(0f, y + 4f), Offset(size.width * p, y - 6f), strokeWidth = Tokens.holdStroke.toPx(), cap = StrokeCap.Round)
                drawLine(Tokens.ink.copy(alpha = 0.25f), Offset(0f, y + 4f), Offset(size.width * p, y - 6f), strokeWidth = Tokens.hair.toPx())
            }
        }
        val words = if (enabled) Tokens.paper else Tokens.inkFaint
        Row(Modifier.padding(horizontal = Tokens.gap, vertical = Tokens.inner), horizontalArrangement = Arrangement.spacedBy(Tokens.inner), verticalAlignment = Alignment.CenterVertically) {
            AppIcon("touch_app", tint = words)
            Text(S("s9.hold"), style = Type.label.copy(color = words), modifier = Modifier.weight(1f, fill = false))
        }
    }
}

// ---- S10. Job ticket ----


@Composable
fun JobTicketScreen(core: Core, nav: Nav, id: String, versionId: String) {
    val w by core.workspace.collectAsState()
    val online by core.env.signal.online.collectAsState()
    val t = w.tickets[id]
    val v = w.versionsOf(id).firstOrNull { it.id == versionId }
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    // 16.A4: the name prints only after "Include customer name" in this print step; off each time the paper opens.
    var includeName by remember(versionId) { mutableStateOf(false) }
    if (t == null || v == null) { nav.back(); return }
    val customer = core.customerOf(t)
    val stale = core.outOfDate(id) || w.versionsOf(id).first().id != v.id
    val forked = core.forkOf(id).forked // 16.A9: a fork blocks Start work, Mark ready and printing the current ticket
    Screen(S("s10.title"), barState(core, nav), onBack = { nav.back() }, tag = "S10",
        footer = {
            if (error != null) Band(error!!) { PaperButton(S("common.tryAgain"), { error = null }) }
            if (customer != null) SwitchRow(S("s10.includeName"), includeName, { includeName = it })
            ButtonRow {
                PaperButton(S("common.print"), { TicketPaper.print(context, core, t, v, includeName) { ok -> if (!ok) error = S("s10.error") } }, Modifier.weight(1f), enabled = !stale && !forked, icon = "print")
                PaperButton(S("common.share"), { TicketPaper.share(context, core, t, v, includeName) { ok -> if (!ok) error = S("s10.error") } }, Modifier.weight(1f))
            }
            when {
                forked -> TapeButton(S("s20.title"), { nav.go(Route.Choose(id)) }, Modifier.fillMaxWidth(), tag = "s10:choose")
                stale -> TapeButton(S("s10.approveAgain"), { nav.replace(Route.Approve(id)) }, Modifier.fillMaxWidth())
                t.state == "approved" -> TapeButton(S("s10.startWork"), { core.setState(id, "in_work") }, Modifier.fillMaxWidth())
                t.state == "in_work" -> TapeButton(S("s10.markReady"), { core.setState(id, "ready") }, Modifier.fillMaxWidth())
                t.state == "ready" -> TapeButton(S("s10.pickedUp"), { nav.go(Route.Pickup(id)) }, Modifier.fillMaxWidth())
            }
        }) {
        if (forked) Band(S("s4.fork"))
        if (stale) Band(S("s10.outOfDate"))
        Column(
            Modifier.fillMaxWidth().background(Tokens.card, RoundedCornerShape(Tokens.corner)).border(Tokens.hair, Tokens.lineSoft, RoundedCornerShape(Tokens.corner)).padding(Tokens.edge).testTag("paper"),
            verticalArrangement = Arrangement.spacedBy(Tokens.inner),
        ) {
            FitText(v.ticketSnapshot.number, Type.ticketNumber, Modifier.fillMaxWidth())
            Text("${S("garment.${v.ticketSnapshot.garment}")}${if (v.ticketSnapshot.label.isNotBlank()) " · ${v.ticketSnapshot.label}" else ""}", style = Type.bodyStrong)
            Text("${S("fixed.ready")} ${dayText(v.ticketSnapshot.dueDate)}", style = Type.body)
            for (l in v.lines) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    Text(l.sentence, style = Type.body, modifier = Modifier.weight(1f))
                    if (l.cut == "cut") Row(
                        Modifier.background(Tokens.pinRed, RoundedCornerShape(Tokens.tight)).padding(Tokens.badgePad),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Tokens.tight),
                    ) {
                        AppIcon("content_cut", tint = Tokens.onRed, size = Type.iconSizeChip)
                        Text(S("s10.cutMark"), style = Type.chip.copy(color = Tokens.onRed))
                    }
                }
                if (l.cut == "turn_up") Text(S("s10.noCut"), style = Type.label)
            }
            if (v.remarks.isNotEmpty()) {
                Text(S("s10.notes"), style = Type.label)
                for (r in v.remarks) Text(r, style = Type.small)
            }
            Text(S("s10.version", "n" to v.n, "code" to v.code), style = Type.amount)
            Text(v.id, style = Type.idTiny)
            Text(S("s10.lastChecked", "time" to timeText(core.now())), style = Type.small)
            if (!online) Text(S("s10.offline"), style = Type.small.copy(color = Tokens.pinRed))
            if (core.approvedOffline(id, v.id)) Text(S("s10.offlineApproval"), style = Type.small.copy(color = Tokens.pinRed))
            if (v.customerAgreedAt == null) Text(S("s10.noAgreement"), style = Type.small)
            Text(S("s10.approvedAt", "time" to timeText(v.approvedAt)), style = Type.small)
            Text(TicketPaper.secondReaderLine(core, id, v), style = Type.small)
            MoneyRow(S("s4.total"), money(core, v.totalMinor), strong = true)
            if (includeName) customer?.let { Text(it.name, style = Type.body) }
        }
        PaperButton(S("s9.copy"), { nav.go(Route.Copy(id)) }, Modifier.fillMaxWidth())
    }
}

// ---- S11. Pickup ----

@Composable
fun PickupScreen(core: Core, nav: Nav, id: String) {
    val w by core.workspace.collectAsState()
    val t = w.tickets[id] ?: run { nav.back(); return }
    val v = w.versionsOf(id).firstOrNull()
    val currency = core.shop?.currency ?: "USD"
    val digits = Price.currencyDigits(currency)
    var paid by rememberSaveable { mutableStateOf(v?.let { java.math.BigDecimal.valueOf(it.totalMinor, digits).toPlainString() } ?: "0") }
    var remark by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    Screen(S("s11.title"), barState(core, nav), onBack = { nav.back() }, tag = "S11",
        footer = {
            TapeButton(S("s11.now"), {
                val r = Units.parsePriceField(paid, digits)
                val minor = (r as? com.midknightltd.chalkticket.logic.PriceResult.Ok)?.minor ?: if (paid.trim() == "0") 0L else null
                if (minor == null || minor < 0) error = S("s11.err")
                else if (core.pickUp(id, minor, remark)) nav.reset(Route.Queue)
            }, Modifier.fillMaxWidth())
        }) {
        Text(t.number, style = Type.number)
        v?.let { MoneyRow(S("s4.total"), money(core, it.totalMinor), strong = true) }
        InkField(paid, { paid = it.take(14) }, S("s11.paid"), error = error, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal), style = Type.amount, tag = "paid", prefix = currencySign(core))
        InkField(remark, { remark = it.take(280) }, S("s7.remark"), singleLine = false)
    }
}
