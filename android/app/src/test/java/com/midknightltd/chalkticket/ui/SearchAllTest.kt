package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.midknightltd.chalkticket.data.ShopTree
import com.midknightltd.chalkticket.data.Ticket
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * 16.A15 S2, as web (web/tests/unit/search-all.test.tsx): the queue shows 50 at a time in due date order. A search looks
 * in the loaded tickets at once. "Search all tickets" looks in every ticket and, with signal, in the account; with no
 * signal it says "Searching tickets saved on this device."
 */
@RunWith(RobolectricTestRunner::class)
class SearchAllTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun num(i: Int) = "N" + i.toString().padStart(3, '0')

    /** 60 open tickets; ticket i is due on day i, so 51 to 60 are on the second page. Ticket 55 is "Blue coat". */
    private fun sixty(online: Boolean = true): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), online = online).also { Seed.shop(it.core) }
        w.core.saveRaw({ ws ->
            ws.copy(tickets = ws.tickets + (1..60).associate { i ->
                val id = "01JCHALK" + i.toString().padStart(18, '0')
                id to Ticket(id = id, number = num(i), garment = "trousers", label = if (i == 55) "Blue coat" else "Suit $i",
                    dueDate = java.time.LocalDate.of(2026, 12, 1).plusDays(i.toLong()).toString(), state = "fitted",
                    createdAt = "2026-11-17T16:00:00Z", updatedAt = "2026-11-17T16:00:00Z")
            })
        })
        rule.setContent { ChalkApp(w.core, Route.Queue) }
        rule.waitForIdle()
        return w
    }

    private fun cards() = (1..60).count { rule.onAllNodesWithTag("ticket:${num(it)}").fetchSemanticsNodes().isNotEmpty() }
    private fun type(q: String) { rule.onNodeWithTag("field:${S("s2.search")}").performTextInput(q); rule.waitForIdle() }
    private fun press(tag: String) { rule.onNodeWithTag("btn:$tag").performScrollTo().performClick(); rule.waitForIdle() }
    private fun blue() = rule.onAllNodesWithTag("ticket:${num(55)}").fetchSemanticsNodes().isNotEmpty()

    @Test fun showsFiftyAndLoadMoreShowsTheRest() {
        sixty()
        assertEquals(50, cards())
        press("s2:loadMore")
        assertEquals(60, cards())
        assertEquals(0, rule.onAllNodesWithTag("btn:s2:loadMore").fetchSemanticsNodes().size)
    }

    @Test fun aSearchLooksInTheLoadedPageFirstAndSearchAllFindsALaterOne() {
        sixty()
        type("blue")
        assertEquals(false, blue())
        press("s2:searchAll")
        assertEquals(true, blue())
    }

    @Test fun withSignalSearchAllAddsTheAccountsMatchingTicket() {
        val w = sixty(online = true)
        val there = Ticket(id = "01JCHALKCLOUD0000000000001", number = "C001", garment = "coat", label = "Blue cape",
            dueDate = "2026-12-03", state = "fitted", createdAt = "2026-11-17T16:00:00Z", updatedAt = "2026-11-17T16:00:00Z")
        w.account.accountTree = ShopTree(null, listOf(there), mapOf(there.id to emptyList()), mapOf(there.id to emptyList()), emptyList())
        type("blue")
        press("s2:searchAll")
        rule.waitUntil(5_000) { w.core.workspace.value.tickets[there.id] != null }
        assertEquals(listOf("blue"), w.account.searches)
        assertNotNull(w.core.workspace.value.tickets[there.id])
        assertEquals(0, rule.onAllNodesWithText(S("s2.searchOffline")).fetchSemanticsNodes().size)
    }

    @Test fun withNoSignalItSaysThisDeviceOnlyAndAsksNothing() {
        val w = sixty(online = false)
        type("blue")
        press("s2:searchAll")
        assertEquals(emptyList(), w.account.searches)
        rule.onNodeWithText(S("s2.searchOffline")).assertExists()
        assertEquals(true, blue())
        assertNull(w.core.workspace.value.tickets["01JCHALKCLOUD0000000000001"])
    }
}
