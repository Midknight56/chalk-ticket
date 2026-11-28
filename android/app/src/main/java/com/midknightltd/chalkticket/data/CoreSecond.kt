package com.midknightltd.chalkticket.data

import com.midknightltd.hybridkit.queue.JobStatus
import com.midknightltd.hybridkit.base.CloudState
import com.midknightltd.chalkticket.ai.ReadWholeAnswer
import com.midknightltd.chalkticket.ai.firebaseAISchema
import com.midknightltd.chalkticket.logic.Check
import com.midknightltd.chalkticket.logic.CheckChunk
import com.midknightltd.chalkticket.logic.CheckInput
import com.midknightltd.chalkticket.logic.Clause
import com.midknightltd.chalkticket.logic.Compare
import com.midknightltd.chalkticket.logic.Diff
import com.midknightltd.chalkticket.logic.DiffKind
import com.midknightltd.chalkticket.logic.Garment
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.WireLine
import com.midknightltd.chalkticket.ui.S
import com.midknightltd.chalkticket.ui.opWord
import com.midknightltd.chalkticket.ui.partWord
import com.midknightltd.hybridkit.core.FailureKind
import com.midknightltd.hybridkit.ai.KitPrompt
import com.midknightltd.hybridkit.ai.KitSchema
import com.midknightltd.hybridkit.core.KitFailure
import com.midknightltd.hybridkit.core.Side
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.Payload
import com.midknightltd.hybridkit.queue.HandlerResult
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The second reader (spec 5e, 16.A3): after "Confirm lines", a different, larger cloud model reads the whole note
 * again and code compares the two readings. Advisory only: it never changes the tailor's lines.
 */
fun Core.secondReaderAllowed(): Boolean =
    shop?.secondReader == true && shop?.deviceOnly != true &&
        config.cloudOn(userSwitch = true) && config.cloudOn(userSwitch = true, enabledKey = "second_reader_enabled") &&
        config.models("model_second_reader").isNotEmpty()

/**
 * The ticket is open: a second reading still waiting is asked again, and opening never shows What goes up. Only a queued
 * job whose yes is held for this exact text runs now. A reading with no yes held on this phone (the app closed on the
 * sheet, or it came from another device) stays waiting.
 */
fun Core.ticketOpened(ticketId: String) {
    if (!online || !secondReaderAllowed()) return
    env.scope.launch {
        val jobs = env.jobStore.all()
        val approved = workspace.value.fittingsOf(ticketId).filter {
            // One that is being read, or whose sheet is up, is not asked a second time.
            it.confirmed && it.id !in secondRunning && (it.secondReader?.get("status") as? JsonPrimitive)?.content == "waiting"
        }.mapNotNull { f ->
            jobs.firstOrNull { it.kind == Features.SECOND && it.target == "$ticketId/${f.id}" }
                ?.takeIf { it.status == JobStatus.WAITING || it.status == JobStatus.WAITING_QUOTA }
                ?.takeIf { jobHasYes(it.id, Payload(Features.SECOND, secondReaderPrompt(ticketId, f))) }
        }
        if (approved.isEmpty()) return@launch
        // The queue runs every due job, and another one may need to ask (its text changed): then none runs from here, and
        // the next signal or app start takes them all.
        val now = env.clock.nowMs()
        val ids = approved.map { it.id }.toSet()
        val otherDue = jobs.any {
            it.id !in ids && ((it.status == JobStatus.WAITING || it.status == JobStatus.WAITING_QUOTA) && it.nextTryAt <= now ||
                it.status == JobStatus.RUNNING && it.leaseUntil <= now)
        }
        if (otherDue) return@launch
        for (job in approved) queue.runNow(job.id)
        queue.runDue(true)
    }
}

/** Called once a fitting is confirmed. The "what goes up" sheet comes before the read. */
fun Core.startSecondRead(ticketId: String, fittingId: String) {
    if (!secondReaderAllowed()) return
    setSecondReader(ticketId, fittingId, status = "waiting", at = null)
    // Marked here, before the launch: a ticket opened in the same moment does not ask too.
    secondRunning.add(fittingId)
    env.scope.launch { runSecondRead(ticketId, fittingId, ask = true) }
}

/** The prompt: read.txt in its whole shape, with the state from before this fitting. */
fun Core.secondReaderPrompt(ticketId: String, f: StoredFitting): String = promptFor(ticketId, f.noteText, small = false, uptoSeq = f.seq - 1)

/**
 * One run. [ask] shows the sheet (the first try); a queued retry already has the tailor's yes.
 * Offline or out of quota: the job waits in the queue and the status stays "waiting".
 */
suspend fun Core.runSecondRead(ticketId: String, fittingId: String, ask: Boolean, jobId: String? = null): HandlerResult {
    usage.count("second_read_start")
    secondRunning.add(fittingId)
    val r = try { runSecondReadRaw(ticketId, fittingId, ask, jobId) } finally { secondRunning.remove(fittingId) }
    val st = workspace.value.fittings[ticketId]?.firstOrNull { it.id == fittingId }?.secondReader?.get("status")?.let { (it as? JsonPrimitive)?.content }
    if (st == "agreed" || st == "differs") usage.count("second_read_end") else if (st == "failed") usage.count("second_read_fail")
    return r
}

private suspend fun Core.runSecondReadRaw(ticketId: String, fittingId: String, ask: Boolean, jobId: String?): HandlerResult {
    val f = workspace.value.fittings[ticketId]?.firstOrNull { it.id == fittingId } ?: return HandlerResult.Done(null)
    if (!f.confirmed) return HandlerResult.Done(null)
    // A queued retry whose yes was taken back (Keep on this device, or the cloud turned off): nothing goes up.
    if (!ask && cloudState() != CloudState.ON) { setSecondReader(ticketId, fittingId, status = "off"); return HandlerResult.Done(null) }
    val prompt = secondReaderPrompt(ticketId, f)
    val target = "$ticketId/$fittingId"
    // 16.A7: a queued run sends only the text approved at Send; changed text asks again.
    if (!ask && jobId != null && !jobStillApproved(jobId, Payload(Features.SECOND, prompt))) {
        setSecondReader(ticketId, fittingId, status = "off")
        return HandlerResult.Done(null)
    }
    if (ask) {
        val payload = Payload(Features.SECOND, prompt)
        if (whatGoesUp.ask(payload, alwaysAsk = true) != Decision.SEND) {
            setSecondReader(ticketId, fittingId, status = "off")
            return HandlerResult.Done(null)
        }
        saveRaw({ it.copy(lastSent = SentRecord(Features.SECOND, payload.text, payload.totalBytes, now())) })
        if (!online) {
            queue.enqueue("second_read", payload = null, target = target, approved = true).also { keepJobReceipt(it.id, payload) }
            setSecondReader(ticketId, fittingId, status = "waiting")
            return HandlerResult.Done(null)
        }
    }
    val r = router.obj(
        Features.SECOND, KitPrompt(prompt),
        KitSchema(ReadWholeAnswer.serializer(), "schemas/ai/read-whole.wire.json") { ReadWholeAnswer.firebaseAISchema() },
        Side.CLOUD,
    ).map { it.lines }.capped(com.midknightltd.chalkticket.ai.MAX_LINES)
    return when (r) {
        is Mapped.Failed -> when (r.kind) {
            FailureKind.OFFLINE, FailureKind.RATE_LIMITED, FailureKind.SERVER_BUSY, FailureKind.TIMEOUT -> {
                if (ask) {
                    queue.enqueue("second_read", payload = null, target = target, approved = true).also { keepJobReceipt(it.id, Payload(Features.SECOND, prompt)) }
                    setSecondReader(ticketId, fittingId, status = "waiting")
                    HandlerResult.Done(null)
                } else {
                    HandlerResult.Retry(KitFailure(r.kind, "second reader"))
                }
            }
            // No access in the queue: the kit refreshes App Check and sign in once, then holds the job as BLOCKED.
            FailureKind.APP_CHECK, FailureKind.UNAUTHENTICATED -> if (!ask) {
                setSecondReader(ticketId, fittingId, status = "waiting")
                HandlerResult.Retry(KitFailure(r.kind, "second reader"))
            } else {
                setSecondReader(ticketId, fittingId, status = "failed")
                HandlerResult.Done(null)
            }
            else -> {
                // A schema failure after the router's repair try, or anything else: never counts as agreement.
                setSecondReader(ticketId, fittingId, status = "failed")
                HandlerResult.Done(null)
            }
        }
        is Mapped.Ok -> {
            val clauses = f.review?.clauses.orEmpty().map { Clause(it.id, it.start, it.end) }
            val checked = Check.checkRead(
                CheckInput(
                    r.value.map { WireLine(it.part, it.op, it.side, it.amount, it.unit, it.basis, it.quote) },
                    CheckChunk(f.noteText, 0), f.noteText, clauses,
                    Garment.fromString(workspace.value.tickets[ticketId]?.garment ?: "other"), LineOrigin.cloud,
                ) { newId() },
            )
            val a = f.lines.filter { it.status != LineStatus.rejected && it.status != LineStatus.proposed }
            val result = Compare.compareReadings(a, checked.lines, ::newId)
            val sameModel = (f.readBy == "cloud" || f.readBy == "mixed") && r.model != null &&
                r.model == config.models("model_read_cloud").firstOrNull()
            setSecondReader(ticketId, fittingId, status = result.status, model = r.model, sameModel = sameModel, diffs = result.diffs)
            HandlerResult.Done(null)
        }
    }
}

/** "Keep mine" on one difference (R16). When every difference is kept, the fitting's kept flag is set. */
fun Core.keepSecondReaderDiff(ticketId: String, fittingId: String, diffId: String): Boolean {
    val f = workspace.value.fittings[ticketId]?.firstOrNull { it.id == fittingId } ?: return false
    val sr = f.secondReader ?: return false
    val diffs = (sr["diffs"] as? JsonArray)?.map { it as JsonObject } ?: return false
    if (diffs.none { (it["id"] as? JsonPrimitive)?.content == diffId }) return false
    val next = diffs.map { d -> if ((d["id"] as? JsonPrimitive)?.content == diffId) JsonObject(d + ("kept" to JsonPrimitive(true))) else d }
    val allKept = next.all { (it["kept"] as? JsonPrimitive)?.content == "true" }
    val obj = JsonObject(sr + ("diffs" to JsonArray(next)) + ("kept" to JsonPrimitive(allKept)))
    return writeSecondReader(ticketId, fittingId, obj)
}

/** The differences still open on the newest confirmed fitting, for S9. */
fun Core.openSecondReaderDiffs(ticketId: String): List<Pair<StoredFitting, JsonObject>> {
    val f = workspace.value.fittingsOf(ticketId).lastOrNull { it.confirmed } ?: return emptyList()
    val sr = f.secondReader ?: return emptyList()
    if ((sr["status"] as? JsonPrimitive)?.content != "differs") return emptyList()
    return (sr["diffs"] as? JsonArray).orEmpty().map { it as JsonObject }
        .filter { (it["kept"] as? JsonPrimitive)?.content != "true" }.map { f to it }
}

/** Opposite operation or basis needs a decision before approval (16.A3). Other differences are notices. */
fun Core.secondReaderBlocks(ticketId: String): Boolean =
    openSecondReaderDiffs(ticketId).any { (_, d) -> (d["kind"] as? JsonPrimitive)?.content == DiffKind.meaning.name }

private fun Core.setSecondReader(
    ticketId: String, fittingId: String, status: String, model: String? = null, sameModel: Boolean = false, diffs: List<Diff> = emptyList(),
    at: String? = now(),
): Boolean {
    val obj = buildJsonObject {
        put("status", status)
        model?.let { put("model", it.take(60)) }
        at?.let { put("at", it) }
        if (sameModel) put("sameModel", true)
        put("diffs", JsonArray(diffs.take(24).map { diffRecord(it) }))
    }
    return writeSecondReader(ticketId, fittingId, obj)
}

private fun Core.diffRecord(d: Diff): JsonObject = buildJsonObject {
    put("id", d.id)
    put("kind", d.kind.name)
    put("key", d.key.take(60))
    put("text", diffText(d).take(280))
    put("quote", d.quote.take(280))
    put("kept", d.kept)
    d.candidate?.let { put("candidate", StoreJson.encodeToJsonElement(Line.serializer(), it)) }
    d.aLineId?.let { put("confirmedLineId", it) }
}

/** The words for one difference, built by code from its kind and the second reader's own line. */
private fun Core.diffText(d: Diff): String {
    val c = d.candidate
    val what = c?.let { l ->
        listOfNotNull(partWord(l.part.name), opWord(l.op.name), l.side.name.takeIf { it != "none" }?.let { S("side.$it") },
            l.inputText?.let { amount -> "$amount ${l.unit.name.takeIf { it != "none" } ?: ""}".trim() }).joinToString(" ")
    }
    return when (d.kind) {
        DiffKind.missing -> S("s9.sr.missing")
        else -> listOfNotNull(what, "“${d.quote}”".takeIf { d.quote.isNotBlank() }).joinToString(": ").ifBlank { d.key }
    }
}

/** Writes the second reader state on a confirmed fitting (the only field that changes after Confirm lines). */
private fun Core.writeSecondReader(ticketId: String, fittingId: String, obj: JsonObject): Boolean =
    saveRaw({ w ->
        w.copy(fittings = w.fittings + (ticketId to w.fittings[ticketId].orEmpty().map { if (it.id == fittingId) it.copy(secondReader = obj, updatedAt = now()) else it }))
    }, "fitting/$ticketId/$fittingId", "ticket/$ticketId")
