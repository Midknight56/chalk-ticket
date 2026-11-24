package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.chalkticket.data.approveBlocker
import com.midknightltd.chalkticket.data.forkOf
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.Basis
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Spec C 16.A9, as web (web/tests/unit/fork.test.tsx): the fork check, the red band, S20 and the version fork on S10. */
@RunWith(RobolectricTestRunner::class)
class ForkTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun world() = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }

    private fun fitting(w: DebugWorld, id: String, cm: Long): String {
        val note = "Shorten left leg $cm cm."
        val f = w.core.newFitting(id, note, "device")!!
        val line = Seed.line(w.core, note, "Shorten left leg $cm cm", Part.leg_hem, Op.shorten, Side.left, cm, clauses = f.review!!.clauses.map { it.id })
        w.core.upsertLine(id, f.id, line.copy(basis = Basis.total))
        w.core.confirmLines(id, f.id)
        return f.id
    }

    private data class Forked(val id: String, val f1: String, val mine: String, val other: String)

    /** Fitting 1 on both devices, then fitting 2 on each device offline: two fittings on one parent. */
    private fun forked(w: DebugWorld): Forked {
        val id = Seed.ticket(w.core)
        val f1 = fitting(w, id, 2)
        val mine = fitting(w, id, 3)
        val m = w.core.workspace.value.fittingsOf(id).first { it.id == mine }
        val other = m.copy(
            id = "${mine.dropLast(4)}ZZZZ", noteText = "Shorten left leg 4 cm.", createdOn = "web",
            lines = m.lines.map { it.copy(id = "${it.id.dropLast(4)}YYYY", amount = 4.0, inputText = "4", nm = 40_000_000) },
        )
        w.core.saveRaw({ ws -> ws.copy(fittings = ws.fittings + (id to (ws.fittingsOf(id) + other)), tickets = ws.tickets + (id to ws.tickets.getValue(id).copy(fittingCount = 3))) })
        return Forked(id, f1, mine, other.id)
    }

    @Test fun aNewFittingIsBasedOnTheNewestConfirmedOneAndOldFittingsWithNoLinkAreOneChain() {
        val w = world()
        val id = Seed.ticket(w.core)
        val f1 = fitting(w, id, 2)
        val f2 = fitting(w, id, 3)
        val all = w.core.workspace.value.fittingsOf(id)
        assertNull(all.first { it.id == f1 }.basedOn)
        assertEquals(f1, all.first { it.id == f2 }.basedOn)
        val old = all.first { it.id == f2 }.copy(id = "${f2.dropLast(4)}QQQQ", seq = 3, basedOn = null)
        w.core.saveRaw({ ws -> ws.copy(fittings = ws.fittings + (id to (ws.fittingsOf(id) + old))) })
        assertFalse(w.core.forkOf(id).forked)
    }

    @Test fun aForkShowsTheRedBandAndBlocksApprove() {
        val w = world()
        val k = forked(w)
        assertTrue(w.core.forkOf(k.id).forked)
        rule.setContent { ChalkApp(w.core, Route.Ticket(k.id)) }
        rule.waitForIdle()
        rule.onNodeWithText(S("s4.fork")).assertExists()
        rule.onNodeWithText(S("s4.approve")).assertIsNotEnabled()
        assertEquals(S("s4.fork"), w.core.approveBlocker(k.id, emptyMap()))
    }

    @Test fun s20ListsEachBranchWithItsNoteAndDevice() {
        val w = world()
        val k = forked(w)
        rule.setContent { ChalkApp(w.core, Route.Ticket(k.id)) }
        rule.waitForIdle()
        val before = w.core.workspace.value.fittingsOf(k.id).size
        rule.onNodeWithTag("btn:s4:choose").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("screen:S20").assertExists()
        rule.onNodeWithText(S("s20.branch", "n" to 1)).assertExists()
        rule.onNodeWithText(S("s20.branch", "n" to 2)).assertExists()
        rule.onNodeWithText("Shorten left leg 4 cm.").assertExists()
        assertEquals("Web", S("platform.web"))
        rule.onNodeWithText("Web").assertExists()
        assertEquals(before, w.core.workspace.value.fittingsOf(k.id).size)
    }

    @Test fun useThisOneMergesTheOtherBranchAndOnceConfirmedTheForkIsGone() {
        val w = world()
        val k = forked(w)
        rule.setContent { ChalkApp(w.core, Route.Choose(k.id)) }
        rule.waitForIdle()
        val at = w.core.forkOf(k.id).heads.indexOf(k.other)
        rule.onNodeWithTag("btn:s20:use:${at + 1}").performScrollTo().performClick()
        rule.waitForIdle()
        val merged = w.core.workspace.value.fittingsOf(k.id).single { !it.confirmed }
        assertEquals(k.other, merged.basedOn)
        assertEquals(listOf(k.mine), merged.mergedFrom)
        assertEquals(listOf(LineStatus.proposed to 40_000_000L), merged.lines.map { it.status to it.nm })
        rule.onNodeWithTag("screen:S6").assertExists()
        w.core.confirmLines(k.id, merged.id)
        assertFalse(w.core.forkOf(k.id).forked)
        assertTrue(w.core.workspace.value.fittingsOf(k.id).any { it.id == k.mine })
    }

    @Test fun reviewBothCopiesTheLinesOfBothBranchesEachUnderItsBranch() {
        val w = world()
        val k = forked(w)
        rule.setContent { ChalkApp(w.core, Route.Choose(k.id)) }
        rule.waitForIdle()
        rule.onNodeWithText(S("s20.reviewBoth")).performClick()
        rule.waitForIdle()
        val merged = w.core.workspace.value.fittingsOf(k.id).single { !it.confirmed }
        assertEquals(listOf(30_000_000L, 40_000_000L), merged.lines.mapNotNull { it.nm }.sorted())
        assertTrue(merged.lines.all { it.status == LineStatus.proposed })
        assertEquals(1, merged.mergedFrom?.size)
        val n1 = merged.noteText.indexOf(S("s20.branch", "n" to 1))
        val n2 = merged.noteText.indexOf(S("s20.branch", "n" to 2))
        assertTrue(n1 >= 0 && n2 > n1)
        for (l in merged.lines) assertEquals(l.quote, merged.noteText.substring(l.quoteStart, l.quoteEnd))
    }

    @Test fun twoVersionsOnOneParentBlockPrintingAndStartWorkOnS10() {
        val w = world()
        val (id, vid) = Seed.approved(w.core)
        val v = w.core.workspace.value.versionsOf(id).single()
        // The other device approved the same fitting offline: a second first version.
        w.core.saveRaw({ ws -> ws.copy(versions = ws.versions + (id to (ws.versionsOf(id) + v.copy(id = "${v.id.dropLast(4)}WWWW")))) })
        rule.setContent { ChalkApp(w.core, Route.JobTicket(id, vid)) }
        rule.waitForIdle()
        rule.onNodeWithText(S("s4.fork")).assertExists()
        rule.onNodeWithText(S("common.print")).assertIsNotEnabled()
        assertEquals(0, rule.onAllNodesWithText(S("s10.startWork")).fetchSemanticsNodes().size)
    }
}
