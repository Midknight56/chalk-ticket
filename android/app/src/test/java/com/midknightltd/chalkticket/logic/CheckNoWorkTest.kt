package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// A pickup or phone request makes no line, but work that sits beside one stays. Two totals for one job leave the amount
// blank, but a count of something else after a comma does not.
class CheckNoWorkTest {
    private var idCounter = 0

    @BeforeTest fun setUp() {
        TestShared.install()
        idCounter = 0
    }

    private fun read(note: String, part: String, op: String, quote: String = note): List<Line> {
        val text = Chunk.normalizeNote(note)
        val clauses = Chunk.splitClauses(text).mapIndexed { i, k -> Clause(id = "c$i", start = k.start, end = k.end) }
        val wire = WireLine(part = part, op = op, side = "none", amount = null, unit = "cm", basis = "unstated", quote = quote)
        return Check.checkRead(
            CheckInput(
                answer = listOf(wire), chunk = CheckChunk(text = text, start = 0), note = text, clauses = clauses,
                garment = Garment.trousers, origin = LineOrigin.cloud, newId = { (++idCounter).toString().padStart(26, '0') },
            ),
        ).lines
    }

    @Test fun aRequestThatNamesNoWorkMakesNoLine() =
        assertEquals(0, read("Text [phone] when I can collect it", "other", "add").size)

    @Test fun workBesideARequestStays() {
        assertEquals(1, read("Waist in 2 cm, collect Friday", "waist", "take_in").size)
        assertEquals(1, read("Pick up the sleeves 2 cm", "sleeve_hem", "shorten").size)
        assertEquals(1, read("Phone pocket inside, left", "pocket", "add").size)
        assertEquals(1, read("Call it 2 cm shorter", "leg_hem", "shorten").size)
    }

    @Test fun twoTotalsLeaveTheAmountBlank() {
        assertNull(read("Let out the waist: 1.8 cm total / 4.2 cm total", "waist", "let_out", "Let out the waist: 1.8 cm total")[0].amount)
        assertNull(read("Let out waist 2 cm, 3 cm", "waist", "let_out", "Let out waist 2 cm")[0].amount)
    }

    @Test fun aCountAfterACommaKeepsTheAmount() {
        for (note in listOf("Let out waist 2 cm, 3 buttons loose", "Let out waist 2 cm; 1 zip broken")) {
            assertEquals(2.0, read(note, "waist", "let_out", "Let out waist 2 cm")[0].amount, note)
        }
    }
}
