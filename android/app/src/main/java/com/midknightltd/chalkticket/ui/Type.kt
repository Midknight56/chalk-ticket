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
    val title get() = TextStyle(fontFamily = Faces.heading, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp, color = Tokens.ink)
    val heading get() = TextStyle(fontFamily = Faces.heading, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp, color = Tokens.ink)
    val number get() = TextStyle(fontFamily = Faces.heading, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 34.sp, color = Tokens.ink)
    val body get() = TextStyle(fontFamily = Faces.body, fontSize = 16.sp, lineHeight = 22.sp, color = Tokens.ink)
    val bodyStrong get() = body.copy(fontWeight = FontWeight.SemiBold)
    val small get() = TextStyle(fontFamily = Faces.body, fontSize = 13.sp, lineHeight = 18.sp, color = Tokens.inkSoft)
    val label get() = TextStyle(fontFamily = Faces.body, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, color = Tokens.ink)
    val amount get() = TextStyle(fontFamily = Faces.mono, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 28.sp, color = Tokens.ink)
    val monoSmall get() = TextStyle(fontFamily = Faces.mono, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, color = Tokens.ink)
    val ticketNumber get() = number.copy(fontSize = 48.sp, lineHeight = 54.sp)
    val idTiny get() = monoSmall.copy(fontSize = 10.sp)
    val amountBody get() = amount.copy(fontSize = body.fontSize)
    val monoBody get() = monoSmall.copy(fontSize = body.fontSize)
}
