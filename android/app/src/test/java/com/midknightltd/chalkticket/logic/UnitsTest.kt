package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

// T-01, T-02, R-28 to R-30. Fixture: shared/fixtures/units.json, the same cases the web and iPhone run.
class UnitsTest {
    private val fx = TestShared.fixture("units.json")

    @BeforeTest fun setUp() = TestShared.install()

    private fun s(o: kotlinx.serialization.json.JsonObject, k: String) = o.getValue(k).jsonPrimitive.content

    @Test fun nmConversion() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "nm")) {
            val text = s(c, "text")
            val unit = LengthUnit.parse(s(c, "unit"))
            val r = Units.parseAmountField(text)
            if (r !is FieldResult.Ok) { fails += "$text did not parse"; continue }
            val n = Units.nmOf(r.value, unit)
            val exact = c["exact"]?.jsonPrimitive?.boolean ?: true
            if (n.nm != c.getValue("nm").jsonPrimitive.long || n.exact != exact) fails += "$text $unit = $n"
        }
        assertEquals(emptyList(), fails)
        val one = (Units.parseAmountField("1") as FieldResult.Ok).value
        val cm = (Units.parseAmountField("2.54") as FieldResult.Ok).value
        assertEquals(Units.nmOf(one, LengthUnit.IN).nm, Units.nmOf(cm, LengthUnit.CM).nm)
    }

    @Test fun display() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "show")) {
            val shown = Units.showNm(c.getValue("nm").jsonPrimitive.long, LengthUnit.parse(s(c, "unit")))
            if (shown.text != s(c, "text") || shown.approx != c.getValue("approx").jsonPrimitive.boolean) fails += "$c -> $shown"
        }
        assertEquals(emptyList(), fails)
        for (nm in listOf(1L, 10_000L, 49_999L)) {
            assertNotEquals("0", Units.showNm(nm, LengthUnit.CM).text)
            assertNotEquals("0", Units.showNm(nm, LengthUnit.IN).text)
        }
    }

    @Test fun parseNumbers() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "parseNumbers")) {
            val text = s(c, "text")
            val got = Units.parseNumbers(text).map { it.value to it.ambiguous }
            val want = c.getValue("expect").jsonArray.map {
                it.jsonObject.getValue("value").jsonPrimitive.double to it.jsonObject.getValue("ambiguous").jsonPrimitive.boolean
            }
            if (got != want) fails += "$text: $got"
        }
        assertEquals(emptyList(), fails)
        val (a, b) = Units.parseNumbers("left 1 1/2 and 2")
        assertEquals(listOf(5, 10, 15, 16), listOf(a.start, a.end, b.start, b.end))
    }

    @Test fun unitAfterAndSideIn() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "unitAfter")) {
            val text = s(c, "text")
            val got = Units.unitAfter(text, Units.parseNumbers(text)[0].end)
            if (got != s(c, "unit")) fails += "$text: $got"
        }
        for (c in TestShared.cases(fx, "sideIn")) {
            val text = s(c, "text")
            val got = Units.sideIn(text)
            if (got != s(c, "side")) fails += "$text: $got"
        }
        assertEquals(emptyList(), fails)
    }

    @Test fun amountField() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "field")) {
            val text = s(c, "text")
            val r = Units.parseAmountField(text)
            val ok = c.getValue("ok").jsonPrimitive.boolean
            if ((r is FieldResult.Ok) != ok) { fails += "$text: $r"; continue }
            if (r is FieldResult.Ok) {
                val want = c.getValue("value").jsonPrimitive.double
                if (kotlin.math.abs(r.value.num.toDouble() / r.value.den - want) > 1e-9) fails += "$text: $r"
            }
        }
        assertEquals(emptyList(), fails)
    }

    @Test fun priceField() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "price")) {
            val text = s(c, "text")
            val r = Units.parsePriceField(text, s(c, "digits").toInt())
            val ok = c.getValue("ok").jsonPrimitive.boolean
            if ((r is PriceResult.Ok) != ok) { fails += "$text: $r"; continue }
            if (r is PriceResult.Ok && r.minor != c.getValue("minor").jsonPrimitive.long) fails += "$text: $r"
        }
        assertEquals(emptyList(), fails)
        assertEquals("1 1/2 in", Units.amountText(38_100_000, LengthUnit.IN))
        assertEquals("about 1/8 in", Units.amountText(3_000_000, LengthUnit.IN))
    }
}
