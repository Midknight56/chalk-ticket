package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

// T-13 (prices, spec 6g with 16.A5). Fixture: shared/fixtures/prices.json.
class PriceTest {
    private val fx = TestShared.fixture("prices.json")
    private val json = Json { ignoreUnknownKeys = true }

    @BeforeTest
    fun setUp() = TestShared.install()

    @Test
    fun halfUpCases() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "halfUp")) {
            val x = c.getValue("x").jsonPrimitive.long
            val pct = c.getValue("pct").jsonPrimitive.double
            val want = c.getValue("expect").jsonPrimitive.long
            val got = Price.halfUp(x, pct)
            if (got != want) fails += "halfUp($x, $pct) got $got want $want"
        }
        assertEquals(emptyList(), fails)
    }

    @Test
    fun totalsCases() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "totals")) {
            val subtotal = c.getValue("subtotal").jsonPrimitive.long
            val rush = c.getValue("rush").jsonPrimitive.boolean
            val rushPct = c.getValue("rushPct").jsonPrimitive.double
            val taxPct = c.getValue("taxPct").jsonPrimitive.double
            val exp = c.getValue("expect").jsonObject

            val got = Price.totals(subtotal, TotalsOptions(rush = rush, rushPct = rushPct, taxPct = taxPct))
            if (got.subtotalMinor != exp.getValue("subtotalMinor").jsonPrimitive.long ||
                got.rushMinor != exp.getValue("rushMinor").jsonPrimitive.long ||
                got.taxMinor != exp.getValue("taxMinor").jsonPrimitive.long ||
                got.totalMinor != exp.getValue("totalMinor").jsonPrimitive.long ||
                !got.capOk
            ) {
                fails += "totals subtotal=$subtotal rush=$rush got $got"
            }
        }
        assertEquals(emptyList(), fails)
    }

    @Test
    fun flagsATotalOverTheCap() {
        val t = Price.totals(1_999_999_999L, TotalsOptions(rush = false, rushPct = 0.0, taxPct = 10.0))
        assertFalse(t.capOk)
    }

    @Test
    fun matchCases() {
        val fails = mutableListOf<String>()
        val rows = fx.getValue("rows").jsonArray.map { rowElement ->
            val o = rowElement.jsonObject
            PriceRow(
                id = o.getValue("id").jsonPrimitive.content,
                garment = o.getValue("garment").jsonPrimitive.content,
                part = o.getValue("part").jsonPrimitive.content,
                op = Op.fromString(o.getValue("op").jsonPrimitive.content),
                priceMinor = o.getValue("priceMinor").jsonPrimitive.long,
                chargeScope = o.getValue("chargeScope").jsonPrimitive.content,
            )
        }

        for (c in TestShared.cases(fx, "match")) {
            val garment = Garment.fromString(c.getValue("garment").jsonPrimitive.content)
            val part = Part.fromString(c.getValue("part").jsonPrimitive.content)
            val op = Op.fromString(c.getValue("op").jsonPrimitive.content)
            val m = Price.matchRow(rows, garment, part, op)
            val exp = c["expect"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content }

            if (exp == null) {
                if (m !is Match.None) fails += "match $garment $part $op got $m want None"
            } else {
                if (m !is Match.Row || m.row.id != exp) fails += "match $garment $part $op got $m want row $exp"
            }
        }
        assertEquals(emptyList(), fails)
    }

    @Test
    fun chooseCases() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "choose")) {
            val rows = c.getValue("rows").jsonArray.map { rowElement ->
                val o = rowElement.jsonObject
                PriceRow(
                    id = o.getValue("id").jsonPrimitive.content,
                    garment = o.getValue("garment").jsonPrimitive.content,
                    part = o.getValue("part").jsonPrimitive.content,
                    op = Op.fromString(o.getValue("op").jsonPrimitive.content),
                    priceMinor = o.getValue("priceMinor").jsonPrimitive.long,
                    chargeScope = o.getValue("chargeScope").jsonPrimitive.content,
                )
            }
            val garment = Garment.fromString(c.getValue("garment").jsonPrimitive.content)
            val part = Part.fromString(c.getValue("part").jsonPrimitive.content)
            val op = Op.fromString(c.getValue("op").jsonPrimitive.content)
            val m = Price.matchRow(rows, garment, part, op)
            val exp = c.getValue("expect").jsonArray.map { it.jsonPrimitive.content }

            if (m !is Match.Choose || m.rows.map { it.id } != exp) {
                fails += "choose got $m want $exp"
            }
        }
        assertEquals(emptyList(), fails)
    }

    @Test
    fun linePriceCases() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "linePrice")) {
            val side = Side.fromString(c.getValue("side").jsonPrimitive.content)
            val chargeScope = c.getValue("chargeScope").jsonPrimitive.content
            val priceMinor = c.getValue("priceMinor").jsonPrimitive.long
            val want = c.getValue("expect").jsonPrimitive.long
            val got = Price.linePrice(side, priceMinor, chargeScope)
            if (got != want) fails += "linePrice($side, $priceMinor, $chargeScope) got $got want $want"
        }
        assertEquals(emptyList(), fails)
    }

    @Test
    fun digitsCases() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "digits")) {
            val currency = c.getValue("currency").jsonPrimitive.content
            val want = c.getValue("expect").jsonPrimitive.int
            val got = Price.currencyDigits(currency)
            if (got != want) fails += "currencyDigits($currency) got $got want $want"
        }
        assertEquals(emptyList(), fails)
    }
}
