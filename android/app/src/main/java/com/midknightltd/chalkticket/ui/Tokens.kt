package com.midknightltd.chalkticket.ui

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
    private val p: JsonObject by lazy {
        val file = Shared.json("rules/tokens.json")
        val ships = file.getValue("ships").jsonPrimitive.content
        file.getValue("palettes").jsonObject.getValue(ships).jsonObject
    }

    private fun c(key: String): Color = Color(("FF" + p.getValue(key).jsonPrimitive.content.removePrefix("#")).toLong(16))

    val paper by lazy { c("paper") }
    val card by lazy { c("card") }
    val ink by lazy { c("ink") }
    val inkSoft by lazy { c("inkSoft") }
    /** Ink at 32%, only for struck through text and empty marks, never for words a person must read. */
    val inkFaint by lazy { ink.copy(alpha = 0.32f) }
    val tape by lazy { c("main") }
    val tapePressed by lazy { c("mainPressed") }
    val onTape by lazy { c("onMain") }
    val pinRed by lazy { c("red") }
    /** The red at 8% on paper, the wash behind a boxed sentence and a red band. At 14% red text on it measured 4.17 (WCAG 1.4.3 asks 4.5); at 8% it is 4.58 on paper and 4.91 on card (ThemeContrastTest). */
    val pinRedSoft by lazy { pinRed.copy(alpha = 0.08f) }
    val thread by lazy { c("blue") }
    val threadSoft by lazy { c("blueBg") }
    val leaf by lazy { c("leaf") }
    val leafSoft by lazy { c("leafBg") }
    val line by lazy { c("line") }
    val chalk = Color(0xFFFFFFFF)

    // Spacing rules measured by the spacing test: 8 inside, 16 from the edge, 12 between, 48 to touch.
    val inner = 8.dp
    val edge = 16.dp
    val gap = 12.dp
    val touch = 48.dp
    val corner by lazy { (p["corner"]?.jsonPrimitive?.content?.toIntOrNull() ?: 10).coerceAtMost(28).dp }
    val outline = 2.dp

    // Every other size a screen uses. A redesign changes them here, never in a screen file.
    val none = 0.dp
    val hair = 1.dp
    val rule = 1.5.dp
    val tight = 4.dp
    val small = 6.dp
    val progress = 8.dp
    val holdBar = 56.dp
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
