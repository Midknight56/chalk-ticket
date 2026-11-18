package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.midknightltd.chalkticket.data.approveBlocker
import com.midknightltd.chalkticket.data.setState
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
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Spec C S4 build list, as web (web/tests/unit/s4-limits.test.tsx): Renumber (R17), the work changed sheet (16.A2),
 * the linked ticket at 20 fittings and 50 versions (16.A15 S4 and S9), and the incomplete cache block (16.A15 S4/S6).
 */
@RunWith(RobolectricTestRunner::class)
class S4LimitsTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun world() = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }

    private fun open(w: DebugWorld, id: String) {
        rule.setContent { ChalkApp(w.core, Route.Ticket(id)) }
        rule.waitForIdle()
    }

    private fun linkedTo(w: DebugWorld, id: String) = w.core.workspace.value.tickets.values.filter { it.previousTicketId == id }

    @Test fun renumberShowsOnlyOnTheLaterTicketAndDrawsANewNumber() {
        val w = world()
        val first = Seed.ticket(w.core, label = "A")
        val later = Seed.ticket(w.core, label = "B")
        val n = w.core.workspace.value.tickets.getValue(first).number
        // Two devices drew the same number offline; the later ticket was made a minute later.
        w.core.updateTicket(later) { it.copy(number = n, createdAt = "2026-11-18T12:01:00.000Z") }
        w.core.updateTicket(first) { it.copy(createdAt = "2026-11-18T12:00:00.000Z") }
        open(w, first)
        rule.onNodeWithTag("btn:menu").performClick()
        assertEquals(0, rule.onAllNodesWithText(S("s4.menu.renumber")).fetchSemanticsNodes().size)
        rule.onNodeWithText(S("s4.menu.cancel")).assertExists()
    }

    @Test fun theLaterTicketRenumbers() {
        val w = world()
        val first = Seed.ticket(w.core, label = "A")
        val later = Seed.ticket(w.core, label = "B")
        val n = w.core.workspace.value.tickets.getValue(first).number
        w.core.updateTicket(later) { it.copy(number = n, createdAt = "2026-11-18T12:01:00.000Z") }
        w.core.updateTicket(first) { it.copy(createdAt = "2026-11-18T12:00:00.000Z") }
        open(w, later)
        rule.onNodeWithTag("btn:menu").performClick()
        rule.onNodeWithText(S("s4.menu.renumber")).performClick()
        rule.waitForIdle()
        val got = w.core.workspace.value.tickets.getValue(later).number
        assertNotEquals(n, got)
        assertTrue(Regex("[0-9BCDFGHJKMNPQRSTVWXYZ]{4}").matches(got))
        assertEquals(n, w.core.workspace.value.tickets.getValue(first).number)
    }

    private fun inWork(w: DebugWorld): String {
        val (id, _) = Seed.approved(w.core)
        w.core.setState(id, "in_work")
        open(w, id)
        rule.onNodeWithText(S("s4.newFitting")).performClick()
        rule.onNodeWithText(S("s4.workChanged.ask")).assertExists()
        return id
    }

    @Test fun noWorkDoneMakesARevisionAndStalesTheOldWorkOrder() {
        val w = world()
        val id = inWork(w)
        rule.onNodeWithText(S("s4.workChanged.no")).performClick()
        rule.waitForIdle()
        val t = w.core.workspace.value.tickets.getValue(id)
        assertTrue(t.stale)
        assertEquals("fitted", t.state)
        rule.onNodeWithTag("screen:S5").assertExists()
    }

    @Test fun garmentHasChangedStartsALinkedTicket() {
        val w = world()
        val id = inWork(w)
        rule.onNodeWithText(S("s4.workChanged.yes")).performClick()
        rule.waitForIdle()
        val linked = linkedTo(w, id).single()
        assertEquals("trousers", linked.garment)
        assertEquals(w.core.workspace.value.tickets.getValue(id).customerRef, linked.customerRef)
        assertEquals(0, w.core.workspace.value.fittingsOf(linked.id).size)
        assertEquals(false, w.core.workspace.value.tickets.getValue(id).stale)
    }

    @Test fun atTwentyFittingsNewFittingContinuesOnALinkedTicket() {
        val w = world()
        val id = Seed.ticket(w.core)
        Seed.readFitting(w.core, id, confirm = true)
        val f = w.core.workspace.value.fittingsOf(id).single()
        w.core.saveRaw({ ws ->
            val all = (1..20).map { i -> if (i == 1) f else f.copy(id = "${f.id.dropLast(4)}${"%04d".format(i)}", seq = i) }
            ws.copy(fittings = ws.fittings + (id to all), tickets = ws.tickets + (id to ws.tickets.getValue(id).copy(fittingCount = 20)))
        })
        open(w, id)
        assertEquals(0, rule.onAllNodesWithText(S("s4.newFitting")).fetchSemanticsNodes().size)
        rule.onNodeWithText(S("s4.linkedFull")).performClick()
        rule.waitForIdle()
        assertEquals(1, linkedTo(w, id).size)
    }

    @Test fun atFiftyVersionsApprovalStopsAndS9OffersALinkedTicket() {
        val w = world()
        val (id, _) = Seed.approved(w.core)
        val v = w.core.workspace.value.versionsOf(id).single()
        w.core.saveRaw({ ws ->
            val more = (2..50).map { i -> v.copy(id = "${v.id.dropLast(4)}${"%04d".format(i)}", n = i) }
            ws.copy(versions = ws.versions + (id to (more.reversed() + v)))
        })
        Seed.readFitting(w.core, id, confirm = true)
        assertEquals(S("s4.linkedFull"), w.core.approveBlocker(id, emptyMap()))
        rule.setContent { ChalkApp(w.core, Route.Approve(id)) }
        rule.waitForIdle()
        rule.onNodeWithTag("btn:s9:linked").performClick()
        rule.waitForIdle()
        assertEquals(1, linkedTo(w, id).size)
    }

    @Test fun aTicketWhoseFittingsAreNotAllHereSaysSoAndCannotBeApproved() {
        val w = world()
        val id = Seed.ticket(w.core)
        Seed.readFitting(w.core, id, confirm = true)
        w.core.updateTicket(id) { it.copy(fittingCount = 2) } // the summary arrived; one fitting did not yet
        open(w, id)
        rule.onNodeWithText(S("s4.notCached")).assertExists()
        rule.onNodeWithText(S("s4.approve")).assertIsNotEnabled()
        assertEquals(S("s4.notCached"), w.core.approveBlocker(id, emptyMap()))
    }
}
