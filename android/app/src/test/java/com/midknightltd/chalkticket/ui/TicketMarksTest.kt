package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.midknightltd.chalkticket.data.approve
import com.midknightltd.chalkticket.data.outOfDate
import com.midknightltd.chalkticket.data.sheetLines
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T-46 on Android, as web (web/tests/unit/ticket-page-marks.test.tsx): the job ticket page says "CUT" and "DO NOT CUT.
 * TURN UP." on the right lines, with the ticket number and "v1 · code"; an out of date ticket shows its band and Print
 * is off, so nothing goes to the printer.
 */
@RunWith(RobolectricTestRunner::class)
class TicketMarksTest {
    @get:Rule val rule = createComposeRule()
    private val real = TicketPaper.sendToPrinter
    private val sent = mutableListOf<String>()

    @Before fun setUp() {
        TestShared.install()
        TicketPaper.sendToPrinter = { _, _, html, done -> sent += html; done(true) }
    }

    @After fun tearDown() { TicketPaper.sendToPrinter = real }

    /** As Seed.approved, with every shorten line marked [mark]. */
    private fun approved(mark: String): Triple<DebugWorld, String, String> {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        Seed.prices(w.core)
        val id = Seed.ticket(w.core, rush = true, customer = "Dana Reyes")
        Seed.readFitting(w.core, id, confirm = true)
        val cuts = w.core.sheetLines(id).filter { it.isShorten }.associate { it.key to mark }
        val v = w.core.approve(id, w.core.newId(), cuts, emptyMap(), customerAgreed = true, secondReader = "off")!!
        return Triple(w, id, v.id)
    }

    private fun page(mark: String): Pair<String, com.midknightltd.chalkticket.data.Version> {
        val (w, id, vid) = approved(mark)
        val t = w.core.workspace.value.tickets[id]!!
        val v = w.core.workspace.value.versions[id].orEmpty().first { it.id == vid }
        return TicketPaper.html(w.core, t, v, includeName = false, checked = v.approvedAt, online = true) to v
    }

    @Test fun aCutLinePrintsCutWithTheNumberAndTheVersionAndCode() {
        val (html, v) = page("cut")
        val cuts = v.lines.count { it.cut == "cut" }
        assertTrue(cuts > 0, "the seed has a cut line")
        assertEquals(cuts, Regex("""<span class="cut">${S("s10.cutMark")}</span>""").findAll(html).count())
        assertTrue("<span class=\"turn\">" !in html)
        assertTrue("<p class=\"number mono\">${v.ticketSnapshot.number}</p>" in html)
        assertTrue("<p class=\"mono\">v${v.n} · ${v.code}</p>" in html, "the version and code: $html")
    }

    @Test fun aTurnUpLinePrintsDoNotCutTurnUp() {
        val (html, v) = page("turn_up")
        val turns = v.lines.count { it.cut == "turn_up" }
        assertTrue(turns > 0, "the seed has a turn up line")
        assertEquals(turns, Regex("""<span class="turn">DO NOT CUT\. TURN UP\.</span>""").findAll(html).count())
    }

    @Test fun anOutOfDateTicketShowsItsBandAndPrintIsOff() {
        val (w, id, vid) = approved("cut")
        Seed.readFitting(w.core, id, confirm = true) // a later fitting
        assertTrue(w.core.outOfDate(id), "the later fitting makes the ticket out of date")
        rule.setContent { ChalkApp(w.core, Route.JobTicket(id, vid)) }
        rule.waitForIdle()
        rule.onNodeWithText(S("s10.outOfDate"), substring = true).assertExists()
        val print = rule.onNodeWithTag("btn:${S("common.print")}")
        print.assertIsNotEnabled()
        print.performClick()
        rule.waitForIdle()
        assertEquals(0, sent.size, "nothing goes to the printer")
    }
}
