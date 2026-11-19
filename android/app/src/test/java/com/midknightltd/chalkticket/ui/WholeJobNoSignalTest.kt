package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.data.LocalOnlyAccount
import com.midknightltd.chalkticket.data.pickUp
import com.midknightltd.chalkticket.data.setState
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.hybridkit.core.FixedSignal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * T-47: a whole job with no signal (shop, ticket, fitting read by hand and confirmed, approval, sewing, ready, pickup).
 * Every step saves on the device; the sync chip counts the records that wait; nothing reaches the account. When signal
 * comes back, every record lands and the chip says All saved.
 */
@RunWith(RobolectricTestRunner::class)
class WholeJobNoSignalTest : AndroidPathKit() {
    @Test fun aWholeJobWithNoSignalSavesHereAndLandsLater() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), online = false, signedIn = true).also { cur = it }
        val core = w.core
        val account = w.account as LocalOnlyAccount
        // Real Firestore finishes a write only once the server has it: with no signal nothing lands.
        account.acceptWrites = false
        Seed.shop(core)
        val (id, _) = Seed.approved(core)
        assertTrue(core.setState(id, "in_work"))
        assertTrue(core.setState(id, "ready"))
        assertTrue(core.pickUp(id, 0, ""))
        val waiting = core.workspace.value.unsynced.size
        assertTrue(waiting >= 4, "shop, ticket, fitting and version wait: ${core.workspace.value.unsynced}")
        assertTrue(account.written.isEmpty(), "nothing reached the account: ${account.written.keys}")
        rule.setContent { ChalkApp(core, Route.Queue) }
        waitFor("S2") { has("screen:S2") }
        assertTrue(hasText(S("chip.sync.waiting", "n" to waiting)), "the sync chip counts what waits")

        account.acceptWrites = true
        (w.signal as FixedSignal).set(true)
        runBlocking { core.onSignal() }
        waitFor("every record lands") { core.workspace.value.unsynced.isEmpty() }
        val paths = account.written.keys
        assertTrue(paths.any { it.contains("/tickets/$id") } && paths.any { it.contains("/fittings/") } && paths.any { it.contains("/versions/") }, "landed: $paths")
        assertEquals("picked_up", account.written.entries.first { it.key.endsWith("/tickets/$id") }.value["state"]?.toString()?.trim('"'))
        waitFor("All saved") { hasText(S("chip.sync.allSaved")) }
    }
}
