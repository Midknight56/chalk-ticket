package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.assertIsNotEnabled
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.data.fitLines
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Spec 16.A15 S6 (line 4045): "This fitting has 40 lines. Continue in another fitting." A fitting never holds more than
 * 40 lines, no line is pushed out, and a read past the cap adds only what fits (its other clauses stay unread).
 */
@RunWith(RobolectricTestRunner::class)
class LineCapTest : AndroidPathKit() {
    private val note = "Take in waist 1 cm."

    private fun world() = DebugWorld(
        CoroutineScope(SupervisorJob() + Dispatchers.Main),
        FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
    ).also { cur = it; Seed.shop(it.core) }

    private fun lines(w: DebugWorld, n: Int): List<Line> =
        List(n) { Seed.line(w.core, note, "Take in waist 1 cm", Part.waist, Op.take_in, Side.none, 1, LineOrigin.manual) }

    private fun draft(w: DebugWorld, n: Int): Pair<String, String> {
        val id = Seed.ticket(w.core)
        val f = w.core.newFitting(id, note, "mixed")!!
        for (l in lines(w, n)) assertTrue(w.core.upsertLine(id, f.id, l))
        return id to f.id
    }

    @Test fun aReadPastTheCapAddsOnlyWhatFits() {
        val w = world()
        val have = lines(w, 38)
        val add = lines(w, 5)
        val fit = fitLines(have, add)
        assertEquals(40, fit.size)
        assertEquals(add.take(2).map { it.id }, fit.drop(38).map { it.id })
        assertEquals(have, fitLines(have + add.take(2), add.drop(2)).take(38), "nothing already there moves")
    }

    @Test fun aFortyFirstLineByHandIsRefusedAndNoneIsPushedOut() {
        val w = world()
        val (id, fid) = draft(w, 40)
        val before = w.core.workspace.value.fittings[id]!!.first { it.id == fid }.lines.map { it.id }
        assertFalse(w.core.upsertLine(id, fid, lines(w, 1).single()), "the 41st is refused")
        assertEquals(before, w.core.workspace.value.fittings[id]!!.first { it.id == fid }.lines.map { it.id })
    }

    @Test fun atFortyLinesS6SaysSoAndAddLineIsOff() {
        val w = world()
        val (id, fid) = draft(w, 40)
        rule.setContent { ChalkApp(w.core, Route.Review(id, fid)) }
        waitFor("the review") { has("S6") || has("screen:S6") }
        assertTrue(hasText(S("s6.cap")), "the cap sentence")
        rule.onAllNodes(androidx.compose.ui.test.hasTestTag("btn:${S("s6.addLine")}"), useUnmergedTree = true).fetchSemanticsNodes().forEachIndexed { i, _ ->
            rule.onAllNodes(androidx.compose.ui.test.hasTestTag("btn:${S("s6.addLine")}"), useUnmergedTree = true)[i].assertIsNotEnabled()
        }
    }
}
