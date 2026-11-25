package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// A waist (or another part with no side, spec 6k) drops the side word from the line; the tailor's own words go into the
// line's remark, so "both sides" is not lost on the ticket.
class CheckSideRemarkTest {
    private var idCounter = 0

    @BeforeTest fun setUp() {
        TestShared.install()
        idCounter = 0
    }

    private fun read(note: String, part: String, op: String): Line {
        val text = Chunk.normalizeNote(note)
        val clauses = Chunk.splitClauses(text).mapIndexed { i, k -> Clause(id = "c$i", start = k.start, end = k.end) }
        val wire = WireLine(part = part, op = op, side = "none", amount = 2.0, unit = "cm", basis = "unstated", quote = note)
        val r = Check.checkRead(
            CheckInput(
                answer = listOf(wire), chunk = CheckChunk(text = text, start = 0), note = text, clauses = clauses,
                garment = Garment.trousers, origin = LineOrigin.cloud, newId = { (++idCounter).toString().padStart(26, '0') },
            ),
        )
        assertEquals(1, r.lines.size, "the line is kept")
        return r.lines[0]
    }

    @Test fun aWaistLineKeepsBothSidesInItsRemark() {
        val l = read("take in the waist both sides 2 cm", "waist", "take_in")
        assertEquals(Side.none, l.side)
        assertEquals("both sides", l.remark)
    }

    @Test fun theWordsStayAsTheTailorWroteThem() =
        assertEquals("Left and Right", read("Take in waist 2 cm, Left and Right", "waist", "take_in").remark)

    @Test fun noSideWordNoRemark() = assertNull(read("take in the waist 2 cm", "waist", "take_in").remark)

    @Test fun aPartWithASideGetsNoRemark() {
        val l = read("shorten left leg 2 cm", "leg_hem", "shorten")
        assertEquals(Side.left, l.side)
        assertNull(l.remark)
    }
}
