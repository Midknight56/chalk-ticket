package com.midknightltd.chalkticket.ui

import android.content.res.AssetManager
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Zilla Slab (headings, ticket numbers), Hanken Grotesk (body), IBM Plex Mono (amounts). The files are bundled from
 * shared/fonts; until they are there the phone's own serif, sans and mono faces stand in.
 */
object Faces {
    var heading: FontFamily = FontFamily.Serif
        private set
    var body: FontFamily = FontFamily.SansSerif
        private set
    var mono: FontFamily = FontFamily.Monospace
        private set

    @OptIn(ExperimentalTextApi::class)
    fun load(assets: AssetManager) {
        fun has(path: String) = runCatching { assets.open(path).close(); true }.getOrDefault(false)
        fun family(vararg faces: Pair<String, FontWeight>): FontFamily? {
            val found = faces.filter { has(it.first) }
            if (found.isEmpty()) return null
            return FontFamily(found.map { Font(it.first, assets, it.second) })
        }
        family("shared/fonts/ZillaSlab-SemiBold.ttf" to FontWeight.SemiBold, "shared/fonts/ZillaSlab-Bold.ttf" to FontWeight.Bold)
            ?.let { heading = it }
        // Hanken Grotesk is one variable font file; each weight in use is set on it.
        val hanken = "shared/fonts/HankenGrotesk-Variable.ttf"
        if (has(hanken)) body = FontFamily(listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold).map {
            Font(hanken, assets, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight)))
        })
        family("shared/fonts/IBMPlexMono-Medium.ttf" to FontWeight.Medium, "shared/fonts/IBMPlexMono-SemiBold.ttf" to FontWeight.SemiBold)
            ?.let { mono = it }
    }
}

object Type {
    val title get() = TextStyle(fontFamily = Faces.heading, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, lineHeight = 33.sp, color = Tokens.ink)
    val heading get() = TextStyle(fontFamily = Faces.heading, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 24.sp, color = Tokens.ink)
    val number get() = TextStyle(fontFamily = Faces.heading, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 27.sp, color = Tokens.ink)
    val body get() = TextStyle(fontFamily = Faces.body, fontSize = 17.sp, lineHeight = 24.sp, color = Tokens.ink)
    val bodyStrong get() = body.copy(fontWeight = FontWeight.SemiBold)
    val small get() = TextStyle(fontFamily = Faces.body, fontSize = 14.sp, lineHeight = 19.sp, color = Tokens.inkSoft)
    /** A button's words: Hanken Grotesk 600 at 17. */
    val label get() = TextStyle(fontFamily = Faces.body, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp, color = Tokens.ink)
    /** A chip's words: 600 at 14. */
    val chip get() = label.copy(fontSize = 14.sp, lineHeight = 17.sp)
    /** A tab's label: 600 at 13. */
    val tab get() = label.copy(fontSize = 13.sp, lineHeight = 15.sp)
    /**
     * A tab label: up to 1.3 times the phone's font size the three tabs share one row and a label grows to 1.1 times; above
     * that the tabs sit in rows of two and the labels grow in full.
     */
    fun tabFit(scale: Float): TextStyle = if (scale > 1.3f) tab else tab.let { it.copy(fontSize = it.fontSize * (minOf(scale, 1.1f) / scale)) }
    val amount get() = TextStyle(fontFamily = Faces.mono, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 30.sp, color = Tokens.ink)
    val monoSmall get() = TextStyle(fontFamily = Faces.mono, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp, color = Tokens.ink)
    val ticketNumber get() = number.copy(fontSize = 52.sp, lineHeight = 56.sp)
    val idTiny get() = monoSmall.copy(fontSize = 10.sp)
    val amountBody get() = amount.copy(fontSize = body.fontSize)
    val monoBody get() = monoSmall.copy(fontSize = body.fontSize)
    /** The icon size: 22 sp, and 17.6 sp (80%) inside a chip. */
    val iconSize get() = 22.sp
    val iconSizeChip get() = 17.6.sp
}
