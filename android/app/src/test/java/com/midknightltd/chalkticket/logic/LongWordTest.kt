package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// R-40 (spec C 16.A17, and the S5 row "long unbroken token"): a 280+ character word with no spaces. The loop advances,
// keeps every character, never cuts an emoji in half, and marks the pieces it had to cut for manual review. Same
// cases as web longWord.test.ts.
class LongWordTest {
    @BeforeTest fun setUp() = TestShared.install()

    private fun join(note: String, s: List<Span>) = s.joinToString("") { note.substring(it.start, it.end) }

    @Test fun advancesKeepsAllTextAndEveryPieceIsAtMost280() {
        val note = Chunk.normalizeNote("a".repeat(700))
        val s = Chunk.splitSentences(note)
        assertEquals(note, join(note, s))
        assertEquals(3, s.size)
        s.forEach { assertTrue(it.end - it.start <= 280) }
        assertEquals(note, join(note, Chunk.smallChunks(note)))
    }

    @Test fun neverCutsAnEmojiInHalf() {
        val note = Chunk.normalizeNote("a".repeat(279) + "\uD83E\uDDF5" + "b".repeat(300))
        for (p in Chunk.splitSentences(note)) {
            assertFalse(note[p.start].isLowSurrogate(), "piece starts inside a character at ${p.start}")
            assertFalse(note[p.end - 1].isHighSurrogate(), "piece ends inside a character at ${p.end}")
        }
        assertEquals(note, join(note, Chunk.splitSentences(note)))
    }

    @Test fun forcedCutsAreMarkedForManualReviewAndNormalCutsAreNot() {
        assertTrue(Chunk.splitSentences(Chunk.normalizeNote("a".repeat(600))).all { it.manualReview })
        val spaced = Chunk.splitSentences(Chunk.normalizeNote((0 until 80).joinToString(" ") { "w$it" }))
        assertTrue(spaced.size > 1)
        assertFalse(spaced.any { it.manualReview })
    }
}
