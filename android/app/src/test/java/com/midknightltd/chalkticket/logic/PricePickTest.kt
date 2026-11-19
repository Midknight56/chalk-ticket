package com.midknightltd.chalkticket.logic

import com.midknightltd.chalkticket.ai.PriceLine
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

// R-34 (spec C 16.A6): "2 legs 18", "from 18" and "18 to 25" are not preselected: the row gets the check pin, so its
// Keep starts off. Fixture: shared/fixtures/price-pick.json (web shared/logic/pricePick.test.ts).
class PricePickTest {
    private val fx = TestShared.fixture("price-pick.json")

    @BeforeTest fun setUp() = TestShared.install()

    @Test fun eachQuoteNeedsAPickOrNotAsTheFixtureSays() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "cases")) {
            val q = c.getValue("quote").jsonPrimitive.content
            val want = c.getValue("pick").jsonPrimitive.boolean
            if (PriceImport.needsPricePick(q) != want) fails += "$q: pick should be $want"
        }
        assertEquals(emptyList(), fails)
    }

    @Test fun aRowFromSuchAQuoteGetsTheCheckPin() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "rows")) {
            val r = c.getValue("row").jsonObject
            fun s(k: String) = r.getValue(k).jsonPrimitive.content
            val line = PriceLine(label = s("label"), garment = s("garment"), part = s("part"), op = s("op"), price = r.getValue("price").jsonPrimitive.double, quote = s("quote"))
            val block = c.getValue("block").jsonPrimitive.content
            val out = PriceCheck.check(listOf(line), block, 2)
            val want = c.getValue("check").jsonPrimitive.boolean
            if (out.rows.size != 1) fails += "$block: kept ${out.rows.size} rows"
            else if (out.rows[0].check != want) fails += "$block: check should be $want"
        }
        assertEquals(emptyList(), fails)
    }
}
