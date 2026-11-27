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
import kotlinx.serialization.json.long

// T-04 to T-06 (spec 6d) with 16.A1 steps 4 to 7. Fixture: shared/fixtures/check.json.
class CheckTest {
    private val fx = TestShared.fixture("check.json")
    private val symbolSpaces = TestShared.fixture("check-symbol-spaces.json")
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
        for (c in TestShared.cases(fx, "cases") + TestShared.cases(symbolSpaces, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val note = Chunk.normalizeNote(c.getValue("note").jsonPrimitive.content)
            val garment = Garment.fromString(c.getValue("garment").jsonPrimitive.content)
            val clauses = Chunk.splitClauses(note).mapIndexed { i, k ->
                Clause(id = "c$i", start = k.start, end = k.end)
            }
            val answer = c.getValue("answer").jsonArray.map { raw ->
                val o = raw.jsonObject
                WireLine(
                    part = o.getValue("part").jsonPrimitive.content,
                    op = o.getValue("op").jsonPrimitive.content,
                    side = o.getValue("side").jsonPrimitive.content,
                    amount = o["amount"]?.jsonPrimitive?.double,
                    unit = o.getValue("unit").jsonPrimitive.content,
                    basis = o.getValue("basis").jsonPrimitive.content,
                    quote = o.getValue("quote").jsonPrimitive.content,
                )
            }
            val r = Check.checkRead(
                CheckInput(
                    answer = answer,
                    chunk = CheckChunk(text = note, start = 0),
                    note = note,
                    clauses = clauses,
                    garment = garment,
                    origin = LineOrigin.device,
                    newId = ::newId,
                )
            )
            val wantDropped = c.getValue("dropped").jsonPrimitive.int
            if (r.dropped.size != wantDropped) {
                fails += "$name: dropped got ${r.dropped.size} want $wantDropped"
            }
            val wantExpect = c.getValue("expect").jsonArray
            if (r.lines.size != wantExpect.size) {
                fails += "$name: lines got ${r.lines.size} want ${wantExpect.size}"
            } else {
                wantExpect.forEachIndexed { i, expElement ->
                    val exp = expElement.jsonObject
                    val line = r.lines[i]
                    if (line.status != LineStatus.proposed) fails += "$name: status got ${line.status} want proposed"
                    if (line.origin != LineOrigin.device) fails += "$name: origin got ${line.origin} want device"
                    for ((k, v) in exp) {
                        when (k) {
                            "places" -> {
                                val gotPlaces = r.places[line.id]
                                if (gotPlaces != v.jsonPrimitive.int) fails += "$name line $i places got $gotPlaces want ${v.jsonPrimitive.int}"
                            }
                            "sourceClauseIds" -> {
                                val gotSize = line.sourceClauseIds?.size ?: 0
                                if (gotSize != v.jsonPrimitive.int) fails += "$name line $i sourceClauseIds count got $gotSize want ${v.jsonPrimitive.int}"
                            }
                            "quote" -> if (line.quote != v.jsonPrimitive.content) fails += "$name line $i quote got '${line.quote}' want '${v.jsonPrimitive.content}'"
                            "quoteStart" -> if (line.quoteStart != v.jsonPrimitive.int) fails += "$name line $i quoteStart got ${line.quoteStart} want ${v.jsonPrimitive.int}"
                            "quoteEnd" -> if (line.quoteEnd != v.jsonPrimitive.int) fails += "$name line $i quoteEnd got ${line.quoteEnd} want ${v.jsonPrimitive.int}"
                            "nm" -> if (v is JsonNull) { if (line.nm != null) fails += "$name line $i nm got ${line.nm} want null" } else if (line.nm != v.jsonPrimitive.long) fails += "$name line $i nm got ${line.nm} want ${v.jsonPrimitive.long}"
                            "unit" -> {
                                val unitStr = if (line.unit == LineUnit.`in`) "in" else line.unit.name
                                if (unitStr != v.jsonPrimitive.content) fails += "$name line $i unit got '$unitStr' want '${v.jsonPrimitive.content}'"
                            }
                            "part" -> if (line.part.name != v.jsonPrimitive.content) fails += "$name line $i part got '${line.part.name}' want '${v.jsonPrimitive.content}'"
                            "op" -> if (line.op.name != v.jsonPrimitive.content) fails += "$name line $i op got '${line.op.name}' want '${v.jsonPrimitive.content}'"
                            "side" -> if (line.side.name != v.jsonPrimitive.content) fails += "$name line $i side got '${line.side.name}' want '${v.jsonPrimitive.content}'"
                            "basis" -> if (line.basis.name != v.jsonPrimitive.content) fails += "$name line $i basis got '${line.basis.name}' want '${v.jsonPrimitive.content}'"
                            "inputText" -> if (v is JsonNull) { if (line.inputText != null) fails += "$name line $i inputText got '${line.inputText}' want null" } else if (line.inputText != v.jsonPrimitive.content) fails += "$name line $i inputText got '${line.inputText}' want '${v.jsonPrimitive.content}'"
                            "amount" -> if (v is JsonNull) { if (line.amount != null) fails += "$name line $i amount got ${line.amount} want null" } else if (kotlin.math.abs((line.amount ?: 0.0) - v.jsonPrimitive.double) > 1e-9) fails += "$name line $i amount got ${line.amount} want ${v.jsonPrimitive.double}"
                            "valueConfirmed" -> if (v is JsonNull) { if (line.valueConfirmed != null) fails += "$name line $i valueConfirmed got ${line.valueConfirmed} want null" } else if (line.valueConfirmed != v.jsonPrimitive.boolean) fails += "$name line $i valueConfirmed got ${line.valueConfirmed} want ${v.jsonPrimitive.boolean}"
                        }
                    }
                }
            }
        }
        assertEquals(emptyList(), fails)
    }

    @Test
    fun theStoredQuoteIsTheNoteTextBetweenTheOffsets() {
        val note = "Shorten LEFT leg 1.5 cm"
        val r = Check.checkRead(
            CheckInput(
                answer = listOf(
                    WireLine(part = "leg_hem", op = "shorten", side = "left", amount = 1.5, unit = "cm", basis = "unstated", quote = "shorten left leg 1.5 cm.")
                ),
                chunk = CheckChunk(text = note, start = 0),
                note = note,
                clauses = listOf(Clause(id = "c0", start = 0, end = note.length)),
                garment = Garment.trousers,
                origin = LineOrigin.cloud,
                newId = ::newId,
            )
        )
        val l = r.lines[0]
        assertEquals(l.quote, note.substring(l.quoteStart, l.quoteEnd))
        assertEquals("Shorten LEFT leg 1.5 cm", l.quote)
        assertEquals(listOf("c0"), l.sourceClauseIds)
    }

    @Test
    fun offsetsCountFromTheChunkStartInTheNote() {
        val note = "Waist 2 cm. Hem 1 cm"
        val r = Check.checkRead(
            CheckInput(
                answer = listOf(
                    WireLine(part = "hem", op = "shorten", side = "none", amount = 1.0, unit = "cm", basis = "unstated", quote = "Hem 1 cm")
                ),
                chunk = CheckChunk(text = note.substring(12), start = 12),
                note = note,
                clauses = listOf(Clause(id = "c0", start = 0, end = 11), Clause(id = "c1", start = 12, end = 20)),
                garment = Garment.skirt,
                origin = LineOrigin.device,
                newId = ::newId,
            )
        )
        assertEquals(listOf(12, 20), listOf(r.lines[0].quoteStart, r.lines[0].quoteEnd))
        assertEquals(listOf("c1"), r.lines[0].sourceClauseIds)
    }

    @Test
    fun anEmptyQuoteIsDropped() {
        val r = Check.checkRead(
            CheckInput(
                answer = listOf(
                    WireLine(part = "hem", op = "shorten", side = "none", unit = "none", basis = "unstated", quote = " .,")
                ),
                chunk = CheckChunk(text = "hem", start = 0),
                note = "hem",
                clauses = emptyList(),
                garment = Garment.skirt,
                origin = LineOrigin.device,
                newId = ::newId,
            )
        )
        assertEquals(emptyList(), r.lines)
        assertEquals("bad_shape", r.dropped[0].reason)
    }

    @Test
    fun anInexactFractionAsksForUseThisValue() {
        val note = "take in waist 1/3 cm"
        val r = Check.checkRead(
            CheckInput(
                answer = listOf(
                    WireLine(part = "waist", op = "take_in", side = "none", amount = 0.333, unit = "cm", basis = "unstated", quote = note)
                ),
                chunk = CheckChunk(text = note, start = 0),
                note = note,
                clauses = emptyList(),
                garment = Garment.trousers,
                origin = LineOrigin.device,
                newId = ::newId,
            )
        )
        assertEquals(3333333L, r.lines[0].nm)
        assertEquals(false, r.lines[0].valueConfirmed)
    }
}
