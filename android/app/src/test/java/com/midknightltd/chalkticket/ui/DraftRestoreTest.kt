package com.midknightltd.chalkticket.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.performTextInput
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.Mask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Acceptance row R-20 (spec C: "Kill after S5 says saved; restart. Masked local draft restored exactly."). Through the
 * real S5 screen: the note holds the customer's name, a phone number, accents, a fraction, a line break and two spaces.
 * Once S5 shows "Saved", the process dies (a new Core over the same saved store, the screen started again with nothing
 * remembered). The field then holds the masked draft, every character the same, and no name or number.
 */
@RunWith(RobolectricTestRunner::class)
class DraftRestoreTest : AndroidPathKit() {
    private fun fieldText(): String =
        tag("field:note").fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()

    @Test fun afterS5SaysSavedAKilledAppBringsBackTheMaskedDraftExactly() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { cur = it }
        Seed.shop(w.core)
        val id = Seed.ticket(w.core, customer = "Ana Ruiz")
        var core: Core by mutableStateOf(w.core)
        var gen by mutableStateOf(0)
        rule.setContent { androidx.compose.runtime.key(gen) { ChalkApp(core, Route.Note(id)) } }
        rule.waitForIdle()

        val typed = "Ana Ruiz, call 902 555 0142.\nTake in waist ½ in  café hem, left sleeve 1.5 cm."
        tag("field:note").performTextInput(typed)
        rule.mainClock.advanceTimeBy(1_000) // the draft saves 700 ms after the last key
        rule.waitForIdle()
        waitFor("S5 says saved") { hasText(S("s5.saved")) }

        val masked = Mask.mask(typed, "Ana Ruiz")
        assertTrue(!masked.contains("Ana Ruiz") && !masked.contains("0142"), "the mask hides the name and the number: $masked")
        assertEquals(masked, w.core.workspace.value.drafts[id], "the saved draft is the masked note")

        // The process dies.
        core = Core(w.env)
        gen++
        rule.waitForIdle()
        assertEquals(masked, core.workspace.value.drafts[id], "the new process reads the same masked draft")
        assertEquals(masked, fieldText(), "S5 shows the masked draft, every character the same")
    }
}
