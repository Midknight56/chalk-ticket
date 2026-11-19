package com.midknightltd.chalkticket.ui

import android.app.Activity
import com.midknightltd.chalkticket.assertCounted
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/**
 * Acceptance row R-50 (spec C: "Print dialog cancelled. No claim that a ticket was printed. Correct event outcome
 * recorded."; spec C 4051 "Count the action as cancelled, not printed"). A print whose dialog the tailor cancels counts
 * print_start only: no print_end (that would say it printed) and no print_fail (nothing went wrong), and the screen
 * shows no error.
 */
@RunWith(RobolectricTestRunner::class)
class PrintCancelTest {
    @Before fun setUp() = TestShared.install()
    private val real = TicketPaper.sendToPrinter
    @After fun tearDown() { TicketPaper.sendToPrinter = real }

    @Test fun aCancelledPrintDialogIsNotCountedAsPrintedOrFailed() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        val (id, vid) = Seed.approved(w.core)
        val t = w.core.workspace.value.tickets[id]!!
        val v = w.core.workspace.value.versions[id].orEmpty().first { it.id == vid }
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val results = mutableListOf<Boolean>()
        TicketPaper.sendToPrinter = { _, _, _, done -> done(null) } // the tailor closed the print dialog with Cancel
        TicketPaper.print(activity, w.core, t, v, includeName = false) { results += it }
        assertEquals(listOf(true), results, "a cancel is not an error on screen, and done is called once")
        assertCounted(w, "print_start")
        assertCounted(w, "print_end", 0)
        assertCounted(w, "print_fail", 0)
    }
}
