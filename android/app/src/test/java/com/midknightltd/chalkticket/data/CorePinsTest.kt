package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.ClauseDecision
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.LineUnit
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.ui.Seed
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The shared pin rules on a real fitting: the count on the ticket, the answer words, and one answer each way. */
class CorePinsTest {
    @BeforeTest fun setUp() = TestShared.install()

    private fun Core.fitting(id: String, fid: String) = workspace.value.fittings[id]!!.first { it.id == fid }

    /** The clause a quote starts in, as the reader links it (logic/Check.kt). */
    private fun Core.clauseAt(id: String, fid: String, start: Int) = listOf(fitting(id, fid).review!!.clauses.first { start >= it.start && start < it.end }.id)

    @Test fun editingTheOnlySkirtHemDoesNotAskWhichWords() = runTest {
        val core = DebugWorld(backgroundScope).core
        Seed.shop(core)
        val id = Seed.ticket(core, garment = "skirt")
        val note = "Shorten hem 6 cm."
        val fitting = core.newFitting(id, note, "device")!!
        val read = Seed.line(core, note, "Shorten hem 6 cm", Part.leg_hem, Op.shorten, Side.none, 6)
        assertTrue(core.upsertLine(id, fitting.id, read))

        assertTrue(core.upsertLine(id, fitting.id, read.copy(part = Part.hem, status = LineStatus.edited, unitConfirmed = true)))

        assertEquals(Part.hem, core.fitting(id, fitting.id).lines.single().part)
        assertEquals(emptyList(), core.pinsOf(id, fitting.id).filter { it.rule == "R24" }.map { it.answers.map { answer -> answer.label } })
    }

    @Test fun distinctNoteWordsKeepTheirOriginalPlaceWhenChosen() = runTest {
        val core = DebugWorld(backgroundScope).core
        Seed.shop(core)
        val id = Seed.ticket(core, garment = "skirt")
        val note = "Shorten hem 6 cm. Shorten hem 6 cm. Lining hem 6 cm"
        val fitting = core.newFitting(id, note, "device")!!
        val read = Seed.line(core, note, "hem 6 cm", Part.hem, Op.shorten, Side.none, 6)
        assertTrue(core.upsertLine(id, fitting.id, read))

        val pin = core.pinsOf(id, fitting.id).single { it.rule == "R24" }
        assertEquals(listOf("Shorten hem 6 cm.", "Lining hem 6 cm"), pin.answers.map { it.label })
        assertEquals(PinOutcome.Stored, core.answerPin(id, fitting.id, pin, pin.answers.last().id))
        assertEquals(note.lastIndexOf("hem 6 cm"), core.fitting(id, fitting.id).lines.single().quoteStart)
    }

    @Test fun anAmountWithNoUnitPinsTheLineUntilAnswered() = runTest {
        val core = DebugWorld(backgroundScope).core
        assertTrue(core.startShop("cm", "USD"))
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val note = "Shorten left leg 2."
        val f = core.newFitting(id, note, "device")!!
        val q = "Shorten left leg 2"
        val line = Line(
            id = core.newId(), part = Part.leg_hem, op = Op.shorten, side = Side.left, amount = 2.0, inputText = "2",
            nm = null, unit = LineUnit.none, quote = q, quoteStart = 0, quoteEnd = q.length,
            status = LineStatus.proposed, origin = LineOrigin.device, sourceClauseIds = core.clauseAt(id, f.id, 0),
        )
        assertTrue(core.upsertLine(id, f.id, line))

        val pins = core.pinsOf(id, f.id)
        val r3 = pins.single { it.rule == "R3" && it.lineId == line.id }
        assertTrue(r3.red)
        assertEquals("2 what?", r3.text)
        assertEquals(listOf("cm", "in"), r3.answers.map { it.label })
        assertTrue(core.workspace.value.tickets[id]!!.openPins > 0, "the ticket counts the red pin")

        assertEquals(PinOutcome.Stored, core.answerPin(id, f.id, r3, "unit_cm"))
        assertEquals(LineUnit.cm, core.fitting(id, f.id).lines.single().unit)
        assertTrue(core.pinsOf(id, f.id).none { it.rule == "R3" }, "the pin is gone once answered")
        assertEquals(emptyList(), core.pinsOf(id, f.id).filter { it.red }.map { it.rule + " " + it.text })
        assertEquals(0, core.workspace.value.tickets[id]!!.openPins)
    }

    @Test fun anUncoveredClauseIsBoxedAndARemarkClearsIt() = runTest {
        val core = DebugWorld(backgroundScope).core
        assertTrue(core.startShop("cm", "USD"))
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val note = "Shorten left leg 2 cm. Customer prefers a slim fit."
        val f = core.newFitting(id, note, "device")!!
        val q = "Shorten left leg 2 cm"
        core.upsertLine(id, f.id, Line(
            id = core.newId(), part = Part.leg_hem, op = Op.shorten, side = Side.left, amount = 2.0, inputText = "2",
            nm = 20_000_000, unit = LineUnit.cm, quote = q, quoteStart = 0, quoteEnd = q.length,
            status = LineStatus.proposed, origin = LineOrigin.device, sourceClauseIds = core.clauseAt(id, f.id, 0),
        ))
        val box = core.pinsOf(id, f.id).single { it.rule == "R6" }
        val clause = core.fitting(id, f.id).review!!.clauses.first { it.id == box.lineId }
        assertTrue(note.substring(clause.start, clause.end).contains("slim fit"))

        assertEquals(PinOutcome.Open("add_line"), core.answerPin(id, f.id, box, "add_line"), "add line needs the line screen")
        assertEquals(PinOutcome.Stored, core.answerPin(id, f.id, box, "remark"))
        assertEquals(ClauseDecision.remark, core.fitting(id, f.id).review!!.clauses.first { it.id == clause.id }.decision)
        assertTrue(core.pinsOf(id, f.id).none { it.rule == "R6" })
        assertEquals(emptyList(), core.pinsOf(id, f.id).filter { it.red }.map { it.rule + " " + it.text })
        assertEquals(0, core.workspace.value.tickets[id]!!.openPins)
    }
}
