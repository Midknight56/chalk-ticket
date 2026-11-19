package com.midknightltd.chalkticket.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.midknightltd.hybridkit.a11y.Contrast
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/**
 * WCAG 2.2 1.4.3 on Android: every text and background pair the screens really draw (palette "tape" from
 * shared/rules/tokens.json, through Tokens.kt) is 4.5 to 1 or more, and a failing pair is named. The ratio and the
 * mixing are the kit's (hybridkit.a11y.Contrast). Each pair names where it is drawn; a pair no screen draws is not here
 * (inkSoft on tapePressed: the pressed TapeButton writes in ink, 8.71).
 */
@RunWith(RobolectricTestRunner::class)
class ThemeContrastTest {
    private fun pair(name: String, text: Color, background: Color) = Contrast.Pair(name, text.toArgb(), background.toArgb())

    /** A wash of [top] at its own alpha over an opaque [bottom], as Compose draws it. */
    private fun washed(name: String, text: Color, top: Color, bottom: Color) =
        Contrast.Pair(name, text.toArgb(), Contrast.over(top.copy(alpha = 1f).toArgb(), bottom.toArgb(), top.alpha))

    private val pairs get() = listOf(
        pair("ink on paper (body text)", Tokens.ink, Tokens.paper),
        pair("ink on card (cards)", Tokens.ink, Tokens.card),
        pair("inkSoft on paper (Type.small, hints)", Tokens.inkSoft, Tokens.paper),
        pair("inkSoft on card (Type.small on cards, field labels)", Tokens.inkSoft, Tokens.card),
        pair("onTape on tape (TapeButton, selected chip, open pill)", Tokens.onTape, Tokens.tape),
        pair("ink on tapePressed (pressed TapeButton)", Tokens.ink, Tokens.tapePressed),
        washed("ink on the quote mark (NoteWithQuotes)", Tokens.ink, Tokens.tape.copy(alpha = 0.35f), Tokens.card),
        pair("pinRed on paper (errors, pin.R6)", Tokens.pinRed, Tokens.paper),
        pair("pinRed on card (cancelled pill, field errors)", Tokens.pinRed, Tokens.card),
        washed("pinRed on pinRedSoft over paper (red Band)", Tokens.pinRed, Tokens.pinRedSoft, Tokens.paper),
        washed("pinRed on pinRedSoft over card (boxed clause in the note)", Tokens.pinRed, Tokens.pinRedSoft, Tokens.card),
        pair("thread on threadSoft (cloud chip, blue Band, approved pill)", Tokens.thread, Tokens.threadSoft),
        pair("leaf on leafSoft (device chip, ready pill)", Tokens.leaf, Tokens.leafSoft),
        pair("leaf on paper (locked label)", Tokens.leaf, Tokens.paper),
    )

    @Test fun everyTextAndBackgroundPairIs45OrMoreAndAFailingPairIsNamed() {
        assertEquals(emptyList(), Contrast.faults(pairs))
    }
}
