package com.midknightltd.chalkticket.ui

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Zilla Slab, Inter and IBM Plex Mono ship in the APK (shared/fonts) and the app loads them before it draws. */
@RunWith(RobolectricTestRunner::class)
class FacesTest {
    @Test fun theBundledFacesLoadInPlaceOfThePhoneFaces() {
        Faces.load(ApplicationProvider.getApplicationContext<android.content.Context>().assets)
        assertNotEquals<FontFamily>(FontFamily.Serif, Faces.heading)
        assertNotEquals<FontFamily>(FontFamily.SansSerif, Faces.body)
        assertNotEquals<FontFamily>(FontFamily.Monospace, Faces.mono)
    }

    // The redesign's type: Zilla Slab 600 and 700 (titles, ticket numbers), Hanken Grotesk (body, was Inter), IBM Plex Mono
    // 500 and 600 (amounts). Each weight in use comes from its own bundled file.
    @Test fun theRedesignFacesLoadAtEachWeight() {
        Faces.load(ApplicationProvider.getApplicationContext<android.content.Context>().assets)
        fun files(family: FontFamily): Map<FontWeight, String> =
            (family as FontListFontFamily).fonts.associate { it.weight to Regex("""fonts/([\w.-]+\.ttf)""").find(it.toString())!!.groupValues[1] }
        assertEquals(mapOf(FontWeight.SemiBold to "ZillaSlab-SemiBold.ttf", FontWeight.Bold to "ZillaSlab-Bold.ttf"), files(Faces.heading))
        assertEquals(setOf("HankenGrotesk-Variable.ttf"), files(Faces.body).values.toSet())
        assertEquals(setOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold), files(Faces.body).keys)
        assertEquals(mapOf(FontWeight.Medium to "IBMPlexMono-Medium.ttf", FontWeight.SemiBold to "IBMPlexMono-SemiBold.ttf"), files(Faces.mono))
    }

    @Test fun theActivityLoadsTheFacesBeforeItDraws() {
        val src = listOf(File("src/main/java/com/midknightltd/chalkticket/MainActivity.kt"), File("app/src/main/java/com/midknightltd/chalkticket/MainActivity.kt"))
            .first { it.exists() }.readText()
        val load = src.indexOf("Faces.load(")
        assertTrue(load >= 0, "MainActivity never calls Faces.load")
        assertTrue(load < src.indexOf("setContent {"), "Faces.load must run before setContent")
    }
}
