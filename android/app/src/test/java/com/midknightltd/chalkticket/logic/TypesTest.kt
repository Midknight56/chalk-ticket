package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

class TypesTest {
    @BeforeTest
    fun setUp() = TestShared.install()

    @Test
    fun enumsMatchRules() {
        val enumsJson = Shared.json("rules/enums.json")
        val parts = enumsJson.getValue("PARTS").jsonArray.map { it.jsonPrimitive.content }
        val ops = enumsJson.getValue("OPS").jsonArray.map { it.jsonPrimitive.content }
        val garments = enumsJson.getValue("GARMENTS").jsonArray.map { it.jsonPrimitive.content }
        val sides = enumsJson.getValue("SIDES").jsonArray.map { it.jsonPrimitive.content }
        val units = enumsJson.getValue("UNITS").jsonArray.map { it.jsonPrimitive.content }
        val basis = enumsJson.getValue("BASIS").jsonArray.map { it.jsonPrimitive.content }

        assertEquals(parts, Part.entries.map { it.name })
        assertEquals(ops, Op.entries.map { it.name })
        assertEquals(garments, Garment.entries.map { it.name })
        assertEquals(sides, Side.entries.map { it.name })
        assertEquals(units, LineUnit.entries.map { if (it == LineUnit.`in`) "in" else it.name })
        assertEquals(basis, Basis.entries.map { it.name })
    }

    @Test
    fun parseFromString() {
        assertEquals(Part.waist, Part.fromString("waist"))
        assertEquals(Op.shorten, Op.fromString("shorten"))
        assertEquals(Garment.trousers, Garment.fromString("trousers"))
        assertEquals(Side.left, Side.fromString("left"))
        assertEquals(KeySide.right, KeySide.fromString("right"))
        assertEquals(LineUnit.`in`, LineUnit.fromString("in"))
        assertEquals(Basis.total, Basis.fromString("total"))
    }
}
