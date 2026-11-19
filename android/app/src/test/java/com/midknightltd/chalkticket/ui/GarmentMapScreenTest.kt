package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.data.pinResult
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.chalkticket.logic.TestShared
import kotlin.test.assertTrue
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

    /** Trousers with a "both" line in the current state and an open draft line on a must part with no side (red pin). */
    @Test fun trousersBothLineAndARedPinPicture() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        val id = Seed.ticket(w.core, garment = "trousers")
        val n1 = "Shorten both legs 2 cm."
        val f1 = w.core.newFitting(id, n1, "device")!!
        w.core.upsertLine(id, f1.id, Seed.line(w.core, n1, "Shorten both legs 2 cm", Part.leg_hem, Op.shorten, Side.both, 2))
        w.core.confirmLines(id, f1.id)
        val n2 = "Take in knee 1 cm."
        val f2 = w.core.newFitting(id, n2, "device")!!
        val knee = Seed.line(w.core, n2, "Take in knee 1 cm", Part.knee, Op.take_in, Side.none, 1, LineOrigin.device)
        w.core.upsertLine(id, f2.id, knee)
        val f2s = w.core.workspace.value.fittings[id]!!.first { it.id == f2.id }
        assertTrue((w.core.pinResult(id, f2s)?.lines?.get(knee.id) ?: emptyList()).any { it.colour == "red" }, "the knee line has no red pin")
        rule.setContent { ChalkApp(w.core, Route.Ticket(id)) }
        rule.waitForIdle()
        CaptureKit.save(rule, "T20/S4-trousers-both-redpin")
    }
}
