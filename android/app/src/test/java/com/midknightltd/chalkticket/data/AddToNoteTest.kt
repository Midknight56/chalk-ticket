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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** S7 with no note source (16.A15): the line's code built sentence goes at the end of the note as a linked clause, as web. */
class AddToNoteTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun aLineWithNoSourceAddsItsSentenceToTheNoteAsALinkedClause() {
        val core = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default)).core
        assertTrue(core.startShop("cm", "USD"))
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val f = core.addByHand(id, "Customer prefers a slim fit.")!!
        val line = Line(
            id = core.newId(), part = Part.waist, op = Op.take_in, side = Side.none, amount = 2.0, inputText = "2",
            nm = Units.nmOf(Rational(2, 1), LengthUnit.CM).nm, unit = LineUnit.cm, quote = "", quoteStart = 0, quoteEnd = 0,
            status = LineStatus.confirmed, origin = LineOrigin.manual,
        )
        assertTrue(core.upsertLine(id, f.id, line))
        assertTrue(core.addToNote(id, f.id, line.id))
        val after = core.workspace.value.fittings[id]!!.first { it.id == f.id }
        val l = after.lines.single()
        assertTrue(after.noteText.startsWith("Customer prefers a slim fit. "))
        assertTrue(l.quote.isNotBlank())
        assertEquals(l.quote, after.noteText.substring(l.quoteStart, l.quoteEnd))
        val clauses = after.review!!.clauses
        assertEquals(2, clauses.size)
        val c = clauses.last()
        assertEquals(listOf(l.id), c.lineIds)
        assertEquals(listOf(c.id), l.sourceClauseIds)
        assertEquals(com.midknightltd.chalkticket.logic.Digest.sha256Hex(after.noteText), after.review!!.noteDigest)
    }
}
