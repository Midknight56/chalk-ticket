package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.LengthUnit
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.LineUnit
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Rational
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.logic.Units
import com.midknightltd.hybridkit.fake.FakeAnswer
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.preview.PreviewPresenter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The second reader's models and patience, as the web (setup.ts second_chain, read.ts): a silent model is left after 20
 * seconds; the first reading's model is not asked while another is left, and only when model_second_reader names it,
 * last.
 */
class SecondChainTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val hydrogen = "gemini-4-hydrogen"
    private val flash = "gemini-3.8-flash"
    private val lite = "gemini-3.5-flash-lite"
    private val quote = "Shorten left leg 2 cm"

    private fun answer(model: String, delayMs: Long = 0, error: String? = null) = FakeAnswer(
        "second_read", model = model, delayMs = delayMs, error = error,
        obj = if (error != null) null else Json.parseToJsonElement("""{"lines":[{"part":"leg_hem","op":"shorten","side":"left","amount":2,"unit":"cm","basis":"unstated","quote":"$quote"}]}"""),
    )

    private class Run(val scope: CoroutineScope, val w: DebugWorld, val id: String)

    private suspend fun TestScope.confirmed(second: String, answers: List<FakeAnswer>): Run {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val w = DebugWorld(
            scope, answers = answers,
            config = mutableMapOf("cloud_enabled" to "true", "model_read_cloud" to lite, "model_second_reader" to second, "model_step_down" to "$lite,$hydrogen,$flash"),
        )
        val core = w.core
        core.whatGoesUp.presenter = PreviewPresenter { Decision.SEND }
        assertTrue(core.startShop("cm", "USD"))
        core.start()
        advanceUntilIdle()
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val f = core.newFitting(id, "$quote.", "device")!!
        core.upsertLine(id, f.id, Line(
            id = core.newId(), part = Part.leg_hem, op = Op.shorten, side = Side.left, amount = 2.0, inputText = "2",
            nm = Units.nmOf(Rational(2, 1), LengthUnit.CM).nm, unit = LineUnit.cm, quote = quote, quoteStart = 0, quoteEnd = quote.length,
            status = LineStatus.proposed, origin = LineOrigin.device, sourceClauseIds = listOf(f.review!!.clauses.first().id),
        ))
        assertTrue(core.confirmLines(id, f.id))
        advanceUntilIdle()
        return Run(scope, w, id)
    }

    private fun Run.asked() = w.engine.calls.filter { it.spec.feature == "second_read" }.map { it.spec.cloudModel }
    private fun Run.reading(key: String) = (w.core.workspace.value.fittings[id]!!.single().secondReader!![key] as? JsonPrimitive)?.content

    @Test fun aSilentModelIsLeftAfterTwentySeconds() = runTest {
        val r = confirmed(hydrogen, listOf(answer(hydrogen, delayMs = 25_000), answer(flash)))
        assertEquals(listOf(hydrogen, flash), r.asked())
        assertEquals(flash, r.reading("model"))
        r.scope.cancel()
    }

    @Test fun theFirstReadingsModelIsLastWhenTheSecondReaderNamesIt() = runTest {
        val r = confirmed("$hydrogen,$lite", listOf(answer(hydrogen, error = "rate_limited"), answer(flash, error = "rate_limited"), answer(lite)))
        assertEquals(listOf(hydrogen, flash, lite), r.asked())
        assertEquals(lite, r.reading("model"))
        r.scope.cancel()
    }

    @Test fun theFirstReadingsModelIsNotAskedOtherwise() = runTest {
        val r = confirmed(hydrogen, listOf(answer(hydrogen, error = "rate_limited"), answer(flash, error = "rate_limited"), answer(lite)))
        assertEquals(listOf(hydrogen, flash), r.asked())
        assertEquals("waiting", r.reading("status"))
        r.scope.cancel()
    }
}
