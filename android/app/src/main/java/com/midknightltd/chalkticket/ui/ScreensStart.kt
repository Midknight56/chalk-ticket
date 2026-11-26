package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.data.searchAccount
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.cancelTicket
import com.midknightltd.chalkticket.data.setState
import androidx.compose.ui.platform.LocalContext
import com.midknightltd.chalkticket.data.getModel
import com.midknightltd.chalkticket.data.Customer
import com.midknightltd.chalkticket.data.outOfDate
import com.midknightltd.chalkticket.logic.Dates
import com.midknightltd.hybridkit.gate.GateState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale
import kotlinx.coroutines.launch

// ---- S0. Model gate ----

@Composable
fun GateScreen(core: Core, nav: Nav) {
    val gate by core.gate.state.collectAsState()
    val w by core.workspace.collectAsState()
    val online by core.env.signal.online.collectAsState()
    val scope = rememberCoroutineScope()
    val deviceOnly = w.shop?.deviceOnly == true
    Screen(S("s0.title"), barState(core, nav), onBack = { nav.back() }, tag = "S0",
        footer = { TapeButton(S(if (gate is GateState.CheckFailed) "gate.type_it" else "common.done"), { nav.back() }, Modifier.fillMaxWidth()) }) {
        val (line, missing) = when (val g = gate) {
            is GateState.Ready -> S("s0.ready") to false
            is GateState.CanDownload -> S("s0.canDownload") to false
            is GateState.Downloading -> (g.percent?.let { S("s0.downloading", "pct" to it) } ?: S("s0.downloadingNoPct")) to false
            is GateState.DownloadFailed -> S("s0.error") to false
            is GateState.CheckFailed -> S("gate.check_failed") to false
            GateState.Missing -> (if (online) S("s0.android.notListed") else S("s0.noSignalMissing")) to true
            GateState.Checking -> S("s0.downloadingNoPct") to false
        }
        Text(line, style = Type.title, modifier = Modifier.testTag("s0:state"))
        val g = gate
        if (g is GateState.Downloading) {
            val pct = g.percent
            if (pct != null) {
                LinearProgressIndicator(progress = { pct / 100f }, color = Tokens.ink, trackColor = Tokens.tape, modifier = Modifier.fillMaxWidth().height(Tokens.progress))
            } else {
                LinearProgressIndicator(color = Tokens.ink, trackColor = Tokens.tape, modifier = Modifier.fillMaxWidth().height(Tokens.progress))
            }
        }
        if (g is GateState.Ready) g.modelName?.let { Text(it, style = Type.monoSmall) }
        PaperCard {
            Text(S("s0.whatThisMeans"), style = Type.label)
            Text(S("s16.model"), style = Type.small)
        }
        if (g is GateState.CanDownload) TapeButton(S("s0.get"), { scope.launch { core.getModel() } }, Modifier.fillMaxWidth())
        if (g is GateState.CheckFailed) TapeButton(S("common.tryAgain"), { scope.launch { core.gate.refresh() } }, Modifier.fillMaxWidth())
        if (g is GateState.DownloadFailed) TapeButton(S("common.tryAgain"), { scope.launch { core.getModel() } }, Modifier.fillMaxWidth())
        if (g !is GateState.Ready && !deviceOnly && !missing || g is GateState.Missing && online && !deviceOnly) {
            PaperButton(S("s0.useCloud"), { nav.back() }, Modifier.fillMaxWidth())
        }
        // Before the first settings answer the region is not known: the switch stays the person's own, and says why the
        // cloud is not there yet (web S00ModelGate).
        val region = core.config.cloudState(userSwitch = true)
        SwitchRow(S("s0.deviceOnly"), deviceOnly, { on -> if (on) core.usage.count("private_on") else core.usage.count("private_off"); core.updateShop { it.copy(deviceOnly = on) } },
            enabled = region != com.midknightltd.hybridkit.base.CloudState.NOT_OFFERED,
            note = if (region == com.midknightltd.hybridkit.base.CloudState.NOT_CHECKED) S("common.needsSignal") else S("s0.deviceOnlyExplain"))
    }
}

// ---- S1. First run ----

@Composable
fun TourScreen(core: Core, nav: Nav) {
    var card by rememberSaveable { mutableIntStateOf(0) }
    var unit by rememberSaveable { mutableStateOf<String?>(null) }
    var currency by rememberSaveable { mutableStateOf(runCatching { Currency.getInstance(Locale.getDefault()).currencyCode }.getOrDefault("USD")) }
    var error by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) { core.usage.count("tour_start") }
    Column(Modifier.fillMaxSize().background(Tokens.paper).navigationBarsPadding().testTag("screen:S1")) {
        RulerStrip()
        val large = largeText()
        val actions: @Composable () -> Unit = {
            // At the end of the page it is already inside the page's own 16 at each side.
            Column(Modifier.fillMaxWidth().padding(horizontal = if (large) Tokens.none else Tokens.edge, vertical = Tokens.gap).testTag("footer"), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                if (card < 3) {
                    ButtonRow {
                        PaperButton(S("common.skip"), { card = 3 }, Modifier.weight(1f))
                        TapeButton(S("common.next"), { card++ }, Modifier.weight(1f))
                    }
                } else {
                    TapeButton(S("s1.start"), {
                        // A shop already saved (a second tap) is kept: the app opens it, nothing is written again.
                        if (core.shop != null) nav.reset(Route.Queue)
                        else if (core.startShop(unit ?: "cm", currency)) {
                            core.env.prefs.putString(DELETED_NOTICE, null)
                            nav.reset(Route.Queue)
                            nav.go(Route.Gate)
                        } else {
                            error = S("s1.error")
                        }
                    }, Modifier.fillMaxWidth(), enabled = unit != null)
                    // Start is off until a unit is picked: say so, where the eye is.
                    if (unit == null) Text(S("s1.pickUnit"), style = Type.small, modifier = Modifier.testTag("s1:unitHint"))
                }
            }
        }
        Column(
            Modifier.weight(1f).testTag("body:S1").verticalScroll(rememberScrollState()).padding(horizontal = Tokens.edge, vertical = Tokens.gap),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap),
        ) {
            Text(S("app.name"), style = Type.number)
            // Spec C 4232: the last words of "Delete my data". It makes no claim about exported copies.
            if (core.env.prefs.getString(DELETED_NOTICE) != null) Band(S("s15.deleted"), Modifier.testTag("deleted"), red = false)
            if (card < 3) {
                TourCard(card)
            } else {
                SectionTitle(S("s1.unit"))
                ButtonRow {
                    for (u in listOf("cm", "in")) {
                        if (unit == u) TapeButton(u, { unit = u }, Modifier.weight(1f), tag = "unit:$u")
                        else PaperButton(u, { unit = u }, Modifier.weight(1f), tag = "unit:$u")
                    }
                }
                SectionTitle(S("s1.money"))
                CurrencyPicker(currency) { currency = it }
                Text(S("s1.customerNote"), style = Type.small)
                Text(S("s1.age"), style = Type.small)
                if (error != null) Text(error!!, style = Type.small.copy(color = Tokens.pinRed))
            }
            if (large) actions()
        }
        if (!large) actions()
    }
}

@Composable
private fun TourCard(i: Int) {
    PaperCard(tag = "tour:$i") {
        Canvas(Modifier.fillMaxWidth().height(Tokens.tourArt)) {
            val w = size.width
            val h = size.height
            when (i) {
                0 -> {
                    for (k in 0..2) drawLine(Tokens.ink.copy(alpha = 0.5f), Offset(w * 0.08f, h * (0.2f + k * 0.12f)), Offset(w * (0.7f - k * 0.1f), h * (0.2f + k * 0.12f)), Tokens.artStrokeBold.toPx())
                    for (k in 0..1) {
                        val y = h * (0.64f + k * 0.18f)
                        drawRoundRect(Tokens.tape, Offset(w * 0.08f, y - Tokens.tapeStrip.toPx() / 2), androidx.compose.ui.geometry.Size(w * 0.84f, Tokens.tapeStrip.toPx()), androidx.compose.ui.geometry.CornerRadius(Tokens.small.toPx()))
                    }
                }
                1 -> {
                    drawRoundRect(Tokens.card, Offset(w * 0.08f, h * 0.3f), androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.4f), androidx.compose.ui.geometry.CornerRadius(Tokens.artCorner.toPx()))
                    drawRoundRect(Tokens.ink, Offset(w * 0.08f, h * 0.3f), androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.4f), androidx.compose.ui.geometry.CornerRadius(Tokens.artCorner.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(Tokens.outline.toPx()))
                    drawLine(Tokens.ink, Offset(w * 0.74f, h * 0.62f), Offset(w * 0.82f, h * 0.44f), Tokens.artStrokeBold.toPx())
                    drawCircle(Tokens.pinRed, Tokens.pinHead.toPx(), Offset(w * 0.82f, h * 0.42f))
                }
                else -> {
                    garmentPath("trousers", Tokens.ink, Tokens.outline.toPx())
                    drawLine(Tokens.chalk, Offset(w * 0.1f, h * 0.8f), Offset(w * 0.9f, h * 0.76f), Tokens.chalkLine.toPx())
                    drawLine(Tokens.ink.copy(alpha = 0.3f), Offset(w * 0.1f, h * 0.8f), Offset(w * 0.9f, h * 0.76f), Tokens.hair.toPx())
                }
            }
        }
        Text(S("s1.card${i + 1}"), style = Type.heading)
    }
}

@Composable
fun CurrencyPicker(code: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val all = remember { Currency.getAvailableCurrencies().map { it.currencyCode }.sorted() }
    Box {
        NavRow(S("s1.money"), { open = true }, value = code)
        ThemedMenu(open, { open = false }, modifier = Modifier.heightIn(max = Tokens.panelMax)) {
            for (c in all) DropdownMenuItem(text = { Text(c, style = Type.body) }, onClick = { onPick(c); open = false })
        }
    }
}

// ---- S2. Queue ----

private const val QUEUE_PAGE = 50

@Composable
fun QueueScreen(core: Core, nav: Nav) {
    val w by core.workspace.collectAsState()
    val online by core.env.signal.online.collectAsState()
    var filter by rememberSaveable { mutableStateOf("all") }
    var search by rememberSaveable { mutableStateOf("") }
    // 16.A15: 50 at a time in due date order; a search looks in the loaded tickets until "Search all tickets".
    var shown by rememberSaveable { mutableStateOf(QUEUE_PAGE) }
    var all by rememberSaveable { mutableStateOf(false) }
    val today = core.env.today()
    val every = w.openTickets
        .filter { t ->
            when (filter) {
                "toRead" -> t.state == "draft"
                "toApprove" -> t.state == "fitted"
                "toSew" -> t.state == "approved" || t.state == "in_work"
                "ready" -> t.state == "ready"
                else -> true
            }
        }
        .sortedWith(compareBy({ it.dueDate }, { it.id }))
    val loaded = every.take(shown).map { it.id }.toSet()
    val list = every.filter { t -> search.isBlank() || t.number.contains(search.trim(), true) || t.label.contains(search.trim(), true) }
        .filter { all || it.id in loaded }
    val more = search.isBlank() && every.size > shown
    val scope = rememberCoroutineScope()
    // Spec line 136: pull down re-reads the tickets saved on this device and never blocks; with signal a sync follows.
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = false, onRefresh = {
        core.rereadCache()
        if (online) scope.launch { runCatching { core.onSignal() } }
    }, modifier = Modifier.fillMaxSize()) {
    Screen(S("s2.title"), barState(core, nav), tab = Tab.QUEUE, onTab = { nav.tab(it) }, tag = "S2",
        footer = { TapeButton(S("s2.new"), { nav.go(Route.NewTicket()) }, Modifier.fillMaxWidth(), icon = "add") }) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            for (f in listOf("toRead", "toApprove", "toSew", "ready", "all")) ChoiceChip(S("s2.filter.$f"), filter == f, { filter = f }, tag = f)
        }
        // Spec C 3655: an account record that failed its schema never joins the list; it waits in its own view.
        val bad by core.badRecords.collectAsState()
        if (bad.isNotEmpty()) Band(S("err.cannotOpen")) { LinkButton(S("s15.open"), { nav.go(Route.BadRecords) }, tag = "bad-records") }
        InkField(search, { search = it; all = false }, S("s2.search"))
        if (search.isNotBlank() && all && !online) Text(S("s2.searchOffline"), style = Type.small)
        if (w.openTickets.isEmpty()) {
            EmptyState(S("s2.empty"))
        }
        for (t in list) {
            QueueCard(core, nav, t, Dates.isOverdue(t.dueDate, today, t.state))
        }
        if (more) PaperButton(S("s2.loadMore"), { shown += QUEUE_PAGE }, Modifier.fillMaxWidth(), tag = "s2:loadMore")
        if (search.isNotBlank() && !all) PaperButton(S("s2.searchAll"), { all = true; core.searchAccount(search) }, Modifier.fillMaxWidth(), tag = "s2:searchAll")
    }
    }
}

/**
 * A queue card. A long press offers the quick actions of spec S2 (Android / iPhone) with the rules of section 16:
 * "Mark ready" only for an in work, current version; "Print" only for an approved current version; "Picked up" only
 * for ready; "Cancel ticket" for any open ticket, asked first as on S4.
 */
@Composable
private fun QueueCard(core: Core, nav: Nav, t: com.midknightltd.chalkticket.data.Ticket, overdue: Boolean) {
    val context = LocalContext.current
    val outOfDate = core.outOfDate(t.id)
    val current = core.workspace.value.versionsOf(t.id).firstOrNull()?.takeIf { !outOfDate }
    var menu by remember { mutableStateOf(false) }
    var askCancel by remember { mutableStateOf(false) }
    Box {
        TicketCard(t, overdue, outOfDate, customer = core.customerOf(t)?.name, amount = current?.let { money(core, it.totalMinor) },
            onLongClick = { menu = true }) { nav.go(Route.Ticket(t.id)) }
        ThemedMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (t.state == "in_work" && current != null) DropdownMenuItem(text = { Text(S("s2.markReady")) }, onClick = { menu = false; core.setState(t.id, "ready") })
            if (current != null) DropdownMenuItem(text = { Text(S("common.print")) }, onClick = { menu = false; TicketPaper.print(context, core, t, current, includeName = false) })
            if (t.state == "ready") DropdownMenuItem(text = { Text(S("s10.pickedUp")) }, onClick = { menu = false; nav.go(Route.Pickup(t.id)) })
            DropdownMenuItem(text = { Text(S("s2.cancelTicket"), color = Tokens.pinRed) }, onClick = { menu = false; askCancel = true })
        }
    }
    if (askCancel) AskDialog(S("s4.cancelAsk", "number" to t.number), { askCancel = false; core.cancelTicket(t.id) }, { askCancel = false })
}

@Composable
fun TicketCard(
    t: com.midknightltd.chalkticket.data.Ticket, overdue: Boolean, outOfDate: Boolean,
    customer: String? = null, amount: String? = null, onLongClick: (() -> Unit)? = null, onClick: () -> Unit,
) {
    // Design batch: icon, then number, customer, garment and due date; the price top right with the status under it.
    PaperCard(onClick = onClick, tag = "ticket:${t.number}", onLongClick = onLongClick) {
        // At a large font size the price and pill go under the words, so the name and garment keep the full width.
        val big = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
        @Composable fun Price() = amount?.let { Text(it, style = Type.amountBody.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), modifier = Modifier.testTag("card:amount:${t.number}")) }
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            Box(Modifier.align(Alignment.CenterVertically)) { GarmentIcon(t.garment) }
            Column(Modifier.weight(1f)) {
                FitText(t.number, Type.number, Modifier.fillMaxWidth())
                customer?.let { NameText(it, Type.bodyStrong, Modifier.testTag("card:customer:${t.number}")) }
                Text(t.label.ifBlank { S("garment.${t.garment}") }, style = Type.body)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Tokens.small)) {
                    // A late date has a clock, so red is not the only sign.
                    if (overdue) AppIcon("schedule", tint = Tokens.pinRed, size = Type.iconSizeChip)
                    Text(dayText(t.dueDate), style = Type.small.copy(color = if (overdue) Tokens.pinRed else Tokens.inkSoft, fontWeight = if (overdue) androidx.compose.ui.text.font.FontWeight.SemiBold else null))
                }
                if (big) FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.inner), itemVerticalAlignment = Alignment.CenterVertically) {
                    Price(); StatusPill(t.state)
                }
            }
            if (!big) Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                Price(); StatusPill(t.state)
            }
        }
        if (t.openPins > 0 || outOfDate) {
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalAlignment = Alignment.CenterVertically) {
                if (t.openPins > 0) {
                    PinMark(true)
                    Text(S("s4.pinCount", "n" to t.openPins), style = Type.small.copy(color = Tokens.pinRed))
                }
                if (outOfDate) Text(S("s2.outOfDate"), style = Type.label.copy(color = Tokens.pinRed), modifier = Modifier.border(Tokens.rule, Tokens.pinRed, RoundedCornerShape(Tokens.tight)).padding(Tokens.badgePad))
            }
        }
    }
}

// ---- S3. New ticket ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewTicketScreen(core: Core, nav: Nav, editId: String?) {
    val existing = editId?.let { core.workspace.value.tickets[it] }
    androidx.compose.runtime.LaunchedEffect(Unit) { if (editId == null) core.usage.count("ticket_new_start") }
    var number by rememberSaveable { mutableStateOf(existing?.number ?: core.newNumber()) }
    var garment by rememberSaveable { mutableStateOf(existing?.garment) }
    var label by rememberSaveable { mutableStateOf(existing?.label ?: "") }
    var cut by remember { mutableIntStateOf(0) }
    var due by rememberSaveable { mutableStateOf(existing?.dueDate ?: Dates.defaultDue(core.env.today())) }
    var rush by rememberSaveable { mutableStateOf(existing?.rush ?: false) }
    var showCustomer by remember { mutableStateOf(false) }
    var showDate by remember { mutableStateOf(false) }
    val oldCustomer = existing?.let { core.customerOf(it) }
    var name by rememberSaveable { mutableStateOf(oldCustomer?.name ?: "") }
    var phone by rememberSaveable { mutableStateOf(oldCustomer?.phone ?: "") }
    var email by rememberSaveable { mutableStateOf(oldCustomer?.email ?: "") }
    fun customer(): Customer? = if (name.isBlank()) null else Customer(oldCustomer?.id ?: core.newId(), name.take(80), phone.ifBlank { null }?.take(40), email.ifBlank { null }?.take(120), oldCustomer?.createdAt ?: core.now(), core.now())
    fun save(): String? {
        val g = garment ?: return null
        if (existing != null) {
            customer()?.let { core.saveCustomer(it) }
            return if (core.updateTicket(existing.id) { it.copy(garment = g, label = label, dueDate = due, rush = rush, customerRef = customer()?.id ?: it.customerRef) }) existing.id else null
        }
        return core.createTicket(com.midknightltd.chalkticket.data.Core.TicketDraft(number, g, label, due, rush, customer()))
    }
    Screen(if (existing != null) S("s4.menu.editGarment") else S("s3.title"), barState(core, nav), onBack = { nav.back() }, tag = "S3",
        footer = {
            if (existing == null) TapeButton(S("s3.saveAndWrite"), { save()?.let { nav.replace(Route.Ticket(it)); nav.go(Route.Note(it)) } }, Modifier.fillMaxWidth(), enabled = garment != null)
            ButtonRow {
                PaperButton(S("common.cancel"), { nav.back() }, Modifier.weight(1f))
                (if (existing == null) PaperButton(S("common.save"), { save()?.let { nav.replace(Route.Ticket(it)) } }, Modifier.weight(1f), enabled = garment != null)
                else TapeButton(S("common.save"), { if (save() != null) nav.back() }, Modifier.weight(1f), enabled = garment != null))
            }
        }) {
        // "New number" goes under the number when both do not fit on one row.
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            Text(S("s3.number", "number" to number), style = Type.number, modifier = Modifier.padding(end = Tokens.gap).testTag("s3:number"))
            if (existing == null) LinkButton(S("s3.newNumber"), { number = core.newNumber() })
        }
        if (garment == null) Text(S("s3.pickGarment"), style = Type.small)
        val garments = listOf("trousers", "jeans", "skirt", "dress", "jacket", "coat", "shirt", "other")
        // Four tiles a row, two when the phone's font is large, so a garment name never breaks in the middle.
        val perRow = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) 2 else 4
        for (rowItems in garments.chunked(perRow)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                for (g in rowItems) GarmentTile(g, garment == g, Modifier.weight(1f)) { garment = g }
            }
        }
        InkField(label, { v -> cut = if (v.length > 60) v.length else 0; label = v.take(60) }, S("s3.label"), hint = S("s3.labelHint"),
            helper = S("s3.labelHelper"), error = if (cut > 0) S("s3.labelCut", "n" to cut) else null)
        NavRow(S("s3.due"), { showDate = true }, value = dayText(due))
        SwitchRow(S("s3.rush"), rush, { rush = it })
        NavRow(S("s3.customer"), { showCustomer = !showCustomer }, value = name.ifBlank { null })
        if (showCustomer) {
            PaperCard(tag = "customerSheet") {
                InkField(name, { name = it.take(80) }, S("s3.customer.name"))
                InkField(phone, { phone = it.take(40) }, S("s3.customer.phone"))
                InkField(email, { email = it.take(120) }, S("s3.customer.email"))
            }
        }
    }
    if (showDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = runCatching { LocalDate.parse(due).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull())
        ThemedDateDialog(onDismissRequest = { showDate = false },
            confirmButton = { TapeButton(S("common.ok"), { state.selectedDateMillis?.let { due = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }; showDate = false }) },
            dismissButton = { PaperButton(S("common.cancel"), { showDate = false }) }) { ThemedDatePicker(state) }
    }
}

@Composable
private fun GarmentTile(g: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .heightIn(min = Tokens.garmentTile)
            .background(if (selected) Tokens.tape else Tokens.card, RoundedCornerShape(Tokens.corner))
            .border(if (selected) Tokens.outline else Tokens.hair, Tokens.ink, RoundedCornerShape(Tokens.corner))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(Tokens.inner)
            .testTag("garment:$g"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Tokens.tight),
    ) {
        GarmentIcon(g, size = Tokens.garmentIcon)
        Text(S("garment.$g"), style = Type.small.copy(color = Tokens.ink), textAlign = TextAlign.Center)
    }
}

/** Set when "Delete my data" finished every step; S1 shows the final words until the tour ends (spec C 4232). */
internal const val DELETED_NOTICE = "deleted.notice"

@Composable
internal fun ReadModelNotice(core: Core, gate: GateState, missing: String = "err.deviceMissing") {
    val scope = rememberCoroutineScope()
    val words = when (gate) {
        is GateState.Ready -> return
        is GateState.CanDownload -> S("s0.canDownload")
        is GateState.Downloading -> gate.percent?.let { S("s0.downloading", "pct" to it) } ?: S("s0.downloadingNoPct")
        is GateState.DownloadFailed -> S("s0.error")
        is GateState.CheckFailed -> S("gate.check_failed")
        GateState.Checking -> S("s0.downloadingNoPct")
        GateState.Missing -> S(missing)
    }
    Text(words, style = Type.body, modifier = Modifier.testTag("s5:who"))
    if (gate is GateState.CheckFailed) {
        PaperButton(S("common.tryAgain"), { scope.launch { core.gate.refresh() } })
    }
    if (gate is GateState.CanDownload || gate is GateState.DownloadFailed) {
        PaperButton(S(if (gate is GateState.DownloadFailed) "common.tryAgain" else "s0.get"), { scope.launch { core.getModel() } })
    }
}
