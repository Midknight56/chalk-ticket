package com.midknightltd.chalkticket.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.performTextInput
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.serialization.json.JsonObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertTrue

/** E-A2 on the PC: the shared bad journey (pathTest BadJourney) under Robolectric, plus process death simulated with a new Core. */
@RunWith(RobolectricTestRunner::class)
class AndroidPathBadTest : BadJourney() {
    override fun installShared() = TestShared.install()
    override fun fixture(name: String): JsonObject = TestShared.fixture(name)

    @Test fun processDeathInTheMiddleOfTheNoteKeepsTheText() {
        val w = world()
        Seed.shop(w.core)
        val id = Seed.ticket(w.core)
        var core: Core by mutableStateOf(w.core)
        var gen by mutableStateOf(0)
        rule.setContent { androidx.compose.runtime.key(gen) { ChalkApp(core, Route.Note(id)) } }
        rule.waitForIdle()
        tag("field:note").performTextInput("Take in waist 2 cm.")
        rule.mainClock.advanceTimeBy(1_000) // the draft saves 700 ms after the last key
        rule.waitForIdle()
        // The process dies: a new Core reads the same saved store, and the screen starts again with nothing remembered.
        core = Core(w.env)
        gen++
        rule.waitForIdle()
        assertTrue(hasText("Take in waist 2 cm."), "the note text is back: ${state()}")
    }
}
