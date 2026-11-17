package com.midknightltd.chalkticket.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Line drawings of the eight garments, on a 0..1 square. Points are (x, y) pairs. */
private val outlines: Map<String, List<FloatArray>> = mapOf(
    "trousers" to listOf(floatArrayOf(0.30f, 0.08f, 0.70f, 0.08f, 0.76f, 0.92f, 0.56f, 0.92f, 0.50f, 0.36f, 0.44f, 0.92f, 0.24f, 0.92f, 0.30f, 0.08f)),
    "jeans" to listOf(
        floatArrayOf(0.30f, 0.08f, 0.70f, 0.08f, 0.76f, 0.92f, 0.56f, 0.92f, 0.50f, 0.36f, 0.44f, 0.92f, 0.24f, 0.92f, 0.30f, 0.08f),
        floatArrayOf(0.34f, 0.16f, 0.42f, 0.24f),
        floatArrayOf(0.66f, 0.16f, 0.58f, 0.24f),
    ),
    "skirt" to listOf(floatArrayOf(0.34f, 0.12f, 0.66f, 0.12f, 0.82f, 0.86f, 0.18f, 0.86f, 0.34f, 0.12f)),
    "dress" to listOf(floatArrayOf(0.38f, 0.06f, 0.44f, 0.16f, 0.56f, 0.16f, 0.62f, 0.06f, 0.66f, 0.40f, 0.84f, 0.92f, 0.16f, 0.92f, 0.34f, 0.40f, 0.38f, 0.06f)),
    "jacket" to listOf(
        floatArrayOf(0.36f, 0.08f, 0.64f, 0.08f, 0.90f, 0.22f, 0.86f, 0.64f, 0.76f, 0.64f, 0.76f, 0.90f, 0.24f, 0.90f, 0.24f, 0.64f, 0.14f, 0.64f, 0.10f, 0.22f, 0.36f, 0.08f),
        floatArrayOf(0.44f, 0.08f, 0.50f, 0.56f, 0.56f, 0.08f),
    ),
    "coat" to listOf(
        floatArrayOf(0.36f, 0.06f, 0.64f, 0.06f, 0.90f, 0.20f, 0.86f, 0.70f, 0.76f, 0.70f, 0.78f, 0.96f, 0.22f, 0.96f, 0.24f, 0.70f, 0.14f, 0.70f, 0.10f, 0.20f, 0.36f, 0.06f),
        floatArrayOf(0.50f, 0.20f, 0.50f, 0.96f),
    ),
    "shirt" to listOf(
        floatArrayOf(0.38f, 0.10f, 0.62f, 0.10f, 0.88f, 0.24f, 0.82f, 0.52f, 0.74f, 0.50f, 0.74f, 0.90f, 0.26f, 0.90f, 0.26f, 0.50f, 0.18f, 0.52f, 0.12f, 0.24f, 0.38f, 0.10f),
        floatArrayOf(0.42f, 0.10f, 0.50f, 0.20f, 0.58f, 0.10f),
    ),
    "other" to listOf(floatArrayOf(0.24f, 0.14f, 0.76f, 0.14f, 0.76f, 0.86f, 0.24f, 0.86f, 0.24f, 0.14f), floatArrayOf(0.40f, 0.36f, 0.60f, 0.36f), floatArrayOf(0.40f, 0.50f, 0.60f, 0.50f)),
)

fun DrawScope.garmentPath(garment: String, color: Color, width: Float, w: Float = size.width, h: Float = size.height) {
    for (pts in outlines[garment] ?: outlines.getValue("other")) {
        val p = Path()
        p.moveTo(pts[0] * w, pts[1] * h)
        var i = 2
        while (i < pts.size) {
            p.lineTo(pts[i] * w, pts[i + 1] * h)
            i += 2
        }
        drawPath(p, color, style = Stroke(width = width, join = StrokeJoin.Round))
    }
}

@Composable
fun GarmentIcon(garment: String, modifier: Modifier = Modifier, size: Dp = 40.dp, color: Color = Tokens.ink) {
    Canvas(modifier.size(size).semantics { contentDescription = S("garment.$garment") }) {
        garmentPath(garment, color, 2.dp.toPx())
    }
}

/** Where each part sits on the drawing, for the garment map's markers (wearer's left is the drawing's right). */
fun partSpot(part: String, side: String): Offset? {
    val x = when (side) {
        "left" -> 0.64f
        "right" -> 0.36f
        else -> 0.5f
    }
    return when (part) {
        "waist", "rise" -> Offset(0.5f, 0.10f)
        "seat", "hip" -> Offset(x, 0.24f)
        "thigh" -> Offset(x, 0.40f)
        "knee" -> Offset(x, 0.60f)
        "leg_hem", "hem", "cuff" -> Offset(x, 0.88f)
        "shoulder" -> Offset(if (side == "right") 0.30f else if (side == "left") 0.70f else 0.5f, 0.12f)
        "chest", "bust" -> Offset(x, 0.30f)
        "back", "side_seam", "lining" -> Offset(x, 0.50f)
        "sleeve_hem", "sleeve_width" -> Offset(if (side == "right") 0.14f else 0.86f, 0.60f)
        "collar" -> Offset(0.5f, 0.08f)
        "zipper", "button" -> Offset(0.5f, 0.40f)
        "pocket" -> Offset(x, 0.46f)
        "strap" -> Offset(x, 0.08f)
        else -> Offset(0.5f, 0.5f)
    }
}
