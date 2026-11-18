package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.base.LinkResult
import com.midknightltd.hybridkit.base.SignInState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Link Google (S15, as web) and the usage counts reaching the account (spec 4h). */
class LinkAndUsageFlowTest {
    @Before fun setUp() = TestShared.install()

    private fun world(signedIn: Boolean = true) = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), signedIn = signedIn)

    @Test fun aLinkThatWorksCountsStartAndEndAndShowsTheEmail() = runBlocking {
        val w = world()
        w.core.startShop("cm", "USD")
        w.account.linkAnswer = LinkResult.Linked("avery@example.com")
        assertIs<LinkResult.Linked>(w.core.linkGoogle { "token-1" })
        assertEquals("token-1", w.account.linkedWith)
        assertEquals("avery@example.com", (w.account.state.value as SignInState.SignedIn).linkedEmail)
        assertEquals(1, counted(w, "link_start"))
        assertEquals(1, counted(w, "link_end"))
        assertNull(counted(w, "link_fail"))
    }

    @Test fun aCancelledPickerSendsNoTokenAndCountsAFail() = runBlocking {
        val w = world()
        w.core.startShop("cm", "USD")
        assertIs<LinkResult.Cancelled>(w.core.linkGoogle { null })
        assertNull(w.account.linkedWith)
        assertEquals(1, counted(w, "link_fail"))
    }

    @Test fun aPickerErrorOrAFailedLinkCountsAFailAndKeepsTheShop() = runBlocking {
        val w = world()
        w.core.startShop("cm", "USD")
        assertIs<LinkResult.Failed>(w.core.linkGoogle { error("no Google account on this phone") })
        w.account.linkAnswer = LinkResult.Failed("FirebaseAuthException")
        assertIs<LinkResult.Failed>(w.core.linkGoogle { "token-2" })
        assertEquals(2, counted(w, "link_fail"))
        assertEquals("uid-test", (w.account.state.value as SignInState.SignedIn).uid)
    }

    @Test fun countsGoUpWithTheNextSyncUnderTheMonthAndNotWhileSharingIsOff() = runBlocking {
        val w = world()
        w.core.startShop("cm", "USD")
        w.core.createTicket(Core.TicketDraft(w.core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = false))!!
        w.core.syncNow()
        w.core.flushUsage(force = true) // a background sync from startShop may have used this minute's send
        val (path, counts) = w.account.counts.entries.single()
        assertTrue(Regex("""^shops/uid-test/usage/\d{4}-\d{2}$""").matches(path), path)
        assertEquals(1, counts["tour_end"])
        assertEquals(1, counts["ticket_new_end"])
        assertEquals(emptyMap(), w.core.usage.pending())

        w.core.updateShop { it.copy(shareUsage = false) }
        w.core.createTicket(Core.TicketDraft(w.core.newNumber(), "trousers", "Grey suit", "2026-11-24", rush = false))!!
        w.core.flushUsage(force = true)
        assertEquals(1, w.account.counts.getValue(path)["ticket_new_end"])
    }
}

/** A usage count, waiting or already sent: startShop starts a background sync that may send the counts first. */
internal fun counted(w: com.midknightltd.chalkticket.debug.DebugWorld, name: String): Int? {
    val n = kotlinx.coroutines.runBlocking { w.core.usage.settled { (w.core.usage.pending()[name] ?: 0) + w.account.counts.values.sumOf { it[name] ?: 0 } } }
    return n.takeIf { it > 0 }
}
