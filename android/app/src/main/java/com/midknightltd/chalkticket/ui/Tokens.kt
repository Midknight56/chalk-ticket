package com.midknightltd.chalkticket.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.midknightltd.chalkticket.logic.Shared
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The colours of the palette named by "ships" in shared/rules/tokens.json (Tape: the yellow tape measure on every
 * tailor's table). Web, Android and iPhone read the same file, so a palette swap is one value there. No grey anywhere.
 */
object Tokens {
    /** True when the phone is in dark mode: the colours then come from the palette named tapeDark. MainActivity writes it. */
    var dark by mutableStateOf(false)

    private val palettes: JsonObject by lazy { Shared.json("rules/tokens.json").getValue("palettes").jsonObject }
    private val light: JsonObject by lazy {
        val ships = Shared.json("rules/tokens.json").getValue("ships").jsonPrimitive.content
        palettes.getValue(ships).jsonObject
    }
    /** The dark palette; until a palette file has one, the light colours stand in. */
    private val night: JsonObject? by lazy { palettes["tapeDark"]?.jsonObject }
    private val parsed = HashMap<String, Color>()

    private fun c(key: String, fallback: String? = null): Color {
        val from = if (dark) night ?: light else light
        val raw = from[key]?.jsonPrimitive?.content ?: light[key]?.jsonPrimitive?.content
            ?: fallback?.let { light[it]?.jsonPrimitive?.content }
            ?: error("palette has no colour named $key")
        return parsed.getOrPut(raw) { Color(("FF" + raw.removePrefix("#")).toLong(16)) }
    }

    val paper get() = c("paper")
    val card get() = c("card")
    val ink get() = c("ink")
    val inkSoft get() = c("inkSoft")
    /** Ink at 32%, only for struck through text and empty marks, never for words a person must read. */
    val inkFaint get() = ink.copy(alpha = 0.32f)
    val tape get() = c("main")
    val tapePressed get() = c("mainPressed")
    val onTape get() = c("onMain")
    val pinRed get() = c("red")
    /** Words on the red CUT tag. */
    val onRed get() = c("onRed", "card")
    /** The red at 8% on paper, the wash behind a boxed sentence and a red band. At 14% red text on it measured 4.17 (WCAG 1.4.3 asks 4.5); at 8% it is 4.58 on paper and 4.91 on card (ThemeContrastTest). */
    val pinRedSoft get() = pinRed.copy(alpha = 0.08f)
    /** The unread sentence's tint (redesign of 24 Nov 2026). */
    val redBg: Color get() = if ((night ?: light)["redBg"] != null || light["redBg"] != null) c("redBg") else pinRedSoft
    val thread get() = c("blue")
    val threadSoft get() = c("blueBg")
    val leaf get() = c("leaf")
    val leafSoft get() = c("leafBg")
    val line get() = c("line")
    /** The edge of a card and the line between rows. */
    val lineSoft get() = c("lineSoft", "line")
    val chalk = Color(0xFFFFFFFF)

    // Spacing rules measured by the spacing test: 8 inside, 16 from the edge, 12 between, 48 to touch.
    val inner = 8.dp
    val edge = 16.dp
    val gap = 12.dp
    val touch = 48.dp
    /** Filled and outlined buttons are 52 tall (the board). */
    val bigButton = 52.dp
    val rowMin = 56.dp
    val iconBox = 24.dp
    val leadMax = 200.dp
    val corner by lazy { (light["corner"]?.jsonPrimitive?.content?.toIntOrNull() ?: 10).coerceAtMost(28).dp }
    val outline = 2.dp

    // Every other size a screen uses. A redesign changes them here, never in a screen file.
    val none = 0.dp
    val hair = 1.dp
    val rule = 1.5.dp
    val tight = 4.dp
    /** The dashes of a dashed edge (a draft pill, the stitched button): 5 on, 3 off. */
    val dashOn = 5.dp
    val dashOff = 3.dp
    val small = 6.dp
    val progress = 8.dp
    val holdBar = 56.dp
    /** Room above the keyboard under which a screen's footer goes to the end of the page (header about 160, footer up to 160, page 96). */
    val roomAboveKeyboard = 340.dp
    /** The same for a screen whose footer is tall (Approve: the hold bar over a second button, with the app's own fonts). */
    val roomAboveKeyboardTallFooter = 420.dp
    val holdStroke = 14.dp
    val garmentTile = 76.dp
    val garmentIcon = 32.dp
    val panelMax = 320.dp
    val mapSmall = 200.dp
    val mapBig = 320.dp
    val tourArt = 150.dp
    val tapeStrip = 20.dp
    val chalkLine = 10.dp
    val artCorner = 10.dp
    val artStroke = 2.5.dp
    val artStrokeBold = 3.dp
    val pinHead = 12.dp
    val pinDot = 7.dp
    /** The status pill's height and corner (design batch, as web's .pill). */
    val pill = 28.dp
    val badgePad = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 2.dp)
}
