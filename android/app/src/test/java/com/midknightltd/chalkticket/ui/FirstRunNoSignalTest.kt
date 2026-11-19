package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.data.LocalOnlyAccount
import com.midknightltd.chalkticket.data.setState
import com.midknightltd.chalkticket.debug.DebugWorld
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertTrue

/**
 * R-19: a first install with no signal and no user id (sign in never ran). The shop starts, a ticket is made, read by
 * hand, confirmed and approved, all saved on this device. Nothing is written to an account, no path is made with an
 * invented user id; the records wait.
 */
@RunWith(RobolectricTestRunner::class)
class FirstRunNoSignalTest : AndroidPathKit() {
    @Test fun aFirstRunWithNoSignalAndNoUidWorksAndInventsNoPath() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), online = false, signedIn = false).also { cur = it }
        val core = w.core
        val account = w.account as LocalOnlyAccount
        account.acceptWrites = true // even an account that would take writes gets none: there is no user id
        rule.setContent { ChalkApp(core) }
        waitFor("the first screen") { has("screen:S1") || has("screen:S0") || hasText(S("s1.start")) }
        Seed.shop(core)
        val (id, v) = Seed.approved(core)
        assertTrue(core.setState(id, "in_work"))
        assertTrue(core.workspace.value.tickets.getValue(id).state == "in_work")
        assertTrue(core.workspace.value.versions[id].orEmpty().any { it.id == v }, "the version is saved on this device")
        runBlocking { core.syncNow() }
        assertTrue(account.log.isEmpty(), "nothing went to an account: ${account.log.map { it.path }}")
        val waiting = core.workspace.value.unsynced
        assertTrue(waiting.isNotEmpty(), "the records wait for an account")
        assertTrue(waiting.none { it.contains("null") || it.contains("//") || it.contains("uid") }, "no invented path: $waiting")
    }
}
