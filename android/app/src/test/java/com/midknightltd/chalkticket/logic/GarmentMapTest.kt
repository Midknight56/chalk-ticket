package com.midknightltd.chalkticket.logic

import com.midknightltd.chalkticket.logic.GarmentMarkers.Kind
import com.midknightltd.chalkticket.logic.GarmentMarkers.MapLine
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** T-20 (spec 6k), the same cases as web shared/logic/garmentMap.test.ts, read from shared/garments/anchors.json. */
class GarmentMapTest {
    @Before fun setUp() { TestShared.install(); Shared.clear() }

    private val anchors get() = Shared.json("garments/anchors.json").getValue("anchors").jsonObject

    @Test fun everyLeftAnchorHasXOver100AndItsRightTwinIs200MinusX() {
        var pairs = 0
        for ((d, ps) in anchors) for ((p, a) in ps.jsonObject) {
            val o = a.jsonObject
            val l = o["left"]?.jsonObject ?: continue
            val r = o.getValue("right").jsonObject
            val lx = l.getValue("x").jsonPrimitive.int
            assertTrue(lx > 100, "$d $p left x $lx")
            assertEquals(200 - lx, r.getValue("x").jsonPrimitive.int, "$d $p right x")
            assertEquals(l.getValue("y").jsonPrimitive.int, r.getValue("y").jsonPrimitive.int, "$d $p y")
            pairs++
        }
        assertTrue(pairs >= 20, "only $pairs left and right pairs")
    }

    @Test fun everyPartOfEachGarmentHasAnAnchorOrARow() {
        val garments = Shared.json("rules/garments.json").getValue("garments").jsonObject
        for ((g, v) in garments) for (part in v.jsonObject.getValue("parts").jsonArray.map { it.jsonPrimitive.content }) {
            val m = GarmentMarkers.markersFor(g, listOf(MapLine("x", part, "both", false)))
            assertTrue(m.points.size + m.rows.size > 0, "$g $part")
        }
    }

    @Test fun aBothLineLightsBothAnchorsALeftLineOnlyTheWearersLeft() {
        assertEquals(listOf(134, 66), GarmentMarkers.markersFor("trousers", listOf(MapLine("a", "leg_hem", "both", false))).points.map { it.x })
        assertEquals(listOf(134), GarmentMarkers.markersFor("trousers", listOf(MapLine("a", "leg_hem", "left", false))).points.map { it.x })
        assertEquals(listOf(66), GarmentMarkers.markersFor("jeans", listOf(MapLine("a", "leg_hem", "right", false))).points.map { it.x })
    }

    @Test fun aMustPartWithNoSideLightsBothWithRedPins() {
        val m = GarmentMarkers.markersFor("trousers", listOf(MapLine("a", "knee", "none", false)))
        assertEquals(listOf(130 to Kind.red, 70 to Kind.red), m.points.map { it.x to it.kind })
    }

    @Test fun otherHasNoMarkersOnlyRowsOnTheTag() {
        val m = GarmentMarkers.markersFor("other", listOf(MapLine("a", "waist", "none", false)))
        assertEquals(emptyList(), m.points)
        assertEquals(listOf("waist"), m.rows.map { it.part })
        assertEquals("tag", m.drawing)
    }

    @Test fun eachDrawingIsTheSharedSvg() {
        for (d in listOf("trousers", "skirt", "dress", "top", "jacket", "tag")) assertTrue(GarmentMarkers.drawing(d).paths.isNotEmpty(), d)
        assertEquals(1, GarmentMarkers.drawing("tag").circles.size)
        assertEquals("M44 14 H156 V30 H44 Z", GarmentMarkers.drawing("trousers").paths.first())
    }
}
