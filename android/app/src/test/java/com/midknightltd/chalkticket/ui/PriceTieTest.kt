package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.data.PriceRowRec
import com.midknightltd.chalkticket.data.approveBlocker
import com.midknightltd.chalkticket.data.savePrice
import com.midknightltd.chalkticket.data.sheetLines
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.hybridkit.fake.FakeWorld
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Spec 16.A5 (line 3372): when two equally specific price rows match a line, S9 requires a choice. The app never picks
 * one by itself (not the first, not the last changed); approval waits until the tailor picks a row or types a price.
 */
@RunWith(RobolectricTestRunner::class)
class PriceTieTest : AndroidPathKit() {
    private fun world() = DebugWorld(
        CoroutineScope(SupervisorJob() + Dispatchers.Main),
        FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true),
    ).also { cur = it; Seed.shop(it.core) }

    /** A ticket whose waist line matches two rows as specific as each other ("Take in waist" and "Waist in"). */
    private fun tie(w: DebugWorld): Pair<String, String> {
        Seed.prices(w.core)
        w.core.savePrice(PriceRowRec(id = w.core.newId(), label = "Waist in", part = "waist", op = "take_in", priceMinor = 3000, currency = "USD", createdAt = w.core.now(), updatedAt = w.core.now()))
        val id = Seed.ticket(w.core, rush = false)
        Seed.readFitting(w.core, id, confirm = true)
        val key = w.core.sheetLines(id).first { it.line.part.name == "waist" }.key
        return id to key
    }

    @Test fun aTieBlocksApprovalAndPricesNothingByItself() {
        val w = world()
        val (id, key) = tie(w)
        val line = w.core.sheetLines(id).first { it.key == key }
        assertEquals(0L, line.priceMinor, "no row is picked for the tailor")
        assertEquals(2, line.choices.size, "both rows are offered")
        val cuts = w.core.sheetLines(id).filter { it.isShorten }.associate { it.key to "cut" }
        assertEquals(S("s9.chooseRow"), w.core.approveBlocker(id, cuts))
        assertNull(w.core.approveBlocker(id, cuts, mapOf(key to 3000L)), "a picked or typed price clears it")
    }

    @Test fun s9ShowsOneChipPerRowAndAPickPricesTheLine() {
        val w = world()
        val (id, key) = tie(w)
        rule.setContent { ChalkApp(w.core, Route.Approve(id)) }
        waitFor("the approval sheet") { has("S9") || has("screen:S9") }
        assertTrue(hasText(S("s9.chooseRow")), "the tie says so")
        val rows = w.core.workspace.value.priceRows.filter { it.part == "waist" }
        assertEquals(2, rows.size)
        for (r in rows) assertTrue(has("chip:choice:$key:${r.id}"), "a chip for ${r.label}")
        val pick = rows.first { it.label == "Waist in" }
        tap("chip:choice:$key:${pick.id}")
        waitFor("the pick is taken") { !has("chip:choice:$key:${pick.id}") }
        assertFalse(hasText(S("s9.chooseRow")), "the tie no longer blocks, and its hint is gone")
        assertTrue(hasText(money(w.core, 3000L)), "the line is priced from the picked row")
    }
}
