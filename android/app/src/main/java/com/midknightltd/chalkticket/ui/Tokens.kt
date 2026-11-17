package com.midknightltd.chalkticket.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Palette "Tape": the yellow tape measure on every tailor's table. One light theme, no grey anywhere. */
object Tokens {
    val paper = Color(0xFFFBF7EC)
    val card = Color(0xFFFFFFFF)
    val ink = Color(0xFF1E1A16)
    val inkSoft = Color(0xB31E1A16) // ink at 70% on paper, for quiet text (never grey)
    val inkFaint = Color(0x521E1A16) // ink at 32%, for struck through and empty marks
    val tape = Color(0xFFF5C83B)
    val tapePressed = Color(0xFFE0B22E)
    val pinRed = Color(0xFFC8281E)
    val pinRedSoft = Color(0xFFFBE3E0)
    val thread = Color(0xFF1F4E9E)
    val threadSoft = Color(0xFFDCE8FB)
    val leaf = Color(0xFF1F6B3A)
    val leafSoft = Color(0xFFE2F3DF)
    val chalk = Color(0xFFFFFFFF)

    // Spacing rules measured by the spacing test: 8 inside, 16 from the edge, 12 between, 48 to touch.
    val inner = 8.dp
    val edge = 16.dp
    val gap = 12.dp
    val touch = 48.dp
    val corner = 10.dp
    val outline = 2.dp
}
