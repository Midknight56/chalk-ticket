package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.LengthUnit
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.LineUnit
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.logic.Units
import com.midknightltd.hybridkit.core.SyncPayloads
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * What the Android sync sends to Firestore, one record of every kind, saved as shared/fixtures/sync-payloads/android.json.
 * web/tests/rules/sync-payloads.test.ts replays it through the emulator with firebase/firestore.rules.
 * After a change to what the sync writes: run this test with UPDATE_SYNC_PAYLOADS=1, then the rules tests, then commit.
 */
class SyncPayloadsTest {
    @BeforeTest fun setUp() = TestShared.install()

    private fun kind(path: String): String {
        if (path.startsWith("accountDeletions/")) return "account-deletion"
        val p = path.removePrefix("shops/uid-test").trimStart('/').split('/')
        return when {
            p == listOf("") -> "shop"
            p[0] == "tickets" && p.size == 2 -> "ticket"
            p[0] == "tickets" && p[2] == "fittings" -> "fitting"
            p[0] == "tickets" && p[2] == "versions" -> "version"
            p[0] == "priceRows" -> "price"
            else -> p[0]
        }
    }

    // The random parts of ids and the ticket number feed the approval digest and code: both are fixed here.
    @Test fun theSavedPayloadsAreWhatTheSyncWritesNow() = runTest {
        com.midknightltd.hybridkit.core.Ids.testRandom = java.util.Random(7)
        try { record() } finally { com.midknightltd.hybridkit.core.Ids.testRandom = null }
    }

    private suspend fun kotlinx.coroutines.test.TestScope.record() {
        val w = DebugWorld(backgroundScope, signedIn = true)
        val core = w.core
        assertTrue(core.startShop("cm", "USD"))
        core.updateShop { it.copy(shopName = "Seam Room", taxPct = 8.0, rushPct = 25.0) }
        val id = core.createTicket(Core.TicketDraft("K7M2", "trousers", "Navy suit", "2026-11-24", rush = true))!!
        val note = "Shorten left leg 2 cm."
        val f = core.addByHand(id, note)!!
        val line = Line(
            id = core.newId(), part = Part.leg_hem, op = Op.shorten, side = Side.left, amount = 2.0, inputText = "2",
            nm = Units.nmOf(com.midknightltd.chalkticket.logic.Rational(2, 1), LengthUnit.CM).nm, unit = LineUnit.cm,
            quote = note.trimEnd('.'), quoteStart = 0, quoteEnd = note.length - 1,
            status = LineStatus.confirmed, origin = LineOrigin.manual,
        )
        assertTrue(core.upsertLine(id, f.id, line))
        assertTrue(core.confirmLines(id, f.id))
        assertTrue(core.savePrice(PriceRowRec(id = core.newId(), label = "Hem", op = "shorten", priceMinor = 2000, currency = "USD", createdAt = core.now(), updatedAt = core.now())))
        val key = core.sheetLines(id).single { it.isShorten }.key
        assertTrue(core.approve(id, core.newId(), mapOf(key to "cut"), emptyMap(), customerAgreed = true, secondReader = "off") != null)
        advanceUntilIdle()
        core.syncNow()
        core.flushUsage(force = true)
        advanceUntilIdle()
        assertEquals(emptySet(), core.workspace.value.unsynced, "the test account took every write")
        // Delete my data: the deletion record, the shop marked deleting, every child, the shop, the finished record.
        assertTrue(core.deleteMyData(), "delete my data finished")

        val writes = w.account.log.map { SyncPayloads.Write(kind(it.path), it.path, it.op, it.data) }
        assertEquals(setOf("shop", "ticket", "fitting", "version", "price", "usage", "account-deletion"), writes.map { it.kind }.toSet(), "one record of every kind")
        assertTrue(writes.any { it.kind == "usage" && it.op == "merge" }, "usage counts go up with merge")

        val text = SyncPayloads.file("chalk-ticket", "android", writes, "uid-test")
        val saved = File(System.getProperty("kit.fixtures") ?: "../../shared/fixtures", "sync-payloads/android.json")
        SyncPayloads.checkSaved(saved, text)?.let { fail(it) }
    }
}
