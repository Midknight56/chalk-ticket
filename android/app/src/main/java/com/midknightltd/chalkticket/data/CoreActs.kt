package com.midknightltd.chalkticket.data

import com.midknightltd.hybridkit.text.plainAnswer
import kotlinx.serialization.json.jsonPrimitive
import com.midknightltd.chalkticket.ai.CopyAnswer
import com.midknightltd.chalkticket.ai.PricesAnswer
import com.midknightltd.chalkticket.ai.firebaseAISchema
import com.midknightltd.chalkticket.logic.CodeLine
import com.midknightltd.chalkticket.logic.Digest
import com.midknightltd.chalkticket.logic.EntryKind
import com.midknightltd.chalkticket.logic.Garment
import com.midknightltd.chalkticket.logic.Match
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Price
import com.midknightltd.chalkticket.logic.PriceRow
import com.midknightltd.chalkticket.logic.Sentences
import com.midknightltd.chalkticket.logic.Shared
import com.midknightltd.chalkticket.logic.StateLine
import com.midknightltd.chalkticket.logic.TotalsOptions
import com.midknightltd.chalkticket.logic.VersionCodeInput
import com.midknightltd.hybridkit.ai.KitPrompt
import com.midknightltd.hybridkit.ai.KitSchema
import com.midknightltd.hybridkit.ai.RunResult
import com.midknightltd.hybridkit.base.CloudState
import com.midknightltd.hybridkit.core.FailureKind
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.Payload
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

// ---- approve, the job ticket, pickup ----

/** One line of the approval sheet: its plain sentence, whether it shortens, and its price. */
data class SheetLine(val line: StateLine, val key: String, val sentence: String, val isShorten: Boolean, val priceMinor: Long, val priced: Boolean, val choices: List<PriceRow> = emptyList())

fun Core.sheetLines(ticketId: String, overrides: Map<String, Long> = emptyMap()): List<SheetLine> {
    val t = workspace.value.tickets[ticketId] ?: return emptyList()
    // 16.A5: a row keeps its own currency; only rows in the shop's currency price a new version.
    val cur = shop?.currency
    val rows = workspace.value.priceRows.filter { cur == null || it.currency == cur }.map { PriceRow(it.id, it.label, it.garment, it.part, Op.fromString(it.op), it.priceMinor, it.currency, it.chargeScope, it.updatedAt) }
    return state(ticketId).lines.map { l ->
        val key = l.keys.firstOrNull() ?: "${l.part}:${l.side}:${l.op}"
        val match = Price.matchRow(rows, Garment.fromString(t.garment), l.part, l.op)
        // 16.A5: two equally specific rows are a choice for the tailor; the app never picks one (S9 asks).
        val auto = when (match) {
            is Match.Row -> Price.linePrice(l.side, match.row.priceMinor, match.row.chargeScope)
            is Match.Choose, Match.None -> 0L
        }
        val price = overrides[key] ?: auto
        val choices = if (match is Match.Choose && key !in overrides) match.rows else emptyList()
        SheetLine(l, key, Sentences.sentenceFor(l), l.op == Op.shorten && l.kind == EntryKind.change, price,
            match is Match.Row || key in overrides, choices)
    }
}

fun Core.totalsFor(ticketId: String, lines: List<SheetLine>) = workspace.value.tickets[ticketId]?.let { t ->
    val s = shop
    Price.totals(lines.sumOf { it.priceMinor }, TotalsOptions(t.rush, s?.rushPct ?: 0.0, s?.taxPct ?: 0.0))
}

private fun limit(name: String): Int = com.midknightltd.chalkticket.logic.Shared.json("rules/limits.json").getValue(name)
    .let { (it as kotlinx.serialization.json.JsonPrimitive).content.toInt() }

/** True when the ticket summary counts fittings this device does not hold yet (16.A15 S4/S6). */
fun Core.notCached(ticketId: String): Boolean {
    val t = workspace.value.tickets[ticketId] ?: return false
    return workspace.value.fittingsOf(ticketId).count { it.confirmed } < t.fittingCount
}

/** At 20 confirmed fittings the next fitting goes on a linked ticket (16.A2 Draft fitting). */
fun Core.fittingsFull(ticketId: String): Boolean = workspace.value.fittingsOf(ticketId).count { it.confirmed } >= limit("fittingsPerTicket")

/** Rule R17: an open ticket made later than another open ticket with the same number. */
fun Core.needsRenumber(ticketId: String): Boolean = com.midknightltd.chalkticket.logic.TicketNumber.duplicateNumbers(
    workspace.value.tickets.values.map { com.midknightltd.chalkticket.logic.TicketRef(it.id, it.number, it.createdAt, it.state) },
).contains(ticketId)

/** "Renumber" (R17, 6i): a new number not on any ticket here; the next version's paper carries it. */
fun Core.renumber(ticketId: String): Boolean = updateTicket(ticketId) { it.copy(number = newNumber()) }

/**
 * New fitting after work starts (16.A2), "No work done": a revision on this ticket. The old work order goes stale
 * and the ticket is fitted again, so the new fitting can be approved.
 */
fun Core.reviseAfterWork(ticketId: String): Boolean = updateTicket(ticketId) { it.copy(state = "fitted", stale = true) }

/** Why "Hold to approve" is off, or null when it is on. */
fun Core.approveBlocker(ticketId: String, cuts: Map<String, String>, prices: Map<String, Long> = emptyMap()): String? {
    // 16.A15: the summary in the cache is no proof its fittings are here; at 50 versions the work goes on a linked ticket.
    if (notCached(ticketId)) return com.midknightltd.chalkticket.ui.S("s4.notCached")
    if (forkOf(ticketId).forked) return com.midknightltd.chalkticket.ui.S("s4.fork") // 16.A9: a fork blocks approval
    if (workspace.value.versionsOf(ticketId).size >= limit("versionsPerTicket")) return com.midknightltd.chalkticket.ui.S("s4.linkedFull")
    val lines = sheetLines(ticketId)
    lines.firstOrNull { it.isShorten && cuts[it.key] == null }?.let { l ->
        return com.midknightltd.chalkticket.ui.S("s9.blocked.cut", "where" to Sentences.whereOf(l.line.part.name, l.line.side.name))
    }
    if (sheetLines(ticketId, prices).any { it.choices.isNotEmpty() }) return com.midknightltd.chalkticket.ui.S("s9.chooseRow")
    if ((workspace.value.tickets[ticketId]?.openPins ?: 0) > 0) return com.midknightltd.chalkticket.ui.S("s9.blocked.pins")
    if (secondReaderBlocks(ticketId)) return com.midknightltd.chalkticket.ui.S("s9.sr.keepConfirmed")
    return null
}

/** Writes the version and the ticket summary in one write (16.A9 step 5). [versionId] is made when the hold starts. */
fun Core.approve(ticketId: String, versionId: String, cuts: Map<String, String>, overrides: Map<String, Long>, customerAgreed: Boolean, secondReader: String): Version? {
    usage.count("approve_start")
    val v = approveRaw(ticketId, versionId, cuts, overrides, customerAgreed, secondReader)
    if (v != null) usage.count("approve_end") else usage.count("approve_fail")
    if (v != null && !online) env.prefs.putString("offline.approval.${v.id}", now())
    return v
}

/**
 * 16.A9 step 7: a version approved with no signal is valid only for the branch this device knows. Its paper says so
 * until the version has reached the account (its path is no longer waiting to sync).
 */
fun Core.approvedOffline(ticketId: String, versionId: String): Boolean =
    env.prefs.getString("offline.approval.$versionId") != null && "version/$ticketId/$versionId" in workspace.value.unsynced

private fun Core.approveRaw(ticketId: String, versionId: String, cuts: Map<String, String>, overrides: Map<String, Long>, customerAgreed: Boolean, secondReader: String): Version? {
    val w = workspace.value
    val t = w.tickets[ticketId] ?: return null
    w.versionsOf(ticketId).firstOrNull { it.id == versionId }?.let { return it }
    val s = shop ?: return null
    val fitting = w.fittingsOf(ticketId).lastOrNull { it.confirmed } ?: return null
    val lines = sheetLines(ticketId, overrides)
    val totals = totalsFor(ticketId, lines) ?: return null
    val n = (w.versionsOf(ticketId).maxOfOrNull { it.n } ?: 0) + 1
    val vLines = lines.map {
        val l = it.line
        VersionLine(
            key = it.key, sentence = it.sentence, part = l.part.name, side = l.side.name, op = l.op.name, kind = l.kind.name,
            nm = l.nm, unit = l.unit.name.takeIf { u -> l.nm != null && (u == "cm" || u == "in") }, approx = l.approx?.takeIf { a -> a },
            cut = if (it.isShorten) cuts[it.key] ?: "na" else "na", priceMinor = it.priceMinor,
            remark = l.remark, extent = l.extent, measurementScope = l.measurementScope?.name,
        )
    }
    val code = Digest.versionCode(VersionCodeInput(t.number, n, vLines.map { CodeLine(it.key, it.nm, it.cut, it.priceMinor) }, totals.totalMinor))
    val snapshot = SnapshotTicket(t.number, t.garment, t.label, t.dueDate, t.rush, s.shopName)
    val at = now()
    val draft = buildJsonObject {
        put("ticketId", ticketId); put("n", n); put("fittingId", fitting.id); put("code", code)
        put("number", t.number); put("garment", t.garment); put("label", t.label); put("dueDate", t.dueDate)
        put("totalMinor", totals.totalMinor)
        put("lines", kotlinx.serialization.json.JsonArray(vLines.map { StoreJson.encodeToJsonElement(VersionLine.serializer(), it) }))
    }
    val v = Version(
        id = versionId, ticketId = ticketId, n = n, fittingId = fitting.id, basedOnVersion = w.versionsOf(ticketId).firstOrNull()?.id,
        fittingSeq = fitting.seq, lines = vLines, remarks = t.remarks, currency = s.currency, taxPct = s.taxPct, rushPct = s.rushPct,
        subtotalMinor = totals.subtotalMinor, rushMinor = totals.rushMinor, taxMinor = totals.taxMinor, totalMinor = totals.totalMinor,
        customerAgreedAt = if (customerAgreed) at else null, secondReader = secondReader, code = code, ticketSnapshot = snapshot,
        approvalDigest = Digest.approvalDigest(draft), approvedAt = at,
    )
    val newTicket = t.copy(
        state = "approved", currentVersion = n, currentVersionId = v.id, approvedFittingSeq = fitting.seq, stale = false,
        cutChoices = vLines.filter { it.cut != "na" && it.nm != null }.map { CutChoice(it.key, it.cut, it.nm!!, Digest.sha256Hex(it.sentence)) },
        updatedAt = at,
    )
    val ok = saveRaw({ it.copy(versions = it.versions + (ticketId to (it.versions[ticketId].orEmpty() + v)), tickets = it.tickets + (ticketId to newTicket)) },
        "version/$ticketId/${v.id}", "ticket/$ticketId")
    return if (ok) v else null
}

/** True when a later fitting changed the ticket after the newest version (rule R13). */
fun Core.outOfDate(ticketId: String): Boolean {
    val v = workspace.value.versionsOf(ticketId).firstOrNull() ?: return false
    val newest = workspace.value.fittingsOf(ticketId).lastOrNull { it.confirmed } ?: return false
    return newest.seq > v.fittingSeq
}

fun Core.setState(ticketId: String, state: String): Boolean = updateTicket(ticketId) { it.copy(state = state) }

fun Core.pickUp(ticketId: String, paidMinor: Long, remark: String): Boolean {
    usage.count("pickup_start")
    val ok = updateTicket(ticketId) {
        it.copy(state = "picked_up", paidMinor = paidMinor, pickedUpAt = now(), remarks = if (remark.isBlank()) it.remarks else (it.remarks + remark.take(280)).take(20))
    }
    if (ok) usage.count("pickup_end")
    return ok
}

fun Core.cancelTicket(ticketId: String): Boolean = setState(ticketId, "cancelled")

/** "Start another fitting" on a closed ticket: a linked ticket for the garment as it is now (16.A2). */
fun Core.startAnother(ticketId: String): String? {
    val t = workspace.value.tickets[ticketId] ?: return null
    return createTicket(Core.TicketDraft(newNumber(), t.garment, t.label, com.midknightltd.chalkticket.logic.Dates.defaultDue(env.today()), false))
        ?.also { id -> updateTicket(id) { it.copy(previousTicketId = ticketId, customerRef = t.customerRef) } }
}

// ---- prices ----

fun Core.savePrice(row: PriceRowRec): Boolean {
    val t = now()
    val r = row.copy(updatedAt = t, createdAt = row.createdAt.ifEmpty { t })
    return saveRaw({ w -> w.copy(priceRows = w.priceRows.filter { it.id != r.id } + r) }, "price/${r.id}")
}

fun Core.removePrice(id: String): Boolean = saveRaw({ w -> w.copy(priceRows = w.priceRows.filter { it.id != id }) })

data class FoundPrice(val row: PriceRowRec, val keep: Boolean, val twoPrices: Boolean, val check: Boolean)

sealed interface ImportResult {
    /** [lines]: 16.A6, every nonempty line of the list in the review. */
    data class Rows(val rows: List<FoundPrice>, val dropped: Int, val side: Side, val lines: List<com.midknightltd.chalkticket.logic.PriceImport.Line> = emptyList()) : ImportResult
    data object Queued : ImportResult
    data object NotSent : ImportResult
    data class Failed(val kind: FailureKind) : ImportResult
}

/** "Read the list": shows what goes up, then reads the pasted list in the cloud (spec 5f). Quotes must be in the list. */
suspend fun Core.importPrices(text: String): ImportResult {
    usage.count("prices_import_start")
    val r = importPricesRaw(text)
    if (r is ImportResult.Rows) usage.count("prices_import_end")
    if (r is ImportResult.Failed) usage.count("prices_import_fail")
    return r
}

private fun Core.pricesPrompt(text: String) = Shared.text("prompts/prices.txt").replace("{TEXT}", text).replace("{CURRENCY}", shop?.currency ?: "USD")

/**
 * The price_list job: a list read with no signal (the person said Send before it waited). It runs when signal
 * returns, and its rows wait for review on S13 ([Core.queuedPrices]), as web. Counted (4h): end or fail.
 */
internal suspend fun Core.runQueuedPrices(text: String, jobId: String): com.midknightltd.hybridkit.queue.HandlerResult {
    if (cloudState() != CloudState.ON) return com.midknightltd.hybridkit.queue.HandlerResult.Fail("cloud off")
    // 16.A7: the text built now must be the text approved at Send, or the sheet asks again.
    if (!jobStillApproved(jobId, Payload(Features.PRICES, pricesPrompt(text)))) return com.midknightltd.hybridkit.queue.HandlerResult.Done()
    return when (val r = readPriceList(text)) {
        is ImportResult.Rows -> { usage.count("prices_import_end"); queuedPrices.value = r; com.midknightltd.hybridkit.queue.HandlerResult.Done() }
        // No access (App Check or sign in): the queue refreshes once, then holds the job as BLOCKED for "Try now".
        is ImportResult.Failed -> if (r.kind == FailureKind.APP_CHECK || r.kind == FailureKind.UNAUTHENTICATED) {
            com.midknightltd.hybridkit.queue.HandlerResult.Retry(com.midknightltd.hybridkit.core.KitFailure(r.kind, "price list"))
        } else { usage.count("prices_import_fail"); com.midknightltd.hybridkit.queue.HandlerResult.Fail(r.kind.word) }
        else -> com.midknightltd.hybridkit.queue.HandlerResult.Fail("not sent")
    }
}

private suspend fun Core.importPricesRaw(text: String): ImportResult {
    if (cloudState() != CloudState.ON) return ImportResult.NotSent
    val prompt = pricesPrompt(text)
    val payload = Payload(Features.PRICES, prompt)
    if (whatGoesUp.ask(payload, alwaysAsk = true) != Decision.SEND) return ImportResult.NotSent
    saveRaw({ it.copy(lastSent = SentRecord(Features.PRICES, payload.text, payload.totalBytes, now())) })
    if (!online) {
        queue.enqueue("price_list", payload = text, approved = true).also { keepJobReceipt(it.id, payload) }
        return ImportResult.Queued
    }
    return readPriceList(text)
}

private suspend fun Core.readPriceList(text: String): ImportResult {
    val prompt = pricesPrompt(text)
    val r = router.obj(Features.PRICES, KitPrompt(prompt), KitSchema(PricesAnswer.serializer(), "schemas/ai/prices.wire.json") { PricesAnswer.firebaseAISchema() })
    return when (val m = r.map { it.rows }.capped(com.midknightltd.chalkticket.ai.MAX_PRICE_ROWS)) {
        is Mapped.Failed -> ImportResult.Failed(m.kind)
        is Mapped.Ok -> {
            val digits = Price.currencyDigits(shop?.currency ?: "USD")
            val t = now()
            val importId = newId()
            // T-35: the web rule (shared/logic/priceList.ts checkPrices): a quote not in the text or a price not in its
            // quote is dropped; the check pin is needsPricePick; two prices needs a different price for the same job.
            val checked = com.midknightltd.chalkticket.logic.PriceCheck.check(m.value, text, digits)
            val found = checked.rows.map { k ->
                k to PriceRowRec(id = newId(), label = k.label, garment = k.line.garment, part = k.line.part, op = k.line.op,
                    priceMinor = k.priceMinor, currency = shop?.currency ?: "USD", quote = k.quote, importId = importId, origin = "cloud", createdAt = t, updatedAt = t)
            }
            ImportResult.Rows(found.map { (k, r2) ->
                // 16.A6: a quote whose price needs a pick starts with Keep off.
                FoundPrice(r2, keep = !k.check, twoPrices = k.twoPrices, check = k.check)
            }, checked.dropped, m.side, com.midknightltd.chalkticket.logic.PriceImport.lines(text, found.map { (_, r2) -> r2.id to r2.quote.orEmpty() }))
        }
    }
}

/** 16.A15 S13: a price list holds at most this many rows. */
val priceRowsMax: Int by lazy { Shared.json("rules/limits.json").getValue("priceRowsMax").jsonPrimitive.content.toInt() }

/** True when [n] more rows still fit under the cap. */
fun Core.priceRoomFor(n: Int): Boolean = workspace.value.priceRows.size + n <= priceRowsMax

/** Saves the kept rows. 0 when none were kept; -1 when they would pass the cap (nothing saved, the draft stays). */
fun Core.saveImported(rows: List<FoundPrice>): Int {
    val keep = rows.filter { it.keep }.map { it.row }.distinctBy { it.id }
    if (keep.isEmpty()) return 0
    // R-35: a review saved again (a resumed import, a second tap) adds no row twice: a row already in the list is skipped.
    val have = workspace.value.priceRows.map { it.id }.toSet()
    val add = keep.filter { it.id !in have }
    if (add.isEmpty()) return keep.size
    if (!priceRoomFor(add.size)) return -1
    val ok = saveRaw({ w ->
        val now = w.priceRows.map { it.id }.toSet()
        w.copy(priceRows = w.priceRows + add.filter { it.id !in now })
    }, *add.map { "price/${it.id}" }.toTypedArray())
    return if (ok) keep.size else 0
}

// ---- customer copy ----

sealed interface CopyResult {
    data class Ready(val sentences: List<String>, val side: Side) : CopyResult
    data object NeedsSignal : CopyResult
    data object DeviceTimeout : CopyResult
    data object Failed : CopyResult
}

sealed interface CopyCheck {
    data object Ok : CopyCheck
    data class Failed(val reason: String) : CopyCheck
}

private val COPY_NUMS_REGEX = Regex("""\d+(?:[.,]\d+)?""")
private val COPY_UNITS_REGEX = Regex("""\d\s*(cm|in)(?!\p{L})""")

/**
 * R-33: the side words of a copy language, from the shared tables (rules/strings.<lang>.json "sides"), as patterns that
 * also take the feminine form (izquierdo, izquierda; droit, droite). Keyed by the English word.
 */
private fun copySides(language: String): Map<String, Regex> {
    val en = Shared.json("rules/strings.en.json")
    val there = Shared.json("rules/strings.$language.json").getValue("sides").jsonObject
    return listOf("left", "right").associate { k ->
        val word = there.getValue(k).jsonPrimitive.content.lowercase()
        val stem = if (word.length > 4 && (word.endsWith("o") || word.endsWith("a"))) word.dropLast(1) else word
        en.getValue("side.$k").jsonPrimitive.content.lowercase() to Regex("""(?<!\p{L})""" + Regex.escape(stem) + """\p{L}*""", RegexOption.IGNORE_CASE)
    }
}

fun checkCopy(sent: List<String>, got: List<String>, language: String? = null): CopyCheck {
    val sides = language?.let { copySides(it) }.orEmpty()
    if (got.size != sent.size) return CopyCheck.Failed("count")
    for (i in sent.indices) {
        val g = got[i]
        val s = sent[i]
        if (g.isBlank()) return CopyCheck.Failed("empty")
        val sNums = COPY_NUMS_REGEX.findAll(s).map { it.value.replace(',', '.').toDouble() }.sorted().toList()
        val gNums = COPY_NUMS_REGEX.findAll(g).map { it.value.replace(',', '.').toDouble() }.sorted().toList()
        if (sNums != gNums) return CopyCheck.Failed("numbers")
        val have = COPY_UNITS_REGEX.findAll(g).map { it.groupValues[1] }.toMutableList()
        for (u in COPY_UNITS_REGEX.findAll(s).map { it.groupValues[1] }) {
            if (!have.remove(u)) return CopyCheck.Failed("unit")
        }
        // R-33: each left and right of the English sentence is in the copy, the same number of times, never swapped.
        for ((enWord, there) in sides) {
            val want = Regex("""(?<!\p{L})""" + Regex.escape(enWord) + """(?!\p{L})""", RegexOption.IGNORE_CASE).findAll(s).count()
            if (there.findAll(g).count() != want) return CopyCheck.Failed("side")
        }
    }
    return CopyCheck.Ok
}

/** One of the model's copy sentences as plain text (kit plainAnswer), never empty because only marks were left. */
private fun plainSentence(s: String): String = plainAnswer(s).trim().ifEmpty { s }

fun copyPrompt(sentences: List<String>, languageName: String): String {
    val numbered = sentences.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n")
    return Shared.text("prompts/copy.txt")
        .replace("{LANGUAGE}", languageName)
        .replace("{NUMBERED}", numbered)
}

private val COPY_WAIT_KINDS = setOf(
    FailureKind.RATE_LIMITED,
    FailureKind.SERVER_BUSY,
    FailureKind.OFFLINE,
    FailureKind.TIMEOUT,
    FailureKind.CLOUD_OFF,
)

/**
 * R-32: the batches of a customer copy already written and checked, kept in memory while the copy waits for signal,
 * so the next try goes on from the first batch not done. Keyed per Core by ticket, language and the English sheet's
 * digest, so a changed sheet starts again.
 */
private class CopyProgress(val sentences: List<String>, val usedDevice: Boolean)
private val copyProgress = java.util.WeakHashMap<Core, MutableMap<String, CopyProgress>>()
private fun Core.copyProgressFor(): MutableMap<String, CopyProgress> = synchronized(copyProgress) { copyProgress.getOrPut(this) { java.util.concurrent.ConcurrentHashMap() } }

/** The fixed sentences of the approval sheet in another language, written by a model and checked by code (spec 5g). */
suspend fun Core.copyIn(ticketId: String, language: String): CopyResult {
    usage.count("copy_start")
    val r = copyInRaw(ticketId, language)
    if (r is CopyResult.Ready) usage.count("copy_end") else usage.count("copy_fail")
    return r
}

private suspend fun Core.copyInRaw(ticketId: String, language: String): CopyResult {
    val english = sheetLines(ticketId).map { it.sentence }
    if (english.isEmpty()) return CopyResult.Ready(emptyList(), Side.APP)
    val langName = mapOf("es" to "Spanish", "fr" to "French")[language] ?: return CopyResult.Failed
    if (!gate.isReady && (cloudState() != CloudState.ON || !online)) return CopyResult.NeedsSignal

    val progressKey = "$ticketId|$language|${Digest.sha256Hex(english.joinToString("\n"))}"
    val saved = copyProgressFor()[progressKey]
    val out = saved?.sentences.orEmpty().toMutableList()
    var device = shop?.deviceOnly == true || cloudState() != CloudState.ON || !online
    var usedDevice = saved?.usedDevice ?: false
    var rest = english.drop(out.size)
    // Waiting for signal keeps the checked batches for the next try; any other end forgets them.
    fun waitForSignal(): CopyResult { copyProgressFor()[progressKey] = CopyProgress(out.toList(), usedDevice); return CopyResult.NeedsSignal }
    fun failed(): CopyResult { copyProgressFor().remove(progressKey); return CopyResult.Failed }
    fun deviceTimeout(): CopyResult { copyProgressFor().remove(progressKey); return CopyResult.DeviceTimeout }

    while (rest.isNotEmpty()) {
        val chunkSize = if (device) 1 else 6
        val chunk = rest.take(chunkSize)
        val prompt = copyPrompt(chunk, langName)

        if (!device) {
            val p = Payload(Features.COPY, prompt)
            if (whatGoesUp.ask(p) != Decision.SEND) {
                if (gate.isReady) {
                    device = true
                    continue
                }
                return waitForSignal()
            }
        }

        val force = if (device) Side.DEVICE else null
        val r = router.obj(
            Features.COPY,
            KitPrompt(prompt),
            KitSchema(CopyAnswer.serializer(), "schemas/ai/copy.wire.json") { CopyAnswer.firebaseAISchema() },
            force = force,
        )

        when (r) {
            is RunResult.Ok -> {
                // The model writes the copy in its own words: taken in as plain text (a phone model writes markdown).
                var answer = r.reply.value.sentences.map(::plainSentence)
                var check = checkCopy(chunk, answer, language)
                if (check !is CopyCheck.Ok) {
                    val retryPrompt = KitPrompt(prompt).plus(router.retryLine.replace("{rule}", (check as CopyCheck.Failed).reason))
                    val r2 = router.obj(
                        Features.COPY,
                        retryPrompt,
                        KitSchema(CopyAnswer.serializer(), "schemas/ai/copy.wire.json") { CopyAnswer.firebaseAISchema() },
                        force = r.reply.side,
                    )
                    if (r2 is RunResult.Ok) {
                        val again = r2.reply.value.sentences.map(::plainSentence)
                        val check2 = checkCopy(chunk, again, language)
                        if (check2 is CopyCheck.Ok) {
                            answer = again
                            check = check2
                        }
                    }
                    if (r2 is RunResult.Failed && r.reply.side == Side.DEVICE && r2.failure.kind == FailureKind.TIMEOUT) {
                        return deviceTimeout()
                    }
                }
                if (check is CopyCheck.Ok) {
                    out.addAll(answer)
                    if (r.reply.side == Side.DEVICE) usedDevice = true
                    rest = rest.drop(chunk.size)
                    continue
                }
                // An answer came from cloud or device, but check failed: no device fallback after a cloud answer
                return failed()
            }
            is RunResult.Failed -> {
                if (r.failure.kind == FailureKind.TIMEOUT && (device || r.triedModels.isEmpty())) return deviceTimeout()
                val wait = r.failure.kind in COPY_WAIT_KINDS
                if (!device && wait && gate.isReady) {
                    device = true
                    continue
                }
                return if (wait) waitForSignal() else failed()
            }
        }
    }
    copyProgressFor().remove(progressKey)
    return CopyResult.Ready(out, if (usedDevice) Side.DEVICE else Side.CLOUD)
}

// ---- data: backup, clear, delete ----

/** The backup file in the shared schema shape (BackupFile.kt). */
fun Core.backupJson(includeCustomers: Boolean): String =
    BackupFile.write(workspace.value, customers.value.customers.values, includeCustomers, now()).toString()

data class BackupPreview(val tickets: Int, val newerHere: Int, val mismatch: Boolean, val customers: Int)

fun Core.previewBackup(text: String): BackupPreview? = runCatching {
    val r = BackupFile.read(text) ?: return null
    val w = r.workspace
    val here = workspace.value.tickets
    val mismatch = w.fittings.any { (tid, fs) -> fs.any { f -> workspace.value.fittings[tid]?.firstOrNull { it.id == f.id }?.let { it != f.copy(updatedAt = it.updatedAt) && it.noteText != f.noteText } == true } }
    BackupPreview(w.tickets.size, w.tickets.count { (id, t) -> here[id]?.let { it.updatedAt > t.updatedAt } == true }, mismatch, r.customers?.size ?: 0)
}.getOrNull()

/** Adds records by id; a record that is already here stays as it is (section 4g). */
/** What a merge did, for "{added} added, {same} the same, {conflict} conflicting, {invalid} not valid." (spec 16 S15 backup). */
data class MergeCounts(val added: Int, val same: Int, val conflict: Int, val invalid: Int)

/**
 * "Merge" on S15 (spec section 4g merge rule, as web's mergeBackup): match by id; a record only in the file is added;
 * a ticket on both sides keeps the later updatedAt, and an earlier copy in the file counts as conflicting; a draft
 * fitting or a price row is replaced only by a later one; a version is never replaced; nothing is deleted.
 * Null when the file is not a backup at all, so nothing is merged.
 */
/** Open backup (S15): the file the person picked, or null when it was too big or could not be read. Counted (4h): start, and fail when it cannot be used. */
fun Core.openBackup(text: String?): BackupPreview? {
    usage.count("backup_open_start")
    val p = text?.let { previewBackup(it) }
    if (p == null || p.mismatch) usage.count("backup_open_fail")
    return p
}

/** Merge, after the backup summary. Counted (4h): end, or fail. */
fun Core.mergeOpenedBackup(text: String): MergeCounts? {
    val c = mergeBackup(text)
    if (c != null) usage.count("backup_open_end") else usage.count("backup_open_fail")
    return c
}

fun Core.mergeBackup(text: String): MergeCounts? {
    val read = BackupFile.read(text) ?: return null
    val w = read.workspace
    var added = 0; var same = 0; var conflict = 0
    val dirty = mutableListOf<String>()
    val ok = saveRaw({ cur ->
        added = 0; same = 0; conflict = 0; dirty.clear()
        val tickets = cur.tickets.toMutableMap()
        for ((id, file) in w.tickets) {
            val mine = cur.tickets[id]
            // A standard backup holds no customer link (R-18): the device keeps its own.
            val theirs = if (read.customers == null && file.customerRef == null && mine?.customerRef != null) file.copy(customerRef = mine.customerRef) else file
            when {
                mine == null -> { tickets[id] = theirs; added++; dirty += "ticket/$id" }
                mine == theirs -> same++
                theirs.updatedAt > mine.updatedAt -> { tickets[id] = theirs; added++; dirty += "ticket/$id" }
                else -> conflict++
            }
        }
        val fittings = (cur.fittings.keys + w.fittings.keys).associateWith { tid ->
            val mine = cur.fittings[tid].orEmpty().associateBy { it.id }.toMutableMap()
            for (f in w.fittings[tid].orEmpty()) {
                val old = mine[f.id]
                if (old == null || (old.status == "draft" && f.updatedAt > old.updatedAt)) { mine[f.id] = f; dirty += "fitting/$tid/${f.id}" }
            }
            mine.values.toList()
        }
        val versions = (cur.versions.keys + w.versions.keys).associateWith { tid ->
            val mine = cur.versions[tid].orEmpty()
            mine + w.versions[tid].orEmpty().filter { v -> mine.none { it.id == v.id } }.onEach { dirty += "version/$tid/${it.id}" }
        }
        val prices = cur.priceRows.associateBy { it.id }.toMutableMap()
        for (r in w.priceRows) {
            val old = prices[r.id]
            if (old == null || r.updatedAt > old.updatedAt) { prices[r.id] = r; dirty += "price/${r.id}" }
        }
        cur.copy(shop = cur.shop ?: w.shop, tickets = tickets, fittings = fittings, versions = versions, priceRows = prices.values.toList(), unsynced = cur.unsynced + dirty)
    })
    if (!ok) return null
    read.customers?.let { list ->
        saveBookRaw { cur ->
            val all = cur.customers.toMutableMap()
            for (cu in list) { val old = all[cu.id]; if (old == null || cu.updatedAt > old.updatedAt) all[cu.id] = cu }
            cur.copy(customers = all)
        }
    }
    // A record that does not fit its schema is skipped and counted (as web's mergeBackup).
    return MergeCounts(added, same, conflict, invalid = read.invalid)
}

/** "Clear this device": removes the device copy only. The account keeps its records. */
fun Core.clearDevice(): Boolean {
    env.store.clear()
    return saveRaw({ Workspace() }) && saveBookRaw { CustomerBook() }
}

val Core.unsyncedCount: Int get() = workspace.value.unsynced.size

@Suppress("unused")
private fun Part.word() = name

/**
 * "Delete my data" (spec 16.A8 and 16.A17). Each phase is kept in a receipt on the device, so a restart goes on from
 * where it stopped. Returns true only when every step is done; then the device is cleared.
 */
suspend fun Core.deleteMyData(): Boolean {
    deleting = true
    usage.count("delete_start")
    val ok = try { deleteMyDataRaw() } finally { deleting = false }
    // The waiting counts go with the data; the finished delete itself is counted after that, as on web.
    if (ok) { usage.clear(); usage.count("delete_end") } else usage.count("delete_fail")
    return ok
}

/**
 * Link Google (S15), as web: [token] opens the Google picker and gives its ID token, or null when the person
 * cancels. The shop keeps its user id. Counted (4h): start, then end or fail.
 */
suspend fun Core.linkGoogle(token: suspend () -> String?): com.midknightltd.hybridkit.base.LinkResult {
    usage.count("link_start")
    val r = runCatching { token() }.fold(
        { t -> if (t == null) com.midknightltd.hybridkit.base.LinkResult.Cancelled else env.account.linkGoogle(t) },
        { e -> com.midknightltd.hybridkit.base.LinkResult.Failed(e.javaClass.simpleName) },
    )
    // In use: the count waits for the person's choice (link_end once a shop opens or tickets move, link_fail if not).
    when (r) {
        is com.midknightltd.hybridkit.base.LinkResult.Linked -> usage.count("link_end")
        is com.midknightltd.hybridkit.base.LinkResult.InUse -> Unit
        else -> usage.count("link_fail")
    }
    return r
}

/** The model screen's Get: the download, counted (4h). */
suspend fun Core.getModel() {
    usage.count("model_get_start")
    runCatching { gate.download() }
    if (gate.isReady) usage.count("model_get_end") else usage.count("model_get_fail")
}

/** The backup file: written by the screen, counted (4h). */
fun Core.saveBackup(write: (String) -> Unit, includeCustomers: Boolean): Boolean {
    usage.count("backup_save_start")
    val ok = runCatching { write(backupJson(includeCustomers)) }.isSuccess
    if (ok) usage.count("backup_save_end") else usage.count("backup_save_fail")
    return ok
}

private suspend fun Core.deleteMyDataRaw(): Boolean {
    val acc = env.account
    val signed = acc.ensure(online) as? com.midknightltd.hybridkit.base.SignInState.SignedIn ?: return false
    val uid = signed.uid
    val base = "shops/$uid"
    fun phase(p: String) = env.prefs.putString("delete.$uid", p)
    val started = env.prefs.getString("delete.$uid")
    fun obj(vararg kv: Pair<String, Any>) = kotlinx.serialization.json.JsonObject(kv.associate { (k, v) ->
        k to when (v) { is Int -> kotlinx.serialization.json.JsonPrimitive(v); is Boolean -> kotlinx.serialization.json.JsonPrimitive(v); else -> kotlinx.serialization.json.JsonPrimitive(v.toString()) }
    })
    val t = now()
    if (started == null) {
        // The shop is marked first, so the rules refuse new business writes from any device. It must go before the
        // deletion record: once that exists the rules refuse every shop write, this one too.
        shop?.let { s ->
            val r = cloudRecord(uid, "shop", workspace.value.copy(shop = s.copy(deleting = true)))
            if (r is Core.CloudRecord.Ok && !acc.write(r.path, r.data)) return false
        }
        if (!acc.write("accountDeletions/$uid", obj("schemaVersion" to 1, "state" to "deleting", "startedAt" to t))) return false
        phase("marked:$t")
    }
    // "finished": the record already says deleted (the rules allow that change once), only the sign in is left.
    val finished = env.prefs.getString("delete.$uid")?.startsWith("finished:") == true
    if (!finished) phase("children:${env.prefs.getString("delete.$uid")?.substringAfter(':')}")
    val tickets = acc.listIds("$base/tickets") ?: return false
    for (tid in tickets) {
        for (sub in listOf("fittings", "versions")) {
            val ids = acc.listIds("$base/tickets/$tid/$sub") ?: return false
            for (id in ids) if (!acc.delete("$base/tickets/$tid/$sub/$id")) return false
        }
        if (!acc.delete("$base/tickets/$tid")) return false
    }
    for (col in listOf("priceRows", "jobs", "aiRuns", "meta", "usage")) {
        val ids = acc.listIds("$base/$col") ?: return false
        for (id in ids) if (!acc.delete("$base/$col/$id")) return false
    }
    if (!acc.delete(base)) return false
    // A read from the server: nothing is left under the shop. A record the listing did not see stops it here, while
    // the sign in can still reach it; the next try deletes it.
    for (col in listOf("tickets", "priceRows", "jobs", "aiRuns", "meta", "usage")) {
        if (acc.listIds("$base/$col")?.isEmpty() != true) return false
    }
    val startedAt = env.prefs.getString("delete.$uid")?.substringAfter(':') ?: t
    if (!finished) {
        if (!acc.write("accountDeletions/$uid", obj("schemaVersion" to 1, "state" to "deleted", "startedAt" to startedAt, "finishedAt" to now()))) return false
        phase("finished:$startedAt")
    }
    if (!acc.deleteUser()) return false
    env.prefs.putString("delete.$uid", null)
    env.jobStore.all().forEach { queue.remove(it.id) }
    // Nothing of the shop stays on the device: the kit's stores (key-value file with the payload log and ticks, the
    // ledger, the job queue, the Firestore offline cache), then the app's own files.
    val kitCleared = runCatching {
        com.midknightltd.hybridkit.core.deleteDeviceData(stores = listOf(env.prefs), ledger = env.ledgerStore, queue = queue, cache = env.localCache)
    }.isSuccess
    return clearDevice() && env.wipeDevice() && kitCleared
}
