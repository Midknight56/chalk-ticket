package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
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

/**
 * 16.A9 step 7, as web (web/tests/unit/offline-approval.test.tsx): a version approved with no signal says on its paper
 * "Saved on this device. Not checked against other devices." until it has reached the account.
 */
@RunWith(RobolectricTestRunner::class)
class OfflineApprovalTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun approved(online: Boolean): Triple<DebugWorld, String, String> {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        w.signal.set(online)
        val (id, vid) = Seed.approved(w.core)
        return Triple(w, id, vid)
    }

    private fun open(w: DebugWorld, id: String, vid: String) {
        rule.setContent { ChalkApp(w.core, Route.JobTicket(id, vid)) }
        rule.waitForIdle()
    }

    @Test fun approvedWithNoSignalSaysSavedOnThisDeviceOnly() {
        val (w, id, vid) = approved(online = false)
        open(w, id, vid)
        rule.onNodeWithText(S("s10.offlineApproval")).assertExists()
    }

    @Test fun approvedWithSignalDoesNot() {
        val (w, id, vid) = approved(online = true)
        open(w, id, vid)
        assertEquals(0, rule.onAllNodesWithText(S("s10.offlineApproval")).fetchSemanticsNodes().size)
    }

    @Test fun theLineGoesOnceTheVersionHasReachedTheAccount() {
        val (w, id, vid) = approved(online = false)
        w.signal.set(true)
        w.core.saveRaw({ it.copy(unsynced = it.unsynced - "version/$id/$vid") })
        open(w, id, vid)
        assertEquals(0, rule.onAllNodesWithText(S("s10.offlineApproval")).fetchSemanticsNodes().size)
    }
}
