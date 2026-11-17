package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

// T-03 (spec 6c) and 16.A1 steps 1 and 2. Fixture: shared/fixtures/chunk.json.
class ChunkTest {
    private val fx = TestShared.fixture("chunk.json")

    @BeforeTest
    fun setUp() = TestShared.install()

    @Test
    fun fixtureCases() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val noteRaw = c.getValue("note").jsonPrimitive.content
            val note = Chunk.normalizeNote(noteRaw)
            val sentences = Chunk.splitSentences(note)
            val wantSentences = c.getValue("sentences").jsonPrimitive.int
            val wantSmallChunks = c.getValue("smallChunks").jsonPrimitive.int

            if (sentences.size != wantSentences) {
                fails += "$name: sentences got ${sentences.size} want $wantSentences"
            }
            val small = Chunk.smallChunks(note)
            if (small.size != wantSmallChunks) {
                fails += "$name: smallChunks got ${small.size} want $wantSmallChunks"
            }
            if (c.containsKey("clauses")) {
                val wantClauses = c.getValue("clauses").jsonArray.map { it.jsonPrimitive.content }
                val gotClauses = Chunk.splitClauses(note).map { note.substring(it.start, it.end) }
                if (gotClauses != wantClauses) {
                    fails += "$name: clauses got $gotClauses want $wantClauses"
                }
            }
            for (s in sentences) {
                if (note.substring(s.start, s.end) != s.text) {
                    fails += "$name: span text mismatch '${note.substring(s.start, s.end)}' != '${s.text}'"
                }
            }
        }
        assertEquals(emptyList(), fails)
    }

    @Test
    fun reads12ChunksAtATime() {
        val note = Chunk.normalizeNote((0 until 25).joinToString("\n") { "word$it" })
        val all = Chunk.smallChunks(note)
        assertEquals(12, all.take(12).size)
        assertEquals(1, all.size - 12)
    }

    @Test
    fun theWholeShapeIsOneChunk() {
        val note = Chunk.normalizeNote("Waist 2 cm. Hem 1 cm.")
        assertEquals(listOf(Span(note, 0, note.length)), Chunk.wholeChunk(note))
        assertEquals(emptyList(), Chunk.wholeChunk(""))
    }

    @Test
    fun normalizesToNfcAndLf() {
        assertEquals("Café\nx", Chunk.normalizeNote("Café\r\nx"))
    }

    @Test
    fun aDotBetweenDigitsNeverEndsASentence() {
        assertEquals(1, Chunk.splitSentences("Hem 1. 5 cm").size)
        assertEquals(1, Chunk.splitSentences("Hem 1.5 Cm").size)
    }
}
