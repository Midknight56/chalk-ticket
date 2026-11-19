package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.SchemaGuard
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.ui.Seed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Acceptance row R-18, first half (spec C: "First contains no customer fields or references"): a standard backup, the
 * customer box not ticked, holds no customer record, no customerRef on any ticket, and no customer's id, name or phone
 * anywhere in the file. The customer box half (the warning) is lane C's C5.
 */
class BackupNoCustomersTest {
    @BeforeTest fun setUp() = TestShared.install()

    private fun keysAndValues(e: JsonElement, keys: MutableList<String>, values: MutableList<String>) {
        when (e) {
            is JsonObject -> e.forEach { (k, v) -> keys += k; keysAndValues(v, keys, values) }
            is JsonArray -> e.forEach { keysAndValues(it, keys, values) }
            is JsonPrimitive -> values += e.content
        }
    }

    @Test fun aStandardBackupHoldsNoCustomerFieldOrReference() {
        val w = DebugWorld(CoroutineScope(SupervisorJob()))
        Seed.shop(w.core)
        Seed.prices(w.core)
        Seed.approved(w.core)
        val id = Seed.ticket(w.core, garment = "skirt", label = "Grey skirt", customer = "Ana Ruiz")
        Seed.readFitting(w.core, id, confirm = false)
        val customer = w.core.customers.value.customers.values.single { it.name == "Ana Ruiz" }
        assertEquals(customer.id, w.core.workspace.value.tickets.getValue(id).customerRef, "the ticket points at its customer on the device")

        val b = Json.parseToJsonElement(w.core.backupJson(includeCustomers = false)).jsonObject
        assertEquals(emptyList(), SchemaGuard.problems("backup.schema.json", b), "the file still fits backup.schema.json")
        val keys = mutableListOf<String>()
        val values = mutableListOf<String>()
        keysAndValues(b, keys, values)
        assertTrue("customerRef" !in keys, "no ticket in a standard backup points at a customer")
        for (v in listOf(customer.id, customer.name, customer.phone!!)) {
            assertTrue(values.none { it.contains(v) }, "a standard backup holds no customer value: $v")
        }

        // Opening that standard backup on the same device keeps every ticket's own customer link.
        val text = w.core.backupJson(includeCustomers = false)
        val c = w.core.mergeBackup(text)
        assertTrue(c != null, "the standard backup opens")
        assertEquals(0, c.conflict, "a standard backup of the same tickets is no conflict: $c")
        assertEquals(customer.id, w.core.workspace.value.tickets.getValue(id).customerRef, "the device keeps the ticket's customer link")

        // The ticked box keeps the link, so a customer backup comes back whole.
        val all = Json.parseToJsonElement(w.core.backupJson(includeCustomers = true)).jsonObject
        val allKeys = mutableListOf<String>()
        keysAndValues(all, allKeys, mutableListOf())
        assertTrue("customerRef" in allKeys, "a customer backup keeps the ticket's customer link")
    }
}
