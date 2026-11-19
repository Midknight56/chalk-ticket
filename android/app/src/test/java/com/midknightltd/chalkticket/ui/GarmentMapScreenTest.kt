package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** T-20 on S4 (spec 6k): a part with no anchor on the drawing shows as a row under it; the map keeps its tag. */
@RunWith(RobolectricTestRunner::class)
class GarmentMapScreenTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun open(garment: String): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        val id = Seed.ticket(w.core, garment = garment)
        Seed.readFitting(w.core, id, confirm = true) // leg hem left, waist
        rule.setContent { ChalkApp(w.core, Route.Ticket(id)) }
        rule.waitForIdle()
        return w
    }

    @Test fun otherShowsEveryLineAsARowUnderTheDrawing() {
        open("other")
        rule.onNodeWithTag("map").assertExists()
        rule.onNodeWithTag("map:row:leg_hem", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("map:row:waist", useUnmergedTree = true).assertExists()
    }

    @Test fun trousersShowAnchoredPartsOnTheDrawingNotAsRows() {
        open("trousers")
        rule.onNodeWithTag("map:row:leg_hem", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("map:row:waist", useUnmergedTree = true).assertDoesNotExist()
    }
}
