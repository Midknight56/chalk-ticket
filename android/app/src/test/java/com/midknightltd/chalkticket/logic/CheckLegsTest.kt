package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// A left or right line takes its own part of the note. Fixture: shared/fixtures/check_legs.json, as web.
class CheckLegsTest {
    private val fx = TestShared.fixture("check_legs.json")
    private var idCounter = 0

    @BeforeTest
    fun setUp() {
        TestShared.install()
        idCounter = 0
    }

    private fun newId(): String = (++idCounter).toString().padStart(26, '0')

    @Test
    fun fixtureCases() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val note = Chunk.normalizeNote(c.getValue("note").jsonPrimitive.content)
            val spans = Chunk.splitClauses(note)
            val clauses = spans.mapIndexed { i, k -> Clause(id = "c$i", start = k.start, end = k.end) }
            val answer = c.getValue("answer").jsonArray.map { raw ->
                val o = raw.jsonObject
                fun word(key: String) = o.getValue(key).jsonPrimitive.content
                WireLine(word("part"), word("op"), word("side"), o["amount"]?.jsonPrimitive?.double, word("unit"), word("basis"), word("quote"))
            }
            val r = Check.checkRead(
                CheckInput(answer = answer, chunk = CheckChunk(text = note, start = 0), note = note, clauses = clauses,
                    garment = Garment.trousers, origin = LineOrigin.device, newId = ::newId),
            )
            val expected = c.getValue("expect").jsonArray.map { it.jsonObject }
            if (r.dropped.size != c.getValue("dropped").jsonPrimitive.int) fails += "$name: dropped ${r.dropped}"
            if (r.lines.size != expected.size) {
                fails += "$name: ${r.lines.size} lines, quotes ${r.lines.map { it.quote }}"
                continue
            }
            val pins = pinsFor(
                PinInput(
                    fitting = Fitting(id = "f1", seq = 1, status = FittingStatus.draft, noteText = note, lines = r.lines),
                    clauses = spans.mapIndexed { i, k -> ClauseReview("c$i", k.start, k.end, ClauseDecision.pending) },
                    ticket = PinTicket(Garment.trousers), shopUnit = LengthUnit.CM,
                ),
            )
            expected.forEachIndexed { i, e ->
                val l = r.lines[i]
                if (note.substring(l.quoteStart, l.quoteEnd) != l.quote) fails += "$name line $i: quote is not the note's words"
                for ((k, v) in e) {
                    val got: Any? = when (k) {
                        "part" -> l.part.name
                        "op" -> l.op.name
                        "side" -> l.side.name
                        "quote" -> l.quote
                        "amount" -> l.amount
                        "asked" -> pins.lines[l.id].orEmpty().any { it.rule == "R21" }
                        else -> error("unknown key $k")
                    }
                    val want: Any? = when {
                        v is JsonNull -> null
                        k == "amount" -> v.jsonPrimitive.double
                        k == "asked" -> v.jsonPrimitive.boolean
                        else -> v.jsonPrimitive.content
                    }
                    if (got != want) fails += "$name line $i $k got '$got' want '$want'"
                }
            }
        }
        assertEquals(emptyList(), fails)
    }
}
