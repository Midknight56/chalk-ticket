package com.midknightltd.chalkticket.ui

import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.rememberTextMeasurer
import com.midknightltd.chalkticket.data.useOlderShop
import com.midknightltd.chalkticket.data.olderShops
import androidx.compose.ui.platform.LocalUriHandler
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.midknightltd.chalkticket.BuildConfig
import com.midknightltd.chalkticket.data.CopyResult
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.Customer
import com.midknightltd.chalkticket.data.Features
import com.midknightltd.chalkticket.data.FoundPrice
import com.midknightltd.chalkticket.data.ImportResult
import com.midknightltd.chalkticket.data.PriceRowRec
import com.midknightltd.chalkticket.data.StoreJson
import com.midknightltd.chalkticket.data.priceRoomFor
import com.midknightltd.chalkticket.data.SheetRequest
import com.midknightltd.chalkticket.data.backupJson
import com.midknightltd.chalkticket.data.clearDevice
import com.midknightltd.chalkticket.data.copyIn
import com.midknightltd.chalkticket.data.deleteMyData
import com.midknightltd.chalkticket.data.importPrices
import com.midknightltd.chalkticket.data.LinkView
import com.midknightltd.chalkticket.data.mergeOpenedBackup
import com.midknightltd.chalkticket.data.openBackup
import com.midknightltd.chalkticket.data.MergeCounts
import com.midknightltd.chalkticket.data.previewBackup
import com.midknightltd.chalkticket.data.removePrice
import com.midknightltd.chalkticket.data.saveImported
import com.midknightltd.chalkticket.data.savePrice
import com.midknightltd.chalkticket.data.saveBackup
import com.midknightltd.chalkticket.data.sheetLines
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Price
import com.midknightltd.chalkticket.logic.Units
import com.midknightltd.hybridkit.base.CloudState
import com.midknightltd.hybridkit.base.SignInState
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.ledger.FeatureCounts
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.Payload
import com.midknightltd.hybridkit.queue.CloudJob
import com.midknightltd.hybridkit.queue.JobStatus
import kotlinx.coroutines.launch

// ---- More ----

@Composable
fun MoreScreen(core: Core, nav: Nav) {
    Screen(S("nav.more"), barState(core, nav), tab = Tab.MORE, onTab = { nav.tab(it) }, tag = "More") {
        NavRow(S("s12.title"), { nav.go(Route.History) })
        NavRow(S("s14.title"), { nav.go(Route.Ledger) })
        NavRow(S("s0.title"), { nav.go(Route.Gate) })
        NavRow(S("s15.title"), { nav.go(Route.Settings) })
        NavRow(S("s16.title"), { nav.go(Route.About) })
        // The policy page the web build makes from PRIVACY.md, opened in the browser.
        val uri = LocalUriHandler.current
        NavRow(S("more.privacy"), { uri.openUri(PRIVACY_URL) })
    }
}

/** The hosted policy page (firebase.json /privacy). */
const val PRIVACY_URL = "https://chalk-ticket-mk.web.app/privacy"

// ---- S12. History ----

@Composable
fun HistoryScreen(core: Core, nav: Nav) {
    val w by core.workspace.collectAsState()
    val online by core.env.signal.online.collectAsState()
    var search by rememberSaveable { mutableStateOf("") }
    var shown by rememberSaveable { mutableIntStateOf(50) }
    val all = w.closedTickets.filter { t ->
        val q = search.trim()
        q.isEmpty() || t.number.contains(q, true) || t.label.contains(q, true) || S("garment.${t.garment}").contains(q, true)
    }.sortedByDescending { it.updatedAt }
    Screen(S("s12.title"), barState(core, nav), onBack = { nav.back() }, tag = "S12") {
        InkField(search, { search = it }, S("s12.search"))
        if (!online) Text(S("s12.offline"), style = Type.small)
        if (all.isEmpty()) EmptyState(S("s12.empty"))
        for (t in all.take(shown)) TicketCard(t, false, false) { nav.go(Route.Ticket(t.id)) }
        if (all.size > shown) PaperButton(S("s2.loadMore"), { shown += 50 }, Modifier.fillMaxWidth())
    }
}

// ---- S13. Prices ----

@Composable
fun PricesScreen(core: Core, nav: Nav) {
    val w by core.workspace.collectAsState()
    val online by core.env.signal.online.collectAsState()
    val scope = rememberCoroutineScope()
    var edit by remember { mutableStateOf<PriceRowRec?>(null) }
    var paste by rememberSaveable { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<List<FoundPrice>?>(null) }
    var foundLines by remember { mutableStateOf<List<com.midknightltd.chalkticket.logic.PriceImport.Line>>(emptyList()) }
    // A list that waited for signal and has now been read: its rows wait here for review.
    val waitingRows by core.queuedPrices.collectAsState()
    LaunchedEffect(waitingRows) { waitingRows?.let { found = it.rows; foundLines = it.lines; core.queuedPrices.value = null } }
    var loading by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var askRemove by remember { mutableStateOf<String?>(null) }
    var capHit by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val keepFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        val f = found
        if (uri != null && f != null) runCatching {
            val json = StoreJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(PriceRowRec.serializer()), f.filter { it.keep }.map { it.row })
            context.contentResolver.openOutputStream(uri)!!.use { it.write(json.toByteArray()) }
        }
    }
    // Why Paste is off, said truly: the person's own switch, no settings fetched yet (it needs signal once), or a region
    // with no cloud steps.
    val cloud = core.cloudState()
    val ownSwitch = w.shop?.deviceOnly == true
    val deviceOnly = ownSwitch || cloud != CloudState.ON
    fun blank() = PriceRowRec(id = core.newId(), label = "", op = "shorten", priceMinor = 0, currency = core.shop?.currency ?: "USD", createdAt = "", updatedAt = "")
    Screen(S("s13.title"), barState(core, nav), tab = Tab.PRICES, onTab = { nav.tab(it) }, tag = "S13",
        footer = {
            ButtonRow {
                PaperButton(S("s13.paste"), { paste = "" }, Modifier.weight(1f), enabled = !deviceOnly)
                TapeButton(S("s13.add"), { if (core.priceRoomFor(1)) edit = blank() else note = S("s13.cap") }, Modifier.weight(1f))
            }
            if (deviceOnly) Text(
                S(if (ownSwitch) "s13.deviceOnly" else if (cloud == CloudState.NOT_CHECKED) "common.needsSignal" else "s15.cloudOffRegion"),
                style = Type.small,
            )
        }) {
        if (note != null) Band(note!!, red = false)
        if (loading) Text(S("s13.loading"), style = Type.bodyStrong, modifier = Modifier.testTag("s13:loading"))
        val f = found
        if (f != null) {
            // 16.A6: the review in the order of the list; each found row once, at its first line; rows on no line at the end.
            val byId = f.withIndex().associateBy { it.value.row.id }
            val shown = mutableSetOf<String>()
            val order = mutableListOf<Any>()
            for ((li, l) in foundLines.withIndex()) when (l) {
                is com.midknightltd.chalkticket.logic.PriceImport.Line.Kept -> l.rowIds.filter { it !in shown && it in byId }.forEach { shown += it; order += byId.getValue(it) }
                else -> order += li to l
            }
            f.withIndex().filter { it.value.row.id !in shown }.forEach { order += it }
            for (item in order) {
                if (item is Pair<*, *>) {
                    val li = item.first as Int
                    when (val l = item.second) {
                        is com.midknightltd.chalkticket.logic.PriceImport.Line.Heading -> Text(l.line, style = Type.bodyStrong, modifier = Modifier.testTag("import-heading:$li"))
                        is com.midknightltd.chalkticket.logic.PriceImport.Line.NotImported -> Row(Modifier.fillMaxWidth().testTag("import-skipped:$li"), horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                            Text("“${l.line}”", style = Type.small, modifier = Modifier.weight(1f))
                            Text(S("s13.notImported"), style = Type.small.copy(color = Tokens.pinRed))
                        }
                        else -> {}
                    }
                    continue
                }
                @Suppress("UNCHECKED_CAST") val (i, p) = item as IndexedValue<FoundPrice>
                PaperCard(tag = "found:$i") {
                    Text("“${p.row.quote}”", style = Type.small)
                    Text("${p.row.label} · ${money(core, p.row.priceMinor)}", style = Type.bodyStrong)
                    if (p.twoPrices) Row { PinMark(false); Text(S("s13.pin.twoPrices"), style = Type.small.copy(color = Tokens.thread)) }
                    if (p.check) Row { PinMark(false); Text(S("s13.pin.check"), style = Type.small.copy(color = Tokens.thread)) }
                    SwitchRow(S("s13.keep"), p.keep, { k -> found = f.toMutableList().also { it[i] = p.copy(keep = k) } })
                }
            }
            if (capHit) Band(S("s13.cap"))
            if (capHit) PaperButton(S("s13.keepFile"), { keepFile.launch("chalk-ticket-price-import.json") }, Modifier.fillMaxWidth(), tag = "s13:keepFile")
            TapeButton(S("s13.saveRows"), {
                val n = core.saveImported(f)
                if (n < 0) capHit = true else { capHit = false; note = S("s13.done", "added" to n, "dropped" to f.size - n); found = null }
            }, Modifier.fillMaxWidth())
        } else if (paste != null) {
            InkField(paste!!, { paste = it.take(20000) }, S("s13.paste"), singleLine = false, minLines = 6, tag = "paste")
            TapeButton(if (online) S("s13.read") else S("s5.readLater"), {
                val text = paste!!
                loading = true
                scope.launch {
                    when (val r = core.importPrices(text)) {
                        is ImportResult.Rows -> { found = r.rows; foundLines = r.lines; note = if (r.dropped > 0) S("s13.done", "added" to 0, "dropped" to r.dropped) else null; paste = null }
                        ImportResult.Queued -> { note = S("s6.waitingCloud"); paste = null }
                        ImportResult.NotSent -> {}
                        is ImportResult.Failed -> note = failureText(r.kind)
                    }
                    loading = false
                }
            }, Modifier.fillMaxWidth(), enabled = !paste.isNullOrBlank() && !loading)
        }
        if (w.priceRows.isEmpty() && found == null && paste == null) EmptyState(S("s13.empty"))
        for (r in w.priceRows.sortedBy { it.label.lowercase() }) {
            PaperCard(onClick = { edit = r }, tag = "row:${r.id}") {
                Row {
                    NameText(r.label, Type.bodyStrong, Modifier.weight(1f))
                    Text(money(core, r.priceMinor), style = Type.amountBody)
                }
                Text(listOf(if (r.garment == "any") S("s13.any") else S("garment.${r.garment}"), if (r.part == "any") S("s13.any") else partWord(r.part), opWord(r.op), S("chargeScope.${r.chargeScope}")).joinToString(" · "), style = Type.small)
            }
        }
    }
    edit?.let { r -> PriceSheet(core, r, onDone = { edit = null }, onRemove = { askRemove = r.id; edit = null }) }
    askRemove?.let { id -> AskDialog(S("s13.removeAsk"), { core.removePrice(id); askRemove = null }, { askRemove = null }) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PriceSheet(core: Core, r: PriceRowRec, onDone: () -> Unit, onRemove: () -> Unit) {
    var label by remember { mutableStateOf(r.label) }
    var garment by remember { mutableStateOf(r.garment) }
    var part by remember { mutableStateOf(r.part) }
    var op by remember { mutableStateOf(r.op) }
    var scopeWord by remember { mutableStateOf(r.chargeScope) }
    val digits = Price.currencyDigits(r.currency)
    var price by remember { mutableStateOf(if (r.priceMinor > 0) java.math.BigDecimal.valueOf(r.priceMinor, digits).toPlainString() else "") }
    var err by remember { mutableStateOf(false) }
    ThemedSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Tokens.paper) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Tokens.edge).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            InkField(label, { label = it.take(60) }, S("s13.col.job"))
            SectionTitle(S("s13.col.garment"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                for (g in listOf("any", "trousers", "jeans", "skirt", "dress", "jacket", "coat", "shirt", "other")) ChoiceChip(if (g == "any") S("s13.any") else S("garment.$g"), garment == g, { garment = g }, tag = "pg:$g")
            }
            SectionTitle(S("s13.col.part"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                for (p in listOf("any") + Part.entries.map { it.name }) ChoiceChip(if (p == "any") S("s13.any") else partWord(p), part == p, { part = p }, tag = "pp:$p")
            }
            SectionTitle(S("s13.col.do"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                for (o in Op.entries.map { it.name }.filter { it != "cancel" }) ChoiceChip(opWord(o), op == o, { op = o }, tag = "po:$o")
            }
            SectionTitle(S("s13.col.scope"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                for (s in listOf("each_side", "both", "whole_garment")) ChoiceChip(S("chargeScope.$s"), scopeWord == s, { scopeWord = s }, tag = "ps:$s")
            }
            InkField(price, { price = it.take(12) }, S("s13.col.price"), keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal), error = if (err) S("s11.err") else null, style = Type.amount, tag = "price")
            ButtonRow {
                if (r.createdAt.isNotEmpty()) PaperButton(S("common.remove"), onRemove, Modifier.weight(1f), danger = true)
                TapeButton(S("common.save"), {
                    val minor = (Units.parsePriceField(price, digits) as? com.midknightltd.chalkticket.logic.PriceResult.Ok)?.minor
                    if (minor == null || minor <= 0 || label.isBlank()) err = true
                    else { core.savePrice(r.copy(label = label, garment = garment, part = part, op = op, chargeScope = scopeWord, priceMinor = minor)); onDone() }
                }, Modifier.weight(1f))
            }
        }
    }
}

// ---- S14. Ledger ----

@Composable
fun LedgerScreen(core: Core, nav: Nav) {
    val online by core.env.signal.online.collectAsState()
    val scope = rememberCoroutineScope()
    var counts by remember { mutableStateOf<List<FeatureCounts>>(emptyList()) }
    var bytes by remember { mutableStateOf(0L) }
    var last by remember { mutableStateOf<List<com.midknightltd.hybridkit.ledger.LedgerEntry>>(emptyList()) }
    var jobs by remember { mutableStateOf<List<CloudJob>>(emptyList()) }
    var showJobs by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) {
        jobs = core.env.jobStore.all().filter { it.status in LISTED }
        val waiting = jobs.filter { it.status == JobStatus.WAITING || it.status == JobStatus.WAITING_QUOTA }.groupingBy { kindToFeature(it.kind) }.eachCount()
        counts = core.ledger.counts(Features.all, waiting)
        bytes = core.ledger.sentBytes()
        last = core.env.ledgerStore.all().takeLast(20).reversed()
    }
    Screen(S("s14.title"), barState(core, nav), onBack = { nav.back() }, tag = "S14") {
        PaperCard { Text(S("s14.card"), style = Type.body) }
        if (counts.all { it.onDevice + it.inCloud + it.byApp + it.waiting == 0 }) Text(S("s14.empty"), style = Type.small)
        for (c in counts) {
            PaperCard(tag = "count:${c.feature}") {
                Text(S(featureKey(c.feature)), style = Type.label)
                // Three counts side by side; at a large text size one under the other, so no label breaks inside a word.
                if (largeText()) Column(verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                    Count(S("s14.device"), c.onDevice, Tokens.leaf, Modifier.fillMaxWidth())
                    Count(S("s14.cloud"), c.inCloud, Tokens.thread, Modifier.fillMaxWidth())
                    Count(S("s14.waiting"), c.waiting, Tokens.ink, Modifier.fillMaxWidth())
                } else Row(horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
                    Count(S("s14.device"), c.onDevice, Tokens.leaf, Modifier.weight(1f))
                    Count(S("s14.cloud"), c.inCloud, Tokens.thread, Modifier.weight(1f))
                    Count(S("s14.waiting"), c.waiting, Tokens.ink, Modifier.weight(1f))
                }
                if (c.waiting > 0) LinkButton(S("s14.waiting"), { showJobs = !showJobs })
            }
        }
        // Waiting jobs open from the count; failed (spec line 1801) and blocked jobs always show, each with its own way back.
        for (j in jobs.filter { (showJobs || it.status == JobStatus.FAILED || it.status == JobStatus.BLOCKED) && it.status != JobStatus.SUPERSEDED }) PaperCard(tag = "job:${j.id}") {
            Text(S(featureKey(kindToFeature(j.kind))), style = Type.label)
            when (j.status) {
                JobStatus.FAILED -> Text(S("s14.failed"), style = Type.small.copy(color = Tokens.pinRed))
                JobStatus.BLOCKED -> Text(S("s14.blocked"), style = Type.small.copy(color = Tokens.pinRed))
                else -> {}
            }
            ButtonRow {
                val again = if (j.status == JobStatus.BLOCKED) "s14.tryNow" else "s14.runNow"
                PaperButton(S(again), { scope.launch { core.queue.runNow(j.id); core.queue.runDue(online); tick++ } }, Modifier.weight(1f), enabled = online, tag = "${again.replace('.', ':')}:${j.id}")
                PaperButton(S("common.remove"), { scope.launch { core.queue.remove(j.id); tick++ } }, Modifier.weight(1f), danger = true, tag = "s14:remove:${j.id}")
            }
        }
        // Spec C 3747 and S14 jobs: reads the tailor's own changes got ahead of, listed on their own (never run again).
        val proposals by core.proposals.collectAsState()
        for (j in jobs.filter { it.status == JobStatus.SUPERSEDED }) PaperCard(tag = "superseded:${j.id}") {
            Text(S(featureKey(kindToFeature(j.kind))), style = Type.label)
            Text(S("s14.superseded"), style = Type.small)
            val target = j.target?.split('/')?.takeIf { it.size == 2 }
            ButtonRow {
                if (j.result != null && target != null && proposals[target[1]] != null) {
                    PaperButton(S("s14.reviewReturned"), { nav.go(Route.Review(target[0], target[1])) }, Modifier.weight(1f), tag = "s14:review:${j.id}")
                }
                PaperButton(S("common.remove"), { scope.launch { core.queue.remove(j.id); tick++ } }, Modifier.weight(1f), danger = true, tag = "s14:remove:${j.id}")
            }
        }
        MoneyRow(S("s14.bytes"), "$bytes")
        SectionTitle(S("s14.last"))
        for (e in last) {
            Row(Modifier.fillMaxWidth().testTag("call")) {
                Text(timeText(java.time.Instant.ofEpochMilli(e.at).toString()), style = Type.small, modifier = Modifier.weight(1f))
                Text(S(featureKey(e.feature)), style = Type.small, modifier = Modifier.weight(1f))
                Text(when (e.side) { Side.DEVICE -> S("s14.device"); Side.CLOUD -> S("s14.cloud"); else -> S("s14.app") } + " · ${e.ms} ms", style = Type.small, modifier = Modifier.weight(1.2f))
            }
            e.cloudModel?.let { CloudModelName(it, Type.monoSmall) }
        }
    }
}

@Composable
private fun CloudModelName(name: String, style: TextStyle) {
    // Mark each existing hyphen as a wrap point. Keep the original name for accessibility.
    Text(
        name.replace("-", "-\u200B"),
        style = style,
        modifier = Modifier.fillMaxWidth().semantics { text = AnnotatedString(name) },
    )
}

private fun kindToFeature(kind: String) = when (kind) {
    "read_note" -> Features.READ
    "second_read" -> Features.SECOND
    "price_list" -> Features.PRICES
    else -> Features.COPY
}

private fun featureKey(f: String) = when (f) {
    Features.READ -> "s14.f.read"
    Features.SECOND -> "s14.f.second"
    Features.PRICES -> "s14.f.prices"
    else -> "s14.f.copy"
}

@Composable
private fun Count(label: String, n: Int, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier) {
        Text("$n", style = Type.amount.copy(color = color))
        Text(label, style = Type.small)
    }
}

// ---- S15. Settings ----

/** Gets a Google ID token for Link Google. Tests give their own; the app uses Credential Manager. */
val LocalGoogleToken = androidx.compose.runtime.staticCompositionLocalOf<(suspend (android.content.Context) -> String?)?> { null }

/** The Activity under a context: Credential Manager needs one for its picker, and Compose may hand a ContextWrapper. */
fun activityOf(ctx: android.content.Context): android.content.Context {
    var c = ctx
    while (c !is android.app.Activity && c is android.content.ContextWrapper) c = c.baseContext
    return c
}

@Composable
fun SettingsScreen(core: Core, nav: Nav) {
    val w by core.workspace.collectAsState()
    var newCurrency by remember { mutableStateOf<String?>(null) }
    val sign by core.env.account.state.collectAsState()
    val online by core.env.signal.online.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shop = w.shop ?: return
    var includeCustomers by rememberSaveable { mutableStateOf(false) }
    var ask by remember { mutableStateOf<String?>(null) }
    var deleteText by remember { mutableStateOf("") }
    var backupText by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    // Older shops: open or not, and the kept shop picked (read only until "Use this shop here").
    var olderOpen by remember { mutableStateOf(false) }
    var olderPicked by remember { mutableStateOf<String?>(null) }
    var olderTick by remember { mutableStateOf(0) }
    // Delete my data: "working" while it runs, "failed" when it stopped part way (shown under its row, as web does).
    var deleteState by remember { mutableStateOf("idle") }
    fun runDelete() {
        deleteState = "working"
        // Spec C 4232: every step done; S1 says so until the tour ends (kept on this device, so a restart still says it).
        scope.launch { if (core.deleteMyData()) { core.env.prefs.putString(DELETED_NOTICE, "1"); deleteState = "idle"; nav.reset(Route.Tour) } else deleteState = "failed" }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) message = if (core.saveBackup({ json -> context.contentResolver.openOutputStream(uri)!!.use { it.write(json.toByteArray()) } }, includeCustomers)) S("s15.backupSaved") else S("s15.backupFailed")
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) backupText = runCatching { context.contentResolver.openInputStream(uri)!!.use { s -> if (s.available() > 50_000_000) null else s.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
            .also {
                core.openBackup(it)
                if (it == null) message = S("s15.backupTooBig")
            }
    }
    val cloud = core.cloudState()
    Screen(S("s15.title"), barState(core, nav), onBack = { nav.back() }, tag = "S15") {
        if (message != null) Band(message!!, red = false)
        SectionTitle(S("s15.shop"))
        InkField(shop.shopName, { v -> core.updateShop { it.copy(shopName = v.take(60)) } }, S("s15.shopName"))
        Text(S("s15.unit"), style = Type.label)
        Row(horizontalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            for (u in listOf("cm", "in")) ChoiceChip(u, shop.unit == u, { core.updateShop { it.copy(unit = u) } }, tag = "unit:$u")
        }
        // 16.A5: a currency change starts a new price list; old rows and versions keep their own currency.
        CurrencyPicker(shop.currency) { c -> if (c != shop.currency) newCurrency = c }
        newCurrency?.let { c -> AskDialog(S("s13.newCurrency", "currency" to c), { newCurrency = null; core.updateShop { it.copy(currency = c) } }, { newCurrency = null }) }
        PercentField(S("s15.tax"), shop.taxPct, 30.0) { p -> core.updateShop { it.copy(taxPct = p) } }
        PercentField(S("s15.rushPct"), shop.rushPct, 100.0) { p -> core.updateShop { it.copy(rushPct = p) } }
        HorizontalDivider(color = Tokens.ink.copy(alpha = 0.2f))
        SectionTitle(S("s15.models"))
        NavRow(barState(core, nav).model, { nav.go(Route.Gate) }, value = S("s15.open"))
        // Before the first settings fetch of this run the region is not known: nothing is said to be off or on for it.
        val region = core.config.cloudState(userSwitch = true)
        val regionOff = region == CloudState.NOT_OFFERED
        val unknown = region == CloudState.NOT_CHECKED
        SwitchRow(S("s15.deviceOnly"), shop.deviceOnly || regionOff, { on -> if (on) core.usage.count("private_on") else core.usage.count("private_off"); core.updateShop { it.copy(deviceOnly = on) } }, enabled = !regionOff,
            note = if (unknown) S("common.needsSignal") else if (regionOff) S("s15.cloudOffRegion") else null)
        SwitchRow(S("s15.secondReader"), shop.secondReader, { on -> core.updateShop { it.copy(secondReader = on) } }, enabled = cloud == CloudState.ON)
        val models = core.config.models("model_step_down")
        if (models.isNotEmpty()) {
            if (largeText()) Column(Modifier.fillMaxWidth()) {
                Text(S("s15.cloudModels"), style = Type.body)
                models.forEach { CloudModelName(it, Type.monoBody) }
            } else MoneyRow(S("s15.cloudModels"), models.joinToString(", "))
        }
        MoneyRow(S("s15.cloudSteps"), if (cloud == CloudState.ON) S("s15.cloudOn") else if (unknown) S("common.needsSignal") else if (regionOff) S("s15.cloudOffRegion") else S("chip.model.deviceOnly"))
        if (regionOff) Text(S("s15.cloudNotOffered"), style = Type.small, modifier = Modifier.testTag("s15:notOffered"))
        HorizontalDivider(color = Tokens.ink.copy(alpha = 0.2f))
        SectionTitle(S("s15.whatGoesUp"))
        Text(S("s15.whatGoesUp.text"), style = Type.small)
        NavRow(S("s15.showLast"), { nav.go(Route.Sent) })
        HorizontalDivider(color = Tokens.ink.copy(alpha = 0.2f))
        SectionTitle(S("s15.account"))
        when (val s = sign) {
            is SignInState.SignedIn -> {
                s.linkedEmail?.let { e -> Text("${e.first()}…@${e.substringAfter('@')}", style = Type.body) }
                // Link Google in every build: the debug and release keys each have a sign in client in the config file.
                // When that Google account already has its own shop, the person picks "Open it" or "Move tickets"
                // (spec line 3497); every other failure shows its own line; a closed picker says the sign in did not finish.
                val webClient = remember { context.resources.getIdentifier("default_web_client_id", "string", context.packageName) }
                val tokenHook = LocalGoogleToken.current
                val flow = core.linkFlow
                val lv by flow.view.collectAsState()
                val busy = lv is LinkView.Busy
                if (s.linkedEmail == null && (tokenHook != null || webClient != 0)) {
                    val token: suspend () -> String? = {
                        val activity = activityOf(context)
                        if (tokenHook != null) tokenHook(activity)
                        // A closed picker is null (nothing shown); a failed picker throws (the failure line).
                        else when (val t = com.midknightltd.hybridkit.base.GoogleSignIn.idToken(activity, context.getString(webClient))) {
                            is com.midknightltd.hybridkit.base.GoogleToken.Token -> t.idToken
                            is com.midknightltd.hybridkit.base.GoogleToken.Cancelled -> null
                            is com.midknightltd.hybridkit.base.GoogleToken.Failed -> error("Google sign in failed: ${t.reason}")
                        }
                    }
                    PaperButton(if (online) S("s15.link") else S("common.needsSignal"), {
                        scope.launch { flow.link(token) }
                    }, Modifier.fillMaxWidth(), enabled = online && !busy, tag = "link")
                    PaperButton(S("s15.useExisting"), { scope.launch { flow.useExisting(token) } }, Modifier.fillMaxWidth(), enabled = online && !busy)
                    // Said once: the open question says the same under Open it.
                    if (lv !is LinkView.InUse && lv !is LinkView.MovePreview) Text(S("s15.useExistingNote"), style = Type.small)
                } else if (s.linkedEmail == null) Text(S("s15.link") + " · " + S("common.needsSignal").takeIf { !online }.orEmpty(), style = Type.small)
                LaunchedEffect(lv) { if (lv is LinkView.Done) message = S("common.done") }
                when (val v = lv) {
                    is LinkView.Failed -> Text(S("s15.linkFailed"), style = Type.body.copy(color = Tokens.thread), modifier = Modifier.testTag("link:failed"))
                    is LinkView.Cancelled -> Text(S("s15.linkCancelled"), style = Type.body, modifier = Modifier.testTag("link:cancelled"))
                    is LinkView.OpenFailed -> Text(S("s21.openFailed"), style = Type.body.copy(color = Tokens.thread), modifier = Modifier.testTag("link:openFailed"))
                    is LinkView.InUse -> PaperCard(tag = "link:inUse") {
                        Text(S("s21.hasShop"), style = Type.body)
                        // Each choice says what it does to this device's tickets (20 Nov).
                        TapeButton(S("s21.openIt"), { scope.launch { flow.openIt() } }, Modifier.fillMaxWidth(), enabled = online)
                        Text(S("s21.openItNote"), style = Type.small)
                        PaperButton(S("s21.move"), { flow.move() }, Modifier.fillMaxWidth())
                        Text(S("s21.moveNote"), style = Type.small)
                    }
                    is LinkView.MovePreview -> PaperCard(tag = "link:move") {
                        Text(S("s21.movePreview", "n" to v.n), style = Type.body)
                        TapeButton(S("s21.move"), { scope.launch { flow.confirmMove() } }, Modifier.fillMaxWidth(), enabled = online)
                        PaperButton(S("common.cancel"), { flow.keep() }, Modifier.fillMaxWidth())
                    }
                    else -> Unit
                }
                PaperButton(S("s15.signOut"), { if (w.unsynced.isNotEmpty()) ask = "signOut" else scope.launch { core.env.account.signOut() } }, Modifier.fillMaxWidth())
            }
            else -> Text(S("s15.syncNotReady"), style = Type.small)
        }
        HorizontalDivider(color = Tokens.ink.copy(alpha = 0.2f))
        SectionTitle(S("s15.data"))
        NavRow(S("s15.customers"), { nav.go(Route.Customers) })
        NavRow(S("s15.olderShops"), { olderOpen = !olderOpen; olderPicked = null })
        if (olderOpen) {
            val rows = remember(olderTick, w) { core.olderShops() }
            fun rowText(o: com.midknightltd.chalkticket.data.OlderShop) =
                S("s15.olderRow", "date" to (o.savedAt?.let { timeText(it) } ?: ""), "n" to o.workspace.tickets.size)
            PaperCard(tag = "older") {
                val picked = rows.firstOrNull { it.name == olderPicked }
                if (picked != null) {
                    Text(rowText(picked), style = Type.body)
                    picked.workspace.shop?.shopName?.takeIf { it.isNotBlank() }?.let { Text(it, style = Type.small) }
                    picked.workspace.tickets.values.sortedBy { it.number }.forEach { tk ->
                        val name = tk.label.ifBlank { S("garment.${tk.garment}") }
                        Text("${tk.number} $name", style = Type.body)
                    }
                    Text(S("s15.olderUseNote"), style = Type.small)
                    TapeButton(S("s15.olderUse"), {
                        message = if (core.useOlderShop(picked.name)) S("common.done") else S("s15.olderUseFailed")
                        olderPicked = null; olderOpen = false; olderTick++
                    }, Modifier.fillMaxWidth())
                    PaperButton(S("common.cancel"), { olderPicked = null }, Modifier.fillMaxWidth())
                } else if (rows.isEmpty()) {
                    Text(S("s15.olderNone"), style = Type.small)
                } else rows.forEach { o -> PaperButton(rowText(o), { olderPicked = o.name }, Modifier.fillMaxWidth()) }
            }
        }
        SwitchRow(S("s15.backupCustomers"), includeCustomers, { includeCustomers = it })
        // 16.A7: a file with customers says so, and is saved only after a yes.
        if (includeCustomers) Text(S("s15.backupCustomersWarn"), style = Type.label.copy(color = Tokens.pinRed), modifier = Modifier.testTag("backup-customers-warn"))
        NavRow(S("s15.backup"), { if (includeCustomers) ask = "backupCustomers" else save.launch("chalk-ticket-backup.json") })
        NavRow(S("s15.openBackup"), { open.launch(arrayOf("application/json")) })
        backupText?.let { text ->
            val p = core.previewBackup(text)
            if (p == null || p.mismatch) Band(S(backupRefusalKey(p)!!))
            else PaperCard {
                Text(S("s15.backupSummary", "n" to p.tickets, "newer" to p.newerHere), style = Type.body)
                TapeButton(S("s15.merge"), { val c = core.mergeOpenedBackup(text); if (c != null) message = c.words(); backupText = null }, Modifier.fillMaxWidth())
            }
        }
        NavRow(S("s15.clear"), { ask = "clear" })
        SwitchRow(S("s15.shareUsage"), shop.shareUsage, { on -> core.updateShop { it.copy(shareUsage = on) } })
        NavRow(S("s15.delete"), { ask = "delete1" }, enabled = online && deleteState != "working", value = if (!online) S("common.needsSignal") else null)
        if (deleteState == "failed") Band(S("s15.deleteNotDone"), Modifier.testTag("delete-not-done")) {
            PaperButton(S("common.tryAgain"), { runDelete() }, enabled = online, danger = true)
        }
        NavRow(S("s15.about"), { nav.go(Route.About) })
    }
    when (ask) {
        "signOut" -> AskDialog(S("s15.signOutAsk"), { ask = null; scope.launch { core.env.account.signOut() } }, { ask = null }, yes = S("s15.keepAndSignOut"), no = S("s15.stay"))
        "backupCustomers" -> AskDialog(S("s15.backupCustomersWarn"), { ask = null; save.launch("chalk-ticket-backup.json") }, { ask = null })
        "clear" -> AskDialog(if (w.unsynced.isNotEmpty()) S("s15.clearAsk") else S("s15.clear") + "?", { ask = null; core.clearDevice(); nav.reset(Route.Tour) }, { ask = null })
        "delete1" -> AskDialog(S("s15.deleteAsk1"), { ask = "delete2" }, { ask = null })
        "delete2" -> ThemedDialog(
            onDismissRequest = { ask = null }, containerColor = Tokens.paper,
            text = { InkField(deleteText, { deleteText = it }, S("s15.deleteAsk2"), tag = "deleteText") },
            confirmButton = { TapeButton(S("s15.delete"), { ask = null; runDelete() }, enabled = deleteText == "DELETE") },
            dismissButton = { PaperButton(S("common.cancel"), { ask = null }) },
        )
    }
}

@Composable
private fun PercentField(label: String, value: Double, max: Double, onSet: (Double) -> Unit) {
    var text by remember(value) { mutableStateOf(if (value == 0.0) "" else value.toBigDecimal().stripTrailingZeros().toPlainString()) }
    var bad by remember { mutableStateOf(false) }
    InkField(text, { v ->
        text = v.take(7)
        val d = v.replace(',', '.').toDoubleOrNull() ?: if (v.isBlank()) 0.0 else null
        bad = d == null || d < 0 || d > max || v.substringAfter('.', "").length > 3
        if (!bad && d != null) onSet(d)
    }, label, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal), error = if (bad) "0 to ${max.toInt()}" else null, tag = label)
}

// ---- S16. About ----

@Composable
fun AboutScreen(core: Core, nav: Nav) {
    val context = LocalContext.current
    var licences by remember { mutableStateOf(false) }
    Screen(S("s16.title"), barState(core, nav), onBack = { nav.back() }, tag = "S16") {
        Text(S("s16.version", "v" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"), style = Type.bodyStrong)
        Text(S("app.maker"), style = Type.body)
        for (k in listOf("s16.model", "s16.code", "s16.you", "s16.appCheck", "s16.data", "s16.terms")) Text(S(k), style = Type.body)
        SectionTitle(S("s16.usage"))
        for (e in com.midknightltd.chalkticket.logic.Shared.json("rules/events.json").keys.filter { !it.startsWith("$") }) {
            Text(S("s16.count.$e"), style = Type.small)
        }
        NavRow(S("s16.licences"), { licences = !licences })
        if (licences) Text(LICENCES, style = Type.small)
        NavRow(S("s16.codeLink"), { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(CODE_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) })
    }
}

const val CODE_URL = "https://github.com/Midknight56/chalk-ticket"
private const val LICENCES = "Firebase Android SDK, AndroidX, Jetpack Compose, Kotlin and kotlinx: Apache License 2.0. Zilla Slab, Inter and IBM Plex Mono: SIL Open Font License 1.1."

/** Jobs S14 lists: waiting ones under their count, failed and blocked ones always. */
private val LISTED = setOf(JobStatus.WAITING, JobStatus.WAITING_QUOTA, JobStatus.FAILED, JobStatus.BLOCKED, JobStatus.SUPERSEDED)

// ---- S17. What goes up ----

@Composable
fun SentScreen(core: Core, nav: Nav) {
    val w by core.workspace.collectAsState()
    Screen(S("s17.title"), barState(core, nav), onBack = { nav.back() }, tag = "S17",
        footer = { TapeButton(S("common.close"), { nav.back() }, Modifier.fillMaxWidth()) }) {
        val last = w.lastSent
        if (last == null) {
            EmptyState(S("s17.nothing"))
        } else {
            Text(S("s17.lastAt", "time" to timeText(last.at)), style = Type.small)
            PayloadBox(last.text)
            Text(S("s17.size", "n" to last.bytes), style = Type.body)
            Text(S("s17.notSent"), style = Type.small)
        }
    }
}

@Composable
private fun PayloadBox(text: String, tag: String = "payload") {
    Text(text, style = Type.monoSmall, modifier = Modifier.fillMaxWidth().heightIn(max = Tokens.panelMax).verticalScroll(rememberScrollState())
        .background(Tokens.card, RoundedCornerShape(Tokens.corner)).border(Tokens.hair, Tokens.ink, RoundedCornerShape(Tokens.corner)).padding(Tokens.gap).testTag(tag))
}

@Composable
private fun PreviewPayload(payload: Payload, repair: String?, intro: String) {
    Text(S(intro), style = Type.body)
    PayloadBox(payload.text)
    Text(S("s17.size", "n" to payload.totalBytes), style = Type.body)
    if (repair != null) {
        Text(S("s17.repair"), style = Type.body)
        PayloadBox(repair, tag = "payload-repair")
        Text(S("s17.repairFill"), style = Type.small)
    }
    Text(S("s17.notSent"), style = Type.small)
    Text(S("s17.check"), style = Type.small.copy(color = Tokens.pinRed))
    Text(S("s17.appText", "n" to payload.textBytes + (repair?.toByteArray()?.size ?: 0)), style = Type.small)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotePreviewSheet(core: Core, payload: Payload, onClose: () -> Unit) {
    ThemedSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Tokens.edge).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(Tokens.gap),
        ) {
            Text(S("s17.title"), style = Type.title)
            PreviewPayload(payload, core.repairShown(payload.feature), "s17.introPreview")
            TapeButton(S("common.close"), onClose, Modifier.fillMaxWidth())
        }
    }
}

/** The sheet shown before anything leaves the phone. The answer is bound to the exact text shown. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatGoesUpSheet(core: Core, req: SheetRequest) {
    var dontShow by remember { mutableStateOf(false) }
    // The box shows only for a feature that may remember a yes (16.A7: C7 only).
    val allowSkip = core.whatGoesUp.canRemember(req.payload.feature)
    // Spec C 1255, 1256: with the device model ready a read goes up only for a part the device cannot read.
    val fallback = req.payload.feature == Features.READ && core.gate.isReady
    fun answer(d: Decision) {
        if (dontShow && allowSkip && d == Decision.SEND) core.whatGoesUp.setSkip(req.payload.feature, true)
        req.answer.complete(d)
    }
    ThemedSheet(onDismissRequest = { answer(Decision.NOT_NOW) }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Tokens.paper) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Tokens.edge).navigationBarsPadding().testTag("screen:S17sheet"), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            Text(S("s17.title"), style = Type.title)
            PreviewPayload(req.payload, core.repairShown(req.payload.feature), if (fallback) "s17.introFallback" else "s17.intro")
            if (allowSkip) SwitchRow(S("s17.dontShow"), dontShow, { dontShow = it })
            TapeButton(S(if (fallback) "s17.sendIfNeeded" else "s17.send"), { answer(Decision.SEND) }, Modifier.fillMaxWidth())
            ButtonRow {
                PaperButton(S("s17.notThisTime"), { answer(Decision.NOT_NOW) }, Modifier.weight(1f))
                PaperButton(S("s0.deviceOnly"), { answer(Decision.PRIVATE) }, Modifier.weight(1f))
            }
        }
    }
}

// ---- S18. Customer copy ----

/** The text the copy shares: the fixed words and the due date in the copy's language, then the sentences. */
internal fun copyShareText(
    core: Core,
    id: String,
    lang: String,
    result: CopyResult? = null,
    includeName: Boolean = false,
    typedExplanation: String = "",
): String = buildString {
    val w = core.workspace.value
    val t = w.tickets[id] ?: return@buildString
    val d = CopyDict.of(lang)
    val approved = w.versionsOf(id).isNotEmpty() && t.state != "fitted"
    fun cutWarning(key: String): String? = when (t.cutChoices.firstOrNull { it.key == key }?.choice) {
        "cut" -> d.fixed["cut"]
        "turn_up" -> d.fixed["turn_up"]
        else -> null
    }
    appendLine("${d.fixed["number"] ?: ""} ${t.number}")
    appendLine("${d.fixed["ready"] ?: ""} ${d.date(t.dueDate)}")
    // 16.A4: the name only after "Include customer name" in this share step.
    if (includeName) core.customerOf(t)?.let { appendLine(it.name) }
    if (!approved) d.fixed["notApproved"]?.let { appendLine(it) }
    if (lang != "en" && result is CopyResult.Ready) result.sentences.forEach { appendLine(it) }
    else core.sheetLines(id).forEach { l -> appendLine(l.sentence); cutWarning(l.key)?.let { appendLine(it) } }
    if ((result == CopyResult.DeviceTimeout || result == CopyResult.NeedsSignal) && typedExplanation.isNotBlank()) appendLine(typedExplanation.trim())
    if (!d.reviewed) d.fixed["checkTranslation"]?.let { appendLine(it) }
}

@Composable
fun CopyScreen(core: Core, nav: Nav, id: String) {
    val w by core.workspace.collectAsState()
    val t = w.tickets[id] ?: run { nav.back(); return }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val langs = listOf("en") + com.midknightltd.hybridkit.base.ModelConfig.splitList(core.env.configValue("copy_languages") ?: "es,fr").filter { it == "es" || it == "fr" }
    var lang by rememberSaveable { mutableStateOf("en") }
    var result by remember { mutableStateOf<CopyResult?>(null) }
    var loading by remember { mutableStateOf(false) }
    var spanishExplanation by rememberSaveable(id) { mutableStateOf("") }
    var frenchExplanation by rememberSaveable(id) { mutableStateOf("") }
    // 16.A4: off each time the copy opens; shown only when the ticket has a customer.
    var includeName by remember(id) { mutableStateOf(false) }
    val customer = core.customerOf(t)
    val english = core.sheetLines(id)
    // The tailor's choice for a shortened line, as web's copy.ts: "cut" or "turned up", nothing before a choice.
    fun cutWarning(key: String): String? = when (t.cutChoices.firstOrNull { it.key == key }?.choice) {
        "cut" -> S("fixed.cut")
        "turn_up" -> S("fixed.turn_up")
        else -> null
    }
    val approved = w.versionsOf(id).isNotEmpty() && t.state != "fitted"
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(lang, attempt) {
        result = null
        if (lang != "en") {
            loading = true
            result = core.copyIn(id, lang)
            loading = false
        }
    }
    val typedExplanation = if (lang == "es") spanishExplanation else frenchExplanation
    fun pageText(): String = copyShareText(core, id, lang, result, includeName, typedExplanation)
    // Design batch: a plain receipt with one main action, Share, full width at the bottom (spec S18 controls
    // "Print", "Share"; Print stays as a plain button under the receipt).
    Screen(S("s18.title"), barState(core, nav), onBack = { nav.back() }, tag = "S18",
        footer = {
            Box(Modifier.testTag("copy:main")) { TapeButton(S("common.share"), { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, pageText()), S("common.share")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, Modifier.fillMaxWidth()) }
        }) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.gap)) {
            for (l in langs) ChoiceChip(S("lang.$l"), lang == l, { lang = l }, tag = "lang:$l")
        }
        val d = CopyDict.of(lang)
        // 16.A6: the Spanish and French dictionaries carry "Check this translation." until a language review.
        if (!d.reviewed) Text(S("s18.checkTranslation"), style = Type.label.copy(color = Tokens.pinRed), modifier = Modifier.testTag("check-translation"))
        PaperCard(tag = "copy") {
            // The receipt head: title, number and ready date, then a dashed rule (web .receipt-head).
            Column(Modifier.fillMaxWidth().testTag("receipt-head").drawBehind {
                drawLine(Tokens.line, androidx.compose.ui.geometry.Offset(0f, size.height), androidx.compose.ui.geometry.Offset(size.width, size.height),
                    strokeWidth = Tokens.outline.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
            }.padding(bottom = Tokens.gap), verticalArrangement = Arrangement.spacedBy(Tokens.tight)) {
                Text(d.fixed["title"] ?: "", style = Type.heading)
                Text(S("s18.head", "number" to (d.fixed["number"] ?: ""), "ticket" to t.number, "ready" to (d.fixed["ready"] ?: ""), "due" to d.date(t.dueDate)), style = Type.body)
                if (includeName) customer?.let { Text(it.name, style = Type.body) }
            }
            if (!approved) Text(d.fixed["notApproved"] ?: "", style = Type.label.copy(color = Tokens.pinRed))
            // Spec 16.A6: the fixed instructions are a code built table in the chosen language; a model explanation
            // only sits under it, and a failed one never hides these rows.
            CopyTable(d, d.rows(english) { k -> t.cutChoices.firstOrNull { it.key == k }?.choice })
            if (!d.reviewed) d.fixed["checkTranslation"]?.let { Text(it, style = Type.small) }
            val r = result
            val name = S("lang.$lang")
            when {
                lang == "en" -> Unit // the table above is the English copy
                loading -> Text(S("s18.writing", "language" to name), style = Type.body, modifier = Modifier.testTag("s18:writing"))
                r is CopyResult.Ready -> {
                    SourceChip(if (r.side == Side.DEVICE) AnswerSide.DEVICE else AnswerSide.CLOUD)
                    if (r.side == Side.DEVICE) Text(S("s18.deviceNote"), style = Type.small)
                    r.sentences.forEachIndexed { i, s -> Text(s, style = Type.body); english.getOrNull(i)?.let { Text(it.sentence, style = Type.small) } }
                }
                r == CopyResult.NeedsSignal -> {
                    val model by core.gate.state.collectAsState()
                    val checkFailed = model is com.midknightltd.hybridkit.gate.GateState.CheckFailed
                    if (!checkFailed) Text(S("s18.needsSignal"), style = Type.small)
                    if (model is com.midknightltd.hybridkit.gate.GateState.Ready) PaperButton(S("common.tryAgain"), { attempt++ })
                    else ReadModelNotice(core, model)
                    if (checkFailed || typedExplanation.isNotEmpty()) {
                        InkField(typedExplanation, { if (lang == "es") spanishExplanation = it else frenchExplanation = it },
                            d.fixed.getValue("typeExplanation"), singleLine = false, minLines = 2)
                    }
                }
                r == CopyResult.DeviceTimeout -> {
                    Text(d.fixed.getValue("deviceTimeout"), style = Type.small.copy(color = Tokens.pinRed))
                    InkField(typedExplanation, { if (lang == "es") spanishExplanation = it else frenchExplanation = it },
                        d.fixed.getValue("typeExplanation"), singleLine = false, minLines = 2)
                }
                r == CopyResult.Failed -> Text(S("s18.failed"), style = Type.small.copy(color = Tokens.pinRed))
            }
        }
        if (customer != null) SwitchRow(S("s10.includeName"), includeName, { includeName = it })
        PaperButton(S("common.print"), { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, pageText()), S("common.print")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, Modifier.fillMaxWidth())
        scope.hashCode()
    }
}

// ---- S19. Customers on this device ----

@Composable
fun CustomersScreen(core: Core, nav: Nav) {
    val book by core.customers.collectAsState()
    var edit by remember { mutableStateOf<Customer?>(null) }
    var ask by remember { mutableStateOf<String?>(null) }
    Screen(S("s19.title"), barState(core, nav), onBack = { nav.back() }, tag = "S19",
        footer = if (book.customers.isEmpty()) null else ({ PaperButton(S("s19.removeAll"), { ask = "*" }, Modifier.fillMaxWidth(), danger = true) })) {
        Text(S("s19.intro"), style = Type.body)
        if (book.customers.isEmpty()) EmptyState(S("s19.empty"))
        for (c in book.customers.values.sortedBy { it.name.lowercase() }) {
            if (edit?.id == c.id) {
                PaperCard(tag = "editCustomer") {
                    var name by remember { mutableStateOf(c.name) }
                    var phone by remember { mutableStateOf(c.phone.orEmpty()) }
                    InkField(name, { name = it.take(80) }, S("s3.customer.name"))
                    InkField(phone, { phone = it.take(40) }, S("s3.customer.phone"))
                    TapeButton(S("common.save"), { if (core.saveCustomer(c.copy(name = name, phone = phone.ifBlank { null }, updatedAt = core.now()))) edit = null }, Modifier.fillMaxWidth())
                }
            } else {
                PaperCard(onClick = { edit = c }, tag = "customer:${c.id}") {
                    NameText(c.name, Type.bodyStrong)
                    Text(listOfNotNull(c.phone, S("s19.tickets", "n" to core.ticketsFor(c.id))).joinToString(" · "), style = Type.small)
                    PaperButton(S("common.remove"), { ask = c.id }, Modifier.fillMaxWidth(), danger = true)
                }
            }
        }
    }
    ask?.let { id -> AskDialog(if (id == "*") S("s19.removeAll") + "?" else S("common.remove") + "?", { if (id == "*") core.removeAllCustomers() else core.removeCustomer(id); ask = null }, { ask = null }) }
}

/** The merge line of S15, in the shared words. */
fun MergeCounts.words(): String = S("s15.backupCounts", "added" to added, "same" to same, "conflict" to conflict, "invalid" to invalid)

/** The receipt rows (design batch): a head row, a rule, then one ruled row per line with its cut warning in red. */
@Composable
private fun CopyTable(d: CopyDict, rows: List<CopyDict.Row>) {
    val measurer = rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val head = listOf("part", "action", "side", "amount").map { d.fields[it] ?: "" }
        // Each column is at least as wide as its longest word, in the head and in every row (an amount stays whole), so
        // Spanish and French words wrap at word ends only: "izquierdo" broke into "izquierd" and "o" at 390 dp.
        fun width(text: String, style: androidx.compose.ui.text.TextStyle) = measurer.measure(text, style, softWrap = false, maxLines = 1).size.width
        val need = List(4) { c ->
            val cells = rows.map { listOf(it.part, it.op, it.side, it.amount)[c] }
            val body = if (c == 3) cells.map { width(it, Type.monoBody) } else cells.flatMap { it.split(' ') }.map { width(it, Type.body) }
            (body + head[c].split(' ').map { width(it, Type.bodyStrong) }).max() + 1
        }
        // The amount takes only what it needs (weight 0); the three columns of words share the rest.
        val widths = columnWidths(need, listOf(1f, 1.2f, 0.8f, 0f), constraints.maxWidth - with(density) { Tokens.inner.roundToPx() } * 3)
        // At a large font size, or where the four longest words do not fit on one row, each row folds: part and side,
        // then the work and amount.
        val folded = density.fontScale >= 1.3f || widths == null
        @Composable
        fun androidx.compose.foundation.layout.RowScope.Cells(cells: List<String>, style: androidx.compose.ui.text.TextStyle, mono: androidx.compose.ui.text.TextStyle) {
            cells.forEachIndexed { c, text ->
                val wide = Modifier.width(with(density) { widths!![c].toDp() })
                if (c < 3) Text(text, style = style, modifier = wide)
                else Text(text, style = mono, modifier = wide, textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
        }
        Column(Modifier.fillMaxWidth()) {
            if (!folded) Row(Modifier.fillMaxWidth().padding(vertical = Tokens.inner), horizontalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                Cells(head, Type.bodyStrong, Type.bodyStrong)
            }
            rows.forEachIndexed { i, r ->
                if (!folded || i > 0) Box(Modifier.fillMaxWidth().height(Tokens.hair).background(Tokens.line)) // folded: the dashed rule is the first
                if (folded) Column(Modifier.fillMaxWidth().padding(vertical = Tokens.inner).testTag("copy:row:$i")) {
                    Text(if (r.side.isBlank()) r.part else "${r.part} · ${r.side}", style = Type.bodyStrong)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                        Text(r.op, style = Type.body, modifier = Modifier.weight(1f))
                        Text(r.amount, style = Type.monoBody)
                    }
                } else Row(Modifier.fillMaxWidth().padding(vertical = Tokens.inner).testTag("copy:row:$i"), horizontalArrangement = Arrangement.spacedBy(Tokens.inner)) {
                    Cells(listOf(r.part, r.op, r.side, r.amount), Type.body, Type.monoBody)
                }
                r.warning?.let { Text(it, style = Type.label.copy(color = Tokens.pinRed), modifier = Modifier.padding(bottom = Tokens.inner)) }
            }
        }
    }
}

/** The columns' widths: shared by [weight], but none under its longest word [need]; null when they cannot all fit. */
private fun columnWidths(need: List<Int>, weight: List<Float>, room: Int): List<Int>? {
    if (need.sum() > room) return null
    val fixed = BooleanArray(need.size)
    while (true) {
        val left = room - need.indices.filter { fixed[it] }.sumOf { need[it] }
        val total = need.indices.filter { !fixed[it] }.sumOf { weight[it].toDouble() }
        val widths = need.indices.map { if (fixed[it]) need[it] else (left * weight[it] / total).toInt() }
        val short = need.indices.filter { !fixed[it] && widths[it] < need[it] }
        if (short.isEmpty()) return widths
        short.forEach { fixed[it] = true }
    }
}
