package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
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
 * The design batch (build/DESIGN-BRIEF-MOBBIN-2026-11-18.md), as web has it: the list card carries the customer, the
 * price top right and a status pill; the ticket opens with a status pill before its number and its price rows end
 * in a ruled total; the customer copy is a receipt (header, ruled rows, the code built table of spec 16.A6 in each
 * language) with one main Share button.
 */
@RunWith(RobolectricTestRunner::class)
class DesignBatchTest : AndroidPathKit() {
    private fun world() = DebugWorld(
        CoroutineScope(SupervisorJob() + Dispatchers.Main),
        FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
    ).also { cur = it; Seed.shop(it.core) }

    @Test fun theListCardShowsTheCustomerThePriceTopRightAndAStatusPill() {
        val w = world()
        val (id, _) = Seed.approved(w.core)
        val t = w.core.workspace.value.tickets.getValue(id)
        val total = w.core.workspace.value.versionsOf(id).first().totalMinor
        val draft = Seed.ticket(w.core, "jacket", "Grey tweed")
        rule.setContent { ChalkApp(w.core, Route.Queue) }
        waitFor("the cards") { has("ticket:${t.number}") }
        assertTrue(has("card:customer:${t.number}"), "the customer name on the card")
        assertTrue(has("card:amount:${t.number}"), "the approved total top right")
        assertTrue(hasText(money(w.core, total)), "the total's words")
        assertTrue(has("pill:${t.state}"), "the status pill")
        val d = w.core.workspace.value.tickets.getValue(draft)
        assertFalse(has("card:amount:${d.number}"), "no price before a version is approved")
        assertTrue(has("pill:draft"))
    }

    @Test fun theTicketOpensWithAStatusPillAndItsPriceEndsInARuledTotal() {
        val w = world()
        val (id, _) = Seed.approved(w.core)
        rule.setContent { ChalkApp(w.core, Route.Ticket(id)) }
        waitFor("the ticket") { has("S4") || has("screen:S4") }
        assertTrue(has("pill:${w.core.workspace.value.tickets.getValue(id).state}"), "the status pill")
        assertTrue(has("price:rule"), "the rule over the total")
        assertTrue(has("price:total"), "the total row")
    }

    // A common phone width: at 320 dp the Spanish words do not fit four columns, so the rows fold there.
    @org.robolectric.annotation.Config(qualifiers = "w390dp-h844dp-xxhdpi")
    @Test fun theCustomerCopyIsAReceiptWithTheTableInEachLanguageAndOneShareButton() {
        val w = world()
        val (id, _) = Seed.approved(w.core)
        rule.setContent { ChalkApp(w.core, Route.Copy(id)) }
        waitFor("the copy") { has("receipt-head") }
        assertTrue(hasText("Part") && hasText("Work") && hasText("Amount"), "the table head")
        assertTrue(has("copy:row:0"), "a code built row")
        assertTrue(hasText("Take in"), "the row's work word")
        assertEquals(1, rule.onAllNodes(androidx.compose.ui.test.hasText(S("common.share")), useUnmergedTree = true).fetchSemanticsNodes().size, "one Share button")
        assertTrue(has("copy:main"), "Share is the main button, full width at the bottom")
        tap("chip:lang:es")
        waitFor("the Spanish table") { hasText("Parte") && hasText("Trabajo") }
        assertTrue(hasText("Estrechar"), "the row in Spanish, built by code")
        assertTrue(hasText("Lo que haremos"), "the Spanish title")
    }
}
