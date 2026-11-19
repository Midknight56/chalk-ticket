package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// R-26 (spec C 16.A17): a quote after an emoji, with combining accents, gets the same UTF-16 offsets as on web and
// iPhone, and the highlighted words are the quote. Fixture: shared/fixtures/offsets.json (web offsets.test.ts).
class OffsetsTest {
    private val fx = TestShared.fixture("offsets.json")
    private var idCounter = 0

    @BeforeTest fun setUp() { TestShared.install(); idCounter = 0 }

    @Test fun fixtureCases() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val note = Chunk.normalizeNote(c.getValue("note").jsonPrimitive.content)
            val clauses = Chunk.splitClauses(note).mapIndexed { i, k -> Clause(id = "c$i", start = k.start, end = k.end) }
            val answer = c.getValue("answer").jsonArray.map { raw ->
                val o = raw.jsonObject
                WireLine(
                    part = o.getValue("part").jsonPrimitive.content, op = o.getValue("op").jsonPrimitive.content,
                    side = o.getValue("side").jsonPrimitive.content, amount = o["amount"]?.jsonPrimitive?.double,
                    unit = o.getValue("unit").jsonPrimitive.content, basis = o.getValue("basis").jsonPrimitive.content,
                    quote = o.getValue("quote").jsonPrimitive.content,
                )
            }
            val r = Check.checkRead(CheckInput(answer, CheckChunk(text = note, start = 0), note, clauses,
                Garment.fromString(c.getValue("garment").jsonPrimitive.content), LineOrigin.device, { (++idCounter).toString().padStart(26, '0') }))
            val wantDropped = c.getValue("dropped").jsonPrimitive.int
            if (r.dropped.size != wantDropped) fails += "$name: dropped got ${r.dropped.size} want $wantDropped"
            val want = c.getValue("expect").jsonArray.map { e ->
                val o = e.jsonObject
                Triple(o.getValue("quote").jsonPrimitive.content, o.getValue("quoteStart").jsonPrimitive.int, o.getValue("quoteEnd").jsonPrimitive.int)
            }
            val got = r.lines.map { Triple(it.quote, it.quoteStart, it.quoteEnd) }
            if (got != want) fails += "$name: lines got $got want $want"
            for (l in r.lines) if (note.substring(l.quoteStart, l.quoteEnd) != l.quote) fails += "$name: the offsets do not hold the quote"
        }
        assertEquals(emptyList(), fails)
    }
}
