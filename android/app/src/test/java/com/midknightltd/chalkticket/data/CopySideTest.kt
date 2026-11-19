package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.logic.TestShared
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals

/**
 * Acceptance row R-33 (spec C: "Translation swaps left and right while keeping all numbers. It cannot change the fixed
 * authoritative instruction. Mark explanation review failure."). The copy check reads each sentence's left and right in
 * the shared side words (shared/rules/strings.es.json and strings.fr.json, "sides"), so a copy that swaps them fails
 * even when every number and unit is kept. The English sheet is the instruction and is never changed by a copy.
 */
class CopySideTest {
    @Before fun setUp() = TestShared.install()

    private val en = listOf("Shorten left leg 2 cm.", "Take in right sleeve 1.5 cm.")

    @Test fun aSpanishCopyThatSwapsLeftAndRightFails() {
        assertEquals(CopyCheck.Ok, checkCopy(en, listOf("Acortar la pierna izquierda 2 cm.", "Estrechar la manga derecha 1,5 cm."), "es"))
        assertEquals(CopyCheck.Failed("side"), checkCopy(en, listOf("Acortar la pierna derecha 2 cm.", "Estrechar la manga izquierda 1,5 cm."), "es"))
        assertEquals(CopyCheck.Failed("side"), checkCopy(en, listOf("Acortar la pierna 2 cm.", "Estrechar la manga derecha 1,5 cm."), "es"), "a dropped side fails too")
    }

    @Test fun aFrenchCopyThatSwapsLeftAndRightFails() {
        assertEquals(CopyCheck.Ok, checkCopy(en, listOf("Raccourcir la jambe gauche 2 cm.", "Resserrer la manche droite 1,5 cm."), "fr"))
        assertEquals(CopyCheck.Failed("side"), checkCopy(en, listOf("Raccourcir la jambe droite 2 cm.", "Resserrer la manche gauche 1,5 cm."), "fr"))
    }

    @Test fun numbersAndUnitsAreStillCheckedFirst() {
        assertEquals(CopyCheck.Failed("numbers"), checkCopy(en, listOf("Acortar la pierna izquierda 3 cm.", "Estrechar la manga derecha 1,5 cm."), "es"))
    }
}
