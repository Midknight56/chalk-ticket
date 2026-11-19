package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.performTextInput
import com.midknightltd.chalkticket.debug.DebugWorld
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertTrue

/**
 * R-40 (spec 16.A1, 4169): a word over 280 characters with no space is cut by force to read it. "Manual review shown":
 * S5 says so under the note, and S6 says so above the lines. A note with no such word shows nothing.
 */
@RunWith(RobolectricTestRunner::class)
class ManualReviewShownTest : AndroidPathKit() {
    private val long = "Hem " + "x".repeat(300) + " 2 cm."

    @Test fun s5AndS6ShowManualReviewForAForcedCut() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { cur = it; Seed.shop(it.core) }
        val id = Seed.ticket(w.core)
        rule.setContent { ChalkApp(w.core, Route.Note(id)) }
        waitFor("S5") { has("screen:S5") }
        tag("field:note").performTextInput("Shorten left leg 2 cm.")
        rule.waitForIdle()
        assertTrue(!has("manual-review"), "a plain note shows nothing")
        tag("field:note").performTextInput(" $long")
        waitFor("S5 shows manual review") { has("manual-review") }
        assertTrue(hasText(S("s6.manualReview")))
    }

    @Test fun s6ShowsManualReviewForAForcedCut() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { cur = it; Seed.shop(it.core) }
        val id = Seed.ticket(w.core)
        val f = w.core.addByHand(id, "Shorten left leg 2 cm. $long")!!
        rule.setContent { ChalkApp(w.core, Route.Review(id, f.id)) }
        waitFor("S6 shows manual review") { has("screen:S6") && has("manual-review") }
        assertTrue(hasText(S("s6.manualReview")))
    }

    @Test fun s6ShowsNothingForAPlainNote() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { cur = it; Seed.shop(it.core) }
        val id = Seed.ticket(w.core)
        val f = w.core.addByHand(id, "Shorten left leg 2 cm. Take in waist 3 cm.")!!
        rule.setContent { ChalkApp(w.core, Route.Review(id, f.id)) }
        waitFor("S6") { has("screen:S6") }
        assertTrue(!has("manual-review"))
    }
}
