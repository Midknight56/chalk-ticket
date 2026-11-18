package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.midknightltd.chalkticket.logic.Shared
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Scope
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/**
 * Spec R27 (line 3274) and 16.A2 "Taper" (line 3293), as web (web/tests/unit/taper.test.tsx): a taper line needs
 * `extent` and `measurementScope`. The pin chips say "Whole part", "From knee", "Other"; S7 sets both ("Taper from",
 * "Measured as"); an edit keeps them. Golden g07 and g34.
 */
@RunWith(RobolectricTestRunner::class)
class TaperTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun goldenNote(g: String) =
        Shared.json("fixtures/golden/$g.json").getValue("fittings").jsonArray[0].jsonObject.getValue("note").jsonPrimitive.content

    /** A trousers ticket with one taper line read from the golden note. Returns world, ticket, fitting and line ids. */
    private fun taper(g: String, side: Side, edit: (Line) -> Line = { it }): List<Any> {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        val id = Seed.ticket(w.core)
        val note = goldenNote(g)
        val f = w.core.newFitting(id, note, "device")!!
        val stored = f.noteText
        val quote = stored.trim().trimEnd('.')
        val clauses = f.review!!.clauses.map { it.id }
        val l = edit(Seed.line(w.core, stored, quote, Part.leg_hem, Op.taper, side, 1, LineOrigin.device, clauses))
        w.core.upsertLine(id, f.id, l)
        return listOf(w, id, f.id, l.id)
    }

    private fun lineOf(w: DebugWorld, id: String, fid: String) = w.core.workspace.value.fittings[id]!!.first { it.id == fid }.lines.single()
    private fun tap(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }

    @Test fun g07ThePinAsksAndFromKneeThenEachSideAnswerIt() {
        val (w, id, fid) = taper("g07", Side.both).let { Triple(it[0] as DebugWorld, it[1] as String, it[2] as String) }
        rule.setContent { ChalkApp(w.core, Route.Review(id, fid)) }
        rule.waitForIdle()
        rule.onNodeWithText(S("pin.R27")).assertExists()
        rule.onNodeWithText(S("extent.knee")).assertExists()
        rule.onNodeWithText(S("extent.whole")).assertExists()
        rule.onNodeWithText(S("extent.other")).assertExists()
        tap("chip:R27:extent:knee")
        tap("chip:R27:scope:each_side")
        assertEquals("knee", lineOf(w, id, fid).extent)
        assertEquals(Scope.each_side, lineOf(w, id, fid).measurementScope)
        assertEquals(0, rule.onAllNodesWithTag("chip:R27:scope:total").fetchSemanticsNodes().size)
    }

    @Test fun g34S7SetsOtherTextAndTotal() {
        val (w, id, fid, lid) = taper("g34", Side.left).let { listOf(it[0], it[1], it[2], it[3]) }
        w as DebugWorld; id as String; fid as String; lid as String
        rule.setContent { ChalkApp(w.core, Route.LineEdit(id, fid, lid)) }
        rule.waitForIdle()
        tap("chip:extent:other")
        rule.onNodeWithTag("field:extent").performScrollTo().performTextInput("from mid thigh")
        tap("chip:scope:total_reduction")
        rule.onNodeWithTag("btn:${S("common.save")}").performClick(); rule.waitForIdle()
        assertEquals("from mid thigh", lineOf(w, id, fid).extent)
        assertEquals(Scope.total_reduction, lineOf(w, id, fid).measurementScope)
    }

    @Test fun anEditOfATaperLineKeepsItsExtentAndScope() {
        val (w, id, fid, lid) = taper("g07", Side.both) { it.copy(extent = "knee", measurementScope = Scope.each_side) }.let { listOf(it[0], it[1], it[2], it[3]) }
        w as DebugWorld; id as String; fid as String; lid as String
        rule.setContent { ChalkApp(w.core, Route.LineEdit(id, fid, lid)) }
        rule.waitForIdle()
        rule.onNodeWithTag("btn:${S("common.save")}").performClick(); rule.waitForIdle()
        assertEquals("knee", lineOf(w, id, fid).extent)
        assertEquals(Scope.each_side, lineOf(w, id, fid).measurementScope)
    }

    @Test fun s7ShowsTheTaperFieldsOnlyForATaperLine() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        val id = Seed.ticket(w.core)
        val fid = Seed.readFitting(w.core, id, confirm = false)
        val lid = w.core.workspace.value.fittings[id]!!.first { it.id == fid }.lines.first().id
        rule.setContent { ChalkApp(w.core, Route.LineEdit(id, fid, lid)) }
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithTag("chip:extent:knee").fetchSemanticsNodes().size)
    }
}
