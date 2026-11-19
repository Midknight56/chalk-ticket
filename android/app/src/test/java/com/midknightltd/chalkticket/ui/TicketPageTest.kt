package com.midknightltd.chalkticket.ui

import android.app.Activity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * C12 on Android, as web (web/tests/unit/ticket-print.test.tsx): Print and Share use the one shared ticket page
 * (shared/ticket-template/ticket.html), filled from the version's ticketSnapshot, never the live ticket (R-10). HTML in
 * a label or a remark prints as text (R-41). The customer name prints only after "Include customer name" is switched on
 * in this print step, off each time (16.A4); Settings has no such switch.
 */
@RunWith(RobolectricTestRunner::class)
class TicketPageTest {
    @get:Rule val rule = createComposeRule()
    private val real = TicketPaper.sendToPrinter
    private val sent = mutableListOf<String>()

    @Before fun setUp() {
        TestShared.install()
        TicketPaper.sendToPrinter = { _, _, html, done -> sent += html; done(true) }
    }

    @After fun tearDown() { TicketPaper.sendToPrinter = real }

    private fun approved(): Triple<DebugWorld, String, String> {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        val (id, vid) = Seed.approved(w.core)
        return Triple(w, id, vid)
    }

    @Test fun thePageDataComesFromTheSnapshotNotTheLiveTicket() {
        val (w, id, vid) = approved()
        val t = w.core.workspace.value.tickets[id]!!
        val v = w.core.workspace.value.versions[id].orEmpty().first { it.id == vid }
        val d = TicketPaper.ticketData(w.core, t.copy(number = "LIVE-9", label = "Live label"), v, includeName = false, checked = v.approvedAt, online = true)
        assertEquals(v.ticketSnapshot.number, d["number"]!!.jsonPrimitive.content)
        assertEquals(v.ticketSnapshot.label.ifBlank { null }, d["label"]?.jsonPrimitive?.content)
        assertNull(d["customer"])
        assertEquals("Dana Reyes", TicketPaper.ticketData(w.core, t, v, includeName = true, checked = v.approvedAt, online = true)["customer"]!!.jsonPrimitive.content)
    }

    @Test fun htmlInALabelOrARemarkPrintsAsText() {
        val (w, id, vid) = approved()
        val t = w.core.workspace.value.tickets[id]!!
        val v0 = w.core.workspace.value.versions[id].orEmpty().first { it.id == vid }
        val v = v0.copy(ticketSnapshot = v0.ticketSnapshot.copy(label = "<script>alert(1)</script>"), remarks = listOf("<img src=x onerror=y>"))
        val html = TicketPaper.html(w.core, t, v, includeName = false, checked = v.approvedAt, online = true)
        assertTrue("&lt;script&gt;alert(1)&lt;/script&gt;" in html)
        assertTrue("&lt;img src=x onerror=y&gt;" in html)
        assertFalse("<script>" in html)
        assertFalse("<img" in html)
    }

    @Test fun printSendsTheFilledPageAndTheNameOnlyAfterTheSwitch() {
        val (w, id, vid) = approved()
        rule.setContent { ChalkApp(w.core, Route.JobTicket(id, vid)) }
        rule.waitForIdle()
        val sw = rule.onNodeWithTag("switch:${S("s10.includeName")}")
        sw.assertExists() // off at first: the page below has no name
        rule.onNodeWithTag("btn:${S("common.print")}").performClick()
        rule.waitForIdle()
        val v = w.core.workspace.value.versions[id].orEmpty().first { it.id == vid }
        assertEquals(1, sent.size)
        assertTrue("<p class=\"number mono\">${v.ticketSnapshot.number}</p>" in sent[0], "the shared page, filled")
        assertFalse("Dana Reyes" in sent[0])
        sw.performClick()
        rule.onNodeWithTag("btn:${S("common.print")}").performClick()
        rule.waitForIdle()
        assertTrue("<p class=\"customer\">Dana Reyes</p>" in sent[1])
    }

    @Test fun theRealPrintStepCountsEndOnlyWhenThePrintSystemTakesTheJob() {
        TicketPaper.sendToPrinter = real
        val (w, id, vid) = approved()
        val t = w.core.workspace.value.tickets[id]!!
        val v = w.core.workspace.value.versions[id].orEmpty().first { it.id == vid }
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        // Robolectric's WebView never finishes a page, so the print system gets no job and nothing claims one.
        var result: Boolean? = null
        TicketPaper.print(activity, w.core, t, v, includeName = false) { result = it }
        com.midknightltd.chalkticket.assertCounted(w, "print_start")
        assertNull(result)
        com.midknightltd.chalkticket.assertCounted(w, "print_end", 0)
    }
}
