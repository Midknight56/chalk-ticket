package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

// T-07 (spec 6e, 16.A2). Fixture: shared/fixtures/state.json.
class StateTest {
    private val fx = TestShared.fixture("state.json")
    private val json = Json { ignoreUnknownKeys = true }

    @BeforeTest
    fun setUp() = TestShared.install()

    @Test
    fun fixtureCases() {
        val fails = mutableListOf<String>()
        for (c in TestShared.cases(fx, "cases")) {
            val name = c.getValue("name").jsonPrimitive.content
            val shopUnit = LengthUnit.parse(c.getValue("shopUnit").jsonPrimitive.content)
            val fittings = json.decodeFromJsonElement<List<Fitting>>(c.getValue("fittings"))
            val s = StateLogic.computeState(fittings, StateOptions(shopUnit = shopUnit))

            val got = s.lines.map { l ->
                val map = mutableMapOf<String, Any>(
                    "part" to l.part.name,
                    "side" to l.side.name,
                    "op" to l.op.name,
                    "kind" to l.kind.name,
                    "unit" to (if (l.unit == LineUnit.`in`) "in" else l.unit.name)
                )
                if (l.nm != null) {
                    map["nm"] = l.nm
                    map["text"] = l.text ?: ""
                }
                map
            }

            val want = c.getValue("expect").jsonArray.map { expElem ->
                val exp = expElem.jsonObject
                val map = mutableMapOf<String, Any>(
                    "part" to exp.getValue("part").jsonPrimitive.content,
                    "side" to exp.getValue("side").jsonPrimitive.content,
                    "op" to exp.getValue("op").jsonPrimitive.content,
                    "kind" to exp.getValue("kind").jsonPrimitive.content,
                    "unit" to exp.getValue("unit").jsonPrimitive.content,
                )
                if (exp.containsKey("nm")) {
                    map["nm"] = exp.getValue("nm").jsonPrimitive.long
                    map["text"] = exp.getValue("text").jsonPrimitive.content
                }
                map
            }

            if (got != want) {
                fails += "$name: got $got want $want"
            }
        }
        assertEquals(emptyList(), fails)
    }

    @Test
    fun stopsAtTheGivenSeq() {
        val c = TestShared.cases(fx, "cases")[0]
        val fittings = json.decodeFromJsonElement<List<Fitting>>(c.getValue("fittings"))
        val s = StateLogic.computeState(fittings, StateOptions(shopUnit = LengthUnit.CM, uptoSeq = 1))
        assertEquals(20000000L, s.lines[0].nm)
    }

    @Test
    fun keepsTheSourceLineOfEachEntry() {
        val c = TestShared.cases(fx, "cases")[0]
        val fittings = json.decodeFromJsonElement<List<Fitting>>(c.getValue("fittings"))
        val s = StateLogic.computeState(fittings, StateOptions(shopUnit = LengthUnit.CM))
        val e = s.entries["waist|none|WIDTH"]!!
        assertEquals("b", e.sourceLineId)
        assertEquals("f2", e.sourceFittingId)
    }

    @Test
    fun flagsASumOver500InAndNeverClampsIt() {
        val f = listOf(
            Fitting(
                id = "f1",
                seq = 1,
                status = FittingStatus.confirmed,
                lines = listOf(
                    Line(id = "a", part = Part.hem, op = Op.shorten, side = Side.none, nm = 12700000000L, unit = LineUnit.`in`, basis = Basis.total, status = LineStatus.confirmed),
                    Line(id = "b", part = Part.hem, op = Op.shorten, side = Side.none, nm = 25400000L, unit = LineUnit.`in`, basis = Basis.additional, status = LineStatus.confirmed)
                )
            )
        )
        val s = StateLogic.computeState(f, StateOptions(shopUnit = LengthUnit.IN))
        assertEquals(listOf(StateIssue("R26", "hem|none|LENGTH", "b")), s.issues)
        assertEquals(-12725400000L, s.entries["hem|none|LENGTH"]!!.signedNm)
    }

    @Test
    fun keysOfExpandsBothOnlyOnPartsThatCanHaveASide() {
        assertEquals(listOf("leg_hem|left|LENGTH", "leg_hem|right|LENGTH"), StateLogic.keysOf(Part.leg_hem, Side.both, Op.shorten, Basis.total))
        assertEquals(listOf("waist|none|WIDTH"), StateLogic.keysOf(Part.waist, Side.both, Op.take_in, Basis.total))
        assertEquals(listOf("zipper|none|replace"), StateLogic.keysOf(Part.zipper, Side.none, Op.replace, Basis.unstated))
        assertEquals(listOf("hem|none|finished"), StateLogic.keysOf(Part.hem, Side.none, Op.shorten, Basis.finished))
    }
}
