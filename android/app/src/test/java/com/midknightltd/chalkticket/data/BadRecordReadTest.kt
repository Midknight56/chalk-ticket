package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Spec C 3655 (16.A10): records read from the account are checked against their schema, as writes are. One that fails
 * never joins the workspace (so never reaches approval or the paper); it waits in "Cannot open this record" with its JSON.
 */
class BadRecordReadTest {
    @BeforeTest fun setUp() = TestShared.install()

    private fun ticketJson(core: Core, id: String): JsonObject =
        StoreJson.encodeToJsonElement(Ticket.serializer(), core.workspace.value.tickets.getValue(id)).jsonObject

    @Test fun aRecordThatFailsItsSchemaIsKeptOutAndListed() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        val c = w.core
        assertTrue(c.startShop("cm", "USD"))
        val id = c.createTicket(Core.TicketDraft(c.newNumber(), "coat", "Grey coat", "2026-11-25", rush = false))!!
        val good = ticketJson(c, id)
        val bad = mutableListOf<BadRecord>()
        assertNotNull(RemoteRecords.check("ticket", "shops/u/tickets/$id", good, Ticket.serializer(), bad), "a good record opens")
        assertTrue(bad.isEmpty())
        val broken = JsonObject(good + ("state" to kotlinx.serialization.json.JsonPrimitive("burned")))
        assertNull(RemoteRecords.check("ticket", "shops/u/tickets/x1", broken, Ticket.serializer(), bad), "a record that fails its schema does not open")
        assertEquals(listOf("shops/u/tickets/x1"), bad.map { it.path })
        assertEquals(broken.toString(), bad.single().json, "its JSON is kept for Export")
    }

    @Test fun searchAllTicketsBringsOnlyGoodRecordsAndListsTheBadOnes() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        val src = w.core
        assertTrue(src.startShop("cm", "USD"))
        val id = src.createTicket(Core.TicketDraft(src.newNumber(), "coat", "Grey coat", "2026-11-25", rush = false))!!
        val good = src.workspace.value.tickets.getValue(id).copy(id = "remote-good")
        val badRec = BadRecord("shops/u/tickets/remote-bad", "ticket", "{\"id\":\"remote-bad\"}", listOf("state"))
        val e = w.env
        val account = object : Account by e.account {
            override suspend fun searchTickets(search: String) = ShopTree(null, listOf(good), emptyMap(), emptyMap(), emptyList(), listOf(badRec))
        }
        val c = Core(Env(
            store = MemoryStore(src.workspace.value), account = account, engine = e.engine, deviceControl = e.deviceControl, prefs = e.prefs,
            signal = e.signal, configValue = e.configValue, refreshConfig = e.refreshConfig, ledgerStore = e.ledgerStore,
            jobStore = e.jobStore, clock = e.clock, deviceId = e.deviceId, scope = e.scope, today = e.today,
        ))
        c.searchAccount("coat")
        val until = System.currentTimeMillis() + 5000
        while (c.badRecords.value.isEmpty() && System.currentTimeMillis() < until) Thread.sleep(20)
        while ("remote-good" !in c.workspace.value.tickets && System.currentTimeMillis() < until) Thread.sleep(20)
        assertEquals(listOf("shops/u/tickets/remote-bad"), c.badRecords.value.map { it.path }, "the bad record is listed")
        assertTrue("remote-good" in c.workspace.value.tickets, "the good record comes down")
        assertTrue("remote-bad" !in c.workspace.value.tickets, "the bad record never joins the workspace")
    }
}
