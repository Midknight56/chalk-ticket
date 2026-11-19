package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.data.renumber
import com.midknightltd.chalkticket.data.setState
import com.midknightltd.chalkticket.debug.DebugWorld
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
 * R-10 (spec 16.A17, line 4139), as web (web/tests/unit/details-after-approval.test.tsx): the label, due date, garment
 * or ticket number changed after approval. The old version keeps its snapshot; the current work needs a new approval,
 * so the ticket goes out of date with its own words.
 */
@RunWith(RobolectricTestRunner::class)
class DetailsAfterApprovalTest : AndroidPathKit() {
    private fun world() = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { cur = it; Seed.shop(it.core) }

    @Test fun aNewLabelOnAnApprovedTicketNeedsANewApprovalAndTheVersionKeepsItsSnapshot() {
        val w = world()
        val (id, vid) = Seed.approved(w.core)
        val snap = w.core.workspace.value.versionsOf(id).first { it.id == vid }.ticketSnapshot
        assertFalse(w.core.workspace.value.tickets.getValue(id).stale)
        w.core.updateTicket(id) { it.copy(label = "Hem for the wedding") }
        val t = w.core.workspace.value.tickets.getValue(id)
        assertEquals("Hem for the wedding", t.label)
        assertTrue(t.stale)
        assertEquals("fitted", t.state)
        assertEquals(snap, w.core.workspace.value.versionsOf(id).first { it.id == vid }.ticketSnapshot)
    }

    @Test fun aNewDueDateOrANewNumberInWorkNeedsANewApprovalToo() {
        val w = world()
        val (id, _) = Seed.approved(w.core)
        w.core.updateTicket(id) { it.copy(dueDate = "2026-12-24") }
        assertTrue(w.core.workspace.value.tickets.getValue(id).stale)
        val w2 = world()
        val (id2, _) = Seed.approved(w2.core)
        w2.core.setState(id2, "in_work")
        assertFalse(w2.core.workspace.value.tickets.getValue(id2).stale)
        w2.core.renumber(id2)
        assertTrue(w2.core.workspace.value.tickets.getValue(id2).stale)
        assertEquals("fitted", w2.core.workspace.value.tickets.getValue(id2).state)
    }

    @Test fun theSameDetailsOrADraftTicketLoseNoApproval() {
        val w = world()
        val (id, _) = Seed.approved(w.core)
        w.core.updateTicket(id) { it.copy(label = it.label, dueDate = it.dueDate) }
        assertFalse(w.core.workspace.value.tickets.getValue(id).stale)
        assertEquals("approved", w.core.workspace.value.tickets.getValue(id).state)
        val draft = Seed.ticket(w.core, "jacket", "Grey tweed")
        w.core.updateTicket(draft) { it.copy(label = "New words") }
        assertFalse(w.core.workspace.value.tickets.getValue(draft).stale)
    }

    @Test fun theTicketSaysItsDetailsChangedNotALaterFitting() {
        val w = world()
        val (id, _) = Seed.approved(w.core)
        w.core.updateTicket(id) { it.copy(label = "Hem for the wedding") }
        rule.setContent { ChalkApp(w.core, Route.Ticket(id)) }
        waitFor("S4") { has("screen:S4") }
        waitFor("the band") { hasText(S("s4.detailsChanged")) }
        assertFalse(hasText(S("pin.R13")))
    }
}
