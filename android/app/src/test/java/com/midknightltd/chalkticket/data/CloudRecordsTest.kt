package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.Line
import com.midknightltd.chalkticket.logic.LineOrigin
import com.midknightltd.chalkticket.logic.LineStatus
import com.midknightltd.chalkticket.logic.LineUnit
import com.midknightltd.chalkticket.logic.Op
import com.midknightltd.chalkticket.logic.Part
import com.midknightltd.chalkticket.logic.Side
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.chalkticket.logic.Units
import com.midknightltd.chalkticket.logic.LengthUnit
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/** Every record a normal ticket makes must fit its shared schema, so the account accepts it. */
class CloudRecordsTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun aWholeTicketFitsTheSchemas() = runTest {
        val w = DebugWorld(backgroundScope)
        val core = w.core
        assertTrue(core.startShop("cm", "USD"))
        core.updateShop { it.copy(shopName = "Seam Room", taxPct = 8.0, rushPct = 25.0) }
        val id = core.createTicket(Core.TicketDraft(core.newNumber(), "trousers", "Navy suit", "2026-11-24", rush = true))!!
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
        val v = core.approve(id, core.newId(), mapOf(key to "cut"), emptyMap(), customerAgreed = true, secondReader = "off")
        assertTrue(v != null, "approve made a version")

        val keys = core.workspace.value.unsynced
        assertEquals(setOf("shop", "ticket", "fitting", "version", "price"), keys.map { it.substringBefore('/') }.toSet())
        val bad = keys.mapNotNull { k -> (core.cloudRecord("uid-test", k) as? Core.CloudRecord.Bad)?.let { "$k ${it.problems}" } }
        if (bad.isNotEmpty()) fail(bad.joinToString("\n"))
    }

    @Test fun aRefusedRecordStaysOnTheDeviceAndIsNamed() = runTest {
        val w = DebugWorld(backgroundScope, signedIn = true)
        val core = w.core
        core.startShop("cm", "USD")
        core.savePrice(PriceRowRec(id = "not-a-ulid", label = "Hem", op = "shorten", priceMinor = 2000, currency = "USD", createdAt = core.now(), updatedAt = core.now()))
        core.syncNow()
        assertTrue("price/not-a-ulid" in core.workspace.value.unsynced)
        assertTrue(core.syncProblems.value.getValue("price/not-a-ulid").any { it.startsWith("$.id") })
        assertTrue("shop" !in core.workspace.value.unsynced, "the good shop record went up")
        assertTrue(w.account.written.keys.any { it == "shops/uid-test" })
    }
}
