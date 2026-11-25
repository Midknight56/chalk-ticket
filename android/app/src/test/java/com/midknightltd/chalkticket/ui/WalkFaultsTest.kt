package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Two things the release APK walk found (25 Nov). Prices said "Device model only" was on when the person never chose it
 * (the app had only never had signal), and an approved ticket could be approved again (web S04Ticket: Approve is off,
 * with one line that says why).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xxhdpi")
class WalkFaultsTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun world(online: Boolean) = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), online = online).also {
        Seed.shop(it.core)
        runBlocking { it.core.start() }
    }

    private fun shown(text: String) = rule.onAllNodes(hasText(text)).fetchSemanticsNodes().size
    private fun open(w: DebugWorld, route: Route) {
        rule.setContent { ChalkApp(w.core, route) }
        rule.waitForIdle()
    }

    @Test fun pricesOnAPhoneThatNeverHadSignalSaysItNeedsSignal() {
        open(world(online = false), Route.Prices)
        assertEquals(0, shown(S("s13.deviceOnly")), "Device model only was never chosen")
        assertEquals(1, shown(S("common.needsSignal")))
        rule.onNodeWithTag("btn:${S("s13.paste")}").assertIsNotEnabled()
    }

    @Test fun pricesWithDeviceModelOnlyChosenSaysSo() {
        val w = world(online = true)
        w.core.updateShop { it.copy(deviceOnly = true) }
        open(w, Route.Prices)
        assertEquals(1, shown(S("s13.deviceOnly")))
        rule.onNodeWithTag("btn:${S("s13.paste")}").assertIsNotEnabled()
    }

    @Test fun anApprovedTicketCannotBeApprovedAgainAndSaysSo() {
        val w = world(online = true)
        val (id, _) = Seed.approved(w.core)
        open(w, Route.Ticket(id))
        rule.onNodeWithTag("btn:${S("s4.approve")}").assertIsNotEnabled()
        assertEquals(1, shown(S("s4.why.approved")))
    }

    @Test fun aConfirmedFittingCanBeApproved() {
        val w = world(online = true)
        val id = Seed.ticket(w.core)
        Seed.readFitting(w.core, id, confirm = true)
        open(w, Route.Ticket(id))
        rule.onNodeWithTag("btn:${S("s4.approve")}").assertIsEnabled()
        assertEquals(0, shown(S("s4.why.approved")) + shown(S("s4.why.draft")) + shown(S("s4.why.noFitting")))
    }

    @Test fun anUnconfirmedFittingSaysToConfirmFirst() {
        val w = world(online = true)
        val id = Seed.ticket(w.core)
        Seed.readFitting(w.core, id, confirm = false)
        open(w, Route.Ticket(id))
        rule.onNodeWithTag("btn:${S("s4.approve")}").assertIsNotEnabled()
        assertEquals(1, shown(S("s4.why.draft")))
    }

    @Test fun aTicketWithNoFittingSaysToWriteOne() {
        val w = world(online = true)
        val id = Seed.ticket(w.core)
        open(w, Route.Ticket(id))
        rule.onNodeWithTag("btn:${S("s4.approve")}").assertIsNotEnabled()
        assertEquals(1, shown(S("s4.why.noFitting")))
    }

    /** Settings on a phone that never had signal: the region is not known, so nothing says it is off and nothing is on. */
    @Test fun settingsOnAPhoneThatNeverHadSignalSaysItNeedsSignal() {
        open(world(online = false), Route.Settings)
        assertEquals(0, shown(S("s15.cloudOffRegion")), "the region is not known yet")
        assertEquals(0, shown(S("s15.cloudNotOffered")))
        // The person's own switch stays theirs to set (as the web).
        rule.onNodeWithTag("switch:${S("s15.deviceOnly")}").assertIsOff().assertIsEnabled()
        // Under the switch, and beside Cloud steps.
        assertTrue(rule.onAllNodes(hasText(S("common.needsSignal"), substring = true), useUnmergedTree = true).fetchSemanticsNodes().size >= 2)
    }

    @Test fun settingsInARegionWithNoCloudStepsSaysSo() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), config = mutableMapOf("cloud_enabled" to "false"))
        Seed.shop(w.core)
        runBlocking { w.core.start() }
        open(w, Route.Settings)
        rule.onNodeWithTag("switch:${S("s15.deviceOnly")}").assertIsOn()
        assertTrue(rule.onAllNodes(hasText(S("s15.cloudOffRegion"), substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertEquals(0, shown(S("common.needsSignal")))
    }

    /** The model screen before the first settings answer: the person's own switch, and why the cloud is not there yet. */
    @Test fun theModelScreenOnAPhoneThatNeverHadSignalSaysItNeedsSignal() {
        open(world(online = false), Route.Gate)
        rule.onNodeWithTag("switch:${S("s0.deviceOnly")}").assertIsOff().assertIsEnabled()
        assertTrue(rule.onAllNodes(hasText(S("common.needsSignal"), substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertEquals(0, rule.onAllNodes(hasText(S("s15.cloudOffRegion"), substring = true), useUnmergedTree = true).fetchSemanticsNodes().size)
    }
}
