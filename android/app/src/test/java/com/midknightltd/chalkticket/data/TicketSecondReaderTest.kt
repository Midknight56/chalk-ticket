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
import com.midknightltd.chalkticket.ui.S
import com.midknightltd.chalkticket.ui.TicketPaper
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
 * The ticket tells the truth about the second reader (as the web does): a version approved while the reading was still
 * on its way records "waiting", and the ticket then says what that fitting's reading says now. "Not run" is only for a
 * reader that is off.
 */
class TicketSecondReaderTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val quote = "Shorten left leg 2 cm"
    private val note = "Shorten left leg 2 cm."

    private class Run(val scope: CoroutineScope, val w: DebugWorld, val id: String, val version: Version)

    /** A confirmed fitting, approved at once while the second reader is where [online] and [decision] leave it. */
    private suspend fun TestScope.approved(online: Boolean, decision: Decision = Decision.SEND): Run {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val second = FakeAnswer("second_read", obj = Json.parseToJsonElement("""{"lines":[{"part":"leg_hem","op":"shorten","side":"left","amount":2,"unit":"cm","basis":"unstated","quote":"$quote"}]}"""))
        val w = DebugWorld(scope, answers = listOf(second))
        val core = w.core
        core.whatGoesUp.presenter = PreviewPresenter { decision }
        assertTrue(core.startShop("cm", "USD"))
        core.start()
        advanceUntilIdle()
        w.signal.set(online)
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val f = core.newFitting(id, note, "device")!!
        core.upsertLine(id, f.id, Line(
            id = core.newId(), part = Part.leg_hem, op = Op.shorten, side = Side.left, amount = 2.0, inputText = "2",
            nm = Units.nmOf(Rational(2, 1), LengthUnit.CM).nm, unit = LineUnit.cm, quote = quote, quoteStart = 0, quoteEnd = quote.length,
            status = LineStatus.proposed, origin = LineOrigin.device, sourceClauseIds = listOf(f.review!!.clauses.first().id),
        ))
        assertTrue(core.confirmLines(id, f.id))
        advanceUntilIdle()
        val cuts = core.sheetLines(id).associate { it.key to "cut" }
        val v = core.approve(id, core.newId(), cuts, emptyMap(), customerAgreed = true, secondReader = core.secondReaderState(id).word)!!
        return Run(scope, w, id, v)
    }

    private fun Run.line(): String {
        val t = w.core.workspace.value.tickets.getValue(id)
        val v = w.core.workspace.value.versionsOf(id).first { it.id == version.id }
        return (TicketPaper.ticketData(w.core, t, v, false, w.core.now(), true).getValue("secondReader") as JsonPrimitive).content
    }

    private fun said(key: String) = S("s10.sr", "state" to S(key))

    @Test fun aTicketApprovedWithNoSignalSaysTheReadingWaits() = runTest {
        val r = approved(online = false)
        assertEquals("waiting", r.version.secondReader)
        assertEquals(said("s6.waitingCloud"), r.line())
        r.scope.cancel()
    }

    @Test fun whenTheReadingComesInTheTicketSaysWhatItSaid() = runTest {
        val r = approved(online = false)
        assertEquals("waiting", r.version.secondReader)
        r.w.signal.set(true)
        r.w.core.onSignal()
        advanceUntilIdle()
        assertEquals("agreed", (r.w.core.workspace.value.fittings[r.id]!!.single().secondReader!!["status"] as JsonPrimitive).content, "the waiting reading ran")
        assertEquals(said("s10.sr.agrees"), r.line())
        r.scope.cancel()
    }

    @Test fun aReaderThatIsOffIsNotRun() = runTest {
        val r = approved(online = true, decision = Decision.NOT_NOW)
        assertEquals("off", r.version.secondReader)
        assertEquals(said("s10.sr.notRun"), r.line())
        r.scope.cancel()
    }
}
