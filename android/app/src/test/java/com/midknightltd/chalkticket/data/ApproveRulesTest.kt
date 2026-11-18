package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.Basis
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
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Spec 6f R14: a shorten by an amount needs Cut or Turn up; a finished length does not (shared approve.test.ts). */
class ApproveRulesTest {
    @BeforeTest fun setUp() = TestShared.install()

    private suspend fun ticketWith(core: Core, basis: Basis, cm: Long, quote: String): String {
        assertTrue(core.startShop("cm", "USD"))
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        val f = core.addByHand(id, quote)!!
        core.upsertLine(id, f.id, Line(
            id = core.newId(), part = Part.leg_hem, op = Op.shorten, side = Side.left, amount = cm.toDouble(), inputText = "$cm",
            nm = Units.nmOf(Rational(cm, 1), LengthUnit.CM).nm, unit = LineUnit.cm, basis = basis,
            quote = quote, quoteStart = 0, quoteEnd = quote.length, status = LineStatus.confirmed, origin = LineOrigin.manual,
        ))
        assertTrue(core.confirmLines(id, f.id))
        return id
    }

    @Test fun aShortenByAnAmountNeedsACutChoice() = runTest {
        val core = DebugWorld(backgroundScope).core
        val id = ticketWith(core, Basis.additional, 2, "Shorten left leg 2 cm")
        val l = core.sheetLines(id).single()
        assertTrue(l.isShorten)
        assertTrue(core.approveBlocker(id, emptyMap())!!.isNotEmpty())
        assertNull(core.approveBlocker(id, mapOf(l.key to "cut")))
    }

    @Test fun aFinishedLengthNeedsNoCutChoice() = runTest {
        val core = DebugWorld(backgroundScope).core
        val id = ticketWith(core, Basis.finished, 70, "Left leg finished length 70 cm")
        val l = core.sheetLines(id).single()
        assertEquals(false, l.isShorten)
        assertNull(core.approveBlocker(id, emptyMap()))
    }
}
