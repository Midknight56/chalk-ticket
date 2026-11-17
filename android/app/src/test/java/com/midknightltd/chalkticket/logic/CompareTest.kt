package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

class CompareTest {
    private val fx by lazy { TestShared.fixture("compare.json") }

    @BeforeTest
    fun setUp() = TestShared.install()

    private fun parseLine(lElem: JsonElement): Line {
        val lObj = lElem.jsonObject
        val id = lObj.getValue("id").jsonPrimitive.content
        val quote = lObj.getValue("quote").jsonPrimitive.content
        val statusStr = lObj["status"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content }
        val status = if (statusStr != null) LineStatus.valueOf(statusStr) else LineStatus.proposed
        val originStr = lObj["origin"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content }
        val origin = if (originStr != null) LineOrigin.valueOf(originStr) else LineOrigin.device

        return Line(
            id = id,
            part = Part.fromString(lObj.getValue("part").jsonPrimitive.content),
            op = Op.fromString(lObj.getValue("op").jsonPrimitive.content),
            side = Side.fromString(lObj.getValue("side").jsonPrimitive.content),
            amount = lObj["amount"]?.let { if (it is JsonNull) null else it.jsonPrimitive.double },
            nm = lObj["nm"]?.let { if (it is JsonNull) null else it.jsonPrimitive.long },
            unit = lObj["unit"]?.let { if (it is JsonNull) null else LineUnit.fromString(it.jsonPrimitive.content) } ?: LineUnit.none,
            basis = lObj["basis"]?.let { if (it is JsonNull) null else Basis.fromString(it.jsonPrimitive.content) } ?: Basis.unstated,
            basisResolved = lObj["basisResolved"]?.let { if (it is JsonNull) null else Basis.fromString(it.jsonPrimitive.content) },
            quote = quote,
            status = status,
            origin = origin,
            extent = lObj["extent"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
            measurementScope = lObj["measurementScope"]?.let { if (it is JsonNull) null else Scope.valueOf(it.jsonPrimitive.content) },
        )
    }

    private fun idGenerator(): () -> String {
        var n = 0
        return { "d${++n}" }
    }

    private data class ExpectedDiff(
        val kind: String,
        val a: String?,
        val b: String?,
        val quote: String,
    )

    @Test
    fun testCompareReadingsFixtures() {
        val cases = TestShared.cases(fx, "cases")
        val failures = mutableListOf<String>()

        for (c in cases) {
            val name = c.getValue("name").jsonPrimitive.content
            val aLines = c.getValue("a").jsonArray.map { parseLine(it) }
            val bLines = c["b"]?.let { if (it is JsonNull) null else it.jsonArray.map { elem -> parseLine(elem) } }
            val expectedStatus = c.getValue("status").jsonPrimitive.content
            val expectedDiffs = c.getValue("diffs").jsonArray.map { dElem ->
                val dObj = dElem.jsonObject
                ExpectedDiff(
                    kind = dObj.getValue("kind").jsonPrimitive.content,
                    a = dObj["a"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
                    b = dObj["b"]?.let { if (it is JsonNull) null else it.jsonPrimitive.content },
                    quote = dObj.getValue("quote").jsonPrimitive.content,
                )
            }

            try {
                val r = Compare.compareReadings(aLines, bLines, idGenerator())
                if (r.status != expectedStatus) {
                    failures.add("[$name] status got ${r.status} want $expectedStatus")
                }
                val actualDiffs = r.diffs.map {
                    ExpectedDiff(
                        kind = it.kind.name,
                        a = it.aLineId,
                        b = it.bLineId,
                        quote = it.quote,
                    )
                }
                if (actualDiffs != expectedDiffs) {
                    failures.add("[$name] diffs got $actualDiffs want $expectedDiffs")
                }
                if (r.diffs.any { it.kept }) {
                    failures.add("[$name] expected all kept == false")
                }
                if (r.diffs.map { it.id }.toSet().size != r.diffs.size) {
                    failures.add("[$name] expected unique diff ids")
                }
            } catch (t: Throwable) {
                failures.add("[$name] threw ${t::class.simpleName}: ${t.message}")
            }
        }

        if (failures.isNotEmpty()) {
            fail("Failures (${failures.size}):\n" + failures.joinToString("\n"))
        }
    }

    @Test
    fun testExtraKeepsSuggestedLineAsCandidate() {
        val cases = TestShared.cases(fx, "cases")
        val c = cases.first { it.getValue("name").jsonPrimitive.content.startsWith("a key only in B") }
        val aLines = c.getValue("a").jsonArray.map { parseLine(it) }
        val bLines = c.getValue("b").jsonArray.map { parseLine(it) }
        val r = Compare.compareReadings(aLines, bLines, idGenerator())
        assertEquals("b2", r.diffs[0].candidate?.id)
    }

    @Test
    fun testKeptIsPerDifferenceWholeIsKeptOnlyWhenEveryOneIs() {
        val cases = TestShared.cases(fx, "cases")
        val c = cases.first { it.getValue("name").jsonPrimitive.content.startsWith("one side differs") }
        val aLines = c.getValue("a").jsonArray.map { parseLine(it) }
        val bLines = c.getValue("b").jsonArray.map { parseLine(it) }.toMutableList()
        val extraLine = bLines[0].copy(id = "b3", part = Part.waist, op = Op.take_in, side = Side.none)
        bLines.add(extraLine)

        val two = Compare.compareReadings(aLines, bLines, idGenerator())
        assertEquals(2, two.diffs.size)
        val once = Compare.keepDiff(two.diffs, two.diffs[0].id)
        assertFalse(Compare.allKept(once))
        assertTrue(Compare.allKept(Compare.keepDiff(once, two.diffs[1].id)))
        assertFalse(two.diffs[0].kept)
    }
}
