package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.TestShared
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * As web (web/tests/unit/copy-words.test.ts): the Spanish and French customer copy table never shows an English word.
 * Every part, work and side has its own word, so CopyDict.rows never falls back to the English key.
 */
class CopyWordsTest {
    @BeforeTest fun setUp() = TestShared.install()

    private val english = Regex("\\b(both|by|of|the|left|right|cancel|shorten|lengthen|take in|let out)\\b", RegexOption.IGNORE_CASE)

    @Test fun everyPartWorkAndSideHasASpanishAndFrenchWordWithNoEnglishInIt() {
        for (lang in listOf("es", "fr")) {
            val d = CopyDict.of(lang)
            assertEquals(emptyList(), Part.entries.map { it.name }.filter { d.parts[it].isNullOrBlank() }, "$lang parts")
            assertEquals(emptyList(), Op.entries.map { it.name }.filter { d.ops[it].isNullOrBlank() }, "$lang work")
            assertEquals(emptyList(), listOf("left", "right", "both").filter { d.sides[it].isNullOrBlank() }, "$lang sides")
            val words = d.parts.values + d.ops.values + listOf("left", "right", "both").mapNotNull { d.sides[it] }
            assertEquals(emptyList(), words.filter { english.containsMatchIn(it) || it.contains('_') }, "$lang English words")
        }
    }
}
