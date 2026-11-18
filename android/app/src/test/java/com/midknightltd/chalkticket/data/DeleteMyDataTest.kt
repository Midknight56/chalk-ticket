package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Delete my data (S15): before the sign in goes, a read from the server shows that only the deletion record is left,
 * and the record says deleted. If either is not so, the sign in and the device copy stay, the screen says "Deletion is
 * not finished", and the next try finishes from the saved step. Before 18 Nov a record the listing did not see stayed
 * in the account with no sign in left to reach it, and a refused "deleted" record was not noticed.
 */
@RunWith(RobolectricTestRunner::class)
class DeleteMyDataTest {
    @BeforeTest fun setUp() = TestShared.install()

    private suspend fun TestScope.synced(): DebugWorld {
        val w = DebugWorld(backgroundScope, signedIn = true)
        assertTrue(w.core.startShop("cm", "USD"))
        assertNotNull(w.core.createTicket(Core.TicketDraft("K7M2", "trousers", "Navy suit", "2026-11-24", rush = true)))
        advanceUntilIdle()
        w.core.syncNow()
        advanceUntilIdle()
        assertTrue(w.account.written.keys.any { "/tickets/" in it }, "the account holds a ticket")
        return w
    }

    private fun DebugWorld.left() = account.written.keys.filter { it.startsWith("shops/uid-test") }.toSet()

    @Test fun aRecordTheListingMissedStopsTheDeleteAndTheNextTryTakesIt() = runTest {
        val w = synced()
        val ticket = w.account.written.keys.first { Regex("^shops/uid-test/tickets/[^/]+$").matches(it) }
        w.account.hideOnce += ticket
        assertFalse(w.core.deleteMyData(), "the server read finds the ticket")
        assertFalse(w.account.userDeleted, "the sign in stays, so the next try can still reach it")
        assertNotNull(w.core.shop, "the device copy stays")
        assertTrue(w.core.deleteMyData())
        assertEquals(emptySet(), w.left(), "nothing is left in the account")
        assertTrue(w.account.userDeleted)
        assertNull(w.core.shop)
    }

    @Test fun aRefusedDeletedRecordKeepsTheSignInAndTheNextTryWritesIt() = runTest {
        val w = synced()
        w.account.refuseChange += "accountDeletions/uid-test" // the record is made, its "deleted" change is refused
        assertFalse(w.core.deleteMyData())
        assertFalse(w.account.userDeleted)
        assertNotNull(w.core.shop)
        w.account.refuseChange.clear()
        assertTrue(w.core.deleteMyData())
        assertEquals("deleted", w.account.written["accountDeletions/uid-test"]?.get("state")?.toString()?.trim('"'))
        assertTrue(w.account.userDeleted)
    }

    @Test fun aRefusedSignInDeleteKeepsTheDeviceCopyAndTheNextTryOnlyDeletesTheSignIn() = runTest {
        val w = synced()
        w.account.refuseUserDelete = true
        assertFalse(w.core.deleteMyData())
        assertNotNull(w.core.shop, "the device copy stays")
        assertEquals("deleted", w.account.written["accountDeletions/uid-test"]?.get("state")?.toString()?.trim('"'))
        w.account.refuseUserDelete = false
        val before = w.account.log.size
        // The rules allow the "deleted" change once: the next try must not write the record again.
        assertTrue(w.core.deleteMyData())
        assertTrue(w.account.log.drop(before).none { it.path == "accountDeletions/uid-test" })
        assertTrue(w.account.userDeleted)
        assertNull(w.core.shop)
    }

    @Test fun theSignInGoesLastAfterTheDeletedRecord() = runTest {
        val w = synced()
        assertTrue(w.core.deleteMyData())
        assertEquals(emptySet(), w.left())
        assertEquals("set accountDeletions/uid-test", w.account.log.last().let { "${it.op} ${it.path}" }, "the finished record is the last write")
        assertTrue(w.account.userDeleted)
        assertNull(w.core.shop)
    }
}
