package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The 40 labelled notes (spec 9g). A perfect model answer (shared/fixtures/model-answers) goes through the real read
 * check, the merge into the fitting, the pin rules and the answer code; the lines, the pins and the boxed clauses must
 * equal the labels. This scores the code apart from any model. Where the code and a label disagree, the test reports it.
 */
class GoldenNotesTest {
    @BeforeTest fun setUp() = TestShared.install()

    private fun fixture(dir: String, id: String): JsonObject =
        Json.parseToJsonElement(File(TestShared.dir, "fixtures/$dir/$id.json").readText(Charsets.UTF_8)).jsonObject

    private val ids: List<String> = File(TestShared.dir, "fixtures/golden").listFiles { f -> f.name.endsWith(".json") }!!
        .map { it.name.removeSuffix(".json") }.sorted()

    private var checkedLines = 0
    private var checkedFittings = 0

    private fun num(e: kotlinx.serialization.json.JsonElement?): Double? = (e as? JsonPrimitive)?.takeIf { it.contentOrNull != null }?.doubleOrNull

    private suspend fun kotlinx.coroutines.test.TestScope.run(id: String): List<String> {
        val gold = fixture("golden", id)
        val ans = fixture("model-answers", id)
        val fits = gold.getValue("fittings").jsonArray
        val answersJson = ans.getValue("fittings").jsonArray
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val script = answersJson.map { a ->
            FakeAnswer(
                "read_note",
                obj = JsonObject(mapOf("lines" to a.jsonObject.getValue("lines"))),
                side = "cloud",
                times = 1,
            )
        }
        val w = DebugWorld(
            scope, FakeDeviceControl(DeviceStatus.UNAVAILABLE), FakeWorld(deviceAvailable = false),
            answers = script,
            config = mutableMapOf("cloud_enabled" to "true", "second_reader_enabled" to "false"),
        )
        val core = w.core
        // The read preview sheet is answered "send": the model sees the masked note.
        scope.launch { core.sheet.collect { it?.answer?.complete(Decision.SEND) } }
        val bad = mutableListOf<String>()
        try {
            assertTrue(core.startShop("cm", "USD"))
            core.start()
            advanceUntilIdle()
            val customer = gold["customer"]?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.jsonPrimitive?.content
            val tid = core.createTicket(
                Core.TicketDraft(
                    core.newNumber(), gold.getValue("garment").jsonPrimitive.content, "", "2026-11-20", rush = false,
                    customer = customer?.let { Customer(id = "cust-1", name = it, createdAt = "2026-11-17T16:00:00Z", updatedAt = "2026-11-17T16:00:00Z") },
                ),
            )!!
            for ((i, fit) in fits.withIndex()) {
                val where = "$id fitting ${i + 1}"
                checkedFittings++
                val f0 = core.readNote(tid, fit.jsonObject.getValue("note").jsonPrimitive.content)!!
                advanceUntilIdle()
                var f = core.workspace.value.fittings[tid]!!.first { it.id == f0.id }
                val expect = fit.jsonObject.getValue("expect").jsonObject
                val want = expect.getValue("lines").jsonArray
                if (f.lines.size != want.size) bad += "$where: ${f.lines.size} lines, want ${want.size} (dropped ${f.dropped.map { it.reason + ":" + it.quote }})"
                want.forEachIndexed { j, wl ->
                    val l = f.lines.getOrNull(j) ?: return@forEachIndexed
                    checkedLines++
                    val o = wl.jsonObject
                    val parts = o.getValue("part").jsonArray.map { it.jsonPrimitive.content }
                    val bases = o.getValue("basis").jsonArray.map { it.jsonPrimitive.content }
                    val wantAmount = num(o["amount"])
                    val unitWord = when (l.unit) { com.midknightltd.chalkticket.logic.LineUnit.`in` -> "in"; else -> l.unit.name }
                    if (l.part.name !in parts || l.op.name != o.getValue("op").jsonPrimitive.content || l.side.name != o.getValue("side").jsonPrimitive.content ||
                        unitWord != o.getValue("unit").jsonPrimitive.content || l.basis.name !in bases || wantAmount != l.amount
                    ) {
                        bad += "$where line ${j + 1}: got part=${l.part} op=${l.op} side=${l.side} unit=$unitWord basis=${l.basis} amount=${l.amount} want $o"
                    }
                }
                val r = core.pinResult(tid, f)!!
                val rules = (r.lines.values.flatten().map { it.rule.toString() } + r.fitting.map { it.rule.toString() } + (if (r.clauses.isNotEmpty()) listOf("R6") else emptyList())).toSortedSet()
                val wantPins = expect.getValue("pins").jsonArray.map { it.jsonPrimitive.content }.sorted()
                if (rules.toList() != wantPins.toSortedSet().toList()) bad += "$where pins: got $rules want $wantPins"
                val boxed = expect.getValue("boxed").jsonPrimitive.intOrNull
                if (r.clauses.size != boxed) bad += "$where boxed: got ${r.clauses.size} want $boxed"
                if (i < fits.size - 1) {
                    val said = fit.jsonObject.getValue("answers").jsonObject
                    for ((lineId, pins) in r.lines) for (pin in pins) {
                        val rule = pin.rule.toString()
                        val s = said[rule]?.jsonPrimitive?.content ?: continue
                        val line = f.lines.first { it.id == lineId }
                        val taps = when (rule) {
                            "R10" -> listOf("asym_yes")
                            "R21" -> listOf("op:${line.op.name}")
                            "R27" -> listOf("extent:knee", if (Regex("total", RegexOption.IGNORE_CASE).containsMatchIn(s)) "scope:total" else "scope:each_side")
                            "R19" -> listOf(pin.answers.first { it.startsWith("target:") })
                            else -> emptyList()
                        }
                        for (tap in taps) core.answerPin(tid, f.id, PinView("$rule:$lineId", rule, lineId, true, "", emptyList()), tap)
                    }
                    f = core.workspace.value.fittings[tid]!!.first { it.id == f.id }
                    val after = core.pinResult(tid, f)
                    if (after == null || !after.canConfirm) { bad += "$where: a red pin blocks the next fitting"; break }
                    core.confirmLines(tid, f.id)
                }
            }
        } finally {
            scope.cancel()
        }
        return bad
    }

    @Test fun thereAre40EachWithAModelAnswerPerFitting() {
        assertEquals(40, ids.size)
        for (id in ids) assertEquals(fixture("model-answers", id).getValue("fittings").jsonArray.size, fixture("golden", id).getValue("fittings").jsonArray.size, id)
    }

    @Test fun everyLabelledLineAndPinMatchesTheCode() = runTest {
        val bad = mutableListOf<String>()
        for (id in ids) bad += run(id)
        assertEquals(emptyList(), bad, bad.joinToString("\n"))
        // The run is not vacuous: every labelled fitting was read and its lines compared.
        val labelled = ids.map { fixture("golden", it).getValue("fittings").jsonArray }.flatMap { it }.map { it.jsonObject.getValue("expect").jsonObject.getValue("lines").jsonArray.size }
        assertEquals(ids.sumOf { fixture("golden", it).getValue("fittings").jsonArray.size }, checkedFittings)
        assertEquals(labelled.sum(), checkedLines)
    }
}
