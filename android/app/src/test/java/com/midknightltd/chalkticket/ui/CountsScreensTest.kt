package com.midknightltd.chalkticket.ui

import android.app.Activity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithTag
import com.midknightltd.chalkticket.assertCounted
import com.midknightltd.chalkticket.data.pinsOf
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Spec 4h usage counts that start on a screen: each is driven by opening the screen or tapping its control. */
@RunWith(RobolectricTestRunner::class)
class CountsScreensTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun world() = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main))

    @Test fun theTourCountsItsStart() {
        val w = world()
        rule.setContent { ChalkApp(w.core, Route.Tour) }
        rule.waitForIdle()
        assertCounted(w, "tour_start")
    }

    @Test fun aNewTicketCountsItsStart() {
        val w = world().also { Seed.shop(it.core) }
        rule.setContent { ChalkApp(w.core, Route.NewTicket()) }
        rule.waitForIdle()
        assertCounted(w, "ticket_new_start")
    }

    @Test fun eachPinIsCountedOnceWhenShown() {
        val w = world().also { Seed.shop(it.core) }
        val id = Seed.ticket(w.core)
        val fid = Seed.readFitting(w.core, id, confirm = false)
        val n = w.core.pinsOf(id, fid).size
        assertTrue(n > 0, "the seeded note has pins")
        rule.setContent { ChalkApp(w.core, Route.Review(id, fid)) }
        rule.waitForIdle()
        assertCounted(w, "pin_shown", n)
    }

    @Test fun theDeviceModelOnlySwitchCountsOnAndOff() {
        val w = world().also { Seed.shop(it.core) }
        rule.setContent { ChalkApp(w.core, Route.Settings) }
        rule.waitForIdle()
        val sw = "switch:" + S("s15.deviceOnly")
        rule.onNodeWithTag(sw).performScrollTo().performClick()
        rule.waitForIdle()
        assertCounted(w, "private_on")
        rule.onNodeWithTag(sw).performScrollTo().performClick()
        rule.waitForIdle()
        assertCounted(w, "private_off")
    }

    @Test fun printCountsStartEndAndFail() {
        val w = world().also { Seed.shop(it.core) }
        val (id, vid) = Seed.approved(w.core)
        val t = w.core.workspace.value.tickets[id]!!
        val v = w.core.workspace.value.versions[id].orEmpty().first { it.id == vid }
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        // The real step: here it cannot draw the PDF, so the print system gets no job.
        assertFalse(TicketPaper.print(activity, w.core, t, v))
        assertCounted(w, "print_start")
        assertCounted(w, "print_fail")
        val real = TicketPaper.sendToPrinter
        try {
            TicketPaper.sendToPrinter = { _, _, _, _, _ -> true } // the print system took the job
            assertTrue(TicketPaper.print(activity, w.core, t, v))
        } finally {
            TicketPaper.sendToPrinter = real
        }
        assertCounted(w, "print_start", 2)
        assertCounted(w, "print_end")
    }
}
