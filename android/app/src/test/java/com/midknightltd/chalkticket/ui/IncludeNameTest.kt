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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * C6 / spec 16.A4 (lines 3336, 814), as web (include-name.test.tsx, ticket-print.test.tsx): the customer name shows on
 * the job ticket and the customer copy only after "Include customer name" is switched on in that step; Settings has no
 * "Print the customer name" switch any more (shop.printName stays in the model).
 */
@RunWith(RobolectricTestRunner::class)
class IncludeNameTest : AndroidPathKit() {
    private fun world() = DebugWorld(
        CoroutineScope(SupervisorJob() + Dispatchers.Main),
        FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
    ).also { cur = it; Seed.shop(it.core) }

    private val name = "Dana Reyes"
    private val switch get() = "switch:${S("s10.includeName")}"

    @Test fun theJobTicketShowsTheNameOnlyAfterTheSwitch() {
        val w = world()
        w.core.updateShop { it.copy(printName = true) } // the old Settings value no longer prints the name
        val (id, vid) = Seed.approved(w.core)
        rule.setContent { ChalkApp(w.core, Route.JobTicket(id, vid)) }
        waitFor("the paper") { has("paper") }
        assertFalse(hasText(name), "no name before the switch")
        assertTrue(has(switch), "the switch shows: the ticket has a customer")
        tap(switch)
        waitFor("the name") { hasText(name) }
    }

    @Test fun theCopyShowsAndSharesTheNameOnlyAfterTheSwitch() {
        val w = world()
        val (id, _) = Seed.approved(w.core)
        rule.setContent { ChalkApp(w.core, Route.Copy(id)) }
        waitFor("the copy") { has("copy") }
        assertFalse(hasText(name), "no name before the switch")
        assertFalse(name in copyShareText(w.core, id, "en"), "the shared text has no name by default")
        tap(switch)
        waitFor("the name") { hasText(name) }
        assertTrue(name in copyShareText(w.core, id, "en", includeName = true))
    }

    @Test fun settingsHasNoPrintNameSwitch() {
        val w = world()
        rule.setContent { ChalkApp(w.core, Route.Settings) }
        waitFor("settings") { has("screen:S15") }
        assertFalse(has("switch:${S("s15.printName")}"), "the name is chosen in the print or share step, not in Settings")
    }
}
