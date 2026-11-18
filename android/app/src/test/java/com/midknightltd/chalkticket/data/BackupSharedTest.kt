package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.SchemaGuard
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.ui.Seed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The backup file is one shape on every platform (spec C 4g, shared/schemas/backup.schema.json). Android opens the
 * file the web code makes (shared/fixtures/backup/web-backup.json), and writes shared/fixtures/backup/android-backup.json,
 * which web opens (web/tests/unit/backup-shared.test.ts). WRITE_BACKUP_FIXTURE=1 writes the Android file again.
 */
class BackupSharedTest {
    @BeforeTest fun setUp() = TestShared.install()

    private fun world() = DebugWorld(CoroutineScope(SupervisorJob()))
    private val dir get() = File(TestShared.dir, "fixtures/backup")

    /** A shop with an approved ticket (two fittings read, a version), a draft, prices and a customer. */
    private fun sampleShop(): DebugWorld {
        val w = world()
        Seed.shop(w.core)
        Seed.prices(w.core)
        Seed.approved(w.core)
        val id = Seed.ticket(w.core, garment = "skirt", label = "Grey skirt", customer = "Ana Ruiz")
        Seed.readFitting(w.core, id, confirm = false)
        return w
    }

    private fun json(text: String) = Json.parseToJsonElement(text).jsonObject

    @Test fun androidWritesTheSchemaShape() {
        val w = sampleShop()
        val b = json(w.core.backupJson(includeCustomers = true))
        assertEquals(emptyList(), SchemaGuard.problems("backup.schema.json", b), "the file fits backup.schema.json")
        assertEquals(2, b.getValue("tickets").jsonArray.size)
        assertEquals(w.core.customers.value.customers.size, b.getValue("customers").jsonArray.size)
        val none = json(w.core.backupJson(includeCustomers = false))
        assertEquals(0, none.getValue("customers").jsonArray.size, "no customers unless the box is ticked")
        assertEquals("false", none.getValue("includesCustomers").jsonPrimitive.content)
        if (System.getenv("WRITE_BACKUP_FIXTURE") == "1") {
            dir.mkdirs()
            File(dir, "android-backup.json").writeText(b.toString() + "\n", Charsets.UTF_8)
        }
        val committed = json(File(dir, "android-backup.json").readText(Charsets.UTF_8))
        assertEquals(emptyList(), SchemaGuard.problems("backup.schema.json", committed), "the committed Android file fits too")
    }

    @Test fun androidOpensAndMergesTheFileTheWebCodeMakes() {
        val text = File(dir, "web-backup.json").readText(Charsets.UTF_8)
        val file = json(text)
        val tickets = file.getValue("tickets").jsonArray.map { it.jsonObject }
        val w = world()
        val p = assertNotNull(w.core.previewBackup(text), "the web file opens")
        assertEquals(tickets.size, p.tickets)
        assertEquals(file.getValue("customers").jsonArray.size, p.customers)
        val c = assertNotNull(w.core.mergeBackup(text))
        assertEquals(0, c.invalid, "every web record fits")
        assertEquals(tickets.size, c.added)
        val ws = w.core.workspace.value
        assertEquals(file.getValue("shop").jsonObject.getValue("shopId").jsonPrimitive.content, ws.shop?.shopId)
        for (x in tickets) {
            val id = x.getValue("ticket").jsonObject.getValue("id").jsonPrimitive.content
            assertEquals(x.getValue("fittings").jsonArray.size, ws.fittings[id].orEmpty().size, "fittings of $id")
            assertEquals(x.getValue("versions").jsonArray.size, ws.versions[id].orEmpty().size, "versions of $id")
            assertTrue(ws.fittings[id].orEmpty().all { it.ticketId == id } && ws.versions[id].orEmpty().all { it.ticketId == id }, "records know their ticket")
        }
        assertEquals(file.getValue("customers").jsonArray.size, w.core.customers.value.customers.size)
    }

    @Test fun anAndroidBackupComesBackWhole() {
        val a = sampleShop()
        val text = a.core.backupJson(includeCustomers = true)
        val b = world()
        val c = assertNotNull(b.core.mergeBackup(text))
        assertEquals(0, c.invalid)
        val before = a.core.workspace.value
        val after = b.core.workspace.value
        for ((tid, fs) in before.fittings) for (f in fs) {
            val g = after.fittings[tid].orEmpty().first { it.id == f.id }
            // The schema requires secondReader; an Android fitting with none is written as "off" (as the account copy is).
            val off = Json.parseToJsonElement("""{"status":"off","diffs":[]}""").jsonObject
            val x = StoreJson.encodeToJsonElement(StoredFitting.serializer(), f.copy(secondReader = f.secondReader ?: off)).jsonObject
            val y = StoreJson.encodeToJsonElement(StoredFitting.serializer(), g).jsonObject
            val changed = (x.keys + y.keys).filter { x[it] != y[it] }.map { "$it: ${x[it].toString().take(160)} -> ${y[it].toString().take(160)}" }
            assertEquals(emptyList(), changed, "fitting ${f.seq} of $tid")
        }
        assertEquals(before.tickets, after.tickets)
        assertEquals(before.fittings.values.sumOf { it.size }, after.fittings.values.sumOf { it.size }, "every fitting came back")
        assertEquals(before.versions, after.versions.filterValues { it.isNotEmpty() })
        assertEquals(before.priceRows.sortedBy { it.id }, after.priceRows.sortedBy { it.id })
        assertEquals(a.core.customers.value, b.core.customers.value)
    }

    @Test fun aRecordThatDoesNotFitIsSkippedAndCounted() {
        val file = json(File(dir, "web-backup.json").readText(Charsets.UTF_8))
        val tickets = file.getValue("tickets").jsonArray
        val broken = JsonObject(tickets[0].jsonObject + ("ticket" to JsonObject(tickets[0].jsonObject.getValue("ticket").jsonObject - "number")))
        val text = JsonObject(file + ("tickets" to JsonArray(listOf(broken) + tickets.drop(1)))).toString()
        val c = assertNotNull(world().core.mergeBackup(text))
        assertEquals(1, c.invalid, "the ticket with no number")
        assertEquals(tickets.size - 1, c.added)
    }

    @Test fun aFileSavedByAnOlderAndroidBuildStillOpens() {
        val w = sampleShop()
        val ws = w.core.workspace.value
        val old = """{"app":"chalk-ticket","schemaVersion":1,"savedAt":"2026-11-17T16:00:00Z","workspace":${StoreJson.encodeToString(Workspace.serializer(), ws)}}"""
        val c = assertNotNull(world().core.mergeBackup(old))
        assertEquals(ws.tickets.size, c.added)
    }
}
