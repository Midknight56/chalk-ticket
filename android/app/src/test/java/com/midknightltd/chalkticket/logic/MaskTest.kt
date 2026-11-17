package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.serialization.json.jsonPrimitive

// T-14 (mask, spec 6h). Fixture: shared/fixtures/mask.json.
class MaskTest {
    private val fx = TestShared.fixture("mask.json")

    @BeforeTest
    fun setUp() = TestShared.install()

    @Test
    fun fixtureCases() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "cases")) {
            val text = c.getValue("text").jsonPrimitive.content
            val customer = c["customer"]?.jsonPrimitive?.content
            val want = c.getValue("expect").jsonPrimitive.content

            val got = Mask.mask(text, customer)
            if (got != want) {
                fails += "'$text' (customer: $customer): got '$got' want '$want'"
            }
        }
        assertEquals(emptyList(), fails)
    }

    @Test
    fun theCloudPayloadHoldsNoPartOfTheCustomer() {
        val firstCase = TestShared.cases(fx, "cases")[0]
        val text = firstCase.getValue("text").jsonPrimitive.content
        val out = Mask.mask(text, "Avery Stone")
        for (bad in listOf("Avery", "Stone", "902", "avery@")) {
            assertFalse(out.contains(bad), "Expected out not to contain '$bad'")
        }
    }
}
