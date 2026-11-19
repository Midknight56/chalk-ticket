package com.midknightltd.chalkticket.logic

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Garment map markers (build spec 6k), the same rule as web shared/logic/garmentMap.ts. Pure: no drawing code here.
 * Points are in the drawings' 200 x 320 space. Left and right are the wearer's, so a left anchor has x over 100.
 */
object GarmentMarkers {
    enum class Kind { ink, red, yellow }
    data class MapLine(val id: String, val part: String, val side: String, val red: Boolean, val carried: Boolean = false)
    data class Point(val x: Int, val y: Int, val kind: Kind, val lineId: String, val part: String)
    data class Row(val part: String, val kind: Kind, val lineId: String)
    data class Markers(val drawing: String, val points: List<Point>, val rows: List<Row>)

    /** A drawing's strokes from shared/garments/<drawing>.svg: each path's d text, and each circle as (cx, cy, r). */
    data class Drawing(val paths: List<String>, val circles: List<Triple<Float, Float, Float>>)

    private val map get() = Shared.json("garments/anchors.json")
    private val parts get() = Shared.json("rules/parts.json").getValue("parts").jsonObject

    fun drawingFor(garment: String): String =
        map.getValue("drawingFor").jsonObject[garment]?.let { if (it is kotlinx.serialization.json.JsonNull) null else it.jsonPrimitive.content } ?: "tag"

    fun markersFor(garment: String, lines: List<MapLine>): Markers {
        val drawing = drawingFor(garment)
        val anchors = map.getValue("anchors").jsonObject[drawing]?.jsonObject ?: JsonObject(emptyMap())
        val points = mutableListOf<Point>()
        val rows = mutableListOf<Row>()
        for (l in lines) {
            val sided = parts[l.part]?.jsonObject?.get("sided")?.jsonPrimitive?.content
            val noSide = sided == "must" && l.side == "none"
            val kind = if (l.red || noSide) Kind.red else if (l.carried) Kind.yellow else Kind.ink
            val a = anchors[l.part]?.jsonObject
            if (a == null) { rows += Row(l.part, kind, l.id); continue }
            fun push(p: JsonObject) { points += Point(p.getValue("x").jsonPrimitive.int, p.getValue("y").jsonPrimitive.int, kind, l.id, l.part) }
            if ("left" in a) {
                when (l.side) {
                    "left" -> push(a.getValue("left").jsonObject)
                    "right" -> push(a.getValue("right").jsonObject)
                    else -> { push(a.getValue("left").jsonObject); push(a.getValue("right").jsonObject) }
                }
            } else push(a)
        }
        return Markers(drawing, points, rows)
    }

    /** The part as people read it (parts.json "shown"), for a row under the drawing. */
    fun shown(part: String): String = parts[part]?.jsonObject?.get("shown")?.jsonPrimitive?.content ?: part.replace('_', ' ')

    private val pathD = Regex("""<path[^>]*\sd="([^"]+)"""")
    private val circle = Regex("""<circle[^>]*\scx="([\d.]+)"[^>]*\scy="([\d.]+)"[^>]*\sr="([\d.]+)"""")

    fun drawing(name: String): Drawing {
        val svg = Shared.text("garments/$name.svg")
        return Drawing(
            pathD.findAll(svg).map { it.groupValues[1] }.toList(),
            circle.findAll(svg).map { Triple(it.groupValues[1].toFloat(), it.groupValues[2].toFloat(), it.groupValues[3].toFloat()) }.toList(),
        )
    }
}
