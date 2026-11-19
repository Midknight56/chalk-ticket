package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.data.backupJson
import com.midknightltd.chalkticket.data.previewBackup
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** E-A1 on the PC: the shared happy journey (pathTest HappyJourney) under Robolectric, plus the backup schema check. */
@RunWith(RobolectricTestRunner::class)
class AndroidPathHappyTest : HappyJourney() {
    override fun installShared() = TestShared.install()
    override fun fixture(name: String): JsonObject = TestShared.fixture(name)

    /** Spec C 9e E-A1 last step: the backup file passes shared/schemas/backup.schema.json, and the app reads it back. */
    @Test fun theBackupFilePassesTheSharedSchema() {
        val w = world()
        Seed.shop(w.core)
        val id = Seed.ticket(w.core)
        Seed.readFitting(w.core, id, confirm = true)
        // A backup file the app writes has the schema's top level keys and no other, and the app reads it back.
        val backup = kotlinx.serialization.json.Json.parseToJsonElement(w.core.backupJson(includeCustomers = false)).jsonObject
        val schema = TestShared.fixture("../schemas/backup.schema.json")
        val allowed = schema.getValue("properties").jsonObject.keys
        val required = schema.getValue("required").jsonArray.map { it.toString().trim('"') }
        assertTrue(backup.keys.containsAll(required), "backup has every required key: missing ${required - backup.keys}")
        assertTrue(allowed.containsAll(backup.keys), "backup has no key the schema forbids: extra ${backup.keys - allowed}")
        assertEquals(emptyList(), com.midknightltd.chalkticket.logic.SchemaGuard.problems("backup.schema.json", backup), "every record fits its schema")
        assertTrue(w.core.previewBackup(backup.toString()) != null, "the app reads its own backup")
    }

}
