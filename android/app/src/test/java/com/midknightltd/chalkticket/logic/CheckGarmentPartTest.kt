package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

// The Pixel walk: "Hem trousers 2 cm" got a blue pin "Trousers have no hem. Check this line." The model said the part is
// hem; trousers and jeans have leg_hem (spec 6k) and no plain hem, and the words of leg_hem include "hem". The tailor's
// word names the garment's own hem, so the line takes leg_hem. A skirt keeps hem; a leg hem on a skirt still pins (R18).
class CheckGarmentPartTest {
    private var idCounter = 0

    @BeforeTest fun setUp() {
        TestShared.install()
        idCounter = 0
    }

    private fun read(garment: Garment, note: String, part: String): Part {
        val text = Chunk.normalizeNote(note)
        val clauses = Chunk.splitClauses(text).mapIndexed { i, k -> Clause(id = "c$i", start = k.start, end = k.end) }
        val wire = WireLine(part = part, op = "shorten", side = "none", amount = 2.0, unit = "cm", basis = "unstated", quote = note)
        val r = Check.checkRead(
            CheckInput(
                answer = listOf(wire),
                chunk = CheckChunk(text = text, start = 0),
                note = text,
                clauses = clauses,
                garment = garment,
                origin = LineOrigin.cloud,
                newId = { (++idCounter).toString().padStart(26, '0') },
            )
        )
        assertEquals(1, r.lines.size, "the line is kept")
        return r.lines[0].part
    }

    @Test fun trousersTakeTheirOwnHem() = assertEquals(Part.leg_hem, read(Garment.trousers, "Hem trousers 2 cm", "hem"))

    @Test fun jeansTakeTheirOwnHem() = assertEquals(Part.leg_hem, read(Garment.jeans, "Hem jeans 2 cm", "hem"))

    @Test fun aSkirtKeepsItsHem() = assertEquals(Part.hem, read(Garment.skirt, "Hem skirt 2 cm", "hem"))

    @Test fun aLegHemOnASkirtIsLeftForPinR18() = assertEquals(Part.leg_hem, read(Garment.skirt, "Hem skirt 2 cm", "leg_hem"))

    @Test fun aJacketKeepsItsHem() = assertEquals(Part.hem, read(Garment.jacket, "Hem jacket 2 cm", "hem"))
}
