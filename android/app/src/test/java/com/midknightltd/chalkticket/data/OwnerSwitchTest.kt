package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.ui.Seed
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Acceptance row R-23 (spec C: "Sign out, then another user signs in on same device. First user's local data is not
 * visible to the second user."). The first user's shop, tickets, drafts and customers leave the screens the moment
 * another user is signed in, and none of their records, synced or still waiting, is written to the second user's
 * account. When the first user signs in again, everything comes back and their waiting records go to their own account.
 */
class OwnerSwitchTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun anotherUserOnTheSameDeviceSeesNothingOfTheFirst() = runTest {
        val w = DebugWorld(backgroundScope, signedIn = true)
        val core = w.core
        Seed.shop(core)
        val first = Seed.ticket(core, label = "Grey skirt", customer = "Ana Ruiz")
        core.syncNow()
        assertTrue(w.account.written.keys.any { it.startsWith("shops/uid-test/tickets/$first") }, "the first user's ticket reached their account")
        // A second ticket and a draft are still waiting when the first user signs out.
        w.account.acceptWrites = false
        val waiting = Seed.ticket(core, label = "Blue coat")
        core.saveDraft(waiting, "Take in waist 2 cm.")
        assertTrue(core.workspace.value.unsynced.isNotEmpty(), "a record is waiting to sync")
        w.account.acceptWrites = true

        w.account.signOut()
        w.account.otherUid = "uid-other"
        assertEquals("uid-other", w.account.signInWith("credential"))
        core.syncNow()

        val ws = core.workspace.value
        assertNull(ws.shop, "the second user sees no shop")
        assertEquals(emptyMap(), ws.tickets, "the second user sees no ticket")
        assertEquals(emptyMap(), ws.drafts, "the second user sees no draft")
        assertEquals(emptySet(), ws.unsynced, "nothing of the first user waits to sync under the second")
        assertEquals(emptyMap(), core.customers.value.customers, "the second user sees no customer")
        assertEquals(emptyList(), w.account.written.keys.filter { it.startsWith("shops/uid-other") }, "nothing reached the second user's account")

        // The first user comes back: all of it is there, and the waiting ticket goes to their own account.
        w.account.otherUid = "uid-test"
        w.account.signInWith("credential")
        core.syncNow()
        val back = core.workspace.value
        assertNotNull(back.shop, "the first user's shop is back")
        assertEquals(setOf(first, waiting), back.tickets.keys, "the first user's tickets are back")
        assertEquals("Take in waist 2 cm.", back.drafts[waiting], "the first user's draft is back")
        assertEquals(listOf("Ana Ruiz"), core.customers.value.customers.values.map { it.name }, "the first user's customer is back")
        assertTrue(w.account.written.keys.any { it.startsWith("shops/uid-test/tickets/$waiting") }, "the waiting ticket reached the first user's account")
        assertEquals(emptyList(), w.account.written.keys.filter { it.startsWith("shops/uid-other") }, "still nothing in the second user's account")
    }
}
