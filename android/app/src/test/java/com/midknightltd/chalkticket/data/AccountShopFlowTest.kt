package com.midknightltd.chalkticket.data

import com.google.firebase.auth.GoogleAuthProvider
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
import kotlin.test.assertTrue

/**
 * Link Google when that Google account already has a shop (spec S15, line 3497): "This account has a shop. Open it,
 * or move this device's tickets into it?" "Open it" keeps this device's tickets as a file; "Move tickets" shows a
 * count, then adds only the ticket ids the account does not have. A cancelled picker changes nothing.
 */
class AccountShopFlowTest {
    @Before fun setUp() = TestShared.install()

    private val inUse = LinkResult.InUse(GoogleAuthProvider.getCredential("google-id-token", null))

    private fun guest(): Pair<DebugWorld, List<String>> {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), signedIn = true)
        w.core.startShop("cm", "USD")
        val customer = Customer(w.core.newId(), "Avery Stone", "555 0142", null, w.core.now(), w.core.now())
        val a = w.core.createTicket(Core.TicketDraft(w.core.newNumber(), "trousers", "Guest A", "2026-11-20", false, customer))!!
        val b = w.core.createTicket(Core.TicketDraft(w.core.newNumber(), "jacket", "Guest B", "2026-11-21", false))!!
        return w to listOf(a, b)
    }

    /** The other account's shop: a coat of its own, and ticket A from this device with a fitting made elsewhere. */
    private fun accountShop(w: DebugWorld, a: String): ShopTree {
        val mine = w.core.workspace.value
        val coat = mine.tickets.getValue(a).copy(id = "01JACCOUNTCOAT000000000000", number = "0901", label = "Account coat")
        val aThere = mine.tickets.getValue(a).copy(label = "Guest A in the account")
        val fit = StoredFitting(id = "01JACCOUNTFITTING00000000A", ticketId = a, seq = 1, noteText = "Hem 2 cm.", createdAt = w.core.now(), updatedAt = w.core.now())
        return ShopTree(
            shop = mine.shop!!.copy(unit = "in", currency = "CAD"),
            tickets = listOf(coat, aThere),
            fittings = mapOf(a to listOf(fit)),
            versions = emptyMap(),
            priceRows = emptyList(),
        )
    }

    @Test fun anAccountThatHasAShopAsksAndChangesNothingYet() = runBlocking {
        val (w, ids) = guest()
        w.account.linkAnswer = inUse
        w.account.otherShop = accountShop(w, ids[0])
        w.core.linkFlow.link { "token" }
        assertEquals(LinkView.InUse, w.core.linkFlow.view.value)
        assertEquals("uid-test", (w.account.state.value as SignInState.SignedIn).uid)
        assertEquals(2, w.core.workspace.value.tickets.size)
        assertEquals(null, counted(w, "link_fail"))
    }

    @Test fun openItLoadsTheAccountShopKeepsTheGuestTicketsAsAFileAndKeepsCustomers() = runBlocking {
        val (w, ids) = guest()
        w.account.linkAnswer = inUse
        w.account.otherShop = accountShop(w, ids[0])
        w.core.linkFlow.link { "token" }
        w.core.linkFlow.openIt()
        assertEquals(LinkView.Done, w.core.linkFlow.view.value)
        assertEquals("uid-account", (w.account.state.value as SignInState.SignedIn).uid)
        val now = w.core.workspace.value
        assertEquals(listOf("Account coat", "Guest A in the account"), now.tickets.values.map { it.label }.sorted())
        assertEquals("in", now.shop!!.unit)
        assertTrue(now.unsynced.isEmpty(), "the account already has its own records: ${now.unsynced}")
        assertEquals(listOf("Avery Stone"), w.core.customers.value.customers.values.map { it.name })
        val archived = StoreJson.decodeFromString(Workspace.serializer(), w.store.archives.values.single())
        assertEquals(listOf("Guest A", "Guest B"), archived.tickets.values.map { it.label }.sorted())
        assertEquals(1, counted(w, "link_end"))
    }

    @Test fun moveTicketsCountsFirstThenAddsOnlyNewIdsAndATicketInBothKeepsEveryFitting() = runBlocking {
        val (w, ids) = guest()
        val mine = w.core.newFitting(ids[0], "Take in waist 2 cm.", "none")!!
        w.account.linkAnswer = inUse
        w.account.otherShop = accountShop(w, ids[0])
        w.core.linkFlow.link { "token" }
        w.core.linkFlow.move()
        assertEquals(LinkView.MovePreview(2), w.core.linkFlow.view.value)
        assertEquals("uid-test", (w.account.state.value as SignInState.SignedIn).uid)
        w.core.linkFlow.confirmMove()
        assertEquals(LinkView.Done, w.core.linkFlow.view.value)
        val now = w.core.workspace.value
        assertEquals(listOf("Account coat", "Guest A in the account", "Guest B"), now.tickets.values.map { it.label }.sorted())
        assertEquals(setOf("01JACCOUNTFITTING00000000A", mine.id), now.fittings.getValue(ids[0]).map { it.id }.toSet())
        // Marked to go up, or already sent by the background sync under the account's user id.
        fun up(key: String, path: String) = key in w.core.workspace.value.unsynced || "shops/uid-account/$path" in w.account.written
        assertTrue(up("ticket/${ids[1]}", "tickets/${ids[1]}"))
        assertTrue(up("fitting/${ids[0]}/${mine.id}", "tickets/${ids[0]}/fittings/${mine.id}"))
        assertTrue("ticket/01JACCOUNTCOAT000000000000" !in now.unsynced)
        assertTrue(w.account.written.keys.none { it.startsWith("shops/uid-test/") && "01JACCOUNTCOAT" in it })
        assertEquals(1, w.store.archives.size)
    }

    @Test fun cancelAtTheCountAndAFailedReadOrSwitchChangeNothingAndSaySo() = runBlocking {
        val (w, _) = guest()
        w.account.linkAnswer = inUse
        w.core.linkFlow.link { "token" }
        w.core.linkFlow.move()
        w.core.linkFlow.keep()
        assertEquals(LinkView.InUse, w.core.linkFlow.view.value)
        w.core.linkFlow.openIt() // no shop could be read
        assertEquals(LinkView.OpenFailed, w.core.linkFlow.view.value)
        assertEquals(2, w.core.workspace.value.tickets.size)
        assertEquals("uid-test", (w.account.state.value as SignInState.SignedIn).uid)
        assertEquals(1, counted(w, "link_fail"))
    }

    /** 20 Nov: a closed picker showed nothing, so the button looked dead. It is its own answer now, with its own line. */
    @Test fun aCancelledPickerSaysSoAndAFailedLinkShowsItsLine() = runBlocking {
        val (w, _) = guest()
        w.core.linkFlow.link { null }
        assertEquals(LinkView.Cancelled, w.core.linkFlow.view.value)
        assertEquals(2, w.core.workspace.value.tickets.size)
        w.account.linkAnswer = LinkResult.Failed("FirebaseAuthException")
        w.core.linkFlow.link { "token" }
        assertEquals(LinkView.Failed, w.core.linkFlow.view.value)
        w.account.linkAnswer = LinkResult.Linked("avery@example.com")
        w.core.linkFlow.link { "token" }
        assertIs<LinkView.Done>(w.core.linkFlow.view.value)
        Unit
    }
}
