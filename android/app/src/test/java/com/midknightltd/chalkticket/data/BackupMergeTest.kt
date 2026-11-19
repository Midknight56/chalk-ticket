package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.ui.Seed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * T-26 (spec 9b, 4g), as web tests/unit/backup-merge.test.tsx. The round trip onto an empty account is
 * BackupSharedTest.anAndroidBackupComesBackWhole. Here: a ticket newer on the device stays; newer in the file replaces
 * it; a version is never replaced; a file with app "other" is refused.
 */
class BackupMergeTest {
    @BeforeTest fun setUp() = TestShared.install()

    private fun shop(): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob()))
        Seed.shop(w.core)
        Seed.prices(w.core)
        Seed.approved(w.core)
        Seed.ticket(w.core, garment = "skirt", label = "Grey skirt")
        return w
    }

    private fun shift(iso: String, s: Long) = Instant.parse(iso).plusSeconds(s).toString()

    /** The backup file with each ticket entry passed through [f]. */
    private fun edit(text: String, f: (JsonObject) -> JsonObject): String {
        val o = Json.parseToJsonElement(text).jsonObject
        return JsonObject(o + ("tickets" to JsonArray(o.getValue("tickets").jsonArray.map { f(it.jsonObject) }))).toString()
    }
    private fun JsonObject.with(k: String, v: JsonElement) = JsonObject(this + (k to v))

    @Test fun aTicketNewerOnTheDeviceStaysANewerOneInTheFileReplacesIt() {
        val w = shop()
        val (a, b) = w.core.workspace.value.tickets.values.sortedBy { it.id }.let { it[0] to it[1] }
        val text = edit(w.core.backupJson(false)) { e ->
            val t = e.getValue("ticket").jsonObject
            when (t.getValue("id").jsonPrimitive.content) {
                a.id -> e.with("ticket", t.with("label", JsonPrimitive("From the file, older")).with("updatedAt", JsonPrimitive(shift(a.updatedAt, -60))))
                b.id -> e.with("ticket", t.with("label", JsonPrimitive("From the file, newer")).with("updatedAt", JsonPrimitive(shift(b.updatedAt, 60))))
                else -> e
            }
        }
        val c = assertNotNull(w.core.mergeBackup(text))
        assertEquals(a.label, w.core.workspace.value.tickets.getValue(a.id).label)
        assertEquals("From the file, newer", w.core.workspace.value.tickets.getValue(b.id).label)
        assertEquals(1, c.conflict)
    }

    @Test fun aVersionIsNeverReplacedEvenByANewerCopyInTheFile() {
        val w = shop()
        val mine = w.core.workspace.value.versions
        val text = edit(w.core.backupJson(false)) { e ->
            e.with("versions", JsonArray(e.getValue("versions").jsonArray.map { v ->
                v.jsonObject.with("approvalDigest", JsonPrimitive("f".repeat(64))).with("approvedAt", JsonPrimitive(shift(v.jsonObject["approvedAt"]?.jsonPrimitive?.content ?: "2026-11-17T16:00:00Z", 60)))
            }))
        }
        assertNotNull(w.core.mergeBackup(text))
        assertEquals(mine, w.core.workspace.value.versions.filterValues { it.isNotEmpty() })
    }

    @Test fun aFileWithAppOtherIsRefused() {
        val w = shop()
        val o = Json.parseToJsonElement(w.core.backupJson(false)).jsonObject
        val other = JsonObject(o + ("app" to JsonPrimitive("other"))).toString()
        val before = w.core.workspace.value
        assertNull(w.core.previewBackup(other))
        assertNull(w.core.mergeBackup(other))
        assertEquals(before, w.core.workspace.value)
    }
}
