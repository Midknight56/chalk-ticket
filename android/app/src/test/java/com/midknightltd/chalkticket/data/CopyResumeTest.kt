package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.Basis
import com.midknightltd.chalkticket.logic.LengthUnit
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.LineUnit
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Rational
import com.midknightltd.chalkticket.logic.Side as LogicSide
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.logic.Units
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Acceptance row R-32 (spec C: "60 line customer copy; lose signal midway. Every fixed instruction remains. Explanation
 * batches resume without missing or duplicated lines."). The cloud copies 6 sentences a call; the signal goes after
 * the third batch, with no device model to step down to. The fixed English sheet stays as it was; when the signal is
 * back the copy goes on from the fourth batch (the three done batches are not sent again), and the copy holds every
 * sentence once, in order.
 */
class CopyResumeTest {
    @Before fun setUp() = TestShared.install()

    @Test fun aSixtyLineCopyThatLosesSignalMidwayResumesWithNoLineMissingOrDoubled() = runTest {
        val w = DebugWorld(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            device = FakeDeviceControl(status = DeviceStatus.UNAVAILABLE),
            world = FakeWorld(deviceAvailable = false, online = true),
            config = mutableMapOf("cloud_enabled" to "true"),
        )
        val core = w.core
        core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
        core.start()
        core.gate.refresh()
        core.startShop("cm", "USD")
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Long job", "2026-11-24", rush = false))!!
        // Each line its own part, side and work, so none folds into another on the sheet.
        val combos = Part.entries.filter { it != Part.other && com.midknightltd.chalkticket.logic.StateLogic.sidedOf(it) != "never" }.flatMap { p -> listOf(Op.take_in, Op.shorten, Op.taper).flatMap { op -> listOf(LogicSide.left, LogicSide.right).map { Triple(p, it, op) } } }.take(60)
        // A fitting holds at most 40 lines (16.A15 S6), so the 60 lines come from two fittings of 30.
        for (half in combos.indices.chunked(30)) {
            val clauses = half.map { i -> "Row ${i + 1} take in ${i % 3 + 1} cm." }
            val note = clauses.joinToString(" ")
            val f = core.addByHand(id, note)!!
            var at = 0
            half.forEachIndexed { k, i ->
                val (part, side, op) = combos[i]
                val q = clauses[k].removeSuffix(".")
                val start = note.indexOf(q, at).also { at = it + q.length }
                val cm = (i % 3 + 1).toLong()
                check(core.upsertLine(id, f.id, Line(
                    id = core.newId(), part = part, op = op, side = side, amount = cm.toDouble(), inputText = "$cm",
                    nm = Units.nmOf(Rational(cm, 1), LengthUnit.CM).nm, unit = LineUnit.cm, basis = Basis.additional,
                    quote = q, quoteStart = start, quoteEnd = start + q.length, status = LineStatus.confirmed, origin = LineOrigin.manual,
                ))) { "line $i" }
            }
            check(core.confirmLines(id, f.id)) { "fitting confirmed" }
        }
        val english = core.sheetLines(id).map { it.sentence }
        assertEquals(60, english.size, "the sheet has 60 fixed lines")
        assertEquals(60, english.toSet().size, "each fixed line is different")

        // One answer per batch of 6, matched on its first numbered sentence; the fourth batch fails once for no signal.
        val batches = english.chunked(6)
        // The stand in copy keeps each number and unit and writes the side in Spanish, as the copy check asks (R-33).
        fun es(s: String) = "ES " + s.replace("left", "izquierdo").replace("right", "derecho")
        fun reply(chunk: List<String>) = buildJsonObject { put("sentences", JsonArray(chunk.map { s -> JsonPrimitive(es(s)) })) }.toString()
        batches.forEachIndexed { b, chunk ->
            if (b == 3) w.engine.script(FakeAnswer(Features.COPY, match = "1. ${chunk[0]}\n", error = "offline", times = 1))
            w.engine.script(FakeAnswer(Features.COPY, match = "1. ${chunk[0]}\n", text = reply(chunk)))
        }
        fun copyCalls() = synchronized(w.engine) { w.engine.calls.count { it.spec.feature == Features.COPY } }

        assertIs<CopyResult.NeedsSignal>(core.copyIn(id, "es"), "the copy waits for signal")
        val first = copyCalls()
        assertEquals(english, core.sheetLines(id).map { it.sentence }, "every fixed instruction remains as it was")

        val done = core.copyIn(id, "es")
        assertIs<CopyResult.Ready>(done, "the copy finishes once the signal is back")
        assertEquals(english.map { es(it) }, done.sentences, "every line once, in order: none missing, none doubled")
        assertEquals(batches.size - 3, copyCalls() - first, "the copy resumes at the fourth batch; the three done batches are not sent again")
        assertEquals(english, core.sheetLines(id).map { it.sentence }, "the fixed sheet is still the same")
    }
}
