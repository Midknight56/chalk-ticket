package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.logic.GoldenScore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Spec P-A4 on a phone: each golden note (the first fitting of shared/fixtures/golden/gNN.json) read by [Core.proofRead]
 * on its own new ticket, then scored against its labels with [GoldenScore]. One CSV row per note, then a total row.
 */
object GoldenProof {
    const val HEADER = "row_id,actual_source,ms,ok,error,calls,lines,fields_right,fields_total,score_pct"

    data class Row(val id: String, val source: String, val ms: Long, val ok: Boolean, val error: String, val calls: Int, val lines: Int, val score: GoldenScore.Score)

    /** [files] are golden file texts. [nowMs] is the clock for the milliseconds. */
    suspend fun readAll(core: Core, files: List<String>, nowMs: () -> Long = System::currentTimeMillis, onRow: (Row) -> Unit = {}): List<Row> = files.map { text ->
        val gold = Json.parseToJsonElement(text).jsonObject
        val id = gold.getValue("id").jsonPrimitive.content
        val fit = gold.getValue("fittings").jsonArray.first().jsonObject
        val want = fit.getValue("expect").jsonObject.getValue("lines").jsonArray
        // The golden customer goes on the ticket, so the note is masked as the app masks it before any model sees it.
        val stamp = java.time.Instant.ofEpochMilli(nowMs()).toString()
        val name = (gold["customer"] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
        val customer = name?.let { Customer(id = core.newId(), name = it, createdAt = stamp, updatedAt = stamp) }
        val tid = core.createTicket(Core.TicketDraft(core.newNumber(), gold.getValue("garment").jsonPrimitive.content, id, com.midknightltd.chalkticket.logic.Dates.defaultDue(core.env.today()), rush = false, customer = customer))
        val started = nowMs()
        val read = tid?.let { core.proofRead(it, fit.getValue("note").jsonPrimitive.content) }
        val ms = nowMs() - started
        val progress = tid?.let { core.reads.value[it] }
        val failure = progress?.lastFailure
        val lines = read?.lines.orEmpty()
        val row = Row(
            id = id,
            source = read?.readBy ?: "none",
            ms = ms,
            ok = read != null && failure == null,
            error = when { tid == null || read == null -> "store refused"; failure != null -> failure.name; else -> "" },
            calls = progress?.of ?: 0,
            lines = lines.size,
            score = GoldenScore.score(lines.map { GoldenScore.of(it) }, want),
        )
        onRow(row)
        row
    }

    fun csvLine(r: Row): String = listOf(r.id, r.source, r.ms, r.ok, r.error, r.calls, r.lines, r.score.right, r.score.total, r.score.pct).joinToString(",")

    /** The rows, then "ALL" with the summed fields and the spec's bar figure (95% of fields right). */
    fun csv(rows: List<Row>): String = buildString {
        append(HEADER).append('\n')
        rows.forEach { append(csvLine(it)).append('\n') }
        val all = rows.fold(GoldenScore.Score(0, 0)) { a, r -> a + r.score }
        append(listOf("ALL", "", rows.sumOf { it.ms }, rows.all { it.ok }, "", rows.sumOf { it.calls }, rows.sumOf { it.lines }, all.right, all.total, all.pct).joinToString(",")).append('\n')
    }
}
