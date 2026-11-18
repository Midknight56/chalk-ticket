package com.midknightltd.chalkticket.logic

import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

// Spec C line 1315, the same cases as web (shared/logic/earlier.test.ts). Fixture: shared/fixtures/earlier.json.
class EarlierTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun capsAre4SmallAnd12Whole() {
        assertEquals(4 to 12, Earlier.SMALL to Earlier.WHOLE)
    }

    @Test fun everyFixtureCase() {
        val fx = TestShared.fixture("earlier.json")
        for (c in fx.getValue("cases").jsonArray.map { it.jsonObject }) {
            val lines = c.getValue("lines").jsonArray.map { it.jsonObject }.map { l ->
                Earlier.Row(
                    l.getValue("part").jsonPrimitive.content, l.getValue("op").jsonPrimitive.content,
                    l.getValue("side").jsonPrimitive.content, l["nm"]?.jsonPrimitive?.long,
                )
            }
            val unit = if (c.getValue("unit").jsonPrimitive.content == "in") LengthUnit.IN else LengthUnit.CM
            val got = Earlier.text(lines, c.getValue("chunk").jsonPrimitive.content, c.getValue("cap").jsonPrimitive.int, unit)
            assertEquals(c.getValue("want").jsonPrimitive.content, got, c.getValue("name").jsonPrimitive.content)
        }
    }
}
