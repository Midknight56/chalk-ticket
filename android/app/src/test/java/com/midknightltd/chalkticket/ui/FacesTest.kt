package com.midknightltd.chalkticket.ui

import androidx.compose.ui.text.font.FontFamily
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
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

    @Test fun theActivityLoadsTheFacesBeforeItDraws() {
        val src = listOf(File("src/main/java/com/midknightltd/chalkticket/MainActivity.kt"), File("app/src/main/java/com/midknightltd/chalkticket/MainActivity.kt"))
            .first { it.exists() }.readText()
        val load = src.indexOf("Faces.load(")
        assertTrue(load >= 0, "MainActivity never calls Faces.load")
        assertTrue(load < src.indexOf("setContent {"), "Faces.load must run before setContent")
    }
}
