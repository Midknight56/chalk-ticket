package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.CustomerBook
import com.midknightltd.chalkticket.data.DeviceStore
import com.midknightltd.chalkticket.data.MemoryStore
import com.midknightltd.chalkticket.data.Workspace
import com.midknightltd.chalkticket.debug.DebugWorld
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Spec C S2 (lines 136, 137), A4: pull down on S2 re-reads the tickets saved on this device and never blocks. When the
 * saved work cannot be read, the app shows S2's error "Could not open your tickets. They are still on this device." with
 * "Try again", writes nothing, and opens the shop once the files read again.
 */
@RunWith(RobolectricTestRunner::class)
class QueueRefreshTest : AndroidPathKit() {
    private fun world() = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { cur = it; Seed.shop(it.core) }

    @Test fun pullDownReReadsTheTicketsSavedOnThisDevice() {
        val w = world()
        rule.setContent { ChalkApp(w.core, Route.Queue) }
        waitFor("S2") { has("screen:S2") }
        // Another copy of the app on this device (a second window, a restore) saves a ticket into the same files.
        val other = Core(w.env)
        val id = other.createTicket(Core.TicketDraft(other.newNumber(), "coat", "Grey coat", "2026-11-25", rush = false))!!
        val number = other.workspace.value.tickets.getValue(id).number
        assertTrue(!has("ticket:$number"), "not shown before the pull")
        tag("screen:S2").performTouchInput { swipeDown(startY = height * 0.4f, endY = height * 0.95f) }
        waitFor("the pull shows the saved ticket") { has("ticket:$number") }
    }

    /** Saved work that cannot be read until [broken] is false (a read error, then the file is readable again). */
    private class FlakyStore(val real: MemoryStore) : DeviceStore by real {
        @Volatile var broken = true
        override fun loadWorkspace(): Workspace { check(!broken) { "read error" }; return real.loadWorkspace() }
        override fun loadCustomers(): CustomerBook { check(!broken) { "read error" }; return real.loadCustomers() }
    }

    @Test fun aLoadErrorShowsTheQueueErrorAndTryAgainOpensTheShopOnceTheFilesRead() {
        val w = world()
        val flaky = FlakyStore(w.store)
        val core = Core(w.env.withStore(flaky))
        rule.setContent { ChalkApp(core) }
        waitFor("the load error") { has("load-failed") }
        assertTrue(hasText(S("s2.error")), "S2's error words")
        assertNull(core.createTicket(Core.TicketDraft(core.newNumber(), "coat", "Grey coat", "2026-11-25", rush = false)), "nothing is written")
        tap("btn:${S("common.tryAgain")}")
        assertTrue(has("load-failed"), "still unreadable: the message stays")
        flaky.broken = false
        tap("btn:${S("common.tryAgain")}")
        waitFor("the shop opens") { has("screen:S2") }
        assertNotNull(core.createTicket(Core.TicketDraft(core.newNumber(), "coat", "Grey coat", "2026-11-25", rush = false)), "writes work again")
    }
}
