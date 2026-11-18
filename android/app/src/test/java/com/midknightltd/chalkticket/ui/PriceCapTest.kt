package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import com.midknightltd.chalkticket.data.FoundPrice
import com.midknightltd.chalkticket.data.ImportResult
import com.midknightltd.chalkticket.data.PriceRowRec
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.sheetLines
import com.midknightltd.chalkticket.data.savePrice
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.core.Side
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/**
 * 16.A5 and 16.A15 S13, as web (web/tests/unit/price-cap.test.tsx): a price list holds at most 2000 rows; saving past
 * that saves nothing, says so and keeps the draft. A shop currency change asks "Start a price list in {currency}?";
 * old rows keep their currency and never price the new one.
 */
@RunWith(RobolectricTestRunner::class)
class PriceCapTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private fun row(i: Int, currency: String = "USD") = PriceRowRec(
        id = "01JPRICE" + i.toString().padStart(18, '0'), label = "Row $i", garment = "skirt", part = "waist", op = "take_in",
        priceMinor = 100L + i, currency = currency, chargeScope = "whole_garment", createdAt = "2026-11-17T16:00:00Z", updatedAt = "2026-11-17T16:00:00Z")

    private fun world(rows: Int): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { Seed.shop(it.core) }
        w.core.saveRaw({ ws -> ws.copy(priceRows = (0 until rows).map { row(it) }) })
        return w
    }

    private fun found(n: Int) = ImportResult.Rows((0 until n).map { i ->
        FoundPrice(row(10_000 + i).copy(label = "New $i", garment = "trousers", part = "leg_hem", op = "shorten", origin = "cloud"), keep = true, twoPrices = false, check = false)
    }, 0, Side.CLOUD)

    private fun prices(w: DebugWorld) { rule.setContent { ChalkApp(w.core, Route.Prices) }; rule.waitForIdle() }
    private fun press(text: String) { rule.onNodeWithText(text).performScrollTo().performClick(); rule.waitForIdle() }

    @Test fun anImportPastTwoThousandSavesNothingSaysSoAndKeepsTheDraft() {
        val w = world(1999)
        w.core.queuedPrices.value = found(2)
        prices(w)
        press(S("s13.saveRows"))
        assertEquals(1999, w.core.workspace.value.priceRows.size)
        rule.onNodeWithText(S("s13.cap")).assertExists()
        assertEquals(2, rule.onAllNodesWithTag("found:0").fetchSemanticsNodes().size + rule.onAllNodesWithTag("found:1").fetchSemanticsNodes().size)
        rule.onNodeWithTag("btn:s13:keepFile").assertExists()
    }

    @Test fun anImportThatFitsSaves() {
        val w = world(1999)
        w.core.queuedPrices.value = found(1)
        prices(w)
        press(S("s13.saveRows"))
        assertEquals(2000, w.core.workspace.value.priceRows.size)
        assertEquals(0, rule.onAllNodesWithTag("btn:s13:keepFile").fetchSemanticsNodes().size)
    }

    @Test fun addPriceAtTwoThousandSaysSoAndSavesNothing() {
        val w = world(2000)
        prices(w)
        rule.onNodeWithTag("btn:${S("s13.add")}").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(S("s13.cap")).assertExists()
        assertEquals(2000, w.core.workspace.value.priceRows.size)
    }

    @Test fun aCurrencyChangeAsksFirstAndNoKeepsIt() {
        val w = world(0)
        rule.setContent { ChalkApp(w.core, Route.Settings) }
        rule.waitForIdle()
        rule.onNodeWithTag("row:${S("s1.money")}").performScrollTo().performClick()
        rule.onNodeWithText("EUR").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithText(S("s13.newCurrency", "currency" to "EUR")).assertExists()
        assertEquals("USD", w.core.shop?.currency)
        rule.onNodeWithText(S("common.no")).performClick(); rule.waitForIdle()
        assertEquals("USD", w.core.shop?.currency)
    }

    @Test fun yesChangesItAndOldRowsNeverPriceTheNewCurrency() {
        val w = world(0)
        val id = Seed.ticket(w.core)
        Seed.readFitting(w.core, id, confirm = true)
        val line = w.core.sheetLines(id).first().line
        w.core.savePrice(PriceRowRec(id = w.core.newId(), label = "Hem", garment = "any", part = line.part.name, op = line.op.name,
            priceMinor = 1500, currency = "USD", chargeScope = "whole_garment", createdAt = "", updatedAt = ""))
        assertEquals(true, w.core.sheetLines(id).first().priced)
        rule.setContent { ChalkApp(w.core, Route.Settings) }
        rule.waitForIdle()
        rule.onNodeWithTag("row:${S("s1.money")}").performScrollTo().performClick()
        rule.onNodeWithText("EUR").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithText(S("common.yes")).performClick(); rule.waitForIdle()
        assertEquals("EUR", w.core.shop?.currency)
        assertEquals("USD", w.core.workspace.value.priceRows.single().currency)
        assertEquals(false, w.core.sheetLines(id).first().priced)
    }
}
